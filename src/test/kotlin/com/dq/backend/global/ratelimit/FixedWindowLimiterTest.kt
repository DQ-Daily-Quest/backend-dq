package com.dq.backend.global.ratelimit

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class FixedWindowLimiterTest {

    @Test
    fun `한도까지 허용하고 넘으면 남은 시간을 알려 주며 창이 지나면 다시 허용한다`() {
        var now = 1_000_000L
        val limiter = FixedWindowLimiter { now }
        repeat(3) { assertNull(limiter.tryAcquire("k", 3, 60)) }
        assertEquals(60, limiter.tryAcquire("k", 3, 60))
        now += 20_500
        assertEquals(40, limiter.tryAcquire("k", 3, 60))
        assertEquals(40, limiter.retryAfter("k", 3, 60))
        assertNull(limiter.tryAcquire("other", 3, 60)) // 키마다 따로 센다
        now += 40_000
        assertNull(limiter.retryAfter("k", 3, 60))
        assertNull(limiter.tryAcquire("k", 3, 60))
    }

    @Test
    fun `reset 하면 횟수가 지워진다`() {
        val limiter = FixedWindowLimiter { 5_000L }
        repeat(2) { limiter.tryAcquire("k", 2, 60) }
        assertNotNull(limiter.retryAfter("k", 2, 60))
        limiter.reset("k")
        assertNull(limiter.tryAcquire("k", 2, 60))
    }
}
