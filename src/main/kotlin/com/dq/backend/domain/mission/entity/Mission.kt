package com.dq.backend.domain.mission.entity

import com.dq.backend.global.entity.BaseTimeEntity
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table
import java.time.Instant
import java.time.LocalDate

enum class MissionType { APP, MEMBER }
/** v0.3: 모든 미션 보상은 코인. (아이템은 상점에서 구매) */
enum class RewardType { COIN }

/** missions 테이블 (api.md 5장). APP 은 서버가 매일 생성, MEMBER 는 멤버가 생성. */
@Entity
@Table(name = "missions")
class Mission(
    @Column(name = "room_id", nullable = false)
    val roomId: Long,

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    val type: MissionType,

    @Column(nullable = false, length = 100)
    var content: String,

    @Enumerated(EnumType.STRING)
    @Column(name = "reward_type", nullable = false, length = 10)
    val rewardType: RewardType,

    @Column(name = "due_at", nullable = false)
    var dueAt: Instant,

    @Column(name = "template_id")
    val templateId: Long? = null,

    @Column(name = "reward_coins")
    val rewardCoins: Int? = null,

    @Column(name = "created_by")
    val createdBy: Long? = null,

    /** MEMBER 미션의 대상 멤버. null 이면 룸 전체 대상. APP 미션은 항상 null. */
    @Column(name = "assignee_id")
    val assigneeId: Long? = null,

    /** APP 미션의 KST 날짜. MEMBER 는 null. */
    @Column(name = "date")
    val date: LocalDate? = null,

    /** APP 미션의 영어 문구 (템플릿에서 복사, V18). MEMBER 미션은 사람이 쓴 글이라 항상 null */
    @Column(name = "content_en", length = 100)
    val contentEn: String? = null,
) : BaseTimeEntity() {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long = 0

    /** 요청 언어에 맞는 미션 내용 */
    fun displayContent(): String = com.dq.backend.global.i18n.Lang.pick(content, contentEn)

    fun isActive(now: Instant = Instant.now()) = dueAt.isAfter(now)
    fun isApp() = type == MissionType.APP
    fun isMember() = type == MissionType.MEMBER

    /** 이 사용자가 인증을 올릴 수 있는가 (멤버십 검사는 호출자가 한다) */
    fun canSubmit(userId: Long): SubmitEligibility = when {
        isApp() -> SubmitEligibility.OK
        createdBy == userId -> SubmitEligibility.CREATOR
        assigneeId != null && assigneeId != userId -> SubmitEligibility.NOT_ASSIGNEE
        else -> SubmitEligibility.OK
    }

    /** 이 사용자가 승인·거절할 수 있는가 */
    fun canVote(userId: Long): Boolean = isApp() || createdBy == userId

    enum class SubmitEligibility { OK, CREATOR, NOT_ASSIGNEE }
}
