package com.dq.backend.domain.auth.oauth

import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Configuration
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator
import org.springframework.security.oauth2.core.OAuth2TokenValidator
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.security.oauth2.jwt.JwtClaimNames
import org.springframework.security.oauth2.jwt.JwtDecoder
import org.springframework.security.oauth2.jwt.JwtException
import org.springframework.security.oauth2.jwt.JwtTimestampValidator
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder
import org.springframework.stereotype.Component

/**
 * Google / Kakao OIDC ID 토큰 검증 (api.md 2.5).
 * 각 제공자의 JWKS 로 서명을 확인하고 issuer·audience·만료를 검증한다. 디코더는 첫 사용 시 만든다(네트워크).
 * - Google: iss accounts.google.com | https://accounts.google.com, aud = 서버용 웹 클라이언트 ID
 * - Kakao : iss https://kauth.kakao.com, aud = REST API 키 또는 네이티브 앱 키
 */
@Component
class JwksOAuthIdTokenVerifier(private val props: OAuthProperties) : OAuthIdTokenVerifier {

    private val google: JwtDecoder by lazy {
        decoder(
            jwks = "https://www.googleapis.com/oauth2/v3/certs",
            issuers = setOf("accounts.google.com", "https://accounts.google.com"),
            audiences = setOf(props.google.clientId),
        )
    }
    private val kakao: JwtDecoder by lazy {
        decoder(
            jwks = "https://kauth.kakao.com/.well-known/jwks.json",
            issuers = setOf("https://kauth.kakao.com"),
            audiences = props.kakao.audiences.toSet(),
        )
    }

    override fun verify(provider: OAuthProvider, idToken: String): OAuthProfile {
        val jwt = try {
            when (provider) { OAuthProvider.GOOGLE -> google; OAuthProvider.KAKAO -> kakao }.decode(idToken)
        } catch (e: JwtException) {
            throw InvalidOAuthTokenException("${provider.name} ID 토큰 검증 실패: ${e.message}", e)
        }
        val sub = jwt.subject ?: throw InvalidOAuthTokenException("${provider.name} ID 토큰에 sub 가 없습니다.")
        return when (provider) {
            OAuthProvider.GOOGLE -> OAuthProfile(
                provider, sub,
                nickname = jwt.getClaimAsString("name"),
                email = jwt.getClaimAsString("email")?.takeIf { jwt.getClaimAsBoolean("email_verified") != false },
                pictureUrl = jwt.getClaimAsString("picture"),
            )
            OAuthProvider.KAKAO -> OAuthProfile(
                provider, sub,
                nickname = jwt.getClaimAsString("nickname"),
                email = jwt.getClaimAsString("email"),
                pictureUrl = jwt.getClaimAsString("picture"),
            )
        }
    }

    private fun decoder(jwks: String, issuers: Set<String>, audiences: Set<String>): JwtDecoder =
        NimbusJwtDecoder.withJwkSetUri(jwks).build().apply {
            setJwtValidator(
                DelegatingOAuth2TokenValidator(
                    JwtTimestampValidator(),
                    claimValidator(JwtClaimNames.ISS, "issuer") { jwt -> jwt.issuer?.toString() in issuers },
                    claimValidator(JwtClaimNames.AUD, "audience") { jwt -> jwt.audience.orEmpty().any { it in audiences } },
                ),
            )
        }

    private fun claimValidator(claim: String, label: String, ok: (Jwt) -> Boolean) = OAuth2TokenValidator<Jwt> { jwt ->
        if (ok(jwt)) OAuth2TokenValidatorResult.success()
        else OAuth2TokenValidatorResult.failure(
            org.springframework.security.oauth2.core.OAuth2Error("invalid_token", "$label 불일치: ${jwt.getClaim<Any>(claim)}", null),
        )
    }
}

@Configuration
@EnableConfigurationProperties(OAuthProperties::class)
class OAuthConfig
