package ru.study.recruting.auth

import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.media.Content
import io.swagger.v3.oas.annotations.media.Schema
import io.swagger.v3.oas.annotations.responses.ApiResponse
import io.swagger.v3.oas.annotations.security.SecurityRequirement
import jakarta.validation.Valid
import jakarta.validation.constraints.Email
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType.APPLICATION_JSON_VALUE
import org.springframework.http.MediaType.TEXT_PLAIN
import org.springframework.http.MediaType.TEXT_PLAIN_VALUE
import org.springframework.http.ResponseEntity
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import ru.study.recruting.controller.dto.ErrorResponseDto

@RestController
@RequestMapping("/auth", "/auth/auth")
class AuthController(
    private val authentication: AuthenticationService,
) {
    @GetMapping("/me")
    @Operation(summary = "Get the current account", security = [SecurityRequirement(name = "bearerAuth")])
    fun currentAccount(
        @Parameter(hidden = true) @AuthenticationPrincipal userId: Long,
    ): CurrentAccountDto {
        val account = authentication.currentAccount(userId)
        return CurrentAccountDto(account.id, account.email, account.role)
    }

    @PostMapping("/register")
    @ApiResponse(
        responseCode = "400",
        description = "Invalid request or email already taken",
        content = [
            Content(mediaType = APPLICATION_JSON_VALUE, schema = Schema(implementation = ErrorResponseDto::class)),
            Content(mediaType = TEXT_PLAIN_VALUE, schema = Schema(type = "string")),
        ],
    )
    @ApiResponse(
        responseCode = "200",
        description = "Successfully registered",
        content = [Content(mediaType = TEXT_PLAIN_VALUE, schema = Schema(type = "string"))],
    )
    fun register(
        @Valid @RequestBody request: RegistrationRequest,
    ): ResponseEntity<String> =
        try {
            authentication.register(request.email, request.password, request.type)
            ResponseEntity.ok().contentType(TEXT_PLAIN).body("Successfully registered")
        } catch (_: LoginTakenException) {
            ResponseEntity.badRequest().contentType(TEXT_PLAIN).body("Username is already taken")
        }

    @PostMapping("/login")
    @ApiResponse(
        responseCode = "200",
        description = "Bearer token",
        content = [Content(mediaType = APPLICATION_JSON_VALUE, schema = Schema(implementation = TokenResponse::class))],
    )
    @ApiResponse(
        responseCode = "401",
        description = "Invalid credentials",
        content = [Content(mediaType = TEXT_PLAIN_VALUE, schema = Schema(type = "string"))],
    )
    fun login(
        @Valid @RequestBody request: LoginRequest,
    ): ResponseEntity<Any> {
        val token =
            authentication.login(request.email, request.password)
                ?: return ResponseEntity
                    .status(
                        HttpStatus.UNAUTHORIZED,
                    ).contentType(TEXT_PLAIN)
                    .body("Could not authenticate")
        return ResponseEntity.ok(TokenResponse(token))
    }
}

data class RegistrationRequest(
    @field:Email @field:NotBlank @field:Size(max = 255)
    val email: String,
    @field:NotBlank
    val password: String,
    val type: AccountRole,
)

data class LoginRequest(
    @field:NotBlank @field:Size(max = 255)
    val email: String,
    @field:NotBlank
    val password: String,
)

data class TokenResponse(
    val token: String,
)

data class CurrentAccountDto(
    val id: Long,
    val email: String,
    val type: AccountRole,
)
