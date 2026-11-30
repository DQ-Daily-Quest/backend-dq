package com.dq.backend.global.mail

/** 메일 발송 추상화. 구현: SmtpEmailSender(계정 설정 시), LoggingEmailSender(로컬), UnavailableEmailSender(운영 미설정). */
interface EmailSender {
    /** false 면 실제로 메일이 나가지 않는 환경이다. 호출부가 사용자에게 503 을 돌려줄지 판단하는 데 쓴다. */
    val available: Boolean

    /** 본문은 일반 텍스트. 발송 실패는 예외로 던지지 않고 로그로 남긴다 (요청 응답과 분리). */
    fun send(to: String, subject: String, text: String)
}
