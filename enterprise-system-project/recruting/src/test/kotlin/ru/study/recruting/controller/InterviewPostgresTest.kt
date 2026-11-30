package ru.study.recruting.controller

import com.fasterxml.jackson.databind.JsonNode
import jakarta.persistence.EntityManager
import org.hibernate.BaseSessionEventListener
import org.hibernate.Session
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.http.HttpEntity
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpMethod
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.test.context.TestPropertySource
import org.springframework.transaction.support.TransactionTemplate
import ru.study.recruting.auth.AccountRole
import ru.study.recruting.domain.ResponseStatus
import ru.study.recruting.repository.InterviewSlotRepository
import ru.study.recruting.service.ApplicantService
import ru.study.recruting.service.converter.DtoConverter
import java.time.Instant
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@TestPropertySource(properties = ["spring.jpa.open-in-view=false"])
class InterviewPostgresTest : PostgresControllerTest() {
    private val roles = mutableMapOf<Long, AccountRole>()

    @Test
    fun `publish and list a schedule only as the owning employer`() {
        val vacancy = createVacancy()
        val otherEmployer = createEmployer()
        val candidate = addCandidate(vacancy)
        val future = Instant.now().plus(1, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS)
        val offsetTime = future.atOffset(ZoneOffset.ofHours(3)).toString()

        assertStatus(HttpStatus.FORBIDDEN, publish(vacancy, offsetTime, otherEmployer))
        assertStatus(HttpStatus.FORBIDDEN, call(HttpMethod.GET, vacancy.schedulePath, otherEmployer))
        assertStatus(HttpStatus.FORBIDDEN, call(HttpMethod.GET, vacancy.historyPath, candidate))
        assertStatus(HttpStatus.NOT_FOUND, call(HttpMethod.GET, "/employer/vacancy/0/interview-slots", vacancy.owner))
        assertStatus(HttpStatus.UNAUTHORIZED, call(HttpMethod.GET, vacancy.schedulePath))
        assertStatus(HttpStatus.BAD_REQUEST, publish(vacancy, "2026-12-15T14:00:00"))
        assertStatus(HttpStatus.BAD_REQUEST, publish(vacancy, "2000-01-01T00:00:00Z"))
        assertStatus(HttpStatus.BAD_REQUEST, call(HttpMethod.POST, vacancy.schedulePath, vacancy.owner, emptyMap()))

        val first = assertSuccess(HttpStatus.CREATED, publish(vacancy, offsetTime))
        val second = assertSuccess(HttpStatus.CREATED, publish(vacancy, offsetTime))
        assertEquals(future, Instant.parse(first["startsAt"].asText()))
        assertEquals(future.plus(30, ChronoUnit.MINUTES), Instant.parse(first["endsAt"].asText()))
        assertEquals(30, first["durationMinutes"].asInt())
        assertEquals(0, first["bookingCutoffMinutes"].asInt())
        val pastSlot = first["id"].asLong()
        moveSlotToPast(pastSlot)

        assertEquals(listOf(first["id"], second["id"]), schedule(vacancy).map { it["id"] })
        assertEquals(listOf(second["id"]), available(vacancy, candidate).map { it["id"] })
        val conflict = assertSuccess(HttpStatus.CONFLICT, book(vacancy, pastSlot, candidate))
        assertEquals("The interview slot has started", conflict["message"].asText())
    }

    @Test
    fun `only the owner can change a future slot duration and it must be a positive integer`() {
        val vacancy = createVacancy()
        val otherEmployer = createEmployer()
        val candidate = addCandidate(vacancy)
        val startsAt = Instant.now().plus(1, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS)
        val slot = addSlot(vacancy)
        val path = "${vacancy.schedulePath}/$slot/duration"
        val valid = mapOf("durationMinutes" to 45)

        assertStatus(HttpStatus.UNAUTHORIZED, call(HttpMethod.PUT, path, body = valid))
        assertStatus(HttpStatus.FORBIDDEN, call(HttpMethod.PUT, path, otherEmployer, valid))
        assertStatus(HttpStatus.FORBIDDEN, call(HttpMethod.PUT, path, candidate, valid))
        assertStatus(HttpStatus.BAD_REQUEST, call(HttpMethod.PUT, path, vacancy.owner, emptyMap()))
        assertStatus(HttpStatus.BAD_REQUEST, call(HttpMethod.PUT, path, vacancy.owner, mapOf("durationMinutes" to 0)))
        for (invalid in listOf(0, -1, 0.5, "45", null, 2_147_483_648L)) {
            val payload = mapOf("startsAt" to startsAt.toString(), "durationMinutes" to invalid)
            assertStatus(HttpStatus.BAD_REQUEST, call(HttpMethod.POST, vacancy.schedulePath, vacancy.owner, payload))
        }
        assertEquals(30, schedule(vacancy).single()["durationMinutes"].asInt())
        moveSlotToPast(slot)
        assertStatus(HttpStatus.CONFLICT, call(HttpMethod.PUT, path, vacancy.owner, valid))
    }

    @Test
    fun `candidate confirms the current interval and duration is preserved in booking history`() {
        val vacancy = createVacancy()
        val candidate = addCandidate(vacancy)
        val startsAt = Instant.now().plus(1, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS)
        val published =
            assertSuccess(
                HttpStatus.CREATED,
                call(
                    HttpMethod.POST,
                    vacancy.schedulePath,
                    vacancy.owner,
                    mapOf("startsAt" to startsAt.toString(), "durationMinutes" to 45, "bookingCutoffMinutes" to 60),
                ),
            )
        val slot = published["id"].asLong()
        val durationPath = "${vacancy.schedulePath}/$slot/duration"
        val bookingPath = "${vacancy.availablePath}/$slot/bookings?expectedStartsAt=$startsAt"
        val selected = available(vacancy, candidate).single()
        assertEquals(45, selected["durationMinutes"].asInt())
        assertEquals(startsAt.plus(45, ChronoUnit.MINUTES), Instant.parse(selected["endsAt"].asText()))

        val path = "${vacancy.availablePath}/$slot/bookings"
        for (query in listOf("", "?expectedEndsAt=${selected["endsAt"].asText()}", "?expectedStartsAt=$startsAt")) {
            assertStatus(HttpStatus.BAD_REQUEST, call(HttpMethod.POST, "$path$query", candidate))
        }

        val newDuration = mapOf("durationMinutes" to 60)
        val updated = assertSuccess(HttpStatus.OK, call(HttpMethod.PUT, durationPath, vacancy.owner, newDuration))
        val newEnd = startsAt.plus(60, ChronoUnit.MINUTES)
        assertEquals(newEnd, Instant.parse(updated["endsAt"].asText()))
        assertEquals(published["startsAt"], updated["startsAt"])
        assertEquals(published["bookingCutoffMinutes"], updated["bookingCutoffMinutes"])
        assertEquals(updated, available(vacancy, candidate).single())
        assertStatus(
            HttpStatus.CONFLICT,
            call(
                HttpMethod.POST,
                "$bookingPath&expectedEndsAt=${selected["endsAt"].asText()}",
                candidate,
            ),
        )
        val booking =
            assertSuccess(
                HttpStatus.CREATED,
                call(HttpMethod.POST, "$bookingPath&expectedEndsAt=$newEnd", candidate),
            )
        assertEquals(updated["endsAt"], booking["endsAt"])
        val shorter = mapOf("durationMinutes" to 15)
        assertStatus(HttpStatus.CONFLICT, call(HttpMethod.PUT, durationPath, vacancy.owner, shorter))
        assertStatus(HttpStatus.OK, cancel(booking["id"].asLong(), candidate))
        val shortened = assertSuccess(HttpStatus.OK, call(HttpMethod.PUT, durationPath, vacancy.owner, shorter))
        val shorterEnd = startsAt.plus(15, ChronoUnit.MINUTES)
        assertEquals(shorterEnd, Instant.parse(available(vacancy, candidate).single()["endsAt"].asText()))
        assertEquals(updated["endsAt"], applicantHistory(candidate).single()["endsAt"])

        val nextBooking =
            assertSuccess(
                HttpStatus.CREATED,
                call(HttpMethod.POST, "$bookingPath&expectedEndsAt=$shorterEnd", candidate),
            )
        assertEquals(shortened["endsAt"], nextBooking["endsAt"])
        assertEquals(listOf(updated["endsAt"], shortened["endsAt"]), employerHistory(vacancy).map { it["endsAt"] })

        assertStatus(HttpStatus.OK, cancelByEmployer(vacancy, nextBooking["id"].asLong()))
        assertStatus(HttpStatus.CONFLICT, call(HttpMethod.PUT, durationPath, vacancy.owner, newDuration))
    }

