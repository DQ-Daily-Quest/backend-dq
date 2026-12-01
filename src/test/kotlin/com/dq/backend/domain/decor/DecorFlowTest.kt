package com.dq.backend.domain.decor

import com.dq.backend.domain.mission.entity.MissionTemplate
import com.dq.backend.domain.mission.repository.MissionTemplateRepository
import com.dq.backend.domain.reward.entity.Item
import com.dq.backend.domain.reward.entity.ItemCategory
import com.dq.backend.domain.reward.entity.ItemType
import com.dq.backend.domain.reward.repository.ItemRepository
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
import org.springframework.test.web.servlet.put
import tools.jackson.databind.JsonNode
import tools.jackson.databind.ObjectMapper
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicInteger
import javax.imageio.ImageIO
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

@SpringBootTest
@AutoConfigureMockMvc
class DecorFlowTest {

    @Autowired lateinit var mockMvc: MockMvc
    @Autowired lateinit var objectMapper: ObjectMapper
    @Autowired lateinit var templateRepository: MissionTemplateRepository
    @Autowired lateinit var itemRepository: ItemRepository

    companion object { private val seq = AtomicInteger() }

    @BeforeTest
    fun seed() {
        if (templateRepository.count() == 0L) templateRepository.save(MissionTemplate(content = "하늘 사진 찍기"))
        if (itemRepository.findAll().none { it.name == "작은 의자" }) {
            itemRepository.saveAll(
                listOf(
                    Item("작은 의자", ItemType.FURNITURE, ItemCategory.CHAIR, 10),
                    Item("작은 벽지", ItemType.FURNITURE, ItemCategory.WALL, 10),
                    Item("비싼 침대", ItemType.FURNITURE, ItemCategory.BED, 9999),
                    Item("데코용 모자", ItemType.AVATAR, ItemCategory.HAT, 10),
                    Item("기본 방", ItemType.FURNITURE, ItemCategory.FLOOR, 0, isDefault = true, code = "t_room_16x16"),
                    Item("테스트 러그", ItemType.FURNITURE, ItemCategory.DECO, 10, imageUrl = "https://cdn.test/t_rug/t_rug.png", code = "t_rug", thumbnailUrl = "https://cdn.test/t_rug/t_rug_thumb.png"),
                ),
            )
        }
    }

    private val json = MediaType.APPLICATION_JSON
    private fun parse(b: String): JsonNode = objectMapper.readTree(b)
    private fun itemId(name: String) = itemRepository.findAll().first { it.name == name }.id

    private fun user(prefix: String): String {
        val n = seq.incrementAndGet()
        val email = "$prefix$n@decor.test"
        mockMvc.post("/api/v1/auth/signup") { contentType = json; content = """{"email":"$email","password":"P@ssw0rd!","nickname":"d$prefix$n"}""" }.andExpect { status { isCreated() } }
        return parse(mockMvc.post("/api/v1/auth/login") { contentType = json; content = """{"email":"$email","password":"P@ssw0rd!"}""" }.andReturn().response.contentAsString).get("accessToken").asString()
    }

    private fun room(token: String): Long = parse(
        mockMvc.post("/api/v1/rooms") { header("Authorization", "Bearer $token"); contentType = json; content = """{"name":"Decor Room","isPublic":true}""" }
            .andReturn().response.contentAsString,
    ).get("roomId").asLong()

    /** 혼자인 룸의 APP 미션으로 50코인을 번 뒤 아이템 구매 */
    private fun buy(token: String, name: String) {
        val r = room(token)
        val today = parse(mockMvc.get("/api/v1/rooms/$r/missions/today") { header("Authorization", "Bearer $token") }.andReturn().response.contentAsString).get("missionId").asLong()
        mockMvc.post("/api/v1/missions/$today/proofs") { header("Authorization", "Bearer $token"); contentType = json; content = """{"mediaType":"TEXT","text":"ok"}""" }.andExpect { status { isCreated() } }
        mockMvc.post("/api/v1/shop/items/${itemId(name)}/purchase") { header("Authorization", "Bearer $token") }.andExpect { status { isOk() } }
    }

