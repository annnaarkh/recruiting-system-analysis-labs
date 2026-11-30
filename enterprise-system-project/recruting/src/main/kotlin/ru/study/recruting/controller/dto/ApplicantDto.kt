package ru.study.recruting.controller.dto

import jakarta.persistence.Column
import jakarta.validation.constraints.NotNull

data class ApplicantDto(
    var username: String?,
    @Column(name = "additional_info")
    var additionalInfo: String? = null,
    var resume: ResumeDto? = null,
    @NotNull(message = "Id should not be null")
    val id: Long,
)
