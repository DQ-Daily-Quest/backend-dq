package com.dq.backend.global.i18n

import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.context.i18n.LocaleContextHolder
import org.springframework.web.servlet.LocaleResolver
import org.springframework.web.servlet.i18n.AcceptHeaderLocaleResolver
import java.util.Locale

/**
 * 요청 언어. 앱이 보내는 Accept-Language 의 ko·en 만 받고, 그 밖의 값이나 헤더가 없으면 ko 다.
 * 요청 밖(스케줄러·비동기)에서는 항상 ko 로 본다.
 */
object Lang {
    val SUPPORTED: List<Locale> = listOf(Locale.KOREAN, Locale.ENGLISH)

    fun isEnglish(): Boolean = LocaleContextHolder.getLocaleContext()?.locale?.language == Locale.ENGLISH.language

    /** 영어 요청이고 영어 문구가 있으면 영어, 아니면 한국어 */
    fun pick(ko: String, en: String?): String = if (isEnglish() && !en.isNullOrBlank()) en else ko
}

@Configuration
class LocaleConfig {
    @Bean
    fun localeResolver(): LocaleResolver = AcceptHeaderLocaleResolver().apply {
        supportedLocales = Lang.SUPPORTED
        setDefaultLocale(Locale.KOREAN)
    }
}
