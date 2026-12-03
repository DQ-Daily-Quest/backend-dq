package com.dq.backend.domain.notification

import com.dq.backend.domain.mission.entity.MissionTemplate
import com.dq.backend.domain.mission.repository.MissionTemplateRepository
import com.dq.backend.domain.notification.push.PushSender
import com.dq.backend.support.RecordingPushSender
import com.dq.backend.support.RecordingPushSenderConfig
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.context.annotation.Import
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.delete
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.patch
import org.springframework.test.web.servlet.post
import org.springframework.test.web.servlet.put
import tools.jackson.databind.JsonNode
import tools.jackson.databind.ObjectMapper
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@SpringBootTest
@AutoConfigureMockMvc
@Import(RecordingPushSenderConfig::class)
class NotificationFlowTest {

    @Autowired lateinit var mockMvc: MockMvc
    @Autowired lateinit var objectMapper: ObjectMapper
    @Autowired lateinit var templateRepository: MissionTemplateRepository
    @Autowired lateinit var pushSender: PushSender

    private val recorder get() = pushSender as RecordingPushSender

    companion object { private val seq = AtomicInteger(5000) }

    private val json = MediaType.APPLICATION_JSON

    @BeforeTest
    fun seed() {
        if (templateRepository.count() == 0L) templateRepository.saveAll(listOf("물 마시기", "산책하기").map { MissionTemplate(content = it) })
        recorder.sent.clear()
    }

    private data class U(val token: String, val id: Long, val nickname: String)

    private fun user(prefix: String): U {
        val n = seq.incrementAndGet()
        val email = "$prefix$n@noti.test"
        val nick = "n$prefix$n"
        mockMvc.post("/api/v1/auth/signup") { contentType = json; content = """{"email":"$email","password":"P@ssw0rd!","nickname":"$nick"}""" }
            .andExpect { status { isCreated() } }
        val body = mockMvc.post("/api/v1/auth/login") { contentType = json; content = """{"email":"$email","password":"P@ssw0rd!"}""" }
            .andReturn().response.contentAsString
        val node = objectMapper.readTree(body)
        return U(node["accessToken"].asString(), node["user"]["userId"].asLong(), nick)
    }

    private fun parse(body: String): JsonNode = objectMapper.readTree(body)

    private fun room(token: String): Long = parse(
        mockMvc.post("/api/v1/rooms") { header("Authorization", "Bearer $token"); contentType = json; content = """{"name":"Noti Room","isPublic":true}""" }
            .andExpect { status { isCreated() } }.andReturn().response.contentAsString,
    )["roomId"].asLong()

    private fun join(token: String, roomId: Long) =
        mockMvc.post("/api/v1/rooms/$roomId/join") { header("Authorization", "Bearer $token") }.andExpect { status { isOk() } }

    private fun fcm(token: String, device: String) =
        mockMvc.put("/api/v1/users/me/fcm-token") { header("Authorization", "Bearer $token"); contentType = json; content = """{"token":"$device"}""" }
            .andExpect { status { isNoContent() } }

    private fun notifications(token: String, unreadOnly: Boolean = false): JsonNode = parse(
        mockMvc.get("/api/v1/notifications?unreadOnly=$unreadOnly") { header("Authorization", "Bearer $token") }
            .andExpect { status { isOk() } }.andReturn().response.contentAsString,
    )

    private fun ofType(token: String, type: String, unreadOnly: Boolean = false): List<JsonNode> =
        notifications(token, unreadOnly)["content"].filter { it["type"].asString() == type }

    private fun unread(token: String): Long = parse(
        mockMvc.get("/api/v1/notifications/unread-count") { header("Authorization", "Bearer $token") }
            .andExpect { status { isOk() } }.andReturn().response.contentAsString,
    )["unreadCount"].asLong()

    private fun memberMission(token: String, roomId: Long, assignee: Long? = null): Long {
        val a = assignee?.let { ""","assigneeUserId":$it""" } ?: ""
        return parse(
            mockMvc.post("/api/v1/rooms/$roomId/missions") { header("Authorization", "Bearer $token"); contentType = json; content = """{"content":"알림 테스트 미션","rewardCoins":50$a}""" }
                .andExpect { status { isCreated() } }.andReturn().response.contentAsString,
        )["missionId"].asLong()
    }

    private fun submit(token: String, missionId: Long): Long = parse(
        mockMvc.post("/api/v1/missions/$missionId/proofs") { header("Authorization", "Bearer $token"); contentType = json; content = """{"mediaType":"TEXT","text":"했어요"}""" }
            .andExpect { status { isCreated() } }.andReturn().response.contentAsString,
    )["proofId"].asLong()

