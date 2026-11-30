package com.dq.backend.domain.decor.repository

import com.dq.backend.domain.decor.entity.RoomDecoration
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query

interface RoomDecorationRepository : JpaRepository<RoomDecoration, Long> {
    fun findAllByRoomIdOrderByZAscIdAsc(roomId: Long): List<RoomDecoration>

    @Modifying
    @Query("delete from RoomDecoration d where d.roomId = :roomId")
    fun deleteAllByRoomId(roomId: Long): Int
}
