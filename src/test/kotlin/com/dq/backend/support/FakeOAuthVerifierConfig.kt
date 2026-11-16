package com.dq.backend.support

import com.dq.backend.domain.auth.oauth.InvalidOAuthTokenException
import com.dq.backend.domain.auth.oauth.OAuthIdTokenVerifier
import com.dq.backend.domain.auth.oauth.OAuthProfile
import com.dq.backend.domain.auth.oauth.OAuthProvider
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Primary

/**
 * 테스트용 ID 토큰 검증기. 실제 JWKS 대신 토큰 문자열을 파싱한다.
 * 형식: "fake:{provider}:{sub}:{nickname}:{email|-}"  (그 외는 검증 실패)
 */
@TestConfiguration
class FakeOAuthVerifierConfig {
    @Bean
    @Primary
    fun fakeOAuthVerifier(): OAuthIdTokenVerifier = object : OAuthIdTokenVerifier {
        override fun verify(provider: OAuthProvider, idToken: String): OAuthProfile {
            val parts = idToken.split(":")
            if (parts.size != 5 || parts[0] != "fake" || parts[1].uppercase() != provider.name) {
                throw InvalidOAuthTokenException("fake verifier: invalid token")
            }
            return OAuthProfile(provider, parts[2], parts[3].ifBlank { null }, parts[4].takeIf { it != "-" }, null)
        }
    }
}
