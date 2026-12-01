package com.dq.backend.domain.decor.service

import com.dq.backend.domain.decor.dto.AvailableItemResponse
import com.dq.backend.domain.decor.dto.DecorItemBrief
import com.dq.backend.domain.decor.dto.DecorationsResponse
import com.dq.backend.domain.decor.dto.PlacementResponse
import com.dq.backend.domain.decor.dto.SaveDecorationsRequest
import com.dq.backend.domain.decor.entity.RoomDecoration
import com.dq.backend.domain.decor.repository.RoomDecorationRepository
import com.dq.backend.domain.reward.entity.Item
import com.dq.backend.domain.reward.entity.ItemCategory
import com.dq.backend.domain.reward.entity.ItemType
import com.dq.backend.domain.reward.repository.ItemRepository
import com.dq.backend.domain.reward.repository.UserItemRepository
import com.dq.backend.domain.room.dto.UserBrief
import com.dq.backend.domain.room.entity.Room
import com.dq.backend.domain.room.repository.RoomMemberRepository
import com.dq.backend.domain.room.repository.RoomRepository
import com.dq.backend.domain.room.service.RoomThumbnailService
import com.dq.backend.domain.user.repository.UserRepository
import com.dq.backend.global.error.BusinessException
import com.dq.backend.global.error.ErrorCode
import com.dq.backend.global.error.ForbiddenException
import com.dq.backend.global.error.NotFoundException
import org.springframework.data.repository.findByIdOrNull
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Instant

