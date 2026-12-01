package com.dq.backend.domain.moderation.entity

import com.dq.backend.global.entity.BaseTimeEntity
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table
import jakarta.persistence.UniqueConstraint

enum class ReportTargetType { PROOF, USER, ROOM, MISSION }

enum class ReportReason { SPAM, SEXUAL, VIOLENCE, HARASSMENT, HATE, ILLEGAL, PRIVACY, OTHER }

/** 운영자가 처리하면서 바꾼다. 앱에는 노출하지 않는다. */
enum class ReportStatus { OPEN, RESOLVED, DISMISSED }

/** 신고 1건 (api.md 13.1). 한 사람은 같은 대상을 한 번만 신고한다. */
@Entity
@Table(name = "reports", uniqueConstraints = [UniqueConstraint(columnNames = ["reporter_id", "target_type", "target_id"])])
class Report(
    @Column(name = "reporter_id", nullable = false)
    val reporterId: Long,

    @Enumerated(EnumType.STRING)
    @Column(name = "target_type", nullable = false, length = 10)
    val targetType: ReportTargetType,

    @Column(name = "target_id", nullable = false)
    val targetId: Long,

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    val reason: ReportReason,

    @Column(length = 500)
    val detail: String? = null,
) : BaseTimeEntity() {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long = 0

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    var status: ReportStatus = ReportStatus.OPEN
}
