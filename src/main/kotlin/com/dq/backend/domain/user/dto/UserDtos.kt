package com.dq.backend.domain.user.dto

import com.dq.backend.domain.user.entity.Avatar
import com.dq.backend.domain.user.entity.Gender
import com.dq.backend.domain.user.entity.User
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Pattern
import jakarta.validation.constraints.NotNull
import jakarta.validation.constraints.Size
import java.time.Instant

data class AvatarDto(
    val hair: Long? = null,
    val eyes: Long? = null,
    val skin: Long? = null,
    val top: Long? = null,
    val bottom: Long? = null,
    val shoes: Long? = null,
    val hat: Long? = null,
) {
    companion object {
        fun from(a: Avatar?) = if (a == null) AvatarDto() else AvatarDto(a.hair, a.eyes, a.skin, a.top, a.bottom, a.shoes, a.hat)
    }
}

/** 연속 달성 (api.md 3.1) */
data class StreakDto(val current: Int, val longest: Int)

/** 활동 통계. roomCount / completedMissionCount 는 feat/room, feat/proof 에서 실제 집계로 교체한다. */
data class UserStats(
    val roomCount: Long = 0,
    val completedMissionCount: Long = 0,
)

/** GET /users/me (api.md 3.1) */
data class UserMeResponse(
    val userId: Long,
    val email: String?,
    val nickname: String,
    /** 비밀번호가 설정된 계정인지. 소셜 전용 계정은 false (비밀번호 변경 메뉴 숨김용) */
    val hasPassword: Boolean,
    /** 아바타 체형. null 이면 아직 선택 전이라 앱이 성별 선택 화면을 띄운다 */
    val gender: Gender?,
    val coins: Int,
    val avatar: AvatarDto,
    val streak: StreakDto,
    val stats: UserStats,
    val createdAt: Instant,
    /** 서버에 저장된 앱 언어 (ko | en). 푸시·알림 글의 언어 */
    val language: String,
) {
    companion object {
        fun from(user: User, stats: UserStats) = UserMeResponse(
            userId = user.id,
            email = user.email,
            nickname = user.nickname,
            hasPassword = user.hasPassword,
            gender = user.gender,
            coins = user.coins,
            avatar = AvatarDto.from(user.avatar),
            streak = StreakDto(user.streakCurrent, user.streakLongest),
            stats = stats,
            createdAt = user.createdAt,
            language = user.language,
        )
    }
}

/** GET /users/{userId} (api.md 3.3) — 이메일·코인 제외 */
data class UserPublicResponse(
    val userId: Long,
    val nickname: String,
    val gender: Gender?,
    val avatar: AvatarDto,
    val stats: UserStats,
    /** 개인 방 대표 사진(8.5). 없으면 null */
    val roomThumbnailUrl: String?,
) {
    companion object {
        fun from(user: User, stats: UserStats, roomThumbnailUrl: String?) = UserPublicResponse(
            userId = user.id,
            nickname = user.nickname,
            gender = user.gender,
            avatar = AvatarDto.from(user.avatar),
            stats = stats,
            roomThumbnailUrl = roomThumbnailUrl,
        )
    }
}

/**
 * PATCH /users/me (api.md 3.2) — 보내는 필드만 수정.
 * avatar 는 슬롯 이름(hair, eyes, skin, top, bottom, shoes, hat) → 아이템 ID 맵. 보낸 슬롯만 바꾸고 null 이면 해제.
 */
data class UpdateMeRequest(
    @field:Size(min = 2, max = 12, message = "닉네임은 2~12자여야 합니다.")
    val nickname: String? = null,
    val avatar: Map<String, Long?>? = null,
)

/** PUT /users/me/fcm-token (api.md 3.4) */
data class FcmTokenRequest(
    @field:NotBlank(message = "token은 필수입니다.")
    @field:Size(max = 512)
    val token: String,
)

/** PUT /users/me/language (api.md 3.8) */
data class LanguageRequest(
    @field:NotBlank(message = "language는 필수입니다. (ko | en)")
    @field:Pattern(regexp = "ko|en", message = "language는 ko 또는 en 입니다.")
    val language: String,
)

/** DELETE /users/me (api.md 3.6). 비밀번호가 있는 계정만 password 필수 */
data class WithdrawRequest(val password: String? = null)

/** PATCH /users/me/password (api.md 3.5) */
data class ChangePasswordRequest(
    @field:NotBlank val currentPassword: String,
    @field:NotBlank @field:Size(min = 8, max = 64, message = "비밀번호는 8~64자여야 합니다.")
    val newPassword: String,
)

/** PUT /users/me/gender (api.md 3.7) — 한 번만 가능 */
data class SetGenderRequest(@field:NotNull(message = "gender는 필수입니다. (MALE | FEMALE)") val gender: Gender?)
