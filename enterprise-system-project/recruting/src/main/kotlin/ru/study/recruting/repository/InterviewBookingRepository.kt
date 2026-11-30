package ru.study.recruting.repository

import org.springframework.data.jpa.repository.EntityGraph
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import ru.study.recruting.domain.InterviewBooking

interface InterviewBookingRepository : JpaRepository<InterviewBooking, Long> {
    fun existsBySlotId(slotId: Long): Boolean

    fun existsBySlotIdAndCancelledAtIsNull(slotId: Long): Boolean

    fun existsByApplicantIdAndVacancyIdAndCancelledAtIsNull(
        applicantId: Long,
        vacancyId: Long,
    ): Boolean

    fun existsByVacancyId(vacancyId: Long): Boolean

    @Query(
        "select booking.vacancyId from InterviewBooking booking where booking.id = :id and booking.applicantId = :applicantId",
    )
    fun findVacancyIdByIdAndApplicantId(
        id: Long,
        applicantId: Long,
    ): Long?

    @EntityGraph(attributePaths = ["slot"])
    fun findByIdAndApplicantId(
        id: Long,
        applicantId: Long,
    ): InterviewBooking?

    @EntityGraph(attributePaths = ["slot"])
    fun findByIdAndVacancyId(
        id: Long,
        vacancyId: Long,
    ): InterviewBooking?

    @EntityGraph(attributePaths = ["slot"])
    fun findAllByApplicantIdOrderBySlotStartsAtAscIdAsc(applicantId: Long): List<InterviewBooking>

    @EntityGraph(attributePaths = ["slot"])
    fun findAllByVacancyIdOrderBySlotStartsAtAscIdAsc(vacancyId: Long): List<InterviewBooking>
}
