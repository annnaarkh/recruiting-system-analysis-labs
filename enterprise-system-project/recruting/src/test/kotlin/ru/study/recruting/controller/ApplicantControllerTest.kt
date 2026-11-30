package ru.study.recruting.controller

import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.springframework.core.ParameterizedTypeReference
import org.springframework.hateoas.CollectionModel
import org.springframework.http.HttpMethod
import org.springframework.http.HttpStatus
import ru.study.recruting.auth.AccountRole
import ru.study.recruting.controller.dto.ApplicantDto
import ru.study.recruting.controller.dto.CreateApplicantRqDto
import ru.study.recruting.controller.dto.ErrorResponseDto
import ru.study.recruting.controller.dto.ResumeDto
import ru.study.recruting.controller.dto.UpdateApplicantRqDto
import ru.study.recruting.controller.dto.VacancyDto
import ru.study.recruting.controller.dto.VacancyInfoRqDto
import ru.study.recruting.controller.dto.VacancyResponseDto
import java.net.URI
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

class ApplicantControllerTest : BaseControllerTest() {
    @Test
    fun createGetTest() {
        val expectedResume =
            ResumeDto(
                "hello I have no knowleges and NO skills. plllls take me::(((((",
                1L,
                1L,
            )
        val expectedApplicant =
            ApplicantDto(
                "BEBEBEBEBEBE",
                "dkfjd ???? XXDDSHHUW out existence has no meanig LOL",
                expectedResume,
                id = 1L,
            )

        val applicantCreateRq =
            CreateApplicantRqDto(
                expectedApplicant.id,
                expectedApplicant.username,
                expectedApplicant.additionalInfo,
                expectedResume.content,
            )
        seedAccount(1L, AccountRole.APPLICANT)
        val result =
            restTemplate.postForEntity(
                "/applicant/create",
                asUser(1L, applicantCreateRq),
                ApplicantDto::class.java,
            )
        assertEquals(HttpStatus.OK, result.statusCode)

        val createdApplicant = result.body
        compareApplicants(createdApplicant, expectedApplicant)

        val getResult = restTemplate.exchange("/applicant/1", HttpMethod.GET, asUser(1L), ApplicantDto::class.java)
        assertEquals(HttpStatus.OK, getResult.statusCode)

        val gotApplicant = getResult.body

        compareApplicants(gotApplicant, expectedApplicant)
    }

    @Test
    fun `profile failure rolls back the resume and repeated creation preserves its link`() {
        val applicant = createApplicant()
        val failed =
            restTemplate.postForEntity(
                "/applicant/${applicant.id}",
                asUser(applicant.id, UpdateApplicantRqDto(newUsername = "x".repeat(256), newResumeContent = "changed")),
                ErrorResponseDto::class.java,
            )
        assertEquals(HttpStatus.CONFLICT, failed.statusCode)
        assertEquals("Could not be completed due to a conflict", failed.body?.message)
        assertEquals(
            applicant.resume?.content,
            jdbc.queryForObject(
                "select content from resume where applicant_id = ?",
                String::class.java,
                applicant.id,
            ),
        )
        val repeated =
            restTemplate.postForEntity(
                "/applicant/create",
                asUser(applicant.id, CreateApplicantRqDto(applicant.id, "Updated")),
                ApplicantDto::class.java,
            )
        assertEquals(HttpStatus.OK, repeated.statusCode)
        assertEquals(applicant.resume, repeated.body?.resume)
        assertEquals(
            applicant.resume?.id,
            jdbc.queryForObject(
                "select id from resume where applicant_id = ?",
                Long::class.java,
                applicant.id,
            ),
        )
    }

    @Test
    fun `respond returns an empty body and the vacancy collection links to itself on both prefixes`() {
        val applicant = createApplicant()
        val (_, vacancy) = createVacancy()
        for (prefix in listOf("", "/recruiting")) {
            val response =
                restTemplate.exchange(
                    "$prefix/applicant/respond/${applicant.id}/${vacancy.id}",
                    HttpMethod.PUT,
                    asUser(applicant.id),
                    String::class.java,
                )
            assertEquals(HttpStatus.OK, response.statusCode)
            assertEquals(null, response.body)
            val type = object : ParameterizedTypeReference<CollectionModel<VacancyDto>>() {}
            val collection =
                restTemplate.exchange(
                    "$prefix/applicant/vacancy/${applicant.id}",
                    HttpMethod.GET,
                    asUser(applicant.id),
                    type,
                )
            val body = assertNotNull(collection.body)
            assertEquals(vacancy, body.content.single())
            val self = body.getRequiredLink("self").href
            assertTrue(URI(self).path.endsWith("/applicant/vacancy/${applicant.id}"))
            val linked = restTemplate.exchange(self, HttpMethod.GET, asUser(applicant.id), type)
            assertEquals(vacancy, linked.body?.content?.single())
        }
    }

