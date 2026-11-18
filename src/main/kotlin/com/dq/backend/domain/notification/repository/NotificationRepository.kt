package com.dq.backend.domain.notification.repository

import com.dq.backend.domain.notification.entity.Notification
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import java.time.Instant

interface NotificationRepository : JpaRepository<Notification, Long> {
    fun findAllByUserIdOrderByCreatedAtDescIdDesc(userId: Long, pageable: Pageable): Page<Notification>
    fun findAllByUserIdAndReadAtIsNullOrderByCreatedAtDescIdDesc(userId: Long, pageable: Pageable): Page<Notification>
    fun countByUserIdAndReadAtIsNull(userId: Long): Long
    fun findByIdAndUserId(id: Long, userId: Long): Notification?

    @Modifying(clearAutomatically = true)
    @Query("update Notification n set n.readAt = :now where n.userId = :userId and n.readAt is null")
    fun markAllRead(userId: Long, now: Instant): Int
}
