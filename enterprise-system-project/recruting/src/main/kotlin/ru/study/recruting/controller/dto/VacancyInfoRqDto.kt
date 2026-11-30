package ru.study.recruting.controller.dto

import com.fasterxml.jackson.annotation.JsonProperty
import com.fasterxml.jackson.annotation.JsonSetter
import com.fasterxml.jackson.annotation.Nulls
import jakarta.validation.constraints.Min
import jakarta.validation.constraints.NotBlank

data class VacancyInfoRqDto(
    @field:NotBlank(message = "Vacancy title should not be blank")
    val title: String,
    @param:JsonProperty(required = true)
    @param:JsonSetter(nulls = Nulls.FAIL)
    @field:Min(0, message = "Salary should not be less than 0")
    var salary: Int,
    var requirements: String? = null,
    var additionalInfo: String? = null,
)
