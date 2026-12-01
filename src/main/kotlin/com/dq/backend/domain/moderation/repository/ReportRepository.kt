package com.dq.backend.domain.moderation.repository

import com.dq.backend.domain.moderation.entity.Report
import com.dq.backend.domain.moderation.entity.ReportTargetType
import org.springframework.data.jpa.repository.JpaRepository

interface ReportRepository : JpaRepository<Report, Long> {
    fun findByReporterIdAndTargetTypeAndTargetId(reporterId: Long, targetType: ReportTargetType, targetId: Long): Report?
    fun countByTargetTypeAndTargetId(targetType: ReportTargetType, targetId: Long): Long
}
