package com.dq.backend.domain.user.entity

import org.hibernate.annotations.DynamicUpdate
import com.dq.backend.global.entity.BaseTimeEntity
import jakarta.persistence.Column
import jakarta.persistence.Embedded
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table
import java.time.Instant
import java.time.LocalDate

/** users 테이블 (api.md 10장). 아바타 착용 정보는 Avatar 임베디드로 컬럼 분리 저장. */
@Entity
@DynamicUpdate // 바뀐 컬럼만 UPDATE: 잠금 없이 다른 필드를 고치는 요청이 동시에 바뀐 값(코인, 배경 등)을 옛 값으로 덮어쓰지 않게
@Table(name = "users")
class User(
    /** 소셜 계정은 null 일 수 있고, 탈퇴 시 null 로 비운다 */
    @Column(unique = true, length = 255)
    var email: String?,

    /** 소셜 전용 계정은 null */
    @Column(name = "password_hash")
    var passwordHash: String?,

    @Column(nullable = false, unique = true, length = 12)
    var nickname: String,
) : BaseTimeEntity() {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long = 0

    @Column(nullable = false)
    var coins: Int = 0

    /** 아바타 체형. null = 아직 선택 전(소셜 가입 직후 등). 한 번 정하면 바꿀 수 없다. */
    @Enumerated(EnumType.STRING)
    @Column(length = 10)
    var gender: Gender? = null

    /** Hibernate는 모든 컬럼이 null인 임베디드를 null로 로드하므로 nullable로 두고 [avatarOrEmpty]로 읽는다. */
    @Embedded
    var avatar: Avatar? = Avatar()

    val avatarOrEmpty: Avatar
        get() = avatar ?: Avatar().also { avatar = it }

    @Column(name = "fcm_token", length = 512)
    var fcmToken: String? = null

    /** 앱 언어 (ko | en). 푸시·알림 글을 이 언어로 만든다 (V19) */
    @Column(nullable = false, length = 5)
    var language: String = "ko"

    // 연속 달성 (api.md 7장)
    @Column(name = "streak_current", nullable = false)
    var streakCurrent: Int = 0

    @Column(name = "streak_longest", nullable = false)
    var streakLongest: Int = 0

    @Column(name = "last_streak_date")
    var lastStreakDate: LocalDate? = null

    @Column(name = "deleted_at")
    var deletedAt: Instant? = null

    val hasPassword: Boolean get() = passwordHash != null
    val isDeleted: Boolean get() = deletedAt != null

    fun addCoins(amount: Int) {
        require(coins + amount >= 0) { "코인이 부족합니다." }
        coins += amount
    }
}
