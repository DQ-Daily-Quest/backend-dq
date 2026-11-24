package com.dq.backend.domain.auth

import com.dq.backend.domain.user.repository.UserRepository
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.delete
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.patch
import org.springframework.test.web.servlet.post
import tools.jackson.databind.JsonNode
import tools.jackson.databind.ObjectMapper
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** 이메일 대소문자, 비밀번호 바이트 길이, 예약 닉네임, 공개 경로의 만료 토큰 */
@SpringBootTest
@AutoConfigureMockMvc
class AccountRulesTest {

    @Autowired lateinit var mockMvc: MockMvc
    @Autowired lateinit var objectMapper: ObjectMapper
    @Autowired lateinit var userRepository: UserRepository

    companion object { private val seq = AtomicInteger() }
    private val json = MediaType.APPLICATION_JSON
    private fun parse(b: String): JsonNode = objectMapper.readTree(b)

    private fun signup(email: String, nickname: String, password: String = "P@ssw0rd!") =
        mockMvc.post("/api/v1/auth/signup") { contentType = json; content = objectMapper.writeValueAsString(mapOf("email" to email, "password" to password, "nickname" to nickname)) }

    private fun login(email: String, password: String = "P@ssw0rd!") =
        mockMvc.post("/api/v1/auth/login") { contentType = json; content = objectMapper.writeValueAsString(mapOf("email" to email, "password" to password)) }

    @Test
    fun `이메일은 대소문자와 앞뒤 공백을 구분하지 않는다`() {
        val n = seq.incrementAndGet()
        signup("Mixed.Case$n@Rules.Test", "ru$n").andExpect { status { isCreated() }; jsonPath("$.email") { value("mixed.case$n@rules.test") } }
        signup("mixed.case$n@rules.test", "rv$n").andExpect { status { isConflict() }; jsonPath("$.code") { value("DUPLICATE_EMAIL") } }
        login("mixed.case$n@rules.test").andExpect { status { isOk() } }
        login("  MIXED.CASE$n@RULES.TEST ").andExpect { status { isOk() } }
    }

    @Test
    fun `72바이트를 넘는 비밀번호는 500 이 아니라 400 이다`() {
        val n = seq.incrementAndGet()
        val long = "가".repeat(25) // 25자지만 75바이트
        signup("pw$n@rules.test", "pw$n", long).andExpect { status { isBadRequest() }; jsonPath("$.code") { value("VALIDATION_ERROR") } }
        signup("pw$n@rules.test", "pw$n", "가".repeat(24)).andExpect { status { isCreated() } } // 72바이트는 허용
        login("pw$n@rules.test", "가".repeat(24)).andExpect { status { isOk() } }
        login("pw$n@rules.test", long).andExpect { status { isUnauthorized() }; jsonPath("$.code") { value("INVALID_CREDENTIALS") } }

        val token = parse(login("pw$n@rules.test", "가".repeat(24)).andReturn().response.contentAsString).get("accessToken").asString()
        mockMvc.patch("/api/v1/users/me/password") {
            header("Authorization", "Bearer $token"); contentType = json
            content = objectMapper.writeValueAsString(mapOf("currentPassword" to "가".repeat(24), "newPassword" to long))
        }.andExpect { status { isBadRequest() }; jsonPath("$.code") { value("VALIDATION_ERROR") } }
    }

    @Test
    fun `탈퇴회원 닉네임은 쓸 수 없고 공백뿐인 닉네임도 거절된다`() {
        val n = seq.incrementAndGet()
        signup("nk$n@rules.test", "탈퇴회원$n").andExpect { status { isBadRequest() } }
        signup("nk$n@rules.test", "  ").andExpect { status { isBadRequest() } }
        signup("nk$n@rules.test", " nk$n ").andExpect { status { isCreated() }; jsonPath("$.nickname") { value("nk$n") } }
        val token = parse(login("nk$n@rules.test").andReturn().response.contentAsString).get("accessToken").asString()
        mockMvc.patch("/api/v1/users/me") { header("Authorization", "Bearer $token"); contentType = json; content = """{"nickname":"탈퇴회원999"}""" }
            .andExpect { status { isBadRequest() } }
        mockMvc.patch("/api/v1/users/me") { header("Authorization", "Bearer $token"); contentType = json; content = """{"nickname":"   "}""" }
            .andExpect { status { isBadRequest() } }
    }

    @Test
    fun `누가 탈퇴회원 번호를 먼저 차지하고 있어도 탈퇴는 성공한다`() {
        val n = seq.incrementAndGet()
        signup("wd$n@rules.test", "wd$n").andExpect { status { isCreated() } }
        val me = userRepository.findByEmail("wd$n@rules.test")!!
        // 규칙이 생기기 전에 만들어진 닉네임을 흉내 낸다
        signup("sq$n@rules.test", "sq$n").andExpect { status { isCreated() } }
        userRepository.findByEmail("sq$n@rules.test")!!.let { it.nickname = "탈퇴회원${me.id}"; userRepository.save(it) }

        val token = parse(login("wd$n@rules.test").andReturn().response.contentAsString).get("accessToken").asString()
        mockMvc.delete("/api/v1/users/me") { header("Authorization", "Bearer $token"); contentType = json; content = """{"password":"P@ssw0rd!"}""" }
            .andExpect { status { isNoContent() } }
        val gone = userRepository.findById(me.id).get()
        assertTrue(gone.isDeleted)
        assertTrue(gone.nickname.startsWith("탈퇴회원") && gone.nickname != "탈퇴회원${me.id}")
    }

    @Test
    fun `공개 경로는 만료되거나 잘못된 토큰이 붙어 있어도 동작한다`() {
        val n = seq.incrementAndGet()
        signup("pb$n@rules.test", "pb$n").andExpect { status { isCreated() } }
        val tokens = parse(
            mockMvc.post("/api/v1/auth/login") { header("Authorization", "Bearer not-a-valid-token"); contentType = json; content = """{"email":"pb$n@rules.test","password":"P@ssw0rd!"}""" }
                .andExpect { status { isOk() } }.andReturn().response.contentAsString,
        )
        mockMvc.post("/api/v1/auth/refresh") { header("Authorization", "Bearer not-a-valid-token"); contentType = json; content = """{"refreshToken":"${tokens.get("refreshToken").asString()}"}""" }
            .andExpect { status { isOk() } }
        mockMvc.get("/api/v1/health") { header("Authorization", "Bearer not-a-valid-token") }.andExpect { status { isOk() } }
        // 보호 경로는 그대로 401
        mockMvc.get("/api/v1/users/me") { header("Authorization", "Bearer not-a-valid-token") }.andExpect { status { isUnauthorized() } }
        assertEquals(401, mockMvc.post("/api/v1/auth/logout") { header("Authorization", "Bearer not-a-valid-token") }.andReturn().response.status)
    }
}
