package com.dq.backend.global

import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.http.MediaType
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.delete
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.post
import tools.jackson.databind.ObjectMapper
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 운영과 같은 경로(PostgreSQL + Flyway 마이그레이션 + Hibernate validate)로 애플리케이션이 뜨는지 확인한다.
 * 다른 테스트는 H2 + create-drop 이라 마이그레이션 SQL 과 엔티티·스키마 불일치를 잡지 못한다.
 * 빈 PostgreSQL 이 필요하므로 DQ_TEST_PG_URL 이 있을 때만 돈다 (CI 는 서비스 컨테이너로 항상 실행).
 * 로컬: DQ_TEST_PG_URL=jdbc:postgresql://localhost:5433/<빈 DB> DQ_TEST_PG_USER=dq DQ_TEST_PG_PASSWORD=dq ./gradlew test --tests '*PostgresMigrationTest'
 */
@SpringBootTest(
    properties = [
        "spring.datasource.url=\${DQ_TEST_PG_URL}",
        "spring.datasource.username=\${DQ_TEST_PG_USER:dq}",
        "spring.datasource.password=\${DQ_TEST_PG_PASSWORD:dq}",
        "spring.datasource.driver-class-name=org.postgresql.Driver",
        "spring.jpa.hibernate.ddl-auto=validate",
        "spring.flyway.enabled=true",
    ],
)
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "DQ_TEST_PG_URL", matches = ".+")
class PostgresMigrationTest {

    @Autowired lateinit var jdbc: JdbcTemplate
    @Autowired lateinit var mockMvc: MockMvc
    @Autowired lateinit var objectMapper: ObjectMapper

    private val json = MediaType.APPLICATION_JSON

    @Test
    fun `모든 마이그레이션이 적용되고 엔티티와 스키마가 맞는다`() {
        // 컨텍스트가 떴다는 것 자체가 Flyway 성공 + Hibernate validate 통과다.
        val applied = jdbc.queryForObject("select count(*) from flyway_schema_history where success", Int::class.java)!!
        val files = File("src/main/resources/db/migration").listFiles { f -> f.name.matches(Regex("V\\d+__.*\\.sql")) }!!.size
        assertEquals(files, applied)
    }

