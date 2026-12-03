package com.dq.backend.domain.decor.dto

import com.dq.backend.domain.decor.entity.RoomDecoration
import com.dq.backend.domain.decor.entity.UserDecoration
import com.dq.backend.domain.reward.entity.Item
import com.dq.backend.domain.reward.entity.ItemCategory
import com.dq.backend.domain.room.dto.UserBrief
import jakarta.validation.Valid
import jakarta.validation.constraints.DecimalMax
import jakarta.validation.constraints.DecimalMin
import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import jakarta.validation.constraints.NotNull
import io.swagger.v3.oas.annotations.media.Schema
import java.math.BigDecimal
import java.time.Instant
import java.util.Optional

/** code: 에셋 ID. 앱이 이 값으로 점유 칸·앵커·방향별 PNG 파일명을 찾는다. thumbnailUrl: 가구 고르기 목록용 썸네일. */
data class DecorItemBrief(val itemId: Long, val name: String, val category: ItemCategory, val imageUrl: String?, val modelUrl: String?, val code: String?, val thumbnailUrl: String?) {
    companion object {
        fun from(i: Item) = DecorItemBrief(i.id, i.displayName(), i.category, i.imageUrl, i.modelUrl, i.code, i.thumbnailUrl)
    }
}

data class PlacementResponse(
    val placementId: Long,
    val item: DecorItemBrief,
    val ownerId: Long,
    val x: BigDecimal,
    val y: BigDecimal,
    val z: Int,
    val rotation: Int,
) {
    companion object {
        fun from(d: RoomDecoration, item: Item) = PlacementResponse(d.id, DecorItemBrief.from(item), d.ownerId, d.x, d.y, d.z, d.rotation)

        /** 개인 방: 가구 주인은 언제나 방 주인 */
        fun from(d: UserDecoration, item: Item) = PlacementResponse(d.id, DecorItemBrief.from(item), d.userId, d.x, d.y, d.z, d.rotation)
    }
}

/** 8.1 배치 목록 */
data class DecorationsResponse(
    val roomId: Long,
    val background: DecorItemBrief?,
    val placements: List<PlacementResponse>,
    /** 룸 대표 사진(꾸민 방 캡처). 없으면 null */
    val thumbnailUrl: String?,
    val updatedAt: Instant?,
    val updatedBy: UserBrief?,
)

/** 8.4 개인 방. 그룹 방(8.1)과 같은 모양이고 roomId 대신 방 주인의 userId 가 있다. 저장한 적이 없으면 빈 방 */
data class UserDecorationsResponse(
    val userId: Long,
    val background: DecorItemBrief?,
    val placements: List<PlacementResponse>,
    val thumbnailUrl: String?,
    val updatedAt: Instant?,
    val updatedBy: UserBrief?,
)

/** 8.2 배치 저장 */
data class PlacementRequest(
    @field:NotNull val itemId: Long,
    @field:NotNull @field:DecimalMin("0.0") @field:DecimalMax("1.0") val x: BigDecimal,
    @field:NotNull @field:DecimalMin("0.0") @field:DecimalMax("1.0") val y: BigDecimal,
    @field:Min(0) @field:Max(100) val z: Int = 0,
    @field:Min(0) @field:Max(359) val rotation: Int = 0,
)

/**
 * 키를 아예 보내지 않은 항목은 "그대로 둔다"는 뜻이다. (예전에는 placements 만 보내면 배경이 지워졌다)
 *  - backgroundItemId: 생략 = 유지, null = 배경 없음, 숫자 = 그 아이템으로
 *  - placements: 생략 또는 null = 유지, [] = 전부 치움, 목록 = 그 목록으로 교체
 *  - thumbnailUrl: 생략 = 유지, null = 사진 없음, 문자열 = 그 사진으로 (바뀌면 옛 파일은 지운다)
 */
data class SaveDecorationsRequest(
    @field:Schema(type = "integer", format = "int64", nullable = true)
    val backgroundItemId: Optional<Long>? = null,
    @field:Valid val placements: List<PlacementRequest>? = null,
    @field:Schema(type = "string", nullable = true)
    val thumbnailUrl: Optional<String>? = null,
)

/** 8.3 배치 가능한 가구: 룸 멤버 보유 가구와 보유자 수, 현재 배치 수 */
data class AvailableItemResponse(
    val item: DecorItemBrief,
    val ownerCount: Int,
    val placedCount: Int,
    val owners: List<UserBrief>,
)
