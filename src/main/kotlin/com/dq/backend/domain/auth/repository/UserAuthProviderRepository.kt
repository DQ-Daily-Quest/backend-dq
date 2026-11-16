package com.dq.backend.domain.auth.repository

import com.dq.backend.domain.auth.entity.UserAuthProvider
import com.dq.backend.domain.auth.oauth.OAuthProvider
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query

interface UserAuthProviderRepository : JpaRepository<UserAuthProvider, Long> {
    fun findByProviderAndProviderUserId(provider: OAuthProvider, providerUserId: String): UserAuthProvider?

    @Modifying
    @Query("delete from UserAuthProvider p where p.userId = :userId")
    fun deleteAllByUserId(userId: Long): Int
}
