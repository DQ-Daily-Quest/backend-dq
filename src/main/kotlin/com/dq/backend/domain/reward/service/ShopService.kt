package com.dq.backend.domain.reward.service

import com.dq.backend.domain.reward.dto.ItemResponse
import com.dq.backend.domain.reward.dto.PurchaseResponse
import com.dq.backend.domain.reward.entity.AcquiredBy
import com.dq.backend.domain.reward.entity.CoinReason
import com.dq.backend.domain.reward.entity.CoinTransaction
import com.dq.backend.domain.reward.entity.ItemCategory
import com.dq.backend.domain.reward.entity.ItemType
import com.dq.backend.domain.reward.entity.UserItem
import com.dq.backend.domain.reward.repository.CoinTransactionRepository
import com.dq.backend.domain.reward.repository.ItemRepository
import com.dq.backend.domain.reward.repository.UserItemRepository
import com.dq.backend.domain.user.repository.UserRepository
import com.dq.backend.global.common.PageResponse
import com.dq.backend.global.error.BusinessException
import com.dq.backend.global.error.ErrorCode
import com.dq.backend.global.error.NotFoundException
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.data.domain.PageRequest
import org.springframework.data.repository.findByIdOrNull
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional(readOnly = true)
class ShopService(
    private val itemRepository: ItemRepository,
    private val userItemRepository: UserItemRepository,
    private val userRepository: UserRepository,
    private val coinTransactionRepository: CoinTransactionRepository,
) {
    /** 7.1 상점 목록 (가격 오름차순). 아바타 아이템은 내 체형 것만, 공용 아이템(가구 등)은 항상 나온다. */
    fun list(userId: Long, type: ItemType?, category: ItemCategory?, page: Int, size: Int): PageResponse<ItemResponse> {
        val gender = userRepository.findByIdOrNull(userId)?.gender
        val result = itemRepository.findShop(type, category, gender, PageRequest.of(page.coerceAtLeast(0), size.coerceIn(1, 100)))
        val owned = userItemRepository.findOwnedItemIds(userId, result.content.map { it.id })
        return PageResponse.from(result) { ItemResponse.from(it, owned = it.id in owned) }
    }

    fun detail(userId: Long, itemId: Long): ItemResponse {
        val item = itemRepository.findByIdOrNull(itemId)?.takeIf { it.active } ?: throw NotFoundException(ErrorCode.ITEM_NOT_FOUND)
        return ItemResponse.from(item, owned = userItemRepository.existsByUserIdAndItemId(userId, itemId))
    }

    /** 7.1.1 여러 아이템 한 번에 조회. 다른 사용자의 아바타를 그릴 때 쓰므로 체형으로 거르지 않는다. */
    fun batch(userId: Long, ids: List<Long>): List<ItemResponse> {
        if (ids.isEmpty()) return emptyList()
        // 중복을 뺀 뒤에 센다: 멤버 30명의 착용 아이템을 그대로 이어 보내면 180개지만 대부분 같은 기본 아이템이다
        val distinct = ids.distinct()
        if (distinct.size > MAX_BATCH) throw BusinessException(ErrorCode.VALIDATION_ERROR, "ids는 서로 다른 값 기준 최대 ${MAX_BATCH}개까지 보낼 수 있습니다.")
        val owned = userItemRepository.findOwnedItemIds(userId, distinct)
        return itemRepository.findAllByIdInAndActiveTrue(distinct).sortedBy { it.id }.map { ItemResponse.from(it, owned = it.id in owned) }
    }

    /**
     * 7.2 구매. 사용자 행 잠금 → 잔액 확인 → 차감 → user_items → coin_transactions 를 한 트랜잭션으로.
     * (user_id, item_id) 유니크로 동시 구매 시에도 이중 지급을 막는다.
     */
    @Transactional
    fun purchase(userId: Long, itemId: Long): PurchaseResponse {
        val item = itemRepository.findByIdOrNull(itemId)?.takeIf { it.active } ?: throw NotFoundException(ErrorCode.ITEM_NOT_FOUND)
        val user = userRepository.findByIdForUpdate(userId) ?: throw NotFoundException(ErrorCode.USER_NOT_FOUND)
        if (userItemRepository.existsByUserIdAndItemId(userId, itemId)) throw BusinessException(ErrorCode.ITEM_ALREADY_OWNED)
        if (!item.usableBy(user.gender)) throw BusinessException(ErrorCode.ITEM_GENDER_MISMATCH)
        if (user.coins < item.price) throw BusinessException(ErrorCode.INSUFFICIENT_COINS)
        user.addCoins(-item.price)
        try {
            userItemRepository.saveAndFlush(UserItem(userId, itemId, AcquiredBy.SHOP))
        } catch (e: DataIntegrityViolationException) {
            throw BusinessException(ErrorCode.ITEM_ALREADY_OWNED)
        }
        coinTransactionRepository.save(
            CoinTransaction(userId = userId, amount = -item.price, balanceAfter = user.coins, reason = CoinReason.PURCHASE, refId = itemId),
        )
        return PurchaseResponse(itemId, user.coins)
    }

    companion object {
        const val MAX_BATCH = 100
    }
}
