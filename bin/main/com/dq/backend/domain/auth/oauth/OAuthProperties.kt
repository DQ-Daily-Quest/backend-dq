package com.dq.backend.domain.auth.oauth

import org.springframework.boot.context.properties.ConfigurationProperties

@ConfigurationProperties(prefix = "dq.oauth")
data class OAuthProperties(
    val google: Google,
    val kakao: Kakao,
) {
    data class Google(val clientId: String)
    data class Kakao(val audiences: List<String>)
}
