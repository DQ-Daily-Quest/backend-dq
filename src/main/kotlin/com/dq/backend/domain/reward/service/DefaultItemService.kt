package com.dq.backend.domain.reward.service

import com.dq.backend.domain.reward.entity.AcquiredBy
import com.dq.backend.domain.reward.entity.UserItem
import com.dq.backend.domain.reward.repository.ItemRepository
import com.dq.backend.domain.reward.repository.UserItemRepository
import com.dq.backend.domain.user.entity.User
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional

/** 가입 시 기본 아이템(isDefault)을 지급하고 비어 있는 슬롯에 착용한다 (api.md 3.1, 7.1). */
@Service
class DefaultItemService(
    private val itemRepository: ItemRepository,
    private val userItemRepository: UserItemRepository,
) {
    @Transactional(propagation = Propagation.MANDATORY)
    fun grantDefaults(user: User) {
        val defaults = itemRepository.findAllByIsDefaultTrueAndActiveTrue()
        if (defaults.isEmpty()) return
        val owned = userItemRepository.findOwnedItemIds(user.id, defaults.map { it.id })
        defaults.filter { it.id !in owned }.forEach { userItemRepository.save(UserItem(user.id, it.id, AcquiredBy.DEFAULT)) }
        val avatar = user.avatarOrEmpty
        defaults.forEach { if (avatar.get(it.category) == null) avatar.set(it.category, it.id) }
    }
}
