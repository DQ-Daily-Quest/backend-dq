package com.dq.backend.domain.notification.dto

import com.dq.backend.domain.notification.entity.Notification
import com.dq.backend.domain.notification.entity.NotificationType
import java.time.Instant

data class NotificationResponse(
    val notificationId: Long,
    val type: NotificationType,
    val title: String,
    val body: String,
    val roomId: Long?,
    val missionId: Long?,
    val proofId: Long?,
    val isRead: Boolean,
    val createdAt: Instant,
) {
    companion object {
        fun from(n: Notification) = NotificationResponse(
            notificationId = n.id, type = n.type, title = n.title, body = n.body,
            roomId = n.roomId, missionId = n.missionId, proofId = n.proofId,
            isRead = n.isRead(), createdAt = n.createdAt,
        )
    }
}

data class UnreadCountResponse(val unreadCount: Long)
