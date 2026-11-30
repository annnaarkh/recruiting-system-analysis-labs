package ru.study.recruting.auth

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Index
import jakarta.persistence.Table
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query

@Entity
@Table(name = "users", indexes = [Index(name = "uq_users_email", columnList = "email", unique = true)])
class Account(
    @Column(nullable = false)
    val email: String,
    @Column(name = "password", nullable = false)
    val passwordHash: String,
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(name = "type", nullable = false, columnDefinition = "account_role")
    val role: AccountRole,
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long = 0,
)

enum class AccountRole {
    APPLICANT,
    EMPLOYER,
}

interface AccountRepository : JpaRepository<Account, Long> {
    @Query("select account from Account account where account.email = lower(:email)")
    fun findByEmail(email: String): Account?

    @Modifying
    @Query(
        """
        insert into Account (email, passwordHash, role) values (lower(:email), :passwordHash, :role)
        on conflict (email) do nothing
    """,
    )
    fun insertIgnoringEmailConflict(
        email: String,
        passwordHash: String,
        role: AccountRole,
    ): Int
}
