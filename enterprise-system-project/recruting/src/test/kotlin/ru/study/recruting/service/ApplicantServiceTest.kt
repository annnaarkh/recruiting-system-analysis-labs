package ru.study.recruting.service

import io.mockk.MockKAnnotations
import io.mockk.every
import io.mockk.impl.annotations.MockK
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import ru.study.recruting.domain.Applicant
import ru.study.recruting.domain.Employer
import ru.study.recruting.domain.ResponseStatus
import ru.study.recruting.domain.Resume
import ru.study.recruting.domain.Vacancy
import ru.study.recruting.domain.VacancyResponse
import ru.study.recruting.exception.NotFoundException
import ru.study.recruting.repository.ApplicantRepository
import ru.study.recruting.repository.ResumeRepository
import ru.study.recruting.repository.VacancyRepository
import ru.study.recruting.repository.VacancyResponseRepository
import java.util.Optional

class ApplicantServiceTest {

    @MockK
    private lateinit var applicantRepository: ApplicantRepository

    @MockK
    private lateinit var resumeRepository: ResumeRepository

    @MockK
    private lateinit var vacancyRepository: VacancyRepository

    @MockK
    private lateinit var vacancyResponseRepository: VacancyResponseRepository

    @MockK
    private lateinit var vacancyResponseService: VacancyResponseService

    private lateinit var applicantService: ApplicantService

    @BeforeEach
    fun setup() {
        MockKAnnotations.init(this)
        applicantService =
            ApplicantService(
                applicantRepository,
                resumeRepository,
                vacancyRepository,
                vacancyResponseRepository,
                vacancyResponseService,
            )
    }

    @Test
    fun `create applicant`() {
        every { applicantRepository.findByIdForUpdate(1L) } returns null
        every { applicantRepository.save(any()) } returns applicant

        val result = applicantService.createApplicant(1L, name)

        assertEquals(name, result.username)
        assertEquals(1L, result.id)
        verify { applicantRepository.save(any()) }
    }

    @Test
    fun `update applicant`() {
        val newInfo = "утютю"
        val newResumeContent = "я такой крутой опытный"
        val newResume = Resume(newResumeContent, applicant, id = 7L)
        every { applicantRepository.findByIdForUpdate(applicant.id) } returns applicant
        applicant.resume = newResume

        val updated = applicantService.update(applicant.id, newInfo = newInfo, newResumeContent = newResumeContent)

        assertEquals(newInfo, updated.additionalInfo)
        assertEquals(newResumeContent, updated.resume?.content)
        assertEquals(newResume, updated.resume)
    }

    @Test
    fun `get vacancies by applicant`() {
        val vacancy1 = Vacancy(title = "z yt ghblevfkf", salary = 10, employer = employer, id = 10L)
        val vacancy2 = Vacancy(title = "i vtoroy raz", salary = 100, employer = employer, id = 20L)

        val response1 = VacancyResponse(applicant, vacancy1, responseStatus = ResponseStatus.WAITING)
        val response2 = VacancyResponse(applicant, vacancy2, responseStatus = ResponseStatus.WAITING)

        every { vacancyResponseRepository.findByApplicant(applicant) } returns listOf(response1, response2)
        every { vacancyRepository.findById(vacancy1.id!!) } returns Optional.of(vacancy1)
        every { vacancyRepository.findById(vacancy2.id!!) } returns Optional.of(vacancy2)

        val vacancies = applicantService.getVacanciesByApplicant(applicant)

        assertEquals(2, vacancies.size)
        assert(vacancies.containsAll(listOf(vacancy1, vacancy2)))
        verify { vacancyResponseRepository.findByApplicant(applicant) }
        verify { vacancyRepository.findById(vacancy1.id!!) }
        verify { vacancyRepository.findById(vacancy2.id!!) }
    }

    @Test
    fun `get responses by applicant`() {
        val responseList =
            listOf(
                VacancyResponse(
                    applicant,
                    Vacancy(title = "z yt ghblevfkf", salary = 10, employer = employer, id = 10L),
                    ResponseStatus.WAITING,
                ),
                VacancyResponse(
                    applicant,
                    Vacancy(title = "i vtoroy raz", salary = 100, employer = employer, id = 20L),
                    ResponseStatus.WAITING,
                ),
            )
        every { vacancyResponseRepository.findByApplicant(applicant) } returns responseList

        val responses = applicantService.getResponsesByApplicant(applicant)

        assertEquals(responseList.size, responses.size)
        assert(responses.containsAll(responseList))
        verify { vacancyResponseRepository.findByApplicant(applicant) }
    }

    @Test
    fun `respond to a vacancy success`() {
        val vacancy = Vacancy(title = "z yt ghblevfkf", salary = 10, employer = employer, id = 10L)
        every { applicantRepository.findById(applicant.id) } returns Optional.of(applicant)
        every { vacancyResponseService.sendResponse(any(), any()) } answers
            { VacancyResponse(applicant, vacancy, ResponseStatus.WAITING) }

        applicantService.respondToAVacancy(applicant.id, vacancy.id!!)

        verify { applicantRepository.findById(applicant.id) }
        verify {
            vacancyResponseService.sendResponse(applicant, 10L)
        }
    }

    @Test
    fun `respond to a vacancy failure no applicant`() {
        every { applicantRepository.findById(applicant.id) } returns Optional.empty()

        val ex =
            org.junit.jupiter.api.assertThrows<RuntimeException> {
                applicantService.respondToAVacancy(applicant.id, 100L)
            }
        assert(ex.message!!.contains("Applicant with id"))
    }

    @Test
    fun `respond to a vacancy failure no vacancy`() {
        every { applicantRepository.findById(applicant.id) } returns Optional.of(applicant)
        every { vacancyResponseService.sendResponse(applicant, 100L) } throws NotFoundException("Vacancy with id 100")

        val ex =
            org.junit.jupiter.api.assertThrows<RuntimeException> {
                applicantService.respondToAVacancy(applicant.id, 100L)
            }
        assert(ex.message!!.contains("Vacancy with id"))
    }

    private val name = "Какой-то человек"
    private val applicant = Applicant(name, id = 1L)
    private val employer = Employer("skdjk", id = 2L)
}
