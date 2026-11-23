package com.dq.backend.global

import com.dq.backend.global.mail.EmailSender
import com.dq.backend.global.mail.SmtpEmailSender
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import kotlin.test.Test
import kotlin.test.assertTrue

/** 메일 계정이 설정된 상태로도 애플리케이션이 뜨고 SMTP 발송기가 하나만 선택되는지 (실제 발송은 하지 않는다) */
@SpringBootTest(properties = ["dq.mail.username=sender@example.com", "dq.mail.password=abcdefghijklmnop"])
class MailConfiguredContextTest {
    @Autowired lateinit var emailSender: EmailSender

    @Test
    fun `메일 계정이 있으면 SMTP 발송기로 기동한다`() {
        assertTrue(emailSender is SmtpEmailSender)
        assertTrue(emailSender.available)
    }
}