    @Test
    fun `duration edit and confirmation of an old interval cannot both succeed after cancellation`() {
        val vacancy = createVacancy()
        val candidate = addCandidate(vacancy)
        val slot = addSlot(vacancy)
        val first = assertSuccess(HttpStatus.CREATED, book(vacancy, slot, candidate))
        assertStatus(HttpStatus.OK, cancel(first["id"].asLong(), candidate))

        val durationPath = "${vacancy.schedulePath}/$slot/duration"
        val bookingPath = "${vacancy.availablePath}/$slot/bookings?expectedStartsAt=${first["startsAt"].asText()}" +
            "&expectedEndsAt=${first["endsAt"].asText()}"
        val (edit, confirm) =
            concurrently(
                { call(HttpMethod.PUT, durationPath, vacancy.owner, mapOf("durationMinutes" to 45)) },
                { call(HttpMethod.POST, bookingPath, candidate) },
            )
        when (edit.statusCode) {
            HttpStatus.OK -> assertStatus(HttpStatus.CONFLICT, confirm)
            HttpStatus.CONFLICT -> assertEquals(first["endsAt"], assertSuccess(HttpStatus.CREATED, confirm)["endsAt"])
            else -> error("Unexpected duration update response: ${edit.statusCode}")
        }
    }

    @Test
    fun `reject invalid booking cutoffs at publication`() {
        val vacancy = createVacancy()
        val startsAt = Instant.now().plus(30, ChronoUnit.MINUTES).toString()

        for (cutoff in listOf(-1, 0.5, "60", null, 2_147_483_648L, 60)) {
            val payload = mapOf("startsAt" to startsAt, "bookingCutoffMinutes" to cutoff)
            assertStatus(HttpStatus.BAD_REQUEST, call(HttpMethod.POST, vacancy.schedulePath, vacancy.owner, payload))
        }
        assertTrue(schedule(vacancy).isEmpty)
    }

    @Test
    fun `only the owner can change a future slot cutoff and must send an integer`() {
        val vacancy = createVacancy()
        val slot = addSlot(vacancy)
        val otherEmployer = createEmployer()
        val candidate = addCandidate(vacancy)
        val otherVacancy = createVacancy(vacancy.owner)
        val path = "${vacancy.schedulePath}/$slot/booking-cutoff"
        val valid = mapOf("bookingCutoffMinutes" to 60)

        assertStatus(HttpStatus.UNAUTHORIZED, call(HttpMethod.PUT, path, body = valid))
        assertStatus(HttpStatus.FORBIDDEN, call(HttpMethod.PUT, path, candidate, valid))
        assertStatus(HttpStatus.FORBIDDEN, call(HttpMethod.PUT, path, otherEmployer, valid))
        assertStatus(HttpStatus.NOT_FOUND, updateCutoff(otherVacancy, slot, 60))
        assertStatus(HttpStatus.BAD_REQUEST, call(HttpMethod.PUT, path, vacancy.owner, emptyMap()))
        val fractionalCutoff = mapOf("bookingCutoffMinutes" to 0.5)
        assertStatus(HttpStatus.BAD_REQUEST, call(HttpMethod.PUT, path, vacancy.owner, fractionalCutoff))

        moveSlotToPast(slot)
        assertStatus(HttpStatus.CONFLICT, updateCutoff(vacancy, slot, 60))
        assertEquals(0, schedule(vacancy).single()["bookingCutoffMinutes"].asInt())
    }

    @Test
    fun `change cutoff to close or reopen booking without modifying existing bookings`() {
        val vacancy = createVacancy()
        val first = addCandidate(vacancy)
        val second = addCandidate(vacancy)
        val startsAt = Instant.now().plus(30, ChronoUnit.MINUTES).toString()
        val published = assertSuccess(HttpStatus.CREATED, publish(vacancy, startsAt))
        val slot = published["id"].asLong()

        val closed = assertSuccess(HttpStatus.OK, updateCutoff(vacancy, slot, 60))
        for (field in listOf("id", "vacancyId", "startsAt", "endsAt")) {
            assertEquals(published[field], closed[field])
        }
        assertEquals(60, closed["bookingCutoffMinutes"].asInt())
        assertEquals(closed, schedule(vacancy).single())
        assertTrue(available(vacancy, first).isEmpty)
        val conflict = assertSuccess(HttpStatus.CONFLICT, book(vacancy, slot, first))
        assertEquals("Booking for the interview slot has closed", conflict["message"].asText())

        val reopened =
            assertSuccess(
                HttpStatus.OK,
                call(
                    HttpMethod.PUT,
                    "/recruiting${vacancy.schedulePath}/$slot/booking-cutoff",
                    vacancy.owner,
                    mapOf("bookingCutoffMinutes" to 0),
                ),
            )
        assertEquals(published, reopened)
        assertEquals(reopened, available(vacancy, first).single())
        val booking = assertSuccess(HttpStatus.CREATED, book(vacancy, slot, first))

        assertStatus(HttpStatus.OK, updateCutoff(vacancy, slot, 60))
        assertEquals(booking, applicantHistory(first).single())
        assertStatus(HttpStatus.OK, cancel(booking["id"].asLong(), first))
        assertTrue(available(vacancy, second).isEmpty)
        assertStatus(HttpStatus.OK, updateCutoff(vacancy, slot, 0))
        assertStatus(HttpStatus.CREATED, book(vacancy, slot, second))
    }

