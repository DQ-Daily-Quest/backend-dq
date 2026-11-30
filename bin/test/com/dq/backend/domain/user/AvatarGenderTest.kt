package com.dq.backend.domain.user

import com.dq.backend.domain.mission.entity.MissionTemplate
import com.dq.backend.domain.mission.repository.MissionTemplateRepository
import com.dq.backend.domain.reward.entity.Item
import com.dq.backend.domain.reward.entity.ItemCategory
import com.dq.backend.domain.reward.entity.ItemType
import com.dq.backend.domain.reward.repository.ItemRepository
import com.dq.backend.domain.user.entity.Gender
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.http.MediaType
import org.springframework.test.web.servlet.MockMvc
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
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 아바타 성별(체형): 가입 시 지정, 1회 확정, 체형별 기본 지급, 상점·구매·착용 제한 (api.md 3.7, 7장) */
@SpringBootTest
@AutoConfigureMockMvc
class AvatarGenderTest {

    @Autowired lateinit var mockMvc: MockMvc
    @Autowired lateinit var objectMapper: ObjectMapper
    @Autowired lateinit var itemRepository: ItemRepository
    @Autowired lateinit var templateRepository: MissionTemplateRepository

    companion object { private val seq = AtomicInteger() }
    private val json = MediaType.APPLICATION_JSON

    @BeforeTest
    fun seed() {
        if (templateRepository.count() == 0L) templateRepository.save(MissionTemplate(content = "하늘 사진 찍기"))
        if (itemRepository.findAll().none { it.code == "T_M_SKIN_A" }) {
            fun avatar(code: String, c: ItemCategory, g: Gender, price: Int = 0, default: Boolean = price == 0) =
                Item(code, ItemType.AVATAR, c, price, isDefault = default, code = code, gender = g)
            itemRepository.saveAll(
                listOf(
                    // 저장 순서 = 기본 착용 우선순위
                    avatar("T_M_SKIN_A", ItemCategory.SKIN, Gender.MALE), avatar("T_M_SKIN_B", ItemCategory.SKIN, Gender.MALE),
                    avatar("T_M_HAIR", ItemCategory.HAIR, Gender.MALE), avatar("T_M_HAT", ItemCategory.HAT, Gender.MALE),
                    avatar("T_M_TOP_PAID", ItemCategory.TOP, Gender.MALE, price = 50),
                    avatar("T_F_SKIN_A", ItemCategory.SKIN, Gender.FEMALE), avatar("T_F_HAIR", ItemCategory.HAIR, Gender.FEMALE),
                    avatar("T_F_TOP_PAID", ItemCategory.TOP, Gender.FEMALE, price = 50),
                ),
            )
        }
    }

    private fun parse(b: String): JsonNode = objectMapper.readTree(b)
    private fun id(code: String): Long = itemRepository.findAll().first { it.code == code }.id

