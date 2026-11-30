package com.dq.backend.global.storage

import org.springframework.boot.context.properties.ConfigurationProperties

@ConfigurationProperties(prefix = "dq.upload")
data class UploadProperties(
    /** 저장소 종류: local(서버 디스크) | s3 */
    val type: String = "local",
    /** 로컬 저장 디렉터리 */
    val dir: String,
    /** 저장된 파일이 서빙되는 기본 URL (local: http://host/files, s3: 버킷 공개 URL 또는 CloudFront) */
    val baseUrl: String,
    val s3: S3 = S3(),
) {
    data class S3(
        val bucket: String = "",
        val region: String = "ap-northeast-2",
        /** 버킷 안에서 모든 키 앞에 붙일 접두사 (예: uploads). 비우면 루트 */
        val prefix: String = "",
    )
}
