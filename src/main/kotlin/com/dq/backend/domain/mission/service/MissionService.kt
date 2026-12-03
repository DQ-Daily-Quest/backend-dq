package com.dq.backend.domain.mission.service

import com.dq.backend.domain.mission.dto.CreateMemberMissionRequest
import com.dq.backend.domain.mission.dto.MissionDetailResponse
import com.dq.backend.domain.mission.dto.MissionResponse
import com.dq.backend.domain.mission.dto.MyMissionsByRoomResponse
import com.dq.backend.domain.mission.dto.RoomBrief
import com.dq.backend.domain.mission.dto.UpdateMemberMissionRequest
import com.dq.backend.domain.mission.entity.Mission
import com.dq.backend.domain.mission.entity.MissionType
import com.dq.backend.domain.mission.entity.RewardType
import com.dq.backend.domain.mission.repository.MissionRepository
import com.dq.backend.domain.moderation.entity.UserBlockId
import com.dq.backend.domain.moderation.repository.UserBlockRepository
import com.dq.backend.domain.notification.entity.NotificationType
import com.dq.backend.domain.notification.service.NotificationService
import com.dq.backend.domain.room.dto.UserBrief
import com.dq.backend.domain.room.repository.RoomMemberRepository
import com.dq.backend.domain.room.repository.RoomRepository
import com.dq.backend.domain.user.repository.UserRepository
import com.dq.backend.global.common.PageResponse
import com.dq.backend.global.error.BusinessException
import com.dq.backend.global.error.ErrorCode
import com.dq.backend.global.error.ForbiddenException
import com.dq.backend.global.error.NotFoundException
import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Sort
import org.springframework.data.repository.findByIdOrNull
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Duration
import java.time.Instant

