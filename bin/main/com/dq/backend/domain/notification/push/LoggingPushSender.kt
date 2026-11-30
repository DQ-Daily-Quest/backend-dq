package com.dq.backend.domain.notification.push

import org.slf4j.LoggerFactory
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

/** FCM 자격 증명이 없을 때의 기본 구현: 발송 내용을 로그로만 남긴다. */
class LoggingPushSender : PushSender {
    private val log = LoggerFactory.getLogger(javaClass)

    override fun send(tokens: List<String>, title: String, body: String, data: Map<String, String>): List<String> {
        if (tokens.isNotEmpty()) log.info("[push:log-only] to {} device(s) | {} | {} | {}", tokens.size, title, body, data)
        return emptyList()
    }
}

@Configuration
class PushSenderFallbackConfig {
    @Bean
    @ConditionalOnMissingBean(PushSender::class)
    fun loggingPushSender(): PushSender = LoggingPushSender()
}
