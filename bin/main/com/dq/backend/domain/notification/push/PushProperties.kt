package com.dq.backend.domain.notification.push

import org.springframework.boot.context.properties.ConfigurationProperties

@ConfigurationProperties(prefix = "dq.push")
data class PushProperties(
    val fcm: Fcm = Fcm(),
) {
    data class Fcm(
        /** Firebase 서비스 계정 JSON 파일 경로. 비어 있으면 FCM 을 쓰지 않고 로그만 남긴다. */
        val credentialsPath: String = "",
    )
}
