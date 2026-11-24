package com.dq.backend.domain.mission.service

import com.dq.backend.domain.mission.dto.MissionProofItem
import com.dq.backend.domain.mission.dto.MyProofSummary

/** 미션 응답에 들어가는 인증(proof) 통계. 구현: domain.proof.service.ProofStatsAdapter */
interface MissionProofStatsPort {
    fun proofCounts(missionIds: Collection<Long>): Map<Long, Long>
    fun myProofs(userId: Long, missionIds: Collection<Long>): Map<Long, MyProofSummary>
    fun proofsOf(missionId: Long): List<MissionProofItem>
    /** 대기 중이거나 승인된 인증이 있는가. 거절·만료된 인증만 있으면 미션을 고치거나 지울 수 있다 */
    fun hasLiveProof(missionId: Long): Boolean

    /** 미션의 인증과 그에 딸린 투표·리액션·읽음 표시를 지운다 */
    fun deleteProofsOf(missionId: Long)
}