    @Test
    fun `멤버가 보유한 가구만 보유자 수만큼 배치할 수 있고 저장은 덮어쓰기다`() {
        val owner = user("own"); val member = user("mem")
        val roomId = room(owner)
        mockMvc.post("/api/v1/rooms/$roomId/join") { header("Authorization", "Bearer $member") }.andExpect { status { isOk() } }
        val chair = itemId("작은 의자"); val wall = itemId("작은 벽지"); val bed = itemId("비싼 침대"); val hat = itemId("데코용 모자")

        // 아무도 의자가 없음 → 403
        mockMvc.put("/api/v1/rooms/$roomId/decorations") {
            header("Authorization", "Bearer $owner"); contentType = json
            content = """{"placements":[{"itemId":$chair,"x":0.5,"y":0.5}]}"""
        }.andExpect { status { isForbidden() }; jsonPath("$.code") { value("ITEM_NOT_OWNED_IN_ROOM") } }

        buy(member, "작은 의자") // 멤버가 의자 1개 보유
        // 의자 1개 OK (owner 는 멤버 소유 가구도 배치 가능), 2개는 보유 수 초과
        mockMvc.put("/api/v1/rooms/$roomId/decorations") {
            header("Authorization", "Bearer $owner"); contentType = json
            content = """{"placements":[{"itemId":$chair,"x":0.5,"y":0.5,"z":1,"rotation":90}]}"""
        }.andExpect {
            status { isOk() }
            jsonPath("$.placements.length()") { value(1) }
            jsonPath("$.placements[0].rotation") { value(90) }
            jsonPath("$.placements[0].item.category") { value("CHAIR") }
            jsonPath("$.updatedBy.nickname") { exists() }
        }
        mockMvc.put("/api/v1/rooms/$roomId/decorations") {
            header("Authorization", "Bearer $owner"); contentType = json
            content = """{"placements":[{"itemId":$chair,"x":0.1,"y":0.1},{"itemId":$chair,"x":0.9,"y":0.9}]}"""
        }.andExpect { status { isForbidden() } }

        // 아바타 아이템은 배치 불가(404), 좌표 범위 밖 400, 배경은 WALL/FLOOR 만
        mockMvc.put("/api/v1/rooms/$roomId/decorations") {
            header("Authorization", "Bearer $owner"); contentType = json
            content = """{"placements":[{"itemId":$hat,"x":0.5,"y":0.5}]}"""
        }.andExpect { status { isNotFound() } }
        mockMvc.put("/api/v1/rooms/$roomId/decorations") {
            header("Authorization", "Bearer $owner"); contentType = json
            content = """{"placements":[{"itemId":$chair,"x":1.5,"y":0.5}]}"""
        }.andExpect { status { isBadRequest() } }
        mockMvc.put("/api/v1/rooms/$roomId/decorations") {
            header("Authorization", "Bearer $owner"); contentType = json
            content = """{"backgroundItemId":$bed,"placements":[]}"""
        }.andExpect { status { isBadRequest() } }

        buy(owner, "작은 벽지")
        // 배경 + 빈 배치로 덮어쓰기 → 의자 사라짐
        mockMvc.put("/api/v1/rooms/$roomId/decorations") {
            header("Authorization", "Bearer $member"); contentType = json
            content = """{"backgroundItemId":$wall,"placements":[]}"""
        }.andExpect { status { isOk() }; jsonPath("$.background.itemId") { value(wall) }; jsonPath("$.placements.length()") { value(0) } }

        // 조회는 멤버 누구나 같은 결과, 비멤버 403
        mockMvc.get("/api/v1/rooms/$roomId/decorations") { header("Authorization", "Bearer $owner") }
            .andExpect { status { isOk() }; jsonPath("$.background.itemId") { value(wall) } }
        // 비멤버: 공개 룸이라 조회는 되지만 저장은 안 된다
        val outsider = user("x")
        mockMvc.get("/api/v1/rooms/$roomId/decorations") { header("Authorization", "Bearer $outsider") }.andExpect { status { isOk() } }
        mockMvc.put("/api/v1/rooms/$roomId/decorations") { header("Authorization", "Bearer $outsider"); contentType = json; content = """{"placements":[]}""" }
            .andExpect { status { isForbidden() } }

        // 배치 가능 목록: 의자(보유 1, 배치 0), 벽지(보유 1)
        val avail = parse(mockMvc.get("/api/v1/rooms/$roomId/decorations/available") { header("Authorization", "Bearer $owner") }.andExpect { status { isOk() } }.andReturn().response.contentAsString)
        val byName = avail.associateBy { it.get("item").get("name").asString() }
        assertEquals(1, byName.getValue("작은 의자").get("ownerCount").asInt())
        assertEquals(0, byName.getValue("작은 의자").get("placedCount").asInt())
        assertEquals(1, byName.getValue("작은 벽지").get("ownerCount").asInt())
    }

    @Test
    fun `기본 방은 가입할 때 지급되어 바로 배경으로 쓸 수 있고 응답에 에셋 코드가 나온다`() {
        val owner = user("bg")
        val roomId = room(owner)
        val floor = itemId("기본 방"); val rug = itemId("테스트 러그")

        val mine = parse(mockMvc.get("/api/v1/users/me/items") { header("Authorization", "Bearer $owner") }.andReturn().response.contentAsString)
        val granted = mine.first { it.get("code")?.takeIf { c -> !c.isNull }?.asString() == "t_room_16x16" }
        assertEquals("DEFAULT", granted.get("acquiredBy").asString())
        assertEquals("FLOOR", granted.get("category").asString())

        // 상점: 썸네일은 thumbnailUrl 로 따로 주고 imageUrl(방에 놓는 그림)은 그대로다. 썸네일이 없는 아이템은 null
        mockMvc.get("/api/v1/shop/items/$rug") { header("Authorization", "Bearer $owner") }.andExpect {
            status { isOk() }
            jsonPath("$.imageUrl") { value("https://cdn.test/t_rug/t_rug.png") }
            jsonPath("$.thumbnailUrl") { value("https://cdn.test/t_rug/t_rug_thumb.png") }
        }
        mockMvc.get("/api/v1/shop/items/$floor") { header("Authorization", "Bearer $owner") }.andExpect {
            status { isOk() }; jsonPath("$.thumbnailUrl") { value(null) }
        }
        assertEquals(true, mine.first { it.get("itemId").asLong() == floor }.has("thumbnailUrl"))

        buy(owner, "테스트 러그")
        // 16칸 그리드 좌표(gridX/16)와 90도 단위 회전, 러그는 z=0
        mockMvc.put("/api/v1/rooms/$roomId/decorations") {
            header("Authorization", "Bearer $owner"); contentType = json
            content = """{"backgroundItemId":$floor,"placements":[{"itemId":$rug,"x":0.9375,"y":0.0625,"z":0,"rotation":270}]}"""
        }.andExpect {
            status { isOk() }
            jsonPath("$.background.code") { value("t_room_16x16") }
            jsonPath("$.background.category") { value("FLOOR") }
            jsonPath("$.placements[0].item.code") { value("t_rug") }
            jsonPath("$.placements[0].item.imageUrl") { value("https://cdn.test/t_rug/t_rug.png") }
            jsonPath("$.placements[0].item.thumbnailUrl") { value("https://cdn.test/t_rug/t_rug_thumb.png") }
            jsonPath("$.background.thumbnailUrl") { value(null) }
            jsonPath("$.placements[0].x") { value(0.9375) }
            jsonPath("$.placements[0].y") { value(0.0625) }
            jsonPath("$.placements[0].rotation") { value(270) }
        }
        val avail = parse(mockMvc.get("/api/v1/rooms/$roomId/decorations/available") { header("Authorization", "Bearer $owner") }.andReturn().response.contentAsString)
        assertEquals(setOf("t_room_16x16", "t_rug"), avail.toList().map { it.get("item").get("code").asString() }.toSet())
    }

