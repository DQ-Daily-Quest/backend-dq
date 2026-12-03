package com.dq.backend.global.config

import com.dq.backend.global.error.ErrorCode
import com.dq.backend.global.error.ErrorJson
import com.dq.backend.global.security.JwtAuthenticationFilter
import com.dq.backend.global.security.JwtProperties
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.http.HttpMethod
import org.springframework.security.config.annotation.web.builders.HttpSecurity
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity
import org.springframework.security.config.http.SessionCreationPolicy
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.security.web.SecurityFilterChain
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter

/**
 * 보안 설정.
 * - 세션 없음(stateless), CSRF 비활성화 (모바일 API)
 * - 공개 경로: 인증 API, 헬스체크, Swagger, 업로드 파일, 안내 페이지
 * - 그 외 경로는 JwtAuthenticationFilter가 넣어준 인증이 있어야 통과
 */
@Configuration
@EnableWebSecurity
@EnableConfigurationProperties(JwtProperties::class)
class SecurityConfig(private val jwtAuthenticationFilter: JwtAuthenticationFilter) {

    companion object {
        val PUBLIC_PATHS = arrayOf(
            "/api/v1/auth/signup",
            "/api/v1/auth/login",
            "/api/v1/auth/refresh",
            "/api/v1/auth/oauth/**",
            "/api/v1/auth/password-reset/**",
            "/api/v1/health",
            "/actuator/health",
            "/swagger-ui.html",
            "/swagger-ui/**",
            "/v3/api-docs/**",
            "/files/**",
            // 안내 페이지 (LegalPageConfig): 로그인 없이 누구나 읽을 수 있어야 한다
            "/privacy",
            "/terms",
            "/account-deletion",
            "/en/privacy",
            "/en/terms",
            "/en/account-deletion",
            "/legal/**",
        )
    }

    @Bean
    fun passwordEncoder(): PasswordEncoder = BCryptPasswordEncoder()

    @Bean
    fun securityFilterChain(http: HttpSecurity): SecurityFilterChain {
        http
            .csrf { it.disable() }
            .formLogin { it.disable() }
            .httpBasic { it.disable() }
            .sessionManagement { it.sessionCreationPolicy(SessionCreationPolicy.STATELESS) }
            .authorizeHttpRequests {
                it.requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                it.requestMatchers(*PUBLIC_PATHS).permitAll()
                it.anyRequest().authenticated()
            }
            .exceptionHandling {
                it.authenticationEntryPoint { _, response, _ -> ErrorJson.write(response, ErrorCode.UNAUTHORIZED) }
                it.accessDeniedHandler { _, response, _ -> ErrorJson.write(response, ErrorCode.FORBIDDEN) }
            }
            .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter::class.java)
        return http.build()
    }
}
