package com.dq.backend.domain.reward

import com.dq.backend.domain.mission.entity.MissionTemplate
import com.dq.backend.domain.mission.repository.MissionTemplateRepository
import com.dq.backend.domain.reward.entity.Item
import com.dq.backend.domain.reward.entity.ItemCategory
import com.dq.backend.domain.reward.entity.ItemType
import com.dq.backend.domain.reward.repository.ItemRepository
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.get
import org.springframework.test.web.servlet.patch
import org.springframework.test.web.servlet.post
import tools.jackson.databind.JsonNode
import tools.jackson.databind.ObjectMapper
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@SpringBootTest
@AutoConfigureMockMvc
class ShopFlowTest {

    @Autowired lateinit var mockMvc: MockMvc
    @Autowired lateinit var objectMapper: ObjectMapper
    @Autowired lateinit var templateRepository: MissionTemplateRepository
    @Autowired lateinit var itemRepository: ItemRepository

    companion object { private val seq = AtomicInteger() }

    /** H2 에는 Flyway 시드가 없으므로 기본 아이템과 상점 아이템을 직접 넣는다 */
    @BeforeTest
    fun seed() {
        if (templateRepository.count() == 0L) templateRepository.save(MissionTemplate(content = "하늘 사진 찍기"))
        if (itemRepository.findAll().none { it.name == "기본 머리" }) { // 다른 테스트 클래스가 먼저 아이템을 넣었을 수 있음
            itemRepository.saveAll(
                listOf(
                    Item("기본 머리", ItemType.AVATAR, ItemCategory.HAIR, 0, isDefault = true),
                    Item("기본 티셔츠", ItemType.AVATAR, ItemCategory.TOP, 0, isDefault = true),
                    Item("호박 모자", ItemType.AVATAR, ItemCategory.HAT, 30),
                    Item("후드 티", ItemType.AVATAR, ItemCategory.TOP, 200),
                    Item("나무 책상", ItemType.FURNITURE, ItemCategory.DESK, 300),
                ),
            )
        }
    }

    private val json = MediaType.APPLICATION_JSON

    private fun user(prefix: String): String {
        val n = seq.incrementAndGet()
        val email = "$prefix$n@shop.test"
        mockMvc.post("/api/v1/auth/signup") { contentType = json; content = """{"email":"$email","password":"P@ssw0rd!","nickname":"s$prefix$n"}""" }
            .andExpect { status { isCreated() } }
        return parse(mockMvc.post("/api/v1/auth/login") { contentType = json; content = """{"email":"$email","password":"P@ssw0rd!"}""" }
            .andReturn().response.contentAsString).get("accessToken").asString()
    }

    private fun parse(body: String): JsonNode = objectMapper.readTree(body)
    private fun me(token: String): JsonNode = parse(mockMvc.get("/api/v1/users/me") { header("Authorization", "Bearer $token") }.andReturn().response.contentAsString)
    private fun itemId(name: String): Long = itemRepository.findAll().first { it.name == name }.id

    /** 혼자인 룸의 오늘 APP 미션을 인증해 코인(템플릿 50)을 얻는다 */
    private fun earnCoins(token: String) {
        val roomId = parse(mockMvc.post("/api/v1/rooms") { header("Authorization", "Bearer $token"); contentType = json; content = """{"name":"Earn","isPublic":true}""" }
            .andReturn().response.contentAsString).get("roomId").asLong()
        val today = parse(mockMvc.get("/api/v1/rooms/$roomId/missions/today") { header("Authorization", "Bearer $token") }.andReturn().response.contentAsString).get("missionId").asLong()
        mockMvc.post("/api/v1/missions/$today/proofs") { header("Authorization", "Bearer $token"); contentType = json; content = """{"mediaType":"TEXT","text":"done"}""" }
            .andExpect { status { isCreated() }; jsonPath("$.status") { value("APPROVED") } }
    }

    @Test
    fun `가입하면 기본 아이템이 지급되고 착용된다`() {
        val t = user("def")
        val me = me(t)
        assertEquals(itemId("기본 머리"), me.get("avatar").get("hair").asLong())
        assertEquals(itemId("기본 티셔츠"), me.get("avatar").get("top").asLong())
        assertTrue(me.get("avatar").get("hat").isNull)
        assertEquals(0, me.get("streak").get("current").asInt())
        val items = parse(mockMvc.get("/api/v1/users/me/items") { header("Authorization", "Bearer $t") }.andExpect { status { isOk() } }.andReturn().response.contentAsString)
        assertEquals(2, items.size())
        items.forEach { assertEquals("DEFAULT", it.get("acquiredBy").asString()); assertEquals(true, it.get("equipped").asBoolean()) }
    }

