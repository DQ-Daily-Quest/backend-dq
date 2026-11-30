package com.dq.backend.domain.notification.entity

import com.dq.backend.global.entity.BaseTimeEntity
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table
import java.time.Instant

enum class NotificationType { NEW_APP_MISSION, NEW_MEMBER_MISSION, PROOF_SUBMITTED, PROOF_APPROVED, PROOF_REJECTED }

/** 앱 내 알림 1건 (api.md 9장). 푸시는 별도로 발송되고, 이 행은 알림함 목록용이다. */
@Entity
@Table(name = "notifications")
class Notification(
    @Column(name = "user_id", nullable = false)
    val userId: Long,

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    val type: NotificationType,

    @Column(nullable = false, length = 100)
    val title: String,

    @Column(nullable = false, length = 300)
    val body: String,

    @Column(name = "room_id")
    val roomId: Long? = null,

    @Column(name = "mission_id")
    val missionId: Long? = null,

    @Column(name = "proof_id")
    val proofId: Long? = null,
) : BaseTimeEntity() {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long = 0

    @Column(name = "read_at")
    var readAt: Instant? = null

    fun isRead() = readAt != null
}
