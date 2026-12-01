package com.dq.backend.domain.proof.repository

import com.dq.backend.domain.proof.entity.ProofView
import com.dq.backend.domain.proof.entity.ProofViewId
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import java.time.Instant

interface ProofViewRepository : JpaRepository<ProofView, ProofViewId> {
    @Query("select v.id.proofId from ProofView v where v.id.userId = :userId and v.id.proofId in :proofIds")
    fun findViewedProofIds(userId: Long, proofIds: Collection<Long>): Set<Long>

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update ProofView v set v.viewedAt = :now where v.id.proofId = :proofId and v.id.userId = :userId")
    fun touch(proofId: Long, userId: Long, now: Instant): Int

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(value = "insert into proof_views (proof_id, user_id, viewed_at) values (:proofId, :userId, :now) on conflict do nothing", nativeQuery = true)
    fun insertIfAbsent(proofId: Long, userId: Long, now: Instant): Int

    @Modifying
    @Query("delete from ProofView v where v.id.proofId = :proofId")
    fun deleteAllByProofId(proofId: Long): Int

    @Modifying
    @Query("delete from ProofView v where v.id.proofId in :proofIds")
    fun deleteAllByProofIdIn(proofIds: Collection<Long>): Int
}
