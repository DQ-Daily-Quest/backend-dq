package com.dq.backend.domain.auth.controller

import com.dq.backend.domain.auth.dto.LoginRequest
import com.dq.backend.domain.auth.dto.OAuthLoginRequest
import com.dq.backend.domain.auth.dto.PasswordResetConfirmRequest
import com.dq.backend.domain.auth.dto.PasswordResetRequest
import com.dq.backend.domain.auth.dto.PasswordResetVerifyRequest
import com.dq.backend.domain.auth.dto.RefreshRequest
import com.dq.backend.domain.auth.dto.SignupRequest
import com.dq.backend.domain.auth.dto.SignupResponse
import com.dq.backend.domain.auth.dto.TokenResponse
import com.dq.backend.domain.auth.service.AuthService
import com.dq.backend.domain.auth.service.PasswordResetService
import com.dq.backend.global.security.CurrentUser
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

@Tag(name = "Auth", description = "인증 (api.md 2장)")
@RestController
@RequestMapping("/api/v1/auth")
class AuthController(
    private val authService: AuthService,
    private val passwordResetService: PasswordResetService,
) {

    @Operation(summary = "회원가입")
    @PostMapping("/signup")
    @ResponseStatus(HttpStatus.CREATED)
    fun signup(@Valid @RequestBody request: SignupRequest): SignupResponse = authService.signup(request)

    @Operation(summary = "로그인 (Access/Refresh Token 발급)")
    @PostMapping("/login")
    fun login(@Valid @RequestBody request: LoginRequest): TokenResponse = authService.login(request)

    @Operation(summary = "소셜 로그인 (google | kakao). 앱이 SDK로 받은 ID 토큰을 보내면 검증 후 자체 JWT 발급")
    @PostMapping("/oauth/{provider}")
    fun oauth(@PathVariable provider: String, @Valid @RequestBody request: OAuthLoginRequest): TokenResponse =
        authService.oauthLogin(provider, request.idToken)

    @Operation(summary = "토큰 재발급 (Refresh Token 회전)")
    @PostMapping("/refresh")
    fun refresh(@Valid @RequestBody request: RefreshRequest): TokenResponse = authService.refresh(request)

    @Operation(summary = "로그아웃 (Refresh Token 폐기, 푸시 토큰 해제)")
    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun logout(@CurrentUser userId: Long) = authService.logout(userId)

    @Operation(summary = "비밀번호 재설정 인증 코드 요청 (가입 여부와 상관없이 항상 204, 메일로 6자리 코드 발송)")
    @PostMapping("/password-reset/request")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun requestPasswordReset(@Valid @RequestBody request: PasswordResetRequest) = passwordResetService.request(request.email)

    @Operation(summary = "비밀번호 재설정 인증 코드 확인 (코드는 소모하지 않음)")
    @PostMapping("/password-reset/verify")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun verifyPasswordReset(@Valid @RequestBody request: PasswordResetVerifyRequest) =
        passwordResetService.verify(request.email, request.code)

    @Operation(summary = "인증 코드로 새 비밀번호 설정 (성공 시 모든 기기 로그아웃)")
    @PostMapping("/password-reset/confirm")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun confirmPasswordReset(@Valid @RequestBody request: PasswordResetConfirmRequest) =
        passwordResetService.confirm(request.email, request.code, request.newPassword)
}
