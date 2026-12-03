package com.dq.backend.domain.auth.service

import com.dq.backend.global.i18n.Lang
import com.dq.backend.domain.auth.entity.PasswordResetCode
import com.dq.backend.domain.auth.repository.PasswordResetCodeRepository
import com.dq.backend.domain.user.entity.User
import com.dq.backend.domain.user.support.AccountRules
import com.dq.backend.domain.user.repository.UserRepository
import com.dq.backend.global.error.BusinessException
import com.dq.backend.global.error.ErrorCode
import com.dq.backend.global.mail.EmailSender
import com.dq.backend.global.ratelimit.FixedWindowLimiter
import com.dq.backend.global.ratelimit.LoginAttemptGuard
import org.slf4j.LoggerFactory
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionSynchronization
import org.springframework.transaction.support.TransactionSynchronizationManager
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.Instant

/**
 * 이메일 인증 코드로 비밀번호 재설정 (api.md 2.6 ~ 2.8).
 * - 가입 여부를 드러내지 않는다: 요청은 항상 같은 응답, 검증 실패는 이유와 상관없이 INVALID_RESET_CODE 하나.
 * - 코드는 6자리 숫자, 10분 유효, 5번 틀리면 폐기. DB 에는 해시만 저장.
 * - 소셜 전용 계정(비밀번호 없음)과 탈퇴 계정에는 보내지 않는다.
 */