    private fun signup(gender: String?): String {
        val n = seq.incrementAndGet(); val email = "g$n@gender.test"
        val g = gender?.let { ""","gender":"$it"""" } ?: ""
        mockMvc.post("/api/v1/auth/signup") { contentType = json; content = """{"email":"$email","password":"P@ssw0rd!","nickname":"gd$n"$g}""" }
            .andExpect { status { isCreated() }; jsonPath("$.gender") { value(gender) } }
        val login = parse(mockMvc.post("/api/v1/auth/login") { contentType = json; content = """{"email":"$email","password":"P@ssw0rd!"}""" }.andReturn().response.contentAsString)
        if (gender == null) assertTrue(login.get("user").get("gender").isNull) else assertEquals(gender, login.get("user").get("gender").asString())
        return login.get("accessToken").asString()
    }

    private fun me(t: String): JsonNode = parse(mockMvc.get("/api/v1/users/me") { header("Authorization", "Bearer $t") }.andReturn().response.contentAsString)
    private fun myCodes(t: String): Set<String> =
        parse(mockMvc.get("/api/v1/users/me/items") { header("Authorization", "Bearer $t") }.andReturn().response.contentAsString)
            .mapNotNull { it.get("code")?.takeIf { c -> !c.isNull }?.asString() }.filter { it.startsWith("T_") }.toSet() // 다른 테스트의 공용 기본 아이템 제외

    private fun earnCoins(token: String) {
        val roomId = parse(mockMvc.post("/api/v1/rooms") { header("Authorization", "Bearer $token"); contentType = json; content = """{"name":"Earn","isPublic":true}""" }
            .andReturn().response.contentAsString).get("roomId").asLong()
        val today = parse(mockMvc.get("/api/v1/rooms/$roomId/missions/today") { header("Authorization", "Bearer $token") }.andReturn().response.contentAsString).get("missionId").asLong()
        mockMvc.post("/api/v1/missions/$today/proofs") { header("Authorization", "Bearer $token"); contentType = json; content = """{"mediaType":"TEXT","text":"done"}""" }
            .andExpect { status { isCreated() } }
    }

    @Test
    fun `성별을 넣어 가입하면 그 체형의 기본 한 벌이 지급되고 모자는 지급만 된다`() {
        val t = signup("MALE")
        val me = me(t)
        assertEquals("MALE", me.get("gender").asString())
        assertEquals(id("T_M_SKIN_A"), me.get("avatar").get("skin").asLong()) // 피부가 여럿이면 첫 번째를 착용
        // (머리 슬롯은 다른 테스트 클래스가 넣은 공용 기본 머리가 먼저 찰 수 있어 보유 여부로만 확인한다)
        assertTrue(me.get("avatar").get("hat").isNull)
        val codes = myCodes(t)
        assertTrue(codes.containsAll(setOf("T_M_SKIN_A", "T_M_SKIN_B", "T_M_HAIR", "T_M_HAT")))
        assertFalse(codes.any { it.startsWith("T_F_") })
    }

    @Test
    fun `성별 없이 가입하면 한 번만 정할 수 있고 정하는 순간 기본 한 벌을 받는다`() {
        val t = signup(null)
        assertTrue(me(t).get("gender").isNull)
        assertTrue(myCodes(t).isEmpty())

        mockMvc.put("/api/v1/users/me/gender") { header("Authorization", "Bearer $t"); contentType = json; content = """{"gender":"ROBOT"}""" }
            .andExpect { status { isBadRequest() } }
        mockMvc.put("/api/v1/users/me/gender") { header("Authorization", "Bearer $t"); contentType = json; content = """{}""" }
            .andExpect { status { isBadRequest() } }
        mockMvc.put("/api/v1/users/me/gender") { header("Authorization", "Bearer $t"); contentType = json; content = """{"gender":"FEMALE"}""" }
            .andExpect {
                status { isOk() }
                jsonPath("$.gender") { value("FEMALE") }
                jsonPath("$.avatar.skin") { value(id("T_F_SKIN_A")) }
            }
        assertEquals(setOf("T_F_SKIN_A", "T_F_HAIR"), myCodes(t))

        // 변경 불가 (같은 값이어도)
        listOf("MALE", "FEMALE").forEach { g ->
            mockMvc.put("/api/v1/users/me/gender") { header("Authorization", "Bearer $t"); contentType = json; content = """{"gender":"$g"}""" }
                .andExpect { status { isConflict() }; jsonPath("$.code") { value("GENDER_ALREADY_SET") } }
        }
        assertEquals("FEMALE", me(t).get("gender").asString())
    }

    @Test
    fun `잘못된 성별 값으로는 가입할 수 없다`() {
        mockMvc.post("/api/v1/auth/signup") { contentType = json; content = """{"email":"bad@gender.test","password":"P@ssw0rd!","nickname":"gdbad","gender":"X"}""" }
            .andExpect { status { isBadRequest() } }
    }

    @Test
    fun `상점은 내 체형 아이템만 보여주고 다른 체형은 구매와 착용이 막힌다`() {
        val male = signup("MALE"); val female = signup("FEMALE"); val none = signup(null)
        fun shopCodes(t: String) = parse(mockMvc.get("/api/v1/shop/items") { header("Authorization", "Bearer $t"); param("size", "100") }.andReturn().response.contentAsString)
            .get("content").mapNotNull { it.get("code")?.takeIf { c -> !c.isNull }?.asString() }.filter { it.startsWith("T_") }.toSet()
        assertTrue(shopCodes(male).all { it.startsWith("T_M_") } && "T_M_TOP_PAID" in shopCodes(male))
        assertTrue(shopCodes(female).all { it.startsWith("T_F_") } && "T_F_TOP_PAID" in shopCodes(female))
        assertTrue(shopCodes(none).isEmpty())

        earnCoins(male); earnCoins(none)
        mockMvc.post("/api/v1/shop/items/${id("T_F_TOP_PAID")}/purchase") { header("Authorization", "Bearer $male") }
            .andExpect { status { isConflict() }; jsonPath("$.code") { value("ITEM_GENDER_MISMATCH") } }
        mockMvc.post("/api/v1/shop/items/${id("T_M_TOP_PAID")}/purchase") { header("Authorization", "Bearer $none") }
            .andExpect { status { isConflict() }; jsonPath("$.code") { value("ITEM_GENDER_MISMATCH") } }
        mockMvc.post("/api/v1/shop/items/${id("T_M_TOP_PAID")}/purchase") { header("Authorization", "Bearer $male") }
            .andExpect { status { isOk() }; jsonPath("$.remainingCoins") { value(0) } }
        mockMvc.patch("/api/v1/users/me") { header("Authorization", "Bearer $male"); contentType = json; content = """{"avatar":{"top":${id("T_M_TOP_PAID")}}}""" }
            .andExpect { status { isOk() }; jsonPath("$.avatar.top") { value(id("T_M_TOP_PAID")) } }
        // 보유하지 않은 다른 체형 아이템 착용
        mockMvc.patch("/api/v1/users/me") { header("Authorization", "Bearer $male"); contentType = json; content = """{"avatar":{"hair":${id("T_F_HAIR")}}}""" }
            .andExpect { status { isForbidden() }; jsonPath("$.code") { value("ITEM_NOT_OWNED") } }
    }

    @Test
    fun `여러 아이템 조회는 체형과 상관없이 돌려주고 공개 프로필에 성별이 나온다`() {
        val male = signup("MALE"); val female = signup("FEMALE")
        val ids = listOf(id("T_F_SKIN_A"), id("T_F_HAIR"), id("T_M_HAIR"))
        val res = parse(mockMvc.get("/api/v1/shop/items/batch") { header("Authorization", "Bearer $male"); param("ids", ids.joinToString(",")) }
            .andExpect { status { isOk() } }.andReturn().response.contentAsString)
        assertEquals(3, res.size())
        assertEquals(setOf("FEMALE", "MALE"), res.toList().map { it.get("gender").asString() }.toSet())
        assertEquals(true, res.first { it.get("code").asString() == "T_M_HAIR" }.get("owned").asBoolean())
        assertEquals(false, res.first { it.get("code").asString() == "T_F_HAIR" }.get("owned").asBoolean())
        mockMvc.get("/api/v1/shop/items/batch") { header("Authorization", "Bearer $male"); param("ids", (1..101).joinToString(",")) }
            .andExpect { status { isBadRequest() } }
        // 중복은 빼고 센다: 멤버 30명의 착용 아이템을 그대로 이어 보내도 된다
        mockMvc.get("/api/v1/shop/items/batch") { header("Authorization", "Bearer $male"); param("ids", List(60) { ids }.flatten().joinToString(",")) }
            .andExpect { status { isOk() }; jsonPath("$.length()") { value(3) } }

        val femaleId = me(female).get("userId").asLong()
        mockMvc.get("/api/v1/users/$femaleId") { header("Authorization", "Bearer $male") }
            .andExpect { status { isOk() }; jsonPath("$.gender") { value("FEMALE") }; jsonPath("$.avatar.skin") { value(id("T_F_SKIN_A")) } }
    }
}
