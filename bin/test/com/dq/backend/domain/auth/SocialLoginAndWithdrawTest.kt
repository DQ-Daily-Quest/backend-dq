package com.dq.backend.domain.auth

import com.dq.backend.support.FakeOAuthVerifierConfig
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.context.annotation.Import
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
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

@SpringBootTest
@AutoConfigureMockMvc
@Import(FakeOAuthVerifierConfig::class)
class SocialLoginAndWithdrawTest {

    @Autowired lateinit var mockMvc: MockMvc
    @Autowired lateinit var objectMapper: ObjectMapper

    companion object { private val seq = AtomicInteger() }
    private val json = MediaType.APPLICATION_JSON
    private fun parse(b: String): JsonNode = objectMapper.readTree(b)

    private fun oauth(provider: String, token: String) =
        mockMvc.post("/api/v1/auth/oauth/$provider") { contentType = json; content = """{"idToken":"$token"}""" }

    private fun emailUser(prefix: String): Pair<String, String> {
        val n = seq.incrementAndGet(); val email = "$prefix$n@social.test"
        mockMvc.post("/api/v1/auth/signup") { contentType = json; content = """{"email":"$email","password":"P@ssw0rd!","nickname":"o$prefix$n"}""" }.andExpect { status { isCreated() } }
        val tok = parse(mockMvc.post("/api/v1/auth/login") { contentType = json; content = """{"email":"$email","password":"P@ssw0rd!"}""" }.andReturn().response.contentAsString).get("accessToken").asString()
        return email to tok
    }

    private fun me(token: String): JsonNode = parse(mockMvc.get("/api/v1/users/me") { header("Authorization", "Bearer $token") }.andReturn().response.contentAsString)

    @Test
    fun `구글 로그인은 처음엔 계정을 만들고 다음부터는 같은 계정으로 로그인한다`() {
        val n = seq.incrementAndGet()
        val first = parse(
            oauth("google", "fake:google:gsub$n:정원구글:g$n@gmail.com").andExpect {
                status { isOk() }
                jsonPath("$.isNewUser") { value(true) }
                jsonPath("$.accessToken") { exists() }
                jsonPath("$.user.nickname") { value("정원구글") }
            }.andReturn().response.contentAsString,
        )
        val second = parse(
            oauth("google", "fake:google:gsub$n:정원구글:g$n@gmail.com").andExpect { status { isOk() }; jsonPath("$.isNewUser") { value(false) } }
                .andReturn().response.contentAsString,
        )
        assertEquals(first.get("user").get("userId").asLong(), second.get("user").get("userId").asLong())
        val me = me(second.get("accessToken").asString())
        assertEquals("g$n@gmail.com", me.get("email").asString())
        assertEquals(false, me.get("hasPassword").asBoolean())
        // 소셜 전용 계정: 이메일 로그인 불가, 비밀번호 변경 불가
        mockMvc.post("/api/v1/auth/login") { contentType = json; content = """{"email":"g$n@gmail.com","password":"anything"}""" }
            .andExpect { status { isUnauthorized() } }
        mockMvc.patch("/api/v1/users/me/password") {
            header("Authorization", "Bearer ${second.get("accessToken").asString()}"); contentType = json
            content = """{"currentPassword":"x","newPassword":"N3wP@ss!!"}"""
        }.andExpect { status { isConflict() }; jsonPath("$.code") { value("NO_PASSWORD_SET") } }
    }

    @Test
    fun `카카오는 이메일 없이 가입되고 닉네임이 겹치면 접미사가 붙으며 기존 이메일 계정과 병합하지 않는다`() {
        val n = seq.incrementAndGet()
        val (email, _) = emailUser("dup")
        // 같은 이메일을 가진 구글 계정 → 별도 계정, 이메일은 비움
        val g = parse(oauth("google", "fake:google:gsub-dup$n:겹침닉:$email").andExpect { status { isOk() } }.andReturn().response.contentAsString)
        assertTrue(me(g.get("accessToken").asString()).get("email").isNull)
        // 카카오: 이메일 없음, 닉네임 겹치면 숫자 접미사
        val k = parse(oauth("kakao", "fake:kakao:ksub$n:겹침닉:-").andExpect { status { isOk() }; jsonPath("$.isNewUser") { value(true) } }.andReturn().response.contentAsString)
        val kn = k.get("user").get("nickname").asString()
        assertNotEquals("겹침닉", kn)
        assertTrue(kn.startsWith("겹침닉"))
        assertTrue(me(k.get("accessToken").asString()).get("email").isNull)
    }

