package ru.study.recruting.controller.dto

import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.NotNull
import ru.study.recruting.domain.ResponseStatus

data class VacancyResponseDto(
    @NotNull(message = "Applicant id should not be null")
    val applicantId: Long,
    @NotNull(message = "Vacancy id should not be null")
    val vacancyId: Long,
    @NotNull(message = "Response status should not be null")
    var responseStatus: ResponseStatusDto,
)

data class IncomingResponseDto(
    val applicantId: Long,
    @field:Schema(nullable = true)
    val username: String?,
    @field:Schema(nullable = true)
    val resumeContent: String?,
    val responseStatus: ResponseStatus,
)