    @Test
    fun `보내지 않은 항목은 그대로 두고 null 과 빈 목록은 비운다`() {
        val owner = user("part")
        val roomId = room(owner)
        val floor = itemId("기본 방"); val rug = itemId("테스트 러그")
        buy(owner, "테스트 러그")
        fun put(body: String) = mockMvc.put("/api/v1/rooms/$roomId/decorations") { header("Authorization", "Bearer $owner"); contentType = json; content = body }

        put("""{"backgroundItemId":$floor,"placements":[{"itemId":$rug,"x":0.5,"y":0.5}]}""").andExpect { status { isOk() } }
        // 가구만 보내면 배경은 유지된다 (예전에는 배경이 지워졌다)
        put("""{"placements":[{"itemId":$rug,"x":0.25,"y":0.25}]}""").andExpect {
            status { isOk() }; jsonPath("$.background.itemId") { value(floor) }; jsonPath("$.placements[0].x") { value(0.25) }
        }
        // 배경만 보내면 가구는 유지된다
        put("""{"backgroundItemId":$floor}""").andExpect { status { isOk() }; jsonPath("$.placements.length()") { value(1) } }
        put("""{"backgroundItemId":$floor,"placements":null}""").andExpect { status { isOk() }; jsonPath("$.placements.length()") { value(1) } }
        // 아무것도 안 보내도 오류 없이 그대로
        put("""{}""").andExpect { status { isOk() }; jsonPath("$.background.itemId") { value(floor) }; jsonPath("$.placements.length()") { value(1) } }
        // 명시적으로 비우기
        put("""{"backgroundItemId":null}""").andExpect { status { isOk() }; jsonPath("$.background") { value(null) }; jsonPath("$.placements.length()") { value(1) } }
        put("""{"placements":[]}""").andExpect { status { isOk() }; jsonPath("$.placements.length()") { value(0) } }
        mockMvc.get("/api/v1/rooms/$roomId/decorations") { header("Authorization", "Bearer $owner") }
            .andExpect { status { isOk() }; jsonPath("$.background") { value(null) }; jsonPath("$.placements.length()") { value(0) } }
        // 잘못된 배경은 여전히 거절
        put("""{"backgroundItemId":$rug}""").andExpect { status { isBadRequest() } }
    }

