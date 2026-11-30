package com.dq.backend.domain.notification

import com.dq.backend.domain.notification.push.PushExecutorConfig
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class PushExecutorTest {

    @Test
    fun `운영 설정에서는 푸시가 호출한 스레드가 아닌 전용 스레드에서 돌고 느린 발송이 호출자를 막지 않는다`() {
        val executor = PushExecutorConfig().pushExecutor(async = true) as ThreadPoolTaskExecutor
        try {
            val caller = Thread.currentThread().name
            val started = CountDownLatch(1); val release = CountDownLatch(1)
            var worker = ""
            val t0 = System.nanoTime()
            executor.execute { worker = Thread.currentThread().name; started.countDown(); release.await(5, TimeUnit.SECONDS) }
            val returnedInMs = (System.nanoTime() - t0) / 1_000_000
            assertTrue(started.await(2, TimeUnit.SECONDS))
            assertTrue(returnedInMs < 500, "execute 가 발송이 끝나기를 기다렸다: ${returnedInMs}ms")
            assertNotEquals(caller, worker)
            assertTrue(worker.startsWith("push-"))
            release.countDown()
        } finally {
            executor.shutdown()
        }
    }

    @Test
    fun `대기열이 가득 차면 예외 없이 버린다`() {
        val executor = PushExecutorConfig().pushExecutor(async = true) as ThreadPoolTaskExecutor
        try {
            val release = CountDownLatch(1)
            repeat(2 + 500 + 20) { executor.execute { release.await(5, TimeUnit.SECONDS) } } // 스레드 2 + 대기열 500 을 넘겨도 던지지 않는다
            release.countDown()
        } finally {
            executor.shutdown()
        }
    }
}
