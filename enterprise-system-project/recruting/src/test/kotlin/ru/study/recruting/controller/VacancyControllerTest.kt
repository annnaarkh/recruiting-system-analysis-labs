package ru.study.recruting.controller

import com.fasterxml.jackson.databind.JsonNode
import org.junit.jupiter.api.Test
import org.springframework.core.ParameterizedTypeReference
import org.springframework.hateoas.CollectionModel
import org.springframework.http.HttpMethod
import org.springframework.http.HttpStatus
import ru.study.recruting.controller.dto.VacancyDto
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class VacancyControllerTest : BaseControllerTest() {
    @Test
    fun `vacancy without optional fields returns JSON null in a HAL collection`() {
        val employer = createEmployer()
        val created =
            restTemplate.postForEntity(
                "/employer/vacancy/create/${employer.id}",
                asUser(employer.id, mapOf("title" to "Example", "salary" to 0)),
                JsonNode::class.java,
            )
        assertEquals(HttpStatus.OK, created.statusCode)
        val schema =
            assertNotNull(
                restTemplate.getForObject("/v3/api-docs", JsonNode::class.java),
            )["components"]["schemas"]
        for (path in listOf("/vacancy", "/recruiting/vacancy")) {
            val list =
                assertNotNull(
                    restTemplate.getForObject(path, JsonNode::class.java),
                )["_embedded"]["vacancyDtoList"]
            for (field in listOf("requirements", "additionalInfo")) {
                assertTrue(list.single().path(field).isNull)
                assertTrue(assertNotNull(created.body).path(field).isNull)
                for (type in listOf("VacancyDto", "EntityModelVacancyDto")) {
                    assertTrue(schema[type]["properties"][field].path("nullable").asBoolean())
                }
            }
        }
    }

    @Test
    fun viewAllVacanciesTest() {
        val expectedVacancies =
            (
                prepareVacancies() +
                    prepareVacancies(
                        vacanciesCount = 5,
                    ) +
                    prepareVacancies(vacanciesCount = 1)
            ).sortedBy { it.id }

        for (path in listOf("/vacancy/", "/recruiting/vacancy/")) {
            val response =
                restTemplate.exchange(
                    path,
                    HttpMethod.GET,
                    null,
                    object : ParameterizedTypeReference<CollectionModel<VacancyDto>>() {},
                )
            assertEquals(HttpStatus.OK, response.statusCode)
            val body = assertNotNull(response.body)
            assertEquals(expectedVacancies, body.content.sortedBy { it.id })
        }
    }
}
