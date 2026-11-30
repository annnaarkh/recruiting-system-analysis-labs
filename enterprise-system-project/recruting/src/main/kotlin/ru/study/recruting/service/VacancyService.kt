package ru.study.recruting.service

import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import ru.study.recruting.controller.dto.IncomingResponseDto
import ru.study.recruting.domain.Employer
import ru.study.recruting.domain.Vacancy
import ru.study.recruting.domain.VacancyDetails
import ru.study.recruting.exception.ConflictException
import ru.study.recruting.exception.NoAccessException
import ru.study.recruting.exception.NotFoundException
import ru.study.recruting.repository.InterviewBookingRepository
import ru.study.recruting.repository.VacancyRepository
import ru.study.recruting.repository.VacancyResponseRepository
import kotlin.jvm.optionals.getOrNull

@Service
class VacancyService(
    private val vacancyRepository: VacancyRepository,
    private val vacancyResponseRepository: VacancyResponseRepository,
    private val bookingRepository: InterviewBookingRepository,
) {
    fun getAll() = vacancyRepository.findAll()

    fun createVacancy(
        employer: Employer,
        details: VacancyDetails,
    ): Vacancy =
        vacancyRepository.save(
            Vacancy(details.title, details.salary, employer, details.requirements, details.additionalInfo),
        )

    @Transactional
    fun updateVacancy(
        userId: Long,
        vacancyId: Long,
        changes: VacancyDetails,
    ): Vacancy {
        val vacancy =
            vacancyRepository.findByIdForUpdate(vacancyId) ?: throw NotFoundException("Vacancy with id $vacancyId")
        if (vacancy.employer.id != userId) {
            throw NoAccessException("No access to this data")
        }
        vacancy.title = changes.title
        vacancy.salary = changes.salary
        vacancy.requirements = changes.requirements ?: vacancy.requirements
        vacancy.additionalInfo = changes.additionalInfo ?: vacancy.additionalInfo
        return vacancy
    }

    fun getById(id: Long): Vacancy? = vacancyRepository.findById(id).getOrNull()

    @Transactional
    fun deleteVacancy(
        userId: Long,
        vacancyId: Long,
    ) {
        val vacancy = vacancyRepository.findByIdForUpdate(vacancyId) ?: return
        if (vacancy.employer.id != userId) {
            throw NoAccessException("No access to this data")
        }
        if (bookingRepository.existsByVacancyId(vacancyId)) {
            throw ConflictException("The vacancy has interview booking history")
        }
        vacancyResponseRepository.deleteByVacancy(vacancy)
        vacancyRepository.delete(vacancy)
    }

    @Transactional(readOnly = true)
    fun getResponsesByVacancy(
        userId: Long,
        vacancyId: Long,
    ): List<IncomingResponseDto> {
        val vacancy = getById(vacancyId) ?: throw NotFoundException("Vacancy with id $vacancyId")
        if (vacancy.employer.id != userId) throw NoAccessException("The vacancy does not belong to the employer")
        return vacancyResponseRepository.findIncomingByVacancyId(vacancyId)
    }
}
