package com.dq.backend.domain.auth

import com.dq.backend.domain.auth.repository.PasswordResetCodeRepository
import com.dq.backend.domain.user.entity.User
import com.dq.backend.domain.user.repository.UserRepository
import com.dq.backend.global.mail.EmailSender
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Import
import org.springframework.context.annotation.Primary
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.post
import tools.jackson.databind.ObjectMapper
import java.time.Instant
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** 이메일 인증 코드로 비밀번호 재설정 (api.md 2.6 ~ 2.8) */
@SpringBootTest
@AutoConfigureMockMvc
@Import(PasswordResetTest.MailConfig::class)
class PasswordResetTest {

    class CapturingEmailSender : EmailSender {
        data class Mail(val to: String, val subject: String, val text: String)
        val sent = CopyOnWriteArrayList<Mail>()
        override val available = true
        override fun send(to: String, subject: String, text: String) { sent += Mail(to, subject, text) }
        fun codeFor(email: String): String? =
            sent.lastOrNull { it.to == email }?.let { Regex("\\b\\d{6}\\b").find(it.text)?.value }
        fun countFor(email: String) = sent.count { it.to == email }
    }

    @TestConfiguration
    class MailConfig {
        @Bean @Primary
        fun capturingEmailSender() = CapturingEmailSender()
    }

    @Autowired lateinit var mockMvc: MockMvc
    @Autowired lateinit var objectMapper: ObjectMapper
    @Autowired lateinit var mail: CapturingEmailSender
    @Autowired lateinit var userRepository: UserRepository
    @Autowired lateinit var codeRepository: PasswordResetCodeRepository

    companion object { private val seq = AtomicInteger() }
    private val json = MediaType.APPLICATION_JSON
    private val base = "/api/v1/auth"

    private fun newAccount(): String {
        val n = seq.incrementAndGet(); val email = "pr$n@reset.test"
        mockMvc.post("$base/signup") { contentType = json; content = """{"email":"$email","password":"P@ssw0rd!","nickname":"pr$n"}""" }
            .andExpect { status { isCreated() } }
        return email
    }

    private fun login(email: String, password: String) =
        mockMvc.post("$base/login") { contentType = json; content = """{"email":"$email","password":"$password"}""" }
    private fun request(email: String) =
        mockMvc.post("$base/password-reset/request") { contentType = json; content = """{"email":"$email"}""" }
    private fun verify(email: String, code: String) =
        mockMvc.post("$base/password-reset/verify") { contentType = json; content = """{"email":"$email","code":"$code"}""" }
    private fun confirm(email: String, code: String, pw: String = "N3wP@ssword") =
        mockMvc.post("$base/password-reset/confirm") { contentType = json; content = """{"email":"$email","code":"$code","newPassword":"$pw"}""" }
    private fun wrong(code: String) = if (code == "000000") "000001" else "000000"
    private fun userId(email: String) = userRepository.findByEmail(email)!!.id

    @Test
    fun `코드를 메일로 받아 비밀번호를 바꾸면 새 비밀번호로만 로그인되고 기존 로그인은 풀린다`() {
        val email = newAccount()
        val oldRefresh = objectMapper.readTree(login(email, "P@ssw0rd!").andReturn().response.contentAsString).get("refreshToken").asString()

        request(email).andExpect { status { isNoContent() } }
        val code = assertNotNull(mail.codeFor(email))
        assertTrue(mail.sent.last { it.to == email }.subject.contains("비밀번호 재설정"))
        // DB 에는 코드 원문이 없다
        assertTrue(codeRepository.findByUserId(userId(email))!!.codeHash.length == 64)

        verify(email, wrong(code)).andExpect { status { isBadRequest() }; jsonPath("$.code") { value("INVALID_RESET_CODE") } }
        verify(email, code).andExpect { status { isNoContent() } } // 확인은 코드를 소모하지 않는다
        confirm(email, code, "short").andExpect { status { isBadRequest() }; jsonPath("$.code") { value("VALIDATION_ERROR") } }
        confirm(email, code).andExpect { status { isNoContent() } }

        login(email, "P@ssw0rd!").andExpect { status { isUnauthorized() } }
        login(email, "N3wP@ssword").andExpect { status { isOk() } }
        mockMvc.post("$base/refresh") { contentType = json; content = """{"refreshToken":"$oldRefresh"}""" }
            .andExpect { status { isUnauthorized() } }
        // 한 번 쓴 코드는 다시 못 쓴다
        confirm(email, code, "An0therP@ss").andExpect { status { isBadRequest() }; jsonPath("$.code") { value("INVALID_RESET_CODE") } }
        login(email, "N3wP@ssword").andExpect { status { isOk() } }
    }

    @Test
    fun `가입되지 않은 이메일과 소셜 전용 계정에도 같은 응답을 주지만 메일은 보내지 않는다`() {
        request("nobody@reset.test").andExpect { status { isNoContent() } }
        assertEquals(0, mail.countFor("nobody@reset.test"))
        confirm("nobody@reset.test", "123456").andExpect { status { isBadRequest() }; jsonPath("$.code") { value("INVALID_RESET_CODE") } }

        userRepository.save(User(email = "social@reset.test", passwordHash = null, nickname = "prsocial"))
        request("social@reset.test").andExpect { status { isNoContent() } }
        assertEquals(0, mail.countFor("social@reset.test"))

        request("not-an-email").andExpect { status { isBadRequest() } }
    }

