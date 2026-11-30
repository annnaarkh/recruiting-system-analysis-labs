package ru.study.recruting.service

import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import ru.study.recruting.domain.Applicant
import ru.study.recruting.domain.ApplicantProfile
import ru.study.recruting.domain.Resume
import ru.study.recruting.domain.Vacancy
import ru.study.recruting.domain.VacancyResponse
import ru.study.recruting.exception.NotFoundException
import ru.study.recruting.repository.ApplicantRepository
import ru.study.recruting.repository.ResumeRepository
import ru.study.recruting.repository.VacancyRepository
import ru.study.recruting.repository.VacancyResponseRepository
import kotlin.jvm.optionals.getOrNull

@Service
class ApplicantService(
    private val applicantRepository: ApplicantRepository,
    private val resumeRepository: ResumeRepository,
    private val vacancyRepository: VacancyRepository,
    private val vacancyResponseRepository: VacancyResponseRepository,
    private val vacancyResponseService: VacancyResponseService,
) {
    @Transactional
    fun createApplicant(
        id: Long,
        username: String?,
        additionalInfo: String? = null,
        resumeContent: String? = null,
    ): Applicant {
        val applicant =
            applicantRepository.findByIdForUpdate(id)
                ?: applicantRepository.save(Applicant(username, additionalInfo, id = id))
        applicant.username = username
        applicant.additionalInfo = additionalInfo
        return updateResume(applicant, resumeContent)
    }

    fun getById(id: Long): Applicant? = applicantRepository.findById(id).getOrNull()

    @Transactional(readOnly = true)
    fun getProfile(id: Long): ApplicantProfile =
        applicantRepository.findProfileById(id) ?: throw NotFoundException("Applicant with id $id")

    fun getVacanciesByApplicant(applicant: Applicant): Collection<Vacancy> =
        getResponsesByApplicant(applicant).map {
            vacancyRepository.findById(it.id.vacancyId).orElseThrow { NotFoundException("Vacancy with id") }
        }

    fun getResponsesByApplicant(applicant: Applicant): Collection<VacancyResponse> =
        vacancyResponseRepository.findByApplicant(applicant)

    @Transactional
    fun update(
        applicantId: Long,
        newUsername: String? = null,
        newInfo: String? = null,
        newResumeContent: String? = null,
    ): Applicant {
        val applicant =
            applicantRepository.findByIdForUpdate(applicantId)
                ?: throw NotFoundException("Applicant with id $applicantId")
        applicant.username = newUsername ?: applicant.username
        applicant.additionalInfo = newInfo ?: applicant.additionalInfo
        return updateResume(applicant, newResumeContent)
    }

    private fun updateResume(
        applicant: Applicant,
        content: String?,
    ): Applicant {
        if (content != null) {
            val resume = applicant.resume
            if (resume == null) {
                applicant.resume = resumeRepository.save(Resume(content, applicant))
            } else {
                resume.content = content
            }
        }
        return applicant
    }

    fun respondToAVacancy(
        applicantId: Long,
        vacancyId: Long,
    ) {
        val applicant = getById(applicantId) ?: throw NotFoundException("Applicant with id $applicantId")
        vacancyResponseService.sendResponse(applicant, vacancyId)
    }
}
