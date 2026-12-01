package com.dq.backend.domain.moderation

import com.dq.backend.domain.moderation.repository.ReportRepository
import com.dq.backend.domain.notification.push.PushSender
import com.dq.backend.global.mail.EmailSender
import com.dq.backend.support.RecordingPushSender
import com.dq.backend.support.RecordingPushSenderConfig
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Import
import org.springframework.context.annotation.Primary
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.delete
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.post
import org.springframework.test.web.servlet.put
import tools.jackson.databind.JsonNode
import tools.jackson.databind.ObjectMapper
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RecordingEmailSender : EmailSender {
    data class Mail(val to: String, val subject: String, val text: String)
    val sent = CopyOnWriteArrayList<Mail>()
    override val available = true
    override fun send(to: String, subject: String, text: String) { sent += Mail(to, subject, text) }
}

@TestConfiguration
class RecordingEmailSenderConfig {
    @Bean
    @Primary
    fun recordingEmailSender(): EmailSender = RecordingEmailSender()
}

@SpringBootTest(properties = ["dq.moderation.notify-email=ops@moderation.test"])
@AutoConfigureMockMvc
@Import(RecordingEmailSenderConfig::class, RecordingPushSenderConfig::class)
class ModerationFlowTest {

    @Autowired lateinit var mockMvc: MockMvc
    @Autowired lateinit var objectMapper: ObjectMapper
    @Autowired lateinit var emailSender: EmailSender
    @Autowired lateinit var pushSender: PushSender
    @Autowired lateinit var reportRepository: ReportRepository
    @Autowired lateinit var proofRepository: com.dq.backend.domain.proof.repository.ProofRepository
    @Autowired lateinit var storage: com.dq.backend.global.storage.StorageService

    companion object { private val seq = AtomicInteger() }

    private val json = MediaType.APPLICATION_JSON
    private val mails get() = (emailSender as RecordingEmailSender).sent
    private val pushes get() = (pushSender as RecordingPushSender).sent

    private class Account(val token: String, val id: Long)

    private fun parse(body: String): JsonNode = objectMapper.readTree(body)

    private fun user(prefix: String): Account {
        val n = seq.incrementAndGet()
        val email = "$prefix$n@moderation.test"
        mockMvc.post("/api/v1/auth/signup") {
            contentType = json
            content = """{"email":"$email","password":"P@ssw0rd!","nickname":"m$prefix$n"}"""
        }.andExpect { status { isCreated() } }
        val token = parse(
            mockMvc.post("/api/v1/auth/login") {
                contentType = json
                content = """{"email":"$email","password":"P@ssw0rd!"}"""
            }.andReturn().response.contentAsString,
        ).get("accessToken").asString()
        val id = parse(mockMvc.get("/api/v1/users/me") { header("Authorization", "Bearer $token") }.andReturn().response.contentAsString).get("userId").asLong()
        return Account(token, id)
    }

    private fun room(owner: Account, public: Boolean = true): Long = parse(
        mockMvc.post("/api/v1/rooms") {
            header("Authorization", "Bearer ${owner.token}"); contentType = json
            content = """{"name":"Mod Room","isPublic":$public}"""
        }.andExpect { status { isCreated() } }.andReturn().response.contentAsString,
    ).get("roomId").asLong()

    private fun join(a: Account, roomId: Long) =
        mockMvc.post("/api/v1/rooms/$roomId/join") { header("Authorization", "Bearer ${a.token}") }.andExpect { status { isOk() } }

    private fun mission(creator: Account, roomId: Long): Long = parse(
        mockMvc.post("/api/v1/rooms/$roomId/missions") {
            header("Authorization", "Bearer ${creator.token}"); contentType = json
            content = """{"content":"신고 테스트 미션","rewardCoins":10}"""
        }.andExpect { status { isCreated() } }.andReturn().response.contentAsString,
    ).get("missionId").asLong()

