package ru.study.recruting.controller.dto

import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.NotNull

data class EmployerDto(
    var companyName: String?,
    var additionalInfo: String? = null,
    @NotNull(message = "Vacancies list should not be null")
    val vacancies: List<VacancyDto> = emptyList(),
    @NotNull(message = "Id should not be null")
    val id: Long,
)
