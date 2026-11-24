package com.dq.backend.domain.decor.dto

import com.dq.backend.domain.decor.entity.RoomDecoration
import com.dq.backend.domain.reward.entity.Item
import com.dq.backend.domain.reward.entity.ItemCategory
import com.dq.backend.domain.room.dto.UserBrief
import jakarta.validation.Valid
import jakarta.validation.constraints.DecimalMax
import jakarta.validation.constraints.DecimalMin
import jakarta.validation.constraints.Max
import jakarta.validation.constraints.Min
import jakarta.validation.constraints.NotNull
import java.math.BigDecimal
import java.time.Instant

/** code: 에셋 ID. 앱이 이 값으로 점유 칸·앵커·방향별 PNG 파일명을 찾는다. thumbnailUrl: 가구 고르기 목록용 썸네일. */
data class DecorItemBrief(val itemId: Long, val name: String, val category: ItemCategory, val imageUrl: String?, val modelUrl: String?, val code: String?, val thumbnailUrl: String?) {
    companion object {
        fun from(i: Item) = DecorItemBrief(i.id, i.name, i.category, i.imageUrl, i.modelUrl, i.code, i.thumbnailUrl)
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
    }
}

/** 8.1 배치 목록 */
data class DecorationsResponse(
    val roomId: Long,
    val background: DecorItemBrief?,
    val placements: List<PlacementResponse>,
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

data class SaveDecorationsRequest(
    val backgroundItemId: Long? = null,
    @field:Valid val placements: List<PlacementRequest> = emptyList(),
)

/** 8.3 배치 가능한 가구: 룸 멤버 보유 가구와 보유자 수, 현재 배치 수 */
data class AvailableItemResponse(
    val item: DecorItemBrief,
    val ownerCount: Int,
    val placedCount: Int,
    val owners: List<UserBrief>,
)