    @Test
    fun `멤버 미션 생성 → 작성자 제외 멤버에게 알림 + 푸시, 대상 지정 시 대상에게만`() {
        val owner = user("own"); val a = user("a"); val b = user("b")
        val roomId = room(owner.token); join(a.token, roomId); join(b.token, roomId)
        fcm(a.token, "dev-a"); fcm(b.token, "dev-b")
        recorder.sent.clear()

        // 1) 전체 대상
        val m1 = memberMission(owner.token, roomId)
        assertTrue(ofType(owner.token, "NEW_MEMBER_MISSION").isEmpty(), "작성자 본인은 알림 없음")
        val aList = ofType(a.token, "NEW_MEMBER_MISSION")
        assertEquals(1, aList.size)
        val n = aList[0]
        assertEquals(m1, n["missionId"].asLong())
        assertEquals(roomId, n["roomId"].asLong())
        assertTrue(n["title"].asString().contains(owner.nickname))
        assertEquals(1, recorder.sent.size)
        assertEquals(setOf("dev-a", "dev-b"), recorder.sent[0].tokens.toSet())
        assertEquals("NEW_MEMBER_MISSION", recorder.sent[0].data["type"])

        // 2) 대상 지정 → a 에게만
        recorder.sent.clear()
        memberMission(owner.token, roomId, assignee = a.id)
        assertEquals(2, ofType(a.token, "NEW_MEMBER_MISSION").size)
        assertEquals(1, ofType(b.token, "NEW_MEMBER_MISSION").size)
        assertEquals(listOf("dev-a"), recorder.sent.single().tokens)
    }

    @Test
    fun `인증 제출 → 멤버 미션은 생성자에게, 승인 확정 → 제출자에게`() {
        val creator = user("cr"); val doer = user("do"); val other = user("ot")
        val roomId = room(creator.token); join(doer.token, roomId); join(other.token, roomId)
        val missionId = memberMission(creator.token, roomId)
        recorder.sent.clear()

        val proofId = submit(doer.token, missionId)
        val creatorList = ofType(creator.token, "PROOF_SUBMITTED", unreadOnly = true)
        assertEquals(1, creatorList.size)
        assertEquals(proofId, creatorList[0]["proofId"].asLong())
        // other 는 승인자가 아니므로 제출 알림 없음 (멤버 미션 생성 알림 1건만)
        assertTrue(notifications(other.token)["content"].none { it["type"].asString() == "PROOF_SUBMITTED" })

        mockMvc.post("/api/v1/proofs/$proofId/approve") { header("Authorization", "Bearer ${creator.token}") }.andExpect { status { isOk() } }
        val doerList = notifications(doer.token)
        val approved = doerList["content"].first { it["type"].asString() == "PROOF_APPROVED" }
        assertEquals(proofId, approved["proofId"].asLong())
        assertTrue(approved["body"].asString().contains("+50코인"), approved["body"].asString())
    }

    @Test
    fun `거절 확정 → 제출자에게 반려 알림`() {
        val creator = user("rc"); val doer = user("rd")
        val roomId = room(creator.token); join(doer.token, roomId)
        val missionId = memberMission(creator.token, roomId)
        val proofId = submit(doer.token, missionId)
        mockMvc.post("/api/v1/proofs/$proofId/reject") { header("Authorization", "Bearer ${creator.token}") }.andExpect { status { isOk() } }
        assertTrue(notifications(doer.token)["content"].any { it["type"].asString() == "PROOF_REJECTED" && it["proofId"].asLong() == proofId })
    }

    @Test
    fun `오늘의 APP 미션 생성 → 그 시점 룸 멤버 전체에게 1회만`() {
        val owner = user("ao"); val later = user("am")
        val roomId = room(owner.token)
        assertEquals(0, ofType(owner.token, "NEW_APP_MISSION").size, "룸 생성만으로는 미션이 만들어지지 않는다")
        // 첫 조회에서 오늘 미션이 만들어지고, 그 시점 멤버(방장) 전체가 알림을 받는다
        mockMvc.get("/api/v1/rooms/$roomId/missions/today") { header("Authorization", "Bearer ${owner.token}") }.andExpect { status { isOk() } }
        val ownerNoti = ofType(owner.token, "NEW_APP_MISSION")
        assertEquals(1, ownerNoti.size)
        assertEquals(roomId, ownerNoti[0]["roomId"].asLong())
        assertTrue(ownerNoti[0]["missionId"].asLong() > 0)
        // 이후 참여자는 재생성이 없으므로 알림 없음(참여 응답에서 미션을 바로 본다), 재조회해도 중복 없음
        join(later.token, roomId)
        mockMvc.get("/api/v1/rooms/$roomId/missions/today") { header("Authorization", "Bearer ${later.token}") }.andExpect { status { isOk() } }
        mockMvc.get("/api/v1/rooms/$roomId/missions/today") { header("Authorization", "Bearer ${owner.token}") }.andExpect { status { isOk() } }
        assertEquals(0, ofType(later.token, "NEW_APP_MISSION").size)
        assertEquals(1, ofType(owner.token, "NEW_APP_MISSION").size)
    }

