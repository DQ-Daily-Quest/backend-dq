package com.dq.backend.domain.proof.repository

import com.dq.backend.domain.proof.entity.Proof
import com.dq.backend.domain.proof.entity.ProofStatus
import jakarta.persistence.LockModeType
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Lock
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import java.time.Instant

interface ProofCount { val missionId: Long; val cnt: Long }

interface ProofRepository : JpaRepository<Proof, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Proof p where p.id = :id")
    fun findByIdForUpdate(id: Long): Proof?

    fun existsByMissionIdAndUserIdAndStatusIn(missionId: Long, userId: Long, statuses: Collection<ProofStatus>): Boolean
    fun existsByMissionId(missionId: Long): Boolean
    fun existsByMissionIdAndStatusIn(missionId: Long, statuses: Collection<ProofStatus>): Boolean
    fun findAllByMissionIdOrderByCreatedAtDesc(missionId: Long): List<Proof>
    fun findAllByUserId(userId: Long): List<Proof>

    /** 이 주소의 파일을 ids 밖의 다른 인증이 쓰고 있는지 (파일을 지워도 되는지 확인용) */
    @Query("select count(p) > 0 from Proof p where p.id not in :ids and (p.mediaUrl = :url or p.thumbnailUrl = :url)")
    fun existsOtherUsingFile(url: String, ids: Collection<Long>): Boolean
    fun countByUserIdAndStatus(userId: Long, status: ProofStatus): Long

    /** 미션별 인증 수 */
    @Query("select p.missionId as missionId, count(p) as cnt from Proof p where p.missionId in :missionIds group by p.missionId")
    fun countByMissionIds(missionIds: Collection<Long>): List<ProofCount>

    /** 요청자가 제출한 (대기/승인) 인증 — 미션 응답의 myProof */
    @Query("select p from Proof p where p.userId = :userId and p.missionId in :missionIds and p.status in ('PENDING','APPROVED')")
    fun findMineByMissionIds(userId: Long, missionIds: Collection<Long>): List<Proof>

    /**
     * 룸 피드: since 이후 인증, 최신순 (api.md 6.6).
     * 보는 사람이 차단한 사용자의 인증과 직접 신고한 인증은 뺀다 (api.md 13장). 아래 승인 대기 쿼리들도 같다.
     */
    @Query(
        value = """
            select p from Proof p join Mission m on p.missionId = m.id
            where m.roomId = :roomId and p.createdAt >= :since
              and not exists (select b from UserBlock b where b.id.blockerId = :viewerId and b.id.blockedId = p.userId)
              and not exists (select r from Report r where r.reporterId = :viewerId and r.targetType = 'PROOF' and r.targetId = p.id)
            order by p.createdAt desc
        """,
        countQuery = """
            select count(p) from Proof p join Mission m on p.missionId = m.id
            where m.roomId = :roomId and p.createdAt >= :since
              and not exists (select b from UserBlock b where b.id.blockerId = :viewerId and b.id.blockedId = p.userId)
              and not exists (select r from Report r where r.reporterId = :viewerId and r.targetType = 'PROOF' and r.targetId = p.id)
        """,
    )
    fun findFeed(roomId: Long, viewerId: Long, since: Instant, pageable: Pageable): Page<Proof>

    /** 승인 대기: 내가 아직 투표하지 않은, 남이 올린 PENDING 인증 (api.md 6.7) */
    @Query(
        value = """
            select p from Proof p join Mission m on p.missionId = m.id
            where m.roomId = :roomId and p.status = 'PENDING' and p.userId <> :userId
              and (m.type = 'APP' or m.createdBy = :userId)
              and not exists (select v from ProofVote v where v.id.proofId = p.id and v.id.voterId = :userId)
              and not exists (select b from UserBlock b where b.id.blockerId = :userId and b.id.blockedId = p.userId)
              and not exists (select r from Report r where r.reporterId = :userId and r.targetType = 'PROOF' and r.targetId = p.id)
            order by p.createdAt desc
        """,
        countQuery = """
            select count(p) from Proof p join Mission m on p.missionId = m.id
            where m.roomId = :roomId and p.status = 'PENDING' and p.userId <> :userId
              and (m.type = 'APP' or m.createdBy = :userId)
              and not exists (select v from ProofVote v where v.id.proofId = p.id and v.id.voterId = :userId)
              and not exists (select b from UserBlock b where b.id.blockerId = :userId and b.id.blockedId = p.userId)
              and not exists (select r from Report r where r.reporterId = :userId and r.targetType = 'PROOF' and r.targetId = p.id)
        """,
    )
    fun findPendingForVoter(roomId: Long, userId: Long, pageable: Pageable): Page<Proof>

    @Query(
        """
        select count(p) from Proof p join Mission m on p.missionId = m.id
        where m.roomId = :roomId and p.status = 'PENDING' and p.userId <> :userId
          and (m.type = 'APP' or m.createdBy = :userId)
          and not exists (select v from ProofVote v where v.id.proofId = p.id and v.id.voterId = :userId)
          and not exists (select b from UserBlock b where b.id.blockerId = :userId and b.id.blockedId = p.userId)
          and not exists (select r from Report r where r.reporterId = :userId and r.targetType = 'PROOF' and r.targetId = p.id)
        """,
    )
    fun countPendingForVoter(roomId: Long, userId: Long): Long

    /** 오늘 APP 미션을 인증(대기/승인)한 사용자 ID 집합 */
    @Query("select p.userId from Proof p where p.missionId = :missionId and p.status in ('PENDING','APPROVED')")
    fun findUserIdsWithOpenProof(missionId: Long): Set<Long>

    /** 마감 + 유예시간 지난 PENDING 인증 만료 (api.md 6장 규칙) */
    @Modifying
    @Query(
        """
        update Proof p set p.status = 'EXPIRED', p.finalizedAt = :now
        where p.status = 'PENDING' and p.missionId in (select m.id from Mission m where m.dueAt < :dueBefore)
        """,
    )
    fun expirePending(dueBefore: Instant, now: Instant): Int
}
