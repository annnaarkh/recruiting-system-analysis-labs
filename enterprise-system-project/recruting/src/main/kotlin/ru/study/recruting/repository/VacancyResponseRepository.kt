package ru.study.recruting.repository

import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.stereotype.Repository
import ru.study.recruting.controller.dto.IncomingResponseDto
import ru.study.recruting.domain.Applicant
import ru.study.recruting.domain.Vacancy
import ru.study.recruting.domain.VacancyResponse
import ru.study.recruting.domain.VacancyResponseId

@Repository
interface VacancyResponseRepository : JpaRepository<VacancyResponse, VacancyResponseId> {
    fun findByApplicant(applicant: Applicant): Collection<VacancyResponse>

    @Query(
        """
        select new ru.study.recruting.controller.dto.IncomingResponseDto(a.id, a.username, r.content, response.responseStatus)
        from VacancyResponse response join response.applicant a
        left join Resume r on r.applicant.id = a.id
        where response.id.vacancyId = :vacancyId
        order by a.id
        """,
    )
    fun findIncomingByVacancyId(vacancyId: Long): List<IncomingResponseDto>

    fun deleteByVacancy(vacancy: Vacancy)
}
