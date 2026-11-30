package ru.study.recruting.domain

import jakarta.persistence.Column
import jakarta.persistence.ConstraintMode
import jakarta.persistence.Entity
import jakarta.persistence.FetchType
import jakarta.persistence.ForeignKey
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.JoinColumn
import jakarta.persistence.ManyToOne
import jakarta.persistence.Table
import java.time.Instant
import java.time.temporal.ChronoUnit

@Entity
@Table(name = "interview_booking")
class InterviewBooking(
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "slot_id", nullable = false, foreignKey = ForeignKey(ConstraintMode.NO_CONSTRAINT))
    val slot: InterviewSlot,
    @Column(name = "applicant_id", nullable = false)
    val applicantId: Long,
    @Column(name = "vacancy_id", nullable = false)
    val vacancyId: Long,
    @Column(name = "booked_at", nullable = false)
    val bookedAt: Instant,
    @Column(name = "cancelled_at")
    var cancelledAt: Instant? = null,
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null,
) {
    @Column(name = "duration_minutes", nullable = false, updatable = false)
    val durationMinutes: Int = slot.durationMinutes

    @Column(name = "cancelled_by_employer", nullable = false)
    var cancelledByEmployer: Boolean = false

    fun endsAt(): Instant = slot.startsAt.plus(durationMinutes.toLong(), ChronoUnit.MINUTES)
}
