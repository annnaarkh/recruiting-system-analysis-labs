package ru.study.recruting.controller.impl

import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.enums.ParameterIn
import io.swagger.v3.oas.annotations.media.Content
import io.swagger.v3.oas.annotations.media.Schema
import io.swagger.v3.oas.annotations.responses.ApiResponse
import io.swagger.v3.oas.annotations.security.SecurityRequirement
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import org.springframework.hateoas.CollectionModel
import org.springframework.hateoas.EntityModel
import org.springframework.hateoas.server.mvc.WebMvcLinkBuilder.linkTo
import org.springframework.hateoas.server.mvc.WebMvcLinkBuilder.methodOn
import org.springframework.http.HttpStatus
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import ru.study.recruting.controller.dto.CreateEmployerRqDto
import ru.study.recruting.controller.dto.EmployerDto
import ru.study.recruting.controller.dto.ErrorResponseDto
import ru.study.recruting.controller.dto.IncomingResponseDto
import ru.study.recruting.controller.dto.ResponseStatusDto
import ru.study.recruting.controller.dto.UpdateEmployerRqDto
import ru.study.recruting.controller.dto.VacancyDto
import ru.study.recruting.controller.dto.VacancyInfoRqDto
import ru.study.recruting.domain.VacancyDetails
import ru.study.recruting.domain.VacancyResponseId
import ru.study.recruting.exception.NoAccessException
import ru.study.recruting.exception.NotFoundException
import ru.study.recruting.service.EmployerService
import ru.study.recruting.service.VacancyResponseService
import ru.study.recruting.service.VacancyService
import ru.study.recruting.service.converter.DtoConverter
import io.swagger.v3.oas.annotations.parameters.RequestBody as SwaggerRequestBody

