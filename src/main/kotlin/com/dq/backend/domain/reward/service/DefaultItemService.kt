package com.dq.backend.domain.reward.service

import com.dq.backend.domain.reward.entity.AcquiredBy
import com.dq.backend.domain.reward.entity.ItemCategory
import com.dq.backend.domain.reward.entity.ItemType
import com.dq.backend.domain.reward.entity.UserItem
import com.dq.backend.domain.reward.repository.ItemRepository
import com.dq.backend.domain.reward.repository.UserItemRepository
import com.dq.backend.domain.user.entity.User
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional

/**
 * 기본 아이템(isDefault)을 지급하고 비어 있는 슬롯에 착용한다 (api.md 3.1, 3.7, 7.1).
 * 공용 기본 아이템과 사용자 체형(gender)의 기본 아이템이 대상이라, 가입 시와 성별 확정 시에 각각 호출한다.
 * 한 슬롯에 기본 아이템이 여럿이면(피부 3종) 시드 순서가 빠른 것을 입히고, 모자는 지급만 하고 입히지 않는다.
 */
@Service
class DefaultItemService(
    private val itemRepository: ItemRepository,
    private val userItemRepository: UserItemRepository,
) {
    @Transactional(propagation = Propagation.MANDATORY)
    fun grantDefaults(user: User) {
        val defaults = itemRepository.findDefaults(user.gender)
        if (defaults.isEmpty()) return
        val owned = userItemRepository.findOwnedItemIds(user.id, defaults.map { it.id })
        defaults.filter { it.id !in owned }.forEach { userItemRepository.save(UserItem(user.id, it.id, AcquiredBy.DEFAULT)) }
        val avatar = user.avatarOrEmpty
        defaults.filter { it.type == ItemType.AVATAR && it.category != ItemCategory.HAT }
            .forEach { if (avatar.get(it.category) == null) avatar.set(it.category, it.id) }
    }
}
