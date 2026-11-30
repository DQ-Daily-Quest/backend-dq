package com.dq.backend.global.error

import com.dq.backend.global.ratelimit.TooManyRequestsException
import org.slf4j.LoggerFactory
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.dao.OptimisticLockingFailureException
import org.springframework.http.ResponseEntity
import org.springframework.http.converter.HttpMessageNotReadableException
import org.springframework.security.access.AccessDeniedException
import org.springframework.security.core.AuthenticationException
import org.springframework.web.HttpMediaTypeNotSupportedException
import org.springframework.web.HttpRequestMethodNotSupportedException
import org.springframework.web.bind.MethodArgumentNotValidException
import org.springframework.web.bind.MissingServletRequestParameterException
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice
import org.springframework.web.method.annotation.HandlerMethodValidationException
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException
import org.springframework.web.multipart.MaxUploadSizeExceededException
import org.springframework.web.multipart.MultipartException
import org.springframework.web.multipart.support.MissingServletRequestPartException
import org.springframework.web.servlet.resource.NoResourceFoundException

@RestControllerAdvice
class GlobalExceptionHandler {

    private val log = LoggerFactory.getLogger(javaClass)

    @ExceptionHandler(TooManyRequestsException::class)
    fun handleTooManyRequests(e: TooManyRequestsException): ResponseEntity<ErrorResponse> =
        ResponseEntity.status(e.errorCode.status)
            .header("Retry-After", e.retryAfterSeconds.toString())
            .body(ErrorResponse.of(e.errorCode, e.message))

    @ExceptionHandler(BusinessException::class)
    fun handleBusiness(e: BusinessException): ResponseEntity<ErrorResponse> {
        log.debug("BusinessException: {} - {}", e.errorCode, e.message)
        return ResponseEntity
            .status(e.errorCode.status)
            .body(ErrorResponse.of(e.errorCode, e.message))
    }

    @ExceptionHandler(MethodArgumentNotValidException::class)
    fun handleValidation(e: MethodArgumentNotValidException): ResponseEntity<ErrorResponse> {
        val detail = e.bindingResult.fieldErrors
            .joinToString(", ") { "${it.field}: ${it.defaultMessage}" }
        return badRequest(detail.ifBlank { ErrorCode.VALIDATION_ERROR.message })
    }

    @ExceptionHandler(
        HttpMessageNotReadableException::class,
        MissingServletRequestParameterException::class,
        MethodArgumentTypeMismatchException::class,
        MissingServletRequestPartException::class,
        HandlerMethodValidationException::class,
    )
    fun handleBadRequest(e: Exception): ResponseEntity<ErrorResponse> = badRequest()

    // 아래는 클라이언트 쪽 실수이거나 동시 요청 경합이다. 따로 받지 않으면 맨 아래 Exception 핸들러가 500 으로 내보낸다.

    /** 스프링 한도(50MB)를 넘는 업로드. MultipartException 보다 구체적이라 먼저 잡힌다. */
    @ExceptionHandler(MaxUploadSizeExceededException::class)
    fun handleTooLarge(e: MaxUploadSizeExceededException): ResponseEntity<ErrorResponse> = of(ErrorCode.FILE_TOO_LARGE)

    @ExceptionHandler(MultipartException::class)
    fun handleMultipart(e: MultipartException): ResponseEntity<ErrorResponse> = badRequest()

    @ExceptionHandler(HttpRequestMethodNotSupportedException::class)
    fun handleMethodNotAllowed(e: HttpRequestMethodNotSupportedException): ResponseEntity<ErrorResponse> = of(ErrorCode.METHOD_NOT_ALLOWED)

    @ExceptionHandler(HttpMediaTypeNotSupportedException::class)
    fun handleContentType(e: HttpMediaTypeNotSupportedException): ResponseEntity<ErrorResponse> = of(ErrorCode.UNSUPPORTED_CONTENT_TYPE)

    /**
     * 유니크 제약 위반(같은 닉네임 동시 가입, 리액션 두 번 누르기 등)과 같은 행을 동시에 바꾼 경합.
     * 서비스가 미리 검사하고 구체적인 코드로 답하는 것이 원칙이고, 여기는 그 검사 사이를 뚫고 온 동시 요청만 온다.
     */
    @ExceptionHandler(DataIntegrityViolationException::class, OptimisticLockingFailureException::class)
    fun handleConflict(e: Exception): ResponseEntity<ErrorResponse> {
        log.warn("동시 요청 경합 또는 제약 위반: {}", e.javaClass.simpleName, e)
        return of(ErrorCode.CONFLICT)
    }

    @ExceptionHandler(NoResourceFoundException::class)
    fun handleNoResource(e: NoResourceFoundException): ResponseEntity<ErrorResponse> =
        ResponseEntity.status(ErrorCode.NOT_FOUND.status).body(ErrorResponse.of(ErrorCode.NOT_FOUND))

    @ExceptionHandler(AuthenticationException::class)
    fun handleAuthentication(e: AuthenticationException): ResponseEntity<ErrorResponse> =
        ResponseEntity.status(ErrorCode.UNAUTHORIZED.status).body(ErrorResponse.of(ErrorCode.UNAUTHORIZED))

    @ExceptionHandler(AccessDeniedException::class)
    fun handleAccessDenied(e: AccessDeniedException): ResponseEntity<ErrorResponse> =
        ResponseEntity.status(ErrorCode.FORBIDDEN.status).body(ErrorResponse.of(ErrorCode.FORBIDDEN))

    @ExceptionHandler(Exception::class)
    fun handleUnexpected(e: Exception): ResponseEntity<ErrorResponse> {
        log.error("Unhandled exception", e)
        return ResponseEntity
            .status(ErrorCode.INTERNAL_ERROR.status)
            .body(ErrorResponse.of(ErrorCode.INTERNAL_ERROR))
    }

    private fun of(code: ErrorCode) = ResponseEntity.status(code.status).body(ErrorResponse.of(code))

    private fun badRequest(message: String = ErrorCode.VALIDATION_ERROR.message) =
        ResponseEntity
            .status(ErrorCode.VALIDATION_ERROR.status)
            .body(ErrorResponse.of(ErrorCode.VALIDATION_ERROR, message))
}
