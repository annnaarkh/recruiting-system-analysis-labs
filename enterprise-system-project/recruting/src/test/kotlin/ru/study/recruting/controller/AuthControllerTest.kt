package ru.study.recruting.controller

import com.fasterxml.jackson.databind.JsonNode
import org.junit.jupiter.api.Test
import org.springframework.boot.test.web.client.TestRestTemplate
import org.springframework.http.HttpEntity
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpMethod
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.jdbc.core.JdbcTemplate
import ru.study.recruting.auth.AccountRole
import ru.study.recruting.auth.CurrentAccountDto
import ru.study.recruting.auth.LoginRequest
import ru.study.recruting.auth.RegistrationRequest
import ru.study.recruting.auth.TokenResponse
import ru.study.recruting.controller.dto.ApplicantDto
import ru.study.recruting.controller.dto.ErrorResponseDto
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class AuthControllerTest : BaseControllerTest() {
    @Test
    fun `register and log in on the same application and access a profile through the legacy URL`() {
        val registration =
            RegistrationRequest("new-applicant@example.test", "Test credentials 123", AccountRole.APPLICANT)
        val registered = restTemplate.postForEntity("/auth/auth/register", registration, String::class.java)
        assertEquals(HttpStatus.OK, registered.statusCode)
        assertEquals(
            HttpStatus.BAD_REQUEST,
            restTemplate.postForEntity("/auth/register", registration, String::class.java).statusCode,
        )

        val login = LoginRequest(registration.email, registration.password)
        val invalid = restTemplate.postForEntity("/auth/login", login.copy(password = "wrong"), String::class.java)
        assertEquals(HttpStatus.UNAUTHORIZED, invalid.statusCode)
        val loggedIn = restTemplate.postForEntity("/auth/login", login, TokenResponse::class.java)
        assertEquals(HttpStatus.OK, loggedIn.statusCode)
        val headers = HttpHeaders().apply { setBearerAuth(assertNotNull(loggedIn.body).token) }
        assertEquals(HttpStatus.UNAUTHORIZED, restTemplate.getForEntity("/auth/me", String::class.java).statusCode)
        val me =
            restTemplate.exchange("/auth/me", HttpMethod.GET, HttpEntity<Void>(headers), CurrentAccountDto::class.java)
        assertEquals(HttpStatus.OK, me.statusCode)
        val account = assertNotNull(me.body)
        assertEquals(registration.email, account.email)
        assertEquals(registration.type, account.type)
        val id = account.id
        val profile =
            restTemplate.exchange(
                "/recruiting/applicant/$id",
                HttpMethod.GET,
                HttpEntity<Void>(headers),
                ApplicantDto::class.java,
            )
        assertEquals(HttpStatus.OK, profile.statusCode)
        assertEquals(id, profile.body?.id)
        assertEquals(
            mapOf("role" to "APPLICANT", "role_type" to "account_role"),
            jdbc.queryForMap(
                "select type::text as role, pg_typeof(type)::text as role_type from users where id = ?",
                id,
            ),
        )
        assertEquals(1, jdbc.queryForObject("select count(*) from applicant where id = ?", Int::class.java, id))
    }

    @Test
    fun `registration keeps authentication validation and distinguishes other unique violations`() {
        val request = RegistrationRequest("valid@example.test", "test credentials", AccountRole.APPLICANT)
        for (path in listOf("/auth/register", "/auth/auth/register")) {
            val invalid =
                restTemplate.postForEntity(
                    path,
                    request.copy(email = "legacy-login"),
                    ErrorResponseDto::class.java,
                )
            assertEquals(HttpStatus.BAD_REQUEST, invalid.statusCode)
            assertEquals(ErrorResponseDto(400, "Invalid authentication request"), invalid.body)
        }
        jdbc.execute("create unique index test_accounts_by_role on users(type)")
        try {
            assertEquals(
                HttpStatus.OK,
                restTemplate.postForEntity("/auth/register", request, String::class.java).statusCode,
            )
            val conflict =
                restTemplate.postForEntity(
                    "/auth/register",
                    request.copy(email = "second@example.test"),
                    ErrorResponseDto::class.java,
                )
            assertEquals(HttpStatus.CONFLICT, conflict.statusCode)
            assertEquals(ErrorResponseDto(409, "Could not be completed due to a conflict"), conflict.body)
            assertEquals(1, jdbc.queryForObject("select count(*) from applicant", Int::class.java))
        } finally {
            jdbc.execute("drop index test_accounts_by_role")
        }
    }

    @Test
    fun `a profile insertion failure rolls back its new account`() {
        jdbc.execute("alter table applicant add constraint test_named_applicant check (username is not null)")
        try {
            val request = RegistrationRequest("rollback@example.test", "test credentials", AccountRole.APPLICANT)
            val response = restTemplate.postForEntity("/auth/register", request, ErrorResponseDto::class.java)
            assertEquals(HttpStatus.CONFLICT, response.statusCode)
            assertEquals(ErrorResponseDto(409, "Could not be completed due to a conflict"), response.body)
            assertEquals(0, jdbc.queryForObject("select count(*) from users", Int::class.java))
            assertEquals(0, jdbc.queryForObject("select count(*) from applicant", Int::class.java))
        } finally {
            jdbc.execute("alter table applicant drop constraint test_named_applicant")
        }
    }

    @Test
    fun `authentication text responses keep their media type for JSON and wildcard clients`() {
        for (prefix in listOf("/auth", "/auth/auth")) {
            for (accept in listOf(MediaType.APPLICATION_JSON, MediaType.ALL)) {
                val headers =
                    HttpHeaders().apply {
                        contentType = MediaType.APPLICATION_JSON
                        this.accept = listOf(accept)
                    }
                val name = "${prefix.length}-${accept.subtype.length}@example.test"
                val request = RegistrationRequest(name, "test credentials", AccountRole.APPLICANT)

                fun check(
                    path: String,
                    body: Any,
                    status: HttpStatus,
                    message: String,
                ) {
                    val response =
                        restTemplate.postForEntity(
                            "$prefix/$path",
                            HttpEntity(body, headers),
                            String::class.java,
                        )
                    assertEquals(status, response.statusCode)
                    assertEquals(message, response.body)
                    assertEquals(MediaType.TEXT_PLAIN.type, response.headers.contentType?.type)
                    assertEquals(MediaType.TEXT_PLAIN.subtype, response.headers.contentType?.subtype)
                }
                check("register", request, HttpStatus.OK, "Successfully registered")
                check("register", request, HttpStatus.BAD_REQUEST, "Username is already taken")
                check("login", LoginRequest(name, "wrong"), HttpStatus.UNAUTHORIZED, "Could not authenticate")
            }
        }
    }

    @Test
    fun `all bearer operations document the JSON authentication error`() {
        val spec = assertNotNull(restTemplate.getForObject("/v3/api-docs", JsonNode::class.java))
        val operations =
            spec["paths"].flatMap { it.toList() }.filter { operation ->
                operation.path("security").any { it.has("bearerAuth") }
            }
        assertTrue(operations.isNotEmpty())
        for (operation in operations) {
            val content = operation.path("responses").path("401").path("content")
            assertEquals(
                listOf("application/json"),
                content.fieldNames().asSequence().toList(),
                operation["operationId"].asText(),
            )
            assertEquals(
                "#/components/schemas/ErrorResponseDto",
                content["application/json"]["schema"]["\$ref"].asText(),
            )
        }
    }

    @Test
    fun `take identity and role from the authenticated account`() {
        seedAccount(1, AccountRole.EMPLOYER)
        val headers =
            HttpHeaders().apply {
                set("X-User-Id", "2")
                set("X-User-Role", "APPLICANT")
            }

        fun status() =
            restTemplate
                .exchange(
                    "/recruiting/applicant/interview-bookings",
                    HttpMethod.GET,
                    HttpEntity<Void>(headers),
                    String::class.java,
                ).statusCode

        assertEquals(HttpStatus.UNAUTHORIZED, status())
        headers.setBearerAuth("invalid.jwt.token")
        assertEquals(HttpStatus.UNAUTHORIZED, status())
        headers.setBearerAuth(tokens.issue("account-1@example.test", AccountRole.APPLICANT))
        assertEquals(HttpStatus.FORBIDDEN, status())
    }
}

internal fun assertConcurrentRegistration(
    http: TestRestTemplate,
    jdbc: JdbcTemplate,
) {
    val request = RegistrationRequest("concurrent@example.test", "test credentials", AccountRole.APPLICANT)
    val upperCaseRequest = request.copy(email = request.email.uppercase())
    val results =
        concurrently(
            { http.postForEntity("/auth/register", request, String::class.java) },
            { http.postForEntity("/auth/auth/register", upperCaseRequest, String::class.java) },
        )
    val login = LoginRequest(request.email.uppercase(), request.password)
    assertEquals(HttpStatus.OK, http.postForEntity("/auth/login", login, TokenResponse::class.java).statusCode)
    assertEquals(listOf(200, 400), results.map { it.statusCode.value() }.sorted())
    assertEquals("Username is already taken", results.single { it.statusCode == HttpStatus.BAD_REQUEST }.body)
    assertEquals(1, jdbc.queryForObject("select count(*) from users where email = ?", Int::class.java, request.email))
    assertEquals(
        1,
        jdbc.queryForObject(
            "select count(*) from applicant join users using (id) where email = ?",
            Int::class.java,
            request.email,
        ),
    )
}