    @Test
    fun `잘못된 토큰은 401, 지원하지 않는 provider 는 400`() {
        oauth("google", "not-a-token").andExpect { status { isUnauthorized() }; jsonPath("$.code") { value("INVALID_OAUTH_TOKEN") } }
        oauth("google", "fake:kakao:x:y:-").andExpect { status { isUnauthorized() } } // provider 불일치
        oauth("apple", "fake:apple:x:y:-").andExpect { status { isBadRequest() }; jsonPath("$.code") { value("VALIDATION_ERROR") } }
    }

    @Test
    fun `회원 탈퇴는 방장이면 거부되고 위임 후에는 익명화되어 로그인이 막힌다`() {
        val (email, owner) = emailUser("wd")
        val (_, member) = emailUser("wm")
        val roomId = parse(mockMvc.post("/api/v1/rooms") { header("Authorization", "Bearer $owner"); contentType = json; content = """{"name":"Bye","isPublic":true}""" }.andReturn().response.contentAsString).get("roomId").asLong()
        mockMvc.post("/api/v1/rooms/$roomId/join") { header("Authorization", "Bearer $member") }.andExpect { status { isOk() } }
        val memberId = me(member).get("userId").asLong()

        // 비밀번호 틀림 401, 방장 409
        mockMvc.delete("/api/v1/users/me") { header("Authorization", "Bearer $owner"); contentType = json; content = """{"password":"wrong"}""" }
            .andExpect { status { isUnauthorized() } }
        mockMvc.delete("/api/v1/users/me") { header("Authorization", "Bearer $owner"); contentType = json; content = """{"password":"P@ssw0rd!"}""" }
            .andExpect { status { isConflict() }; jsonPath("$.code") { value("OWNER_MUST_TRANSFER") } }

        mockMvc.post("/api/v1/rooms/$roomId/transfer-owner") { header("Authorization", "Bearer $owner"); contentType = json; content = """{"userId":$memberId}""" }
            .andExpect { status { isOk() } }
        mockMvc.delete("/api/v1/users/me") { header("Authorization", "Bearer $owner"); contentType = json; content = """{"password":"P@ssw0rd!"}""" }
            .andExpect { status { isNoContent() } }

        // 로그인 불가, 멤버 목록에서 빠짐, 남은 멤버의 룸은 유지
        mockMvc.post("/api/v1/auth/login") { contentType = json; content = """{"email":"$email","password":"P@ssw0rd!"}""" }.andExpect { status { isUnauthorized() } }
        mockMvc.get("/api/v1/rooms/$roomId/members") { header("Authorization", "Bearer $member") }
            .andExpect { status { isOk() }; jsonPath("$.length()") { value(1) } }
        // 탈퇴한 사용자의 공개 프로필은 404
        // 탈퇴 후에는 아직 만료되지 않은 access 토큰도 401 — 앱이 로그인 화면으로 보내도록
        mockMvc.get("/api/v1/users/me") { header("Authorization", "Bearer $owner") }.andExpect { status { isUnauthorized() } }
    }

    @Test
    fun `소셜 전용 계정은 비밀번호 없이 탈퇴할 수 있다`() {
        val n = seq.incrementAndGet()
        val first = parse(oauth("kakao", "fake:kakao:kbye$n:바이:-").andReturn().response.contentAsString)
        val tok = first.get("accessToken").asString()
        mockMvc.delete("/api/v1/users/me") { header("Authorization", "Bearer $tok") }.andExpect { status { isNoContent() } }
        mockMvc.get("/api/v1/users/me") { header("Authorization", "Bearer $tok") }.andExpect { status { isUnauthorized() } }
        // 탈퇴 후 같은 카카오 계정으로 다시 로그인하면 새 계정이 만들어진다 (이전 기록은 익명화 보존)
        val again = parse(oauth("kakao", "fake:kakao:kbye$n:바이:-").andExpect { status { isOk() }; jsonPath("$.isNewUser") { value(true) } }.andReturn().response.contentAsString)
        assertNotEquals(first.get("user").get("userId").asLong(), again.get("user").get("userId").asLong())
    }
}
