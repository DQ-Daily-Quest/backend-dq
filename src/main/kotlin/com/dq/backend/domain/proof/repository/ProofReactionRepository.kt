package com.dq.backend.domain.proof.repository

import com.dq.backend.domain.proof.entity.ProofReaction
import com.dq.backend.domain.proof.entity.ProofReactionId
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query

interface ProofReactionRepository : JpaRepository<ProofReaction, ProofReactionId> {
    fun findAllByIdProofId(proofId: Long): List<ProofReaction>

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(value = "insert into proof_reactions (proof_id, user_id, emoji) values (:proofId, :userId, :emoji) on conflict do nothing", nativeQuery = true)
    fun insertIfAbsent(proofId: Long, userId: Long, emoji: String): Int

    @Modifying
    @Query("delete from ProofReaction r where r.id.proofId = :proofId")
    fun deleteAllByProofId(proofId: Long): Int

    @Modifying
    @Query("delete from ProofReaction r where r.id.proofId in :proofIds")
    fun deleteAllByProofIdIn(proofIds: Collection<Long>): Int
}
