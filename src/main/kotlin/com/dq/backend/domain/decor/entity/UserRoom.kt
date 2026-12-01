package com.dq.backend.domain.decor.entity

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.Id
import jakarta.persistence.Table
import java.time.Instant

/** 개인 방의 배경·대표 사진 (api.md 8.4). 한 번도 저장하지 않은 사용자는 행이 없다. */
@Entity
@Table(name = "user_rooms")
class UserRoom(
    @Id
    @Column(name = "user_id")
    val userId: Long,
) {
    @Column(name = "background_item_id")
    var backgroundItemId: Long? = null

    @Column(name = "thumbnail_url", length = 512)
    var thumbnailUrl: String? = null

    @Column(name = "updated_at", nullable = false)
    var updatedAt: Instant = Instant.now()
}