@Service
@Transactional(readOnly = true)
class DecorService(
    private val roomRepository: RoomRepository,
    private val roomMemberRepository: RoomMemberRepository,
    private val decorationRepository: RoomDecorationRepository,
    private val itemRepository: ItemRepository,
    private val userItemRepository: UserItemRepository,
    private val userRepository: UserRepository,
    private val roomThumbnailService: RoomThumbnailService,
) {
    companion object {
        val BACKGROUND_CATEGORIES = setOf(ItemCategory.WALL, ItemCategory.FLOOR)
    }

    /** 8.1 배치 목록. 공개 룸은 누구나(둘러보기), 비공개 룸은 멤버만. 룸 상세(4.4)와 같은 규칙 */
    fun get(userId: Long, roomId: Long): DecorationsResponse {
        val room = getRoom(roomId)
        if (!room.isPublic) requireMember(roomId, userId)
        return toResponse(room)
    }

    /** 8.2 전체 배치 저장 (멤버, 마지막 저장 우선) */
    @Transactional
    fun save(userId: Long, roomId: Long, request: SaveDecorationsRequest): DecorationsResponse {
        val room = roomRepository.findByIdForUpdate(roomId) ?: throw NotFoundException(ErrorCode.ROOM_NOT_FOUND)
        requireMember(roomId, userId)
        val memberIds = roomMemberRepository.findAllByIdRoomIdOrderByJoinedAtAsc(roomId).map { it.userId }
        val ownersByItem = ownersByItem(memberIds) // itemId -> 보유 멤버 목록

        // 배경: 키를 보내지 않았으면(null) 그대로 둔다. Optional.empty = 배경 없음
        request.backgroundItemId?.let { requested ->
            requested.ifPresent { bgId ->
                val bg = furniture(bgId)
                if (bg.category !in BACKGROUND_CATEGORIES) throw BusinessException(ErrorCode.VALIDATION_ERROR, "배경은 WALL 또는 FLOOR 아이템이어야 합니다.")
                if (ownersByItem[bgId].isNullOrEmpty()) throw BusinessException(ErrorCode.ITEM_NOT_OWNED_IN_ROOM, "${bg.name}을(를) 보유한 멤버가 없습니다.")
            }
            room.backgroundItemId = requested.orElse(null)
        }

        // 배치: 키를 보내지 않았으면 그대로 둔다. 보냈으면 전체 교체.
        // 아이템별 보유자 수만큼만 허용, owner 는 요청자 우선 그 다음 보유자 순서대로
        request.placements?.let { placements ->
            val items = itemRepository.findAllById(placements.map { it.itemId }.distinct()).associateBy { it.id }
            val used = mutableMapOf<Long, Int>()
            val rows = placements.map { p ->
                val item = items[p.itemId]?.takeIf { it.active && it.type == ItemType.FURNITURE }
                    ?: throw NotFoundException(ErrorCode.ITEM_NOT_FOUND, "가구 아이템이 아닙니다: ${p.itemId}")
                val owners = ownersByItem[p.itemId].orEmpty().sortedBy { if (it == userId) 0 else 1 }
                val n = used.getOrDefault(p.itemId, 0)
                if (n >= owners.size) throw BusinessException(ErrorCode.ITEM_NOT_OWNED_IN_ROOM, "${item.name}은(는) 멤버 보유 수(${owners.size})를 넘겨 배치할 수 없습니다.")
                used[p.itemId] = n + 1
                RoomDecoration(roomId = roomId, itemId = p.itemId, ownerId = owners[n], x = p.x, y = p.y, z = p.z, rotation = p.rotation)
            }
            decorationRepository.deleteAllByRoomId(roomId)
            decorationRepository.saveAll(rows)
        }
        // 대표 사진: 키를 보내지 않았으면 그대로 둔다. 바뀌면 옛 파일을 지운다(저장이 확정된 뒤).
        request.thumbnailUrl?.let { requested ->
            val next = requested.map { it.trim() }.filter { it.isNotEmpty() && !roomThumbnailService.isDefault(it) }.map { roomThumbnailService.validate(it, roomId) }.orElse(null)
            val previous = room.thumbnailUrl
            if (next != previous) {
                room.thumbnailUrl = next
                roomThumbnailService.deleteAfterCommit(previous)
            }
        }
        room.decorUpdatedAt = Instant.now()
        room.decorUpdatedBy = userId
        return toResponse(room)
    }

    /** 8.3 배치 가능한 가구: 멤버 중 누군가 보유한 FURNITURE */
    fun available(userId: Long, roomId: Long): List<AvailableItemResponse> {
        getRoom(roomId)
        requireMember(roomId, userId)
        val memberIds = roomMemberRepository.findAllByIdRoomIdOrderByJoinedAtAsc(roomId).map { it.userId }
        val ownersByItem = ownersByItem(memberIds)
        if (ownersByItem.isEmpty()) return emptyList()
        val items = itemRepository.findAllById(ownersByItem.keys).filter { it.active && it.type == ItemType.FURNITURE }
        val placed = decorationRepository.findAllByRoomIdOrderByZAscIdAsc(roomId).groupingBy { it.itemId }.eachCount()
        val users = userRepository.findAllById(memberIds).associateBy { it.id }
        return items.sortedBy { it.category }.map { item ->
            val owners = ownersByItem.getValue(item.id)
            AvailableItemResponse(
                item = DecorItemBrief.from(item),
                ownerCount = owners.size,
                placedCount = placed[item.id] ?: 0,
                owners = owners.mapNotNull { users[it] }.map { UserBrief.from(it) },
            )
        }
    }

    // ---------- 내부 ----------

    private fun ownersByItem(memberIds: List<Long>): Map<Long, List<Long>> {
        if (memberIds.isEmpty()) return emptyMap()
        return userItemRepository.findAllByUserIdIn(memberIds).groupBy({ it.itemId }, { it.userId })
    }

    private fun furniture(itemId: Long): Item =
        itemRepository.findByIdOrNull(itemId)?.takeIf { it.active && it.type == ItemType.FURNITURE }
            ?: throw NotFoundException(ErrorCode.ITEM_NOT_FOUND, "가구 아이템이 아닙니다: $itemId")

    private fun toResponse(room: Room): DecorationsResponse {
        val rows = decorationRepository.findAllByRoomIdOrderByZAscIdAsc(room.id)
        val items = itemRepository.findAllById((rows.map { it.itemId } + listOfNotNull(room.backgroundItemId)).distinct()).associateBy { it.id }
        return DecorationsResponse(
            roomId = room.id,
            background = room.backgroundItemId?.let { items[it] }?.let { DecorItemBrief.from(it) },
            placements = rows.mapNotNull { d -> items[d.itemId]?.let { PlacementResponse.from(d, it) } },
            thumbnailUrl = roomThumbnailService.orDefault(room.thumbnailUrl),
            updatedAt = room.decorUpdatedAt,
            updatedBy = room.decorUpdatedBy?.let { userRepository.findByIdOrNull(it) }?.let { UserBrief.from(it) },
        )
    }

    private fun getRoom(roomId: Long): Room =
        roomRepository.findByIdOrNull(roomId) ?: throw NotFoundException(ErrorCode.ROOM_NOT_FOUND)

    private fun requireMember(roomId: Long, userId: Long) {
        if (!roomMemberRepository.existsByIdRoomIdAndIdUserId(roomId, userId)) throw ForbiddenException()
    }
}
