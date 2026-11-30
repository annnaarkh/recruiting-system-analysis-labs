package ru.study.recruting.controller

import org.junit.jupiter.api.Test
import org.springframework.core.ParameterizedTypeReference
import org.springframework.hateoas.CollectionModel
import org.springframework.http.HttpMethod
import org.springframework.http.HttpStatus
import ru.study.recruting.auth.AccountRole
import ru.study.recruting.controller.dto.CreateEmployerRqDto
import ru.study.recruting.controller.dto.EmployerDto
import ru.study.recruting.controller.dto.ErrorResponseDto
import ru.study.recruting.controller.dto.ResponseStatusDto
import ru.study.recruting.controller.dto.UpdateEmployerRqDto
import ru.study.recruting.controller.dto.VacancyDto
import ru.study.recruting.controller.dto.VacancyInfoRqDto
import ru.study.recruting.controller.dto.VacancyResponseDto
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

class EmployerControllerTest : BaseControllerTest() {
    @Test
    fun createGetTest() {
        val expectedEmployer =
            EmployerDto(
                "Some funny company",
                "dkfjd ???? XXDDSHHUW out existence has no meanig LOL",
                emptyList(),
                1L,
            )

        val employerCreateRq =
            CreateEmployerRqDto(
                expectedEmployer.id,
                expectedEmployer.companyName,
                expectedEmployer.additionalInfo,
            )
        seedAccount(1L, AccountRole.EMPLOYER)
        val result =
            restTemplate.postForEntity(
                "/employer/create",
                asUser(1L, employerCreateRq),
                EmployerDto::class.java,
            )
        assertEquals(HttpStatus.OK, result.statusCode)

        val createdEmployer = result.body
        assertNotNull(createdEmployer)
        assertEquals(expectedEmployer.copy(id = createdEmployer.id), createdEmployer)

        val getResult = restTemplate.exchange("/employer/1", HttpMethod.GET, asUser(1L), EmployerDto::class.java)
        assertEquals(HttpStatus.OK, getResult.statusCode)

        val gotEmployer = result.body
        assertNotNull(gotEmployer)
        assertEquals(expectedEmployer.copy(id = gotEmployer.id), gotEmployer)
    }

    @Test
    fun updateTest() {
        val employer = createEmployer()

        val expectedUpdatedEmployer =
            EmployerDto(
                "Other funny company",
                "A<ALALALALALALALALSDKMK",
                emptyList(),
                employer.id,
            )
        val employerUpdateRqDto =
            UpdateEmployerRqDto(
                expectedUpdatedEmployer.companyName,
                expectedUpdatedEmployer.additionalInfo,
            )

        val validResult =
            restTemplate.postForEntity(
                "/employer/${employer.id}",
                asUser(employer.id, employerUpdateRqDto),
                EmployerDto::class.java,
            )

        assertEquals(HttpStatus.OK, validResult.statusCode)

        val updatedEmployer = validResult.body
        assertNotNull(updatedEmployer)
        assertEquals(expectedUpdatedEmployer, updatedEmployer)

        seedAccount(employer.id + 10, AccountRole.EMPLOYER)
        val invalidResult =
            restTemplate.postForEntity(
                "/employer/${employer.id + 10}",
                asUser(employer.id + 10, employerUpdateRqDto),
                Any::class.java,
            )
        assertEquals(HttpStatus.NOT_FOUND, invalidResult.statusCode)
    }

    @Test
    fun addVacancyTest() {
        val (vacancyRq, vacancy) = createVacancy()
        assertEquals(vacancyRq.title, vacancy.title)
        assertEquals(vacancyRq.salary, vacancy.salary)
        assertEquals(vacancyRq.requirements, vacancy.requirements)
        assertEquals(vacancyRq.additionalInfo, vacancy.additionalInfo)
    }

    @Test
    fun updateVacancyTest() {
        val (_, createdVacancy) = createVacancy()

        val updateRq =
            VacancyInfoRqDto(
                title = "OK now you'll have to walk with dogs",
                salary = 1000,
                requirements = "they are BIG dont be afraid XD <3",
                additionalInfo = "* The true villain appears",
            )

        val response =
            restTemplate.postForEntity(
                "/employer/vacancy/update/${createdVacancy.id}",
                asUser(createdVacancy.employerId, updateRq),
                VacancyDto::class.java,
            )

        assertEquals(HttpStatus.OK, response.statusCode)
        val updatedVacancy = response.body!!
        assertEquals(updateRq.title, updatedVacancy.title)
        assertEquals(updateRq.salary, updatedVacancy.salary)
        assertEquals(updateRq.requirements, updatedVacancy.requirements)
        assertEquals(updateRq.additionalInfo, updatedVacancy.additionalInfo)
    }

    @Test
    fun deleteVacancyTest() {
        val (_, createdVacancy) = createVacancy()

        val deleteResponse =
            restTemplate.exchange(
                "/employer/vacancy/delete/${createdVacancy.id}",
                HttpMethod.DELETE,
                asUser(createdVacancy.employerId),
                Void::class.java,
            )
        assertEquals(HttpStatus.OK, deleteResponse.statusCode)

        val deleteNonexistent =
            restTemplate.exchange(
                "/employer/vacancy/delete/${createdVacancy.id + 42}",
                HttpMethod.DELETE,
                asUser(createdVacancy.employerId),
                Void::class.java,
            )
        assertEquals(HttpStatus.OK, deleteNonexistent.statusCode)
    }

