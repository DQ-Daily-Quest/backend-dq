package com.dq.backend.domain.auth.service

import com.dq.backend.domain.auth.dto.LoginRequest
import com.dq.backend.domain.auth.entity.UserAuthProvider
import com.dq.backend.domain.auth.oauth.InvalidOAuthTokenException
import com.dq.backend.domain.auth.oauth.OAuthIdTokenVerifier
import com.dq.backend.domain.auth.oauth.OAuthProfile
import com.dq.backend.domain.auth.oauth.OAuthProvider
import com.dq.backend.domain.auth.repository.UserAuthProviderRepository
import com.dq.backend.domain.auth.dto.RefreshRequest
import com.dq.backend.domain.auth.dto.SignupRequest
import com.dq.backend.domain.auth.dto.SignupResponse
import com.dq.backend.domain.auth.dto.TokenResponse
import com.dq.backend.domain.auth.dto.UserSummary
import com.dq.backend.domain.reward.service.DefaultItemService
import com.dq.backend.domain.user.entity.User
import com.dq.backend.domain.user.support.AccountRules
import com.dq.backend.domain.user.repository.UserRepository
import com.dq.backend.global.error.BusinessException
import com.dq.backend.global.error.ErrorCode
import com.dq.backend.global.ratelimit.LoginAttemptGuard
import com.dq.backend.global.security.JwtProvider
import org.springframework.data.repository.findByIdOrNull
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class AuthService(
    private val userRepository: UserRepository,
    private val passwordEncoder: PasswordEncoder,
    private val jwtProvider: JwtProvider,
    private val refreshTokenService: RefreshTokenService,
    private val defaultItemService: DefaultItemService,
    private val authProviderRepository: UserAuthProviderRepository,
    private val oauthVerifier: OAuthIdTokenVerifier,
    private val loginAttemptGuard: LoginAttemptGuard,
) {

    @Transactional
    fun signup(request: SignupRequest): SignupResponse {
        val email = AccountRules.normalizeEmail(request.email)
        val nickname = AccountRules.nickname(request.nickname)
        AccountRules.requireNewPassword(request.password)
        if (userRepository.existsByEmail(email)) throw BusinessException(ErrorCode.DUPLICATE_EMAIL)
        if (userRepository.existsByNickname(nickname)) throw BusinessException(ErrorCode.DUPLICATE_NICKNAME)
        val user = userRepository.save(
            User(
                email = email,
                passwordHash = requireNotNull(passwordEncoder.encode(request.password)),
                nickname = nickname,
            ).apply { gender = request.gender },
        )
        defaultItemService.grantDefaults(user) // 공용 + 체형별 기본 아이템 지급·착용 (성별 미정이면 공용만)
        return SignupResponse.from(user)
    }

    @Transactional
    fun login(request: LoginRequest): TokenResponse {
        val email = AccountRules.normalizeEmail(request.email)
        loginAttemptGuard.check(email) // 10분 안에 10번 틀린 이메일은 429
        val user = userRepository.findByEmail(email)?.takeIf { !it.isDeleted }
        val hash = user?.passwordHash // 소셜 전용 계정은 null
        if (user == null || hash == null || !AccountRules.passwordFits(request.password) || !passwordEncoder.matches(request.password, hash)) {
            loginAttemptGuard.recordFailure(email) // 가입 여부와 상관없이 센다. BusinessException 은 롤백 대상이 아닌 메모리 카운터라 그대로 남는다
            throw BusinessException(ErrorCode.INVALID_CREDENTIALS)
        }
        loginAttemptGuard.recordSuccess(email)
        return issueTokens(user)
    }

    /**
     * 소셜 로그인 (api.md 2.5). ID 토큰 검증 → 연결된 계정 조회 → 없으면 생성·연결 → 자체 JWT 발급.
     * 같은 이메일의 기존 계정과 자동 병합하지 않는다 (별도 계정, Manyfast 질문 기본안).
     */
    @Transactional
    fun oauthLogin(providerName: String, idToken: String): TokenResponse {
        val provider = runCatching { OAuthProvider.valueOf(providerName.uppercase()) }
            .getOrElse { throw BusinessException(ErrorCode.VALIDATION_ERROR, "지원하지 않는 provider: $providerName (google, kakao)") }
        val profile = try {
            oauthVerifier.verify(provider, idToken)
        } catch (e: InvalidOAuthTokenException) {
            throw BusinessException(ErrorCode.INVALID_OAUTH_TOKEN, e.message ?: ErrorCode.INVALID_OAUTH_TOKEN.message)
        }
        authProviderRepository.findByProviderAndProviderUserId(provider, profile.providerUserId)?.let { link ->
            val user = userRepository.findByIdOrNull(link.userId)?.takeIf { !it.isDeleted }
                ?: throw BusinessException(ErrorCode.INVALID_OAUTH_TOKEN, "탈퇴한 계정입니다.")
            return issueTokens(user)
        }
        val user = createSocialUser(profile)
        authProviderRepository.save(UserAuthProvider(user.id, provider, profile.providerUserId))
        return issueTokens(user).copy(isNewUser = true)
    }

    private fun createSocialUser(profile: OAuthProfile): User {
        val email = profile.email?.let(AccountRules::normalizeEmail)?.takeIf { !userRepository.existsByEmail(it) } // 이미 쓰는 이메일이면 비워 둔다(병합 안 함)
        val user = userRepository.save(User(email = email, passwordHash = null, nickname = uniqueNickname(profile.nickname)))
        defaultItemService.grantDefaults(user)
        return user
    }

    /** 제공자 닉네임을 2~12자로 다듬고, 중복이면 숫자 접미사를 붙인다 */
    private fun uniqueNickname(raw: String?): String {
        val base = raw?.trim()?.replace(Regex("\\s+"), "")?.take(10)
            ?.takeIf { it.length >= 2 && !it.startsWith(AccountRules.WITHDRAWN_PREFIX) } ?: "사용자"
        if (!userRepository.existsByNickname(base)) return base
        var n = 1
        while (true) {
            val candidate = (base.take(12 - n.toString().length) + n)
            if (!userRepository.existsByNickname(candidate)) return candidate
            n++
        }
    }

    /** Refresh Token 회전: 기존 토큰 폐기 후 Access/Refresh 모두 새로 발급 (api.md 2.3) */
    @Transactional
    fun refresh(request: RefreshRequest): TokenResponse {
        val userId = refreshTokenService.consume(request.refreshToken)
        val user = userRepository.findByIdOrNull(userId)
            ?: throw BusinessException(ErrorCode.INVALID_REFRESH_TOKEN)
        return issueTokens(user)
    }

    /**
     * 로그아웃: 이 사용자의 Refresh Token을 모두 폐기하고 푸시 토큰을 뗀다 (api.md 2.4). Access Token은 만료까지 유효.
     * 토큰을 떼지 않으면 로그아웃한 기기에 이 계정의 푸시가 계속 간다.
     */
    @Transactional
    fun logout(userId: Long) {
        refreshTokenService.revokeAll(userId)
        userRepository.findByIdOrNull(userId)?.fcmToken = null
    }

    private fun issueTokens(user: User) = TokenResponse(
        accessToken = jwtProvider.createAccessToken(user.id),
        refreshToken = refreshTokenService.issue(user.id),
        expiresIn = jwtProvider.accessTokenExpirySeconds,
        user = UserSummary.from(user),
    )
}
