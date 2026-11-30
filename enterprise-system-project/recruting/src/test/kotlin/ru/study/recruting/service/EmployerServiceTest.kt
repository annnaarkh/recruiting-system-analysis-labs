package ru.study.recruting.service

import io.mockk.MockKAnnotations
import io.mockk.every
import io.mockk.impl.annotations.MockK
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import ru.study.recruting.domain.Employer
import ru.study.recruting.repository.EmployerRepository

class EmployerServiceTest {

    @MockK
    private lateinit var employerRepository: EmployerRepository

    private lateinit var employerService: EmployerService

    @BeforeEach
    fun setup() {
        MockKAnnotations.init(this)
        employerService =
            EmployerService(
                employerRepository,
            )
    }

    @Test
    fun `create employer`() {
        every { employerRepository.save(any()) } returns employer

        val result = employerService.createEmployer(1L, companyName, additionalInfo)

        assertEquals(companyName, result.companyName)
        assertEquals(1L, result.id)
        assertEquals(additionalInfo, result.additionalInfo)

        verify { employerRepository.save(any()) }
    }

    @Test
    fun `update employer`() {
        val newInfo = "аааа уууу"
        val newCompanyName = "lol"
        every { employerRepository.save(any()) } returns employer.apply { additionalInfo = newInfo }

        val updatedEmployer = employerService.update(employer, newInfo, newCompanyName)

        assertEquals(newInfo, updatedEmployer.additionalInfo)
        assertEquals(newCompanyName, updatedEmployer.companyName)
        verify { employerRepository.save(employer) }
    }

    private val companyName = "ООО \"АААА\""
    private val additionalInfo = "ууууу ааааа"
    private val employer = Employer(companyName, additionalInfo, id = 1L)
}