    @Test
    fun `공개 룸의 꾸미기는 비멤버도 볼 수 있지만 저장과 가구 목록은 멤버만 되고 비공개 룸은 멤버만 본다`() {
        val owner = user("pub"); val visitor = user("vis")
        val roomId = room(owner)
        val floor = itemId("기본 방"); val rug = itemId("테스트 러그")
        buy(owner, "테스트 러그")
        mockMvc.put("/api/v1/rooms/$roomId/decorations") {
            header("Authorization", "Bearer $owner"); contentType = json
            content = """{"backgroundItemId":$floor,"placements":[{"itemId":$rug,"x":0.5,"y":0.25,"rotation":90}]}"""
        }.andExpect { status { isOk() } }

        // 공개 룸: 비멤버도 실제 배경과 배치를 본다. 멤버가 보는 것과 같다.
        val seenByVisitor = mockMvc.get("/api/v1/rooms/$roomId/decorations") { header("Authorization", "Bearer $visitor") }
            .andExpect {
                status { isOk() }
                jsonPath("$.background.itemId") { value(floor) }
                jsonPath("$.placements.length()") { value(1) }
                jsonPath("$.placements[0].item.itemId") { value(rug) }
                jsonPath("$.placements[0].rotation") { value(90) }
            }.andReturn().response.contentAsString
        val seenByOwner = mockMvc.get("/api/v1/rooms/$roomId/decorations") { header("Authorization", "Bearer $owner") }
            .andExpect { status { isOk() } }.andReturn().response.contentAsString
        assertEquals(parse(seenByOwner), parse(seenByVisitor))

        // 열린 것은 조회뿐이다: 비멤버의 저장과 배치 가능한 가구 목록은 그대로 403, 로그인 없이는 401
        mockMvc.put("/api/v1/rooms/$roomId/decorations") { header("Authorization", "Bearer $visitor"); contentType = json; content = """{"placements":[]}""" }
            .andExpect { status { isForbidden() } }
        mockMvc.get("/api/v1/rooms/$roomId/decorations/available") { header("Authorization", "Bearer $visitor") }.andExpect { status { isForbidden() } }
        mockMvc.get("/api/v1/rooms/$roomId/decorations").andExpect { status { isUnauthorized() } }
        mockMvc.get("/api/v1/rooms/$roomId/decorations") { header("Authorization", "Bearer $owner") }
            .andExpect { status { isOk() }; jsonPath("$.placements.length()") { value(1) } }

        // 비공개 룸: 비멤버는 403, 멤버는 200
        val privateRoom = parse(
            mockMvc.post("/api/v1/rooms") { header("Authorization", "Bearer $owner"); contentType = json; content = """{"name":"Secret Decor","isPublic":false}""" }
                .andExpect { status { isCreated() } }.andReturn().response.contentAsString,
        ).get("roomId").asLong()
        mockMvc.get("/api/v1/rooms/$privateRoom/decorations") { header("Authorization", "Bearer $visitor") }
            .andExpect { status { isForbidden() }; jsonPath("$.code") { value("FORBIDDEN") } }
        mockMvc.get("/api/v1/rooms/$privateRoom/decorations") { header("Authorization", "Bearer $owner") }.andExpect { status { isOk() } }

        // 공개 룸을 비공개로 바꾸면 비멤버는 다시 못 본다. 없는 룸은 404
        mockMvc.patch("/api/v1/rooms/$roomId") { header("Authorization", "Bearer $owner"); contentType = json; content = """{"isPublic":false}""" }
            .andExpect { status { isOk() } }
        mockMvc.get("/api/v1/rooms/$roomId/decorations") { header("Authorization", "Bearer $visitor") }.andExpect { status { isForbidden() } }
        mockMvc.get("/api/v1/rooms/999999999/decorations") { header("Authorization", "Bearer $visitor") }.andExpect { status { isNotFound() } }
    }

