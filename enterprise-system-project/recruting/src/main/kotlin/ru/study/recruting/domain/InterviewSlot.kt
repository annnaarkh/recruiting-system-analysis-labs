package ru.study.recruting.domain

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.FetchType
import jakarta.persistence.ForeignKey
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.JoinColumn
import jakarta.persistence.ManyToOne
import jakarta.persistence.Table
import org.hibernate.annotations.OnDelete
import org.hibernate.annotations.OnDeleteAction
import java.time.Instant
import java.time.temporal.ChronoUnit

@Entity
@Table(name = "interview_slot")
class InterviewSlot(
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "vacancy_id", nullable = false, foreignKey = ForeignKey(name = "fk_interview_slot_vacancy"))
    @OnDelete(action = OnDeleteAction.CASCADE)
    val vacancy: Vacancy,
    @Column(name = "starts_at", nullable = false)
    var startsAt: Instant,
    @Column(name = "booking_cutoff_minutes", nullable = false)
    var bookingCutoffMinutes: Int,
    @Column(name = "duration_minutes", nullable = false)
    var durationMinutes: Int,
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null,
) {
    @Column(name = "cancelled_at")
    var cancelledAt: Instant? = null

    fun endsAt(): Instant = startsAt.plus(durationMinutes.toLong(), ChronoUnit.MINUTES)

    fun bookingClosesAt(): Instant = startsAt.minus(bookingCutoffMinutes.toLong(), ChronoUnit.MINUTES)

    companion object {
        const val DEFAULT_DURATION_MINUTES = 30
    }
}
