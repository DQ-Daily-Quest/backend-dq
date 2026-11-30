package com.dq.backend.domain.room.entity

import org.hibernate.annotations.DynamicUpdate
import com.dq.backend.global.entity.BaseTimeEntity
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table
import java.time.Instant

/** rooms 테이블 (api.md 4장). 멤버십은 RoomMember 가 따로 가진다. */
@Entity
@DynamicUpdate // 바뀐 컬럼만 UPDATE: 잠금 없이 다른 필드를 고치는 요청이 동시에 바뀐 값(코인, 배경 등)을 옛 값으로 덮어쓰지 않게
@Table(name = "rooms")
class Room(
    @Column(nullable = false, length = 20)
    var name: String,

    @Column(length = 100)
    var description: String?,

    @Column(name = "is_public", nullable = false)
    var isPublic: Boolean,

    @Column(name = "owner_id", nullable = false)
    var ownerId: Long,

    @Column(name = "max_members", nullable = false)
    var maxMembers: Int,
) : BaseTimeEntity() {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long = 0

    /** 비공개 룸에만 존재. 공개 룸은 null. */
    @Column(name = "invite_code", unique = true, length = 6)
    var inviteCode: String? = null

    @Column(name = "thumbnail_url", length = 512)
    var thumbnailUrl: String? = null

    // 공용 방 꾸미기 (api.md 8장)
    @Column(name = "background_item_id")
    var backgroundItemId: Long? = null

    @Column(name = "decor_updated_at")
    var decorUpdatedAt: Instant? = null

    @Column(name = "decor_updated_by")
    var decorUpdatedBy: Long? = null

    /** 조회수(POST /rooms/{roomId}/view 횟수). 공개 룸 목록의 인기순 기준 (api.md 4.1, 4.14). RoomRepository.incrementViewCount 로만 올린다. */
    @Column(name = "view_count", nullable = false)
    var viewCount: Long = 0

    fun isOwner(userId: Long) = ownerId == userId
}