    @Test
    fun `reschedule an unused slot and require candidates to confirm the new time`() {
        val vacancy = createVacancy()
        val candidate = addCandidate(vacancy)
        val originalStart = Instant.now().plus(1, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS)
        val published =
            assertSuccess(
                HttpStatus.CREATED,
                call(
                    HttpMethod.POST,
                    vacancy.schedulePath,
                    vacancy.owner,
                    mapOf("startsAt" to originalStart.toString(), "bookingCutoffMinutes" to 60),
                ),
            )
        val slot = published["id"].asLong()

        val nearStart = originalStart.minus(23, ChronoUnit.HOURS).minus(30, ChronoUnit.MINUTES)
        assertStatus(HttpStatus.OK, reschedule(vacancy, slot, nearStart))
        assertTrue(available(vacancy, candidate).isEmpty)

        moveSlotToPast(slot)
        val newStart = originalStart.plus(2, ChronoUnit.HOURS)
        val moved =
            assertSuccess(
                HttpStatus.OK,
                call(
                    HttpMethod.PUT,
                    "/recruiting${vacancy.schedulePath}/$slot/start",
                    vacancy.owner,
                    mapOf("startsAt" to newStart.atOffset(ZoneOffset.ofHours(3)).toString()),
                ),
            )
        for (field in listOf("id", "vacancyId", "bookingCutoffMinutes")) {
            assertEquals(published[field], moved[field])
        }
        assertEquals(newStart, Instant.parse(moved["startsAt"].asText()))
        assertEquals(newStart.plus(30, ChronoUnit.MINUTES), Instant.parse(moved["endsAt"].asText()))
        assertEquals(moved, schedule(vacancy).single())
        assertEquals(moved, available(vacancy, candidate).single())

        assertStatus(HttpStatus.CONFLICT, book(vacancy, slot, candidate, published))
        val booked = assertSuccess(HttpStatus.CREATED, book(vacancy, slot, candidate, moved))
        assertEquals(moved["startsAt"], booked["startsAt"])
    }

    @Test
    fun `only the owner can reschedule and earlier bookings stay at their original time`() {
        val vacancy = createVacancy()
        val candidate = addCandidate(vacancy)
        val otherEmployer = createEmployer()
        val otherVacancy = createVacancy(vacancy.owner)
        val slot = addSlot(vacancy)
        val path = "${vacancy.schedulePath}/$slot/start"
        val newStart = Instant.now().plus(2, ChronoUnit.DAYS)
        val payload = mapOf("startsAt" to newStart.toString())

        assertStatus(HttpStatus.UNAUTHORIZED, call(HttpMethod.PUT, path, body = payload))
        assertStatus(HttpStatus.FORBIDDEN, call(HttpMethod.PUT, path, candidate, payload))
        assertStatus(HttpStatus.FORBIDDEN, call(HttpMethod.PUT, path, otherEmployer, payload))
        assertStatus(HttpStatus.NOT_FOUND, reschedule(otherVacancy, slot, newStart))
        assertStatus(HttpStatus.BAD_REQUEST, call(HttpMethod.PUT, path, vacancy.owner, emptyMap()))
        assertStatus(
            HttpStatus.BAD_REQUEST,
            call(
                HttpMethod.PUT,
                path,
                vacancy.owner,
                mapOf("startsAt" to "2026-12-15T14:00:00"),
            ),
        )
        assertStatus(HttpStatus.BAD_REQUEST, reschedule(vacancy, slot, Instant.EPOCH))

        val original = schedule(vacancy).single()
        val booking = assertSuccess(HttpStatus.CREATED, book(vacancy, slot, candidate))
        assertStatus(HttpStatus.CONFLICT, reschedule(vacancy, slot, newStart))
        val cancelled = assertSuccess(HttpStatus.OK, cancel(booking["id"].asLong(), candidate))
        assertStatus(HttpStatus.CONFLICT, reschedule(vacancy, slot, newStart))
        assertEquals(original, schedule(vacancy).single())
        assertEquals(cancelled, applicantHistory(candidate).single())
    }

    @Test
    fun `rescheduling and booking the original time cannot both succeed concurrently`() {
        val vacancy = createVacancy()
        val candidate = addCandidate(vacancy)
        val slot = addSlot(vacancy)
        val selected = available(vacancy, candidate).single()
        val oldStart = Instant.parse(selected["startsAt"].asText())
        val newStart = oldStart.plus(1, ChronoUnit.HOURS)

        val (booking, move) =
            concurrently(
                { book(vacancy, slot, candidate, selected) },
                { reschedule(vacancy, slot, newStart) },
            )

        val stored = schedule(vacancy).single()
        if (booking.statusCode == HttpStatus.CREATED) {
            assertStatus(HttpStatus.CONFLICT, move)
            assertEquals(oldStart, Instant.parse(stored["startsAt"].asText()))
            assertEquals(stored["startsAt"], applicantHistory(candidate).single()["startsAt"])
        } else {
            assertStatus(HttpStatus.CONFLICT, booking)
            assertStatus(HttpStatus.OK, move)
            assertEquals(newStart, Instant.parse(stored["startsAt"].asText()))
            assertTrue(applicantHistory(candidate).isEmpty)
        }
    }

    @Test
    fun `only the owner can delete unused slots from both schedules`() {
        val vacancy = createVacancy()
        val candidate = addCandidate(vacancy)
        val otherEmployer = createEmployer()
        val otherVacancy = createVacancy(vacancy.owner)
        val slot = addSlot(vacancy)
        val pastSlot = addSlot(vacancy)
        moveSlotToPast(pastSlot)
        val path = "${vacancy.schedulePath}/$slot"
        val selected = available(vacancy, candidate).single()
        assertEquals(slot, selected["id"].asLong())

        assertStatus(HttpStatus.UNAUTHORIZED, call(HttpMethod.DELETE, path))
        assertStatus(HttpStatus.FORBIDDEN, call(HttpMethod.DELETE, path, candidate))
        assertStatus(HttpStatus.FORBIDDEN, call(HttpMethod.DELETE, path, otherEmployer))
        assertStatus(HttpStatus.NOT_FOUND, deleteSlot(otherVacancy, slot))

        val deleted = call(HttpMethod.DELETE, "/recruiting$path", vacancy.owner)
        assertStatus(HttpStatus.NO_CONTENT, deleted)
        assertNull(deleted.body)
        assertEquals(pastSlot, schedule(vacancy).single()["id"].asLong())
        assertTrue(available(vacancy, candidate).isEmpty)
        assertStatus(HttpStatus.NOT_FOUND, book(vacancy, slot, candidate, selected))
        assertStatus(HttpStatus.NOT_FOUND, deleteSlot(vacancy, slot))

        assertStatus(HttpStatus.NO_CONTENT, deleteSlot(vacancy, pastSlot))
        assertTrue(schedule(vacancy).isEmpty)
    }

    @Test
    fun `reject deleting a slot with an active or cancelled booking`() {
        val vacancy = createVacancy()
        val candidate = addCandidate(vacancy)
        val slot = addSlot(vacancy)
        val originalSlot = schedule(vacancy).single()
        val booking = assertSuccess(HttpStatus.CREATED, book(vacancy, slot, candidate))

        assertStatus(HttpStatus.CONFLICT, deleteSlot(vacancy, slot))
        val cancelled = assertSuccess(HttpStatus.OK, cancel(booking["id"].asLong(), candidate))
        assertStatus(HttpStatus.CONFLICT, deleteSlot(vacancy, slot))
        assertEquals(originalSlot, schedule(vacancy).single())
        assertEquals(cancelled, employerHistory(vacancy).single())
        assertEquals(cancelled, applicantHistory(candidate).single())
    }