@Service
class PasswordResetService(
    private val userRepository: UserRepository,
    private val codeRepository: PasswordResetCodeRepository,
    private val passwordEncoder: PasswordEncoder,
    private val refreshTokenService: RefreshTokenService,
    private val emailSender: EmailSender,
    private val limiter: FixedWindowLimiter,
    private val loginAttemptGuard: LoginAttemptGuard,
) {
    private val log = LoggerFactory.getLogger(javaClass)
    private val random = SecureRandom()

    companion object {
        const val CODE_TTL_SECONDS = 600L
        const val RESEND_COOLDOWN_SECONDS = 60L
        const val MAX_ATTEMPTS = 5

        /** 5번 틀려 잠긴 뒤 새 코드를 받을 수 있을 때까지의 시간(코드 발송 시각 기준). 추측을 하루 수백 번 이하로 묶는다. */
        const val LOCKOUT_SECONDS = 900L

        /** 계정별 시간당 한도. 새 코드를 받아도 초기화되지 않는다 (4번 틀리고 새 코드를 받는 식으로 잠금을 피하지 못하게). */
        const val MAX_CODES_PER_HOUR = 5
        const val MAX_WRONG_PER_HOUR = 10
        private const val BUDGET_WINDOW_SECONDS = 3600L
    }

    @Transactional
    fun request(email: String) {
        if (!emailSender.available) throw BusinessException(ErrorCode.MAIL_UNAVAILABLE)
        val user = findResettableUser(email) ?: return
        userRepository.findByIdForUpdate(user.id) // 같은 계정의 동시 요청 직렬화
        val now = Instant.now()
        val existing = codeRepository.findByUserId(user.id)
        // 잠긴 코드(5번 틀림)는 지우지 않고 남겨 둔다. 지우면 재요청 제한까지 사라져 코드를 무한히 추측할 수 있다.
        val wait = if (existing != null && existing.attempts >= MAX_ATTEMPTS) LOCKOUT_SECONDS else RESEND_COOLDOWN_SECONDS
        if (existing != null && existing.sentAt.plusSeconds(wait).isAfter(now)) {
            log.debug("비밀번호 재설정 코드 재요청 무시 (대기 {}초) userId={}", wait, user.id)
            return
        }
        if (limiter.tryAcquire("reset-code:${user.id}", MAX_CODES_PER_HOUR, BUDGET_WINDOW_SECONDS) != null) {
            log.warn("비밀번호 재설정 코드 요청 한도 초과 userId={}", user.id)
            return
        }
        val code = "%06d".format(random.nextInt(1_000_000))
        val hash = hash(user.id, code)
        if (existing != null) existing.renew(hash, now, CODE_TTL_SECONDS)
        else codeRepository.save(PasswordResetCode(user.id, hash, now.plusSeconds(CODE_TTL_SECONDS), now))
        // 요청 언어(Accept-Language) 또는 저장된 앱 언어가 영어면 영어 메일
        val english = Lang.isEnglish() || user.language == "en"
        val subject = if (english) "[Daily Quest] Your password reset code" else "[Daily Quest] 비밀번호 재설정 인증 코드"
        val body = if (english) mailBodyEn(user.nickname, code) else mailBody(user.nickname, code)
        afterCommit { emailSender.send(email, subject, body) }
    }

    /** 코드만 확인한다 (새 비밀번호 입력 화면으로 넘어가기 전). 코드는 소모하지 않고, 틀리면 횟수가 오른다. */
    @Transactional(noRollbackFor = [BusinessException::class])
    fun verify(email: String, code: String) {
        check(email, code)
    }

    @Transactional(noRollbackFor = [BusinessException::class])
    fun confirm(email: String, code: String, newPassword: String) {
        AccountRules.requireNewPassword(newPassword) // 코드 확인보다 먼저: 형식 오류로 시도 횟수를 쓰지 않게
        val (user, resetCode) = check(email, code)
        user.passwordHash = requireNotNull(passwordEncoder.encode(newPassword))
        codeRepository.delete(resetCode)
        refreshTokenService.revokeAll(user.id) // 모든 기기 로그아웃
        user.fcmToken = null // 로그아웃된 기기로 푸시가 가지 않게
        user.email?.let(loginAttemptGuard::recordSuccess) // 비밀번호를 잊어 로그인이 잠긴 사람이 재설정 직후 바로 로그인할 수 있게
    }

    /** 실패 사유를 구분하지 않는다. 틀린 횟수는 예외가 나가도 커밋된다 (noRollbackFor). */
    private fun check(email: String, code: String): Pair<User, PasswordResetCode> {
        val found = findResettableUser(email) ?: throw BusinessException(ErrorCode.INVALID_RESET_CODE)
        val user = userRepository.findByIdForUpdate(found.id) ?: throw BusinessException(ErrorCode.INVALID_RESET_CODE)
        val resetCode = codeRepository.findByUserId(user.id) ?: throw BusinessException(ErrorCode.INVALID_RESET_CODE)
        // 만료됐거나 잠긴 코드는 맞아도 통하지 않는다. 행은 남겨 재요청 대기 시간을 유지한다(다음 요청 때 새 코드로 덮어쓴다).
        if (resetCode.attempts >= MAX_ATTEMPTS || resetCode.expiresAt.isBefore(Instant.now())) {
            throw BusinessException(ErrorCode.INVALID_RESET_CODE)
        }
        val wrongKey = "reset-wrong:${user.id}"
        if (limiter.retryAfter(wrongKey, MAX_WRONG_PER_HOUR, BUDGET_WINDOW_SECONDS) != null) {
            throw BusinessException(ErrorCode.INVALID_RESET_CODE) // 시간당 틀린 횟수 초과: 맞는 코드도 받지 않는다
        }
        if (!MessageDigest.isEqual(resetCode.codeHash.toByteArray(), hash(user.id, code).toByteArray())) {
            limiter.tryAcquire(wrongKey, MAX_WRONG_PER_HOUR, BUDGET_WINDOW_SECONDS)
            resetCode.attempts++
            throw BusinessException(ErrorCode.INVALID_RESET_CODE)
        }
        return user to resetCode
    }

    private fun findResettableUser(email: String): User? =
        userRepository.findByEmail(AccountRules.normalizeEmail(email))?.takeIf { !it.isDeleted && it.hasPassword }

    private fun hash(userId: Long, code: String): String =
        MessageDigest.getInstance("SHA-256").digest("$userId:$code".toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    private fun mailBody(nickname: String, code: String) = """
        |$nickname 님, 안녕하세요.
        |
        |Daily Quest 비밀번호 재설정 인증 코드입니다.
        |
        |    $code
        |
        |앱의 인증 코드 입력 칸에 위 6자리 숫자를 입력해 주세요.
        |코드는 10분 동안만 쓸 수 있습니다.
        |
        |직접 요청하지 않았다면 이 메일을 무시하셔도 됩니다. 비밀번호는 바뀌지 않습니다.
        |
        |Daily Quest 팀 드림
    """.trimMargin()

    private fun mailBodyEn(nickname: String, code: String) = """
        |Hi $nickname,
        |
        |Here is your Daily Quest password reset code.
        |
        |    $code
        |
        |Enter this 6-digit code in the app.
        |The code expires in 10 minutes.
        |
        |If you did not request this, you can ignore this email. Your password will not change.
        |
        |The Daily Quest team
    """.trimMargin()

    private fun afterCommit(action: () -> Unit) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(object : TransactionSynchronization {
                override fun afterCommit() = action()
            })
        } else {
            action()
        }
    }
}
