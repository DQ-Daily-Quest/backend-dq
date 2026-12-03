package com.dq.backend.domain.proof.service

import com.dq.backend.domain.mission.entity.Mission
import com.dq.backend.domain.mission.repository.MissionRepository
import com.dq.backend.domain.moderation.repository.UserBlockRepository
import com.dq.backend.domain.notification.entity.NotificationType
import com.dq.backend.domain.notification.service.NotificationService
import com.dq.backend.domain.proof.dto.ApprovalResponse
import com.dq.backend.domain.proof.dto.FeedItemResponse
import com.dq.backend.domain.proof.dto.FeedMissionBrief
import com.dq.backend.domain.proof.dto.MissionBrief
import com.dq.backend.domain.proof.dto.ProofDetailResponse
import com.dq.backend.domain.proof.dto.ProofResponse
import com.dq.backend.domain.proof.dto.ProofUser
import com.dq.backend.domain.proof.dto.ReactionSummary
import com.dq.backend.domain.proof.dto.RoomRef
import com.dq.backend.domain.proof.dto.SubmitProofRequest
import com.dq.backend.domain.proof.dto.VoteResponse
import com.dq.backend.domain.proof.dto.VoterResponse
import com.dq.backend.domain.proof.entity.MediaType
import com.dq.backend.domain.proof.entity.Proof
import com.dq.backend.domain.proof.entity.ProofReaction
import com.dq.backend.domain.proof.entity.ProofReactionId
import com.dq.backend.domain.proof.entity.ProofStatus
import com.dq.backend.domain.proof.entity.ProofView
import com.dq.backend.domain.proof.entity.ProofViewId
import com.dq.backend.domain.proof.entity.ProofVote
import com.dq.backend.domain.proof.entity.ProofVoteId
import com.dq.backend.domain.proof.entity.Vote
import com.dq.backend.domain.proof.repository.ProofReactionRepository
import com.dq.backend.domain.proof.repository.ProofRepository
import com.dq.backend.domain.proof.repository.ProofViewRepository
import com.dq.backend.domain.proof.repository.ProofVoteRepository
import com.dq.backend.domain.reward.service.RewardService
import com.dq.backend.domain.room.repository.RoomMemberRepository
import com.dq.backend.domain.room.repository.RoomRepository
import com.dq.backend.domain.user.repository.UserRepository
import com.dq.backend.global.common.PageResponse
import com.dq.backend.global.error.BusinessException
import com.dq.backend.global.error.ErrorCode
import com.dq.backend.global.error.ForbiddenException
import com.dq.backend.global.error.NotFoundException
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.data.domain.PageRequest
import org.springframework.data.repository.findByIdOrNull
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Duration
import java.time.Instant
import kotlin.math.ceil

