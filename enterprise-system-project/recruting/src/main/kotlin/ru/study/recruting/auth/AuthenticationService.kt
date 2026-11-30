package ru.study.recruting.auth

import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import ru.study.recruting.exception.BadRequestException
import ru.study.recruting.exception.NotFoundException
import ru.study.recruting.service.ApplicantService
import ru.study.recruting.service.EmployerService

@Service
class AuthenticationService(
    private val accounts: AccountRepository,
    private val passwordEncoder: PasswordEncoder,
    private val tokens: JwtTokens,
    private val applicants: ApplicantService,
    private val employers: EmployerService,
) {
    fun currentAccount(id: Long): Account =
        accounts.findById(id).orElseThrow { NotFoundException("Authenticated account") }

    @Transactional
    fun register(
        email: String,
        password: String,
        role: AccountRole,
    ) {
        if (password.toByteArray(Charsets.UTF_8).size > 72) {
            throw BadRequestException("Password must be at most 72 UTF-8 bytes")
        }
        val passwordHash = passwordEncoder.encode(password)
        if (accounts.insertIgnoringEmailConflict(email, passwordHash, role) == 0) throw LoginTakenException()
        val account = requireNotNull(accounts.findByEmail(email))
        when (role) {
            AccountRole.APPLICANT -> applicants.createApplicant(account.id, username = null)
            AccountRole.EMPLOYER -> employers.createEmployer(account.id, companyName = null)
        }
    }

    fun login(
        email: String,
        password: String,
    ): String? {
        val account = accounts.findByEmail(email) ?: return null
        return if (passwordEncoder.matches(password, account.passwordHash)) {
            tokens.issue(account.email, account.role)
        } else {
            null
        }
    }
}

class LoginTakenException : RuntimeException()
