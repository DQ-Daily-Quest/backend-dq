package com.dq.backend.domain.user

import com.dq.backend.domain.user.entity.User
import com.dq.backend.domain.user.repository.UserRepository
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.TransactionDefinition
import org.springframework.transaction.support.TransactionTemplate
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * 잠금 없이 사용자 행의 다른 필드를 고치는 요청(프로필 수정, 푸시 토큰 등록, 로그아웃)이
 * 그 사이에 커밋된 코인 변경을 옛 값으로 덮어쓰지 않는지. (@DynamicUpdate: 바뀐 컬럼만 UPDATE)
 */
@SpringBootTest
class UserPartialUpdateTest {

    @Autowired lateinit var userRepository: UserRepository
    @Autowired lateinit var txManager: PlatformTransactionManager

    companion object { private val seq = AtomicInteger() }

    @Test
    fun `푸시 토큰을 저장하는 트랜잭션이 그 사이에 지급된 코인을 되돌리지 않는다`() {
        val n = seq.incrementAndGet()
        val id = userRepository.save(User(email = "partial$n@user.test", passwordHash = "x", nickname = "pt$n")).id
        val outer = TransactionTemplate(txManager)
        val inner = TransactionTemplate(txManager).apply { propagationBehavior = TransactionDefinition.PROPAGATION_REQUIRES_NEW }

        outer.executeWithoutResult {
            val stale = userRepository.findById(id).get() // 코인 0 을 읽은 상태
            inner.executeWithoutResult { userRepository.findByIdForUpdate(id)!!.addCoins(50) } // 다른 요청이 코인 지급을 커밋
            stale.fcmToken = "device-token" // 읽어 둔 엔티티의 다른 필드만 바꾼다
        }

        val after = userRepository.findById(id).get()
        assertEquals("device-token", after.fcmToken)
        assertEquals(50, after.coins) // 전체 컬럼 UPDATE 였다면 0 으로 되돌아간다
    }
}
