package ru.study.recruting.controller.dto

import jakarta.validation.constraints.NotBlank

data class UpdateApplicantRqDto(
    @NotBlank(message = "Username should not be blank")
    val newUsername: String? = null,
    val newAdditionalInfo: String? = null,
    val newResumeContent: String? = null,
)
