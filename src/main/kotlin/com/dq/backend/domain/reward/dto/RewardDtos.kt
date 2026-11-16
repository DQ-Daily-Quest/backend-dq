package com.dq.backend.domain.reward.dto

import com.dq.backend.domain.reward.entity.AcquiredBy
import com.dq.backend.domain.reward.entity.CoinReason
import com.dq.backend.domain.reward.entity.CoinTransaction
import com.dq.backend.domain.reward.entity.Item
import com.dq.backend.domain.reward.entity.ItemCategory
import com.dq.backend.domain.reward.entity.ItemType
import com.dq.backend.domain.reward.entity.UserItem
import java.time.Instant

/** 7.1 아이템 */
data class ItemResponse(
    val itemId: Long,
    val name: String,
    val type: ItemType,
    val category: ItemCategory,
    val price: Int,
    val imageUrl: String?,
    val modelUrl: String?,
    val isDefault: Boolean,
    val owned: Boolean,
) {
    companion object {
        fun from(i: Item, owned: Boolean) = ItemResponse(i.id, i.name, i.type, i.category, i.price, i.imageUrl, i.modelUrl, i.isDefault, owned)
    }
}

/** 7.3 내 아이템 */
data class MyItemResponse(
    val itemId: Long,
    val name: String,
    val type: ItemType,
    val category: ItemCategory,
    val price: Int,
    val imageUrl: String?,
    val modelUrl: String?,
    val isDefault: Boolean,
    val owned: Boolean = true,
    val acquiredAt: Instant,
    val acquiredBy: AcquiredBy,
    val equipped: Boolean,
) {
    companion object {
        fun from(i: Item, ui: UserItem, equipped: Boolean) = MyItemResponse(
            i.id, i.name, i.type, i.category, i.price, i.imageUrl, i.modelUrl, i.isDefault, true, ui.acquiredAt, ui.acquiredBy, equipped,
        )
    }
}

/** 7.2 구매 응답 */
data class PurchaseResponse(val itemId: Long, val remainingCoins: Int)

/** 7.4 코인 내역 */
data class CoinTransactionResponse(
    val transactionId: Long,
    val amount: Int,
    val balanceAfter: Int,
    val reason: CoinReason,
    val refId: Long?,
    val createdAt: Instant,
) {
    companion object {
        fun from(t: CoinTransaction) = CoinTransactionResponse(t.id, t.amount, t.balanceAfter, t.reason, t.refId, t.createdAt)
    }
}
