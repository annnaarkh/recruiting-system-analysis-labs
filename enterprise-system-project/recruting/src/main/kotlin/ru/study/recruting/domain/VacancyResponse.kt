package ru.study.recruting.domain

import jakarta.persistence.Column
import jakarta.persistence.Embeddable
import jakarta.persistence.EmbeddedId
import jakarta.persistence.Entity
import jakarta.persistence.JoinColumn
import jakarta.persistence.ManyToOne
import jakarta.persistence.MapsId
import jakarta.persistence.Table
import kotlin.hashCode

@Entity
@Table(name = "vacancy_response")
data class VacancyResponse(
    @ManyToOne
    @MapsId("applicantId")
    @JoinColumn(name = "applicant_id", nullable = false)
    val applicant: Applicant,
    @ManyToOne
    @MapsId("vacancyId")
    @JoinColumn(name = "vacancy_id", nullable = false)
    val vacancy: Vacancy,
    @Column(nullable = false)
    var responseStatus: ResponseStatus,
) {
    @EmbeddedId
    val id: VacancyResponseId = VacancyResponseId(applicant.id!!, vacancy.id!!)

    override fun hashCode(): Int = id.hashCode()
}

enum class ResponseStatus {
    WAITING,
    APPROVED,
    DECLINED,
}

@Embeddable
data class VacancyResponseId(
    @Column(name = "applicant_id", nullable = false)
    val applicantId: Long,
    @Column(name = "vacancy_id", nullable = false)
    val vacancyId: Long,
)
