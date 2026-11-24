package com.dq.backend.domain.auth.service

import com.dq.backend.domain.auth.entity.PasswordResetCode
import com.dq.backend.domain.auth.repository.PasswordResetCodeRepository
import com.dq.backend.domain.user.entity.User
import com.dq.backend.domain.user.repository.UserRepository
import com.dq.backend.global.error.BusinessException
import com.dq.backend.global.error.ErrorCode
import com.dq.backend.global.mail.EmailSender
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
) {
    private val log = LoggerFactory.getLogger(javaClass)
    private val random = SecureRandom()

    companion object {
        const val CODE_TTL_SECONDS = 600L
        const val RESEND_COOLDOWN_SECONDS = 60L
        const val MAX_ATTEMPTS = 5
    }

    @Transactional
    fun request(email: String) {
        if (!emailSender.available) throw BusinessException(ErrorCode.MAIL_UNAVAILABLE)
        val user = findResettableUser(email) ?: return
        userRepository.findByIdForUpdate(user.id) // 같은 계정의 동시 요청 직렬화
        val now = Instant.now()
        val existing = codeRepository.findByUserId(user.id)
        if (existing != null && existing.sentAt.plusSeconds(RESEND_COOLDOWN_SECONDS).isAfter(now)) {
            log.debug("비밀번호 재설정 코드 재요청 무시 (쿨다운) userId={}", user.id)
            return
        }
        val code = "%06d".format(random.nextInt(1_000_000))
        val hash = hash(user.id, code)
        if (existing != null) existing.renew(hash, now, CODE_TTL_SECONDS)
        else codeRepository.save(PasswordResetCode(user.id, hash, now.plusSeconds(CODE_TTL_SECONDS), now))
        afterCommit { emailSender.send(email, "[Daily Quest] 비밀번호 재설정 인증 코드", mailBody(user.nickname, code)) }
    }

    /** 코드만 확인한다 (새 비밀번호 입력 화면으로 넘어가기 전). 코드는 소모하지 않고, 틀리면 횟수가 오른다. */
    @Transactional(noRollbackFor = [BusinessException::class])
    fun verify(email: String, code: String) {
        check(email, code)
    }

    @Transactional(noRollbackFor = [BusinessException::class])
    fun confirm(email: String, code: String, newPassword: String) {
        val (user, resetCode) = check(email, code)
        user.passwordHash = requireNotNull(passwordEncoder.encode(newPassword))
        codeRepository.delete(resetCode)
        refreshTokenService.revokeAll(user.id) // 모든 기기 로그아웃
        user.fcmToken = null // 로그아웃된 기기로 푸시가 가지 않게
    }

    /** 실패 사유를 구분하지 않는다. 틀린 횟수는 예외가 나가도 커밋된다 (noRollbackFor). */
    private fun check(email: String, code: String): Pair<User, PasswordResetCode> {
        val found = findResettableUser(email) ?: throw BusinessException(ErrorCode.INVALID_RESET_CODE)
        val user = userRepository.findByIdForUpdate(found.id) ?: throw BusinessException(ErrorCode.INVALID_RESET_CODE)
        val resetCode = codeRepository.findByUserId(user.id) ?: throw BusinessException(ErrorCode.INVALID_RESET_CODE)
        if (resetCode.expiresAt.isBefore(Instant.now())) {
            codeRepository.delete(resetCode)
            throw BusinessException(ErrorCode.INVALID_RESET_CODE)
        }
        if (!MessageDigest.isEqual(resetCode.codeHash.toByteArray(), hash(user.id, code).toByteArray())) {
            resetCode.attempts++
            if (resetCode.attempts >= MAX_ATTEMPTS) codeRepository.delete(resetCode)
            throw BusinessException(ErrorCode.INVALID_RESET_CODE)
        }
        return user to resetCode
    }

    private fun findResettableUser(email: String): User? =
        userRepository.findByEmail(email.trim())?.takeIf { !it.isDeleted && it.hasPassword }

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