    private fun proof(submitter: Account, missionId: Long): Long = parse(
        mockMvc.post("/api/v1/missions/$missionId/proofs") {
            header("Authorization", "Bearer ${submitter.token}"); contentType = json
            content = """{"mediaType":"TEXT","text":"했어요"}"""
        }.andExpect { status { isCreated() } }.andReturn().response.contentAsString,
    ).get("proofId").asLong()

    private fun report(by: Account, type: String, targetId: Long, reason: String = "SPAM", detail: String? = null) =
        mockMvc.post("/api/v1/reports") {
            header("Authorization", "Bearer ${by.token}"); contentType = json
            content = """{"targetType":"$type","targetId":$targetId,"reason":"$reason"${detail?.let { ""","detail":"$it"""" } ?: ""}}"""
        }

    private fun feedIds(viewer: Account, roomId: Long): List<Long> =
        parse(mockMvc.get("/api/v1/rooms/$roomId/feed") { header("Authorization", "Bearer ${viewer.token}") }.andExpect { status { isOk() } }.andReturn().response.contentAsString)
            .get("content").let { list -> (0 until list.size()).map { list.get(it).get("proofId").asLong() } }

    private fun pendingIds(viewer: Account, roomId: Long): List<Long> =
        parse(mockMvc.get("/api/v1/rooms/$roomId/proofs/pending") { header("Authorization", "Bearer ${viewer.token}") }.andExpect { status { isOk() } }.andReturn().response.contentAsString)
            .get("content").let { list -> (0 until list.size()).map { list.get(it).get("proofId").asLong() } }

    @Test
    fun `인증을 신고하면 저장되고 운영자에게 메일이 가며 신고한 사람의 피드에서만 빠진다`() {
        val owner = user("own"); val a = user("a"); val b = user("b")
        val roomId = room(owner); join(a, roomId); join(b, roomId)
        val proofId = proof(a, mission(owner, roomId))
        assertEquals(listOf(proofId), feedIds(b, roomId))
        assertEquals(listOf(proofId), pendingIds(owner, roomId))

        val before = mails.size
        val reportId = parse(
            report(owner, "PROOF", proofId, "SEXUAL", "부적절한 내용").andExpect {
                status { isCreated() }
                jsonPath("$.targetType") { value("PROOF") }
                jsonPath("$.targetId") { value(proofId) }
                jsonPath("$.reason") { value("SEXUAL") }
            }.andReturn().response.contentAsString,
        ).get("reportId").asLong()

        val mail = mails.drop(before).single()
        assertEquals("ops@moderation.test", mail.to)
        assertTrue("PROOF $proofId" in mail.subject && "SEXUAL" in mail.subject)
        assertTrue("부적절한 내용" in mail.text && "user id=${a.id}" in mail.text)

        // 같은 대상을 다시 신고해도 한 건이고 메일도 다시 가지 않는다
        report(owner, "PROOF", proofId, "SPAM").andExpect { status { isCreated() }; jsonPath("$.reportId") { value(reportId) }; jsonPath("$.reason") { value("SEXUAL") } }
        assertEquals(before + 1, mails.size)
        assertEquals(1, reportRepository.countByTargetTypeAndTargetId(com.dq.backend.domain.moderation.entity.ReportTargetType.PROOF, proofId))

        assertEquals(emptyList(), feedIds(owner, roomId))
        assertEquals(emptyList(), pendingIds(owner, roomId))
        assertEquals(listOf(proofId), feedIds(b, roomId)) // 다른 멤버에게는 그대로 보인다
        mockMvc.get("/api/v1/rooms/mine") { header("Authorization", "Bearer ${owner.token}") }
            .andExpect { jsonPath("$[?(@.roomId == $roomId)].pendingProofCount") { value(0) } }
    }

