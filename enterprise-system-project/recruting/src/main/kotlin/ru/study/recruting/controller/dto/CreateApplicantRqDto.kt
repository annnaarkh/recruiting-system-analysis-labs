package ru.study.recruting.controller.dto

import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.NotNull

data class CreateApplicantRqDto(
    @NotNull(message = "Id should not be null")
    val id: Long,
    val username: String?,
    val additionalInfo: String? = null,
    val resumeContent: String? = null,
)
