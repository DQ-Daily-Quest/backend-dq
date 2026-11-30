package com.dq.backend.global.mail

import org.slf4j.LoggerFactory
import org.springframework.boot.context.properties.EnableConfigurationProperties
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

/**
 * 발송기는 여기서 하나만 만든다. (조건부 빈 두 개로 나누면 일반 @Configuration 은 평가 순서가 보장되지 않아
 * 계정이 설정됐을 때 둘 다 등록되어 기동에 실패한다.)
 */
@Configuration
@EnableConfigurationProperties(MailProperties::class)
class EmailSenderConfig {
    private val log = LoggerFactory.getLogger(javaClass)

    @Bean
    fun emailSender(props: MailProperties, env: Environment): EmailSender = when {
        props.username.isNotBlank() -> {
            log.info("메일 발송 활성화 (host={}, port={})", props.host, props.port)
            SmtpEmailSender(props)
        }
        env.activeProfiles.contains("prod") -> {
            log.warn("MAIL_USERNAME 이 없어 메일을 보낼 수 없습니다. 비밀번호 재설정 요청은 503 으로 응답합니다.")
            UnavailableEmailSender()
        }
        else -> LoggingEmailSender()
    }
}
