package ru.study.recruting.service.converter

import ru.study.recruting.controller.dto.ApplicantDto
import ru.study.recruting.controller.dto.EmployerDto
import ru.study.recruting.controller.dto.InterviewBookingDto
import ru.study.recruting.controller.dto.InterviewSlotDto
import ru.study.recruting.controller.dto.ResponseStatusDto
import ru.study.recruting.controller.dto.ResumeDto
import ru.study.recruting.controller.dto.VacancyDto
import ru.study.recruting.controller.dto.VacancyResponseDto
import ru.study.recruting.domain.Applicant
import ru.study.recruting.domain.ApplicantProfile
import ru.study.recruting.domain.Employer
import ru.study.recruting.domain.InterviewBooking
import ru.study.recruting.domain.InterviewSlot
import ru.study.recruting.domain.ResponseStatus
import ru.study.recruting.domain.Resume
import ru.study.recruting.domain.Vacancy
import ru.study.recruting.domain.VacancyResponse

object DtoConverter {
    fun convertToDto(model: InterviewSlot): InterviewSlotDto =
        InterviewSlotDto(
            id = requireNotNull(model.id),
            vacancyId = requireNotNull(model.vacancy.id),
            startsAt = model.startsAt,
            endsAt = model.endsAt(),
            durationMinutes = model.durationMinutes,
            bookingCutoffMinutes = model.bookingCutoffMinutes,
            cancelledAt = model.cancelledAt,
        )

    fun convertToDto(model: InterviewBooking): InterviewBookingDto =
        InterviewBookingDto(
            id = requireNotNull(model.id),
            slotId = requireNotNull(model.slot.id),
            vacancyId = model.vacancyId,
            applicantId = model.applicantId,
            startsAt = model.slot.startsAt,
            endsAt = model.endsAt(),
            bookedAt = model.bookedAt,
            cancelledAt = model.cancelledAt,
            cancelledByEmployer = model.cancelledByEmployer,
        )

    fun convertToDto(model: Applicant): ApplicantDto =
        ApplicantDto(
            username = model.username,
            additionalInfo = model.additionalInfo,
            resume = model.resume?.let { convertToDto(it) },
            id = model.id,
        )

    fun convertToDto(profile: ApplicantProfile): ApplicantDto =
        ApplicantDto(
            id = profile.id,
            username = profile.username,
            additionalInfo = profile.additionalInfo,
            resume =
                profile.resumeId?.let { resumeId ->
                    ResumeDto(content = requireNotNull(profile.resumeContent), applicantId = profile.id, id = resumeId)
                },
        )

    fun convertToDto(model: Resume): ResumeDto =
        ResumeDto(
            content = model.content,
            applicantId = model.applicant.id,
            id = model.id!!,
        )

    fun convertToDto(model: VacancyResponse): VacancyResponseDto =
        VacancyResponseDto(
            applicantId = model.applicant.id,
            vacancyId = model.vacancy.id!!,
            responseStatus = convertToDto(model.responseStatus),
        )

    fun convertToDto(model: ResponseStatus): ResponseStatusDto =
        when (model) {
            ResponseStatus.WAITING -> ResponseStatusDto.WAITING
            ResponseStatus.APPROVED -> ResponseStatusDto.APPROVED
            ResponseStatus.DECLINED -> ResponseStatusDto.DECLINED
        }

    fun convertToDto(model: Vacancy): VacancyDto =
        VacancyDto(
            title = model.title,
            salary = model.salary,
            employerId = model.employer.id,
            requirements = model.requirements,
            additionalInfo = model.additionalInfo,
            id = model.id!!,
        )

    fun convertToDto(model: Employer): EmployerDto =
        EmployerDto(
            companyName = model.companyName,
            additionalInfo = model.additionalInfo,
            id = model.id,
        )

    fun convertFromDto(dto: ResponseStatusDto): ResponseStatus =
        when (dto) {
            ResponseStatusDto.WAITING -> ResponseStatus.WAITING
            ResponseStatusDto.APPROVED -> ResponseStatus.APPROVED
            ResponseStatusDto.DECLINED -> ResponseStatus.DECLINED
        }
}
