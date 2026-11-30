package com.dq.backend.domain.user.entity

import com.dq.backend.domain.reward.entity.ItemCategory
import jakarta.persistence.Column
import jakarta.persistence.Embeddable

/** 착용 중인 아이템 ID (7슬롯, api.md 3.1). null = 착용 안 함. */
@Embeddable
class Avatar(
    @Column(name = "avatar_hair") var hair: Long? = null,
    @Column(name = "avatar_eyes") var eyes: Long? = null,
    @Column(name = "avatar_skin") var skin: Long? = null,
    @Column(name = "avatar_top") var top: Long? = null,
    @Column(name = "avatar_bottom") var bottom: Long? = null,
    @Column(name = "avatar_shoes") var shoes: Long? = null,
    @Column(name = "avatar_hat") var hat: Long? = null,
) {
    fun get(slot: ItemCategory): Long? = when (slot) {
        ItemCategory.HAIR -> hair; ItemCategory.EYES -> eyes; ItemCategory.SKIN -> skin; ItemCategory.TOP -> top
        ItemCategory.BOTTOM -> bottom; ItemCategory.SHOES -> shoes; ItemCategory.HAT -> hat
        else -> null
    }

    fun set(slot: ItemCategory, itemId: Long?) {
        when (slot) {
            ItemCategory.HAIR -> hair = itemId; ItemCategory.EYES -> eyes = itemId; ItemCategory.SKIN -> skin = itemId
            ItemCategory.TOP -> top = itemId; ItemCategory.BOTTOM -> bottom = itemId; ItemCategory.SHOES -> shoes = itemId
            ItemCategory.HAT -> hat = itemId
            else -> throw IllegalArgumentException("아바타 슬롯이 아닙니다: $slot")
        }
    }

    fun equippedIds(): Set<Long> = listOfNotNull(hair, eyes, skin, top, bottom, shoes, hat).toSet()
}
