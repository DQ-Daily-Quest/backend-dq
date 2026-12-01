package com.dq.backend.domain.decor.controller

import com.dq.backend.domain.decor.dto.AvailableItemResponse
import com.dq.backend.domain.decor.dto.SaveDecorationsRequest
import com.dq.backend.domain.decor.dto.UserDecorationsResponse
import com.dq.backend.domain.decor.service.UserDecorService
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

@Tag(name = "Decor", description = "개인 방 꾸미기 (api.md 8.4~8.7)")
@RestController
@RequestMapping("/api/v1/users")
class UserDecorController(private val userDecorService: UserDecorService) {

    @Operation(summary = "내 방 조회 (저장한 적이 없으면 빈 방)")
    @GetMapping("/me/decorations")
    fun mine(@CurrentUser userId: Long): UserDecorationsResponse = userDecorService.get(userId)

    @Operation(summary = "내 방 저장 (덮어쓰기). 내가 가진 가구만, 종류마다 하나씩")
    @PutMapping("/me/decorations")
    fun save(@CurrentUser userId: Long, @Valid @RequestBody request: SaveDecorationsRequest): UserDecorationsResponse =
        userDecorService.save(userId, request)

    @Operation(summary = "내 방에 놓을 수 있는 가구와 배경")
    @GetMapping("/me/decorations/available")
    fun available(@CurrentUser userId: Long): List<AvailableItemResponse> = userDecorService.available(userId)

    @Operation(summary = "다른 사람 방 보기 (읽기 전용)")
    @GetMapping("/{userId}/decorations")
    fun of(@PathVariable userId: Long): UserDecorationsResponse = userDecorService.get(userId)
}
