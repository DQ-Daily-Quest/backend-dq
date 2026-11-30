package com.dq.backend.domain.notification.push

import com.google.auth.oauth2.GoogleCredentials
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.messaging.AndroidConfig
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.MessagingErrorCode
import com.google.firebase.messaging.MulticastMessage
import com.google.firebase.messaging.Notification
import org.slf4j.LoggerFactory
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import java.io.FileInputStream

/** Firebase Cloud Messaging 발송. 한 번에 최대 500 토큰씩 멀티캐스트. */
class FcmPushSender(private val messaging: FirebaseMessaging) : PushSender {
    private val log = LoggerFactory.getLogger(javaClass)

    companion object { const val BATCH = 500 }

    override fun send(tokens: List<String>, title: String, body: String, data: Map<String, String>): List<String> {
        if (tokens.isEmpty()) return emptyList()
        val invalid = mutableListOf<String>()
        tokens.distinct().chunked(BATCH).forEach { chunk ->
            val message = MulticastMessage.builder()
                .addAllTokens(chunk)
                .setNotification(Notification.builder().setTitle(title).setBody(body).build())
                .putAllData(data)
                .setAndroidConfig(AndroidConfig.builder().setPriority(AndroidConfig.Priority.HIGH).build())
                .build()
            val response = try {
                messaging.sendEachForMulticast(message)
            } catch (e: Exception) {
                log.warn("FCM 발송 실패 ({}건): {}", chunk.size, e.message)
                return@forEach
            }
            response.responses.forEachIndexed { i, r ->
                if (!r.isSuccessful) {
                    val code = r.exception?.messagingErrorCode
                    if (code == MessagingErrorCode.UNREGISTERED || code == MessagingErrorCode.INVALID_ARGUMENT) invalid += chunk[i]
                    else log.warn("FCM 개별 실패 code={} msg={}", code, r.exception?.message)
                }
            }
            log.info("FCM 발송: 성공 {} / 실패 {}", response.successCount, response.failureCount)
        }
        return invalid
    }
}

@Configuration
@EnableConfigurationProperties(PushProperties::class)
@ConditionalOnExpression("'\${dq.push.fcm.credentials-path:}' != ''")
class FcmConfig {
    @Bean
    fun firebaseMessaging(props: PushProperties): FirebaseMessaging {
        val path = props.fcm.credentialsPath
        require(path.isNotBlank()) { "dq.push.fcm.credentials-path 가 비어 있습니다." }
        val app = FirebaseApp.getApps().firstOrNull() ?: FileInputStream(path).use { stream ->
            FirebaseApp.initializeApp(FirebaseOptions.builder()
                    .setCredentials(GoogleCredentials.fromStream(stream))
                    .setConnectTimeout(5_000) // FCM 이 응답하지 않을 때 푸시 스레드가 무한정 묶이지 않게
                    .setReadTimeout(10_000)
                    .build(),
            )
        }
        LoggerFactory.getLogger(FcmConfig::class.java).info("FCM 푸시 활성화 (credentials={})", path)
        return FirebaseMessaging.getInstance(app)
    }

    @Bean
    fun fcmPushSender(messaging: FirebaseMessaging): PushSender = FcmPushSender(messaging)
}
