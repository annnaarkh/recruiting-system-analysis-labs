package ru.study.recruting.controller.impl

import com.fasterxml.jackson.databind.JsonNode
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.media.Content
import io.swagger.v3.oas.annotations.media.Schema
import io.swagger.v3.oas.annotations.responses.ApiResponse
import io.swagger.v3.oas.annotations.security.SecurityRequirement
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType.APPLICATION_JSON_VALUE
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController
import ru.study.recruting.controller.dto.ErrorResponseDto
import ru.study.recruting.controller.dto.InterviewBookingDto
import ru.study.recruting.controller.dto.InterviewSlotDto
import ru.study.recruting.controller.dto.PublishInterviewSlotRequest
import ru.study.recruting.controller.dto.RescheduleInterviewSlotRequest
import ru.study.recruting.controller.dto.UpdateBookingCutoffRequest
import ru.study.recruting.controller.dto.UpdateInterviewDurationRequest
import ru.study.recruting.exception.BadRequestException
import ru.study.recruting.service.InterviewService
import ru.study.recruting.service.converter.DtoConverter
import java.time.Instant
import java.time.OffsetDateTime
import java.time.format.DateTimeParseException

@Tag(name = "interview")
@ApiResponse(
    responseCode = "400",
    description = "Invalid request",
    content = [Content(mediaType = APPLICATION_JSON_VALUE, schema = Schema(implementation = ErrorResponseDto::class))],
)
@ApiResponse(
    responseCode = "403",
    description = "Access denied",
    content = [Content(mediaType = APPLICATION_JSON_VALUE, schema = Schema(implementation = ErrorResponseDto::class))],
)
@SecurityRequirement(name = "bearerAuth")
@RestController
@RequestMapping(path = ["", "/recruiting"], produces = [APPLICATION_JSON_VALUE])
class InterviewController(
    private val interviewService: InterviewService,
) {
    @Operation(summary = "Publish a future interview slot")
    @ApiResponse(responseCode = "201", description = "Published slot", useReturnTypeSchema = true)
    @ApiResponse(
        responseCode = "404",
        description = "Vacancy not found",
        content = [
            Content(
                mediaType = APPLICATION_JSON_VALUE,
                schema = Schema(implementation = ErrorResponseDto::class),
            ),
        ],
    )
    @PostMapping("/employer/vacancy/{vacancyId}/interview-slots", consumes = [APPLICATION_JSON_VALUE])
    @ResponseStatus(HttpStatus.CREATED)
    fun publishSlot(
        @Parameter(hidden = true) @AuthenticationPrincipal userId: Long,
        @PathVariable vacancyId: Long,
        @RequestBody request: PublishInterviewSlotRequest,
    ): InterviewSlotDto {
        val startsAt = parseTimestamp(request.startsAt, "startsAt")
        val cutoff = parseBookingCutoffMinutes(request.bookingCutoffMinutes)
        val duration = parseDurationMinutes(request.durationMinutes)
        return DtoConverter.convertToDto(interviewService.publishSlot(userId, vacancyId, startsAt, cutoff, duration))
    }

    @Operation(summary = "Update the booking cutoff of a slot before it starts")
    @ApiResponse(responseCode = "200", description = "Slot with the updated booking cutoff", useReturnTypeSchema = true)
    @ApiResponse(
        responseCode = "404",
        description = "Vacancy or slot in the vacancy not found",
        content = [
            Content(
                mediaType = APPLICATION_JSON_VALUE,
                schema = Schema(implementation = ErrorResponseDto::class),
            ),
        ],
    )
    @ApiResponse(
        responseCode = "409",
        description = "The slot is cancelled or has started",
        content = [
            Content(
                mediaType = APPLICATION_JSON_VALUE,
                schema = Schema(implementation = ErrorResponseDto::class),
            ),
        ],
    )
    @PutMapping(
        "/employer/vacancy/{vacancyId}/interview-slots/{slotId}/booking-cutoff",
        consumes = [APPLICATION_JSON_VALUE],
    )
    fun updateBookingCutoff(
        @Parameter(hidden = true) @AuthenticationPrincipal userId: Long,
        @PathVariable vacancyId: Long,
        @PathVariable slotId: Long,
        @RequestBody request: UpdateBookingCutoffRequest,
    ): InterviewSlotDto {
        val cutoff = parseBookingCutoffMinutes(request.bookingCutoffMinutes)
        return DtoConverter.convertToDto(interviewService.updateBookingCutoff(userId, vacancyId, slotId, cutoff))
    }

    @Operation(summary = "Update the duration of a future slot that is not booked")
    @ApiResponse(responseCode = "200", description = "Slot with the updated duration", useReturnTypeSchema = true)
    @ApiResponse(
        responseCode = "404",
        description = "Vacancy or slot in the vacancy not found",
        content = [
            Content(
                mediaType = APPLICATION_JSON_VALUE,
                schema = Schema(implementation = ErrorResponseDto::class),
            ),
        ],
    )
    @ApiResponse(
        responseCode = "409",
        description = "The slot is cancelled, has started or is booked",
        content = [
            Content(
                mediaType = APPLICATION_JSON_VALUE,
                schema = Schema(implementation = ErrorResponseDto::class),
            ),
        ],
    )
    @PutMapping("/employer/vacancy/{vacancyId}/interview-slots/{slotId}/duration", consumes = [APPLICATION_JSON_VALUE])
    fun updateDuration(
        @Parameter(hidden = true) @AuthenticationPrincipal userId: Long,
        @PathVariable vacancyId: Long,
        @PathVariable slotId: Long,
        @RequestBody request: UpdateInterviewDurationRequest,
    ): InterviewSlotDto {
        val duration = parseDurationMinutes(request.durationMinutes)
        return DtoConverter.convertToDto(interviewService.updateDuration(userId, vacancyId, slotId, duration))
    }

    @Operation(summary = "Reschedule an interview slot without booking history")
    @ApiResponse(responseCode = "200", description = "Rescheduled slot", useReturnTypeSchema = true)
    @ApiResponse(
        responseCode = "404",
        description = "Vacancy or slot in the vacancy not found",
        content = [
            Content(
                mediaType = APPLICATION_JSON_VALUE,
                schema = Schema(implementation = ErrorResponseDto::class),
            ),
        ],
    )
    @ApiResponse(
        responseCode = "409",
        description = "The slot has booking history, including cancelled bookings",
        content = [
            Content(
                mediaType = APPLICATION_JSON_VALUE,
                schema = Schema(implementation = ErrorResponseDto::class),
            ),
        ],
    )
    @PutMapping("/employer/vacancy/{vacancyId}/interview-slots/{slotId}/start", consumes = [APPLICATION_JSON_VALUE])
    fun rescheduleSlot(
        @Parameter(hidden = true) @AuthenticationPrincipal userId: Long,
        @PathVariable vacancyId: Long,
        @PathVariable slotId: Long,
        @RequestBody request: RescheduleInterviewSlotRequest,
    ): InterviewSlotDto {
        val startsAt = parseTimestamp(request.startsAt, "startsAt")
        return DtoConverter.convertToDto(interviewService.rescheduleSlot(userId, vacancyId, slotId, startsAt))
    }

    @Operation(summary = "Delete an interview slot without booking history")
    @ApiResponse(responseCode = "204", description = "Slot deleted")
    @ApiResponse(
        responseCode = "404",
        description = "Vacancy or slot in the vacancy not found",
        content = [
            Content(
                mediaType = APPLICATION_JSON_VALUE,
                schema = Schema(implementation = ErrorResponseDto::class),
            ),
        ],
    )
    @ApiResponse(
        responseCode = "409",
        description = "The slot has booking history, including cancelled bookings",
        content = [
            Content(
                mediaType = APPLICATION_JSON_VALUE,
                schema = Schema(implementation = ErrorResponseDto::class),
            ),
        ],
    )
    @DeleteMapping("/employer/vacancy/{vacancyId}/interview-slots/{slotId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun deleteSlot(
        @Parameter(hidden = true) @AuthenticationPrincipal userId: Long,
        @PathVariable vacancyId: Long,
        @PathVariable slotId: Long,
    ) {
        interviewService.deleteSlot(userId, vacancyId, slotId)
    }

    @Operation(summary = "List all interview slots for an owned vacancy")
    @ApiResponse(responseCode = "200", description = "Interview schedule", useReturnTypeSchema = true)
    @ApiResponse(
        responseCode = "404",
        description = "Vacancy not found",
        content = [
            Content(
                mediaType = APPLICATION_JSON_VALUE,
                schema = Schema(implementation = ErrorResponseDto::class),
            ),
        ],
    )
    @GetMapping("/employer/vacancy/{vacancyId}/interview-slots")
    fun employerSchedule(
        @Parameter(hidden = true) @AuthenticationPrincipal userId: Long,
        @PathVariable vacancyId: Long,
    ): List<InterviewSlotDto> = interviewService.employerSchedule(userId, vacancyId).map(DtoConverter::convertToDto)

    @Operation(summary = "List all bookings for an owned vacancy")
    @ApiResponse(responseCode = "200", description = "Booking history", useReturnTypeSchema = true)
    @ApiResponse(
        responseCode = "404",
        description = "Vacancy not found",
        content = [
            Content(
                mediaType = APPLICATION_JSON_VALUE,
                schema = Schema(implementation = ErrorResponseDto::class),
            ),
        ],
    )
    @GetMapping("/employer/vacancy/{vacancyId}/interview-bookings")
    fun employerHistory(
        @Parameter(hidden = true) @AuthenticationPrincipal userId: Long,
        @PathVariable vacancyId: Long,
    ): List<InterviewBookingDto> = interviewService.employerHistory(userId, vacancyId).map(DtoConverter::convertToDto)

    @Operation(summary = "Cancel an interview for an owned vacancy before it starts")
    @ApiResponse(responseCode = "200", description = "Booking cancelled by the employer", useReturnTypeSchema = true)
    @ApiResponse(
        responseCode = "404",
        description = "Vacancy or booking in the vacancy not found",
        content = [
            Content(
                mediaType = APPLICATION_JSON_VALUE,
                schema = Schema(implementation = ErrorResponseDto::class),
            ),
        ],
    )
    @ApiResponse(
        responseCode = "409",
        description = "Booking was cancelled or the slot has started",
        content = [
            Content(
                mediaType = APPLICATION_JSON_VALUE,
                schema = Schema(implementation = ErrorResponseDto::class),
            ),
        ],
    )
    @DeleteMapping("/employer/vacancy/{vacancyId}/interview-bookings/{bookingId}")
    fun cancelByEmployer(
        @Parameter(hidden = true) @AuthenticationPrincipal userId: Long,
        @PathVariable vacancyId: Long,
        @PathVariable bookingId: Long,
    ): InterviewBookingDto = DtoConverter.convertToDto(interviewService.cancelByEmployer(userId, vacancyId, bookingId))

    @Operation(summary = "List free slots with booking still open for an approved response")
    @ApiResponse(responseCode = "200", description = "Available interview slots", useReturnTypeSchema = true)
    @ApiResponse(
        responseCode = "404",
        description = "Vacancy not found",
        content = [
            Content(
                mediaType = APPLICATION_JSON_VALUE,
                schema = Schema(implementation = ErrorResponseDto::class),
            ),
        ],
    )
    @GetMapping("/applicant/vacancy/{vacancyId}/interview-slots")
    fun availableSlots(
        @Parameter(hidden = true) @AuthenticationPrincipal userId: Long,
        @PathVariable vacancyId: Long,
    ): List<InterviewSlotDto> = interviewService.availableSlots(userId, vacancyId).map(DtoConverter::convertToDto)

    @Operation(summary = "Book a slot for the candidate's approved response")
    @ApiResponse(responseCode = "201", description = "Created booking", useReturnTypeSchema = true)
    @ApiResponse(
        responseCode = "404",
        description = "Vacancy or slot in the vacancy not found",
        content = [
            Content(
                mediaType = APPLICATION_JSON_VALUE,
                schema = Schema(implementation = ErrorResponseDto::class),
            ),
        ],
    )
    @ApiResponse(
        responseCode = "409",
        description =
            "The slot is cancelled, changed, closed or taken, " +
                "or the response has a booking without cancellation",
        content = [
            Content(
                mediaType = APPLICATION_JSON_VALUE,
                schema = Schema(implementation = ErrorResponseDto::class),
            ),
        ],
    )
    @PostMapping("/applicant/vacancy/{vacancyId}/interview-slots/{slotId}/bookings")
    @ResponseStatus(HttpStatus.CREATED)
    fun book(
        @Parameter(hidden = true) @AuthenticationPrincipal userId: Long,
        @PathVariable vacancyId: Long,
        @PathVariable slotId: Long,
        @Parameter(description = "Start time selected by the candidate", schema = Schema(format = "date-time"))
        @RequestParam expectedStartsAt: String,
        @Parameter(description = "End time selected by the candidate", schema = Schema(format = "date-time"))
        @RequestParam expectedEndsAt: String,
    ): InterviewBookingDto {
        val startsAt = parseTimestamp(expectedStartsAt, "expectedStartsAt")
        val endsAt = parseTimestamp(expectedEndsAt, "expectedEndsAt")
        return DtoConverter.convertToDto(interviewService.book(userId, vacancyId, slotId, startsAt, endsAt))
    }

    @Operation(summary = "List the candidate's booking history")
    @ApiResponse(responseCode = "200", description = "Booking history", useReturnTypeSchema = true)
    @GetMapping("/applicant/interview-bookings")
    fun applicantHistory(
        @Parameter(hidden = true) @AuthenticationPrincipal userId: Long,
    ): List<InterviewBookingDto> = interviewService.applicantHistory(userId).map(DtoConverter::convertToDto)

    @Operation(summary = "Cancel the candidate's booking before its start")
    @ApiResponse(responseCode = "200", description = "Cancelled booking", useReturnTypeSchema = true)
    @ApiResponse(
        responseCode = "404",
        description = "Booking not found in the candidate's history",
        content = [
            Content(
                mediaType = APPLICATION_JSON_VALUE,
                schema = Schema(implementation = ErrorResponseDto::class),
            ),
        ],
    )
    @ApiResponse(
        responseCode = "409",
        description = "Booking was cancelled or has started",
        content = [
            Content(
                mediaType = APPLICATION_JSON_VALUE,
                schema = Schema(implementation = ErrorResponseDto::class),
            ),
        ],
    )
    @DeleteMapping("/applicant/interview-bookings/{bookingId}")
    fun cancel(
        @Parameter(hidden = true) @AuthenticationPrincipal userId: Long,
        @PathVariable bookingId: Long,
    ): InterviewBookingDto = DtoConverter.convertToDto(interviewService.cancel(userId, bookingId))

    private fun parseTimestamp(value: String, field: String): Instant =
        try {
            OffsetDateTime.parse(value).toInstant()
        } catch (_: DateTimeParseException) {
            throw BadRequestException("$field must be an ISO 8601 date and time with an explicit offset")
        }

    private fun parseBookingCutoffMinutes(cutoff: JsonNode): Int {
        if (!cutoff.isIntegralNumber || !cutoff.canConvertToInt() || cutoff.intValue() < 0) {
            throw BadRequestException("bookingCutoffMinutes must be a non-negative 32-bit integer")
        }
        return cutoff.intValue()
    }

    private fun parseDurationMinutes(duration: JsonNode): Int {
        if (!duration.isIntegralNumber || !duration.canConvertToInt() || duration.intValue() <= 0) {
            throw BadRequestException("durationMinutes must be a positive 32-bit integer")
        }
        return duration.intValue()
    }
}
