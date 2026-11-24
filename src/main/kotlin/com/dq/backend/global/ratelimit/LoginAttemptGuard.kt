package com.dq.backend.global.ratelimit

import com.dq.backend.global.error.BusinessException
import com.dq.backend.global.error.ErrorCode
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Component

/**
 * 계정(이메일)별 로그인 실패 제한: 10분 안에 10번 틀리면 그 이메일의 로그인을 창이 끝날 때까지 막는다 (api.md 2.2).
 * IP 를 바꿔 가며 한 계정의 비밀번호를 추측하는 것을 늦추기 위한 것이다. 가입되지 않은 이메일도 똑같이 세어 가입 여부가 드러나지 않게 한다.
 * 성공하면 횟수를 지운다.
 */
@Component
class LoginAttemptGuard(
    private val limiter: FixedWindowLimiter,
    @Value("\${dq.rate-limit.enabled:true}") private val enabled: Boolean,
) {
    /** 이미 막혀 있으면 429. 비밀번호를 확인하기 전에 부른다. */
    fun check(email: String) {
        if (!enabled) return
        limiter.retryAfter(key(email), MAX_FAILURES, WINDOW_SECONDS)?.let { throw TooManyRequestsException(it) }
    }

    fun recordFailure(email: String) {
        if (enabled) limiter.tryAcquire(key(email), MAX_FAILURES, WINDOW_SECONDS)
    }

    fun recordSuccess(email: String) {
        if (enabled) limiter.reset(key(email))
    }

    private fun key(email: String) = "login-fail:${email.trim().lowercase()}"

    companion object {
        const val MAX_FAILURES = 10
        const val WINDOW_SECONDS = 600L
    }
}

class TooManyRequestsException(val retryAfterSeconds: Long) :
    BusinessException(ErrorCode.TOO_MANY_REQUESTS, "로그인 시도가 너무 많습니다. 잠시 후 다시 시도해 주세요.")
