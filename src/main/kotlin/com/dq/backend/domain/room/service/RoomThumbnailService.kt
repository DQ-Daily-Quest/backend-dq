package com.dq.backend.domain.room.service

import com.dq.backend.domain.decor.repository.UserRoomRepository
import com.dq.backend.domain.room.repository.RoomRepository
import com.dq.backend.global.error.BusinessException
import com.dq.backend.global.error.ErrorCode
import com.dq.backend.global.storage.StorageService
import jakarta.annotation.PostConstruct
import org.slf4j.LoggerFactory
import org.springframework.core.io.ClassPathResource
import org.springframework.stereotype.Service
import org.springframework.transaction.support.TransactionSynchronization
import org.springframework.transaction.support.TransactionSynchronizationManager

/**
 * 방 대표 사진(그룹 방 rooms.thumbnail_url, 개인 방 user_rooms.thumbnail_url) 검사와 옛 파일 정리 (api.md 8.2, 8.5).
 * 사진은 앱이 꾸민 방을 캡처해 POST /uploads (purpose=ROOM_THUMBNAIL) 로 올린 것이다.
 */
@Service
class RoomThumbnailService(
    private val storage: StorageService,
    private val roomRepository: RoomRepository,
    private val userRoomRepository: UserRoomRepository,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    companion object {
        const val FOLDER = "rooms/"
        const val MAX_URL_LENGTH = 512
        private const val THUMB_SUFFIX = "_thumb"
        private val EXTENSIONS = listOf("jpg", "png", "webp")

        /** 기본 빈 방 그림. 어느 방의 것도 아니라서 DB 에 저장하지 않고 지우지도 않는다. 그림을 바꿀 때는 파일 이름의 버전을 올린다(1년 캐시). */
        const val DEFAULT_FOLDER = "rooms/default/"
        const val DEFAULT_KEY = "${DEFAULT_FOLDER}room_empty_v1.png"
        private const val DEFAULT_RESOURCE = "defaults/room_empty_v1.png"
    }

    /** 기본 빈 방 그림의 주소. 올리지 못했으면 null 이고, 그때는 사진 없는 방이 예전처럼 null 로 나간다. */
    @Volatile
    private var defaultUrl: String? = null

    /** 서버가 뜰 때 기본 빈 방 그림을 저장소에 올려 둔다(같은 이름으로 덮어쓰므로 여러 번 해도 같다). 실패해도 서버는 뜬다. */
    @PostConstruct
    fun publishDefault() {
        defaultUrl = try {
            val bytes = ClassPathResource(DEFAULT_RESOURCE).inputStream.use { it.readAllBytes() }
            storage.store(DEFAULT_KEY, bytes, "image/png")
        } catch (e: Exception) {
            log.warn("기본 빈 방 그림을 올리지 못했습니다: {}", e.message)
            null
        }
    }

    /** 응답용: 방 사진이 없으면 기본 빈 방 그림을 준다 (api.md 4.1). */
    fun orDefault(url: String?): String? = url ?: defaultUrl

    /** 앱이 기본 그림 주소를 그대로 되돌려 보낸 경우를 가려낸다. 그 방에는 "사진 없음"으로 저장한다. */
    fun isDefault(url: String): Boolean = storage.keyOf(url.trim())?.startsWith(DEFAULT_FOLDER) == true

    /**
     * 그룹 방 사진으로 받아도 되는 주소인지 확인한다: 우리 저장소의 rooms/ 아래 파일이고, 다른 방(그룹·개인)이 쓰고 있지 않아야 한다.
     * (남의 방 사진 주소를 넣었다가 바꾸면 그 방의 파일이 지워지는 것을 막는다)
     */
    fun validate(url: String, roomId: Long): String {
        val trimmed = ownFile(url)
        if (roomRepository.existsByThumbnailUrlAndIdNot(trimmed, roomId) || userRoomRepository.existsByThumbnailUrl(trimmed)) inUse()
        return trimmed
    }

    /** 개인 방 사진으로 받아도 되는 주소인지 확인한다. 규칙은 validate 와 같다. */
    fun validateForUser(url: String, userId: Long): String {
        val trimmed = ownFile(url)
        if (roomRepository.existsByThumbnailUrl(trimmed) || userRoomRepository.existsByThumbnailUrlAndUserIdNot(trimmed, userId)) inUse()
        return trimmed
    }

    private fun ownFile(url: String): String {
        val trimmed = url.trim()
        val key = storage.keyOf(trimmed)
        if (trimmed.length > MAX_URL_LENGTH || key == null || !key.startsWith(FOLDER)) {
            throw BusinessException(ErrorCode.VALIDATION_ERROR, "thumbnailUrl 은 POST /uploads (purpose=ROOM_THUMBNAIL) 로 올린 파일의 주소여야 합니다.")
        }
        return trimmed
    }

    private fun inUse(): Nothing = throw BusinessException(ErrorCode.VALIDATION_ERROR, "다른 방이 쓰고 있는 사진입니다.")

    /**
     * 더 이상 쓰지 않는 사진을 지운다. 원본과 서버가 만든 썸네일(_thumb.jpg)을 함께 지운다.
     * 트랜잭션이 확정된 뒤에 지우고(저장이 취소됐는데 파일만 사라지는 일 방지), 실패해도 요청은 성공으로 둔다.
     */
    fun deleteAfterCommit(url: String?) {
        val key = url?.let { storage.keyOf(it) }?.takeIf { it.startsWith(FOLDER) && !it.startsWith(DEFAULT_FOLDER) } ?: return
        val base = key.substringBeforeLast('.').removeSuffix(THUMB_SUFFIX)
        val keys = EXTENSIONS.map { "$base.$it" } + "$base$THUMB_SUFFIX.jpg"
        afterCommit {
            keys.forEach { k ->
                try {
                    storage.delete(k)
                } catch (e: Exception) {
                    log.warn("룸 사진 삭제 실패: {} ({})", k, e.message)
                }
            }
        }
    }

    private fun afterCommit(action: () -> Unit) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(object : TransactionSynchronization {
                override fun afterCommit() = action()
            })
        } else {
            action()
        }
    }
}