    @Test
    fun `deleting and booking a slot cannot both succeed concurrently`() {
        val vacancy = createVacancy()
        val candidate = addCandidate(vacancy)
        val slot = addSlot(vacancy)

        val selected = available(vacancy, candidate).single()
        val (booking, deletion) =
            concurrently(
                { book(vacancy, slot, candidate, selected) },
                { deleteSlot(vacancy, slot) },
            )

        if (booking.statusCode == HttpStatus.CREATED) {
            assertStatus(HttpStatus.CONFLICT, deletion)
            assertEquals(slot, schedule(vacancy).single()["id"].asLong())
            assertEquals(booking.body, applicantHistory(candidate).single())
        } else {
            assertStatus(HttpStatus.NOT_FOUND, booking)
            assertStatus(HttpStatus.NO_CONTENT, deletion)
            assertTrue(schedule(vacancy).isEmpty)
            assertTrue(applicantHistory(candidate).isEmpty)
        }
    }

    @Test
    fun `close booking for a single slot and still allow cancellation before the start`(
        @Autowired slots: InterviewSlotRepository,
    ) {
        val vacancy = createVacancy()
        val first = addCandidate(vacancy)
        val second = addCandidate(vacancy)
        val startsAt = Instant.now().plus(2, ChronoUnit.HOURS).truncatedTo(ChronoUnit.SECONDS)
        val limitedSlot =
            assertSuccess(
                HttpStatus.CREATED,
                call(
                    HttpMethod.POST,
                    vacancy.schedulePath,
                    vacancy.owner,
                    mapOf("startsAt" to startsAt.toString(), "bookingCutoffMinutes" to 60),
                ),
            )
        val limitedId = limitedSlot["id"].asLong()
        val defaultId = assertSuccess(HttpStatus.CREATED, publish(vacancy, startsAt.toString()))["id"].asLong()
        val cutoff = startsAt.minus(60, ChronoUnit.MINUTES)

        assertEquals(60, limitedSlot["bookingCutoffMinutes"].asInt())
        assertEquals(limitedSlot, available(vacancy, first).first())
        assertEquals(
            listOf(limitedId, defaultId),
            slots
                .findAvailable(vacancy.id, first, cutoff.minus(1, ChronoUnit.MICROS))
                .map { it.id },
        )
        assertEquals(listOf(defaultId), slots.findAvailable(vacancy.id, first, cutoff).map { it.id })
        val booking = assertSuccess(HttpStatus.CREATED, book(vacancy, limitedId, first))

        assertEquals(
            2,
            jdbc.update(
                "update interview_slot set starts_at = now() + interval '30 minutes' where vacancy_id = ?",
                vacancy.id,
            ),
        )
        assertStatus(HttpStatus.OK, cancel(booking["id"].asLong(), first))
        assertEquals(listOf(limitedId, defaultId), schedule(vacancy).map { it["id"].asLong() })
        assertEquals(listOf(defaultId), available(vacancy, second).map { it["id"].asLong() })
        assertStatus(HttpStatus.CONFLICT, book(vacancy, limitedId, second))
        assertStatus(HttpStatus.CREATED, book(vacancy, defaultId, second))
    }

    @Test
    fun `only the owner can discover the applicants and resumes for a vacancy`() {
        val vacancy = createVacancy()
        val other = createVacancy()
        val path = "/employer/vacancy/${vacancy.id}/responses"
        assertTrue(assertSuccess(HttpStatus.OK, call(HttpMethod.GET, path, vacancy.owner)).isEmpty)

        val first = addCandidate(vacancy, ResponseStatus.WAITING)
        val second = addCandidate(vacancy)
        addCandidate(other)
        val profile = mapOf("newUsername" to "First", "newResumeContent" to "First resume")
        assertStatus(HttpStatus.OK, call(HttpMethod.POST, "/applicant/$first", first, profile))

        val responses = assertSuccess(HttpStatus.OK, call(HttpMethod.GET, path, vacancy.owner))
        assertEquals(listOf(first, second), responses.map { it["applicantId"].asLong() })
        assertEquals("First", responses[0]["username"].asText())
        assertEquals("First resume", responses[0]["resumeContent"].asText())
        assertEquals("WAITING", responses[0]["responseStatus"].asText())
        assertTrue(responses[1]["resumeContent"].isNull)
        assertEquals("APPROVED", responses[1]["responseStatus"].asText())

        assertStatus(HttpStatus.UNAUTHORIZED, call(HttpMethod.GET, path))
        assertStatus(HttpStatus.FORBIDDEN, call(HttpMethod.GET, path, first))
        assertStatus(HttpStatus.FORBIDDEN, call(HttpMethod.GET, path, other.owner))
        assertStatus(HttpStatus.NOT_FOUND, call(HttpMethod.GET, "/employer/vacancy/0/responses", vacancy.owner))
    }

    @Test
    fun `require candidate profile and own approval and match the slot vacancy`() {
        val vacancy = createVacancy()
        val unrelatedVacancy = createVacancy(vacancy.owner)
        val slot = addSlot(vacancy)
        val unrelatedSlot = addSlot(unrelatedVacancy)
        val candidate = addCandidate(vacancy, ResponseStatus.WAITING)
        val candidateWithoutResponse = createApplicant()

        for (userId in listOf(vacancy.owner, candidateWithoutResponse, candidate)) {
            assertStatus(HttpStatus.FORBIDDEN, call(HttpMethod.GET, vacancy.availablePath, userId))
            assertStatus(HttpStatus.FORBIDDEN, book(vacancy, slot, userId))
        }
        assertStatus(HttpStatus.FORBIDDEN, call(HttpMethod.GET, APPLICANT_HISTORY, vacancy.owner))
        assertStatus(HttpStatus.FORBIDDEN, cancel(0L, vacancy.owner))
        assertStatus(HttpStatus.OK, feedback(vacancy, candidate, ResponseStatus.DECLINED))
        assertStatus(HttpStatus.FORBIDDEN, call(HttpMethod.GET, vacancy.availablePath, candidate))
        assertStatus(HttpStatus.FORBIDDEN, book(vacancy, slot, candidate))

        assertStatus(HttpStatus.OK, feedback(vacancy, candidate, ResponseStatus.APPROVED))
        assertStatus(HttpStatus.NOT_FOUND, book(vacancy, unrelatedSlot, candidate, schedule(unrelatedVacancy).single()))
        assertEquals(listOf(slot), available(vacancy, candidate).map { it["id"].asLong() })
    }

