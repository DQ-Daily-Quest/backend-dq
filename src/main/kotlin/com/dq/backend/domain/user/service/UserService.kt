package com.dq.backend.domain.user.service

import com.dq.backend.domain.decor.service.UserDecorService
import com.dq.backend.domain.moderation.repository.UserBlockRepository
import com.dq.backend.domain.notification.repository.NotificationRepository
import com.dq.backend.domain.proof.service.ProofCleanupService
import com.dq.backend.domain.auth.repository.UserAuthProviderRepository
import com.dq.backend.domain.auth.service.RefreshTokenService
import com.dq.backend.domain.room.repository.RoomRepository
import com.dq.backend.domain.user.dto.WithdrawRequest
import java.time.Instant
import com.dq.backend.domain.proof.entity.ProofStatus
import com.dq.backend.domain.reward.dto.CoinTransactionResponse
import com.dq.backend.domain.reward.dto.MyItemResponse
import com.dq.backend.domain.reward.entity.ItemCategory
import com.dq.backend.domain.reward.entity.ItemType
import com.dq.backend.domain.reward.repository.CoinTransactionRepository
import com.dq.backend.domain.reward.repository.ItemRepository
import com.dq.backend.domain.reward.repository.UserItemRepository
import com.dq.backend.global.common.PageResponse
import org.springframework.data.domain.PageRequest
import com.dq.backend.domain.proof.repository.ProofRepository
import com.dq.backend.domain.room.repository.RoomMemberRepository
import com.dq.backend.domain.user.dto.ChangePasswordRequest
import com.dq.backend.domain.user.dto.FcmTokenRequest
import com.dq.backend.domain.user.dto.UpdateMeRequest
import com.dq.backend.domain.user.dto.UserMeResponse
import com.dq.backend.domain.user.dto.UserPublicResponse
import com.dq.backend.domain.user.dto.UserStats
import com.dq.backend.domain.reward.service.DefaultItemService
import com.dq.backend.domain.user.entity.Gender
import com.dq.backend.domain.user.entity.User
import com.dq.backend.domain.user.support.AccountRules
import com.dq.backend.domain.user.repository.UserRepository
import com.dq.backend.global.error.BusinessException
import com.dq.backend.global.error.ErrorCode
import com.dq.backend.global.error.NotFoundException
import org.springframework.data.repository.findByIdOrNull
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional(readOnly = true)
class UserService(
    private val userRepository: UserRepository,
    private val passwordEncoder: PasswordEncoder,
    private val refreshTokenService: RefreshTokenService,
    private val roomMemberRepository: RoomMemberRepository,
    private val proofRepository: ProofRepository,
    private val itemRepository: ItemRepository,
    private val userItemRepository: UserItemRepository,
    private val coinTransactionRepository: CoinTransactionRepository,
    private val roomRepository: RoomRepository,
    private val authProviderRepository: UserAuthProviderRepository,
    private val defaultItemService: DefaultItemService,
    private val userDecorService: UserDecorService,
    private val blockRepository: UserBlockRepository,
    private val proofCleanupService: ProofCleanupService,
    private val notificationRepository: NotificationRepository,
) {

    fun getUser(userId: Long): User =
        userRepository.findByIdOrNull(userId)?.takeIf { !it.isDeleted } ?: throw NotFoundException(ErrorCode.USER_NOT_FOUND)

    fun getMe(userId: Long): UserMeResponse {
        val user = getUser(userId)
        return UserMeResponse.from(user, statsOf(user))
    }

    fun getPublicProfile(userId: Long): UserPublicResponse {
        val user = getUser(userId)
        return UserPublicResponse.from(user, statsOf(user), userDecorService.thumbnailUrlOf(userId))
    }

    @Transactional
    fun updateMe(userId: Long, request: UpdateMeRequest): UserMeResponse {
        val user = getUser(userId)
        request.nickname?.let { raw ->
            val nickname = AccountRules.nickname(raw)
            if (userRepository.existsByNicknameAndIdNot(nickname, userId)) {
                throw BusinessException(ErrorCode.DUPLICATE_NICKNAME)
            }
            user.nickname = nickname
        }
        request.avatar?.let { changes -> applyAvatar(user, changes) }
        return UserMeResponse.from(user, statsOf(user))
    }

    /**
     * 성별(아바타 체형) 확정 (api.md 3.7). 소셜 가입자와 성별 없이 가입한 계정이 한 번만 호출한다.
     * 확정하는 순간 그 체형의 기본 한 벌을 지급하고 착용시킨다.
     */
    @Transactional
    fun setGender(userId: Long, gender: Gender): UserMeResponse {
        val user = userRepository.findByIdForUpdate(userId)?.takeIf { !it.isDeleted } ?: throw NotFoundException(ErrorCode.USER_NOT_FOUND)
        if (user.gender != null) throw BusinessException(ErrorCode.GENDER_ALREADY_SET)
        user.gender = gender
        defaultItemService.grantDefaults(user)
        return UserMeResponse.from(user, statsOf(user))
    }

    /** 아바타 슬롯 변경: 슬롯 이름 검증, 보유 여부(ITEM_NOT_OWNED), 카테고리·체형 일치 */
    private fun applyAvatar(user: User, changes: Map<String, Long?>) {
        val avatar = user.avatarOrEmpty
        changes.forEach { (slotName, itemId) ->
            val slot = runCatching { ItemCategory.valueOf(slotName.uppercase()) }.getOrNull()
                ?.takeIf { it.type == ItemType.AVATAR }
                ?: throw BusinessException(ErrorCode.VALIDATION_ERROR, "알 수 없는 아바타 슬롯입니다: $slotName")
            if (itemId == null) {
                avatar.set(slot, null)
            } else {
                val item = itemRepository.findByIdOrNull(itemId)?.takeIf { it.active } ?: throw NotFoundException(ErrorCode.ITEM_NOT_FOUND)
                if (item.category != slot) throw BusinessException(ErrorCode.VALIDATION_ERROR, "${item.name}은(는) $slotName 슬롯 아이템이 아닙니다.")
                if (!userItemRepository.existsByUserIdAndItemId(user.id, itemId)) throw BusinessException(ErrorCode.ITEM_NOT_OWNED)
                if (!item.usableBy(user.gender)) throw BusinessException(ErrorCode.ITEM_GENDER_MISMATCH)
                avatar.set(slot, itemId)
            }
        }
    }

    /** 7.3 내 보유 아이템 */
    fun myItems(userId: Long, type: ItemType?, category: ItemCategory?): List<MyItemResponse> {
        val user = getUser(userId)
        val owned = userItemRepository.findAllByUserIdOrderByAcquiredAtDesc(userId)
        val items = itemRepository.findAllById(owned.map { it.itemId }).associateBy { it.id }
        val equipped = user.avatarOrEmpty.equippedIds()
        return owned.mapNotNull { ui ->
            val item = items[ui.itemId] ?: return@mapNotNull null
            if (type != null && item.type != type) return@mapNotNull null
            if (category != null && item.category != category) return@mapNotNull null
            MyItemResponse.from(item, ui, equipped = item.id in equipped)
        }
    }

    /** 7.4 코인 내역 */
    fun coinTransactions(userId: Long, page: Int, size: Int): PageResponse<CoinTransactionResponse> =
        PageResponse.from(
            coinTransactionRepository.findAllByUserIdOrderByCreatedAtDesc(userId, PageRequest.of(page.coerceAtLeast(0), size.coerceIn(1, 100))),
        ) { CoinTransactionResponse.from(it) }

    /** 비밀번호 변경 (api.md 3.5). 성공 시 모든 기기의 Refresh Token을 폐기한다. */
    @Transactional
    fun changePassword(userId: Long, request: ChangePasswordRequest) {
        val user = getUser(userId)
        val hash = user.passwordHash ?: throw BusinessException(ErrorCode.NO_PASSWORD_SET)
        if (!AccountRules.passwordFits(request.currentPassword) || !passwordEncoder.matches(request.currentPassword, hash)) {
            throw BusinessException(ErrorCode.INVALID_CREDENTIALS, "현재 비밀번호가 일치하지 않습니다.")
        }
        AccountRules.requireNewPassword(request.newPassword)
        if (request.currentPassword == request.newPassword) {
            throw BusinessException(ErrorCode.VALIDATION_ERROR, "새 비밀번호는 현재 비밀번호와 달라야 합니다.")
        }
        user.passwordHash = requireNotNull(passwordEncoder.encode(request.newPassword))
        refreshTokenService.revokeAll(userId)
    }

    /**
     * 회원 탈퇴 (api.md 3.6). 방장인 룸이 있으면 거부. 계정 정보와 올린 인증은 지우고, 나머지 활동 기록은 익명화해 보존한다.
     * 비밀번호가 있는 계정은 비밀번호 확인, 소셜 전용 계정은 로그인 자체로 본인 확인.
     */
    @Transactional
    fun withdraw(userId: Long, request: WithdrawRequest) {
        val user = getUser(userId)
        user.passwordHash?.let { hash ->
            val pw = request.password ?: throw BusinessException(ErrorCode.VALIDATION_ERROR, "password는 필수입니다.")
            if (!AccountRules.passwordFits(pw) || !passwordEncoder.matches(pw, hash)) throw BusinessException(ErrorCode.INVALID_CREDENTIALS)
        }
        if (roomRepository.existsByOwnerId(userId)) throw BusinessException(ErrorCode.OWNER_MUST_TRANSFER)

        roomMemberRepository.deleteAllByUserId(userId)
        userDecorService.removeAll(userId) // 개인 방과 방 사진
        refreshTokenService.revokeAll(userId)
        authProviderRepository.deleteAllByUserId(userId)
        blockRepository.deleteAllInvolving(userId) // 내가 건 차단, 나를 향한 차단
        proofCleanupService.removeAllOf(userId) // 올린 인증과 그 사진·영상 (얼굴이 담겼을 수 있어 남기지 않는다)
        notificationRepository.deleteAllByUserId(userId)
        user.gender = null
        user.email = null
        user.passwordHash = null
        user.fcmToken = null
        user.nickname = withdrawnNickname(userId)
        user.deletedAt = Instant.now()
    }

    /**
     * 푸시 토큰 등록 (api.md 3.4). 기기 토큰은 한 계정에만 연결한다:
     * 같은 토큰이 다른 계정에 남아 있으면 떼어 내, 계정을 바꾼 기기에 이전 계정의 푸시가 가지 않게 한다.
     */
    /** 탈퇴 닉네임. 접두사는 일반 사용자가 쓸 수 없지만, 규칙 이전에 만들어진 닉네임과 겹치면 임의 숫자로 피한다. */
    private fun withdrawnNickname(userId: Long): String {
        val base = "${AccountRules.WITHDRAWN_PREFIX}$userId".take(12)
        if (!userRepository.existsByNicknameAndIdNot(base, userId)) return base
        while (true) {
            val candidate = "${AccountRules.WITHDRAWN_PREFIX}${(10_000_000..99_999_999).random()}"
            if (!userRepository.existsByNickname(candidate)) return candidate
        }
    }

    /**
     * 푸시 토큰 등록 (api.md 3.4). 기기 토큰은 한 계정에만 연결한다:
     * 같은 토큰이 다른 계정에 남아 있으면 떼어 내, 계정을 바꾼 기기에 이전 계정의 푸시가 가지 않게 한다.
     */
    @Transactional
    fun updateFcmToken(userId: Long, request: FcmTokenRequest) {
        userRepository.detachFcmTokenFromOthers(request.token, userId)
        getUser(userId).fcmToken = request.token
    }

    /** 앱 언어 저장 (api.md 3.8) */
    @Transactional
    fun updateLanguage(userId: Long, language: String) {
        getUser(userId).language = language
    }

    /** 푸시 토큰 해제 (api.md 3.4). 이후 알림은 알림함에만 쌓인다. */
    @Transactional
    fun clearFcmToken(userId: Long) {
        getUser(userId).fcmToken = null
    }

    private fun statsOf(user: User) = UserStats(
        roomCount = roomMemberRepository.countByIdUserId(user.id),
        completedMissionCount = proofRepository.countByUserIdAndStatus(user.id, ProofStatus.APPROVED),
    )
}
