package ru.study.recruting.auth

import io.jsonwebtoken.JwtException
import io.jsonwebtoken.Jwts
import io.jsonwebtoken.SignatureAlgorithm
import io.jsonwebtoken.security.Keys
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Component
import java.time.Instant
import java.util.Date

@Component
class JwtTokens(
    @Value("\${jwt.secret}")
    secret: String,
    @param:Value("\${jwt.expiration}")
    private val expirationMs: Long,
) {
    private val key =
        if (secret.isBlank()) {
            Keys.secretKeyFor(SignatureAlgorithm.HS256)
        } else {
            Keys.hmacShaKeyFor(secret.toByteArray(Charsets.UTF_8))
        }
    private val parser = Jwts.parserBuilder().setSigningKey(key).build()

    fun issue(
        email: String,
        role: AccountRole,
    ): String {
        val now = Instant.now()
        return Jwts
            .builder()
            .setSubject(email)
            .claim("role", role.name)
            .setIssuedAt(Date.from(now))
            .setExpiration(Date.from(now.plusMillis(expirationMs)))
            .signWith(key, SignatureAlgorithm.HS256)
            .compact()
    }

    fun emailFrom(token: String): String? =
        try {
            val claims = parser.parseClaimsJws(token).body
            claims.subject?.takeIf { claims.expiration != null }
        } catch (_: JwtException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
}
