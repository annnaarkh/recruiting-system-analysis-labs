package ru.study.recruting.controller.impl

import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.responses.ApiResponse
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.hateoas.CollectionModel
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import ru.study.recruting.controller.dto.VacancyDto
import ru.study.recruting.service.VacancyService
import ru.study.recruting.service.converter.DtoConverter

@Tag(name = "vacancy")
@RequestMapping("/vacancy", "/recruiting/vacancy")
@RestController
class VacancyController(
    private val vacancyService: VacancyService,
) {
    @Operation(
        summary = "View all vacancies",
        responses = [
            ApiResponse(
                responseCode = "200",
                description = "Success",
                useReturnTypeSchema = true,
            ),
        ],
    )
    @GetMapping("", "/")
    fun viewAllVacancies(): CollectionModel<VacancyDto> =
        CollectionModel.of(
            vacancyService.getAll().map { DtoConverter.convertToDto(it) },
        )
}
