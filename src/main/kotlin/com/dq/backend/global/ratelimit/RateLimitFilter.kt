package com.dq.backend.global.ratelimit

import com.dq.backend.global.error.ErrorCode
import com.dq.backend.global.error.ErrorJson
import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.core.Ordered
import org.springframework.core.annotation.Order
import org.springframework.stereotype.Component
import org.springframework.util.AntPathMatcher
import org.springframework.web.filter.OncePerRequestFilter

/**
 * 로그인 없이 부를 수 있거나 비용이 큰 요청의 IP별 횟수 제한 (api.md 1.6).
 * 목적은 스크립트로 쏟아붓는 요청을 막는 것이라 한도는 넉넉하다: 강의실·카페처럼 여러 사람이 같은 공인 IP 를 쓰는 경우를 막지 않아야 한다.
 * 계정 하나를 노린 비밀번호 추측은 IP 를 바꿔 가며 할 수 있으므로 AuthService 가 계정별 실패 횟수로 따로 막는다.
 * 클라이언트 IP 는 remoteAddr 이다. 운영에서는 톰캣(RemoteIpValve)이 Caddy 가 넣은 X-Forwarded-For 로 복원한다
 * (server.forward-headers-strategy=native). 클라이언트가 직접 보낸 Forwarded 헤더는 보지 않는다.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10) // 스프링 시큐리티보다 먼저
class RateLimitFilter(
    private val limiter: FixedWindowLimiter,
    @Value("\${dq.rate-limit.enabled:true}") private val enabled: Boolean,
) : OncePerRequestFilter() {

    private class Rule(val name: String, val pattern: String, val limit: Int, val windowSeconds: Long)

    private val log = LoggerFactory.getLogger(javaClass)
    private val matcher = AntPathMatcher()
    private val rules = listOf(
        Rule("login", "/api/v1/auth/login", 120, 60),
        Rule("login", "/api/v1/auth/oauth/**", 120, 60),
        Rule("refresh", "/api/v1/auth/refresh", 300, 60),
        // 가입은 닉네임 중복 등으로 실패한 요청도 세므로, 한 강의실(같은 공인 IP)에서 수십 명이 동시에 가입해도 닿지 않게 넉넉히 둔다
        Rule("signup", "/api/v1/auth/signup", 300, 600),
        Rule("password-reset", "/api/v1/auth/password-reset/**", 120, 600),
        Rule("upload", "/api/v1/uploads", 120, 60),
        // 신고마다 운영자에게 메일이 나가므로 쏟아붓지 못하게 한다
        Rule("report", "/api/v1/reports", 60, 600),
    )

    override fun shouldNotFilter(request: HttpServletRequest): Boolean = !enabled || request.method != "POST"

    override fun doFilterInternal(request: HttpServletRequest, response: HttpServletResponse, chain: FilterChain) {
        val path = request.requestURI.removePrefix(request.contextPath)
        val rule = rules.firstOrNull { matcher.match(it.pattern, path) }
        val retryAfter = rule?.let { limiter.tryAcquire("ip:${it.name}:${request.remoteAddr}", it.limit, it.windowSeconds) }
        if (retryAfter == null) {
            chain.doFilter(request, response)
            return
        }
        log.warn("요청 횟수 제한: rule={} ip={}", rule.name, request.remoteAddr)
        write(response, retryAfter)
    }

    companion object {
        fun write(response: HttpServletResponse, retryAfterSeconds: Long) {
            response.setHeader("Retry-After", retryAfterSeconds.toString())
            ErrorJson.write(response, ErrorCode.TOO_MANY_REQUESTS)
        }
    }
}
