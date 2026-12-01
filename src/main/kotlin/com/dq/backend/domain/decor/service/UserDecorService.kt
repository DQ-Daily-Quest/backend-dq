package com.dq.backend.domain.decor.service

import com.dq.backend.domain.decor.dto.AvailableItemResponse
import com.dq.backend.domain.decor.dto.DecorItemBrief
import com.dq.backend.domain.decor.dto.PlacementResponse
import com.dq.backend.domain.decor.dto.SaveDecorationsRequest
import com.dq.backend.domain.decor.dto.UserDecorationsResponse
import com.dq.backend.domain.decor.entity.UserDecoration
import com.dq.backend.domain.decor.entity.UserRoom
import com.dq.backend.domain.decor.repository.UserDecorationRepository
import com.dq.backend.domain.decor.repository.UserRoomRepository
import com.dq.backend.domain.reward.entity.Item
import com.dq.backend.domain.reward.entity.ItemType
import com.dq.backend.domain.reward.repository.ItemRepository
import com.dq.backend.domain.reward.repository.UserItemRepository
import com.dq.backend.domain.room.dto.UserBrief
import com.dq.backend.domain.room.service.RoomThumbnailService
import com.dq.backend.domain.user.entity.User
import com.dq.backend.domain.user.repository.UserRepository
import com.dq.backend.global.error.BusinessException
import com.dq.backend.global.error.ErrorCode
import com.dq.backend.global.error.NotFoundException
import org.springframework.data.repository.findByIdOrNull
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Instant

/**
 * 개인 방 꾸미기 (api.md 8.4~8.7). 사람마다 방이 하나 있고 주인만 고친다. 보는 것은 로그인한 누구나(공개 프로필과 같은 범위).
 * 그룹 방(DecorService)과 저장이 따로라서 같은 가구를 양쪽에 놓을 수 있다.
 */
