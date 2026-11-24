package com.dq.backend.global

import com.dq.backend.global.error.GlobalExceptionHandler
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.http.MediaType
import org.springframework.orm.ObjectOptimisticLockingFailureException
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.multipart
import org.springframework.test.web.servlet.post
import org.springframework.web.multipart.MaxUploadSizeExceededException
import tools.jackson.databind.ObjectMapper
import kotlin.test.Test
import kotlin.test.assertEquals

/** 클라이언트 실수와 동시 요청 경합이 500(INTERNAL_ERROR)으로 새지 않는지 */
@SpringBootTest
@AutoConfigureMockMvc
class ErrorMappingTest {

    @Autowired lateinit var mockMvc: MockMvc
    @Autowired lateinit var objectMapper: ObjectMapper
    @Autowired lateinit var handler: GlobalExceptionHandler

    private fun token(): String {
        val n = System.nanoTime() % 100000000
        mockMvc.post("/api/v1/auth/signup") { contentType = MediaType.APPLICATION_JSON; content = """{"email":"e$n@err.test","password":"P@ssw0rd!","nickname":"e$n"}""" }
            .andExpect { status { isCreated() } }
        return objectMapper.readTree(
            mockMvc.post("/api/v1/auth/login") { contentType = MediaType.APPLICATION_JSON; content = """{"email":"e$n@err.test","password":"P@ssw0rd!"}""" }
                .andReturn().response.contentAsString,
        ).get("accessToken").asString()
    }

    @Test
    fun `잘못된 메서드는 405, 잘못된 Content-Type 은 415`() {
        mockMvc.get("/api/v1/auth/login").andExpect { status { isMethodNotAllowed() }; jsonPath("$.code") { value("METHOD_NOT_ALLOWED") } }
        mockMvc.post("/api/v1/auth/login") { contentType = MediaType.TEXT_PLAIN; content = "hello" }
            .andExpect { status { isUnsupportedMediaType() }; jsonPath("$.code") { value("UNSUPPORTED_CONTENT_TYPE") } }
    }

    @Test
    fun `파일 없이 업로드하면 400`() {
        val t = token()
        mockMvc.multipart("/api/v1/uploads") { header("Authorization", "Bearer $t") }
            .andExpect { status { isBadRequest() }; jsonPath("$.code") { value("VALIDATION_ERROR") } }
        mockMvc.post("/api/v1/uploads") { header("Authorization", "Bearer $t"); contentType = MediaType.APPLICATION_JSON; content = "{}" }
            .andExpect { status { is4xxClientError() } }
    }

    @Test
    fun `용량 초과는 FILE_TOO_LARGE, 제약 위반과 동시 수정 경합은 409`() {
        assertEquals("FILE_TOO_LARGE", handler.handleTooLarge(MaxUploadSizeExceededException(1)).body!!.code)
        val dup = handler.handleConflict(DataIntegrityViolationException("uk_users_nickname"))
        assertEquals(409, dup.statusCode.value()); assertEquals("CONFLICT", dup.body!!.code)
        assertEquals(409, handler.handleConflict(ObjectOptimisticLockingFailureException("RefreshToken", 1L)).statusCode.value())
    }
}
