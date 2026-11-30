package ru.study.recruting.domain

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.OneToMany
import jakarta.persistence.Table

@Entity
@Table(name = "employer")
data class Employer(
    @Column(name = "company_name")
    var companyName: String?,
    @Column(name = "additional_info")
    var additionalInfo: String? = null,
    @OneToMany(mappedBy = "employer")
    val vacancies: List<Vacancy> = emptyList(),
    @Id
    val id: Long,
) {
    override fun hashCode(): Int = id.hashCode()
}
