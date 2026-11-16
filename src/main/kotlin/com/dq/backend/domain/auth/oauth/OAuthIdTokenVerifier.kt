package com.dq.backend.domain.auth.oauth

enum class OAuthProvider { GOOGLE, KAKAO }

/** 제공자가 검증해 준 사용자 프로필 */
data class OAuthProfile(
    val provider: OAuthProvider,
    val providerUserId: String,
    val nickname: String?,
    val email: String?,
    val pictureUrl: String?,
)

/** ID 토큰을 검증하고 프로필을 돌려준다. 실패 시 InvalidOAuthTokenException. */
interface OAuthIdTokenVerifier {
    fun verify(provider: OAuthProvider, idToken: String): OAuthProfile
}

class InvalidOAuthTokenException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)
