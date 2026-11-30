package ru.study.recruting.repository

import jakarta.persistence.LockModeType
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Query
import org.springframework.stereotype.Repository
import ru.study.recruting.domain.Applicant
import ru.study.recruting.domain.ApplicantProfile

@Repository
interface ApplicantRepository : JpaRepository<Applicant, Long> {
    @Query(
        """
        select new ru.study.recruting.domain.ApplicantProfile(a.id, a.username, a.additionalInfo, r.id, r.content)
        from Applicant a left join Resume r on r.applicant.id = a.id
        where a.id = :id
        """,
    )
    fun findProfileById(id: Long): ApplicantProfile?

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select applicant from Applicant applicant where applicant.id = :id")
    fun findByIdForUpdate(id: Long): Applicant?
}
