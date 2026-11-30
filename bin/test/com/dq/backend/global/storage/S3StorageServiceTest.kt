package com.dq.backend.global.storage

import software.amazon.awssdk.core.sync.RequestBody
import software.amazon.awssdk.services.s3.S3Client
import software.amazon.awssdk.services.s3.model.PutObjectRequest
import software.amazon.awssdk.services.s3.model.PutObjectResponse
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class S3StorageServiceTest {

    private class RecordingS3 : S3Client {
        var lastRequest: PutObjectRequest? = null
        var lastBody: ByteArray? = null
        override fun putObject(request: PutObjectRequest, body: RequestBody): PutObjectResponse {
            lastRequest = request
            lastBody = body.contentStreamProvider().newStream().readAllBytes()
            return PutObjectResponse.builder().build()
        }
        override fun serviceName() = "s3"
        override fun close() {}
    }

    private fun props(prefix: String = "", bucket: String = "dq-bucket") = UploadProperties(
        type = "s3",
        dir = "./ignored",
        baseUrl = "https://cdn.example.com/",
        s3 = UploadProperties.S3(bucket = bucket, region = "ap-northeast-2", prefix = prefix),
    )

    @Test
    fun `버킷에 올리고 base-url 기준 공개 URL 을 돌려준다`() {
        val s3 = RecordingS3()
        val service = S3StorageService(props(), s3)

        val url = service.store("proofs/2026/11/17/a.jpg", byteArrayOf(1, 2, 3), "image/jpeg")

        assertEquals("https://cdn.example.com/proofs/2026/11/17/a.jpg", url)
        assertEquals("dq-bucket", s3.lastRequest!!.bucket())
        assertEquals("proofs/2026/11/17/a.jpg", s3.lastRequest!!.key())
        assertEquals("image/jpeg", s3.lastRequest!!.contentType())
        assertEquals(listOf<Byte>(1, 2, 3), s3.lastBody!!.toList())
    }

    @Test
    fun `prefix 가 있으면 키 앞에 붙는다`() {
        val s3 = RecordingS3()
        val url = S3StorageService(props(prefix = "/uploads/"), s3).store("rooms/x.png", byteArrayOf(), "image/png")

        assertEquals("uploads/rooms/x.png", s3.lastRequest!!.key())
        assertEquals("https://cdn.example.com/uploads/rooms/x.png", url)
    }

    @Test
    fun `버킷 이름이 비어 있으면 기동 시점에 실패한다`() {
        assertFailsWith<IllegalArgumentException> { S3StorageService(props(bucket = " "), RecordingS3()) }
    }
}