    @Test
    fun `개인 방은 주인만 저장하고 누구나 보며 가진 가구를 종류마다 하나씩 놓는다`() {
        val me = user("mine"); val friend = user("frnd")
        val myId = parse(mockMvc.get("/api/v1/users/me") { header("Authorization", "Bearer $me") }.andReturn().response.contentAsString).get("userId").asLong()
        val floor = itemId("기본 방"); val rug = itemId("테스트 러그"); val chair = itemId("작은 의자"); val hat = itemId("데코용 모자")
        fun put(body: String, token: String = me) = mockMvc.put("/api/v1/users/me/decorations") { header("Authorization", "Bearer $token"); contentType = json; content = body }

        // 저장한 적이 없으면 빈 방
        mockMvc.get("/api/v1/users/me/decorations") { header("Authorization", "Bearer $me") }.andExpect {
            status { isOk() }
            jsonPath("$.userId") { value(myId) }
            jsonPath("$.background") { value(null) }
            jsonPath("$.placements.length()") { value(0) }
            jsonPath("$.thumbnailUrl") { value(defaultThumb) }
            jsonPath("$.updatedAt") { value(null) }
        }
        mockMvc.get("/api/v1/users/$myId/decorations") { header("Authorization", "Bearer $friend") }
            .andExpect { status { isOk() }; jsonPath("$.placements.length()") { value(0) } }

        // 처음 저장: 가입할 때 받은 기본 방을 배경으로. 아직 사지 않은 가구는 놓을 수 없다
        put("""{"backgroundItemId":$floor,"placements":[{"itemId":$rug,"x":0.5,"y":0.5}]}""").andExpect {
            status { isForbidden() }; jsonPath("$.code") { value("ITEM_NOT_OWNED") }; jsonPath("$.message") { value(org.hamcrest.Matchers.containsString("테스트 러그")) }
        }
        // 거절된 저장은 아무것도 남기지 않는다
        mockMvc.get("/api/v1/users/me/decorations") { header("Authorization", "Bearer $me") }
            .andExpect { status { isOk() }; jsonPath("$.background") { value(null) }; jsonPath("$.updatedAt") { value(null) } }

        buy(me, "테스트 러그")
        put("""{"backgroundItemId":$floor,"placements":[{"itemId":$rug,"x":0.4375,"y":0.1875,"z":2,"rotation":90}]}""").andExpect {
            status { isOk() }
            jsonPath("$.background.itemId") { value(floor) }
            jsonPath("$.placements.length()") { value(1) }
            jsonPath("$.placements[0].item.itemId") { value(rug) }
            jsonPath("$.placements[0].ownerId") { value(myId) }
            jsonPath("$.placements[0].x") { value(0.4375) }
            jsonPath("$.placements[0].rotation") { value(90) }
            jsonPath("$.updatedBy.userId") { value(myId) }
        }

        // 같은 가구 두 개, 가구가 아닌 아이템, 배경이 아닌 배경, 범위를 벗어난 좌표는 거절하고 기존 방은 그대로다
        put("""{"placements":[{"itemId":$rug,"x":0.1,"y":0.1},{"itemId":$rug,"x":0.2,"y":0.2}]}""")
            .andExpect { status { isForbidden() }; jsonPath("$.code") { value("ITEM_NOT_OWNED") } }
        put("""{"placements":[{"itemId":$chair,"x":0.1,"y":0.1}]}""").andExpect { status { isForbidden() }; jsonPath("$.code") { value("ITEM_NOT_OWNED") } }
        put("""{"placements":[{"itemId":$hat,"x":0.1,"y":0.1}]}""").andExpect { status { isNotFound() }; jsonPath("$.code") { value("ITEM_NOT_FOUND") } }
        put("""{"backgroundItemId":$rug}""").andExpect { status { isBadRequest() } }
        put("""{"placements":[{"itemId":$rug,"x":1.5,"y":0.1}]}""").andExpect { status { isBadRequest() } }
        put("""{"placements":[{"itemId":$rug,"x":0.1,"y":0.1,"rotation":360}]}""").andExpect { status { isBadRequest() } }

        // 친구가 보면 주인이 보는 것과 같다. 친구는 고칠 방법이 없다
        val mine = parse(mockMvc.get("/api/v1/users/me/decorations") { header("Authorization", "Bearer $me") }.andReturn().response.contentAsString)
        val seen = parse(mockMvc.get("/api/v1/users/$myId/decorations") { header("Authorization", "Bearer $friend") }.andExpect { status { isOk() } }.andReturn().response.contentAsString)
        assertEquals(mine, seen)
        assertEquals(1, mine.get("placements").size())
        val wrongTarget = mockMvc.put("/api/v1/users/$myId/decorations") { header("Authorization", "Bearer $friend"); contentType = json; content = """{"placements":[]}""" }.andReturn().response.status
        assertEquals(true, wrongTarget == 404 || wrongTarget == 405, "status $wrongTarget")
        assertEquals(1, parse(mockMvc.get("/api/v1/users/me/decorations") { header("Authorization", "Bearer $me") }.andReturn().response.contentAsString).get("placements").size())
        // 친구의 저장은 친구 방에만 들어간다
        put("""{"backgroundItemId":$floor}""", friend).andExpect { status { isOk() }; jsonPath("$.placements.length()") { value(0) } }
        assertEquals(1, parse(mockMvc.get("/api/v1/users/me/decorations") { header("Authorization", "Bearer $me") }.andReturn().response.contentAsString).get("placements").size())

        // 보내지 않은 항목은 그대로 둔다
        put("""{}""").andExpect { status { isOk() }; jsonPath("$.background.itemId") { value(floor) }; jsonPath("$.placements.length()") { value(1) } }
        put("""{"placements":[]}""").andExpect { status { isOk() }; jsonPath("$.background.itemId") { value(floor) }; jsonPath("$.placements.length()") { value(0) } }
        put("""{"backgroundItemId":null,"placements":[{"itemId":$rug,"x":0.25,"y":0.25}]}""")
            .andExpect { status { isOk() }; jsonPath("$.background") { value(null) }; jsonPath("$.placements.length()") { value(1) } }

        // 놓을 수 있는 것: 내가 가진 가구와 배경만, 종류마다 하나
        val available = parse(mockMvc.get("/api/v1/users/me/decorations/available") { header("Authorization", "Bearer $me") }.andExpect { status { isOk() } }.andReturn().response.contentAsString)
        assertEquals(setOf(floor, rug), available.toList().map { it.get("item").get("itemId").asLong() }.toSet())
        available.toList().forEach { assertEquals(1, it.get("ownerCount").asInt()); assertEquals(myId, it.get("owners")[0].get("userId").asLong()) }
        assertEquals(1, available.toList().first { it.get("item").get("itemId").asLong() == rug }.get("placedCount").asInt())
        assertEquals(0, available.toList().first { it.get("item").get("itemId").asLong() == floor }.get("placedCount").asInt())

        // 그룹 방과 따로다: 내 방에 놓은 러그를 그룹 방에도 놓을 수 있고 서로 지우지 않는다
        val groupRoom = room(me)
        mockMvc.put("/api/v1/rooms/$groupRoom/decorations") { header("Authorization", "Bearer $me"); contentType = json; content = """{"placements":[{"itemId":$rug,"x":0.75,"y":0.75}]}""" }
            .andExpect { status { isOk() }; jsonPath("$.placements.length()") { value(1) } }
        mockMvc.get("/api/v1/users/me/decorations") { header("Authorization", "Bearer $me") }
            .andExpect { status { isOk() }; jsonPath("$.placements.length()") { value(1) }; jsonPath("$.placements[0].x") { value(0.25) } }
        put("""{"placements":[]}""").andExpect { status { isOk() } }
        mockMvc.get("/api/v1/rooms/$groupRoom/decorations") { header("Authorization", "Bearer $me") }
            .andExpect { status { isOk() }; jsonPath("$.placements.length()") { value(1) } }

        // 없는 사용자, 숫자가 아닌 번호, 로그인 없음
        mockMvc.get("/api/v1/users/999999999/decorations") { header("Authorization", "Bearer $me") }
            .andExpect { status { isNotFound() }; jsonPath("$.code") { value("USER_NOT_FOUND") } }
        mockMvc.get("/api/v1/users/abc/decorations") { header("Authorization", "Bearer $me") }.andExpect { status { isBadRequest() } }
        mockMvc.get("/api/v1/users/me/decorations").andExpect { status { isUnauthorized() } }
        mockMvc.get("/api/v1/users/$myId/decorations").andExpect { status { isUnauthorized() } }
    }

