package ru.study.recruting.controller.impl

import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.enums.ParameterIn
import io.swagger.v3.oas.annotations.media.Content
import io.swagger.v3.oas.annotations.media.Schema
import io.swagger.v3.oas.annotations.responses.ApiResponse
import io.swagger.v3.oas.annotations.security.SecurityRequirement
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.hateoas.CollectionModel
import org.springframework.hateoas.EntityModel
import org.springframework.hateoas.server.mvc.WebMvcLinkBuilder.linkTo
import org.springframework.hateoas.server.mvc.WebMvcLinkBuilder.methodOn
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import ru.study.recruting.controller.dto.ApplicantDto
import ru.study.recruting.controller.dto.CreateApplicantRqDto
import ru.study.recruting.controller.dto.ErrorResponseDto
import ru.study.recruting.controller.dto.UpdateApplicantRqDto
import ru.study.recruting.controller.dto.VacancyDto
import ru.study.recruting.controller.dto.VacancyResponseDto
import ru.study.recruting.exception.NoAccessException
import ru.study.recruting.exception.NotFoundException
import ru.study.recruting.service.ApplicantService
import ru.study.recruting.service.converter.DtoConverter
import io.swagger.v3.oas.annotations.parameters.RequestBody as SwaggerRequestBody

@Tag(name = "applicant")
@RequestMapping("/applicant", "/recruiting/applicant")
@SecurityRequirement(name = "bearerAuth")
@RestController
class ApplicantController(
    private val applicantService: ApplicantService,
) {

    @Operation(
        summary = "Create applicant",
        responses = [
            ApiResponse(
                responseCode = "200",
                description = "Successful creating",
                useReturnTypeSchema = true,
            ),
            ApiResponse(
                responseCode = "409",
                description = "Could not create due to a conflict",
                content = [
                    Content(
                        mediaType = "application/json",
                        schema = Schema(implementation = ErrorResponseDto::class),
                    ),
                ],
            ),
        ],
    )
    @PostMapping("/create")
    fun create(
        @Parameter(hidden = true) @AuthenticationPrincipal userId: Long,
        @SwaggerRequestBody(
            description = "Data for creating applicant",
            required = true,
            content = [
                Content(
                    mediaType = "application/json",
                    schema = Schema(implementation = CreateApplicantRqDto::class),
                ),
            ],
        ) @RequestBody createApplicantRqDto: CreateApplicantRqDto,
    ): EntityModel<ApplicantDto> {
        checkAccess(userId, createApplicantRqDto.id)
        val applicant =
            DtoConverter.convertToDto(
                applicantService.createApplicant(
                    createApplicantRqDto.id,
                    createApplicantRqDto.username,
                    createApplicantRqDto.additionalInfo,
                    createApplicantRqDto.resumeContent,
                ),
            )
        return EntityModel.of(
            applicant,
            linkTo(methodOn(ApplicantController::class.java).create(userId, createApplicantRqDto)).withSelfRel(),
            linkTo(
                methodOn(ApplicantController::class.java).viewFeedbacks(applicant.id, applicant.id),
            ).withRel("feedbacks"),
            linkTo(
                methodOn(ApplicantController::class.java).viewRespondedVacancies(applicant.id, applicant.id),
            ).withRel("vacancies"),
        )
    }

    @Operation(
        summary = "Update applicant",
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
    @PostMapping("/{applicant_id}")
    fun update(
        @Parameter(hidden = true) @AuthenticationPrincipal userId: Long,
        @Parameter(
            name = "applicant_id",
            description = "Id of the applicant to update",
            `in` = ParameterIn.PATH,
            required = true,
        )
        @PathVariable("applicant_id") applicantId: Long,
        @SwaggerRequestBody(
            description = "Data for updating applicant",
            required = true,
            content = [
                Content(
                    mediaType = "application/json",
                    schema = Schema(implementation = UpdateApplicantRqDto::class),
                ),
            ],
        ) @RequestBody updateApplicantRqDto: UpdateApplicantRqDto,
    ): EntityModel<ApplicantDto> {
        checkAccess(userId, applicantId)
        return EntityModel.of(
            DtoConverter.convertToDto(
                applicantService.update(
                    applicantId,
                    updateApplicantRqDto.newUsername,
                    updateApplicantRqDto.newAdditionalInfo,
                    updateApplicantRqDto.newResumeContent,
                ),
            ),
            linkTo(
                methodOn(ApplicantController::class.java).update(userId, applicantId, updateApplicantRqDto),
            ).withSelfRel(),
            linkTo(methodOn(ApplicantController::class.java).get(userId, applicantId)).withRel("get"),
            linkTo(methodOn(ApplicantController::class.java).viewFeedbacks(userId, applicantId)).withRel("feedbacks"),
            linkTo(
                methodOn(ApplicantController::class.java).viewRespondedVacancies(userId, applicantId),
            ).withRel("vacancies"),
        )
    }

    @Operation(
        summary = "Get applicant",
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
    @GetMapping("/{applicant_id}")
    fun get(
        @Parameter(hidden = true) @AuthenticationPrincipal userId: Long,
        @Parameter(
            name = "applicant_id",
            description = "Id of the applicant to get",
            `in` = ParameterIn.PATH,
            required = true,
        )
        @PathVariable("applicant_id") applicantId: Long,
    ): EntityModel<ApplicantDto> {
        checkAccess(userId, applicantId)
        val applicant = applicantService.getProfile(applicantId)
        return EntityModel.of(
            DtoConverter.convertToDto(
                applicant,
            ),
            linkTo(methodOn(ApplicantController::class.java).get(userId, applicantId)).withSelfRel(),
            linkTo(methodOn(ApplicantController::class.java).viewFeedbacks(userId, applicantId)).withRel("feedbacks"),
            linkTo(
                methodOn(ApplicantController::class.java).viewRespondedVacancies(userId, applicantId),
            ).withRel("vacancies"),
        )
    }

    @Operation(
        summary = "Respond to a vacancy",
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
    @PutMapping("/respond/{applicant_id}/{vacancy_id}")
    fun respondToVacancy(
        @Parameter(hidden = true) @AuthenticationPrincipal userId: Long,
        @Parameter(
            description = "Id of the responding applicant",
            `in` = ParameterIn.PATH,
            required = true,
        ) @PathVariable("applicant_id") applicantId: Long,
        @Parameter(
            description = "Id of the vacancy that is being responding",
            `in` = ParameterIn.PATH,
            required = true,
        ) @PathVariable("vacancy_id") vacancyId: Long,
    ) {
        checkAccess(userId, applicantId)
        applicantService.respondToAVacancy(applicantId, vacancyId)
    }

    @Operation(
        summary = "View all available feedbacks",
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
    @GetMapping("/feedback/{applicant_id}")
    fun viewFeedbacks(
        @Parameter(hidden = true) @AuthenticationPrincipal userId: Long,
        @Parameter(
            description = "Id of the applicant",
            `in` = ParameterIn.PATH,
            required = true,
        ) @PathVariable("applicant_id") applicantId: Long,
    ): CollectionModel<VacancyResponseDto> {
        checkAccess(userId, applicantId)
        val applicant =
            applicantService.getById(applicantId) ?: throw NotFoundException("Applicant with id $applicantId")
        return CollectionModel.of(
            applicantService.getResponsesByApplicant(applicant).map { DtoConverter.convertToDto(it) },
            linkTo(methodOn(ApplicantController::class.java).viewFeedbacks(userId, applicantId)).withSelfRel(),
            linkTo(
                methodOn(ApplicantController::class.java).viewRespondedVacancies(userId, applicantId),
            ).withRel("vacancies"),
        )
    }

    @Tag(name = "vacancy")
    @Operation(
        summary = "View all responded vacancies",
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
    @GetMapping("/vacancy/{applicant_id}")
    fun viewRespondedVacancies(
        @Parameter(hidden = true) @AuthenticationPrincipal userId: Long,
        @Parameter(
            description = "Id of the responding applicant",
            `in` = ParameterIn.PATH,
            required = true,
        ) @PathVariable("applicant_id") applicantId: Long,
    ): CollectionModel<VacancyDto> {
        checkAccess(userId, applicantId)
        val applicant =
            applicantService.getById(applicantId) ?: throw NotFoundException("Applicant with id $applicantId")
        return CollectionModel.of(
            applicantService.getVacanciesByApplicant(applicant).map { DtoConverter.convertToDto(it) },
            linkTo(methodOn(ApplicantController::class.java).viewRespondedVacancies(userId, applicantId)).withSelfRel(),
            linkTo(
                methodOn(ApplicantController::class.java).viewRespondedVacancies(userId, applicantId),
            ).withRel("vacancies"),
        )
    }

    private fun checkAccess(userId: Long, applicantId: Long) {
        if (userId != applicantId) {
            throw NoAccessException("No access to this data")
        }
    }
}
