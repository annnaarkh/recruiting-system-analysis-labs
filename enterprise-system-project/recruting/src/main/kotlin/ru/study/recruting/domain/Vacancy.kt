package ru.study.recruting.domain

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.JoinColumn
import jakarta.persistence.ManyToOne
import jakarta.persistence.Table

@Entity
@Table(name = "vacancy")
data class Vacancy(
    @Column(nullable = false)
    var title: String,
    @Column(nullable = false)
    var salary: Int,
    @ManyToOne
    @JoinColumn(nullable = false)
    val employer: Employer,
    @Column
    var requirements: String? = null,
    @Column
    var additionalInfo: String? = null,
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null,
) {
    override fun hashCode(): Int = id.hashCode()
}

data class VacancyDetails(
    val title: String,
    val salary: Int,
    val requirements: String? = null,
    val additionalInfo: String? = null,
)
