package ru.study.recruting.controller.dto

import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.Min
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.NotNull

data class VacancyDto(
    @NotNull(message = "Vacancy title should not be null")
    @NotBlank(message = "Vacancy title should not be blank")
    val title: String,
    @NotNull(message = "Salary should not be null")
    @NotBlank(message = "Salary should not be null")
    @Min(0, message = "Salary should not be less than 0")
    var salary: Int,
    @NotNull(message = "Employer id should not be null")
    val employerId: Long,
    @field:Schema(nullable = true)
    var requirements: String? = null,
    @field:Schema(nullable = true)
    var additionalInfo: String? = null,
    @NotNull(message = "Id should not be null")
    val id: Long,
)
