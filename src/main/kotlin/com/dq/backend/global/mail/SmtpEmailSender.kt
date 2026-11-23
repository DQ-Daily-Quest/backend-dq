package com.dq.backend.global.mail

import jakarta.annotation.PreDestroy
import org.slf4j.LoggerFactory
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.mail.javamail.JavaMailSenderImpl
import org.springframework.mail.javamail.MimeMessageHelper
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/**
 * SMTP(STARTTLS) 발송. 요청 스레드를 막지 않도록 전용 스레드 하나에서 순서대로 보낸다
 * (응답 시간으로 가입 여부가 드러나지 않게 하는 목적도 있다). 대기열이 가득 차면 버리고 로그를 남긴다.
 */
class SmtpEmailSender(private val props: MailProperties) : EmailSender {
    private val log = LoggerFactory.getLogger(javaClass)

    private val mailSender = JavaMailSenderImpl().apply {
        host = props.host
        port = props.port
        username = props.username
        password = props.password.filterNot { it.isWhitespace() }
        defaultEncoding = "UTF-8"
        javaMailProperties.apply {
            put("mail.smtp.auth", "true")
            put("mail.smtp.starttls.enable", "true")
            put("mail.smtp.starttls.required", "true")
            put("mail.smtp.connectiontimeout", "10000")
            put("mail.smtp.timeout", "10000")
            put("mail.smtp.writetimeout", "10000")
        }
    }

    private val executor = ThreadPoolExecutor(
        1, 1, 0, TimeUnit.SECONDS, LinkedBlockingQueue(QUEUE_CAPACITY),
        { r -> Thread(r, "mail-sender").apply { isDaemon = true } },
        { _, _ -> log.warn("메일 대기열이 가득 차 발송을 건너뜁니다.") },
    )

    override val available = true

    override fun send(to: String, subject: String, text: String) {
        executor.execute {
            try {
                val message = mailSender.createMimeMessage()
                MimeMessageHelper(message, false, "UTF-8").apply {
                    setFrom(props.username, props.fromName)
                    setTo(to)
                    setSubject(subject)
                    setText(text, false)
                }
                mailSender.send(message)
                log.info("메일 발송 완료: {}", subject)
            } catch (e: Exception) {
                // 수신 주소·본문(인증 코드)은 로그에 남기지 않는다
                log.error("메일 발송 실패 ({}): {}", subject, e.message)
            }
        }
    }

    @PreDestroy
    fun shutdown() {
        executor.shutdown()
        executor.awaitTermination(5, TimeUnit.SECONDS)
    }

    companion object { private const val QUEUE_CAPACITY = 200 }
}

@Configuration
@EnableConfigurationProperties(MailProperties::class)
@ConditionalOnExpression("'\${dq.mail.username:}' != ''")
class SmtpEmailConfig {
    @Bean
    fun smtpEmailSender(props: MailProperties): EmailSender {
        LoggerFactory.getLogger(SmtpEmailConfig::class.java).info("메일 발송 활성화 (host={}, port={})", props.host, props.port)
        return SmtpEmailSender(props)
    }
}
