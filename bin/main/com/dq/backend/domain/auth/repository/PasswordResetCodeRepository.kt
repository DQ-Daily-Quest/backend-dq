package com.dq.backend.domain.auth.repository

import com.dq.backend.domain.auth.entity.PasswordResetCode
import org.springframework.data.jpa.repository.JpaRepository

interface PasswordResetCodeRepository : JpaRepository<PasswordResetCode, Long> {
    fun findByUserId(userId: Long): PasswordResetCode?
}
