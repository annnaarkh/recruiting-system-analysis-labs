package ru.study.recruting.controller.dto

import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.NotNull

data class CreateEmployerRqDto(
    @NotNull(message = "Id should not be null")
    val id: Long,
    @NotBlank(message = "Company name should not be blank")
    var companyName: String?,
    var additionalInfo: String? = null,
)
