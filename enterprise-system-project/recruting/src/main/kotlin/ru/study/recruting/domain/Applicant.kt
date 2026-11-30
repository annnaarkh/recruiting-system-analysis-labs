package ru.study.recruting.domain

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.Id
import jakarta.persistence.OneToOne
import jakarta.persistence.Table

@Entity
@Table(name = "applicant")
data class Applicant(
    @Column(name = "username")
    var username: String?,
    @Column(name = "additional_info")
    var additionalInfo: String? = null,
    @OneToOne(mappedBy = "applicant")
    var resume: Resume? = null,
    @Id
    val id: Long,
) {
    override fun hashCode(): Int = id.hashCode()
}

data class ApplicantProfile(
    val id: Long,
    val username: String?,
    val additionalInfo: String?,
    val resumeId: Long?,
    val resumeContent: String?,
)
