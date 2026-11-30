package ru.study.recruting.controller

import org.flywaydb.core.Flyway
import org.junit.jupiter.api.Test
import org.springframework.boot.builder.SpringApplicationBuilder
import org.springframework.boot.test.web.client.TestRestTemplate
import org.springframework.boot.web.client.RestTemplateBuilder
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext
import org.springframework.core.io.ClassPathResource
import org.springframework.http.HttpEntity
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpMethod
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.datasource.DriverManagerDataSource
import org.springframework.jdbc.datasource.init.ScriptUtils
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder
import ru.study.recruting.RecruitingApplication
import ru.study.recruting.auth.AccountRole
import ru.study.recruting.auth.JwtTokens
import ru.study.recruting.auth.LoginRequest
import ru.study.recruting.auth.TokenResponse
import ru.study.recruting.controller.dto.ApplicantDto
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class InterviewLegacyMigrationTest {
    @Test
    fun `baseline PostgreSQL and preserve legacy profiles bookings and accounts`() {
        val legacyUrl = postgresTestUrl("RECRUITING_TEST_LEGACY_POSTGRES_URL")
        require(legacyUrl != System.getenv("RECRUITING_TEST_POSTGRES_URL")) {
            "Use a separate PostgreSQL database for the legacy migration test"
        }
        val dataSource =
            DriverManagerDataSource(
                legacyUrl,
                System.getenv("RECRUITING_TEST_POSTGRES_USER") ?: "lab_runner",
                System.getenv("RECRUITING_TEST_POSTGRES_PASSWORD").orEmpty(),
            )
        val jdbc = JdbcTemplate(dataSource)
        assertNull(jdbc.queryForObject("select to_regclass('vacancy')", String::class.java))
        dataSource.connection.use { connection ->
            ScriptUtils.executeSqlScript(connection, ClassPathResource("legacy/recruiting-hibernate.sql"))
            ScriptUtils.executeSqlScript(connection, ClassPathResource("legacy/auth-hibernate.sql"))
        }
        jdbc.update("insert into employer (id, company_name) values (10, 'Legacy employer')")
        jdbc.update("insert into applicant (id, username) values (20, 'Legacy candidate')")
        jdbc.update("insert into resume (content, applicant_id) values ('Legacy resume', 20)")
        jdbc.update("update applicant set resume_id = 1 where id = 20")
        jdbc.update("insert into vacancy (title, salary, employer_id) values ('Legacy vacancy', 100, 10)")
        jdbc.update("insert into vacancy_response (response_status, applicant_id, vacancy_id) values (1, 20, 1)")
        val legacyLogin = LoginRequest("Legacy-Employer", "local test password")
        val legacyHash = BCryptPasswordEncoder().encode(legacyLogin.password)
        jdbc.update("insert into users (id, email, password, type) values (10, ?, ?, 1)", legacyLogin.email, legacyHash)

        jdbc.update("insert into applicant (id) values (12), (13)")
        jdbc.update("insert into resume (content, applicant_id) values ('First resume', 12), ('Second resume', 13)")
        jdbc.update("update applicant set resume_id = (select id from resume where applicant_id = 13) where id = 12")
        for (owner in listOf(12, 13)) {
            jdbc.update(
                "insert into users (id, email, password, type) values (?, ?, ?, 0)",
                owner,
                "legacy-$owner",
                legacyHash,
            )
        }

        val baseline =
            Flyway
                .configure()
                .dataSource(dataSource)
                .baselineOnMigrate(true)
                .baselineVersion("1")
                .target("2")
                .load()
        assertEquals(1, baseline.migrate().migrationsExecuted)
        assertEquals(
            1,
            jdbc.update("insert into interview_slot (vacancy_id, starts_at) values (1, now() + interval '1 hour')"),
        )
        assertEquals(
            1,
            jdbc.update("insert into interview_booking (slot_id, applicant_id, vacancy_id) values (1, 20, 1)"),
        )

        val beforeEmployerCancellation =
            Flyway
                .configure()
                .dataSource(dataSource)
                .target("4")
                .load()
        assertEquals(2, beforeEmployerCancellation.migrate().migrationsExecuted)
        assertEquals(
            1,
            jdbc.update(
                "insert into interview_booking (slot_id, applicant_id, vacancy_id, cancelled_at) values (1, 20, 1, now())",
            ),
        )
        val previousBookings = jdbc.queryForList("select id, cancelled_at from interview_booking order by id")

        val beforeDuration =
            Flyway
                .configure()
                .dataSource(dataSource)
                .target("5")
                .load()
        assertEquals(1, beforeDuration.migrate().migrationsExecuted)
        val beforeDurationHistory =
            Flyway
                .configure()
                .dataSource(dataSource)
                .target("6")
                .load()
        assertEquals(1, beforeDurationHistory.migrate().migrationsExecuted)
        assertEquals(
            1,
            jdbc.update(
                "insert into interview_slot (vacancy_id, starts_at, duration_minutes) values (1, now() + interval '2 hours', 45)",
            ),
        )
        assertEquals(
            1,
            jdbc.update(
                "insert into interview_booking (slot_id, applicant_id, vacancy_id, cancelled_at) values (2, 20, 1, now())",
            ),
        )
        val beforeAccountRole =
            Flyway
                .configure()
                .dataSource(dataSource)
                .target("7")
                .load()
        assertEquals(1, beforeAccountRole.migrate().migrationsExecuted)

        val accountRoleMigration = Flyway.configure().dataSource(dataSource).load()
        assertEquals(2, accountRoleMigration.migrate().migrationsExecuted)
        assertEquals(
            listOf("EMPLOYER", "APPLICANT", "APPLICANT"),
            jdbc.queryForList("select type::text from users order by id", String::class.java),
        )
        assertEquals(
            "BASELINE",
            jdbc.queryForObject("select type from flyway_schema_history where version = '1'", String::class.java),
        )
        assertEquals(
            mapOf(
                "company_name" to "Legacy employer",
                "title" to "Legacy vacancy",
                "content" to "Legacy resume",
                "status" to 1,
            ),
            jdbc.queryForMap(
                """
                select employer.company_name, vacancy.title, resume.content, response.response_status::integer as status
                from vacancy_response response
                join vacancy on vacancy.id = response.vacancy_id
                join employer on employer.id = vacancy.employer_id
                join applicant on applicant.id = response.applicant_id
                join resume on resume.applicant_id = applicant.id
                where response.applicant_id = 20 and response.vacancy_id = 1
                """.trimIndent(),
            ),
        )
        assertEquals(legacyHash, jdbc.queryForObject("select password from users where id = 10", String::class.java))
        assertEquals(
            21L,
            jdbc.queryForObject(
                "insert into users (email, password, type) values ('new@example.test', 'fixture', 'APPLICANT') returning id",
                Long::class.java,
            ),
        )
        assertEquals(
            2,
            jdbc.queryForObject(
                "select count(*) from interview_booking where slot_id = 1 and applicant_id = 20 and vacancy_id = 1",
                Int::class.java,
            ),
        )
        assertEquals(
            previousBookings,
            jdbc.queryForList(
                "select id, cancelled_at from interview_booking where slot_id = 1 order by id",
            ),
        )
        assertEquals(
            listOf(false, false, false),
            jdbc.queryForList(
                "select cancelled_by_employer from interview_booking order by id",
                Boolean::class.java,
            ),
        )
        assertEquals(
            listOf(30, 30, 45),
            jdbc.queryForList(
                "select duration_minutes from interview_booking order by id",
                Int::class.java,
            ),
        )
        assertNull(
            jdbc.queryForObject("select cancelled_at from interview_slot where id = 1", java.sql.Timestamp::class.java),
        )
        assertEquals(
            0,
            jdbc.queryForObject(
                "select booking_cutoff_minutes from interview_slot where id = 1",
                Int::class.java,
            ),
        )
        assertEquals(
            30,
            jdbc.queryForObject(
                "select duration_minutes from interview_slot where id = 1",
                Int::class.java,
            ),
        )

        SpringApplicationBuilder(RecruitingApplication::class.java)
            .profiles("postgres-test")
            .run(
                "--server.address=127.0.0.1",
                "--server.port=0",
                "--spring.datasource.url=$legacyUrl",
                "--spring.datasource.username=${dataSource.username}",
                "--spring.datasource.password=${dataSource.password}",
            ).use { context ->
                val port = (context as ServletWebServerApplicationContext).webServer.port
                val http = TestRestTemplate(RestTemplateBuilder().rootUri("http://127.0.0.1:$port"))
                for (path in listOf("/auth/login", "/auth/auth/login")) {
                    val login = http.postForEntity(path, legacyLogin, TokenResponse::class.java)
                    assertEquals(HttpStatus.OK, login.statusCode)
                    assertNotNull(login.body?.token)
                    val wrong = http.postForEntity(path, legacyLogin.copy(password = "wrong"), String::class.java)
                    assertEquals(HttpStatus.UNAUTHORIZED, wrong.statusCode)
                    assertEquals("Could not authenticate", wrong.body)
                }
                verifyLegacyResumeOwnership(http, jdbc, context.getBean(JwtTokens::class.java))
                assertConcurrentRegistration(http, jdbc)
            }
    }

    private fun verifyLegacyResumeOwnership(
        http: TestRestTemplate,
        jdbc: JdbcTemplate,
        tokens: JwtTokens,
    ) {
        fun profile(
            owner: Int,
            path: String,
            body: Map<String, Any>? = null,
        ): ApplicantDto {
            val headers = HttpHeaders().apply { setBearerAuth(tokens.issue("legacy-$owner", AccountRole.APPLICANT)) }
            val method = if (body == null) HttpMethod.GET else HttpMethod.POST
            val result = http.exchange(path, method, HttpEntity(body, headers), ApplicantDto::class.java)
            assertEquals(HttpStatus.OK, result.statusCode)
            return assertNotNull(result.body)
        }

        assertEquals("First resume", profile(12, "/applicant/12").resume?.content)
        assertEquals("Second resume", profile(13, "/applicant/13").resume?.content)
        val second = profile(13, "/applicant/13", mapOf("newResumeContent" to "Second revised"))
        assertEquals(13L, second.resume?.applicantId)
        assertEquals("Second revised", second.resume?.content)
        assertEquals("First resume", profile(12, "/applicant/12").resume?.content)
        assertEquals("Second revised", profile(13, "/applicant/13").resume?.content)
        val updated = profile(12, "/applicant/12", mapOf("newResumeContent" to "First revised"))
        assertEquals(12L, updated.resume?.applicantId)
        assertEquals("First revised", updated.resume?.content)
        assertEquals(
            "Second revised",
            profile(13, "/applicant/create", mapOf("id" to 13, "username" to "Second")).resume?.content,
        )
        assertEquals(
            listOf("First revised", "Second revised"),
            jdbc.queryForList(
                "select content from resume where applicant_id in (12, 13) order by applicant_id",
                String::class.java,
            ),
        )

        val profiles =
            concurrently(
                { profile(12, "/applicant/12", mapOf("newResumeContent" to "Concurrent first")) },
                { profile(13, "/applicant/13", mapOf("newResumeContent" to "Concurrent second")) },
            )
        assertEquals(listOf(12L, 13L), profiles.map { it.resume?.applicantId })
        assertEquals(
            listOf("Concurrent first", "Concurrent second"),
            jdbc.queryForList(
                "select content from resume where applicant_id in (12, 13) order by applicant_id",
                String::class.java,
            ),
        )
    }
}
