package com.dq.backend.global

import com.dq.backend.global.config.LegalPageConfig
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.get
import kotlin.test.Test
import kotlin.test.assertTrue

@SpringBootTest
@AutoConfigureMockMvc
class LegalPagesTest {

    @Autowired
    lateinit var mockMvc: MockMvc

    @Test
    fun `안내 페이지 주소는 로그인 없이 열리고 정적 파일로 넘어간다`() {
        LegalPageConfig.PAGES.forEach { (path, file) ->
            mockMvc.get(path).andExpect {
                status { isOk() }
                forwardedUrl(file)
            }
        }
    }

    @Test
    fun `안내 페이지 본문은 로그인 없이 HTML 로 내려가고 문의처가 들어 있다`() {
        mapOf(
            "/legal/privacy.html" to "개인정보처리방침",
            "/legal/terms.html" to "이용약관",
            "/legal/account-deletion.html" to "계정 삭제 안내",
            "/legal/en/privacy.html" to "Privacy Policy",
            "/legal/en/terms.html" to "Terms of Service",
            "/legal/en/account-deletion.html" to "Account Deletion Guide",
        ).forEach { (file, title) ->
            val result = mockMvc.get(file).andExpect {
                status { isOk() }
                content { contentTypeCompatibleWith("text/html") }
            }.andReturn()
            // 정적 파일은 Content-Type 에 charset 이 없어(본문의 meta charset 으로 읽힌다) 바이트를 직접 UTF-8 로 푼다
            val html = result.response.contentAsByteArray.toString(Charsets.UTF_8)
            assertTrue(title in html, "$file 에 제목이 없다")
            assertTrue("Cauowo365@gmail.com" in html, "$file 에 문의처가 없다")
            // 안드로이드 Chrome 의 자동 어둡게 하기가 겹쳐 글자가 사라지지 않게 하는 선언
            assertTrue("""<meta name="color-scheme" content="light dark">""" in html, "$file 에 color-scheme 선언이 없다")
        }
        mockMvc.get("/legal/legal.css").andExpect { status { isOk() } }
    }

    @Test
    fun `한국어판과 영어판은 서로 링크한다`() {
        listOf("privacy", "terms", "account-deletion").forEach { name ->
            val ko = mockMvc.get("/legal/$name.html").andReturn().response.contentAsByteArray.toString(Charsets.UTF_8)
            val en = mockMvc.get("/legal/en/$name.html").andReturn().response.contentAsByteArray.toString(Charsets.UTF_8)
            assertTrue("href=\"/en/$name\"" in ko, "$name 한국어판에 영어 링크가 없다")
            assertTrue("href=\"/$name\"" in en, "$name 영어판에 한국어 링크가 없다")
        }
    }
}