    @Test
    fun `개인 방 사진은 프로필에 나오고 그룹 방 사진과 섞어 쓸 수 없으며 탈퇴하면 방과 사진이 지워진다`() {
        val me = user("pic"); val other = user("pico")
        val myId = parse(mockMvc.get("/api/v1/users/me") { header("Authorization", "Bearer $me") }.andReturn().response.contentAsString).get("userId").asLong()
        val floor = itemId("기본 방")
        fun put(body: String, token: String = me) = mockMvc.put("/api/v1/users/me/decorations") { header("Authorization", "Bearer $token"); contentType = json; content = body }
        fun profileThumb(): JsonNode = parse(mockMvc.get("/api/v1/users/$myId") { header("Authorization", "Bearer $other") }.andReturn().response.contentAsString).get("roomThumbnailUrl")

        assertEquals(defaultThumb, profileThumb().asString()) // 사진이 없으면 기본 빈 방
        val first = uploadImage(me, "ROOM_THUMBNAIL")
        val firstUrl = first.get("url").asString(); val firstThumb = first.get("thumbnailUrl").asString()
        put("""{"backgroundItemId":$floor,"thumbnailUrl":"$firstThumb"}""").andExpect { status { isOk() }; jsonPath("$.thumbnailUrl") { value(firstThumb) } }
        assertEquals(firstThumb, profileThumb().asString())
        mockMvc.get("/api/v1/users/$myId/decorations") { header("Authorization", "Bearer $other") }
            .andExpect { status { isOk() }; jsonPath("$.thumbnailUrl") { value(firstThumb) } }

        // 보내지 않으면 유지, 같은 주소를 다시 보내도 파일은 남는다
        put("""{}""").andExpect { status { isOk() }; jsonPath("$.thumbnailUrl") { value(firstThumb) } }
        put("""{"thumbnailUrl":"$firstThumb"}""").andExpect { status { isOk() } }
        assertEquals(200, served(firstUrl)); assertEquals(200, served(firstThumb))

        // 다른 방이 쓰는 사진은 양쪽 모두 거절한다: 내 방 사진을 그룹 방에, 그룹 방·남의 방 사진을 내 방에
        val otherRoom = room(other)
        val groupUrl = uploadImage(other, "ROOM_THUMBNAIL").get("url").asString()
        mockMvc.put("/api/v1/rooms/$otherRoom/decorations") { header("Authorization", "Bearer $other"); contentType = json; content = """{"thumbnailUrl":"$groupUrl"}""" }
            .andExpect { status { isOk() } }
        val othersOwn = uploadImage(other, "ROOM_THUMBNAIL").get("url").asString()
        put("""{"thumbnailUrl":"$othersOwn"}""", other).andExpect { status { isOk() } }
        mockMvc.put("/api/v1/rooms/$otherRoom/decorations") { header("Authorization", "Bearer $other"); contentType = json; content = """{"thumbnailUrl":"$firstThumb"}""" }
            .andExpect { status { isBadRequest() }; jsonPath("$.code") { value("VALIDATION_ERROR") } }
        val proof = uploadImage(me, "PROOF").get("url").asString()
        listOf(groupUrl, othersOwn, proof, "https://evil.example.com/a.png").forEach { bad ->
            put("""{"thumbnailUrl":"$bad"}""").andExpect { status { isBadRequest() }; jsonPath("$.code") { value("VALIDATION_ERROR") } }
        }
        assertEquals(firstThumb, profileThumb().asString())
        listOf(firstUrl, firstThumb, groupUrl, othersOwn, proof).forEach { assertEquals(200, served(it), it) }

        // 새 사진으로 바꾸면 옛 원본과 썸네일이 지워진다
        val second = uploadImage(me, "ROOM_THUMBNAIL")
        val secondUrl = second.get("url").asString(); val secondThumb = second.get("thumbnailUrl").asString()
        put("""{"thumbnailUrl":"$secondUrl"}""").andExpect { status { isOk() }; jsonPath("$.thumbnailUrl") { value(secondUrl) } }
        assertEquals(404, served(firstUrl)); assertEquals(404, served(firstThumb))
        assertEquals(200, served(secondUrl)); assertEquals(200, served(secondThumb))

        // 탈퇴하면 방과 사진이 지워지고, 그 사람의 방은 더 이상 조회되지 않는다. 다른 사람의 방은 그대로다
        mockMvc.delete("/api/v1/users/me") { header("Authorization", "Bearer $me"); contentType = json; content = """{"password":"P@ssw0rd!"}""" }
            .andExpect { status { isNoContent() } }
        assertEquals(404, served(secondUrl)); assertEquals(404, served(secondThumb))
        mockMvc.get("/api/v1/users/$myId/decorations") { header("Authorization", "Bearer $other") }
            .andExpect { status { isNotFound() }; jsonPath("$.code") { value("USER_NOT_FOUND") } }
        mockMvc.get("/api/v1/users/me/decorations") { header("Authorization", "Bearer $other") }
            .andExpect { status { isOk() }; jsonPath("$.thumbnailUrl") { value(othersOwn) } }
        assertEquals(200, served(othersOwn)); assertEquals(200, served(groupUrl))
    }

