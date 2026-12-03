package com.dq.backend.domain.user.controller

import com.dq.backend.domain.user.dto.ChangePasswordRequest
import com.dq.backend.domain.user.dto.FcmTokenRequest
import com.dq.backend.domain.user.dto.LanguageRequest
import com.dq.backend.domain.user.dto.UpdateMeRequest
import com.dq.backend.domain.user.dto.SetGenderRequest
import com.dq.backend.domain.user.dto.UserMeResponse
import com.dq.backend.domain.user.dto.UserPublicResponse
import com.dq.backend.domain.user.dto.WithdrawRequest
import org.springframework.web.bind.annotation.DeleteMapping
import com.dq.backend.domain.reward.dto.CoinTransactionResponse
import com.dq.backend.domain.reward.dto.MyItemResponse
import com.dq.backend.domain.reward.entity.ItemCategory
import com.dq.backend.domain.reward.entity.ItemType
import com.dq.backend.domain.user.service.UserService
import com.dq.backend.global.common.PageResponse
import org.springframework.web.bind.annotation.RequestParam
import com.dq.backend.global.security.CurrentUser
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PatchMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.bind.annotation.RestController

@Tag(name = "User", description = "사용자 (api.md 3장)")
@RestController
@RequestMapping("/api/v1/users")
class UserController(private val userService: UserService) {

    @Operation(summary = "내 정보")
    @GetMapping("/me")
    fun me(@CurrentUser userId: Long): UserMeResponse = userService.getMe(userId)

    @Operation(summary = "내 정보 수정 (닉네임, 아바타 구성)")
    @PatchMapping("/me")
    fun updateMe(@CurrentUser userId: Long, @Valid @RequestBody request: UpdateMeRequest): UserMeResponse =
        userService.updateMe(userId, request)

    @Operation(summary = "성별(아바타 체형) 확정. 한 번만 가능하며 그 체형의 기본 한 벌이 지급·착용된다")
    @PutMapping("/me/gender")
    fun setGender(@CurrentUser userId: Long, @Valid @RequestBody request: SetGenderRequest): UserMeResponse =
        userService.setGender(userId, requireNotNull(request.gender))

    @Operation(summary = "내 보유 아이템 (type, category 필터)")
    @GetMapping("/me/items")
    fun myItems(
        @CurrentUser userId: Long,
        @RequestParam(required = false) type: ItemType?,
        @RequestParam(required = false) category: ItemCategory?,
    ): List<MyItemResponse> = userService.myItems(userId, type, category)

    @Operation(summary = "코인 내역 (최신순)")
    @GetMapping("/me/coins/transactions")
    fun coinTransactions(
        @CurrentUser userId: Long,
        @RequestParam(defaultValue = "0") page: Int,
        @RequestParam(defaultValue = "20") size: Int,
    ): PageResponse<CoinTransactionResponse> = userService.coinTransactions(userId, page, size)

    @Operation(summary = "다른 사용자 공개 프로필")
    @GetMapping("/{userId}")
    fun publicProfile(@PathVariable userId: Long): UserPublicResponse = userService.getPublicProfile(userId)

    @Operation(summary = "비밀번호 변경 (성공 시 모든 Refresh Token 폐기)")
    @PatchMapping("/me/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun changePassword(@CurrentUser userId: Long, @Valid @RequestBody request: ChangePasswordRequest) =
        userService.changePassword(userId, request)

    @Operation(summary = "회원 탈퇴 (방장인 룸이 있으면 409, 활동 기록은 익명화 보존)")
    @DeleteMapping("/me")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun withdraw(@CurrentUser userId: Long, @RequestBody(required = false) request: WithdrawRequest?) =
        userService.withdraw(userId, request ?: WithdrawRequest())

    @Operation(summary = "푸시 알림 토큰 등록")
    @PutMapping("/me/fcm-token")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun updateFcmToken(@CurrentUser userId: Long, @Valid @RequestBody request: FcmTokenRequest) =
        userService.updateFcmToken(userId, request)

    @Operation(summary = "앱 언어 저장 (ko | en). 푸시·알림 글이 이 언어로 만들어진다")
    @PutMapping("/me/language")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun updateLanguage(@CurrentUser userId: Long, @Valid @RequestBody request: LanguageRequest) =
        userService.updateLanguage(userId, request.language)

    @Operation(summary = "푸시 알림 토큰 해제 (이 계정으로 푸시를 더 받지 않음)")
    @DeleteMapping("/me/fcm-token")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun clearFcmToken(@CurrentUser userId: Long) = userService.clearFcmToken(userId)
}