    @Test
    fun `deny interview operations when the stored role does not match the route`() {
        val vacancy = createVacancy()
        val employer = vacancy.owner
        jdbc.update("insert into applicant (id) values (?)", employer)
        jdbc.update(
            "insert into vacancy_response (applicant_id, vacancy_id, response_status) values (?, ?, 1)",
            employer,
            vacancy.id,
        )
        val slot = addSlot(vacancy)
        val candidate = addCandidate(vacancy)
        val booking = assertSuccess(HttpStatus.CREATED, book(vacancy, slot, candidate))["id"].asLong()

        assertStatus(HttpStatus.FORBIDDEN, call(HttpMethod.GET, vacancy.availablePath, employer))
        assertStatus(HttpStatus.FORBIDDEN, book(vacancy, slot, employer))
        assertStatus(HttpStatus.FORBIDDEN, call(HttpMethod.GET, APPLICANT_HISTORY, employer))
        assertStatus(HttpStatus.FORBIDDEN, cancel(booking, employer))

        jdbc.update("insert into employer (id) values (?)", candidate)
        val otherVacancy =
            VacancyFixture(
                requireNotNull(
                    jdbc.queryForObject(
                        "insert into vacancy (employer_id, title, salary) values (?, 'Other vacancy', 100) returning id",
                        Long::class.java,
                        candidate,
                    ),
                ),
                candidate,
            )
        assertStatus(HttpStatus.FORBIDDEN, call(HttpMethod.GET, otherVacancy.schedulePath, candidate))
        assertStatus(HttpStatus.FORBIDDEN, call(HttpMethod.GET, otherVacancy.historyPath, candidate))
        assertStatus(HttpStatus.FORBIDDEN, publish(otherVacancy, Instant.now().plus(1, ChronoUnit.DAYS).toString()))
    }

    @Test
    fun `two candidates sending simultaneous HTTP requests can book a slot only once`() {
        val vacancy = createVacancy()
        val slot = addSlot(vacancy)
        val first = addCandidate(vacancy)
        val second = addCandidate(vacancy)

        val responses = concurrently({ book(vacancy, slot, first) }, { book(vacancy, slot, second) })

        assertEquals(listOf(201, 409), responses.map { it.statusCode.value() }.sorted())
        val onlyBooking = employerHistory(vacancy).single()
        assertEquals(slot, onlyBooking["slotId"].asLong())
        assertTrue(onlyBooking["applicantId"].asLong() in setOf(first, second))
    }

    @Test
    fun `one response can book only one of two slots requested simultaneously over HTTP`() {
        val vacancy = createVacancy()
        val first = addSlot(vacancy)
        val second = addSlot(vacancy)
        val candidate = addCandidate(vacancy)

        val responses = concurrently({ book(vacancy, first, candidate) }, { book(vacancy, second, candidate) })

        assertEquals(listOf(201, 409), responses.map { it.statusCode.value() }.sorted())
        val onlyBooking = applicantHistory(candidate).single()
        assertTrue(onlyBooking["slotId"].asLong() in setOf(first, second))
        assertTrue(available(vacancy, candidate).isEmpty)
    }

    @Test
    fun `cancel only own future booking and preserve history while freeing the slot`() {
        val vacancy = createVacancy()
        val slot = addSlot(vacancy)
        val first = addCandidate(vacancy)
        val second = addCandidate(vacancy)
        val booking = assertSuccess(HttpStatus.CREATED, book(vacancy, slot, first))
        val bookingId = booking["id"].asLong()

        assertTrue(booking["cancelledAt"].isNull)
        assertTrue(available(vacancy, second).isEmpty)
        assertTrue(applicantHistory(second).isEmpty)
        assertStatus(HttpStatus.NOT_FOUND, cancel(bookingId, second))

        val cancelled = assertSuccess(HttpStatus.OK, cancel(bookingId, first))
        assertTrue(!cancelled["cancelledAt"].isNull)
        assertEquals(cancelled, applicantHistory(first).single())
        assertEquals(slot, available(vacancy, second).single()["id"].asLong())
        assertStatus(HttpStatus.CONFLICT, cancel(bookingId, first))
        val rebooked = assertSuccess(HttpStatus.CREATED, book(vacancy, slot, second))
        assertEquals(listOf(cancelled, rebooked), employerHistory(vacancy).toList())
        assertEquals(listOf(rebooked), applicantHistory(second).toList())
    }

    @Test
    fun `employer cancellation is visible in candidate history and closes the slot`() {
        val vacancy = createVacancy()
        val slot = addSlot(vacancy)
        val alternativeSlot = addSlot(vacancy)
        val first = addCandidate(vacancy)
        val second = addCandidate(vacancy)
        val firstBooking = assertSuccess(HttpStatus.CREATED, book(vacancy, slot, first))
        val firstCancelled = assertSuccess(HttpStatus.OK, cancel(firstBooking["id"].asLong(), first))
        val secondBooking = assertSuccess(HttpStatus.CREATED, book(vacancy, slot, second))
        val secondBookingId = secondBooking["id"].asLong()

        assertStatus(HttpStatus.CONFLICT, cancelByEmployer(vacancy, firstBooking["id"].asLong()))
        val cancelled =
            assertSuccess(
                HttpStatus.OK,
                call(
                    HttpMethod.DELETE,
                    "/recruiting${vacancy.historyPath}/$secondBookingId",
                    vacancy.owner,
                ),
            )
        assertTrue(cancelled["cancelledByEmployer"].asBoolean())
        assertEquals(false, firstCancelled["cancelledByEmployer"].asBoolean())
        assertTrue(!cancelled["cancelledAt"].isNull)
        for (field in listOf("id", "slotId", "vacancyId", "applicantId", "startsAt", "endsAt", "bookedAt")) {
            assertEquals(secondBooking[field], cancelled[field])
        }
        assertEquals(firstCancelled, applicantHistory(first).single())
        assertEquals(cancelled, applicantHistory(second).single())
        assertEquals(listOf(firstCancelled, cancelled), employerHistory(vacancy).toList())
        val cancelledSlot = schedule(vacancy).single { it["id"].asLong() == slot }
        assertEquals(cancelled["cancelledAt"], cancelledSlot["cancelledAt"])
        assertEquals(listOf(alternativeSlot), available(vacancy, second).map { it["id"].asLong() })
        assertStatus(HttpStatus.CONFLICT, book(vacancy, slot, first))
        assertStatus(HttpStatus.CONFLICT, updateCutoff(vacancy, slot, 0))
        assertStatus(HttpStatus.CONFLICT, cancelByEmployer(vacancy, secondBookingId))
        assertStatus(HttpStatus.CREATED, book(vacancy, alternativeSlot, second))
    }

    @Test
    fun `only the owner can cancel an active booking in the vacancy before it starts`() {
        val vacancy = createVacancy()
        val otherVacancy = createVacancy(vacancy.owner)
        val otherEmployer = createEmployer()
        val candidate = addCandidate(vacancy)
        val slot = addSlot(vacancy)
        val bookingId = assertSuccess(HttpStatus.CREATED, book(vacancy, slot, candidate))["id"].asLong()
        val path = "${vacancy.historyPath}/$bookingId"

        assertStatus(HttpStatus.UNAUTHORIZED, call(HttpMethod.DELETE, path))
        assertStatus(HttpStatus.FORBIDDEN, call(HttpMethod.DELETE, path, candidate))
        assertStatus(HttpStatus.FORBIDDEN, call(HttpMethod.DELETE, path, otherEmployer))
        assertStatus(HttpStatus.NOT_FOUND, cancelByEmployer(otherVacancy, bookingId))
        moveSlotToPast(slot)
        assertStatus(HttpStatus.CONFLICT, cancelByEmployer(vacancy, bookingId))
        assertTrue(applicantHistory(candidate).single()["cancelledAt"].isNull)
        assertTrue(schedule(vacancy).single()["cancelledAt"].isNull)
    }

