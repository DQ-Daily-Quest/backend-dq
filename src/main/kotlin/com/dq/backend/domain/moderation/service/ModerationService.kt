package com.dq.backend.domain.moderation.service

import com.dq.backend.domain.mission.repository.MissionRepository
import com.dq.backend.domain.moderation.dto.BlockedUserResponse
import com.dq.backend.domain.moderation.dto.CreateReportRequest
import com.dq.backend.domain.moderation.dto.ReportResponse
import com.dq.backend.domain.moderation.entity.Report
import com.dq.backend.domain.moderation.entity.ReportTargetType
import com.dq.backend.domain.moderation.entity.UserBlockId
import com.dq.backend.domain.moderation.repository.ReportRepository
import com.dq.backend.domain.moderation.repository.UserBlockRepository
import com.dq.backend.domain.notification.push.PushExecutorConfig
import com.dq.backend.domain.proof.repository.ProofRepository
import com.dq.backend.domain.room.repository.RoomMemberRepository
import com.dq.backend.domain.room.repository.RoomRepository
import com.dq.backend.domain.user.repository.UserRepository
import com.dq.backend.global.error.BusinessException
import com.dq.backend.global.error.ErrorCode
import com.dq.backend.global.error.ForbiddenException
import com.dq.backend.global.error.NotFoundException
import com.dq.backend.global.mail.EmailSender
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.beans.factory.annotation.Value
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.data.repository.findByIdOrNull
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import org.springframework.transaction.support.TransactionSynchronization
import org.springframework.transaction.support.TransactionSynchronizationManager
import java.time.Instant
import java.util.concurrent.Executor

/**
 * 신고와 차단 (api.md 13장).
 * - 신고는 저장하고 운영자에게 메일로 알린다. 게시물을 자동으로 지우지는 않는다: 처리(삭제·계정 조치)는 운영자가 확인하고 한다.
 * - 신고한 인증과 차단한 사람의 인증은 그 사람의 피드와 승인 대기 목록에서 빠진다 (ProofRepository 쿼리).
 */