    @Test
    fun `시드 데이터로 가입부터 상점 조회까지 동작한다`() {
        val n = System.nanoTime() % 100000000
        mockMvc.post("/api/v1/auth/signup") { contentType = json; content = """{"email":"pg$n@pg.test","password":"P@ssw0rd!","nickname":"pg$n","gender":"FEMALE"}""" }
            .andExpect { status { isCreated() } }
        val token = objectMapper.readTree(
            mockMvc.post("/api/v1/auth/login") { contentType = json; content = """{"email":"pg$n@pg.test","password":"P@ssw0rd!"}""" }
                .andExpect { status { isOk() } }.andReturn().response.contentAsString,
        ).get("accessToken").asString()

        // 기본 지급: 체형별 아바타 한 벌 + 기본 방
        val mine = objectMapper.readTree(mockMvc.get("/api/v1/users/me/items") { header("Authorization", "Bearer $token") }.andReturn().response.contentAsString)
        assertTrue(mine.toList().any { it.get("code").asString() == "room_16x16" })
        assertTrue(mine.toList().any { it.get("type").asString() == "AVATAR" })

        val shop = objectMapper.readTree(
            mockMvc.get("/api/v1/shop/items") { header("Authorization", "Bearer $token"); param("type", "FURNITURE"); param("size", "100") }
                .andExpect { status { isOk() } }.andReturn().response.contentAsString,
        )
        assertEquals(51, shop.get("totalElements").asInt())
        assertTrue(shop.get("content").toList().all { !it.get("thumbnailUrl").isNull })

        // 룸 생성 → 오늘의 미션(템플릿 시드) → 인증 제출·자동 승인 → 코인 지급까지 실제 스키마로
        val roomId = objectMapper.readTree(
            mockMvc.post("/api/v1/rooms") { header("Authorization", "Bearer $token"); contentType = json; content = """{"name":"PG Room","isPublic":true}""" }
                .andExpect { status { isCreated() } }.andReturn().response.contentAsString,
        ).get("roomId").asLong()
        val missionId = objectMapper.readTree(
            mockMvc.get("/api/v1/rooms/$roomId/missions/today") { header("Authorization", "Bearer $token") }
                .andExpect { status { isOk() } }.andReturn().response.contentAsString,
        ).get("missionId").asLong()
        mockMvc.post("/api/v1/missions/$missionId/proofs") { header("Authorization", "Bearer $token"); contentType = json; content = """{"mediaType":"TEXT","text":"pg ok"}""" }
            .andExpect { status { isCreated() } }
        mockMvc.get("/api/v1/users/me") { header("Authorization", "Bearer $token") }
            .andExpect { status { isOk() }; jsonPath("$.coins") { value(50) } }

        // 네이티브 SQL(on conflict do nothing)과 FK cascade 는 H2 테스트로는 검증되지 않으므로 여기서 실제 PostgreSQL 로 돌린다
        mockMvc.post("/api/v1/auth/signup") { contentType = json; content = """{"email":"pg2$n@pg.test","password":"P@ssw0rd!","nickname":"pq$n"}""" }
            .andExpect { status { isCreated() } }
        val other = objectMapper.readTree(
            mockMvc.post("/api/v1/auth/login") { contentType = json; content = """{"email":"pg2$n@pg.test","password":"P@ssw0rd!"}""" }
                .andReturn().response.contentAsString,
        ).get("accessToken").asString()
        mockMvc.post("/api/v1/rooms/$roomId/join") { header("Authorization", "Bearer $other") }.andExpect { status { isOk() } }
        val memberMissionId = objectMapper.readTree(
            mockMvc.post("/api/v1/rooms/$roomId/missions") { header("Authorization", "Bearer $token"); contentType = json; content = """{"content":"PG 멤버 미션","rewardCoins":50}""" }
                .andExpect { status { isCreated() } }.andReturn().response.contentAsString,
        ).get("missionId").asLong()
        val proofId = objectMapper.readTree(
            mockMvc.post("/api/v1/missions/$memberMissionId/proofs") { header("Authorization", "Bearer $other"); contentType = json; content = """{"mediaType":"TEXT","text":"pg proof"}""" }
                .andExpect { status { isCreated() } }.andReturn().response.contentAsString,
        ).get("proofId").asLong()
        repeat(2) { mockMvc.get("/api/v1/proofs/$proofId") { header("Authorization", "Bearer $token") }.andExpect { status { isOk() } } }
        repeat(2) {
            mockMvc.post("/api/v1/proofs/$proofId/reactions") { header("Authorization", "Bearer $token"); contentType = json; content = """{"emoji":"🔥"}""" }
                .andExpect { status { isOk() }; jsonPath("$[0].count") { value(1) } }
        }
        mockMvc.post("/api/v1/proofs/$proofId/reject") { header("Authorization", "Bearer $token") }
            .andExpect { status { isOk() }; jsonPath("$.status") { value("REJECTED") } }
        // 거절된 인증(투표·리액션·읽음 표시 포함)이 달린 미션 삭제, 이어서 룸 삭제(cascade)
        mockMvc.delete("/api/v1/missions/$memberMissionId") { header("Authorization", "Bearer $token") }.andExpect { status { isNoContent() } }
        mockMvc.delete("/api/v1/rooms/$roomId") { header("Authorization", "Bearer $token") }.andExpect { status { isNoContent() } }
        assertEquals(0, jdbc.queryForObject("select count(*) from proofs p join missions m on m.id = p.mission_id where m.room_id = ?", Int::class.java, roomId))
    }
}
