package ru.study.recruting.service

import org.springframework.stereotype.Service
import ru.study.recruting.domain.Employer
import ru.study.recruting.domain.Vacancy
import ru.study.recruting.repository.EmployerRepository
import kotlin.jvm.optionals.getOrNull

@Service
class EmployerService(
    private val employerRepository: EmployerRepository,
) {
    fun createEmployer(
        id: Long,
        companyName: String?,
        additionalInfo: String? = null,
    ): Employer = employerRepository.save(Employer(companyName, additionalInfo, id = id))

    fun getById(id: Long): Employer? = employerRepository.findById(id).getOrNull()

    fun getAllVacancies(employer: Employer): Collection<Vacancy> = employer.vacancies

    fun update(
        employer: Employer,
        newAdditionalInfo: String?,
        newCompanyName: String?,
    ): Employer =
        employerRepository.save(
            employer.apply {
                additionalInfo = newAdditionalInfo ?: additionalInfo
                companyName = newCompanyName ?: companyName
            },
        )
}
