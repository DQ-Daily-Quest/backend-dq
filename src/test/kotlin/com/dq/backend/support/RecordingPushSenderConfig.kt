package com.dq.backend.support

import com.dq.backend.domain.notification.push.PushSender
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Primary
import java.util.concurrent.CopyOnWriteArrayList

/** 테스트용 푸시 발송기: 보낸 내용을 기록만 한다. 토큰이 "invalid:" 로 시작하면 만료 토큰으로 돌려준다. */
class RecordingPushSender : PushSender {
    data class Sent(val tokens: List<String>, val title: String, val body: String, val data: Map<String, String>)
    val sent = CopyOnWriteArrayList<Sent>()

    override fun send(tokens: List<String>, title: String, body: String, data: Map<String, String>): List<String> {
        sent += Sent(tokens, title, body, data)
        return tokens.filter { it.startsWith("invalid:") }
    }
}

@TestConfiguration
class RecordingPushSenderConfig {
    @Bean
    @Primary
    fun recordingPushSender(): PushSender = RecordingPushSender()
}
