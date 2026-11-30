package ru.study.recruting.repository

import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import ru.study.recruting.domain.InterviewSlot
import java.time.Instant

private const val FITS_APPLICANT_SCHEDULE = """
    not exists (
        select 1 from InterviewBooking b
        where b.applicantId = :applicantId and b.cancelledAt is null
          and b.slot.startsAt < timestampadd(minute, slot.durationMinutes, slot.startsAt)
          and timestampadd(minute, b.durationMinutes, b.slot.startsAt) > slot.startsAt
    )
"""

interface InterviewSlotRepository : JpaRepository<InterviewSlot, Long> {
    fun findByIdAndVacancyId(
        id: Long,
        vacancyId: Long,
    ): InterviewSlot?

    fun findAllByVacancyIdOrderByStartsAtAscIdAsc(vacancyId: Long): List<InterviewSlot>

    @Query("select count(slot) > 0 from InterviewSlot slot where slot.id = :slotId and $FITS_APPLICANT_SCHEDULE")
    fun fitsApplicantSchedule(
        slotId: Long,
        applicantId: Long,
    ): Boolean

    @Query(
        """
        select slot from InterviewSlot slot
        where slot.vacancy.id = :vacancyId and slot.startsAt > :now
          and slot.cancelledAt is null
          and slot.startsAt > timestampadd(minute, slot.bookingCutoffMinutes, :now)
          and not exists (
              select 1 from InterviewBooking booking where booking.slot = slot and booking.cancelledAt is null
          )
          and $FITS_APPLICANT_SCHEDULE
        order by slot.startsAt, slot.id
        """,
    )
    fun findAvailable(
        vacancyId: Long,
        applicantId: Long,
        now: Instant,
    ): List<InterviewSlot>
}
