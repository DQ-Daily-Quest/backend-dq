package com.dq.backend.domain.reward.controller

import com.dq.backend.domain.reward.dto.ItemResponse
import com.dq.backend.domain.reward.dto.PurchaseResponse
import com.dq.backend.domain.reward.entity.ItemCategory
import com.dq.backend.domain.reward.entity.ItemType
import com.dq.backend.domain.reward.service.ShopService
import com.dq.backend.global.common.PageResponse
import com.dq.backend.global.security.CurrentUser
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController

@Tag(name = "Shop", description = "보상 · 상점 (api.md 7장)")
@RestController
@RequestMapping("/api/v1/shop/items")
class ShopController(private val shopService: ShopService) {

    @Operation(summary = "상점 아이템 목록 (type=AVATAR|FURNITURE, category, 가격 오름차순)")
    @GetMapping
    fun list(
        @CurrentUser userId: Long,
        @RequestParam(required = false) type: ItemType?,
        @RequestParam(required = false) category: ItemCategory?,
        @RequestParam(defaultValue = "0") page: Int,
        @RequestParam(defaultValue = "20") size: Int,
    ): PageResponse<ItemResponse> = shopService.list(userId, type, category, page, size)

    @Operation(summary = "여러 아이템 한 번에 조회 (ids=1,2,3 최대 100개). 다른 사용자의 아바타 아이템 조회용, 체형 필터 없음")
    @GetMapping("/batch")
    fun batch(@CurrentUser userId: Long, @RequestParam ids: List<Long>): List<ItemResponse> = shopService.batch(userId, ids)

    @Operation(summary = "아이템 상세")
    @GetMapping("/{itemId}")
    fun detail(@CurrentUser userId: Long, @PathVariable itemId: Long): ItemResponse = shopService.detail(userId, itemId)

    @Operation(summary = "아이템 구매 (코인 차감, 같은 아이템 1개만)")
    @PostMapping("/{itemId}/purchase")
    fun purchase(@CurrentUser userId: Long, @PathVariable itemId: Long): PurchaseResponse = shopService.purchase(userId, itemId)
}
