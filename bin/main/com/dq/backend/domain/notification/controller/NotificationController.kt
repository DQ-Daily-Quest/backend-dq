package com.dq.backend.domain.notification.controller

import com.dq.backend.domain.notification.dto.NotificationResponse
import com.dq.backend.domain.notification.dto.UnreadCountResponse
import com.dq.backend.domain.notification.service.NotificationService
import com.dq.backend.global.common.PageResponse
import com.dq.backend.global.security.CurrentUser
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

@Tag(name = "Notification", description = "알림 (api.md 9장)")
@RestController
@RequestMapping("/api/v1/notifications")
class NotificationController(private val service: NotificationService) {

    @Operation(summary = "내 알림 목록 (최신순)")
    @GetMapping
    fun list(
        @CurrentUser userId: Long,
        @RequestParam(defaultValue = "false") unreadOnly: Boolean,
        @RequestParam(defaultValue = "0") page: Int,
        @RequestParam(defaultValue = "20") size: Int,
    ): PageResponse<NotificationResponse> = service.list(userId, unreadOnly, page, size)

    @Operation(summary = "안 읽은 알림 수 (배지용)")
    @GetMapping("/unread-count")
    fun unreadCount(@CurrentUser userId: Long): UnreadCountResponse = service.unreadCount(userId)

    @Operation(summary = "알림 1건 읽음 처리")
    @PatchMapping("/{notificationId}/read")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun markRead(@CurrentUser userId: Long, @PathVariable notificationId: Long) = service.markRead(userId, notificationId)

    @Operation(summary = "모두 읽음 처리")
    @PostMapping("/read-all")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun markAllRead(@CurrentUser userId: Long) = service.markAllRead(userId)
}
