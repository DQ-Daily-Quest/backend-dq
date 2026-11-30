package com.dq.backend.domain.auth.entity

import com.dq.backend.domain.auth.oauth.OAuthProvider
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table
import java.time.Instant

/** user_auth_providers: 소셜 계정 ↔ 사용자 연결. (provider, provider_user_id) 유니크. */
@Entity
@Table(name = "user_auth_providers")
class UserAuthProvider(
    @Column(name = "user_id", nullable = false) val userId: Long,
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 10) val provider: OAuthProvider,
    @Column(name = "provider_user_id", nullable = false, length = 255) val providerUserId: String,
) {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long = 0

    @Column(name = "created_at", nullable = false, updatable = false)
    val createdAt: Instant = Instant.now()
}
