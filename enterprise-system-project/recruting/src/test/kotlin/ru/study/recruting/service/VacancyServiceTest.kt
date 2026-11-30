package ru.study.recruting.service

import io.mockk.MockKAnnotations
import io.mockk.every
import io.mockk.impl.annotations.MockK
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import ru.study.recruting.controller.dto.IncomingResponseDto
import ru.study.recruting.domain.Employer
import ru.study.recruting.domain.ResponseStatus
import ru.study.recruting.domain.Vacancy
import ru.study.recruting.domain.VacancyDetails
import ru.study.recruting.repository.InterviewBookingRepository
import ru.study.recruting.repository.VacancyRepository
import ru.study.recruting.repository.VacancyResponseRepository
import java.util.Optional

class VacancyServiceTest {
    @MockK
    private lateinit var vacancyRepository: VacancyRepository

    @MockK
    private lateinit var vacancyResponseRepository: VacancyResponseRepository

    @MockK
    private lateinit var bookingRepository: InterviewBookingRepository

    private lateinit var vacancyService: VacancyService

    @BeforeEach
    fun setup() {
        MockKAnnotations.init(this)
        vacancyService =
            VacancyService(
                vacancyRepository,
                vacancyResponseRepository,
                bookingRepository,
            )
    }

    @Test
    fun `update vacancy`() {
        every { vacancyRepository.findByIdForUpdate(1L) } returns vacancy

        val updatedVacancy = vacancyService.updateVacancy(employer.id, 1L, VacancyDetails(title, 1200))

        assertEquals(1200, updatedVacancy.salary)
        assertEquals(requirements, updatedVacancy.requirements)
    }

    @Test
    fun `test deleteVacancy`() {
        every { vacancyRepository.findByIdForUpdate(1L) } returns vacancy
        every { bookingRepository.existsByVacancyId(1L) } returns false
        every { vacancyResponseRepository.deleteByVacancy(vacancy) } returns Unit
        every { vacancyRepository.delete(vacancy) } returns Unit

        vacancyService.deleteVacancy(employer.id, 1L)

        verify { vacancyResponseRepository.deleteByVacancy(vacancy) }
        verify { vacancyRepository.delete(vacancy) }
    }

    @Test
    fun `get responses by vacancy`() {
        val responses = listOf(IncomingResponseDto(15L, "Candidate", null, ResponseStatus.WAITING))

        every { vacancyRepository.findById(1L) } returns Optional.of(vacancy)
        every { vacancyResponseRepository.findIncomingByVacancyId(1L) } returns responses

        val result = vacancyService.getResponsesByVacancy(employer.id, 1L)

        assertEquals(responses, result)
    }

    private val title = "очень крутая вакансия"
    private val salary = 10000000
    private val requirements = "нууу много надо да"
    private val additionalInfo = "у нас круто и бесплатные печеньки"
    private val employerCompanyName = "ООО \"АААА\""
    private val employer = Employer(employerCompanyName, id = 10L)
    private val vacancy = Vacancy(title, salary, employer, requirements, additionalInfo, 1L)
}
