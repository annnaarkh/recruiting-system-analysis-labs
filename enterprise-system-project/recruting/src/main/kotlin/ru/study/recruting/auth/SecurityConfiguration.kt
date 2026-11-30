package ru.study.recruting.auth

import com.fasterxml.jackson.databind.ObjectMapper
import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpMethod
import org.springframework.http.MediaType
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken
import org.springframework.security.config.annotation.web.builders.HttpSecurity
import org.springframework.security.config.http.SessionCreationPolicy
import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.security.web.SecurityFilterChain
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter
import org.springframework.web.filter.OncePerRequestFilter
import ru.study.recruting.controller.dto.ErrorResponseDto

@Configuration
class SecurityConfiguration {
    @Bean
    fun passwordEncoder(): PasswordEncoder = BCryptPasswordEncoder()

    @Bean
    fun securityFilterChain(
        http: HttpSecurity,
        tokens: JwtTokens,
        accounts: AccountRepository,
        objectMapper: ObjectMapper,
    ): SecurityFilterChain =
        http
            .csrf { it.disable() }
            .sessionManagement { it.sessionCreationPolicy(SessionCreationPolicy.STATELESS) }
            .exceptionHandling {
                it.authenticationEntryPoint { _, response, _ ->
                    response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer")
                    response.writeError(objectMapper, 401, "Valid bearer token required")
                }
                it.accessDeniedHandler { _, response, _ ->
                    response.writeError(objectMapper, 403, "Access denied")
                }
            }.authorizeHttpRequests {
                it
                    .requestMatchers(
                        HttpMethod.POST,
                        "/auth/login",
                        "/auth/register",
                        "/auth/auth/login",
                        "/auth/auth/register",
                    ).permitAll()
                it
                    .requestMatchers("/v3/api-docs", "/v3/api-docs/**", "/swagger-ui.html", "/swagger-ui/**", "/error")
                    .permitAll()
                it
                    .requestMatchers(
                        HttpMethod.GET,
                        "/vacancy",
                        "/vacancy/",
                        "/recruiting/vacancy",
                        "/recruiting/vacancy/",
                    ).permitAll()
                it.requestMatchers("/applicant/**", "/recruiting/applicant/**").hasRole(AccountRole.APPLICANT.name)
                it.requestMatchers("/employer/**", "/recruiting/employer/**").hasRole(AccountRole.EMPLOYER.name)
                it.anyRequest().authenticated()
            }.addFilterBefore(
                JwtAuthenticationFilter(tokens, accounts),
                UsernamePasswordAuthenticationFilter::class.java,
            ).build()

    private fun HttpServletResponse.writeError(
        mapper: ObjectMapper,
        code: Int,
        message: String,
    ) {
        status = code
        contentType = MediaType.APPLICATION_JSON_VALUE
        mapper.writeValue(outputStream, ErrorResponseDto(code, message))
    }
}

private class JwtAuthenticationFilter(
    private val tokens: JwtTokens,
    private val accounts: AccountRepository,
) : OncePerRequestFilter() {
    override fun doFilterInternal(
        request: HttpServletRequest,
        response: HttpServletResponse,
        chain: FilterChain,
    ) {
        val header = request.getHeader(HttpHeaders.AUTHORIZATION)
        if (header != null && header.startsWith("Bearer ", ignoreCase = true)) {
            val account = tokens.emailFrom(header.substringAfter(' '))?.let(accounts::findByEmail)
            if (account != null) {
                val authorities = listOf(SimpleGrantedAuthority("ROLE_${account.role.name}"))
                val authentication =
                    UsernamePasswordAuthenticationToken.authenticated(
                        account.id,
                        null,
                        authorities,
                    )
                SecurityContextHolder.setContext(
                    SecurityContextHolder.createEmptyContext().apply {
                        this.authentication = authentication
                    },
                )
            }
        }
        chain.doFilter(request, response)
    }
}