    @Test
    fun `같은 사람이 처음 저장을 동시에 여러 번 보내도 방은 하나고 배치가 겹쳐 쌓이지 않는다`() {
        val me = user("race")
        val floor = itemId("기본 방"); val rug = itemId("테스트 러그")
        buy(me, "테스트 러그")
        val pool = java.util.concurrent.Executors.newFixedThreadPool(6)
        val start = java.util.concurrent.CountDownLatch(1)
        val statuses = (1..6).map { n ->
            pool.submit<Int> {
                start.await()
                mockMvc.put("/api/v1/users/me/decorations") {
                    header("Authorization", "Bearer $me"); contentType = json
                    content = """{"backgroundItemId":$floor,"placements":[{"itemId":$rug,"x":0.${n}5,"y":0.5}]}"""
                }.andReturn().response.status
            }
        }
        start.countDown()
        val results = statuses.map { it.get(30, java.util.concurrent.TimeUnit.SECONDS) }
        pool.shutdown()
        assertEquals(List(6) { 200 }, results)
        mockMvc.get("/api/v1/users/me/decorations") { header("Authorization", "Bearer $me") }
            .andExpect { status { isOk() }; jsonPath("$.placements.length()") { value(1) }; jsonPath("$.background.itemId") { value(floor) } }
    }

    @Test
    fun `사진이 없는 방은 기본 빈 방 그림을 주고 그 그림은 어떤 경우에도 지워지지 않는다`() {
        val owner = user("dflt"); val viewer = user("dflv")
        val ownerId = parse(mockMvc.get("/api/v1/users/me") { header("Authorization", "Bearer $owner") }.andReturn().response.contentAsString).get("userId").asLong()
        val roomId = room(owner)
        fun putRoom(body: String) = mockMvc.put("/api/v1/rooms/$roomId/decorations") { header("Authorization", "Bearer $owner"); contentType = json; content = body }
        fun putMine(body: String) = mockMvc.put("/api/v1/users/me/decorations") { header("Authorization", "Bearer $owner"); contentType = json; content = body }

        // 그림 파일이 실제로 받아지고, 로그인 없이도 열린다
        val file = mockMvc.get("/files/rooms/default/room_empty_v1.png").andExpect { status { isOk() } }.andReturn().response
        assertEquals(true, file.contentAsByteArray.size > 10_000)

        // 방금 만든 방: 목록·내 방 목록·상세·꾸미기 조회 모두 기본 그림
        val listed = parse(mockMvc.get("/api/v1/rooms") { header("Authorization", "Bearer $viewer"); param("size", "100") }.andReturn().response.contentAsString)
            .get("content").toList().first { it.get("roomId").asLong() == roomId }
        assertEquals(defaultThumb, listed.get("thumbnailUrl").asString())
        mockMvc.get("/api/v1/rooms/mine") { header("Authorization", "Bearer $owner") }.andExpect { status { isOk() }; jsonPath("$[0].thumbnailUrl") { value(defaultThumb) } }
        mockMvc.get("/api/v1/rooms/$roomId") { header("Authorization", "Bearer $viewer") }.andExpect { status { isOk() }; jsonPath("$.thumbnailUrl") { value(defaultThumb) } }
        mockMvc.get("/api/v1/rooms/$roomId/decorations") { header("Authorization", "Bearer $viewer") }.andExpect { status { isOk() }; jsonPath("$.thumbnailUrl") { value(defaultThumb) } }
        // 개인 방과 공개 프로필도 같다
        mockMvc.get("/api/v1/users/$ownerId/decorations") { header("Authorization", "Bearer $viewer") }.andExpect { status { isOk() }; jsonPath("$.thumbnailUrl") { value(defaultThumb) } }
        mockMvc.get("/api/v1/users/$ownerId") { header("Authorization", "Bearer $viewer") }.andExpect { status { isOk() }; jsonPath("$.roomThumbnailUrl") { value(defaultThumb) } }

        // 앱이 받은 기본 주소를 그대로 되돌려 보내도 오류가 아니고, 두 방이 동시에 그래도 서로 막지 않는다
        putRoom("""{"thumbnailUrl":"$defaultThumb"}""").andExpect { status { isOk() }; jsonPath("$.thumbnailUrl") { value(defaultThumb) } }
        putMine("""{"thumbnailUrl":"$defaultThumb"}""").andExpect { status { isOk() }; jsonPath("$.thumbnailUrl") { value(defaultThumb) } }
        val otherRoom = room(viewer)
        mockMvc.put("/api/v1/rooms/$otherRoom/decorations") { header("Authorization", "Bearer $viewer"); contentType = json; content = """{"thumbnailUrl":"$defaultThumb"}""" }
            .andExpect { status { isOk() } }

        // 실제 사진을 올렸다가 지우고, 다시 기본 주소를 보내고, 방을 삭제해도 기본 그림 파일은 남는다
        val real = uploadImage(owner, "ROOM_THUMBNAIL").get("url").asString()
        putRoom("""{"thumbnailUrl":"$real"}""").andExpect { status { isOk() }; jsonPath("$.thumbnailUrl") { value(real) } }
        assertEquals(200, served(defaultThumb))
        putRoom("""{"thumbnailUrl":"$defaultThumb"}""").andExpect { status { isOk() }; jsonPath("$.thumbnailUrl") { value(defaultThumb) } }
        assertEquals(404, served(real)) // 기본 주소로 바꾸면 그 방의 옛 사진은 지워진다
        assertEquals(200, served(defaultThumb))
        putMine("""{"thumbnailUrl":null}""").andExpect { status { isOk() } }
        mockMvc.delete("/api/v1/rooms/$roomId") { header("Authorization", "Bearer $owner") }.andExpect { status { isNoContent() } }
        mockMvc.delete("/api/v1/rooms/$otherRoom") { header("Authorization", "Bearer $viewer") }.andExpect { status { isNoContent() } }
        assertEquals(200, served(defaultThumb))
    }

