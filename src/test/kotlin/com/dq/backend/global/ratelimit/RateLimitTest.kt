package com.dq.backend.global.ratelimit

import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.post
import org.springframework.test.web.servlet.request.RequestPostProcessor
import kotlin.test.Test

/** 요청 횟수 제한을 켠 컨텍스트 (다른 테스트는 꺼 둔다) */
@SpringBootTest(properties = ["dq.rate-limit.enabled=true"])
@AutoConfigureMockMvc
class RateLimitTest {

    @Autowired lateinit var mockMvc: MockMvc
    private val json = MediaType.APPLICATION_JSON
    private fun from(ip: String) = RequestPostProcessor { it.remoteAddr = ip; it }

    private fun signup(email: String, nickname: String, ip: String) =
        mockMvc.post("/api/v1/auth/signup") { with(from(ip)); contentType = json; content = """{"email":"$email","password":"P@ssw0rd!","nickname":"$nickname"}""" }

    private fun login(email: String, password: String, ip: String) =
        mockMvc.post("/api/v1/auth/login") { with(from(ip)); contentType = json; content = """{"email":"$email","password":"$password"}""" }

    @Test
    fun `같은 IP 에서 가입을 60번 넘게 하면 429 이고 다른 IP 와 다른 API 는 영향이 없다`() {
        repeat(60) { signup("not-an-email", "x", "10.0.0.1").andExpect { status { isBadRequest() } } } // 실패한 요청도 센다
        signup("rl1@limit.test", "rl1", "10.0.0.1").andExpect {
            status { isTooManyRequests() }
            jsonPath("$.code") { value("TOO_MANY_REQUESTS") }
            header { exists("Retry-After") }
        }
        signup("rl1@limit.test", "rl1", "10.0.0.2").andExpect { status { isCreated() } }
        login("rl1@limit.test", "P@ssw0rd!", "10.0.0.1").andExpect { status { isOk() } } // 가입 한도는 로그인과 따로 센다
        mockMvc.get("/api/v1/health") { with(from("10.0.0.1")) }.andExpect { status { isOk() } }
    }

    @Test
    fun `한 계정의 비밀번호를 10번 틀리면 IP 를 바꿔도 막히고 다른 계정은 영향이 없다`() {
        signup("victim@limit.test", "victim", "10.1.0.1").andExpect { status { isCreated() } }
        signup("other@limit.test", "other", "10.1.0.1").andExpect { status { isCreated() } }
        repeat(10) { i -> login("victim@limit.test", "wrong-password", "10.1.1.$i").andExpect { status { isUnauthorized() } } }
        login("Victim@Limit.Test", "P@ssw0rd!", "10.1.2.1").andExpect { // 맞는 비밀번호여도, 대소문자를 바꿔도
            status { isTooManyRequests() }
            jsonPath("$.code") { value("TOO_MANY_REQUESTS") }
            header { exists("Retry-After") }
        }
        login("other@limit.test", "P@ssw0rd!", "10.1.2.1").andExpect { status { isOk() } }
        // 가입되지 않은 이메일도 똑같이 막혀 가입 여부가 드러나지 않는다
        repeat(10) { login("nobody@limit.test", "wrong-password", "10.1.3.1").andExpect { status { isUnauthorized() } } }
        login("nobody@limit.test", "wrong-password", "10.1.3.1").andExpect { status { isTooManyRequests() } }
    }

    @Test
    fun `로그인에 성공하면 실패 횟수가 지워진다`() {
        signup("reset@limit.test", "resetnick", "10.2.0.1").andExpect { status { isCreated() } }
        repeat(9) { login("reset@limit.test", "wrong-password", "10.2.0.1").andExpect { status { isUnauthorized() } } }
        login("reset@limit.test", "P@ssw0rd!", "10.2.0.1").andExpect { status { isOk() } }
        repeat(9) { login("reset@limit.test", "wrong-password", "10.2.0.1").andExpect { status { isUnauthorized() } } }
        login("reset@limit.test", "P@ssw0rd!", "10.2.0.1").andExpect { status { isOk() } }
    }
}
