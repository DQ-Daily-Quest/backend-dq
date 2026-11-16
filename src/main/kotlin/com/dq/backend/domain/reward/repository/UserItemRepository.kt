package com.dq.backend.domain.reward.repository

import com.dq.backend.domain.reward.entity.UserItem
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query

interface UserItemRepository : JpaRepository<UserItem, Long> {
    fun existsByUserIdAndItemId(userId: Long, itemId: Long): Boolean
    fun findAllByUserIdOrderByAcquiredAtDesc(userId: Long): List<UserItem>
    fun findAllByUserIdIn(userIds: Collection<Long>): List<UserItem>

    @Query("select ui.itemId from UserItem ui where ui.userId = :userId and ui.itemId in :itemIds")
    fun findOwnedItemIds(userId: Long, itemIds: Collection<Long>): Set<Long>

    @Query("select ui.itemId from UserItem ui where ui.userId = :userId")
    fun findAllItemIds(userId: Long): Set<Long>
}