@Service
@Transactional(readOnly = true)
class ProofService(
    private val proofRepository: ProofRepository,
    private val voteRepository: ProofVoteRepository,
    private val reactionRepository: ProofReactionRepository,
    private val viewRepository: ProofViewRepository,
    private val missionRepository: MissionRepository,
    private val roomRepository: RoomRepository,
    private val roomMemberRepository: RoomMemberRepository,
    private val userRepository: UserRepository,
    private val rewardService: RewardService,
    private val notificationService: NotificationService,
    private val blockRepository: UserBlockRepository,
    private val proofCleanupService: ProofCleanupService,
) {
    companion object {
        /** 허용 이모지 (api.md 6.5, 12장 #21 기본안) */
        val ALLOWED_EMOJIS = setOf("❤️", "🔥", "👏", "😂", "😮")
        val DEFAULT_FEED_WINDOW: Duration = Duration.ofHours(24)
        const val MAX_PAGE_SIZE = 100

        /** 확정에 필요한 표 수. MEMBER 미션은 생성자 한 표, APP 미션은 ceil((멤버 수 - 1) / 2) 최소 1 (12장 #15 기본안) */
        fun requiredVotes(mission: Mission, memberCount: Long): Int =
            if (mission.isMember()) 1 else maxOf(1, ceil((memberCount - 1) / 2.0).toInt())
    }

    // ---------- 6.2 제출 ----------

    @Transactional
    fun submit(userId: Long, missionId: Long, request: SubmitProofRequest): ProofResponse {
        val mission = getMission(missionId)
        requireMember(mission.roomId, userId)
        if (!mission.isActive()) throw BusinessException(ErrorCode.MISSION_EXPIRED)
        when (mission.canSubmit(userId)) {
            Mission.SubmitEligibility.CREATOR -> throw BusinessException(ErrorCode.CREATOR_CANNOT_SUBMIT)
            Mission.SubmitEligibility.NOT_ASSIGNEE -> throw BusinessException(ErrorCode.NOT_MISSION_ASSIGNEE)
            Mission.SubmitEligibility.OK -> Unit
        }
        validate(request)
        if (proofRepository.existsByMissionIdAndUserIdAndStatusIn(missionId, userId, listOf(ProofStatus.PENDING, ProofStatus.APPROVED))) {
            throw BusinessException(ErrorCode.PROOF_ALREADY_SUBMITTED)
        }
        val proof = try {
            proofRepository.saveAndFlush(
                Proof(
                    missionId = missionId,
                    userId = userId,
                    mediaType = request.mediaType,
                    mediaUrl = request.mediaUrl?.trim()?.ifBlank { null },
                    thumbnailUrl = request.thumbnailUrl?.trim()?.ifBlank { null },
                    text = request.text?.trim()?.ifBlank { null },
                ),
            )
        } catch (e: DataIntegrityViolationException) {
            throw BusinessException(ErrorCode.PROOF_ALREADY_SUBMITTED) // 동시 제출 경합
        }
        // 멤버가 혼자인 룸의 APP 미션은 제출 즉시 자동 승인 (12장 #16 기본안)
        if (mission.isApp() && roomMemberRepository.countByIdRoomId(mission.roomId) <= 1) {
            proof.finalize(ProofStatus.APPROVED)
            val reward = rewardService.grantForApprovedProof(userId, mission, proof.id)
            notifyFinalized(proof, mission, reward)
        } else {
            // 9장: 인증 제출 → 승인자에게 (MEMBER 미션은 생성자, APP 미션은 제출자 제외 룸 전체)
            val approvers = if (mission.isMember()) listOfNotNull(mission.createdBy)
            else roomMemberRepository.findAllByIdRoomIdOrderByJoinedAtAsc(mission.roomId).map { it.id.userId }.filter { it != userId }
            // 제출자를 차단한 사람에게는 알리지 않는다 (승인 대기 목록에서도 빠진다, api.md 13.2)
            val blockers = blockRepository.findBlockerIdsAmong(userId, approvers)
            val submitter = userRepository.findByIdOrNull(userId)?.nickname
            notificationService.notify(approvers - blockers, NotificationType.PROOF_SUBMITTED,
                NotificationService.Text("${submitter ?: "멤버"}님의 인증을 확인해 주세요", mission.content,
                    "Please review ${submitter ?: "a member"}'s proof", mission.contentEn ?: mission.content),
                NotificationService.Refs(roomId = mission.roomId, missionId = mission.id, proofId = proof.id))
        }
        return toResponse(proof, userId)
    }

    private fun validate(r: SubmitProofRequest) {
        val hasMedia = !r.mediaUrl.isNullOrBlank()
        val hasText = !r.text.isNullOrBlank()
        if (!hasMedia && !hasText) throw BusinessException(ErrorCode.VALIDATION_ERROR, "mediaUrl 또는 text 중 하나는 필수입니다.")
        if (r.mediaType == MediaType.TEXT && !hasText) throw BusinessException(ErrorCode.VALIDATION_ERROR, "TEXT 인증에는 text가 필요합니다.")
        if (r.mediaType != MediaType.TEXT && !hasMedia) throw BusinessException(ErrorCode.VALIDATION_ERROR, "${r.mediaType} 인증에는 mediaUrl이 필요합니다.")
    }

    // ---------- 6.3 상세 ----------

    @Transactional
    fun detail(userId: Long, proofId: Long): ProofDetailResponse {
        val proof = getProof(proofId)
        val mission = getMission(proof.missionId)
        requireMember(mission.roomId, userId)
        val room = roomRepository.findByIdOrNull(mission.roomId) ?: throw NotFoundException(ErrorCode.ROOM_NOT_FOUND)
        // 읽음 표시 (스토리 링)
        if (proof.userId != userId) {
            // 같은 화면이 동시에 두 번 열려도(재시도, 위젯 재빌드) 한쪽이 PK 충돌로 실패하지 않게 한다
            val now = Instant.now()
            if (viewRepository.touch(proofId, userId, now) == 0) viewRepository.insertIfAbsent(proofId, userId, now)
        }
        return ProofDetailResponse.from(toResponse(proof, userId, withVoters = true), MissionBrief.from(mission), RoomRef(room.id, room.name))
    }

    // ---------- 6.4 승인 / 거절 ----------

    @Transactional
    fun vote(voterId: Long, proofId: Long, vote: Vote): VoteResponse {
        val proof = proofRepository.findByIdForUpdate(proofId) ?: throw NotFoundException(ErrorCode.PROOF_NOT_FOUND)
        val mission = getMission(proof.missionId)
        requireMember(mission.roomId, voterId)
        if (proof.userId == voterId) throw BusinessException(ErrorCode.CANNOT_VOTE_OWN_PROOF)
        if (!mission.canVote(voterId)) throw BusinessException(ErrorCode.NOT_MISSION_APPROVER) // MEMBER 미션은 생성자만
        if (!proof.isPending()) throw BusinessException(ErrorCode.PROOF_ALREADY_FINALIZED)

        // 확정 전에는 투표 변경 허용 (12장 #18 기본안)
        val existing = voteRepository.findByIdProofIdAndIdVoterId(proofId, voterId)
        if (existing == null) voteRepository.save(ProofVote(ProofVoteId(proofId, voterId), vote)) else existing.vote = vote
        voteRepository.flush()

        val votes = voteRepository.findAllByIdProofId(proofId)
        val approved = votes.count { it.vote == Vote.APPROVE }
        val rejected = votes.count { it.vote == Vote.REJECT }
        val required = requiredVotes(mission, roomMemberRepository.countByIdRoomId(mission.roomId))

        // 방금 던진 표의 방향으로만 확정한다. 투표 도중 멤버가 나가 필요한 표 수가 줄어든 경우,
        // 이미 승인 표가 기준을 채우고 있어도 "거절"을 누른 사람 때문에 승인으로 확정되면 안 된다.
        var reward = null as com.dq.backend.domain.mission.dto.RewardResponse?
        when {
            vote == Vote.APPROVE && approved >= required -> {
                proof.finalize(ProofStatus.APPROVED)
                reward = rewardService.grantForApprovedProof(proof.userId, mission, proof.id) // 같은 트랜잭션, 1회
                notifyFinalized(proof, mission, reward)
            }
            vote == Vote.REJECT && rejected >= required -> {
                proof.finalize(ProofStatus.REJECTED)
                notifyFinalized(proof, mission, null)
            }
        }
        return VoteResponse(
            proofId = proof.id,
            status = proof.status,
            approval = ApprovalResponse(approved, rejected, required, vote),
            rewardGranted = reward,
        )
    }

    // ---------- 6.5 리액션 ----------

    @Transactional
    fun react(userId: Long, proofId: Long, emoji: String): List<ReactionSummary> {
        val proof = getProof(proofId)
        requireMember(getMission(proof.missionId).roomId, userId)
        if (emoji !in ALLOWED_EMOJIS) throw BusinessException(ErrorCode.INVALID_EMOJI)
        reactionRepository.insertIfAbsent(proofId, userId, emoji) // 연속 탭으로 같은 요청이 겹쳐도 한 번만 들어간다
        return reactions(proofId, userId)
    }

    @Transactional
    fun unreact(userId: Long, proofId: Long, emoji: String): List<ReactionSummary> {
        val proof = getProof(proofId)
        requireMember(getMission(proof.missionId).roomId, userId)
        reactionRepository.deleteById(ProofReactionId(proofId, userId, emoji))
        return reactions(proofId, userId)
    }

    // ---------- 6.6 피드 / 6.7 승인 대기 ----------

    fun feed(userId: Long, roomId: Long, since: Instant?, page: Int, size: Int): PageResponse<FeedItemResponse> {
        requireMember(roomId, userId)
        val from = since ?: Instant.now().minus(DEFAULT_FEED_WINDOW)
        val result = proofRepository.findFeed(roomId, userId, from, PageRequest.of(page.coerceAtLeast(0), size.coerceIn(1, MAX_PAGE_SIZE)))
        return PageResponse(toFeedItems(result.content, userId), result.number, result.size, result.totalElements, result.totalPages)
    }

    fun pendingForMe(userId: Long, roomId: Long, page: Int, size: Int): PageResponse<FeedItemResponse> {
        requireMember(roomId, userId)
        val result = proofRepository.findPendingForVoter(roomId, userId, PageRequest.of(page.coerceAtLeast(0), size.coerceIn(1, MAX_PAGE_SIZE)))
        return PageResponse(toFeedItems(result.content, userId), result.number, result.size, result.totalElements, result.totalPages)
    }

    // ---------- 6.8 삭제 ----------

    @Transactional
    fun delete(userId: Long, proofId: Long) {
        val proof = getProof(proofId)
        if (proof.userId != userId) throw ForbiddenException()
        if (!proof.isPending()) throw BusinessException(ErrorCode.PROOF_ALREADY_FINALIZED)
        proofCleanupService.remove(listOf(proof)) // 투표·리액션·조회·알림과 올린 파일까지
    }

    // ---------- 내부 ----------

    /** 9장: 승인·거절 확정 → 제출자에게 */
    private fun notifyFinalized(proof: Proof, mission: Mission, reward: com.dq.backend.domain.mission.dto.RewardResponse?) {
        val refs = NotificationService.Refs(roomId = mission.roomId, missionId = mission.id, proofId = proof.id)
        if (proof.status == ProofStatus.APPROVED) {
            val coins = (reward?.amount ?: 0) + (reward?.streakBonus ?: 0)
            notificationService.notify(listOf(proof.userId), NotificationType.PROOF_APPROVED,
                NotificationService.Text("미션 완료! 보상이 지급됐어요", "${mission.content} · +${coins}코인",
                    "Mission complete! You earned a reward", "${mission.contentEn ?: mission.content} · +$coins coins"), refs)
        } else {
            notificationService.notify(listOf(proof.userId), NotificationType.PROOF_REJECTED,
                NotificationService.Text("인증이 반려됐어요", mission.content, "Your proof was rejected", mission.contentEn ?: mission.content), refs)
        }
    }

    private fun getProof(proofId: Long): Proof =
        proofRepository.findByIdOrNull(proofId) ?: throw NotFoundException(ErrorCode.PROOF_NOT_FOUND)

    private fun getMission(missionId: Long): Mission =
        missionRepository.findByIdOrNull(missionId) ?: throw NotFoundException(ErrorCode.MISSION_NOT_FOUND)

    private fun requireMember(roomId: Long, userId: Long) {
        if (!roomMemberRepository.existsByIdRoomIdAndIdUserId(roomId, userId)) throw ForbiddenException()
    }

    private fun reactions(proofId: Long, userId: Long): List<ReactionSummary> =
        reactionRepository.findAllByIdProofId(proofId)
            .groupBy { it.id.emoji }
            .map { (emoji, list) -> ReactionSummary(emoji, list.size, list.any { it.id.userId == userId }) }
            .sortedByDescending { it.count }

    private fun toResponse(proof: Proof, viewerId: Long, withVoters: Boolean = false): ProofResponse {
        val mission = getMission(proof.missionId)
        val owner = userRepository.findByIdOrNull(proof.userId) ?: throw NotFoundException(ErrorCode.USER_NOT_FOUND)
        val votes = voteRepository.findAllByIdProofId(proof.id)
        val required = requiredVotes(mission, roomMemberRepository.countByIdRoomId(mission.roomId))
        val voters = if (withVoters) {
            val users = userRepository.findAllById(votes.map { it.id.voterId }).associateBy { it.id }
            votes.mapNotNull { v -> users[v.id.voterId]?.let { VoterResponse(it.id, it.nickname, v.vote) } }
        } else null
        return ProofResponse(
            proofId = proof.id,
            missionId = proof.missionId,
            user = ProofUser.from(owner),
            mediaUrl = proof.mediaUrl,
            thumbnailUrl = proof.thumbnailUrl,
            mediaType = proof.mediaType,
            text = proof.text,
            status = proof.status,
            approval = ApprovalResponse(
                approved = votes.count { it.vote == Vote.APPROVE },
                rejected = votes.count { it.vote == Vote.REJECT },
                required = required,
                myVote = votes.firstOrNull { it.id.voterId == viewerId }?.vote,
                voters = voters,
            ),
            reactions = reactions(proof.id, viewerId),
            createdAt = proof.createdAt,
        )
    }

    private fun toFeedItems(proofs: List<Proof>, viewerId: Long): List<FeedItemResponse> {
        if (proofs.isEmpty()) return emptyList()
        val users = userRepository.findAllById(proofs.map { it.userId }.distinct()).associateBy { it.id }
        val missions = missionRepository.findAllById(proofs.map { it.missionId }.distinct()).associateBy { it.id }
        val viewed = viewRepository.findViewedProofIds(viewerId, proofs.map { it.id })
        return proofs.mapNotNull { p ->
            val u = users[p.userId] ?: return@mapNotNull null
            val m = missions[p.missionId] ?: return@mapNotNull null
            FeedItemResponse(
                proofId = p.id,
                user = ProofUser.from(u),
                mission = FeedMissionBrief(m.id, m.displayContent()),
                mediaType = p.mediaType,
                thumbnailUrl = p.thumbnailUrl,
                status = p.status,
                viewed = p.userId == viewerId || p.id in viewed,
                createdAt = p.createdAt,
            )
        }
    }
}