    @Test
    fun `읽음 처리 - 1건, 전체, 남의 알림은 404, 만료 토큰 정리`() {
        val owner = user("ro"); val a = user("ra"); val b = user("rb")
        val roomId = room(owner.token); join(a.token, roomId); join(b.token, roomId)
        fcm(a.token, "invalid:stale-token")
        memberMission(owner.token, roomId); memberMission(owner.token, roomId)
        assertEquals(2L, unread(a.token))

        val first = ofType(a.token, "NEW_MEMBER_MISSION")[0]["notificationId"].asLong()
        mockMvc.patch("/api/v1/notifications/$first/read") { header("Authorization", "Bearer ${a.token}") }.andExpect { status { isNoContent() } }
        assertEquals(1L, unread(a.token))
        assertEquals(1, notifications(a.token, unreadOnly = true)["totalElements"].asInt())

        // b 가 a 의 알림을 읽음 처리 → 404
        mockMvc.patch("/api/v1/notifications/$first/read") { header("Authorization", "Bearer ${b.token}") }.andExpect { status { isNotFound() } }

        mockMvc.post("/api/v1/notifications/read-all") { header("Authorization", "Bearer ${a.token}") }.andExpect { status { isNoContent() } }
        assertEquals(0L, unread(a.token))
        assertTrue(notifications(a.token)["content"].all { it["isRead"].asBoolean() })

        // 만료 토큰은 발송 후 정리되어 다음 발송 대상에서 빠진다
        recorder.sent.clear()
        memberMission(owner.token, roomId)
        assertTrue(recorder.sent.none { "invalid:stale-token" in it.tokens })
    }

    @Test
    fun `한 기기에서 계정을 바꾸거나 로그아웃하면 이전 계정의 푸시가 그 기기로 가지 않는다`() {
        val owner = user("sw"); val a = user("swa"); val b = user("swb")
        val roomId = room(owner.token); join(a.token, roomId); join(b.token, roomId)

        // 같은 기기에서 a 로 쓰다가 (로그아웃 호출 없이) b 로 로그인 → 토큰은 b 에만 남는다
        fcm(a.token, "shared-device"); fcm(b.token, "shared-device")
        recorder.sent.clear()
        memberMission(owner.token, roomId, assignee = a.id) // a 에게만 가는 알림
        assertTrue(recorder.sent.none { "shared-device" in it.tokens })
        assertEquals(1, ofType(a.token, "NEW_MEMBER_MISSION").size) // 알림함에는 그대로 쌓인다
        memberMission(owner.token, roomId, assignee = b.id)
        assertEquals(listOf("shared-device"), recorder.sent.single().tokens)

        // 로그아웃하면 그 계정의 토큰이 풀린다
        mockMvc.post("/api/v1/auth/logout") { header("Authorization", "Bearer ${b.token}") }.andExpect { status { isNoContent() } }
        recorder.sent.clear()
        memberMission(owner.token, roomId, assignee = b.id)
        assertTrue(recorder.sent.isEmpty())

        // 직접 해제: 다시 등록한 뒤 DELETE
        fcm(a.token, "dev-a2")
        mockMvc.delete("/api/v1/users/me/fcm-token") { header("Authorization", "Bearer ${a.token}") }.andExpect { status { isNoContent() } }
        recorder.sent.clear()
        memberMission(owner.token, roomId, assignee = a.id)
        assertTrue(recorder.sent.isEmpty())
        mockMvc.delete("/api/v1/users/me/fcm-token").andExpect { status { isUnauthorized() } }
    }

    @Test
    fun `인증 없이 접근하면 401`() {
        mockMvc.get("/api/v1/notifications").andExpect { status { isUnauthorized() } }
    }

    @Test
    fun `알림과 푸시는 받는 사람의 언어로 만들어진다`() {
        val owner = user("lo"); val en = user("le"); val ko = user("lk")
        val roomId = room(owner.token); join(en.token, roomId); join(ko.token, roomId)
        fcm(en.token, "dev-en"); fcm(ko.token, "dev-ko")
        mockMvc.put("/api/v1/users/me/language") { header("Authorization", "Bearer ${en.token}"); contentType = json; content = """{"language":"en"}""" }
            .andExpect { status { isNoContent() } }
        mockMvc.put("/api/v1/users/me/language") { header("Authorization", "Bearer ${ko.token}"); contentType = json; content = """{"language":"fr"}""" }
            .andExpect { status { isBadRequest() } }
        assertEquals("en", parse(mockMvc.get("/api/v1/users/me") { header("Authorization", "Bearer ${en.token}") }.andReturn().response.contentAsString)["language"].asString())
        recorder.sent.clear()

        memberMission(owner.token, roomId)

        assertEquals("${owner.nickname} created a new mission", ofType(en.token, "NEW_MEMBER_MISSION").single()["title"].asString())
        assertEquals("${owner.nickname}님이 새 미션을 만들었어요", ofType(ko.token, "NEW_MEMBER_MISSION").single()["title"].asString())
        assertEquals(2, recorder.sent.size)
        assertEquals("${owner.nickname} created a new mission", recorder.sent.single { it.tokens == listOf("dev-en") }.title)
        assertEquals("${owner.nickname}님이 새 미션을 만들었어요", recorder.sent.single { it.tokens == listOf("dev-ko") }.title)
    }
}