    @Test
    fun `상점 목록은 가격순이고 보유 여부가 표시되며 필터가 동작한다`() {
        val t = user("list")
        val all = parse(mockMvc.get("/api/v1/shop/items") { header("Authorization", "Bearer $t") }.andExpect { status { isOk() } }.andReturn().response.contentAsString).get("content")
        val prices: List<Int> = all.asSequence().map { it.get("price").asInt() }.toList()
        assertEquals(prices.sorted(), prices)
        assertEquals(true, all.first { it.get("name").asString() == "기본 머리" }.get("owned").asBoolean())
        assertEquals(false, all.first { it.get("name").asString() == "호박 모자" }.get("owned").asBoolean())
        val furniture = parse(mockMvc.get("/api/v1/shop/items") { header("Authorization", "Bearer $t"); param("type", "FURNITURE") }.andReturn().response.contentAsString).get("content")
        assertTrue(furniture.size() >= 1)
        furniture.forEach { assertEquals("FURNITURE", it.get("type").asString()) }
        val hats = parse(mockMvc.get("/api/v1/shop/items") { header("Authorization", "Bearer $t"); param("category", "HAT") }.andReturn().response.contentAsString).get("content")
        assertTrue(hats.size() >= 1)
        hats.forEach { assertEquals("HAT", it.get("category").asString()) }
        mockMvc.get("/api/v1/shop/items/${itemId("후드 티")}") { header("Authorization", "Bearer $t") }
            .andExpect { status { isOk() }; jsonPath("$.name") { value("후드 티") }; jsonPath("$.owned") { value(false) } }
    }

    @Test
    fun `코인으로 아이템을 사고 착용하며 중복 구매와 미보유 착용은 거부된다`() {
        val t = user("buy")
        val hat = itemId("호박 모자"); val hoodie = itemId("후드 티")
        // 코인 0 → 부족
        mockMvc.post("/api/v1/shop/items/$hat/purchase") { header("Authorization", "Bearer $t") }
            .andExpect { status { isConflict() }; jsonPath("$.code") { value("INSUFFICIENT_COINS") } }
        earnCoins(t) // +50, streak 1
        val me1 = me(t)
        assertEquals(50, me1.get("coins").asInt())
        assertEquals(1, me1.get("streak").get("current").asInt())
        assertEquals(1, me1.get("streak").get("longest").asInt())

        mockMvc.post("/api/v1/shop/items/$hat/purchase") { header("Authorization", "Bearer $t") }
            .andExpect { status { isOk() }; jsonPath("$.remainingCoins") { value(20) } }
        mockMvc.post("/api/v1/shop/items/$hat/purchase") { header("Authorization", "Bearer $t") }
            .andExpect { status { isConflict() }; jsonPath("$.code") { value("ITEM_ALREADY_OWNED") } }
        mockMvc.post("/api/v1/shop/items/$hoodie/purchase") { header("Authorization", "Bearer $t") }
            .andExpect { status { isConflict() }; jsonPath("$.code") { value("INSUFFICIENT_COINS") } }

        // 미보유 착용 403, 카테고리 불일치 400, 보유 착용 OK, 해제 OK
        mockMvc.patch("/api/v1/users/me") { header("Authorization", "Bearer $t"); contentType = json; content = """{"avatar":{"top":$hoodie}}""" }
            .andExpect { status { isForbidden() }; jsonPath("$.code") { value("ITEM_NOT_OWNED") } }
        mockMvc.patch("/api/v1/users/me") { header("Authorization", "Bearer $t"); contentType = json; content = """{"avatar":{"top":$hat}}""" }
            .andExpect { status { isBadRequest() } }
        mockMvc.patch("/api/v1/users/me") { header("Authorization", "Bearer $t"); contentType = json; content = """{"avatar":{"hat":$hat}}""" }
            .andExpect { status { isOk() }; jsonPath("$.avatar.hat") { value(hat) }; jsonPath("$.avatar.hair") { exists() } }
        mockMvc.patch("/api/v1/users/me") { header("Authorization", "Bearer $t"); contentType = json; content = """{"avatar":{"hat":null}}""" }
            .andExpect { status { isOk() }; jsonPath("$.avatar.hat") { value(null) } }

        // 코인 내역: 구매(-30), 보상(+50) 최신순
        val tx = parse(mockMvc.get("/api/v1/users/me/coins/transactions") { header("Authorization", "Bearer $t") }.andExpect { status { isOk() } }.andReturn().response.contentAsString)
        assertEquals(2, tx.get("totalElements").asInt())
        assertEquals("PURCHASE", tx.get("content")[0].get("reason").asString())
        assertEquals(-30, tx.get("content")[0].get("amount").asInt())
        assertEquals(20, tx.get("content")[0].get("balanceAfter").asInt())
        assertEquals("MISSION_REWARD", tx.get("content")[1].get("reason").asString())

        // 내 아이템에 모자가 SHOP 으로 추가됨
        val items = parse(mockMvc.get("/api/v1/users/me/items") { header("Authorization", "Bearer $t"); param("category", "HAT") }.andReturn().response.contentAsString)
        assertEquals(1, items.size())
        assertEquals("SHOP", items[0].get("acquiredBy").asString())
        assertNotNull(items[0].get("acquiredAt"))
    }

    @Test
    fun `하루에 여러 번 승인돼도 streak 는 한 번만 오른다`() {
        val t = user("stk")
        earnCoins(t)
        earnCoins(t) // 다른 룸의 오늘 미션
        val me = me(t)
        assertEquals(100, me.get("coins").asInt())
        assertEquals(1, me.get("streak").get("current").asInt())
    }
}
