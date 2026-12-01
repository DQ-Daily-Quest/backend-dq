package com.dq.backend.domain.moderation.entity

import jakarta.persistence.Column
import jakarta.persistence.Embeddable
import jakarta.persistence.EmbeddedId
import jakarta.persistence.Entity
import jakarta.persistence.Table
import java.io.Serializable
import java.time.Instant

@Embeddable
data class UserBlockId(
    @Column(name = "blocker_id") val blockerId: Long = 0,
    @Column(name = "blocked_id") val blockedId: Long = 0,
) : Serializable

/** user_blocks 테이블. PK (blocker_id, blocked_id): blocker 가 blocked 의 게시물과 알림을 보지 않는다 (api.md 13.2). */
@Entity
@Table(name = "user_blocks")
class UserBlock(
    @EmbeddedId val id: UserBlockId,
) {
    @Column(name = "created_at", nullable = false, updatable = false)
    val createdAt: Instant = Instant.now()
}