    private fun uploadImage(token: String, purpose: String): JsonNode {
        val png = ByteArrayOutputStream().also { ImageIO.write(BufferedImage(640, 480, BufferedImage.TYPE_INT_ARGB), "png", it) }.toByteArray()
        return parse(
            mockMvc.multipart(HttpMethod.POST, "/api/v1/uploads") {
                file(MockMultipartFile("file", "room.png", "image/png", png))
                param("purpose", purpose)
                header("Authorization", "Bearer $token")
            }.andExpect { status { isCreated() } }.andReturn().response.contentAsString,
        )
    }

    /** 사진이 없는 방에 서버가 대신 주는 기본 빈 방 그림 */
    private val defaultThumb = "http://localhost:8080/files/rooms/default/room_empty_v1.png"

    private fun served(url: String) = mockMvc.get(url.substringAfter("http://localhost:8080")).andReturn().response.status

    @Test
    fun `꾸미기 저장에 방 사진을 함께 보내면 목록에 나오고 바꾸면 옛 파일이 지워진다`() {
        val owner = user("thumb")
        val roomId = room(owner)
        fun put(body: String) = mockMvc.put("/api/v1/rooms/$roomId/decorations") { header("Authorization", "Bearer $owner"); contentType = json; content = body }
        fun listed(): JsonNode = parse(mockMvc.get("/api/v1/rooms/mine") { header("Authorization", "Bearer $owner") }.andReturn().response.contentAsString)
            .first { it.get("roomId").asLong() == roomId }

        val first = uploadImage(owner, "ROOM_THUMBNAIL")
        val firstUrl = first.get("url").asString(); val firstThumb = first.get("thumbnailUrl").asString()
        assertEquals(true, firstUrl.contains("/files/rooms/"))
        put("""{"thumbnailUrl":"$firstUrl"}""").andExpect { status { isOk() }; jsonPath("$.thumbnailUrl") { value(firstUrl) } }
        assertEquals(firstUrl, listed().get("thumbnailUrl").asString())
        mockMvc.get("/api/v1/rooms/$roomId") { header("Authorization", "Bearer $owner") }
            .andExpect { status { isOk() }; jsonPath("$.thumbnailUrl") { value(firstUrl) } }

        // 보내지 않으면 그대로, 같은 주소를 다시 보내도 파일은 남는다
        put("""{}""").andExpect { status { isOk() }; jsonPath("$.thumbnailUrl") { value(firstUrl) } }
        put("""{"thumbnailUrl":"$firstUrl"}""").andExpect { status { isOk() } }
        assertEquals(200, served(firstUrl)); assertEquals(200, served(firstThumb))

        // 새 사진으로 바꾸면 옛 원본과 옛 썸네일이 함께 지워진다. 서버가 만든 썸네일 주소를 보내도 된다.
        val second = uploadImage(owner, "ROOM_THUMBNAIL")
        val secondUrl = second.get("url").asString(); val secondThumb = second.get("thumbnailUrl").asString()
        put("""{"thumbnailUrl":"$secondThumb"}""").andExpect { status { isOk() }; jsonPath("$.thumbnailUrl") { value(secondThumb) } }
        assertEquals(404, served(firstUrl)); assertEquals(404, served(firstThumb))
        assertEquals(200, served(secondUrl)); assertEquals(200, served(secondThumb))

        // 받지 않는 주소: 외부 주소, 인증 사진 폴더, 다른 룸이 쓰는 사진. 거절되면 기존 사진과 파일은 그대로다.
        val proof = uploadImage(owner, "PROOF").get("url").asString()
        val other = user("thumbo"); val otherRoom = room(other)
        val otherUrl = uploadImage(other, "ROOM_THUMBNAIL").get("url").asString()
        mockMvc.put("/api/v1/rooms/$otherRoom/decorations") { header("Authorization", "Bearer $other"); contentType = json; content = """{"thumbnailUrl":"$otherUrl"}""" }
            .andExpect { status { isOk() } }
        listOf("https://evil.example.com/a.png", proof, otherUrl, "http://localhost:8080/files/rooms/../proofs/x.png").forEach { bad ->
            put("""{"thumbnailUrl":"$bad"}""").andExpect { status { isBadRequest() }; jsonPath("$.code") { value("VALIDATION_ERROR") } }
        }
        assertEquals(secondThumb, listed().get("thumbnailUrl").asString())
        assertEquals(200, served(secondThumb)); assertEquals(200, served(otherUrl)); assertEquals(200, served(proof))

        // null 이면 사진을 없애고 파일도 지운다
        put("""{"thumbnailUrl":null}""").andExpect { status { isOk() }; jsonPath("$.thumbnailUrl") { value(defaultThumb) } }
        assertEquals(defaultThumb, listed().get("thumbnailUrl").asString())
        assertEquals(404, served(secondUrl)); assertEquals(404, served(secondThumb))

        // 룸을 삭제하면 그 룸의 사진도 지워진다
        mockMvc.delete("/api/v1/rooms/$otherRoom") { header("Authorization", "Bearer $other") }.andExpect { status { isNoContent() } }
        assertEquals(404, served(otherUrl))
    }
}
