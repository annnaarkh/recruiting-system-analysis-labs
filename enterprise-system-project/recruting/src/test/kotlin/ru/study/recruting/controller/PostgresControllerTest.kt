package ru.study.recruting.controller

import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.parallel.ResourceLock
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.web.client.TestRestTemplate
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import ru.study.recruting.RecruitingApplication
import ru.study.recruting.auth.JwtTokens
import java.util.UUID

@SpringBootTest(
    classes = [RecruitingApplication::class],
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["server.address=127.0.0.1"],
)
@ActiveProfiles("postgres-test")
@ResourceLock("postgres-http-schema")
abstract class PostgresControllerTest {
    @Autowired
    protected lateinit var restTemplate: TestRestTemplate

    @Autowired
    protected lateinit var jdbc: JdbcTemplate

    @Autowired
    protected lateinit var tokens: JwtTokens

    @BeforeEach
    fun resetFixtures() {
        jdbc.execute(
            """
            truncate table interview_booking, interview_slot, vacancy_response, vacancy,
                resume, applicant, employer, users restart identity
            """.trimIndent(),
        )
    }

    companion object {
        private val schema = "recruiting_http_${UUID.randomUUID().toString().replace("-", "")}"

        @JvmStatic
        @DynamicPropertySource
        fun databaseProperties(registry: DynamicPropertyRegistry) {
            val url = postgresTestUrl("RECRUITING_TEST_POSTGRES_URL")
            registry.add("spring.datasource.url") { "$url?currentSchema=$schema" }
            registry.add(
                "spring.datasource.username",
            ) { System.getenv("RECRUITING_TEST_POSTGRES_USER") ?: "lab_runner" }
            registry.add("spring.datasource.password") { System.getenv("RECRUITING_TEST_POSTGRES_PASSWORD").orEmpty() }
            registry.add("spring.flyway.default-schema") { schema }
        }
    }
}

private val localLabPostgresUrl = Regex("jdbc:postgresql://127\\.0\\.0\\.1:[0-9]+/recruiting_lab06_[a-zA-Z0-9_]+")

internal fun postgresTestUrl(variable: String): String {
    val url = System.getenv(variable).orEmpty()
    require(localLabPostgresUrl.matches(url)) {
        "Set $variable to a local test database with a recruiting_lab06_ prefix"
    }
    return url
}
