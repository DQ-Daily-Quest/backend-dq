package com.dq.backend.domain.reward.service

import com.dq.backend.domain.mission.dto.RewardResponse
import com.dq.backend.domain.mission.entity.Mission
import com.dq.backend.domain.mission.entity.RewardType
import com.dq.backend.domain.reward.entity.CoinReason
import com.dq.backend.domain.reward.entity.CoinTransaction
import com.dq.backend.domain.reward.repository.CoinTransactionRepository
import com.dq.backend.domain.user.entity.User
import com.dq.backend.domain.user.repository.UserRepository
import com.dq.backend.global.common.TimeUtils
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional

/**
 * 보상 지급 (api.md 7장). 인증 확정과 같은 트랜잭션에서 호출된다(MANDATORY).
 * - 미션 코인 지급 + coin_transactions(MISSION_REWARD)
 * - 연속 달성(streak) 갱신: KST 하루 1회, 어제 달성이면 +1 아니면 1. 7의 배수마다 보너스 +100 (12장 #23 기본안)
 */
@Service
class RewardService(
    private val userRepository: UserRepository,
    private val coinTransactionRepository: CoinTransactionRepository,
) {
    companion object {
        const val STREAK_BONUS_EVERY = 7
        const val STREAK_BONUS_COINS = 100
    }

    @Transactional(propagation = Propagation.MANDATORY)
    fun grantForApprovedProof(userId: Long, mission: Mission, proofId: Long): RewardResponse? {
        val user = userRepository.findByIdForUpdate(userId) ?: return null
        val amount = mission.rewardCoins ?: 0
        if (amount > 0) {
            user.addCoins(amount)
            coinTransactionRepository.save(CoinTransaction(userId, amount, user.coins, CoinReason.MISSION_REWARD, proofId))
        }
        val bonus = updateStreak(user, proofId)
        return RewardResponse(RewardType.COIN, amount = amount, streakBonus = bonus)
    }

    /** 오늘 첫 달성이면 streak 를 갱신하고, 보너스 조건이면 지급 금액을 돌려준다. */
    private fun updateStreak(user: User, proofId: Long): Int {
        val today = TimeUtils.todayKst()
        if (user.lastStreakDate == today) return 0
        user.streakCurrent = if (user.lastStreakDate == today.minusDays(1)) user.streakCurrent + 1 else 1
        user.lastStreakDate = today
        if (user.streakCurrent > user.streakLongest) user.streakLongest = user.streakCurrent
        if (user.streakCurrent % STREAK_BONUS_EVERY != 0) return 0
        user.addCoins(STREAK_BONUS_COINS)
        coinTransactionRepository.save(CoinTransaction(user.id, STREAK_BONUS_COINS, user.coins, CoinReason.STREAK_BONUS, proofId))
        return STREAK_BONUS_COINS
    }
}