    @Test
    fun `applicant and employer cannot both cancel the same booking concurrently`() {
        val vacancy = createVacancy()
        val slot = addSlot(vacancy)
        val candidate = addCandidate(vacancy)
        val bookingId = assertSuccess(HttpStatus.CREATED, book(vacancy, slot, candidate))["id"].asLong()

        val (employer, applicant) =
            concurrently(
                { cancelByEmployer(vacancy, bookingId) },
                { cancel(bookingId, candidate) },
            )

        assertEquals(listOf(200, 409), listOf(employer.statusCode.value(), applicant.statusCode.value()).sorted())
        val cancelled = applicantHistory(candidate).single()
        assertEquals(employer.statusCode == HttpStatus.OK, cancelled["cancelledByEmployer"].asBoolean())
        assertEquals(
            if (employer.statusCode == HttpStatus.OK) emptyList() else listOf(slot),
            available(vacancy, candidate).map { it["id"].asLong() },
        )
    }

    @Test
    fun `guard legacy status and delete operations for future and past uncancelled bookings`() {
        val vacancy = createVacancy()
        val slot = addSlot(vacancy)
        val first = addCandidate(vacancy)
        val second = addCandidate(vacancy)
        val booking = assertSuccess(HttpStatus.CREATED, book(vacancy, slot, first))

        assertStatus(HttpStatus.OK, feedback(vacancy, first, ResponseStatus.APPROVED))
        assertStatus(HttpStatus.CONFLICT, feedback(vacancy, first, ResponseStatus.DECLINED))
        assertStatus(HttpStatus.CONFLICT, respond(vacancy, first))
        assertStatus(HttpStatus.CONFLICT, delete(vacancy))

        moveSlotToPast(slot)
        assertStatus(HttpStatus.CONFLICT, cancel(booking["id"].asLong(), first))
        assertStatus(HttpStatus.CONFLICT, book(vacancy, slot, second))
        assertStatus(HttpStatus.CONFLICT, feedback(vacancy, first, ResponseStatus.DECLINED))
        assertStatus(HttpStatus.CONFLICT, respond(vacancy, first))
        assertStatus(HttpStatus.CONFLICT, delete(vacancy))
        assertTrue(employerHistory(vacancy).single()["cancelledAt"].isNull)
    }

    @Test
    fun `allow legacy status changes after cancellation and cascade deletion only without history`() {
        val vacancy = createVacancy()
        val candidate = addCandidate(vacancy)
        val booking = assertSuccess(HttpStatus.CREATED, book(vacancy, addSlot(vacancy), candidate))

        assertStatus(HttpStatus.OK, cancel(booking["id"].asLong(), candidate))
        assertStatus(HttpStatus.OK, feedback(vacancy, candidate, ResponseStatus.DECLINED))
        assertStatus(HttpStatus.OK, respond(vacancy, candidate))
        assertStatus(HttpStatus.FORBIDDEN, call(HttpMethod.GET, vacancy.availablePath, candidate))
        assertStatus(HttpStatus.CONFLICT, delete(vacancy))

        val empty = createVacancy(vacancy.owner)
        addCandidate(empty)
        val emptySlot = addSlot(empty)
        assertStatus(HttpStatus.OK, delete(empty))
        assertStatus(HttpStatus.OK, delete(empty))
        assertEquals(
            0,
            jdbc.queryForObject("select count(*) from interview_slot where id = ?", Int::class.java, emptySlot),
        )
    }

    @Test
    fun `serialize booking against concurrent feedback repeated response and vacancy deletion`() {
        val mutations =
            listOf<(VacancyFixture, Long) -> ResponseEntity<JsonNode>>(
                { vacancy, candidate -> feedback(vacancy, candidate, ResponseStatus.DECLINED) },
                { vacancy, candidate -> respond(vacancy, candidate) },
                { vacancy, _ -> delete(vacancy) },
            )
        val rejectedBookingStatuses = listOf(HttpStatus.FORBIDDEN, HttpStatus.FORBIDDEN, HttpStatus.NOT_FOUND)

        for ((mutate, rejectedBooking) in mutations.zip(rejectedBookingStatuses)) {
            val vacancy = createVacancy()
            val candidate = addCandidate(vacancy)
            val slot = addSlot(vacancy)

            val selected = available(vacancy, candidate).single()
            val (booking, mutation) = concurrently(
                { book(vacancy, slot, candidate, selected) },
                { mutate(vacancy, candidate) },
            )

            if (booking.statusCode == HttpStatus.CREATED) {
                assertStatus(HttpStatus.CONFLICT, mutation)
                assertEquals(1, employerHistory(vacancy).size())
            } else {
                assertStatus(HttpStatus.OK, mutation)
                assertStatus(rejectedBooking, booking)
                assertTrue(applicantHistory(candidate).isEmpty)
            }
        }
    }

    @Test
    fun `profile read sees one snapshot when the first resume and name change together`(
        @Autowired applicants: ApplicantService,
        @Autowired transactions: TransactionTemplate,
        @Autowired entityManager: EntityManager,
    ) {
        val id = createApplicant()
        val path = "/applicant/$id"
        val changes = mapOf("newUsername" to "Updated name", "newResumeContent" to "First resume")
        var statements = 0
        val observed =
            transactions.execute {
                entityManager.unwrap(Session::class.java).addEventListeners(
                    object : BaseSessionEventListener() {
                        override fun jdbcExecuteStatementEnd() {
                            statements++
                            if (statements == 1) assertStatus(HttpStatus.OK, call(HttpMethod.POST, path, id, changes))
                        }
                    },
                )
                DtoConverter.convertToDto(applicants.getProfile(id))
            }
        assertEquals("Candidate", assertNotNull(observed).username)
        assertNull(observed.resume)
        assertEquals(1, statements)

        val committed = assertSuccess(HttpStatus.OK, call(HttpMethod.GET, path, id))
        assertEquals("Updated name", committed["username"].asText())
        assertEquals("First resume", committed["resume"]["content"].asText())
        assertEquals(id, committed["resume"]["applicantId"].asLong())

        val missing = seedAccount(AccountRole.APPLICANT)
        val error = call(HttpMethod.GET, "/recruiting/applicant/$missing", missing)
        assertStatus(HttpStatus.NOT_FOUND, error)
        assertEquals("Applicant with id $missing not found", error.body?.get("message")?.asText())
    }

    @Test
    fun `concurrent profile changes retain independent fields and the first resume`() {
        val id = createApplicant()
        val path = "/applicant/$id"

        fun update(
            field: String,
            value: String,
        ) = call(HttpMethod.POST, path, id, mapOf(field to value))
        concurrently(
            { update("newUsername", "Updated name") },
            { update("newAdditionalInfo", "Updated info") },
        ).forEach { assertStatus(HttpStatus.OK, it) }
        val profile = assertSuccess(HttpStatus.OK, call(HttpMethod.GET, path, id))
        assertEquals("Updated name", profile["username"].asText())
        assertEquals("Updated info", profile["additionalInfo"].asText())

        concurrently(
            { call(HttpMethod.POST, "/applicant/create", id, mapOf("id" to id, "username" to "New name")) },
            { update("newResumeContent", "First resume") },
        ).forEach { assertStatus(HttpStatus.OK, it) }
        assertEquals(
            mapOf("username" to "New name", "content" to "First resume"),
            jdbc.queryForMap(
                "select a.username, r.content from applicant a join resume r on r.applicant_id = a.id where a.id = ?",
                id,
            ),
        )
    }

