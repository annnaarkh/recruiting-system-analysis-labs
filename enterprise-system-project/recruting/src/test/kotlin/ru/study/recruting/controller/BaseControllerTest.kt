package ru.study.recruting.controller

import org.springframework.http.HttpEntity
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpMethod
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import ru.study.recruting.auth.AccountRole
import ru.study.recruting.controller.dto.ApplicantDto
import ru.study.recruting.controller.dto.CreateApplicantRqDto
import ru.study.recruting.controller.dto.CreateEmployerRqDto
import ru.study.recruting.controller.dto.EmployerDto
import ru.study.recruting.controller.dto.ResumeDto
import ru.study.recruting.controller.dto.VacancyDto
import ru.study.recruting.controller.dto.VacancyInfoRqDto
import java.util.concurrent.atomic.AtomicLong
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

abstract class BaseControllerTest : PostgresControllerTest() {
    private val roles = mutableMapOf<Long, AccountRole>()

    protected fun seedAccount(
        id: Long,
        role: AccountRole,
    ) {
        jdbc.update(
            "insert into users (id, email, password, type) values (?, ?, 'test fixture', cast(? as account_role))",
            id,
            email(id),
            role.name,
        )
        roles[id] = role
    }

    private fun email(id: Long) = "account-$id@example.test"

    protected fun createEmployer(id: Long = nextUserId.incrementAndGet()): EmployerDto {
        val rq =
            CreateEmployerRqDto(
                id,
                "Funny funny",
                "uuuuu((((sdkla",
            )
        seedAccount(id, AccountRole.EMPLOYER)
        val result = restTemplate.postForEntity("/employer/create", asUser(id, rq), EmployerDto::class.java)
        assertEquals(HttpStatus.OK, result.statusCode)
        assertNotNull(result.body)
        return result.body!!
    }

    protected fun createVacancy(): Pair<VacancyInfoRqDto, VacancyDto> {
        val employer = createEmployer()

        val vacancyRq =
            VacancyInfoRqDto(
                title = "cat stroker",
                salary = 800,
                requirements = "no allergy to animals or a respirator",
                additionalInfo = "CATS ctafcts CATS (actually i'm a dog person",
            )

        val response =
            restTemplate.postForEntity(
                "/employer/vacancy/create/${employer.id}",
                asUser(employer.id, vacancyRq),
                VacancyDto::class.java,
            )
        assertEquals(HttpStatus.OK, response.statusCode)

        val vacancy = response.body
        assertNotNull(vacancy)
        return Pair(vacancyRq, vacancy)
    }

    protected fun createApplicant(id: Long = nextUserId.incrementAndGet()): ApplicantDto {
        val rq =
            CreateApplicantRqDto(
                id,
                "Michael Jackson",
                "uuuuu((((sdkla",
                "i am cool",
            )
        seedAccount(id, AccountRole.APPLICANT)
        val result = restTemplate.postForEntity("/applicant/create", asUser(id, rq), ApplicantDto::class.java)
        assertEquals(HttpStatus.OK, result.statusCode)
        assertNotNull(result.body)
        return result.body!!
    }

    protected fun renewResume(
        resumeToUpdate: ResumeDto,
        applicant: ApplicantDto,
        newContent: String? = null,
    ): ResumeDto =
        resumeToUpdate.copy(
            applicantId = applicant.id,
            id = applicant.resume!!.id,
            content = newContent ?: resumeToUpdate.content,
        )

    protected fun prepareVacancies(
        employer: EmployerDto? = null,
        vacanciesCount: Int = 3,
    ): List<VacancyDto> {
        val employerNotNull: EmployerDto = employer ?: createEmployer()
        val vacancies = mutableListOf<VacancyDto>()

        for (i in 1..vacanciesCount) {
            val vacancyRq =
                VacancyInfoRqDto(
                    title = "vacancy $i",
                    salary = i * 100,
                    requirements = "requirements $i!!",
                    additionalInfo = "additional info $i!!!!",
                )
            val response =
                restTemplate.postForEntity(
                    "/employer/vacancy/create/${employerNotNull.id}",
                    asUser(employerNotNull.id, vacancyRq),
                    VacancyDto::class.java,
                )
            assertEquals(HttpStatus.OK, response.statusCode)
            assertNotNull(response.body)
            val vacancy = response.body!!
            vacancies.add(vacancy)
        }

        return vacancies
    }

    protected fun prepareVacanciesAndRespond(
        applicant: ApplicantDto? = null,
        employer: EmployerDto? = null,
        vacanciesCount: Int = 3,
    ): List<VacancyDto> {
        val applicantNotNull: ApplicantDto = applicant ?: createApplicant()

        val vacancies = prepareVacancies(employer, vacanciesCount)

        for (vacancy in vacancies) {
            val response =
                restTemplate.exchange(
                    "/applicant/respond/${applicantNotNull.id}/${vacancy.id}",
                    HttpMethod.PUT,
                    asUser(applicantNotNull.id),
                    Void::class.java,
                )
            assertEquals(HttpStatus.OK, response.statusCode)
        }

        return vacancies
    }

    protected fun <T> asUser(
        userId: Long,
        body: T,
    ): HttpEntity<T> {
        val headers = HttpHeaders()
        headers.setBearerAuth(tokens.issue(email(userId), roles.getValue(userId)))
        headers.contentType = MediaType.APPLICATION_JSON
        return HttpEntity(body, headers)
    }

    protected fun asUser(userId: Long): HttpEntity<Void> {
        val headers = HttpHeaders()
        headers.setBearerAuth(tokens.issue(email(userId), roles.getValue(userId)))
        return HttpEntity(headers)
    }

    private companion object {
        val nextUserId = AtomicLong(1_000L)
    }
}
