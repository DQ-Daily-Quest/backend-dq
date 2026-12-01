package com.dq.backend.domain.moderation.controller

import com.dq.backend.domain.moderation.dto.BlockedUserResponse
import com.dq.backend.domain.moderation.dto.CreateReportRequest
import com.dq.backend.domain.moderation.dto.ReportResponse
import com.dq.backend.domain.moderation.service.ModerationService
import com.dq.backend.global.security.CurrentUser
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

@Tag(name = "Moderation", description = "신고 · 차단 (api.md 13장)")
@RestController
@RequestMapping("/api/v1")
class ModerationController(private val moderationService: ModerationService) {

    @Operation(summary = "신고 (인증 · 사용자 · 룸 · 미션). 같은 대상을 다시 신고하면 처음 신고를 돌려준다")
    @PostMapping("/reports")
    @ResponseStatus(HttpStatus.CREATED)
    fun report(@CurrentUser userId: Long, @Valid @RequestBody request: CreateReportRequest): ReportResponse =
        moderationService.report(userId, request)

    @Operation(summary = "내가 차단한 사용자 목록")
    @GetMapping("/users/me/blocks")
    fun blockedUsers(@CurrentUser userId: Long): List<BlockedUserResponse> = moderationService.blockedUsers(userId)

    @Operation(summary = "사용자 차단 (이미 차단했어도 204)")
    @PutMapping("/users/me/blocks/{targetUserId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun block(@CurrentUser userId: Long, @PathVariable targetUserId: Long) = moderationService.block(userId, targetUserId)

    @Operation(summary = "차단 해제 (차단한 적 없어도 204)")
    @DeleteMapping("/users/me/blocks/{targetUserId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun unblock(@CurrentUser userId: Long, @PathVariable targetUserId: Long) = moderationService.unblock(userId, targetUserId)
}
