package ru.study.recruting.service

import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Isolation
import org.springframework.transaction.annotation.Transactional
import ru.study.recruting.domain.InterviewBooking
import ru.study.recruting.domain.InterviewSlot
import ru.study.recruting.domain.ResponseStatus
import ru.study.recruting.domain.Vacancy
import ru.study.recruting.domain.VacancyResponseId
import ru.study.recruting.exception.BadRequestException
import ru.study.recruting.exception.ConflictException
import ru.study.recruting.exception.NoAccessException
import ru.study.recruting.exception.NotFoundException
import ru.study.recruting.repository.ApplicantRepository
import ru.study.recruting.repository.InterviewBookingRepository
import ru.study.recruting.repository.InterviewSlotRepository
import ru.study.recruting.repository.VacancyRepository
import ru.study.recruting.repository.VacancyResponseRepository
import java.time.Instant
import java.time.temporal.ChronoUnit

@Service
class InterviewService(
    private val vacancyRepository: VacancyRepository,
    private val applicantRepository: ApplicantRepository,
    private val vacancyResponseRepository: VacancyResponseRepository,
    private val slotRepository: InterviewSlotRepository,
    private val bookingRepository: InterviewBookingRepository,
) {
    @Transactional
    fun publishSlot(
        userId: Long,
        vacancyId: Long,
        startsAt: Instant,
        bookingCutoffMinutes: Int,
        durationMinutes: Int,
    ): InterviewSlot {
        val vacancy = lockVacancy(vacancyId)
        checkVacancyOwner(vacancy, userId)
        val now = Instant.now()
        val slot = InterviewSlot(vacancy, futureStart(startsAt, now), bookingCutoffMinutes, durationMinutes)
        if (!slot.bookingClosesAt().isAfter(now)) {
            throw BadRequestException("The booking cutoff must be in the future")
        }
        return slotRepository.save(slot)
    }

    @Transactional
    fun updateDuration(
        userId: Long,
        vacancyId: Long,
        slotId: Long,
        durationMinutes: Int,
    ): InterviewSlot {
        checkVacancyOwner(lockVacancy(vacancyId), userId)
        val slot = getSlot(vacancyId, slotId)
        checkSlotNotCancelled(slot)
        checkSlotNotStarted(slot)
        checkSlotNotBooked(slotId)
        slot.durationMinutes = durationMinutes
        return slot
    }

    @Transactional
    fun updateBookingCutoff(
        userId: Long,
        vacancyId: Long,
        slotId: Long,
        bookingCutoffMinutes: Int,
    ): InterviewSlot {
        checkVacancyOwner(lockVacancy(vacancyId), userId)
        val slot = getSlot(vacancyId, slotId)
        checkSlotNotCancelled(slot)
        checkSlotNotStarted(slot)
        slot.bookingCutoffMinutes = bookingCutoffMinutes
        return slot
    }

    @Transactional
    fun rescheduleSlot(
        userId: Long,
        vacancyId: Long,
        slotId: Long,
        startsAt: Instant,
    ): InterviewSlot {
        val slot = getOwnedSlotWithoutBookingHistory(userId, vacancyId, slotId)
        slot.startsAt = futureStart(startsAt, Instant.now())
        return slot
    }

    @Transactional
    fun deleteSlot(
        userId: Long,
        vacancyId: Long,
        slotId: Long,
    ) {
        slotRepository.delete(getOwnedSlotWithoutBookingHistory(userId, vacancyId, slotId))
    }

    @Transactional(readOnly = true)
    fun employerSchedule(
        userId: Long,
        vacancyId: Long,
    ): List<InterviewSlot> {
        checkVacancyOwner(getVacancy(vacancyId), userId)
        return slotRepository.findAllByVacancyIdOrderByStartsAtAscIdAsc(vacancyId)
    }

    @Transactional(readOnly = true)
    fun employerHistory(
        userId: Long,
        vacancyId: Long,
    ): List<InterviewBooking> {
        checkVacancyOwner(getVacancy(vacancyId), userId)
        return bookingRepository.findAllByVacancyIdOrderBySlotStartsAtAscIdAsc(vacancyId)
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    fun availableSlots(
        applicantId: Long,
        vacancyId: Long,
    ): List<InterviewSlot> {
        checkApplicant(applicantId)
        getVacancy(vacancyId)
        checkApproval(applicantId, vacancyId)
        return slotRepository.findAvailable(vacancyId, applicantId, Instant.now().truncatedTo(ChronoUnit.MICROS))
    }

    @Transactional
    fun book(
        applicantId: Long,
        vacancyId: Long,
        slotId: Long,
        expectedStartsAt: Instant,
        expectedEndsAt: Instant,
    ): InterviewBooking {
        applicantRepository.findByIdForUpdate(applicantId)
            ?: throw NoAccessException("An applicant profile is required")
        lockVacancy(vacancyId)
        checkApproval(applicantId, vacancyId)
        val slot = getSlot(vacancyId, slotId)
        checkSlotNotCancelled(slot)
        if (slot.startsAt != expectedStartsAt) {
            throw ConflictException("The interview slot has been rescheduled")
        }
        if (slot.endsAt() != expectedEndsAt) {
            throw ConflictException("The end time of the interview slot has changed")
        }
        val now = Instant.now()
        if (!slot.bookingClosesAt().isAfter(now)) {
            val message =
                if (slot.startsAt.isAfter(now)) {
                    "Booking for the interview slot has closed"
                } else {
                    "The interview slot has started"
                }
            throw ConflictException(message)
        }
        checkSlotNotBooked(slotId)
        if (bookingRepository.existsByApplicantIdAndVacancyIdAndCancelledAtIsNull(applicantId, vacancyId)) {
            throw ConflictException("The response already has an uncancelled booking")
        }
        if (!slotRepository.fitsApplicantSchedule(slotId, applicantId)) {
            throw ConflictException("The applicant already has an interview during this interval")
        }
        return bookingRepository.save(
            InterviewBooking(slot, applicantId, vacancyId, now.truncatedTo(ChronoUnit.MICROS)),
        )
    }

    @Transactional(readOnly = true)
    fun applicantHistory(applicantId: Long): List<InterviewBooking> {
        checkApplicant(applicantId)
        return bookingRepository.findAllByApplicantIdOrderBySlotStartsAtAscIdAsc(applicantId)
    }

    @Transactional
    fun cancel(
        applicantId: Long,
        bookingId: Long,
    ): InterviewBooking {
        checkApplicant(applicantId)
        val vacancyId =
            bookingRepository.findVacancyIdByIdAndApplicantId(bookingId, applicantId)
                ?: throw NotFoundException("Interview booking $bookingId")
        lockVacancy(vacancyId)
        val booking =
            bookingRepository.findByIdAndApplicantId(bookingId, applicantId)
                ?: throw NotFoundException("Interview booking $bookingId")
        markBookingCancelled(booking)
        return booking
    }

    @Transactional
    fun cancelByEmployer(
        userId: Long,
        vacancyId: Long,
        bookingId: Long,
    ): InterviewBooking {
        checkVacancyOwner(lockVacancy(vacancyId), userId)
        val booking =
            bookingRepository.findByIdAndVacancyId(bookingId, vacancyId)
                ?: throw NotFoundException("Interview booking $bookingId in vacancy $vacancyId")
        booking.slot.cancelledAt = markBookingCancelled(booking)
        booking.cancelledByEmployer = true
        return booking
    }

    private fun markBookingCancelled(booking: InterviewBooking): Instant {
        val now = Instant.now()
        if (booking.cancelledAt != null || !booking.slot.startsAt.isAfter(now)) {
            throw ConflictException("The booking is cancelled or the interview slot has started")
        }
        val cancelledAt = now.truncatedTo(ChronoUnit.MICROS)
        booking.cancelledAt = cancelledAt
        return cancelledAt
    }

    private fun futureStart(
        startsAt: Instant,
        now: Instant,
    ): Instant {
        val persistedStart = startsAt.truncatedTo(ChronoUnit.MICROS)
        if (!persistedStart.isAfter(now)) {
            throw BadRequestException("The slot must start in the future")
        }
        return persistedStart
    }

    private fun getOwnedSlotWithoutBookingHistory(
        userId: Long,
        vacancyId: Long,
        slotId: Long,
    ): InterviewSlot {
        checkVacancyOwner(lockVacancy(vacancyId), userId)
        val slot = getSlot(vacancyId, slotId)
        if (bookingRepository.existsBySlotId(slotId)) {
            throw ConflictException("The interview slot has booking history")
        }
        return slot
    }

    private fun getSlot(
        vacancyId: Long,
        slotId: Long,
    ): InterviewSlot =
        slotRepository.findByIdAndVacancyId(slotId, vacancyId)
            ?: throw NotFoundException("Interview slot $slotId in vacancy $vacancyId")

    private fun checkSlotNotCancelled(slot: InterviewSlot) {
        if (slot.cancelledAt != null) {
            throw ConflictException("The interview slot is cancelled")
        }
    }

    private fun checkSlotNotStarted(slot: InterviewSlot) {
        if (!slot.startsAt.isAfter(Instant.now())) {
            throw ConflictException("The interview slot has started")
        }
    }

    private fun checkSlotNotBooked(slotId: Long) {
        if (bookingRepository.existsBySlotIdAndCancelledAtIsNull(slotId)) {
            throw ConflictException("The interview slot is already booked")
        }
    }

    private fun getVacancy(vacancyId: Long): Vacancy =
        vacancyRepository
            .findById(vacancyId)
            .orElseThrow { NotFoundException("Vacancy with id $vacancyId") }

    private fun lockVacancy(vacancyId: Long): Vacancy =
        vacancyRepository.findByIdForUpdate(vacancyId)
            ?: throw NotFoundException("Vacancy with id $vacancyId")

    private fun checkVacancyOwner(
        vacancy: Vacancy,
        userId: Long,
    ) {
        if (vacancy.employer.id != userId) {
            throw NoAccessException("The vacancy does not belong to the employer")
        }
    }

    private fun checkApplicant(applicantId: Long) {
        if (!applicantRepository.existsById(applicantId)) {
            throw NoAccessException("An applicant profile is required")
        }
    }

    private fun checkApproval(
        applicantId: Long,
        vacancyId: Long,
    ) {
        val response = vacancyResponseRepository.findById(VacancyResponseId(applicantId, vacancyId))
        if (response.orElse(null)?.responseStatus != ResponseStatus.APPROVED) {
            throw NoAccessException("An approved response to the vacancy is required")
        }
    }
}
