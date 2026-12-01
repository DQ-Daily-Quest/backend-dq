package com.dq.backend.domain.room.repository

import com.dq.backend.domain.room.entity.Room
import jakarta.persistence.LockModeType
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query

/** 목록 조회용 프로젝션: 룸 + 멤버 수 */
interface RoomWithCount {
    val room: Room
    val memberCount: Long
}

interface RoomRepository : JpaRepository<Room, Long> {

    fun findByInviteCode(inviteCode: String): Room?
    fun existsByInviteCode(inviteCode: String): Boolean
    fun existsByOwnerId(ownerId: Long): Boolean
    fun existsByThumbnailUrlAndIdNot(thumbnailUrl: String, id: Long): Boolean
    fun existsByThumbnailUrl(thumbnailUrl: String): Boolean

    /** 참여/정원 검사 시 동시 참여 경합을 막기 위해 행 잠금 */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from Room r where r.id = :id")
    fun findByIdForUpdate(id: Long): Room?

    /** 조회 기록 1회 반영 (api.md 4.14). 동시에 열어도 빠지지 않게 DB에서 더한다. */
    @Modifying
    @Query("update Room r set r.viewCount = r.viewCount + 1 where r.id = :id")
    fun incrementViewCount(id: Long): Int

    /** 공개 룸 목록, 조회수 내림차순 (api.md 4.1). 동점이면 최신 생성순. */
    @Query(
        value = """
            select r as room, count(m) as memberCount
            from Room r left join RoomMember m on m.id.roomId = r.id
            where r.isPublic = true and lower(r.name) like lower(concat('%', :keyword, '%'))
            group by r
            order by r.viewCount desc, r.createdAt desc
        """,
        countQuery = """
            select count(r) from Room r
            where r.isPublic = true and lower(r.name) like lower(concat('%', :keyword, '%'))
        """,
    )
    fun findPublicByViewCount(keyword: String, pageable: Pageable): Page<RoomWithCount>

    @Query(
        value = """
            select r as room, count(m) as memberCount
            from Room r left join RoomMember m on m.id.roomId = r.id
            where r.isPublic = true and lower(r.name) like lower(concat('%', :keyword, '%'))
            group by r
            order by r.createdAt desc
        """,
        countQuery = """
            select count(r) from Room r
            where r.isPublic = true and lower(r.name) like lower(concat('%', :keyword, '%'))
        """,
    )
    fun findPublicByCreatedAt(keyword: String, pageable: Pageable): Page<RoomWithCount>

    /** 내가 속한 룸 + 멤버 수 (api.md 4.2) */
    @Query(
        """
        select r as room, count(m2) as memberCount
        from Room r
          join RoomMember m on m.id.roomId = r.id and m.id.userId = :userId
          left join RoomMember m2 on m2.id.roomId = r.id
        group by r
        order by r.createdAt desc
        """,
    )
    fun findMine(userId: Long): List<RoomWithCount>
}
