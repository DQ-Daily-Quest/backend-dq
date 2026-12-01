package com.dq.backend.domain.decor.entity

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table
import java.math.BigDecimal
import java.time.Instant

/** 개인 방에 놓인 가구 한 개 (api.md 8.4) */
@Entity
@Table(name = "user_decorations")
class UserDecoration(
    @Column(name = "user_id", nullable = false) val userId: Long,
    @Column(name = "item_id", nullable = false) val itemId: Long,
    @Column(nullable = false, precision = 6, scale = 4) val x: BigDecimal,
    @Column(nullable = false, precision = 6, scale = 4) val y: BigDecimal,
    @Column(nullable = false) val z: Int,
    @Column(nullable = false) val rotation: Int,
) {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long = 0

    @Column(name = "created_at", nullable = false, updatable = false)
    val createdAt: Instant = Instant.now()
}
