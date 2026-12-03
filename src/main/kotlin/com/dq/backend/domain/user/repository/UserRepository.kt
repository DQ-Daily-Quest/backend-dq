package com.dq.backend.domain.user.repository

import com.dq.backend.domain.user.entity.User
import jakarta.persistence.LockModeType
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional

interface UserRepository : JpaRepository<User, Long> {
    fun findByEmail(email: String): User?
    fun existsByEmail(email: String): Boolean
    fun existsByNickname(nickname: String): Boolean
    fun existsByNicknameAndIdNot(nickname: String, id: Long): Boolean

    /** 인증 필터용: 살아 있는(탈퇴하지 않은) 사용자인지 */
    fun existsByIdAndDeletedAtIsNull(id: Long): Boolean

    /** 코인 증감·구매 시 사용자 행 잠금 */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where u.id = :id")
    fun findByIdForUpdate(id: Long): User?

    /** 푸시 대상 토큰 (등록된 사용자만) */
    @Query("select u.id from User u where u.id in :userIds and u.language = 'en'")
    fun findEnglishUserIds(userIds: Collection<Long>): List<Long>

    @Query("select u.fcmToken from User u where u.id in :userIds and u.fcmToken is not null")
    fun findFcmTokens(userIds: Collection<Long>): List<String>

    /** 같은 기기 토큰을 가진 다른 계정에서 토큰을 뗀다 (한 기기에서 계정을 바꿨을 때 이전 계정으로 가던 푸시 차단). */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update User u set u.fcmToken = null where u.fcmToken = :token and u.id <> :userId")
    fun detachFcmTokenFromOthers(token: String, userId: Long): Int

    /** 만료·무효 토큰 정리. 커밋 이후(afterCommit) 콜백에서 불리므로 자체 트랜잭션으로 실행한다. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    @Modifying(clearAutomatically = true)
    @Query("update User u set u.fcmToken = null where u.fcmToken in :tokens")
    fun clearFcmTokens(tokens: Collection<String>): Int
}