    @Test
    fun `concurrent vacancy updates retain both optional fields and check the owner`() {
        val vacancy = createVacancy()
        val base = mapOf("title" to "Updated", "salary" to 0)

        fun update(
            id: Long,
            owner: Long,
            fields: Map<String, Any>,
        ) = call(HttpMethod.POST, "/employer/vacancy/update/$id", owner, base + fields)

        assertStatus(HttpStatus.FORBIDDEN, update(vacancy.id, createEmployer(), emptyMap()))
        assertStatus(HttpStatus.NOT_FOUND, update(0L, vacancy.owner, emptyMap()))
        concurrently(
            { update(vacancy.id, vacancy.owner, mapOf("requirements" to "New requirements")) },
            { update(vacancy.id, vacancy.owner, mapOf("additionalInfo" to "New information")) },
        ).forEach { assertStatus(HttpStatus.OK, it) }
        assertEquals(
            mapOf("requirements" to "New requirements", "additional_info" to "New information"),
            jdbc.queryForMap("select requirements, additional_info from vacancy where id = ?", vacancy.id),
        )
    }

    @Test
    fun `duplicate registration on fresh PostgreSQL creates one account and one profile`() {
        assertConcurrentRegistration(restTemplate, jdbc)
    }

    @Test
    fun `fresh PostgreSQL applies migrations and enforces compound keys and partial uniqueness`() {
        assertEquals(
            listOf(
                "fk__resume__applicant_id",
                "fk__vacancy__employer_id",
                "fk__vacancy_response__applicant_id",
                "fk__vacancy_response__vacancy_id",
                "uq__resume__applicant_id",
            ),
            jdbc.queryForList(
                """
                select conname from pg_constraint
                where conrelid in (
                    'applicant'::regclass, 'resume'::regclass, 'vacancy'::regclass, 'vacancy_response'::regclass
                ) and contype in ('f', 'u')
                order by conname
                """.trimIndent(),
                String::class.java,
            ),
        )
        val vacancy = createVacancy()
        val otherVacancy = createVacancy(vacancy.owner)
        val firstSlot = addSlot(vacancy)
        val secondSlot = addSlot(vacancy)
        val first = addCandidate(vacancy)
        val second = addCandidate(vacancy)
        val booking = assertSuccess(HttpStatus.CREATED, book(vacancy, firstSlot, first))

        val invalidDuration =
            assertFailsWith<DataIntegrityViolationException> {
                jdbc.update("update interview_slot set duration_minutes = 0 where id = ?", firstSlot)
            }
        assertTrue(
            invalidDuration.mostSpecificCause.message
                .orEmpty()
                .contains("ck_interview_slot_duration_positive"),
        )
        val invalidBookingDuration =
            assertFailsWith<DataIntegrityViolationException> {
                jdbc.update("update interview_booking set duration_minutes = 0 where id = ?", booking["id"].asLong())
            }
        assertTrue(
            invalidBookingDuration.mostSpecificCause.message
                .orEmpty()
                .contains("ck_interview_booking_duration_positive"),
        )
        val invalidCutoff =
            assertFailsWith<DataIntegrityViolationException> {
                jdbc.update("update interview_slot set booking_cutoff_minutes = -1 where id = ?", firstSlot)
            }
        assertTrue(
            invalidCutoff.mostSpecificCause.message
                .orEmpty()
                .contains("ck_interview_slot_booking_cutoff"),
        )
        val invalidCancellation =
            assertFailsWith<DataIntegrityViolationException> {
                jdbc.update(
                    "update interview_booking set cancelled_by_employer = true where id = ?",
                    booking["id"].asLong(),
                )
            }
        assertTrue(
            invalidCancellation.mostSpecificCause.message
                .orEmpty()
                .contains("ck_interview_booking_employer_cancellation"),
        )
        assertDatabaseConflict("uq_interview_booking_active_slot", firstSlot, second, vacancy.id)
        assertDatabaseConflict("uq_interview_booking_active_response", secondSlot, first, vacancy.id)
        assertDatabaseConflict("fk_interview_booking_slot", addSlot(otherVacancy), second, vacancy.id)
        assertDatabaseConflict("fk_interview_booking_response", secondSlot, createApplicant(), vacancy.id)

        assertStatus(HttpStatus.OK, cancel(booking["id"].asLong(), first))
        assertEquals(1, insertBooking(firstSlot, first, vacancy.id))
    }

    @Test
    fun `one applicant cannot book overlapping interviews across vacancies concurrently`() {
        val first = createVacancy()
        val second = createVacancy()
        val candidate = addCandidate(first)
        assertStatus(HttpStatus.OK, respond(second, candidate))
        assertStatus(HttpStatus.OK, feedback(second, candidate, ResponseStatus.APPROVED))
        val start = Instant.now().plus(1, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS)
        val firstSlot = assertSuccess(HttpStatus.CREATED, publish(first, start.toString()))["id"].asLong()
        val secondStart = start.plus(15, ChronoUnit.MINUTES)
        val secondSlot = assertSuccess(HttpStatus.CREATED, publish(second, secondStart.toString()))["id"].asLong()

        val results =
            concurrently(
                { book(first, firstSlot, candidate) },
                { book(second, secondSlot, candidate) },
            )
        assertEquals(listOf(201, 409), results.map { it.statusCode.value() }.sorted())
        val winner = applicantHistory(candidate).single()
        val firstWon = winner["slotId"].asLong() == firstSlot
        val (vacancy, slot) = if (firstWon) second to secondSlot else first to firstSlot
        assertTrue(available(vacancy, candidate).isEmpty)
        assertStatus(HttpStatus.CONFLICT, book(vacancy, slot, candidate))

        val adjacentStart = Instant.parse(winner["endsAt"].asText())
        assertStatus(HttpStatus.OK, reschedule(vacancy, slot, adjacentStart))
        assertEquals(slot, available(vacancy, candidate).single()["id"].asLong())
        assertStatus(HttpStatus.CREATED, book(vacancy, slot, candidate))
        assertEquals(2, applicantHistory(candidate).size())
    }

    private fun assertDatabaseConflict(
        name: String,
        slotId: Long,
        applicantId: Long,
        vacancyId: Long,
    ) {
        val exception =
            assertFailsWith<DataIntegrityViolationException> { insertBooking(slotId, applicantId, vacancyId) }
        assertTrue(
            exception.mostSpecificCause.message
                .orEmpty()
                .contains(name),
        )
    }

    private fun insertBooking(
        slotId: Long,
        applicantId: Long,
        vacancyId: Long,
    ): Int =
        jdbc.update(
            "insert into interview_booking (slot_id, applicant_id, vacancy_id, duration_minutes) values (?, ?, ?, 30)",
            slotId,
            applicantId,
            vacancyId,
        )

    private fun moveSlotToPast(slot: Long) {
        assertEquals(
            1,
            jdbc.update("update interview_slot set starts_at = now() - interval '1 hour' where id = ?", slot),
        )
    }

