package com.dq.backend.domain.moderation.repository

import com.dq.backend.domain.moderation.entity.UserBlock
import com.dq.backend.domain.moderation.entity.UserBlockId
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import java.time.Instant

interface UserBlockRepository : JpaRepository<UserBlock, UserBlockId> {

    /** 같은 요청이 겹쳐도(연속 탭) 한 번만 들어간다 */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(value = "insert into user_blocks (blocker_id, blocked_id, created_at) values (:blockerId, :blockedId, :now) on conflict do nothing", nativeQuery = true)
    fun insertIfAbsent(blockerId: Long, blockedId: Long, now: Instant): Int

    fun findAllByIdBlockerIdOrderByCreatedAtDesc(blockerId: Long): List<UserBlock>

    /** candidates 중 target 을 차단한 사람 */
    @Query("select b.id.blockerId from UserBlock b where b.id.blockedId = :blockedId and b.id.blockerId in :candidates")
    fun findBlockerIdsAmong(blockedId: Long, candidates: Collection<Long>): Set<Long>

    /** 탈퇴: 내가 건 차단과 나를 향한 차단을 모두 지운다 */
    @Modifying
    @Query("delete from UserBlock b where b.id.blockerId = :userId or b.id.blockedId = :userId")
    fun deleteAllInvolving(userId: Long): Int
}
