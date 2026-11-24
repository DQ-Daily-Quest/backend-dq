package com.dq.backend.domain.proof

import com.dq.backend.domain.mission.entity.MissionTemplate
import com.dq.backend.domain.mission.repository.MissionTemplateRepository
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.http.HttpMethod
import org.springframework.http.MediaType
import org.springframework.mock.web.MockMultipartFile
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.delete
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.multipart
import org.springframework.test.web.servlet.patch
import org.springframework.test.web.servlet.post
import tools.jackson.databind.JsonNode
import tools.jackson.databind.ObjectMapper
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.time.Instant
import java.util.concurrent.atomic.AtomicInteger
import javax.imageio.ImageIO
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@SpringBootTest
@AutoConfigureMockMvc
class ProofFlowTest {

    @Autowired lateinit var mockMvc: MockMvc
    @Autowired lateinit var objectMapper: ObjectMapper
    @Autowired lateinit var templateRepository: MissionTemplateRepository

    companion object { private val seq = AtomicInteger() }

    @BeforeTest
    fun seedTemplates() {
        if (templateRepository.count() == 0L) {
            templateRepository.saveAll(listOf("하늘 사진 찍기", "물 마시기").map { MissionTemplate(content = it) })
        }
    }

    private val json = MediaType.APPLICATION_JSON

    private fun user(prefix: String): String {
        val n = seq.incrementAndGet()
        val email = "$prefix$n@proof.test"
        mockMvc.post("/api/v1/auth/signup") {
            contentType = json
            content = """{"email":"$email","password":"P@ssw0rd!","nickname":"p$prefix$n"}"""
        }.andExpect { status { isCreated() } }
        val body = mockMvc.post("/api/v1/auth/login") {
            contentType = json
            content = """{"email":"$email","password":"P@ssw0rd!"}"""
        }.andReturn().response.contentAsString
        return objectMapper.readTree(body).get("accessToken").asString()
    }

    private fun parse(body: String): JsonNode = objectMapper.readTree(body)

    private fun room(token: String): Long = parse(
        mockMvc.post("/api/v1/rooms") {
            header("Authorization", "Bearer $token"); contentType = json
            content = """{"name":"Proof Room","isPublic":true}"""
        }.andExpect { status { isCreated() } }.andReturn().response.contentAsString,
    ).get("roomId").asLong()

    private fun join(token: String, roomId: Long) =
        mockMvc.post("/api/v1/rooms/$roomId/join") { header("Authorization", "Bearer $token") }.andExpect { status { isOk() } }