@Service
@Transactional(readOnly = true)
class ModerationService(
    private val reportRepository: ReportRepository,
    private val blockRepository: UserBlockRepository,
    private val proofRepository: ProofRepository,
    private val missionRepository: MissionRepository,
    private val roomRepository: RoomRepository,
    private val roomMemberRepository: RoomMemberRepository,
    private val userRepository: UserRepository,
    private val emailSender: EmailSender,
    /** 메일은 요청 스레드 밖에서 보낸다. 알림용 스레드를 같이 쓴다 (신고는 드물다). */
    @Qualifier(PushExecutorConfig.PUSH_EXECUTOR) private val executor: Executor,
    /** 신고가 들어오면 알릴 운영자 주소. 비어 있으면 로그로만 남긴다. */
    @Value("\${dq.moderation.notify-email:}") private val notifyEmail: String,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    // ---------- 13.1 신고 ----------

    @Transactional
    fun report(reporterId: Long, request: CreateReportRequest): ReportResponse {
        val type = request.targetType!!
        val targetId = request.targetId!!
        val authorId = authorOfVisibleTarget(reporterId, type, targetId)
        if (authorId == reporterId) throw BusinessException(ErrorCode.CANNOT_REPORT_SELF)

        // 같은 대상을 다시 신고하면 처음 신고를 그대로 돌려준다 (버튼을 여러 번 눌러도 한 건)
        reportRepository.findByReporterIdAndTargetTypeAndTargetId(reporterId, type, targetId)?.let { return ReportResponse.from(it) }

        val report = try {
            reportRepository.saveAndFlush(
                Report(reporterId = reporterId, targetType = type, targetId = targetId, reason = request.reason!!, detail = request.detail?.trim()?.ifBlank { null }),
            )
        } catch (e: DataIntegrityViolationException) {
            throw BusinessException(ErrorCode.CONFLICT) // 동시에 두 번 들어온 경우
        }
        val total = reportRepository.countByTargetTypeAndTargetId(type, targetId)
        log.info("신고 접수: id={} target={}:{} reason={} reporter={} (이 대상 누적 {}건)", report.id, type, targetId, report.reason, reporterId, total)
        notifyOperator(report, authorId, total)
        return ReportResponse.from(report)
    }

    /**
     * 신고자가 볼 수 있는 대상인지 확인하고 작성자(없으면 null)를 돌려준다.
     * 볼 수 없는 대상은 신고도 못 한다: 아무 ID 나 넣어 존재 여부를 알아내는 데 쓰이지 않게.
     */
    private fun authorOfVisibleTarget(reporterId: Long, type: ReportTargetType, targetId: Long): Long? = when (type) {
        ReportTargetType.PROOF -> {
            val proof = proofRepository.findByIdOrNull(targetId) ?: throw NotFoundException(ErrorCode.PROOF_NOT_FOUND)
            val mission = missionRepository.findByIdOrNull(proof.missionId) ?: throw NotFoundException(ErrorCode.MISSION_NOT_FOUND)
            requireMember(mission.roomId, reporterId)
            proof.userId
        }
        ReportTargetType.MISSION -> {
            val mission = missionRepository.findByIdOrNull(targetId) ?: throw NotFoundException(ErrorCode.MISSION_NOT_FOUND)
            requireMember(mission.roomId, reporterId)
            mission.createdBy
        }
        ReportTargetType.ROOM -> {
            val room = roomRepository.findByIdOrNull(targetId) ?: throw NotFoundException(ErrorCode.ROOM_NOT_FOUND)
            if (!room.isPublic) requireMember(room.id, reporterId)
            room.ownerId
        }
        ReportTargetType.USER -> activeUser(targetId).id
    }

    private fun notifyOperator(report: Report, authorId: Long?, total: Long) {
        if (notifyEmail.isBlank()) return
        val subject = "[Daily Quest] 신고 #${report.id}: ${report.targetType} ${report.targetId} (${report.reason})"
        val body = buildString {
            appendLine("새 신고가 접수됐습니다.")
            appendLine()
            appendLine("신고 번호: ${report.id}")
            appendLine("대상: ${report.targetType} id=${report.targetId}")
            appendLine("대상 작성자: ${authorId?.let { "user id=$it" } ?: "없음(앱 미션 등)"}")
            appendLine("사유: ${report.reason}")
            appendLine("상세: ${report.detail ?: "(없음)"}")
            appendLine("신고자: user id=${report.reporterId}")
            appendLine("이 대상에 누적된 신고: ${total}건")
            appendLine()
            appendLine("확인 후 필요한 조치를 하고 reports.status 를 RESOLVED 또는 DISMISSED 로 바꿔 주세요.")
        }
        afterCommit { executor.execute { emailSender.send(notifyEmail, subject, body) } }
    }

    // ---------- 13.2 차단 ----------

    @Transactional
    fun block(userId: Long, targetUserId: Long) {
        if (userId == targetUserId) throw BusinessException(ErrorCode.CANNOT_BLOCK_SELF)
        activeUser(targetUserId)
        blockRepository.insertIfAbsent(userId, targetUserId, Instant.now())
    }

    @Transactional
    fun unblock(userId: Long, targetUserId: Long) {
        val id = UserBlockId(userId, targetUserId)
        if (blockRepository.existsById(id)) blockRepository.deleteById(id)
    }

    fun blockedUsers(userId: Long): List<BlockedUserResponse> {
        val blocks = blockRepository.findAllByIdBlockerIdOrderByCreatedAtDesc(userId)
        val users = userRepository.findAllById(blocks.map { it.id.blockedId }).associateBy { it.id }
        return blocks.mapNotNull { b -> users[b.id.blockedId]?.let { BlockedUserResponse.from(it, b.createdAt) } }
    }

    // ---------- 내부 ----------

    private fun activeUser(userId: Long) =
        userRepository.findByIdOrNull(userId)?.takeUnless { it.isDeleted } ?: throw NotFoundException(ErrorCode.USER_NOT_FOUND)

    private fun requireMember(roomId: Long, userId: Long) {
        if (!roomMemberRepository.existsByIdRoomIdAndIdUserId(roomId, userId)) throw ForbiddenException()
    }

    private fun afterCommit(action: () -> Unit) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(object : TransactionSynchronization {
                override fun afterCommit() = action()
            })
        } else {
            action()
        }
    }
}