@Tag(name = "employer")
@RequestMapping("/employer", "/recruiting/employer")
@SecurityRequirement(name = "bearerAuth")
@RestController
class EmployerController(
    private val employerService: EmployerService,
    private val vacancyResponseService: VacancyResponseService,
    private val vacancyService: VacancyService,
) {
    @Operation(
        summary = "Create employer",
        responses = [
            ApiResponse(
                responseCode = "200",
                description = "Successful creating",
                useReturnTypeSchema = true,
            ),
        ],
    )
    @ResponseStatus(HttpStatus.OK)
    @PostMapping("/create")
    fun create(
        @Parameter(hidden = true) @AuthenticationPrincipal userId: Long,
        @SwaggerRequestBody(
            description = "Data for creating employer",
            required = true,
            content = [
                Content(
                    mediaType = "application/json",
                    schema = Schema(implementation = CreateEmployerRqDto::class),
                ),
            ],
        ) @RequestBody createEmployerRqDto: CreateEmployerRqDto,
    ): EntityModel<EmployerDto> {
        checkAccess(userId, createEmployerRqDto.id)
        val employer =
            DtoConverter.convertToDto(
                employerService.createEmployer(
                    id = createEmployerRqDto.id,
                    createEmployerRqDto.companyName,
                    createEmployerRqDto.additionalInfo,
                ),
            )
        return EntityModel.of(
            employer,
            linkTo(methodOn(EmployerController::class.java).create(userId, createEmployerRqDto)).withSelfRel(),
            linkTo(
                methodOn(EmployerController::class.java).viewVacancies(employer.id, employer.id),
            ).withRel("vacancies"),
        )
    }

    @Operation(
        summary = "Update employer",
        responses = [
            ApiResponse(
                responseCode = "200",
                description = "Successful updating",
                useReturnTypeSchema = true,
            ),
            ApiResponse(
                responseCode = "403",
                description = "Access denied",
                content = [
                    Content(
                        mediaType = "application/json",
                        schema = Schema(implementation = ErrorResponseDto::class),
                    ),
                ],
            ),
            ApiResponse(
                responseCode = "404",
                description = "Not found",
                content = [
                    Content(
                        mediaType = "application/json",
                        schema = Schema(implementation = ErrorResponseDto::class),
                    ),
                ],
            ),
        ],
    )
    @PostMapping("/{employer_id}")
    fun update(
        @Parameter(hidden = true) @AuthenticationPrincipal userId: Long,
        @Parameter(
            description = "Id of the employer to update",
            `in` = ParameterIn.PATH,
        ) @PathVariable("employer_id") employerId: Long,
        @SwaggerRequestBody(
            description = "Data for updating employer",
            required = true,
            content = [
                Content(
                    mediaType = "application/json",
                    schema = Schema(implementation = UpdateEmployerRqDto::class),
                ),
            ],
        ) @RequestBody updateEmployerRqDto: UpdateEmployerRqDto,
    ): EntityModel<EmployerDto> {
        checkAccess(userId, employerId)
        val employer = employerService.getById(employerId) ?: throw NotFoundException("Employer with id $employerId")
        return EntityModel.of(
            DtoConverter.convertToDto(
                employerService.update(
                    employer,
                    updateEmployerRqDto.newAdditionalInfo,
                    updateEmployerRqDto.newCompanyName,
                ),
            ),
            linkTo(
                methodOn(EmployerController::class.java).update(userId, employerId, updateEmployerRqDto),
            ).withSelfRel(),
            linkTo(methodOn(EmployerController::class.java).get(userId, employerId)).withRel("get"),
            linkTo(methodOn(EmployerController::class.java).viewVacancies(userId, employerId)).withRel("vacancies"),
        )
    }

    @Operation(
        summary = "Get employer",
        responses = [
            ApiResponse(
                responseCode = "200",
                description = "Successful updating",
                useReturnTypeSchema = true,
            ),
            ApiResponse(
                responseCode = "403",
                description = "Access denied",
                content = [
                    Content(
                        mediaType = "application/json",
                        schema = Schema(implementation = ErrorResponseDto::class),
                    ),
                ],
            ),
            ApiResponse(
                responseCode = "404",
                description = "Not found",
                content = [
                    Content(
                        mediaType = "application/json",
                        schema = Schema(implementation = ErrorResponseDto::class),
                    ),
                ],
            ),
        ],
    )
    @GetMapping("/{employer_id}")
    fun get(
        @Parameter(hidden = true) @AuthenticationPrincipal userId: Long,
        @Parameter(
            name = "employer_id",
            description = "Id of the employer to get",
            `in` = ParameterIn.PATH,
            required = true,
        )
        @PathVariable("employer_id") employerId: Long,
    ): EntityModel<EmployerDto> {
        checkAccess(userId, employerId)
        val employer = employerService.getById(employerId) ?: throw NotFoundException("Employer with id $employerId")
        return EntityModel.of(
            DtoConverter.convertToDto(
                employer,
            ),
            linkTo(methodOn(EmployerController::class.java).get(userId, employerId)).withSelfRel(),
            linkTo(methodOn(EmployerController::class.java).viewVacancies(userId, employerId)).withRel("vacancies"),
        )
    }

    @Operation(
        summary = "Add new vacancy",
        responses = [
            ApiResponse(
                responseCode = "200",
                description = "Success",
                useReturnTypeSchema = true,
            ),
            ApiResponse(
                responseCode = "403",
                description = "Access denied",
                content = [
                    Content(
                        mediaType = "application/json",
                        schema = Schema(implementation = ErrorResponseDto::class),
                    ),
                ],
            ),
            ApiResponse(
                responseCode = "404",
                description = "Not found",
                content = [
                    Content(
                        mediaType = "application/json",
                        schema = Schema(implementation = ErrorResponseDto::class),
                    ),
                ],
            ),
        ],
    )
    @PostMapping("/vacancy/create/{employer_id}")
    fun addVacancy(
        @Parameter(hidden = true) @AuthenticationPrincipal userId: Long,
        @Parameter(
            description = "Id of the employer creating vacancy",
            `in` = ParameterIn.PATH,
        ) @PathVariable("employer_id") employerId: Long,
        @SwaggerRequestBody(
            description = "Data for creating vacancy",
            required = true,
            content = [
                Content(
                    mediaType = "application/json",
                    schema = Schema(implementation = VacancyInfoRqDto::class),
                ),
            ],
        ) @Valid @RequestBody createVacancyRqDto: VacancyInfoRqDto,
    ): EntityModel<VacancyDto> {
        checkAccess(userId, employerId)
        val employer = employerService.getById(employerId) ?: throw NotFoundException("Employer with id $employerId")
        return EntityModel.of(
            DtoConverter.convertToDto(
                vacancyService.createVacancy(employer, createVacancyRqDto.toDetails()),
            ),
            linkTo(
                methodOn(EmployerController::class.java).addVacancy(userId, employerId, createVacancyRqDto),
            ).withSelfRel(),
            linkTo(methodOn(EmployerController::class.java).viewVacancies(userId, employerId)).withRel("vacancies"),
        )
    }

    @Operation(
        summary = "Update vacancy",
        responses = [
            ApiResponse(
                responseCode = "200",
                description = "Successful updating",
                useReturnTypeSchema = true,
            ),
            ApiResponse(
                responseCode = "403",
                description = "Access denied",
                content = [
                    Content(
                        mediaType = "application/json",
                        schema = Schema(implementation = ErrorResponseDto::class),
                    ),
                ],
            ),
            ApiResponse(
                responseCode = "404",
                description = "Not found",
                content = [
                    Content(
                        mediaType = "application/json",
                        schema = Schema(implementation = ErrorResponseDto::class),
                    ),
                ],
            ),
        ],
    )
    @PostMapping("/vacancy/update/{vacancy_id}")
    fun updateVacancy(
        @Parameter(hidden = true) @AuthenticationPrincipal userId: Long,
        @Parameter(
            description = "Id of the vacancy to update",
            `in` = ParameterIn.PATH,
        ) @PathVariable("vacancy_id") vacancyId: Long,
        @SwaggerRequestBody(
            description = "Data for updating vacancy",
            required = true,
            content = [
                Content(
                    mediaType = "application/json",
                    schema = Schema(implementation = VacancyInfoRqDto::class),
                ),
            ],
        ) @Valid @RequestBody updateVacancyRqDto: VacancyInfoRqDto,
    ): EntityModel<VacancyDto> {
        val vacancy = vacancyService.updateVacancy(userId, vacancyId, updateVacancyRqDto.toDetails())
        return EntityModel.of(
            DtoConverter.convertToDto(vacancy),
            linkTo(
                methodOn(EmployerController::class.java).updateVacancy(userId, vacancyId, updateVacancyRqDto),
            ).withSelfRel(),
            linkTo(methodOn(EmployerController::class.java).get(userId, vacancy.employer.id)).withRel("employer"),
            linkTo(
                methodOn(EmployerController::class.java).viewVacancies(userId, vacancy.employer.id),
            ).withRel("employer_vacancies"),
        )
    }

    @Operation(
        summary = "Delete vacancy",
        responses = [
            ApiResponse(
                responseCode = "200",
                description = "Success",
                content = [Content()],
            ),
            ApiResponse(
                responseCode = "403",
                description = "Access denied",
                content = [
                    Content(
                        mediaType = "application/json",
                        schema = Schema(implementation = ErrorResponseDto::class),
                    ),
                ],
            ),
            ApiResponse(
                responseCode = "409",
                description = "The vacancy has interview booking history",
                content = [
                    Content(
                        mediaType = "application/json",
                        schema = Schema(implementation = ErrorResponseDto::class),
                    ),
                ],
            ),
        ],
    )
    @DeleteMapping("/vacancy/delete/{vacancy_id}")
    fun deleteVacancy(
        @Parameter(hidden = true) @AuthenticationPrincipal userId: Long,
        @Parameter(
            description = "Id of the vacancy to delete",
            `in` = ParameterIn.PATH,
        ) @PathVariable("vacancy_id") vacancyId: Long,
    ) {
        vacancyService.deleteVacancy(userId, vacancyId)
    }

    @Operation(summary = "List applicants, resumes and response statuses for an owned vacancy")
    @GetMapping("/vacancy/{vacancyId}/responses")
    fun incomingResponses(
        @Parameter(hidden = true) @AuthenticationPrincipal userId: Long,
        @PathVariable vacancyId: Long,
    ): List<IncomingResponseDto> = vacancyService.getResponsesByVacancy(userId, vacancyId)

    @Operation(
        summary = "Give feedback on applicant respond",
        responses = [
            ApiResponse(
                responseCode = "200",
                description = "Successful respond",
                content = [Content()],
            ),
            ApiResponse(
                responseCode = "403",
                description = "Access denied",
                content = [
                    Content(
                        mediaType = "application/json",
                        schema = Schema(implementation = ErrorResponseDto::class),
                    ),
                ],
            ),
            ApiResponse(
                responseCode = "404",
                description = "Not found",
                content = [
                    Content(
                        mediaType = "application/json",
                        schema = Schema(implementation = ErrorResponseDto::class),
                    ),
                ],
            ),
            ApiResponse(
                responseCode = "400",
                description = "Bad request",
                content = [
                    Content(
                        mediaType = "application/json",
                        schema = Schema(implementation = ErrorResponseDto::class),
                    ),
                ],
            ),
            ApiResponse(
                responseCode = "409",
                description = "The approved response has an uncancelled booking",
                content = [
                    Content(
                        mediaType = "application/json",
                        schema = Schema(implementation = ErrorResponseDto::class),
                    ),
                ],
            ),
        ],
    )
    @PutMapping("/feedback/{employer_id}/{vacancy_id}/{applicant_id}/{response_status}")
    fun giveFeedbacks(
        @Parameter(hidden = true) @AuthenticationPrincipal userId: Long,
        @Parameter(
            description = "Id of employer giving feedback",
            `in` = ParameterIn.PATH,
        ) @PathVariable("employer_id") employerId: Long,
        @Parameter(description = "Id of the vacancy", `in` = ParameterIn.PATH) @PathVariable("vacancy_id") vacancyId:
            Long,
        @Parameter(
            description = "Id of the applicant, who is being given feedback",
            `in` = ParameterIn.PATH,
        ) @PathVariable("applicant_id") applicantId: Long,
        @Parameter(
            description = "New status of the applicant response",
            `in` = ParameterIn.PATH,
        ) @PathVariable("response_status") responseStatusDto: ResponseStatusDto,
    ) {
        checkAccess(userId, employerId)
        vacancyResponseService.processResponse(
            employerId,
            VacancyResponseId(applicantId, vacancyId),
            DtoConverter.convertFromDto(responseStatusDto),
        )
    }

    @Operation(
        summary = "Get all vacancies of the employer",
        responses = [
            ApiResponse(
                responseCode = "200",
                description = "Successful respond",
                useReturnTypeSchema = true,
            ),
            ApiResponse(
                responseCode = "403",
                description = "Access denied",
                content = [
                    Content(
                        mediaType = "application/json",
                        schema = Schema(implementation = ErrorResponseDto::class),
                    ),
                ],
            ),
            ApiResponse(
                responseCode = "404",
                description = "Not found",
                content = [
                    Content(
                        mediaType = "application/json",
                        schema = Schema(implementation = ErrorResponseDto::class),
                    ),
                ],
            ),
        ],
    )
    @GetMapping("/vacancy/{employer_id}")
    fun viewVacancies(
        @Parameter(hidden = true) @AuthenticationPrincipal userId: Long,
        @Parameter(description = "Id of the employer", `in` = ParameterIn.PATH) @PathVariable("employer_id") employerId:
            Long,
    ): CollectionModel<VacancyDto> {
        checkAccess(userId, employerId)
        val employer = employerService.getById(employerId) ?: throw NotFoundException("Employer with id $employerId")
        return CollectionModel.of(
            employerService.getAllVacancies(employer).map { DtoConverter.convertToDto(it) },
            linkTo(methodOn(EmployerController::class.java).viewVacancies(userId, employerId)).withSelfRel(),
        )
    }

    private fun checkAccess(userId: Long, employerId: Long) {
        if (userId != employerId) {
            throw NoAccessException("No access to this data")
        }
    }
}

private fun VacancyInfoRqDto.toDetails() = VacancyDetails(title, salary, requirements, additionalInfo)
