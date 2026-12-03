package com.dq.backend.domain.reward.entity

import com.dq.backend.domain.user.entity.Gender
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table
import java.time.Instant

enum class ItemType { AVATAR, FURNITURE }

/** 아이템 카테고리. AVATAR 카테고리는 아바타 슬롯과 1:1 (api.md 7.1). */
enum class ItemCategory(val type: ItemType) {
    HAIR(ItemType.AVATAR), EYES(ItemType.AVATAR), SKIN(ItemType.AVATAR), TOP(ItemType.AVATAR),
    BOTTOM(ItemType.AVATAR), SHOES(ItemType.AVATAR), HAT(ItemType.AVATAR),
    DESK(ItemType.FURNITURE), CHAIR(ItemType.FURNITURE), BED(ItemType.FURNITURE), STORAGE(ItemType.FURNITURE),
    DECO(ItemType.FURNITURE), WALL(ItemType.FURNITURE), FLOOR(ItemType.FURNITURE),
}

/** items 테이블 (시드 데이터). */
@Entity
@Table(name = "items")
class Item(
    @Column(nullable = false, length = 50)
    val name: String,

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    val type: ItemType,

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    val category: ItemCategory,

    @Column(nullable = false)
    val price: Int,

    @Column(name = "image_url", length = 512)
    val imageUrl: String? = null,

    @Column(name = "model_url", length = 512)
    val modelUrl: String? = null,

    @Column(name = "is_default", nullable = false)
    val isDefault: Boolean = false,

    @Column(nullable = false)
    val active: Boolean = true,

    /** 에셋 고유 코드 (아바타: GLB 파일 이름, 가구: 에셋 ID). 임시 시드 아이템은 null */
    @Column(unique = true, length = 60)
    val code: String? = null,

    /** 착용 가능한 체형. null = 공용(가구 포함) */
    @Enumerated(EnumType.STRING)
    @Column(length = 10)
    val gender: Gender? = null,

    /** 상점용 512×512 썸네일. 없으면 클라이언트가 imageUrl 로 대신한다 */
    @Column(name = "thumbnail_url", length = 512)
    val thumbnailUrl: String? = null,

    /** 영어 이름 (V18). 화면에 보여 줄 이름은 [displayName] */
    @Column(name = "name_en", length = 100)
    val nameEn: String? = null,
) {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long = 0

    @Column(name = "created_at", nullable = false, updatable = false)
    val createdAt: Instant = Instant.now()

    /** 이 체형의 사용자가 쓸 수 있는 아이템인지 (공용이면 항상 true) */
    fun usableBy(userGender: Gender?): Boolean = gender == null || gender == userGender

    /** 요청 언어에 맞는 이름 (영어 이름이 없으면 한국어) */
    fun displayName(): String = com.dq.backend.global.i18n.Lang.pick(name, nameEn)
}
