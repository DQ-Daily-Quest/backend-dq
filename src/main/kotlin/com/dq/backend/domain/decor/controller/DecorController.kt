package com.dq.backend.domain.decor.controller

import com.dq.backend.domain.decor.dto.AvailableItemResponse
import com.dq.backend.domain.decor.dto.DecorationsResponse
import com.dq.backend.domain.decor.dto.SaveDecorationsRequest
import com.dq.backend.domain.decor.service.DecorService
import com.dq.backend.global.security.CurrentUser
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

@Tag(name = "Decor", description = "공용 방 꾸미기 (api.md 8장)")
@RestController
@RequestMapping("/api/v1/rooms/{roomId}/decorations")
class DecorController(private val decorService: DecorService) {

    @Operation(summary = "배치 목록 (배경 + 가구, z 오름차순). 공개 룸은 누구나, 비공개 룸은 멤버만")
    @GetMapping
    fun get(@CurrentUser userId: Long, @PathVariable roomId: Long): DecorationsResponse = decorService.get(userId, roomId)

    @Operation(summary = "배치 전체 저장 (덮어쓰기, 마지막 저장 우선). 멤버가 보유한 가구만, 보유자 수만큼")
    @PutMapping
    fun save(@CurrentUser userId: Long, @PathVariable roomId: Long, @Valid @RequestBody request: SaveDecorationsRequest): DecorationsResponse =
        decorService.save(userId, roomId, request)

    @Operation(summary = "배치 가능한 가구 (멤버 보유 가구와 보유자·배치 수)")
    @GetMapping("/available")
    fun available(@CurrentUser userId: Long, @PathVariable roomId: Long): List<AvailableItemResponse> = decorService.available(userId, roomId)
}
