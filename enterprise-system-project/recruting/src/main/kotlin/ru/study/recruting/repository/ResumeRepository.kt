package ru.study.recruting.repository

import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.stereotype.Repository
import ru.study.recruting.domain.Resume

@Repository
interface ResumeRepository : JpaRepository<Resume, Long>
