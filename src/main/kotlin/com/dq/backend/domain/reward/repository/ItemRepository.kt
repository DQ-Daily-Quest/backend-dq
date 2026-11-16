package com.dq.backend.domain.reward.repository

import com.dq.backend.domain.reward.entity.Item
import com.dq.backend.domain.reward.entity.ItemCategory
import com.dq.backend.domain.reward.entity.ItemType
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query

interface ItemRepository : JpaRepository<Item, Long> {
    @Query(
        value = """
            select i from Item i
            where i.active = true and (:type is null or i.type = :type) and (:category is null or i.category = :category)
            order by i.price asc, i.id asc
        """,
        countQuery = "select count(i) from Item i where i.active = true and (:type is null or i.type = :type) and (:category is null or i.category = :category)",
    )
    fun findShop(type: ItemType?, category: ItemCategory?, pageable: Pageable): Page<Item>

    fun findAllByIsDefaultTrueAndActiveTrue(): List<Item>
}
