package ru.study.recruting.service

import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import ru.study.recruting.domain.Applicant
import ru.study.recruting.domain.ResponseStatus
import ru.study.recruting.domain.Vacancy
import ru.study.recruting.domain.VacancyResponse
import ru.study.recruting.domain.VacancyResponseId
import ru.study.recruting.exception.BadRequestException
import ru.study.recruting.exception.ConflictException
import ru.study.recruting.exception.NotFoundException
import ru.study.recruting.repository.InterviewBookingRepository
import ru.study.recruting.repository.VacancyRepository
import ru.study.recruting.repository.VacancyResponseRepository
import kotlin.jvm.optionals.getOrNull

@Service
class VacancyResponseService(
    private val vacancyRepository: VacancyRepository,
    private val vacancyResponseRepository: VacancyResponseRepository,
    private val bookingRepository: InterviewBookingRepository,
) {
    @Transactional
    fun sendResponse(
        applicant: Applicant,
        vacancyId: Long,
    ): VacancyResponse {
        val vacancy = lockVacancy(vacancyId)
        val existing = vacancyResponseRepository.findById(VacancyResponseId(applicant.id, vacancyId)).getOrNull()
        return if (existing == null) {
            vacancyResponseRepository.save(VacancyResponse(applicant, vacancy, ResponseStatus.WAITING))
        } else {
            setStatus(existing, ResponseStatus.WAITING)
        }
    }

    @Transactional
    fun processResponse(
        employerId: Long,
        responseId: VacancyResponseId,
        newStatus: ResponseStatus,
    ): VacancyResponse {
        val vacancy = lockVacancy(responseId.vacancyId)
        if (vacancy.employer.id != employerId) {
            throw BadRequestException("The vacancy does not belong to the employer")
        }
        val response =
            vacancyResponseRepository.findById(responseId).getOrNull()
                ?: throw NotFoundException(
                    "Response by applicant ${responseId.applicantId} to vacancy ${responseId.vacancyId}",
                )
        return setStatus(response, newStatus)
    }

    private fun lockVacancy(vacancyId: Long): Vacancy =
        vacancyRepository.findByIdForUpdate(vacancyId)
            ?: throw NotFoundException("Vacancy with id $vacancyId")

    private fun setStatus(
        response: VacancyResponse,
        newStatus: ResponseStatus,
    ): VacancyResponse {
        if (response.responseStatus == ResponseStatus.APPROVED &&
            newStatus != ResponseStatus.APPROVED &&
            bookingRepository.existsByApplicantIdAndVacancyIdAndCancelledAtIsNull(
                response.id.applicantId,
                response.id.vacancyId,
            )
        ) {
            throw ConflictException("The approved response has an uncancelled booking")
        }
        response.responseStatus = newStatus
        return response
    }
}
