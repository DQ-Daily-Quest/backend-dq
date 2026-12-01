package com.dq.backend.domain.proof.service

import com.dq.backend.domain.notification.repository.NotificationRepository
import com.dq.backend.domain.proof.entity.Proof
import com.dq.backend.domain.proof.repository.ProofReactionRepository
import com.dq.backend.domain.proof.repository.ProofRepository
import com.dq.backend.domain.proof.repository.ProofViewRepository
import com.dq.backend.domain.proof.repository.ProofVoteRepository
import com.dq.backend.global.storage.StorageService
import com.dq.backend.global.tx.runAfterCommit
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

/**
 * 인증을 지울 때 딸린 기록(투표·리액션·조회·알림)과 올린 파일(사진·영상·썸네일)을 함께 정리한다.
 * 회원 탈퇴(api.md 3.6)와 인증 삭제(6.8)에서 쓴다.
 */
@Service
class ProofCleanupService(
    private val proofRepository: ProofRepository,
    private val voteRepository: ProofVoteRepository,
    private val reactionRepository: ProofReactionRepository,
    private val viewRepository: ProofViewRepository,
    private val notificationRepository: NotificationRepository,
    private val storage: StorageService,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    companion object {
        /** POST /uploads 가 인증 파일을 두는 폴더. 이 밖의 파일(방 사진, 기본 그림)은 인증에 주소가 적혀 있어도 지우지 않는다. */
        const val FOLDER = "proofs/"
        private const val THUMB_SUFFIX = "_thumb"
    }

    /** 탈퇴: 이 사용자가 올린 인증을 상태와 관계없이 모두 지운다. 지운 건수를 돌려준다. */
    @Transactional
    fun removeAllOf(userId: Long): Int {
        val proofs = proofRepository.findAllByUserId(userId)
        remove(proofs)
        return proofs.size
    }

    /** 인증과 딸린 기록을 지우고, 파일은 트랜잭션이 확정된 뒤에 지운다. */
    @Transactional
    fun remove(proofs: List<Proof>) {
        if (proofs.isEmpty()) return
        val ids = proofs.map { it.id }
        val keys = fileKeys(proofs)
        voteRepository.deleteAllByProofIdIn(ids)
        reactionRepository.deleteAllByProofIdIn(ids)
        viewRepository.deleteAllByProofIdIn(ids)
        notificationRepository.deleteAllByProofIdIn(ids) // 눌러도 열 수 없는 알림을 남기지 않는다
        proofRepository.deleteAllByIdInBatch(ids)
        runAfterCommit {
            keys.forEach { key ->
                try {
                    storage.delete(key)
                } catch (e: Exception) {
                    log.warn("인증 파일 삭제 실패: {} ({})", key, e.message)
                }
            }
        }
    }

    /**
     * 지울 파일. 우리 저장소의 proofs/ 아래 파일만, 그리고 지우는 인증 말고는 아무 인증도 쓰지 않는 파일만 고른다
     * (mediaUrl 은 앱이 보내는 값이라, 남의 파일 주소를 적어 두고 탈퇴해서 그 파일을 지우는 일을 막는다).
     * 서버가 만든 썸네일(_thumb.jpg)은 인증에 주소가 없어도 원본과 함께 지운다.
     */
    private fun fileKeys(proofs: List<Proof>): Set<String> {
        val ids = proofs.map { it.id }
        return proofs.flatMap { listOfNotNull(it.mediaUrl, it.thumbnailUrl) }.distinct()
            .filter { url -> !proofRepository.existsOtherUsingFile(url, ids) }
            .mapNotNull { storage.keyOf(it) }
            .filter { it.startsWith(FOLDER) }
            .flatMap { key ->
                val base = key.substringBeforeLast('.')
                if (base.endsWith(THUMB_SUFFIX)) listOf(key) else listOf(key, "$base$THUMB_SUFFIX.jpg")
            }
            .toSet()
    }
}
