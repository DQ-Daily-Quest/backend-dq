package com.dq.backend.domain.notification.push

import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor
import java.util.concurrent.Executor

/**
 * 푸시 발송 전용 스레드. 요청 스레드에서 FCM 을 직접 부르면 FCM 이 느릴 때 API 응답과 DB 연결이 같이 묶인다.
 * 대기열이 가득 차면(FCM 장애가 길어진 경우) 새 푸시를 버린다. 알림함에는 이미 저장돼 있어 내용은 잃지 않는다.
 * dq.push.async=false 면 호출한 스레드에서 바로 보낸다 (테스트용).
 */
@Configuration
class PushExecutorConfig {

    private val log = LoggerFactory.getLogger(javaClass)

    @Bean(name = [PUSH_EXECUTOR])
    fun pushExecutor(@Value("\${dq.push.async:true}") async: Boolean): Executor {
        if (!async) return Executor { it.run() }
        return ThreadPoolTaskExecutor().apply {
            corePoolSize = 2
            maxPoolSize = 2
            queueCapacity = 500
            setThreadNamePrefix("push-")
            setRejectedExecutionHandler { _, _ -> log.warn("푸시 대기열이 가득 차 발송을 건너뜁니다 (알림함에는 저장됨)") }
            setWaitForTasksToCompleteOnShutdown(true)
            setAwaitTerminationSeconds(10)
            initialize()
        }
    }

    companion object { const val PUSH_EXECUTOR = "pushExecutor" }
}
