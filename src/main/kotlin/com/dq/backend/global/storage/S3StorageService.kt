package com.dq.backend.global.storage

import java.io.InputStream
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.stereotype.Service
import software.amazon.awssdk.core.sync.RequestBody
import software.amazon.awssdk.regions.Region
import software.amazon.awssdk.services.s3.S3Client
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest
import software.amazon.awssdk.services.s3.model.PutObjectRequest

/**
 * S3 저장 (dq.upload.type=s3). 자격 증명은 SDK 기본 체인(EC2 인스턴스 역할 → 환경변수 → ~/.aws) 을 쓴다.
 * 공개 URL 은 dq.upload.base-url + key. 버킷은 해당 접두사에 공개 읽기 정책을 두거나 CloudFront 를 앞에 둔다.
 */
@Service
@ConditionalOnProperty(prefix = "dq.upload", name = ["type"], havingValue = "s3")
class S3StorageService(private val props: UploadProperties, private val s3: S3Client) : StorageService {

    init {
        require(props.s3.bucket.isNotBlank()) { "dq.upload.s3.bucket (S3_BUCKET) 이 비어 있습니다." }
    }

    override fun store(key: String, bytes: ByteArray, contentType: String): String =
        put(key, contentType, RequestBody.fromBytes(bytes))

    override fun store(key: String, input: InputStream, size: Long, contentType: String): String =
        put(key, contentType, RequestBody.fromInputStream(input, size))

    private fun put(key: String, contentType: String, body: RequestBody): String {
        val objectKey = objectKey(key)
        val request = PutObjectRequest.builder()
            .bucket(props.s3.bucket)
            .key(objectKey)
            .contentType(contentType)
            .cacheControl("public, max-age=31536000, immutable")
            .build()
        s3.putObject(request, body)
        return "${props.baseUrl.trimEnd('/')}/$objectKey"
    }

    override fun keyOf(url: String): String? {
        val objectKey = keyUnder(props.baseUrl, url) ?: return null
        val prefix = props.s3.prefix.trim('/')
        return when {
            prefix.isEmpty() -> objectKey
            objectKey.startsWith("$prefix/") -> objectKey.removePrefix("$prefix/")
            else -> null
        }
    }

    override fun delete(key: String) {
        s3.deleteObject(DeleteObjectRequest.builder().bucket(props.s3.bucket).key(objectKey(key)).build())
    }

    private fun objectKey(key: String): String {
        val prefix = props.s3.prefix.trim('/')
        return if (prefix.isEmpty()) key else "$prefix/$key"
    }
}

@Configuration
@ConditionalOnProperty(prefix = "dq.upload", name = ["type"], havingValue = "s3")
class S3ClientConfig {
    @Bean
    fun s3Client(props: UploadProperties): S3Client =
        S3Client.builder().region(Region.of(props.s3.region)).build()
}
