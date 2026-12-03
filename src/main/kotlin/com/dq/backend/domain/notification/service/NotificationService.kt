package com.dq.backend.domain.notification.service

import com.dq.backend.domain.notification.dto.NotificationResponse
import com.dq.backend.domain.notification.dto.UnreadCountResponse
import com.dq.backend.domain.notification.entity.Notification
import com.dq.backend.domain.notification.entity.NotificationType
import com.dq.backend.domain.notification.push.PushExecutorConfig
import com.dq.backend.domain.notification.push.PushSender
import com.dq.backend.domain.notification.repository.NotificationRepository
import com.dq.backend.domain.user.repository.UserRepository
import com.dq.backend.global.common.PageResponse
import com.dq.backend.global.error.ErrorCode
import com.dq.backend.global.error.NotFoundException
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.data.domain.PageRequest
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionSynchronization
import org.springframework.transaction.support.TransactionSynchronizationManager
import java.time.Instant
import java.util.concurrent.Executor

/**
 * 알림 저장 + 푸시 발송 (api.md 9장).
 * - 알림 행은 호출자 트랜잭션 안에서 저장되고, 푸시는 **커밋 이후**에만 나간다 (롤백된 이벤트에 푸시가 나가지 않도록).
 * - 푸시 실패는 비즈니스 흐름에 영향을 주지 않는다 (로그만).
 */
@Service
@Transactional(readOnly = true)
class NotificationService(
    private val notificationRepository: NotificationRepository,
    private val userRepository: UserRepository,
    private val pushSender: PushSender,
    @Qualifier(PushExecutorConfig.PUSH_EXECUTOR) private val pushExecutor: Executor,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    companion object { const val MAX_PAGE_SIZE = 100 }

    data class Refs(val roomId: Long? = null, val missionId: Long? = null, val proofId: Long? = null)

    /** 알림 글. 받는 사람의 언어(users.language)에 맞춰 한국어 또는 영어를 저장·발송한다. */
    data class Text(val title: String, val body: String, val titleEn: String, val bodyEn: String) {
        fun forEnglish(english: Boolean) = if (english) titleEn to bodyEn else title to body
    }

    // ---------- 발송 (도메인 서비스에서 호출) ----------

    /**
     * 수신자들에게 알림을 저장하고, 커밋 후 푸시를 보낸다. 수신자가 없으면 아무 것도 하지 않는다.
     * 글은 받는 사람의 언어로 만든다 (영어 사용자는 [Text.titleEn]·[Text.bodyEn]).
     */
    @Transactional(propagation = Propagation.MANDATORY)
    fun notify(recipientIds: Collection<Long>, type: NotificationType, text: Text, refs: Refs = Refs()) {
        val ids = recipientIds.distinct()
        if (ids.isEmpty()) return
        val english = userRepository.findEnglishUserIds(ids).toSet()
        val groups = ids.groupBy { it in english }
        notificationRepository.saveAll(
            ids.map {
                val (title, body) = text.forEnglish(it in english)
                Notification(userId = it, type = type, title = title, body = body, roomId = refs.roomId, missionId = refs.missionId, proofId = refs.proofId)
            },
        )
        val data = buildMap {
            put("type", type.name)
            refs.roomId?.let { put("roomId", it.toString()) }
            refs.missionId?.let { put("missionId", it.toString()) }
            refs.proofId?.let { put("proofId", it.toString()) }
        }
        // 커밋된 뒤, 요청 스레드가 아닌 푸시 전용 스레드에서 보낸다 (토큰 조회도 그쪽에서 한다).
        afterCommit {
            groups.forEach { (isEnglish, userIds) ->
                val (title, body) = text.forEnglish(isEnglish)
                pushExecutor.execute { push(userIds, title, body, data) }
            }
        }
    }

    private fun push(userIds: List<Long>, title: String, body: String, data: Map<String, String>) {
        try {
            val tokens = userRepository.findFcmTokens(userIds)
            if (tokens.isEmpty()) return
            val invalid = pushSender.send(tokens, title, body, data)
            if (invalid.isNotEmpty()) {
                val n = userRepository.clearFcmTokens(invalid)
                log.info("만료된 FCM 토큰 {}개 정리", n)
            }
        } catch (e: Exception) {
            log.warn("푸시 발송 중 오류 (무시): {}", e.message)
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

    // ---------- 조회·읽음 (api.md 9장 API) ----------

    fun list(userId: Long, unreadOnly: Boolean, page: Int, size: Int): PageResponse<NotificationResponse> {
        val pageable = PageRequest.of(page.coerceAtLeast(0), size.coerceIn(1, MAX_PAGE_SIZE))
        val result = if (unreadOnly) notificationRepository.findAllByUserIdAndReadAtIsNullOrderByCreatedAtDescIdDesc(userId, pageable)
        else notificationRepository.findAllByUserIdOrderByCreatedAtDescIdDesc(userId, pageable)
        return PageResponse.from(result, NotificationResponse::from)
    }

    fun unreadCount(userId: Long) = UnreadCountResponse(notificationRepository.countByUserIdAndReadAtIsNull(userId))

    @Transactional
    fun markRead(userId: Long, notificationId: Long) {
        val n = notificationRepository.findByIdAndUserId(notificationId, userId) ?: throw NotFoundException(ErrorCode.NOTIFICATION_NOT_FOUND)
        if (!n.isRead()) n.readAt = Instant.now()
    }

    @Transactional
    fun markAllRead(userId: Long) {
        notificationRepository.markAllRead(userId, Instant.now())
    }
}
