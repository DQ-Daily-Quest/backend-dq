package com.dq.backend.domain.decor.entity

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table
import java.math.BigDecimal
import java.time.Instant

/** room_decorations 테이블 (api.md 8장). 저장은 전체 덮어쓰기라 행은 매번 새로 만든다. */
@Entity
@Table(name = "room_decorations")
class RoomDecoration(
    @Column(name = "room_id", nullable = false) val roomId: Long,
    @Column(name = "item_id", nullable = false) val itemId: Long,
    @Column(name = "owner_id", nullable = false) val ownerId: Long,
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
