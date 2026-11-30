package ru.study.recruting.domain

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.JoinColumn
import jakarta.persistence.OneToOne
import jakarta.persistence.Table
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.NotNull

@Entity
@Table(name = "resume")
data class Resume(
    @Column(nullable = false, columnDefinition = "text")
    @NotNull(message = "Resume should not be null")
    @NotBlank(message = "Resume should not be blank")
    var content: String,
    @OneToOne
    @JoinColumn(nullable = false)
    val applicant: Applicant,
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null,
) {
    override fun hashCode(): Int = id.hashCode()
}