    @Test
    fun `볼 수 없는 대상과 자기 것과 없는 대상은 신고할 수 없다`() {
        val owner = user("own"); val a = user("a"); val outsider = user("out")
        val privateRoom = room(owner, public = false)
        val publicRoom = room(owner); join(a, publicRoom)
        val missionId = mission(owner, publicRoom)
        val proofId = proof(a, missionId)

        report(outsider, "PROOF", proofId).andExpect { status { isForbidden() } }
        report(outsider, "MISSION", missionId).andExpect { status { isForbidden() } }
        report(outsider, "ROOM", privateRoom).andExpect { status { isForbidden() } }
        report(outsider, "ROOM", publicRoom).andExpect { status { isCreated() } } // 공개 룸은 멤버가 아니어도 보인다
        report(a, "MISSION", missionId).andExpect { status { isCreated() } }
        report(a, "USER", owner.id, "HARASSMENT").andExpect { status { isCreated() } }

        report(a, "PROOF", proofId).andExpect { status { isConflict() }; jsonPath("$.code") { value("CANNOT_REPORT_SELF") } }
        report(owner, "MISSION", missionId).andExpect { status { isConflict() }; jsonPath("$.code") { value("CANNOT_REPORT_SELF") } }
        report(owner, "ROOM", publicRoom).andExpect { status { isConflict() }; jsonPath("$.code") { value("CANNOT_REPORT_SELF") } }
        report(a, "USER", a.id).andExpect { status { isConflict() }; jsonPath("$.code") { value("CANNOT_REPORT_SELF") } }

        report(a, "PROOF", 9_999_999).andExpect { status { isNotFound() }; jsonPath("$.code") { value("PROOF_NOT_FOUND") } }
        report(a, "USER", 9_999_999).andExpect { status { isNotFound() }; jsonPath("$.code") { value("USER_NOT_FOUND") } }
        report(a, "USER", owner.id, "NOT_A_REASON").andExpect { status { isBadRequest() } }
        report(a, "COMMENT", 1).andExpect { status { isBadRequest() } }
        report(a, "USER", owner.id, "OTHER", "가".repeat(501)).andExpect { status { isBadRequest() } }
        mockMvc.post("/api/v1/reports") { contentType = json; content = """{"targetType":"USER","targetId":1,"reason":"SPAM"}""" }
            .andExpect { status { isUnauthorized() } }
    }

    @Test
    fun `차단하면 그 사람의 인증이 피드와 승인 대기에서 빠지고 제출 알림도 오지 않으며 해제하면 다시 보인다`() {
        val owner = user("own"); val a = user("a"); val b = user("b")
        val roomId = room(owner); join(a, roomId); join(b, roomId)
        mockMvc.put("/api/v1/users/me/fcm-token") { header("Authorization", "Bearer ${owner.token}"); contentType = json; content = """{"token":"tok-own-${owner.id}"}""" }
            .andExpect { status { isNoContent() } }

        fun block(by: Account, target: Long) = mockMvc.put("/api/v1/users/me/blocks/$target") { header("Authorization", "Bearer ${by.token}") }
        block(owner, a.id).andExpect { status { isNoContent() } }
        block(owner, a.id).andExpect { status { isNoContent() } } // 두 번 눌러도 같다
        block(owner, owner.id).andExpect { status { isConflict() }; jsonPath("$.code") { value("CANNOT_BLOCK_SELF") } }
        block(owner, 9_999_999).andExpect { status { isNotFound() }; jsonPath("$.code") { value("USER_NOT_FOUND") } }
        mockMvc.get("/api/v1/users/me/blocks") { header("Authorization", "Bearer ${owner.token}") }.andExpect {
            status { isOk() }
            jsonPath("$.length()") { value(1) }
            jsonPath("$[0].userId") { value(a.id) }
            jsonPath("$[0].nickname") { exists() }
            jsonPath("$[0].blockedAt") { exists() }
        }

        val missionId = mission(owner, roomId)
        val pushesBefore = pushes.size
        val proofA = proof(a, missionId)
        assertEquals(pushesBefore, pushes.size, "차단한 사람의 인증 제출 알림은 보내지 않는다")
        val proofB = proof(b, missionId)
        assertEquals(pushesBefore + 1, pushes.size)

        assertEquals(listOf(proofB), feedIds(owner, roomId))
        assertEquals(listOf(proofB), pendingIds(owner, roomId))
        assertEquals(setOf(proofA, proofB), feedIds(b, roomId).toSet()) // 차단은 건 사람에게만 적용된다
        assertEquals(setOf(proofA, proofB), feedIds(a, roomId).toSet()) // 차단당한 쪽은 그대로 본다

        mockMvc.delete("/api/v1/users/me/blocks/${a.id}") { header("Authorization", "Bearer ${owner.token}") }.andExpect { status { isNoContent() } }
        mockMvc.delete("/api/v1/users/me/blocks/${a.id}") { header("Authorization", "Bearer ${owner.token}") }.andExpect { status { isNoContent() } }
        assertEquals(setOf(proofA, proofB), feedIds(owner, roomId).toSet())
        assertEquals(setOf(proofA, proofB), pendingIds(owner, roomId).toSet())
        mockMvc.get("/api/v1/users/me/blocks") { header("Authorization", "Bearer ${owner.token}") }.andExpect { jsonPath("$.length()") { value(0) } }
    }

