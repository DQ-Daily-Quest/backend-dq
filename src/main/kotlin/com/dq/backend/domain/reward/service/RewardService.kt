package com.dq.backend.domain.reward.service

import com.dq.backend.domain.mission.dto.RewardResponse
import com.dq.backend.domain.mission.entity.Mission
import com.dq.backend.domain.mission.entity.RewardType
import com.dq.backend.domain.reward.entity.CoinReason
import com.dq.backend.domain.reward.entity.CoinTransaction
import com.dq.backend.domain.reward.repository.CoinTransactionRepository
import com.dq.backend.domain.user.repository.UserRepository
import org.springframework.data.repository.findByIdOrNull
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional

/**
 * 보상 지급 (api.md 7장 "보상 지급 규칙"). 인증 확정과 같은 트랜잭션에서 호출된다(MANDATORY).
 * v0.3: APP·MEMBER 모두 코인. 연속 달성 보너스(streak)는 feat/reward 에서 추가한다.
 */
@Service
class RewardService(
    private val userRepository: UserRepository,
    private val coinTransactionRepository: CoinTransactionRepository,
) {
    @Transactional(propagation = Propagation.MANDATORY)
    fun grantForApprovedProof(userId: Long, mission: Mission, proofId: Long): RewardResponse? {
        val amount = mission.rewardCoins ?: 0
        val user = userRepository.findByIdOrNull(userId) ?: return null
        if (amount > 0) {
            user.addCoins(amount)
            coinTransactionRepository.save(
                CoinTransaction(userId = userId, amount = amount, balanceAfter = user.coins, reason = CoinReason.MISSION_REWARD, refId = proofId),
            )
        }
        return RewardResponse(RewardType.COIN, amount = amount)
    }
}
