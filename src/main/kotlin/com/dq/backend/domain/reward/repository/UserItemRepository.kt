package com.dq.backend.domain.reward.repository

import com.dq.backend.domain.reward.entity.UserItem
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query

interface UserItemRepository : JpaRepository<UserItem, Long> {
    fun existsByUserIdAndItemId(userId: Long, itemId: Long): Boolean
    fun findAllByUserIdOrderByAcquiredAtDesc(userId: Long): List<UserItem>

    @Query("select ui.itemId from UserItem ui where ui.userId = :userId and ui.itemId in :itemIds")
    fun findOwnedItemIds(userId: Long, itemIds: Collection<Long>): Set<Long>

    @Query("select ui.itemId from UserItem ui where ui.userId = :userId")
    fun findAllItemIds(userId: Long): Set<Long>

    /** 룸 멤버 중 누군가가 보유한 아이템 ID (데코 배치 검증용) */
    @Query("select ui.itemId, count(ui) from UserItem ui where ui.userId in :userIds group by ui.itemId")
    fun countOwnersByItem(userIds: Collection<Long>): List<Array<Any>>
}
