package ru.study.recruting

import io.swagger.v3.oas.annotations.enums.SecuritySchemeType
import io.swagger.v3.oas.annotations.security.SecurityScheme
import io.swagger.v3.oas.models.media.Content
import io.swagger.v3.oas.models.media.MediaType
import io.swagger.v3.oas.models.media.Schema
import io.swagger.v3.oas.models.responses.ApiResponse
import org.springdoc.core.customizers.OpenApiCustomizer
import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration
import org.springframework.boot.runApplication
import org.springframework.context.annotation.Bean
import org.springframework.http.MediaType.APPLICATION_JSON_VALUE

@SecurityScheme(name = "bearerAuth", type = SecuritySchemeType.HTTP, scheme = "bearer", bearerFormat = "JWT")
@SpringBootApplication(exclude = [UserDetailsServiceAutoConfiguration::class])
class RecruitingApplication {
    @Bean
    fun bearerAuthenticationErrors(): OpenApiCustomizer =
        OpenApiCustomizer { api ->
            val schema = Schema<Any>().`$ref`("#/components/schemas/ErrorResponseDto")
            val unauthorized =
                ApiResponse()
                    .description("Valid bearer token required")
                    .content(Content().addMediaType(APPLICATION_JSON_VALUE, MediaType().schema(schema)))
            api.paths.values
                .flatMap { it.readOperations() }
                .filter { operation -> operation.security.orEmpty().any { it.containsKey("bearerAuth") } }
                .forEach { operation -> operation.responses.addApiResponse("401", unauthorized) }
        }
}

fun main(args: Array<String>) {
    runApplication<RecruitingApplication>(*args)
}
