package com.dq.backend.global.ratelimit

import org.springframework.beans.factory.annotation.Autowired
import org.springframework.stereotype.Component
import java.util.concurrent.ConcurrentHashMap

/**
 * 키별 고정 창(fixed window) 횟수 제한. 서버가 한 대라 메모리에 둔다 (재시작하면 초기화, 여러 대가 되면 공유 저장소로 옮겨야 한다).
 * 만료된 창은 주기적으로 지우고, 키가 너무 많아지면 통째로 비워 메모리를 지킨다.
 */
@Component
class FixedWindowLimiter(private val nowMillis: () -> Long) {

    /** 스프링이 쓰는 생성자. 시계를 받는 생성자는 테스트용이다. */
    @Autowired
    constructor() : this(System::currentTimeMillis)

    private class Window(val startedAt: Long, var count: Int)

    private val windows = ConcurrentHashMap<String, Window>()
    @Volatile private var lastSweep = 0L

    /** 한 번 쓴다. 허용되면 null, 한도를 넘었으면 다시 시도할 수 있을 때까지 남은 초(최소 1). */
    fun tryAcquire(key: String, limit: Int, windowSeconds: Long): Long? {
        val now = nowMillis()
        sweep(now)
        var retryAfter: Long? = null
        windows.compute(key) { _, current ->
            val w = if (current == null || now - current.startedAt >= windowSeconds * 1000) Window(now, 0) else current
            if (w.count >= limit) retryAfter = maxOf(1, (w.startedAt + windowSeconds * 1000 - now + 999) / 1000) else w.count++
            w
        }
        return retryAfter
    }

    /** 쓰지 않고 지금 막혀 있는지만 본다. */
    fun retryAfter(key: String, limit: Int, windowSeconds: Long): Long? {
        val now = nowMillis()
        val w = windows[key] ?: return null
        if (now - w.startedAt >= windowSeconds * 1000 || w.count < limit) return null
        return maxOf(1, (w.startedAt + windowSeconds * 1000 - now + 999) / 1000)
    }

    fun reset(key: String) { windows.remove(key) }

    private fun sweep(now: Long) {
        if (now - lastSweep < SWEEP_INTERVAL_MS) return
        lastSweep = now
        if (windows.size > MAX_KEYS) { windows.clear(); return }
        windows.entries.removeIf { now - it.value.startedAt >= MAX_WINDOW_MS }
    }

    companion object {
        private const val SWEEP_INTERVAL_MS = 60_000L
        private const val MAX_WINDOW_MS = 15 * 60_000L // 가장 긴 창(10분)보다 길게
        private const val MAX_KEYS = 200_000
    }
}
