package com.dq.backend.domain.moderation.dto

import com.dq.backend.domain.moderation.entity.Report
import com.dq.backend.domain.moderation.entity.ReportReason
import com.dq.backend.domain.moderation.entity.ReportTargetType
import com.dq.backend.domain.user.dto.AvatarDto
import com.dq.backend.domain.user.entity.User
import jakarta.validation.constraints.NotNull
import jakarta.validation.constraints.Positive
import jakarta.validation.constraints.Size
import java.time.Instant

data class CreateReportRequest(
    @field:NotNull val targetType: ReportTargetType?,
    @field:NotNull @field:Positive val targetId: Long?,
    @field:NotNull val reason: ReportReason?,
    @field:Size(max = 500) val detail: String? = null,
)

data class ReportResponse(
    val reportId: Long,
    val targetType: ReportTargetType,
    val targetId: Long,
    val reason: ReportReason,
    val createdAt: Instant,
) {
    companion object {
        fun from(r: Report) = ReportResponse(r.id, r.targetType, r.targetId, r.reason, r.createdAt)
    }
}

data class BlockedUserResponse(val userId: Long, val nickname: String, val avatar: AvatarDto, val blockedAt: Instant) {
    companion object {
        fun from(u: User, blockedAt: Instant) = BlockedUserResponse(u.id, u.nickname, AvatarDto.from(u.avatar), blockedAt)
    }
}
