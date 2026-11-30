package com.dq.backend.domain.auth.entity

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table
import java.time.Instant

/** password_reset_codes 테이블. 사용자당 한 행(최근 코드)만 두고, 코드 원문은 저장하지 않는다 (api.md 2.6). */
@Entity
@Table(name = "password_reset_codes")
class PasswordResetCode(
    @Column(name = "user_id", nullable = false, unique = true)
    val userId: Long,

    @Column(name = "code_hash", nullable = false, length = 64)
    var codeHash: String,

    @Column(name = "expires_at", nullable = false)
    var expiresAt: Instant,

    @Column(name = "sent_at", nullable = false)
    var sentAt: Instant,
) {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long = 0

    /** 틀린 횟수 */
    @Column(nullable = false)
    var attempts: Int = 0

    fun renew(codeHash: String, now: Instant, ttlSeconds: Long) {
        this.codeHash = codeHash
        this.sentAt = now
        this.expiresAt = now.plusSeconds(ttlSeconds)
        this.attempts = 0
    }
}
