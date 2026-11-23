package com.dq.backend.global.mail

import org.slf4j.LoggerFactory
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.core.env.Environment

/** 로컬 개발용: 메일 내용을 로그로만 남긴다 (본문은 DEBUG). */
class LoggingEmailSender : EmailSender {
    private val log = LoggerFactory.getLogger(javaClass)
    override val available = true

    override fun send(to: String, subject: String, text: String) {
        log.info("[mail:log-only] to {} | {}", to, subject)
        log.debug("[mail:log-only] body:\n{}", text)
    }
}

/** 운영에서 메일 계정이 설정되지 않았을 때: 보내지 않고, 호출부가 503 을 돌려주게 한다. 인증 코드를 로그에 남기지 않는다. */
class UnavailableEmailSender : EmailSender {
    override val available = false
    override fun send(to: String, subject: String, text: String) = Unit
}

@Configuration
class EmailSenderFallbackConfig {
    @Bean
    @ConditionalOnMissingBean(EmailSender::class)
    fun fallbackEmailSender(env: Environment): EmailSender =
        if (env.activeProfiles.contains("prod")) {
            LoggerFactory.getLogger(EmailSenderFallbackConfig::class.java)
                .warn("MAIL_USERNAME 이 없어 메일을 보낼 수 없습니다. 비밀번호 재설정 요청은 503 으로 응답합니다.")
            UnavailableEmailSender()
        } else {
            LoggingEmailSender()
        }
}
