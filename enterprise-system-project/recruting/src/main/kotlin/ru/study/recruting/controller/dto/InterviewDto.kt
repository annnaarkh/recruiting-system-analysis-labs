package ru.study.recruting.controller.dto

import com.fasterxml.jackson.annotation.JsonSetter
import com.fasterxml.jackson.annotation.Nulls
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.node.IntNode
import io.swagger.v3.oas.annotations.media.Schema
import ru.study.recruting.domain.InterviewSlot
import java.time.Instant

data class PublishInterviewSlotRequest(
    @field:Schema(format = "date-time", example = "2026-12-15T14:00:00+03:00")
    val startsAt: String,
    @param:JsonSetter(nulls = Nulls.FAIL)
    @field:Schema(
        description = "Minutes before the slot starts when booking closes",
        type = "integer",
        format = "int32",
        minimum = "0",
        maximum = "2147483647",
        defaultValue = "0",
        example = "60",
        requiredMode = Schema.RequiredMode.NOT_REQUIRED,
    )
    val bookingCutoffMinutes: JsonNode = IntNode.valueOf(0),
    @param:JsonSetter(nulls = Nulls.FAIL)
    @field:Schema(
        type = "integer",
        format = "int32",
        minimum = "1",
        maximum = "2147483647",
        defaultValue = "30",
        example = "45",
        requiredMode = Schema.RequiredMode.NOT_REQUIRED,
    )
    val durationMinutes: JsonNode = IntNode.valueOf(InterviewSlot.DEFAULT_DURATION_MINUTES),
)

data class UpdateBookingCutoffRequest(
    @param:JsonSetter(nulls = Nulls.FAIL)
    @field:Schema(
        description = "Minutes before the slot starts when booking closes",
        type = "integer",
        format = "int32",
        minimum = "0",
        maximum = "2147483647",
        example = "60",
        requiredMode = Schema.RequiredMode.REQUIRED,
    )
    val bookingCutoffMinutes: JsonNode,
)

data class RescheduleInterviewSlotRequest(
    @field:Schema(format = "date-time", example = "2026-12-15T15:00:00+03:00")
    val startsAt: String,
)

data class UpdateInterviewDurationRequest(
    @param:JsonSetter(nulls = Nulls.FAIL)
    @field:Schema(
        type = "integer",
        format = "int32",
        minimum = "1",
        maximum = "2147483647",
        example = "45",
        requiredMode = Schema.RequiredMode.REQUIRED,
    )
    val durationMinutes: JsonNode,
)

data class InterviewSlotDto(
    val id: Long,
    val vacancyId: Long,
    val startsAt: Instant,
    val endsAt: Instant,
    @field:Schema(minimum = "1", example = "45", requiredMode = Schema.RequiredMode.REQUIRED)
    val durationMinutes: Int,
    @field:Schema(description = "Minutes before the slot starts when booking closes", minimum = "0", example = "60")
    val bookingCutoffMinutes: Int,
    @field:Schema(nullable = true, requiredMode = Schema.RequiredMode.REQUIRED)
    val cancelledAt: Instant?,
)

data class InterviewBookingDto(
    val id: Long,
    val slotId: Long,
    val vacancyId: Long,
    val applicantId: Long,
    val startsAt: Instant,
    @field:Schema(description = "Slot end time at the time of booking")
    val endsAt: Instant,
    val bookedAt: Instant,
    @field:Schema(nullable = true, requiredMode = Schema.RequiredMode.REQUIRED)
    val cancelledAt: Instant?,
    val cancelledByEmployer: Boolean,
)