    @Test
    fun `나를 차단한 멤버에게는 미션을 지정해 보낼 수 없고 룸 전체 미션 알림도 가지 않는다`() {
        val owner = user("own"); val a = user("a"); val b = user("b")
        val roomId = room(owner); join(a, roomId); join(b, roomId)
        listOf(a, b).forEach {
            mockMvc.put("/api/v1/users/me/fcm-token") { header("Authorization", "Bearer ${it.token}"); contentType = json; content = """{"token":"tok-${it.id}"}""" }
                .andExpect { status { isNoContent() } }
        }
        mockMvc.put("/api/v1/users/me/blocks/${owner.id}") { header("Authorization", "Bearer ${a.token}") }.andExpect { status { isNoContent() } }

        fun send(from: Account, to: Long?) = mockMvc.post("/api/v1/rooms/$roomId/missions") {
            header("Authorization", "Bearer ${from.token}"); contentType = json
            content = """{"content":"차단 테스트 미션","rewardCoins":10${to?.let { ""","assigneeUserId":$it""" } ?: ""}}"""
        }
        send(owner, a.id).andExpect { status { isForbidden() }; jsonPath("$.code") { value("CANNOT_SEND_MISSION") } }
        send(owner, b.id).andExpect { status { isCreated() } }
        send(a, owner.id).andExpect { status { isCreated() } } // 차단한 쪽은 보낼 수 있다

        val before = pushes.size
        send(owner, null).andExpect { status { isCreated() } }
        assertEquals(before + 1, pushes.size, "작성자를 차단한 멤버(a)는 빼고 b 에게만 알린다")

        mockMvc.delete("/api/v1/users/me/blocks/${owner.id}") { header("Authorization", "Bearer ${a.token}") }.andExpect { status { isNoContent() } }
        send(owner, a.id).andExpect { status { isCreated() } }
    }