    private fun compareApplicants(
        realApplicant: ApplicantDto?,
        expectedApplicant: ApplicantDto,
    ) {
        assertNotNull(realApplicant)
        assertNotNull(realApplicant.resume)
        assertEquals(
            expectedApplicant.copy(
                id = realApplicant.id,
                resume = renewResume(expectedApplicant.resume!!, realApplicant),
            ),
            realApplicant,
        )
    }

    @Test
    fun updateTest() {
        val applicant = createApplicant()
        assertNotNull(applicant.resume)

        val expectedUpdatedApplicant =
            ApplicantDto(
                "Lana Del Rey",
                "A<ALALALALALALALALSDKMK",
                renewResume(applicant.resume!!, applicant, "uuuu UUUU rrr"),
                applicant.id,
            )
        val applicantUpdateRqDto =
            UpdateApplicantRqDto(
                expectedUpdatedApplicant.username,
                expectedUpdatedApplicant.additionalInfo,
                expectedUpdatedApplicant.resume?.content,
            )

        val validResult =
            restTemplate.postForEntity(
                "/applicant/${applicant.id}",
                asUser(applicant.id, applicantUpdateRqDto),
                ApplicantDto::class.java,
            )

        assertEquals(HttpStatus.OK, validResult.statusCode)

        val updatedApplicant = validResult.body
        assertNotNull(updatedApplicant)
        assertEquals(expectedUpdatedApplicant, updatedApplicant)

        seedAccount(applicant.id + 10, AccountRole.EMPLOYER)
        val invalidResult =
            restTemplate.postForEntity(
                "/employer/${applicant.id + 10}",
                asUser(applicant.id + 10, applicantUpdateRqDto),
                Any::class.java,
            )
        assertEquals(HttpStatus.NOT_FOUND, invalidResult.statusCode)
    }

    @Test
    fun respondToVacancyTest() {
        val applicant = createApplicant()
        val employer = createEmployer()

        val vacancyRq =
            VacancyInfoRqDto(
                title = "president",
                salary = 1200,
                requirements = "Be a president",
                additionalInfo = "diuhfsudhcsudhc",
            )
        val vacancy =
            restTemplate
                .postForEntity(
                    "/employer/vacancy/create/${employer.id}",
                    asUser(employer.id, vacancyRq),
                    VacancyDto::class.java,
                ).body!!

        val response =
            restTemplate.exchange(
                "/applicant/respond/${applicant.id}/${vacancy.id}",
                HttpMethod.PUT,
                asUser(applicant.id),
                Void::class.java,
            )
        assertEquals(HttpStatus.OK, response.statusCode)
    }

    @Test
    fun viewFeedbacksTest() {
        val applicant = createApplicant()

        val vacancies = prepareVacanciesAndRespond(applicant, vacanciesCount = 3)

        val response =
            restTemplate.exchange(
                "/applicant/feedback/${applicant.id}",
                HttpMethod.GET,
                asUser(applicant.id),
                object : ParameterizedTypeReference<CollectionModel<VacancyResponseDto>>() {},
            )
        assertEquals(HttpStatus.OK, response.statusCode)

        val feedbacks = response.body?.content
        assertNotNull(feedbacks)
        vacancies.forEach { vacancy ->
            assertTrue(feedbacks.any { it.vacancyId == vacancy.id && it.applicantId == applicant.id })
        }
    }

    @Test
    fun viewAllRespondedVacanciesTest() {
        val applicant = createApplicant()

        val expectedVacancies = prepareVacanciesAndRespond(applicant).sortedBy { it.id }

        val response =
            restTemplate.exchange(
                "/applicant/vacancy/${applicant.id}",
                HttpMethod.GET,
                asUser(applicant.id),
                object : ParameterizedTypeReference<CollectionModel<VacancyDto>>() {},
            )
        assertEquals(HttpStatus.OK, response.statusCode)

        val body = response.body
        assertNotNull(body)
        val actualVacancies = body.content.sortedBy { it.id }
        assertNotNull(actualVacancies)
        assertEquals(expectedVacancies, actualVacancies)
    }
}