    @Test
    fun `invalid vacancy data is rejected before writing and zero salary is accepted`() {
        val (request, vacancy) = createVacancy()
        for (prefix in listOf("", "/recruiting")) {
            val create = "$prefix/employer/vacancy/create/${vacancy.employerId}"
            val update = "$prefix/employer/vacancy/update/${vacancy.id}"
            val beforeCount = jdbc.queryForObject("select count(*) from vacancy", Int::class.java)
            val invalidBodies =
                listOf(
                    """{"title":"New"}""",
                    """{"title":"New","salary":null}""",
                    """{"title":"New","salary":-1}""",
                    """{"title":"New","salary":100.50}""",
                    """{"title":"New","salary":2147483648}""",
                    """{"title":"  ","salary":10}""",
                )
            for (invalid in invalidBodies) {
                for (path in listOf(create, update)) {
                    val result =
                        restTemplate.postForEntity(
                            path,
                            asUser(vacancy.employerId, invalid),
                            ErrorResponseDto::class.java,
                        )
                    assertEquals(HttpStatus.BAD_REQUEST, result.statusCode)
                    assertEquals(ErrorResponseDto(400, "Invalid request"), result.body)
                }
            }
            assertEquals(beforeCount, jdbc.queryForObject("select count(*) from vacancy", Int::class.java))
            assertEquals(
                vacancy.salary,
                jdbc.queryForObject("select salary from vacancy where id = ?", Int::class.java, vacancy.id),
            )
            assertEquals(
                vacancy.title,
                jdbc.queryForObject("select title from vacancy where id = ?", String::class.java, vacancy.id),
            )
            val zero = """{"title":"Zero","salary":0}"""
            for (path in listOf(create, update)) {
                val result = restTemplate.postForEntity(path, asUser(vacancy.employerId, zero), VacancyDto::class.java)
                assertEquals(HttpStatus.OK, result.statusCode)
                assertEquals(0, result.body?.salary)
            }
            val restored =
                restTemplate.postForEntity(
                    update,
                    asUser(vacancy.employerId, request),
                    VacancyDto::class.java,
                )
            assertEquals(HttpStatus.OK, restored.statusCode)
        }
    }

    @Test
    fun `malformed identifiers status and JSON return the stable error on both prefixes`() {
        val owner = createEmployer()
        for (prefix in listOf("", "/recruiting")) {
            val invalid =
                listOf(
                    restTemplate.exchange(
                        "$prefix/employer/bad",
                        HttpMethod.GET,
                        asUser(owner.id),
                        ErrorResponseDto::class.java,
                    ),
                    restTemplate.exchange(
                        "$prefix/employer/vacancy/bad/interview-slots",
                        HttpMethod.GET,
                        asUser(owner.id),
                        ErrorResponseDto::class.java,
                    ),
                    restTemplate.exchange(
                        "$prefix/employer/feedback/${owner.id}/1/2/BAD",
                        HttpMethod.PUT,
                        asUser(owner.id),
                        ErrorResponseDto::class.java,
                    ),
                    restTemplate.postForEntity(
                        "$prefix/employer/vacancy/create/${owner.id}",
                        asUser(owner.id, "{"),
                        ErrorResponseDto::class.java,
                    ),
                )
            invalid.forEach {
                assertEquals(HttpStatus.BAD_REQUEST, it.statusCode)
                assertEquals(ErrorResponseDto(400, "Invalid request"), it.body)
            }
        }
    }

    @Test
    fun giveFeedbacksTest() {
        val employer = createEmployer()

        val applicant = createApplicant()

        val vacancies = prepareVacanciesAndRespond(applicant, employer)

        val newStatus = ResponseStatusDto.APPROVED

        vacancies.forEach { vacancy ->
            val response =
                restTemplate.exchange(
                    "/employer/feedback/${employer.id}/${vacancy.id}/${applicant.id}/$newStatus",
                    HttpMethod.PUT,
                    asUser(employer.id),
                    Void::class.java,
                )
            assertEquals(HttpStatus.OK, response.statusCode)
        }

        val response =
            restTemplate.exchange(
                "/applicant/feedback/${applicant.id}",
                HttpMethod.GET,
                asUser(applicant.id),
                object : ParameterizedTypeReference<CollectionModel<VacancyResponseDto>>() {},
            )
        assertEquals(HttpStatus.OK, response.statusCode)
        assertNotNull(response.body)
        val vacancyResponseStatuses = response.body!!.map { it.responseStatus }
        assertEquals(vacancies.size, vacancyResponseStatuses.size)
        vacancyResponseStatuses.forEach { assertEquals(newStatus, it) }
    }

    @Test
    fun viewVacanciesTest() {
        val employer = createEmployer()

        val expectedVacanciesInfos =
            listOf(
                VacancyInfoRqDto("vacancyyy", 1400, "dsf", "ALOHA"),
                VacancyInfoRqDto("vaaaaaacancy", 1000, "wdc", "HIII"),
                VacancyInfoRqDto("vacaaaaaancy", 1200, "zsfas", "HELLOO"),
            ).sortedBy { it.title }

        expectedVacanciesInfos.forEach {
            restTemplate.postForEntity(
                "/employer/vacancy/create/${employer.id}",
                asUser(employer.id, it),
                VacancyDto::class.java,
            )
        }

        val response =
            restTemplate.exchange(
                "/employer/vacancy/${employer.id}",
                HttpMethod.GET,
                asUser(employer.id),
                object : ParameterizedTypeReference<CollectionModel<VacancyDto>>() {},
            )

        assertEquals(HttpStatus.OK, response.statusCode)

        val vacancies = response.body?.content?.sortedBy { it.title }
        assertNotNull(vacancies)
        assertEquals(expectedVacanciesInfos.size, vacancies.size)
        (0..(expectedVacanciesInfos.size - 1)).forEach {
            assertEquals(
                expectedVacanciesInfos[it].title,
                vacancies[it].title,
            )
        }
    }
}
