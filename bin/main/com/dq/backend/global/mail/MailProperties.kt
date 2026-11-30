package com.dq.backend.global.mail

import org.springframework.boot.context.properties.ConfigurationProperties

@ConfigurationProperties(prefix = "dq.mail")
data class MailProperties(
    val host: String = "smtp.gmail.com",
    val port: Int = 587,
    /** SMTP 로그인 계정이자 보내는 주소. 비어 있으면 SMTP 를 쓰지 않는다. */
    val username: String = "",
    /** Gmail 앱 비밀번호. 화면에 보이는 대로 공백이 섞여 들어와도 되게 발송기에서 공백을 지운다. */
    val password: String = "",
    val fromName: String = "Daily Quest",
)
