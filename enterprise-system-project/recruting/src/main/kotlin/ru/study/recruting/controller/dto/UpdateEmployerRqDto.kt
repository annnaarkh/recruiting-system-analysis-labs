package ru.study.recruting.controller.dto

import jakarta.validation.constraints.NotBlank

data class UpdateEmployerRqDto(
    @NotBlank(message = "Company name should not be blank")
    var newCompanyName: String? = null,
    var newAdditionalInfo: String? = null,
)
