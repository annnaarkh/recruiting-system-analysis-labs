package ru.study.recruting.repository

import jakarta.persistence.LockModeType
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Query
import org.springframework.stereotype.Repository
import ru.study.recruting.domain.Employer
import ru.study.recruting.domain.Vacancy

@Repository
interface VacancyRepository : JpaRepository<Vacancy, Long> {
    fun findByEmployer(employer: Employer): Collection<Vacancy>

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select vacancy from Vacancy vacancy where vacancy.id = :vacancyId")
    fun findByIdForUpdate(vacancyId: Long): Vacancy?
}