@Service
@Transactional(readOnly = true)
class MissionService(
    private val missionRepository: MissionRepository,
    private val roomRepository: RoomRepository,
    private val roomMemberRepository: RoomMemberRepository,
    private val userRepository: UserRepository,
    private val appMissionService: AppMissionService,
    private val proofStats: MissionProofStatsPort,
    private val notificationService: NotificationService,
    private val blockRepository: UserBlockRepository,
) {
    companion object {
        const val MAX_PAGE_SIZE = 100
        val DEFAULT_MEMBER_MISSION_DURATION: Duration = Duration.ofDays(7) // 12장 #11 기본안

        /** 멤버 미션 마감 상한. 없으면 수십 년 뒤 마감인 미션이 진행 중 목록에 영원히 남는다 */
        val MAX_MEMBER_MISSION_DURATION: Duration = Duration.ofDays(30)
    }

    /** 5.1 룸 미션 목록. status: ACTIVE(기본) | EXPIRED | ALL, type: APP | MEMBER | 생략 */
    fun listByRoom(userId: Long, roomId: Long, status: String?, type: String?, page: Int, size: Int): PageResponse<MissionResponse> {
        requireRoom(roomId)
        requireMember(roomId, userId)
        val activeFlag = when (status?.uppercase()) {
            null, "", "ACTIVE" -> true
            "EXPIRED" -> false
            "ALL" -> null
            else -> throw BusinessException(ErrorCode.VALIDATION_ERROR, "status는 ACTIVE, EXPIRED, ALL 중 하나여야 합니다.")
        }
        val missionType = type?.takeIf { it.isNotBlank() }?.let {
            runCatching { MissionType.valueOf(it.uppercase()) }
                .getOrElse { throw BusinessException(ErrorCode.VALIDATION_ERROR, "type은 APP 또는 MEMBER여야 합니다.") }
        }
        if (activeFlag != false && missionType != MissionType.MEMBER) appMissionService.getOrCreateToday(roomId) // 오늘 미션 보장
        // 진행 중: 마감이 가까운 것부터. 마감·전체: 최근 것부터 (오래된 방에서 어제 미션이 뒤 페이지로 밀리지 않게)
        val sort = if (activeFlag == true) Sort.by(Sort.Order.asc("dueAt"), Sort.Order.desc("createdAt"), Sort.Order.desc("id"))
        else Sort.by(Sort.Order.desc("dueAt"), Sort.Order.desc("createdAt"), Sort.Order.desc("id"))
        val pageable = PageRequest.of(page.coerceAtLeast(0), size.coerceIn(1, MAX_PAGE_SIZE), sort)
        val result = missionRepository.findByRoom(roomId, missionType, activeFlag, Instant.now(), pageable)
        return PageResponse(
            content = toResponses(userId, result.content),
            page = result.number, size = result.size, totalElements = result.totalElements, totalPages = result.totalPages,
        )
    }

    /** 5.2 오늘의 APP 미션 (없으면 생성) */
    fun today(userId: Long, roomId: Long): MissionResponse {
        requireRoom(roomId)
        requireMember(roomId, userId)
        val mission = appMissionService.getOrCreateToday(roomId)
        return toResponses(userId, listOf(mission)).first()
    }

    /** 5.3 멤버 미션 생성 */
    @Transactional
    fun createMemberMission(userId: Long, roomId: Long, request: CreateMemberMissionRequest): MissionResponse {
        requireRoom(roomId)
        requireMember(roomId, userId)
        if (request.rewardCoins % 10 != 0) throw BusinessException(ErrorCode.VALIDATION_ERROR, "rewardCoins는 10단위여야 합니다.")
        val content = content(request.content)
        val now = Instant.now()
        val dueAt = request.dueAt ?: now.plus(DEFAULT_MEMBER_MISSION_DURATION)
        requireDueAt(dueAt, now)
        request.assigneeUserId?.let { assignee ->
            if (assignee == userId) throw BusinessException(ErrorCode.VALIDATION_ERROR, "본인을 대상으로 지정할 수 없습니다.")
            if (!roomMemberRepository.existsByIdRoomIdAndIdUserId(roomId, assignee)) throw NotFoundException(ErrorCode.NOT_A_MEMBER)
            // 나를 차단한 멤버에게는 미션을 보낼 수 없다 (api.md 13.2). 차단했다고 밝히지 않는 문구로 거절한다.
            if (blockRepository.existsById(UserBlockId(blockerId = assignee, blockedId = userId))) throw BusinessException(ErrorCode.CANNOT_SEND_MISSION)
        }
        val mission = missionRepository.save(
            Mission(
                roomId = roomId,
                type = MissionType.MEMBER,
                content = content,
                rewardType = RewardType.COIN,
                dueAt = dueAt,
                rewardCoins = request.rewardCoins,
                createdBy = userId,
                assigneeId = request.assigneeUserId,
            ),
        )
        // 9장: 멤버 미션 → 대상이 지정되면 그 멤버만, 아니면 작성자 제외 룸 전체
        val creatorName = userRepository.findByIdOrNull(userId)?.nickname
        val recipients = request.assigneeUserId?.let { listOf(it) }
            ?: roomMemberRepository.findAllByIdRoomIdOrderByJoinedAtAsc(roomId).map { it.id.userId }.filter { it != userId }
                // 작성자를 차단한 멤버에게는 알리지 않는다 (미션 자체는 룸의 것이라 목록에는 보인다)
                .let { members -> members - blockRepository.findBlockerIdsAmong(userId, members) }
        val text = if (request.assigneeUserId != null) {
            NotificationService.Text("${creatorName ?: "멤버"}님이 미션을 보냈어요", mission.content, "${creatorName ?: "A member"} sent you a mission", mission.content)
        } else {
            NotificationService.Text("${creatorName ?: "멤버"}님이 새 미션을 만들었어요", mission.content, "${creatorName ?: "A member"} created a new mission", mission.content)
        }
        notificationService.notify(recipients, NotificationType.NEW_MEMBER_MISSION, text,
            NotificationService.Refs(roomId = roomId, missionId = mission.id))
        return toResponses(userId, listOf(mission)).first()
    }

    /** 5.4 미션 상세 (멤버) */
    fun detail(userId: Long, missionId: Long): MissionDetailResponse {
        val mission = getMission(missionId)
        requireMember(mission.roomId, userId)
        return MissionDetailResponse.from(toResponses(userId, listOf(mission)).first(), proofStats.proofsOf(missionId))
    }

    /** 5.5 멤버 미션 수정 (작성자) */
    @Transactional
    fun update(userId: Long, missionId: Long, request: UpdateMemberMissionRequest): MissionResponse {
        val mission = getMission(missionId)
        if (mission.isApp()) throw BusinessException(ErrorCode.APP_MISSION_IMMUTABLE)
        if (mission.createdBy != userId) throw ForbiddenException()
        if (proofStats.hasLiveProof(missionId)) throw BusinessException(ErrorCode.MISSION_HAS_PROOFS)
        request.content?.let { mission.content = content(it) }
        request.dueAt?.let {
            requireDueAt(it, Instant.now())
            mission.dueAt = it
        }
        return toResponses(userId, listOf(mission)).first()
    }

    /** 5.6 멤버 미션 삭제 (작성자 또는 방장) */
    @Transactional
    fun delete(userId: Long, missionId: Long) {
        val mission = getMission(missionId)
        if (mission.isApp()) throw BusinessException(ErrorCode.APP_MISSION_IMMUTABLE)
        val room = requireRoom(mission.roomId)
        if (mission.createdBy != userId && !room.isOwner(userId)) throw ForbiddenException()
        if (proofStats.hasLiveProof(missionId)) throw BusinessException(ErrorCode.MISSION_HAS_PROOFS)
        proofStats.deleteProofsOf(missionId) // 거절·만료된 인증만 남은 미션은 지울 수 있다. 그 인증도 함께 지운다
        missionRepository.delete(mission)
    }

    /** 앞뒤 공백을 뗀 뒤의 길이로 검사한다 (공백만 보내 빈 제목이 저장되는 것을 막는다). */
    private fun content(raw: String): String = raw.trim().also {
        if (it.length < 2) throw BusinessException(ErrorCode.VALIDATION_ERROR, "미션 내용은 2~100자여야 합니다.")
    }

    private fun requireDueAt(dueAt: Instant, now: Instant) {
        if (!dueAt.isAfter(now)) throw BusinessException(ErrorCode.VALIDATION_ERROR, "dueAt은 미래 시각이어야 합니다.")
        if (dueAt.isAfter(now.plus(MAX_MEMBER_MISSION_DURATION))) {
            throw BusinessException(ErrorCode.VALIDATION_ERROR, "dueAt은 ${MAX_MEMBER_MISSION_DURATION.toDays()}일 이내여야 합니다.")
        }
    }

    /** 5.7 내 룸 전체의 진행 중 미션 (룸별 그룹) */
    fun mine(userId: Long): List<MyMissionsByRoomResponse> {
        val roomIds = roomRepository.findMine(userId).map { it.room.id }
        roomIds.forEach { appMissionService.getOrCreateToday(it) } // 오늘 미션 보장
        val missions = missionRepository.findActiveOfUser(userId, Instant.now())
        val responses = toResponses(userId, missions).associateBy { it.missionId }
        val rooms = roomRepository.findAllById(roomIds).associateBy { it.id }
        return missions.groupBy { it.roomId }.mapNotNull { (roomId, ms) ->
            rooms[roomId]?.let { room ->
                MyMissionsByRoomResponse(RoomBrief(room.id, room.name), ms.mapNotNull { responses[it.id] })
            }
        }
    }

    // ---------- 내부 ----------

    fun getMission(missionId: Long): Mission =
        missionRepository.findByIdOrNull(missionId) ?: throw NotFoundException(ErrorCode.MISSION_NOT_FOUND)

    private fun requireRoom(roomId: Long) =
        roomRepository.findByIdOrNull(roomId) ?: throw NotFoundException(ErrorCode.ROOM_NOT_FOUND)

    private fun requireMember(roomId: Long, userId: Long) {
        if (!roomMemberRepository.existsByIdRoomIdAndIdUserId(roomId, userId)) throw ForbiddenException()
    }

    private fun toResponses(userId: Long, missions: List<Mission>): List<MissionResponse> {
        if (missions.isEmpty()) return emptyList()
        val ids = missions.map { it.id }
        val counts = proofStats.proofCounts(ids)
        val mine = proofStats.myProofs(userId, ids)
        val userIds = (missions.mapNotNull { it.createdBy } + missions.mapNotNull { it.assigneeId }).distinct()
        val users = userRepository.findAllById(userIds).associateBy { it.id }
        return missions.map { m ->
            MissionResponse.from(
                m,
                createdBy = m.createdBy?.let { users[it] }?.let { UserBrief.from(it) },
                assignee = m.assigneeId?.let { users[it] }?.let { UserBrief.from(it) },
                myProof = mine[m.id],
                proofCount = counts[m.id] ?: 0,
            )
        }
    }
}
