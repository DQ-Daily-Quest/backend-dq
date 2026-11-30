package com.dq.backend.global.config

import org.springframework.boot.EnvironmentPostProcessor
import org.springframework.boot.SpringApplication
import org.springframework.core.env.ConfigurableEnvironment

/**
 * prod 프로필 기동 시 필수 환경변수를 검사한다.
 * 빈이 하나라도 만들어지기 전(환경 준비 직후)에 돌아서, 빠진 값이 있으면 어떤 변수가 없는지 한 줄로 알려주고 종료한다.
 * 등록: META-INF/spring.factories
 */
class ProdConfigGuard : EnvironmentPostProcessor {

    companion object {
        private val REQUIRED = listOf("DB_URL", "DB_USERNAME", "DB_PASSWORD", "JWT_SECRET", "UPLOAD_BASE_URL")
        private const val LOCAL_DEFAULT_SECRET = "dq-local-dev-secret-key-change-me-at-least-32-bytes"
    }

    override fun postProcessEnvironment(env: ConfigurableEnvironment, application: SpringApplication) {
        if (!env.activeProfiles.contains("prod")) return

        val missing = REQUIRED.filter { env.getProperty(it).isNullOrBlank() }.toMutableList()
        if (env.getProperty("UPLOAD_TYPE", "local") == "s3" && env.getProperty("S3_BUCKET").isNullOrBlank()) missing += "S3_BUCKET"
        // 값이 빠지면 기본값 local 로 떠서 업로드가 컨테이너 디스크에 쌓인다(주소는 S3 인데 파일이 없고, 배포하면 사라진다).
        check(env.getProperty("UPLOAD_TYPE", "").trim() == "s3") { "prod 프로필에서는 UPLOAD_TYPE=s3 이어야 합니다 (deploy/.env.example 참고)" }
        check(missing.isEmpty()) { "prod 프로필 필수 환경변수가 없습니다: ${missing.joinToString()} (deploy/.env.example 참고)" }

        val secret = env.getProperty("JWT_SECRET")!!
        check(secret.toByteArray().size >= 32) { "JWT_SECRET 은 32바이트 이상이어야 합니다. 생성: openssl rand -base64 48" }
        check(secret != LOCAL_DEFAULT_SECRET) { "JWT_SECRET 에 로컬 기본값을 쓸 수 없습니다." }
    }
}