    private fun createEmployer(): Long {
        val id = seedAccount(AccountRole.EMPLOYER)
        assertStatus(
            HttpStatus.OK,
            call(
                HttpMethod.POST,
                "/employer/create",
                id,
                mapOf(
                    "id" to id,
                    "companyName" to "Example",
                ),
            ),
        )
        return id
    }

    private fun createVacancy(owner: Long = createEmployer()): VacancyFixture {
        val response =
            call(
                HttpMethod.POST,
                "/employer/vacancy/create/$owner",
                owner,
                mapOf("title" to "Interview vacancy", "salary" to 100_000),
            )
        return VacancyFixture(assertSuccess(HttpStatus.OK, response)["id"].asLong(), owner)
    }

    private fun createApplicant(): Long {
        val id = seedAccount(AccountRole.APPLICANT)
        assertStatus(
            HttpStatus.OK,
            call(
                HttpMethod.POST,
                "/applicant/create",
                id,
                mapOf(
                    "id" to id,
                    "username" to "Candidate",
                ),
            ),
        )
        return id
    }

    private fun seedAccount(role: AccountRole): Long {
        val id = nextUserId.incrementAndGet()
        jdbc.update(
            "insert into users (id, email, password, type) values (?, ?, 'test fixture', cast(? as account_role))",
            id,
            email(id),
            role.name,
        )
        roles[id] = role
        return id
    }

    private fun email(id: Long) = "account-$id@example.test"

    private fun addCandidate(
        vacancy: VacancyFixture,
        status: ResponseStatus = ResponseStatus.APPROVED,
    ): Long {
        val candidate = createApplicant()
        assertStatus(HttpStatus.OK, respond(vacancy, candidate))
        if (status != ResponseStatus.WAITING) {
            assertStatus(HttpStatus.OK, feedback(vacancy, candidate, status))
        }
        return candidate
    }

    private fun addSlot(vacancy: VacancyFixture): Long {
        val future = Instant.now().plus(1, ChronoUnit.DAYS)
        return assertSuccess(HttpStatus.CREATED, publish(vacancy, future.toString()))["id"].asLong()
    }

    private fun publish(
        vacancy: VacancyFixture,
        startsAt: String,
        userId: Long = vacancy.owner,
    ) = call(HttpMethod.POST, vacancy.schedulePath, userId, mapOf("startsAt" to startsAt))

    private fun updateCutoff(
        vacancy: VacancyFixture,
        slot: Long,
        cutoff: Int,
    ) = call(
        HttpMethod.PUT,
        "${vacancy.schedulePath}/$slot/booking-cutoff",
        vacancy.owner,
        mapOf("bookingCutoffMinutes" to cutoff),
    )

    private fun schedule(vacancy: VacancyFixture) =
        assertSuccess(HttpStatus.OK, call(HttpMethod.GET, vacancy.schedulePath, vacancy.owner))

    private fun available(
        vacancy: VacancyFixture,
        applicant: Long,
    ) = assertSuccess(HttpStatus.OK, call(HttpMethod.GET, vacancy.availablePath, applicant))

    private fun reschedule(
        vacancy: VacancyFixture,
        slot: Long,
        startsAt: Instant,
    ) = call(
        HttpMethod.PUT,
        "${vacancy.schedulePath}/$slot/start",
        vacancy.owner,
        mapOf("startsAt" to startsAt.toString()),
    )

    private fun deleteSlot(
        vacancy: VacancyFixture,
        slot: Long,
    ) = call(HttpMethod.DELETE, "${vacancy.schedulePath}/$slot", vacancy.owner)

    private fun book(
        vacancy: VacancyFixture,
        slot: Long,
        applicant: Long,
        selected: JsonNode = schedule(vacancy).single { it["id"].asLong() == slot },
    ): ResponseEntity<JsonNode> {
        val query = "?expectedStartsAt=${selected["startsAt"].asText()}&expectedEndsAt=${selected["endsAt"].asText()}"
        return call(HttpMethod.POST, "${vacancy.availablePath}/$slot/bookings$query", applicant)
    }

    private fun cancel(
        booking: Long,
        applicant: Long,
    ) = call(HttpMethod.DELETE, "$APPLICANT_HISTORY/$booking", applicant)

    private fun cancelByEmployer(
        vacancy: VacancyFixture,
        booking: Long,
    ) = call(HttpMethod.DELETE, "${vacancy.historyPath}/$booking", vacancy.owner)

    private fun applicantHistory(applicant: Long) =
        assertSuccess(HttpStatus.OK, call(HttpMethod.GET, APPLICANT_HISTORY, applicant))

    private fun employerHistory(vacancy: VacancyFixture) =
        assertSuccess(HttpStatus.OK, call(HttpMethod.GET, vacancy.historyPath, vacancy.owner))

    private fun respond(
        vacancy: VacancyFixture,
        applicant: Long,
    ) = call(HttpMethod.PUT, "/applicant/respond/$applicant/${vacancy.id}", applicant)

    private fun feedback(
        vacancy: VacancyFixture,
        applicant: Long,
        status: ResponseStatus,
    ) = call(HttpMethod.PUT, "/employer/feedback/${vacancy.owner}/${vacancy.id}/$applicant/$status", vacancy.owner)

    private fun delete(vacancy: VacancyFixture) =
        call(HttpMethod.DELETE, "/employer/vacancy/delete/${vacancy.id}", vacancy.owner)

    private fun call(
        method: HttpMethod,
        path: String,
        userId: Long? = null,
        body: Map<String, Any?>? = null,
    ): ResponseEntity<JsonNode> {
        val headers =
            HttpHeaders().apply {
                if (userId != null) setBearerAuth(tokens.issue(email(userId), roles.getValue(userId)))
                if (body != null) contentType = MediaType.APPLICATION_JSON
            }
        return restTemplate.exchange(path, method, HttpEntity(body, headers), JsonNode::class.java)
    }

    private fun assertStatus(
        status: HttpStatus,
        response: ResponseEntity<JsonNode>,
    ) {
        assertEquals(status, response.statusCode, "Response body: ${response.body}")
    }

    private fun assertSuccess(
        status: HttpStatus,
        response: ResponseEntity<JsonNode>,
    ): JsonNode {
        assertStatus(status, response)
        return assertNotNull(response.body)
    }

    private data class VacancyFixture(
        val id: Long,
        val owner: Long,
    ) {
        val schedulePath = "/employer/vacancy/$id/interview-slots"
        val historyPath = "/employer/vacancy/$id/interview-bookings"
        val availablePath = "/applicant/vacancy/$id/interview-slots"
    }

    private companion object {
        private const val APPLICANT_HISTORY = "/applicant/interview-bookings"
        private val nextUserId = AtomicLong(1_000_000)
    }
}

internal fun <T> concurrently(
    first: () -> T,
    second: () -> T,
): List<T> {
    val start = CyclicBarrier(2)
    val pool = Executors.newFixedThreadPool(2)
    try {
        return listOf(first, second)
            .map { operation ->
                pool.submit<T> {
                    start.await(10, TimeUnit.SECONDS)
                    operation()
                }
            }.map { future -> future.get(20, TimeUnit.SECONDS) }
    } finally {
        pool.shutdownNow()
    }
}
