package com.dq.backend.global.config

import org.springframework.context.annotation.Configuration
import org.springframework.web.servlet.config.annotation.ViewControllerRegistry
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer

/**
 * 스토어 등록과 가입 화면에서 링크하는 안내 페이지 (개인정보처리방침, 이용약관, 계정 삭제 안내).
 * 본문은 resources/static/legal 의 정적 HTML 이고, 여기서는 확장자 없는 주소를 붙인다.
 */
@Configuration
class LegalPageConfig : WebMvcConfigurer {

    companion object {
        /** 공개 주소 -> 정적 파일 */
        val PAGES = mapOf(
            "/privacy" to "/legal/privacy.html",
            "/terms" to "/legal/terms.html",
            "/account-deletion" to "/legal/account-deletion.html",
        )
    }

    override fun addViewControllers(registry: ViewControllerRegistry) {
        PAGES.forEach { (path, file) -> registry.addViewController(path).setViewName("forward:$file") }
    }
}
