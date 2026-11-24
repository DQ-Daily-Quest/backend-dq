package com.dq.backend.domain.user.support

import com.dq.backend.global.error.BusinessException
import com.dq.backend.global.error.ErrorCode

/** 이메일·비밀번호·닉네임에 대해 가입, 로그인, 변경, 재설정이 똑같이 적용하는 규칙. */
object AccountRules {

    /** 탈퇴한 계정에 붙이는 닉네임 접두사. 일반 사용자는 쓸 수 없다 (먼저 차지하면 그 번호 사용자의 탈퇴가 막힌다). */
    const val WITHDRAWN_PREFIX = "탈퇴회원"

    /** BCrypt 가 받는 최대 길이. 글자 수가 아니라 UTF-8 바이트다 (한글은 글자당 3바이트). */
    const val PASSWORD_MAX_BYTES = 72

    /** 이메일은 대소문자를 구분하지 않는다. 저장과 조회 모두 이 형태로 한다. */
    fun normalizeEmail(email: String): String = email.trim().lowercase()

    fun passwordFits(password: String): Boolean = password.toByteArray(Charsets.UTF_8).size <= PASSWORD_MAX_BYTES

    /** 새로 정하는 비밀번호 검사. 넘으면 인코더가 예외를 던져 500 이 된다. */
    fun requireNewPassword(password: String) {
        if (!passwordFits(password)) {
            throw BusinessException(ErrorCode.VALIDATION_ERROR, "비밀번호가 너무 깁니다. 영문·숫자는 64자, 한글은 24자까지 쓸 수 있습니다.")
        }
    }

    /** 앞뒤 공백을 떼고 규칙을 확인한 닉네임을 돌려준다. */
    fun nickname(raw: String): String {
        val nickname = raw.trim()
        if (nickname.length < 2) throw BusinessException(ErrorCode.VALIDATION_ERROR, "닉네임은 2~12자여야 합니다.")
        if (nickname.startsWith(WITHDRAWN_PREFIX)) throw BusinessException(ErrorCode.VALIDATION_ERROR, "사용할 수 없는 닉네임입니다.")
        return nickname
    }
}