    private fun memberMission(token: String, roomId: Long, coins: Int = 100, dueAt: Instant? = null): Long {
        val due = dueAt?.let { ""","dueAt":"$it"""" } ?: ""
        return parse(
            mockMvc.post("/api/v1/rooms/$roomId/missions") {
                header("Authorization", "Bearer $token"); contentType = json
                content = """{"content":"테스트 미션","rewardCoins":$coins$due}"""
            }.andExpect { status { isCreated() } }.andReturn().response.contentAsString,
        ).get("missionId").asLong()
    }

    private fun submitText(token: String, missionId: Long, text: String = "했어요") =
        mockMvc.post("/api/v1/missions/$missionId/proofs") {
            header("Authorization", "Bearer $token"); contentType = json
            content = """{"mediaType":"TEXT","text":"$text"}"""
        }

    private fun me(token: String): JsonNode =
        parse(mockMvc.get("/api/v1/users/me") { header("Authorization", "Bearer $token") }.andReturn().response.contentAsString)

    @Test
    fun `혼자인 룸에서 APP 미션 인증을 올리면 즉시 승인되고 템플릿 코인이 지급된다`() {
        val solo = user("solo")
        val roomId = room(solo)
        val todayId = parse(
            mockMvc.get("/api/v1/rooms/$roomId/missions/today") { header("Authorization", "Bearer $solo") }
                .andExpect { jsonPath("$.reward.type") { value("COIN") }; jsonPath("$.reward.amount") { value(50) } }
                .andReturn().response.contentAsString,
        ).get("missionId").asLong()
        submitText(solo, todayId).andExpect {
            status { isCreated() }
            jsonPath("$.status") { value("APPROVED") }
            jsonPath("$.approval.required") { value(1) }
        }
        val me = me(solo)
        assertEquals(50, me.get("coins").asInt())
        assertEquals(1, me.get("stats").get("completedMissionCount").asInt())
        submitText(solo, todayId).andExpect { status { isConflict() }; jsonPath("$.code") { value("PROOF_ALREADY_SUBMITTED") } }
        // 멤버 미션은 생성자가 직접 인증할 수 없다
        val mine = memberMission(solo, roomId)
        submitText(solo, mine).andExpect { status { isForbidden() }; jsonPath("$.code") { value("CREATOR_CANNOT_SUBMIT") } }
    }

    @Test
    fun `멤버 미션은 생성자만 승인할 수 있고 승인되면 보상이 한 번 지급된다`() {
        val owner = user("own"); val a = user("a"); val b = user("b")
        val roomId = room(owner); join(a, roomId); join(b, roomId)
        val missionId = memberMission(owner, roomId, coins = 50)
        val proofId = parse(
            submitText(a, missionId).andExpect {
                status { isCreated() }
                jsonPath("$.status") { value("PENDING") }
                jsonPath("$.approval.required") { value(1) } // 생성자 한 표
            }.andReturn().response.contentAsString,
        ).get("proofId").asLong()

        mockMvc.post("/api/v1/proofs/$proofId/approve") { header("Authorization", "Bearer $a") }
            .andExpect { status { isForbidden() }; jsonPath("$.code") { value("CANNOT_VOTE_OWN_PROOF") } }
        // 생성자가 아닌 멤버는 투표 불가
        mockMvc.post("/api/v1/proofs/$proofId/approve") { header("Authorization", "Bearer $b") }
            .andExpect { status { isForbidden() }; jsonPath("$.code") { value("NOT_MISSION_APPROVER") } }
        // 미션 응답에 myProof / proofCount 반영
        mockMvc.get("/api/v1/rooms/$roomId/missions") { header("Authorization", "Bearer $a"); param("type", "MEMBER") }
            .andExpect { jsonPath("$.content[0].myProof.status") { value("PENDING") }; jsonPath("$.content[0].proofCount") { value(1) } }
        // 승인 대기 목록: 생성자(owner)에게만 보이고 b, a 에게는 안 보임
        mockMvc.get("/api/v1/rooms/$roomId/proofs/pending") { header("Authorization", "Bearer $owner") }
            .andExpect { jsonPath("$.totalElements") { value(1) } }
        mockMvc.get("/api/v1/rooms/$roomId/proofs/pending") { header("Authorization", "Bearer $b") }
            .andExpect { jsonPath("$.totalElements") { value(0) } }
        mockMvc.get("/api/v1/rooms/mine") { header("Authorization", "Bearer $owner") }
            .andExpect { jsonPath("$[0].pendingProofCount") { value(1) } }

        mockMvc.post("/api/v1/proofs/$proofId/approve") { header("Authorization", "Bearer $owner") }
            .andExpect {
                status { isOk() }
                jsonPath("$.status") { value("APPROVED") }
                jsonPath("$.rewardGranted.type") { value("COIN") }
                jsonPath("$.rewardGranted.amount") { value(50) }
                jsonPath("$.rewardGranted.streakBonus") { value(0) }
            }
        assertEquals(50, me(a).get("coins").asInt())
        mockMvc.post("/api/v1/proofs/$proofId/reject") { header("Authorization", "Bearer $owner") }
            .andExpect { status { isConflict() }; jsonPath("$.code") { value("PROOF_ALREADY_FINALIZED") } }
        mockMvc.get("/api/v1/rooms/$roomId/proofs/pending") { header("Authorization", "Bearer $owner") }
            .andExpect { jsonPath("$.totalElements") { value(0) } }
        mockMvc.delete("/api/v1/proofs/$proofId") { header("Authorization", "Bearer $a") }.andExpect { status { isConflict() } }
    }

    @Test
    fun `APP 미션은 멤버 투표로 확정되고 거절 후 재제출할 수 있으며 투표는 변경 가능하다`() {
        val owner = user("own"); val a = user("a"); val b = user("b"); val c = user("c")
        val roomId = room(owner); join(a, roomId); join(b, roomId); join(c, roomId)
        val appId = parse(
            mockMvc.get("/api/v1/rooms/$roomId/missions/today") { header("Authorization", "Bearer $a") }.andReturn().response.contentAsString,
        ).get("missionId").asLong()
        val proofId = parse(submitText(a, appId).andReturn().response.contentAsString).get("proofId").asLong()
        // 4명 → required = ceil(3/2) = 2
        mockMvc.post("/api/v1/proofs/$proofId/reject") { header("Authorization", "Bearer $b") }
            .andExpect { jsonPath("$.status") { value("PENDING") }; jsonPath("$.approval.rejected") { value(1) }; jsonPath("$.approval.required") { value(2) } }
        mockMvc.post("/api/v1/proofs/$proofId/approve") { header("Authorization", "Bearer $b") }
            .andExpect { jsonPath("$.approval.approved") { value(1) }; jsonPath("$.approval.rejected") { value(0) } }
        mockMvc.post("/api/v1/proofs/$proofId/reject") { header("Authorization", "Bearer $c") }.andExpect { jsonPath("$.status") { value("PENDING") } }
        mockMvc.post("/api/v1/proofs/$proofId/reject") { header("Authorization", "Bearer $owner") }
            .andExpect { jsonPath("$.status") { value("REJECTED") }; jsonPath("$.rewardGranted") { value(null) } }
        assertEquals(0, me(a).get("coins").asInt())
        submitText(a, appId, "다시 했어요").andExpect { status { isCreated() }; jsonPath("$.status") { value("PENDING") } }
    }

    @Test
    fun `피드는 최근 인증을 최신순으로 주고 상세를 보면 viewed 가 true 가 된다`() {
        val owner = user("own"); val a = user("a")
        val roomId = room(owner); join(a, roomId)
        val m1 = memberMission(owner, roomId); val m2 = memberMission(owner, roomId)
        val p1 = parse(submitText(a, m1).andReturn().response.contentAsString).get("proofId").asLong()
        val p2 = parse(submitText(a, m2).andReturn().response.contentAsString).get("proofId").asLong()

        val feed = parse(
            mockMvc.get("/api/v1/rooms/$roomId/feed") { header("Authorization", "Bearer $owner") }
                .andExpect { status { isOk() }; jsonPath("$.totalElements") { value(2) } }.andReturn().response.contentAsString,
        ).get("content")
        assertEquals(p2, feed[0].get("proofId").asLong())
        assertEquals(false, feed[0].get("viewed").asBoolean())

        mockMvc.get("/api/v1/proofs/$p1") { header("Authorization", "Bearer $owner") }
            .andExpect {
                status { isOk() }
                jsonPath("$.mission.missionId") { value(m1) }
                jsonPath("$.room.roomId") { value(roomId) }
                jsonPath("$.approval.voters") { isArray() }
            }
        val after = parse(mockMvc.get("/api/v1/rooms/$roomId/feed") { header("Authorization", "Bearer $owner") }.andReturn().response.contentAsString).get("content")
        assertEquals(true, after.first { it.get("proofId").asLong() == p1 }.get("viewed").asBoolean())
        // 비멤버는 피드 403
        mockMvc.get("/api/v1/rooms/$roomId/feed") { header("Authorization", "Bearer ${user("x")}") }.andExpect { status { isForbidden() } }
    }

    @Test
    fun `오늘의 APP 미션에 인증하면 멤버 목록과 내 룸 목록의 todayMissionDone 이 true 가 된다`() {
        val owner = user("own"); val a = user("a")
        val roomId = room(owner); join(a, roomId)
        val todayId = parse(
            mockMvc.get("/api/v1/rooms/$roomId/missions/today") { header("Authorization", "Bearer $a") }.andReturn().response.contentAsString,
        ).get("missionId").asLong()
        submitText(a, todayId, "하늘 찍음").andExpect { status { isCreated() } }

        val members = parse(mockMvc.get("/api/v1/rooms/$roomId/members") { header("Authorization", "Bearer $owner") }.andReturn().response.contentAsString)
        val byRole = members.associateBy { it.get("role").asString() }
        assertEquals(true, byRole.getValue("MEMBER").get("todayMissionDone").asBoolean())
        assertEquals(false, byRole.getValue("OWNER").get("todayMissionDone").asBoolean())
        mockMvc.get("/api/v1/rooms/mine") { header("Authorization", "Bearer $a") }
            .andExpect { jsonPath("$[0].todayMissionDone") { value(true) } }
    }

    @Test
    fun `대기 중인 본인 인증은 삭제할 수 있고 타인은 삭제할 수 없다`() {
        val owner = user("own"); val a = user("a")
        val roomId = room(owner); join(a, roomId)
        val missionId = memberMission(owner, roomId)
        val proofId = parse(submitText(a, missionId).andReturn().response.contentAsString).get("proofId").asLong()
        mockMvc.delete("/api/v1/proofs/$proofId") { header("Authorization", "Bearer $owner") }.andExpect { status { isForbidden() } }
        mockMvc.delete("/api/v1/proofs/$proofId") { header("Authorization", "Bearer $a") }.andExpect { status { isNoContent() } }
        mockMvc.get("/api/v1/proofs/$proofId") { header("Authorization", "Bearer $a") }
            .andExpect { status { isNotFound() }; jsonPath("$.code") { value("PROOF_NOT_FOUND") } }
        // 삭제 후 다시 제출 가능
        submitText(a, missionId).andExpect { status { isCreated() } }
    }

    @Test
    fun `리액션은 화이트리스트만 허용되고 추가·취소된다`() {
        val owner = user("own"); val a = user("a")
        val roomId = room(owner); join(a, roomId)
        val missionId = memberMission(owner, roomId)
        val proofId = parse(submitText(a, missionId).andReturn().response.contentAsString).get("proofId").asLong()
        mockMvc.post("/api/v1/proofs/$proofId/reactions") { header("Authorization", "Bearer $owner"); contentType = json; content = """{"emoji":"🍕"}""" }
            .andExpect { status { isBadRequest() }; jsonPath("$.code") { value("INVALID_EMOJI") } }
        mockMvc.post("/api/v1/proofs/$proofId/reactions") { header("Authorization", "Bearer $owner"); contentType = json; content = """{"emoji":"❤️"}""" }
            .andExpect { status { isOk() }; jsonPath("$[0].emoji") { value("❤️") }; jsonPath("$[0].count") { value(1) }; jsonPath("$[0].reacted") { value(true) } }
        mockMvc.post("/api/v1/proofs/$proofId/reactions") { header("Authorization", "Bearer $owner"); contentType = json; content = """{"emoji":"❤️"}""" }
            .andExpect { jsonPath("$[0].count") { value(1) } } // 중복 1회만
        mockMvc.delete("/api/v1/proofs/$proofId/reactions") { header("Authorization", "Bearer $owner"); contentType = json; content = """{"emoji":"❤️"}""" }
            .andExpect { status { isOk() }; jsonPath("$.length()") { value(0) } }
    }

    @Test
    fun `마감된 미션에는 인증을 올릴 수 없다`() {
        val owner = user("own")
        val roomId = room(owner)
        val missionId = memberMission(owner, roomId, dueAt = Instant.now().plusMillis(1200))
        Thread.sleep(1500)
        submitText(owner, missionId).andExpect { status { isConflict() }; jsonPath("$.code") { value("MISSION_EXPIRED") } }
    }

    @Test
    fun `이미지를 업로드하면 썸네일과 크기를 돌려주고 파일이 서빙된다`() {
        val owner = user("own")
        val png = ByteArrayOutputStream().also { ImageIO.write(BufferedImage(800, 600, BufferedImage.TYPE_INT_RGB), "png", it) }.toByteArray()
        val body = mockMvc.multipart(HttpMethod.POST, "/api/v1/uploads") {
            file(MockMultipartFile("file", "sky.png", "image/png", png))
            param("purpose", "PROOF")
            header("Authorization", "Bearer $owner")
        }.andExpect {
            status { isCreated() }
            jsonPath("$.mediaType") { value("IMAGE") }
            jsonPath("$.width") { value(800) }
            jsonPath("$.height") { value(600) }
            jsonPath("$.thumbnailUrl") { exists() }
        }.andReturn().response.contentAsString
        val url = parse(body).get("url").asString()
        assertTrue(url.contains("/files/proofs/"))
        val path = url.substringAfter("http://localhost:8080")
        mockMvc.get(path).andExpect { status { isOk() } } // 공개 경로, 인증 불필요

        // 큰 사진은 건너뛰며 읽어 썸네일을 만들지만, 응답의 크기는 원본 그대로다
        val big = ByteArrayOutputStream().also { ImageIO.write(BufferedImage(4000, 3000, BufferedImage.TYPE_INT_RGB), "jpg", it) }.toByteArray()
        mockMvc.multipart(HttpMethod.POST, "/api/v1/uploads") {
            file(MockMultipartFile("file", "big.jpg", "image/jpeg", big)); header("Authorization", "Bearer $owner")
        }.andExpect { status { isCreated() }; jsonPath("$.width") { value(4000) }; jsonPath("$.height") { value(3000) }; jsonPath("$.thumbnailUrl") { exists() } }

        // 파일은 작아도 해상도가 1억 화소를 넘으면 펼치지 않고 거절한다 (메모리 보호)
        val bomb = ByteArrayOutputStream().also { ImageIO.write(BufferedImage(12000, 9000, BufferedImage.TYPE_BYTE_BINARY), "png", it) }.toByteArray()
        assertTrue(bomb.size < 1024 * 1024)
        mockMvc.multipart(HttpMethod.POST, "/api/v1/uploads") {
            file(MockMultipartFile("file", "bomb.png", "image/png", bomb)); header("Authorization", "Bearer $owner")
        }.andExpect { status { isBadRequest() }; jsonPath("$.code") { value("FILE_TOO_LARGE") } }

        // 세로로 찍은 폰 사진(픽셀은 가로, EXIF 방향 6): 크기는 보이는 방향(세로)으로 알려 주고 썸네일도 세워서 저장한다
        val portrait = ExifOrientationTest.jpegWithOrientation(BufferedImage(1600, 1200, BufferedImage.TYPE_INT_RGB), 6)
        val portraitBody = mockMvc.multipart(HttpMethod.POST, "/api/v1/uploads") {
            file(MockMultipartFile("file", "portrait.jpg", "image/jpeg", portrait)); header("Authorization", "Bearer $owner")
        }.andExpect { status { isCreated() }; jsonPath("$.width") { value(1200) }; jsonPath("$.height") { value(1600) } }.andReturn().response.contentAsString
        val thumbPath = parse(portraitBody).get("thumbnailUrl").asString().substringAfter("http://localhost:8080")
        val thumb = ImageIO.read(java.io.ByteArrayInputStream(mockMvc.get(thumbPath).andReturn().response.contentAsByteArray))
        assertTrue(thumb.height > thumb.width, "썸네일이 눕혀져 있다: ${thumb.width}x${thumb.height}")

        // 영상: 10MB 까지, 스트림으로 저장
        val mp4 = ByteArray(200_000) { 1 }
        val videoUrl = parse(
            mockMvc.multipart(HttpMethod.POST, "/api/v1/uploads") {
                file(MockMultipartFile("file", "clip.mp4", "video/mp4", mp4)); header("Authorization", "Bearer $owner")
            }.andExpect { status { isCreated() }; jsonPath("$.mediaType") { value("VIDEO") }; jsonPath("$.thumbnailUrl") { value(null) } }.andReturn().response.contentAsString,
        ).get("url").asString()
        assertEquals(mp4.size, mockMvc.get(videoUrl.substringAfter("http://localhost:8080")).andReturn().response.contentAsByteArray.size)
        mockMvc.multipart(HttpMethod.POST, "/api/v1/uploads") {
            file(MockMultipartFile("file", "long.mp4", "video/mp4", ByteArray(10 * 1024 * 1024 + 1))); header("Authorization", "Bearer $owner")
        }.andExpect { status { isBadRequest() }; jsonPath("$.code") { value("FILE_TOO_LARGE") } }

        mockMvc.multipart(HttpMethod.POST, "/api/v1/uploads") {
            file(MockMultipartFile("file", "a.gif", "image/gif", byteArrayOf(1, 2, 3)))
            header("Authorization", "Bearer $owner")
        }.andExpect { status { isBadRequest() }; jsonPath("$.code") { value("UNSUPPORTED_MEDIA_TYPE") } }
    }

    private fun vote(token: String, proofId: Long, vote: String) =
        mockMvc.post("/api/v1/proofs/$proofId/${if (vote == "APPROVE") "approve" else "reject"}") { header("Authorization", "Bearer $token") }

    private fun todayMission(token: String, roomId: Long): Long =
        parse(mockMvc.get("/api/v1/rooms/$roomId/missions/today") { header("Authorization", "Bearer $token") }.andReturn().response.contentAsString).get("missionId").asLong()

    @Test
    fun `투표 도중 멤버가 나가 기준이 줄어도 거절 표로 승인되지 않는다`() {
        val a = user("va"); val b = user("vb"); val c = user("vc"); val d = user("vd")
        val roomId = room(a); join(b, roomId); join(c, roomId); join(d, roomId) // 4명 → 필요한 표 2
        val proofId = parse(submitText(a, todayMission(a, roomId)).andReturn().response.contentAsString).get("proofId").asLong()
        vote(b, proofId, "APPROVE").andExpect { status { isOk() }; jsonPath("$.status") { value("PENDING") } }
        mockMvc.delete("/api/v1/rooms/$roomId/leave") { header("Authorization", "Bearer $d") }.andExpect { status { isNoContent() } } // 3명 → 필요한 표 1

        // 승인 1표가 이미 기준(1)을 채웠지만, 거절을 누른 사람 때문에 승인으로 확정되면 안 된다
        vote(c, proofId, "REJECT").andExpect { status { isOk() }; jsonPath("$.status") { value("REJECTED") } }
        assertEquals(0, me(a).get("coins").asInt())
    }

    @Test
    fun `기준이 줄어든 뒤 승인 표가 들어오면 승인된다`() {
        val a = user("wa"); val b = user("wb"); val c = user("wc"); val d = user("wd")
        val roomId = room(a); join(b, roomId); join(c, roomId); join(d, roomId)
        val proofId = parse(submitText(a, todayMission(a, roomId)).andReturn().response.contentAsString).get("proofId").asLong()
        vote(b, proofId, "REJECT").andExpect { jsonPath("$.status") { value("PENDING") } }
        mockMvc.delete("/api/v1/rooms/$roomId/leave") { header("Authorization", "Bearer $d") }.andExpect { status { isNoContent() } }
        vote(c, proofId, "APPROVE").andExpect { status { isOk() }; jsonPath("$.status") { value("APPROVED") } }
        assertTrue(me(a).get("coins").asInt() > 0)
    }

    @Test
    fun `같은 인증을 여러 번 열거나 같은 리액션을 연달아 눌러도 오류가 없다`() {
        val a = user("ia"); val b = user("ib")
        val roomId = room(a); join(b, roomId)
        val proofId = parse(submitText(a, todayMission(a, roomId)).andReturn().response.contentAsString).get("proofId").asLong()
        repeat(3) { mockMvc.get("/api/v1/proofs/$proofId") { header("Authorization", "Bearer $b") }.andExpect { status { isOk() } } }
        repeat(3) {
            mockMvc.post("/api/v1/proofs/$proofId/reactions") { header("Authorization", "Bearer $b"); contentType = json; content = """{"emoji":"❤️"}""" }
                .andExpect { status { isOk() }; jsonPath("$[0].count") { value(1) } }
        }
        // 읽음 표시가 남는다 (피드의 viewed)
        val feed = parse(mockMvc.get("/api/v1/rooms/$roomId/feed") { header("Authorization", "Bearer $b") }.andReturn().response.contentAsString)
        assertTrue(feed.get("content").toList().first { it.get("proofId").asLong() == proofId }.get("viewed").asBoolean())
    }

    @Test
    fun `거절된 인증만 남은 미션은 고치고 지울 수 있고 마감은 30일을 넘길 수 없다`() {
        val a = user("ma"); val b = user("mb")
        val roomId = room(a); join(b, roomId)
        val missionId = memberMission(a, roomId)
        val proofId = parse(submitText(b, missionId).andReturn().response.contentAsString).get("proofId").asLong()
        // 대기 중인 인증이 있으면 그대로 막힌다
        mockMvc.delete("/api/v1/missions/$missionId") { header("Authorization", "Bearer $a") }.andExpect { status { isConflict() }; jsonPath("$.code") { value("MISSION_HAS_PROOFS") } }
        vote(a, proofId, "REJECT").andExpect { jsonPath("$.status") { value("REJECTED") } }

        mockMvc.patch("/api/v1/missions/$missionId") { header("Authorization", "Bearer $a"); contentType = json; content = """{"content":"   "}""" }
            .andExpect { status { isBadRequest() } }
        mockMvc.patch("/api/v1/missions/$missionId") { header("Authorization", "Bearer $a"); contentType = json; content = """{"content":"  고친 미션  "}""" }
            .andExpect { status { isOk() }; jsonPath("$.content") { value("고친 미션") } }
        mockMvc.patch("/api/v1/missions/$missionId") { header("Authorization", "Bearer $a"); contentType = json; content = """{"dueAt":"${Instant.now().plusSeconds(31L * 86400)}"}""" }
            .andExpect { status { isBadRequest() } }
        mockMvc.delete("/api/v1/missions/$missionId") { header("Authorization", "Bearer $a") }.andExpect { status { isNoContent() } }
        mockMvc.get("/api/v1/proofs/$proofId") { header("Authorization", "Bearer $a") }.andExpect { status { isNotFound() } }

        mockMvc.post("/api/v1/rooms/$roomId/missions") { header("Authorization", "Bearer $a"); contentType = json; content = """{"content":"먼 미래","rewardCoins":50,"dueAt":"2099-01-01T00:00:00Z"}""" }
            .andExpect { status { isBadRequest() } }
        mockMvc.post("/api/v1/rooms/$roomId/missions") { header("Authorization", "Bearer $a"); contentType = json; content = """{"content":"  a  ","rewardCoins":50}""" }
            .andExpect { status { isBadRequest() } }
    }

    @Test
    fun `마감된 미션 목록은 최근 것부터 나온다`() {
        val a = user("oa")
        val roomId = room(a)
        val ids = (1..3).map { memberMission(a, roomId, dueAt = Instant.now().plusSeconds(3600L * it)) }
        // 진행 중: 마감이 가까운 것부터
        val active = parse(mockMvc.get("/api/v1/rooms/$roomId/missions") { header("Authorization", "Bearer $a"); param("type", "MEMBER") }.andReturn().response.contentAsString)
        assertEquals(ids, active.get("content").toList().map { it.get("missionId").asLong() })
        // 전체: 마감이 늦은(최근) 것부터
        val all = parse(mockMvc.get("/api/v1/rooms/$roomId/missions") { header("Authorization", "Bearer $a"); param("type", "MEMBER"); param("status", "ALL") }.andReturn().response.contentAsString)
        assertEquals(ids.reversed(), all.get("content").toList().map { it.get("missionId").asLong() })
    }
}
