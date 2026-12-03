package com.dq.backend.global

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
import org.springframework.test.web.servlet.post
import tools.jackson.databind.JsonNode
import tools.jackson.databind.ObjectMapper
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals

/** Accept-Language: en 이면 상품 이름과 오늘의 미션이 영어로, 그 밖에는 한국어로 나온다 (V18). */
@SpringBootTest
@AutoConfigureMockMvc
class EnglishContentTest {

    @Autowired lateinit var mockMvc: MockMvc
    @Autowired lateinit var objectMapper: ObjectMapper
    @Autowired lateinit var templateRepository: MissionTemplateRepository
    @Autowired lateinit var itemRepository: ItemRepository

    private val json = MediaType.APPLICATION_JSON
    private fun parse(body: String): JsonNode = objectMapper.readTree(body)

    private fun token(): String {
        val id = UUID.randomUUID().toString().take(8)
        val email = "en$id@lang.test"
        mockMvc.post("/api/v1/auth/signup") { contentType = json; content = """{"email":"$email","password":"P@ssw0rd!","nickname":"en$id"}""" }
            .andExpect { status { isCreated() } }
        return parse(mockMvc.post("/api/v1/auth/login") { contentType = json; content = """{"email":"$email","password":"P@ssw0rd!"}""" }
            .andReturn().response.contentAsString).get("accessToken").asString()
    }

    private fun shopName(token: String, itemId: Long, lang: String?): String {
        return parse(mockMvc.get("/api/v1/shop/items/$itemId") {
            header("Authorization", "Bearer $token"); lang?.let { header("Accept-Language", it) }
        }.andReturn().response.contentAsString).get("name").asString()
    }

    @Test
    fun `상품 이름은 Accept-Language 에 따라 바뀌고 영어 이름이 없으면 한국어다`() {
        val withEn = itemRepository.save(Item("영어 테스트 의자", ItemType.FURNITURE, ItemCategory.CHAIR, 10, nameEn = "English Test Chair"))
        val noEn = itemRepository.save(Item("번역 없는 의자", ItemType.FURNITURE, ItemCategory.CHAIR, 10))
        val t = token()

        assertEquals("English Test Chair", shopName(t, withEn.id, "en"))
        assertEquals("English Test Chair", shopName(t, withEn.id, "en-US,en;q=0.9"))
        assertEquals("영어 테스트 의자", shopName(t, withEn.id, "ko"))
        assertEquals("영어 테스트 의자", shopName(t, withEn.id, null))
        assertEquals("영어 테스트 의자", shopName(t, withEn.id, "ja"))
        assertEquals("번역 없는 의자", shopName(t, noEn.id, "en"))
    }

    @Test
    fun `오늘의 미션은 영어 요청이면 영어 문구다`() {
        val others = templateRepository.findAll().filter { it.active }
        others.forEach { it.active = false }
        templateRepository.saveAll(others)
        templateRepository.save(MissionTemplate(content = "영어 테스트 미션", contentEn = "English test mission"))
        try {
            val t = token()
            val roomId = parse(mockMvc.post("/api/v1/rooms") { header("Authorization", "Bearer $t"); contentType = json; content = """{"name":"Lang","isPublic":false}""" }
                .andReturn().response.contentAsString).get("roomId").asLong()
            fun today(lang: String?) = parse(mockMvc.get("/api/v1/rooms/$roomId/missions/today") {
                header("Authorization", "Bearer $t"); lang?.let { header("Accept-Language", it) }
            }.andReturn().response.contentAsString).get("content").asString()

            assertEquals("English test mission", today("en"))
            assertEquals("영어 테스트 미션", today(null))
        } finally {
            others.forEach { it.active = true }
            templateRepository.saveAll(others)
            templateRepository.findAll().filter { it.content == "영어 테스트 미션" }.forEach { it.active = false; templateRepository.save(it) }
        }
    }
}
