package com.dq.backend.domain.reward.entity

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table
import java.time.Instant

enum class AcquiredBy { SHOP, DEFAULT }

/** user_items 테이블. (user_id, item_id) 유니크 — 같은 아이템은 1개만 보유. */
@Entity
@Table(name = "user_items")
class UserItem(
    @Column(name = "user_id", nullable = false) val userId: Long,
    @Column(name = "item_id", nullable = false) val itemId: Long,
    @Enumerated(EnumType.STRING) @Column(name = "acquired_by", nullable = false, length = 10) val acquiredBy: AcquiredBy,
) {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long = 0

    @Column(name = "acquired_at", nullable = false, updatable = false)
    val acquiredAt: Instant = Instant.now()
}
