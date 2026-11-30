package com.dq.backend.global.health

import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import java.time.Instant
import javax.sql.DataSource

@Tag(name = "Health", description = "서버 상태 확인")
@RestController
@RequestMapping("/api/v1/health")
class HealthController(private val dataSource: DataSource) {

    /**
     * 배포 스크립트와 외부 모니터링이 보는 주소. DB 연결까지 확인해, DB 가 죽었는데 "UP" 이라고 답하지 않는다.
     * DB 에 닿지 못하면 503 + DOWN.
     */
    @Operation(summary = "헬스체크 (DB 연결 포함)")
    @GetMapping
    fun health(): ResponseEntity<HealthResponse> {
        val dbUp = runCatching { dataSource.connection.use { it.isValid(2) } }.getOrDefault(false)
        return if (dbUp) ResponseEntity.ok(HealthResponse("UP", Instant.now()))
        else ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(HealthResponse("DOWN", Instant.now()))
    }
}

data class HealthResponse(val status: String, val timestamp: Instant)