    @Test
    fun `탈퇴하면 올린 인증과 그 파일이 지워지고 남이 함께 쓰는 파일과 인증 폴더 밖의 파일은 남는다`() {
        val owner = user("own"); val a = user("a"); val b = user("b")
        val roomId = room(owner); join(a, roomId); join(b, roomId)
        val missionId = mission(owner, roomId)

        fun file(key: String): java.nio.file.Path {
            storage.store(key, byteArrayOf(1, 2, 3), "image/jpeg")
            return java.nio.file.Paths.get("build/test-uploads").resolve(key)
        }
        fun url(key: String) = "http://localhost:8080/files/$key"
        fun mediaProof(by: Account, mission: Long, key: String, thumbKey: String? = null): Long = parse(
            mockMvc.post("/api/v1/missions/$mission/proofs") {
                header("Authorization", "Bearer ${by.token}"); contentType = json
                content = """{"mediaType":"IMAGE","mediaUrl":"${url(key)}"${thumbKey?.let { ""","thumbnailUrl":"${url(it)}"""" } ?: ""}}"""
            }.andExpect { status { isCreated() } }.andReturn().response.contentAsString,
        ).get("proofId").asLong()

        val tag = "wd${a.id}"
        val mine = file("proofs/t/$tag.jpg"); val mineThumb = file("proofs/t/${tag}_thumb.jpg")
        val shared = file("proofs/t/${tag}_shared.jpg")
        val roomPhoto = file("rooms/t/$tag.jpg")
        val proofA = mediaProof(a, missionId, "proofs/t/$tag.jpg") // 썸네일 주소를 안 보내도 서버가 만든 썸네일까지 지운다
        val proofB = mediaProof(b, missionId, "proofs/t/${tag}_shared.jpg")
        val mission2 = mission(owner, roomId)
        val proofA2 = mediaProof(a, mission2, "proofs/t/${tag}_shared.jpg", "rooms/t/$tag.jpg") // 남의 파일과 방 사진 주소를 적어 둔 인증
        // 방장이 a 의 인증에 투표·리액션을 남긴다 (딸린 기록까지 지워지는지)
        mockMvc.post("/api/v1/proofs/$proofA/approve") { header("Authorization", "Bearer ${owner.token}") }
            .andExpect { status { isOk() } }
        assertTrue(proofRepository.findById(proofA).get().status.name == "APPROVED")

        mockMvc.delete("/api/v1/users/me") { header("Authorization", "Bearer ${a.token}"); contentType = json; content = """{"password":"P@ssw0rd!"}""" }
            .andExpect { status { isNoContent() } }

        assertTrue(proofRepository.findAllByUserId(a.id).isEmpty())
        assertEquals(listOf(proofB), feedIds(owner, roomId))
        mockMvc.get("/api/v1/proofs/$proofA") { header("Authorization", "Bearer ${owner.token}") }.andExpect { status { isNotFound() } }
        mockMvc.get("/api/v1/proofs/$proofA2") { header("Authorization", "Bearer ${owner.token}") }.andExpect { status { isNotFound() } }
        assertTrue(!java.nio.file.Files.exists(mine) && !java.nio.file.Files.exists(mineThumb), "탈퇴한 사람의 사진과 썸네일은 지워진다")
        assertTrue(java.nio.file.Files.exists(shared), "다른 사람의 인증이 쓰는 파일은 남는다")
        assertTrue(java.nio.file.Files.exists(roomPhoto), "인증 폴더 밖의 파일은 건드리지 않는다")
        // 방장의 알림함에 열 수 없는 인증 알림이 남지 않는다
        val notes = parse(mockMvc.get("/api/v1/notifications") { header("Authorization", "Bearer ${owner.token}") }.andReturn().response.contentAsString).get("content")
        assertTrue((0 until notes.size()).none { notes.get(it).path("proofId").asLong() in setOf(proofA, proofA2) })
    }

    @Test
    fun `탈퇴하면 내가 건 차단과 나를 향한 차단이 지워지고 탈퇴한 사람은 차단할 수 없다`() {
        val a = user("a"); val b = user("b"); val c = user("c")
        mockMvc.put("/api/v1/users/me/blocks/${b.id}") { header("Authorization", "Bearer ${a.token}") }.andExpect { status { isNoContent() } }
        mockMvc.put("/api/v1/users/me/blocks/${a.id}") { header("Authorization", "Bearer ${c.token}") }.andExpect { status { isNoContent() } }

        mockMvc.delete("/api/v1/users/me") { header("Authorization", "Bearer ${a.token}"); contentType = json; content = """{"password":"P@ssw0rd!"}""" }
            .andExpect { status { isNoContent() } }

        mockMvc.get("/api/v1/users/me/blocks") { header("Authorization", "Bearer ${c.token}") }.andExpect { jsonPath("$.length()") { value(0) } }
        mockMvc.put("/api/v1/users/me/blocks/${a.id}") { header("Authorization", "Bearer ${b.token}") }
            .andExpect { status { isNotFound() }; jsonPath("$.code") { value("USER_NOT_FOUND") } }
        report(b, "USER", a.id).andExpect { status { isNotFound() }; jsonPath("$.code") { value("USER_NOT_FOUND") } }
    }
}
