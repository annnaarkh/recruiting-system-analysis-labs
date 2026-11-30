package ru.study.recruting.service

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Test
import ru.study.recruting.domain.Applicant
import ru.study.recruting.domain.Employer
import ru.study.recruting.domain.ResponseStatus
import ru.study.recruting.domain.Vacancy
import ru.study.recruting.domain.VacancyResponse
import ru.study.recruting.repository.InterviewBookingRepository
import ru.study.recruting.repository.VacancyRepository
import ru.study.recruting.repository.VacancyResponseRepository
import java.util.Optional
import kotlin.test.assertEquals

class VacancyResponseServiceTest {
    @Test
    fun `load the response by its composite id and change its status`() {
        val vacancyRepository = mockk<VacancyRepository>()
        val responseRepository = mockk<VacancyResponseRepository>()
        val bookingRepository = mockk<InterviewBookingRepository>()
        val service = VacancyResponseService(vacancyRepository, responseRepository, bookingRepository)
        val applicant = Applicant("Candidate", id = 1L)
        val employer = Employer(companyName = "Example employer", id = 2L)
        val vacancy = Vacancy("Example vacancy", salary = 1000, employer = employer, id = 3L)
        val existing = VacancyResponse(applicant, vacancy, ResponseStatus.WAITING)
        every { vacancyRepository.findByIdForUpdate(existing.id.vacancyId) } returns vacancy
        every { responseRepository.findById(existing.id) } returns Optional.of(existing)

        val updated = service.processResponse(employer.id, existing.id, ResponseStatus.APPROVED)

        assertEquals(ResponseStatus.APPROVED, updated.responseStatus)
        verify { responseRepository.findById(existing.id) }
    }
}
