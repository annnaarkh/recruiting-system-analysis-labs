package ru.study.recruting.controller.dto

import jakarta.persistence.Column
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.NotNull

data class ResumeDto(
    @NotNull(message = "Resume should not be null")
    @NotBlank(message = "Resume should not be blank")
    var content: String,

    @NotNull(message = "Applicant id should not be null")
    val applicantId: Long,

    @NotNull(message = "Id should not be null")
    val id: Long,
)
