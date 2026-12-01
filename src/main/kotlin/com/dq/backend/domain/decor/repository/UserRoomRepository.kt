package com.dq.backend.domain.decor.repository

import com.dq.backend.domain.decor.entity.UserDecoration
import com.dq.backend.domain.decor.entity.UserRoom
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query

interface UserRoomRepository : JpaRepository<UserRoom, Long> {
    fun existsByThumbnailUrl(thumbnailUrl: String): Boolean
    fun existsByThumbnailUrlAndUserIdNot(thumbnailUrl: String, userId: Long): Boolean
}

interface UserDecorationRepository : JpaRepository<UserDecoration, Long> {
    fun findAllByUserIdOrderByZAscIdAsc(userId: Long): List<UserDecoration>

    @Modifying
    @Query("delete from UserDecoration d where d.userId = :userId")
    fun deleteAllByUserId(userId: Long): Int
}