@Service
@Transactional(readOnly = true)
class UserDecorService(
    private val userRepository: UserRepository,
    private val userRoomRepository: UserRoomRepository,
    private val decorationRepository: UserDecorationRepository,
    private val itemRepository: ItemRepository,
    private val userItemRepository: UserItemRepository,
    private val roomThumbnailService: RoomThumbnailService,
) {
    companion object {
        /** 한 사람은 같은 아이템을 하나만 가진다(상점 규칙). 그래서 개인 방에는 종류마다 하나씩만 놓인다. */
        const val OWNED_PER_ITEM = 1
    }

    /** 8.4, 8.7 방 조회. 저장한 적이 없으면 빈 방 */
    fun get(ownerId: Long): UserDecorationsResponse = toResponse(liveUser(ownerId))

    /** 8.5 내 방 저장 (전체 덮어쓰기). 내가 가진 가구만, 종류마다 하나씩 */
    @Transactional
    fun save(userId: Long, request: SaveDecorationsRequest): UserDecorationsResponse {
        // 같은 사람이 동시에 두 번 저장해도 배치가 섞이지 않게 사용자 행을 잠근다
        val user = userRepository.findByIdForUpdate(userId)?.takeIf { !it.isDeleted } ?: throw NotFoundException(ErrorCode.USER_NOT_FOUND)
        val owned = userItemRepository.findAllItemIds(userId)
        val room = userRoomRepository.findByIdOrNull(userId) ?: UserRoom(userId)

        // 배경: 키를 보내지 않았으면(null) 그대로 둔다. Optional.empty = 배경 없음
        request.backgroundItemId?.let { requested ->
            requested.ifPresent { bgId ->
                val bg = furniture(bgId)
                if (bg.category !in DecorService.BACKGROUND_CATEGORIES) throw BusinessException(ErrorCode.VALIDATION_ERROR, "배경은 WALL 또는 FLOOR 아이템이어야 합니다.")
                if (bgId !in owned) throw BusinessException(ErrorCode.ITEM_NOT_OWNED, "${bg.name}을(를) 보유하고 있지 않습니다.")
            }
            room.backgroundItemId = requested.orElse(null)
        }

        // 배치: 키를 보내지 않았으면 그대로 둔다. 보냈으면 전체 교체
        request.placements?.let { placements ->
            val items = itemRepository.findAllById(placements.map { it.itemId }.distinct()).associateBy { it.id }
            val used = mutableSetOf<Long>()
            val rows = placements.map { p ->
                val item = items[p.itemId]?.takeIf { it.active && it.type == ItemType.FURNITURE }
                    ?: throw NotFoundException(ErrorCode.ITEM_NOT_FOUND, "가구 아이템이 아닙니다: ${p.itemId}")
                if (p.itemId !in owned) throw BusinessException(ErrorCode.ITEM_NOT_OWNED, "${item.name}을(를) 보유하고 있지 않습니다.")
                if (!used.add(p.itemId)) throw BusinessException(ErrorCode.ITEM_NOT_OWNED, "${item.name}은(는) 보유 수($OWNED_PER_ITEM)를 넘겨 배치할 수 없습니다.")
                UserDecoration(userId = userId, itemId = p.itemId, x = p.x, y = p.y, z = p.z, rotation = p.rotation)
            }
            decorationRepository.deleteAllByUserId(userId)
            decorationRepository.saveAll(rows)
        }

        // 대표 사진: 키를 보내지 않았으면 그대로 둔다. 바뀌면 옛 파일을 지운다(저장이 확정된 뒤)
        request.thumbnailUrl?.let { requested ->
            val next = requested.map { it.trim() }.filter { it.isNotEmpty() && !roomThumbnailService.isDefault(it) }.map { roomThumbnailService.validateForUser(it, userId) }.orElse(null)
            val previous = room.thumbnailUrl
            if (next != previous) {
                room.thumbnailUrl = next
                roomThumbnailService.deleteAfterCommit(previous)
            }
        }
        room.updatedAt = Instant.now()
        userRoomRepository.save(room)
        return toResponse(user, room)
    }

    /** 8.6 내 방에 놓을 수 있는 것: 내가 가진 가구와 배경 */
    fun available(userId: Long): List<AvailableItemResponse> {
        val user = liveUser(userId)
        val owned = userItemRepository.findAllItemIds(userId)
        if (owned.isEmpty()) return emptyList()
        val placed = decorationRepository.findAllByUserIdOrderByZAscIdAsc(userId).groupingBy { it.itemId }.eachCount()
        val me = listOf(UserBrief.from(user))
        return itemRepository.findAllById(owned).filter { it.active && it.type == ItemType.FURNITURE }.sortedBy { it.category }.map { item ->
            AvailableItemResponse(item = DecorItemBrief.from(item), ownerCount = OWNED_PER_ITEM, placedCount = placed[item.id] ?: 0, owners = me)
        }
    }

    /** 방 대표 사진 주소 (공개 프로필용). 없으면 기본 빈 방 그림 */
    fun thumbnailUrlOf(userId: Long): String? = roomThumbnailService.orDefault(userRoomRepository.findByIdOrNull(userId)?.thumbnailUrl)

    /** 회원 탈퇴: 그 사람의 방과 방 사진을 지운다. 호출한 쪽의 트랜잭션 안에서 실행된다. */
    @Transactional
    fun removeAll(userId: Long) {
        decorationRepository.deleteAllByUserId(userId)
        userRoomRepository.findByIdOrNull(userId)?.let { room ->
            roomThumbnailService.deleteAfterCommit(room.thumbnailUrl)
            userRoomRepository.delete(room)
        }
    }

    // ---------- 내부 ----------

    private fun liveUser(userId: Long): User =
        userRepository.findByIdOrNull(userId)?.takeIf { !it.isDeleted } ?: throw NotFoundException(ErrorCode.USER_NOT_FOUND)

    private fun furniture(itemId: Long): Item =
        itemRepository.findByIdOrNull(itemId)?.takeIf { it.active && it.type == ItemType.FURNITURE }
            ?: throw NotFoundException(ErrorCode.ITEM_NOT_FOUND, "가구 아이템이 아닙니다: $itemId")

    private fun toResponse(user: User, room: UserRoom? = userRoomRepository.findByIdOrNull(user.id)): UserDecorationsResponse {
        val rows = decorationRepository.findAllByUserIdOrderByZAscIdAsc(user.id)
        val items = itemRepository.findAllById((rows.map { it.itemId } + listOfNotNull(room?.backgroundItemId)).distinct()).associateBy { it.id }
        return UserDecorationsResponse(
            userId = user.id,
            background = room?.backgroundItemId?.let { items[it] }?.let { DecorItemBrief.from(it) },
            placements = rows.mapNotNull { d -> items[d.itemId]?.let { PlacementResponse.from(d, it) } },
            thumbnailUrl = roomThumbnailService.orDefault(room?.thumbnailUrl),
            updatedAt = room?.updatedAt,
            updatedBy = room?.let { UserBrief.from(user) },
        )
    }
}