    @Test
    fun `다섯 번 틀리면 코드가 잠겨 맞는 코드도 통하지 않고 15분 동안 새 코드를 받을 수 없다`() {
        val email = newAccount()
        request(email).andExpect { status { isNoContent() } }
        val code = mail.codeFor(email)!!
        repeat(4) { confirm(email, wrong(code)).andExpect { status { isBadRequest() } } }
        assertEquals(4, codeRepository.findByUserId(userId(email))!!.attempts) // 실패해도 횟수는 저장된다
        verify(email, wrong(code)).andExpect { status { isBadRequest() } }
        assertEquals(5, codeRepository.findByUserId(userId(email))!!.attempts)
        confirm(email, code).andExpect { status { isBadRequest() }; jsonPath("$.code") { value("INVALID_RESET_CODE") } }
        assertEquals(5, codeRepository.findByUserId(userId(email))!!.attempts) // 잠긴 뒤에는 횟수가 더 오르지 않는다

        // 잠긴 직후와 1분 뒤의 재요청은 무시된다 (예전에는 바로 새 코드가 나가 무한 추측이 가능했다)
        request(email).andExpect { status { isNoContent() } }
        codeRepository.findByUserId(userId(email))!!.let { it.sentAt = Instant.now().minusSeconds(120); codeRepository.save(it) }
        request(email).andExpect { status { isNoContent() } }
        assertEquals(1, mail.countFor(email))
        confirm(email, code).andExpect { status { isBadRequest() } }

        // 15분이 지나면 새 코드를 받아 정상적으로 바꿀 수 있다
        codeRepository.findByUserId(userId(email))!!.let { it.sentAt = Instant.now().minusSeconds(901); codeRepository.save(it) }
        request(email).andExpect { status { isNoContent() } }
        assertEquals(2, mail.countFor(email))
        confirm(email, mail.codeFor(email)!!).andExpect { status { isNoContent() } }
        login(email, "P@ssw0rd!").andExpect { status { isUnauthorized() } }
    }

    @Test
    fun `1분 안의 재요청은 메일을 다시 보내지 않고 이후 재요청은 새 코드로 바꾼다`() {
        val email = newAccount()
        request(email).andExpect { status { isNoContent() } }
        request(email).andExpect { status { isNoContent() } }
        assertEquals(1, mail.countFor(email))
        val first = mail.codeFor(email)!!
        confirm(email, wrong(first)).andExpect { status { isBadRequest() } }

        codeRepository.findByUserId(userId(email))!!.let { it.sentAt = Instant.now().minusSeconds(61); codeRepository.save(it) }
        request(email).andExpect { status { isNoContent() } }
        assertEquals(2, mail.countFor(email))
        val row = codeRepository.findByUserId(userId(email))!!
        assertEquals(0, row.attempts) // 새 코드는 횟수 초기화
        confirm(email, mail.codeFor(email)!!).andExpect { status { isNoContent() } }
    }

    @Test
    fun `새 코드를 받아도 시간당 틀린 횟수는 초기화되지 않아 잠금을 피해 계속 추측할 수 없다`() {
        val email = newAccount()
        // 4번 틀리고(잠금 직전) 1분 뒤 새 코드를 받는 것을 반복
        repeat(2) {
            request(email).andExpect { status { isNoContent() } }
            val code = mail.codeFor(email)!!
            repeat(4) { verify(email, wrong(code)).andExpect { status { isBadRequest() } } }
            codeRepository.findByUserId(userId(email))!!.let { it.sentAt = Instant.now().minusSeconds(61); codeRepository.save(it) }
        }
        request(email).andExpect { status { isNoContent() } }
        val code = mail.codeFor(email)!!
        repeat(2) { verify(email, wrong(code)).andExpect { status { isBadRequest() } } } // 누적 10번
        assertEquals(2, codeRepository.findByUserId(userId(email))!!.attempts) // 이 코드 자체는 잠기지 않았지만
        confirm(email, code).andExpect { status { isBadRequest() }; jsonPath("$.code") { value("INVALID_RESET_CODE") } } // 시간당 한도로 맞는 코드도 거절
        login(email, "P@ssw0rd!").andExpect { status { isOk() } }
    }

    @Test
    fun `한 계정이 한 시간에 받을 수 있는 코드는 5개까지다`() {
        val email = newAccount()
        repeat(7) {
            request(email).andExpect { status { isNoContent() } }
            codeRepository.findByUserId(userId(email))!!.let { it.sentAt = Instant.now().minusSeconds(61); codeRepository.save(it) }
        }
        assertEquals(5, mail.countFor(email))
    }

    @Test
    fun `만료된 코드는 쓸 수 없다`() {
        val email = newAccount()
        request(email).andExpect { status { isNoContent() } }
        val code = mail.codeFor(email)!!
        codeRepository.findByUserId(userId(email))!!.let { it.expiresAt = Instant.now().minusSeconds(1); codeRepository.save(it) }
        confirm(email, code).andExpect { status { isBadRequest() }; jsonPath("$.code") { value("INVALID_RESET_CODE") } }
        login(email, "P@ssw0rd!").andExpect { status { isOk() } }
    }

    @Test
    fun `영어 요청이면 영어 메일을 보낸다`() {
        val email = newAccount()
        mockMvc.post("$base/password-reset/request") { contentType = json; header("Accept-Language", "en"); content = """{"email":"$email"}""" }
            .andExpect { status { isNoContent() } }
        val m = mail.sent.last { it.to == email }
        assertTrue(m.subject.contains("password reset code"))
        assertTrue(m.text.contains("Enter this 6-digit code"))
        assertNotNull(mail.codeFor(email))
    }
}
