package com.dq.backend.global.error

import jakarta.servlet.http.HttpServletResponse
import java.time.Instant

/**
 * 컨트롤러에 도달하기 전(필터, 시큐리티)에 내보내는 에러 본문. GlobalExceptionHandler 가 쓰는 ErrorResponse 와
 * 같은 모양(code, message, timestamp)이어야 앱이 한 가지 모델로 읽을 수 있다 (api.md 1.3).
 */
object ErrorJson {
    fun write(response: HttpServletResponse, code: ErrorCode, message: String = code.message) {
        response.status = code.status.value()
        response.contentType = "application/json;charset=UTF-8"
        response.writer.write("""{"code":"${code.name}","message":"${escape(message)}","timestamp":"${Instant.now()}"}""")
    }

    private fun escape(s: String) = s.replace("\\", "\\\\").replace("\"", "\\\"")
}
