package com.dq.backend.domain.reward.repository

import com.dq.backend.domain.reward.entity.Item
import com.dq.backend.domain.reward.entity.ItemCategory
import com.dq.backend.domain.reward.entity.ItemType
import com.dq.backend.domain.user.entity.Gender
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query

interface ItemRepository : JpaRepository<Item, Long> {
    @Query(
        value = """
            select i from Item i
            where i.active = true and (:type is null or i.type = :type) and (:category is null or i.category = :category)
              and (i.gender is null or i.gender = :gender)
            order by i.price asc, i.id asc
        """,
        countQuery = """
            select count(i) from Item i
            where i.active = true and (:type is null or i.type = :type) and (:category is null or i.category = :category)
              and (i.gender is null or i.gender = :gender)
        """,
    )
    fun findShop(type: ItemType?, category: ItemCategory?, gender: Gender?, pageable: Pageable): Page<Item>

    /** 기본 지급 대상: 공용 + 해당 체형. id 순(시드 순서)이 착용 우선순위다. */
    @Query("select i from Item i where i.isDefault = true and i.active = true and (i.gender is null or i.gender = :gender) order by i.id asc")
    fun findDefaults(gender: Gender?): List<Item>

    fun findAllByIdInAndActiveTrue(ids: Collection<Long>): List<Item>
}
