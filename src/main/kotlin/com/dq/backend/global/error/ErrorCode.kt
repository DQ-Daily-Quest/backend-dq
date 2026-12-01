package com.dq.backend.global.error

import org.springframework.http.HttpStatus

/**
 * API 공통 에러 코드. docs/api.md 1.5 및 각 섹션의 에러 코드와 1:1로 대응한다.
 * 도메인별 코드는 해당 기능 브랜치에서 이 enum에 추가한다.
 */
enum class ErrorCode(val status: HttpStatus, val message: String) {
    // 공통 (api.md 1.5)
    VALIDATION_ERROR(HttpStatus.BAD_REQUEST, "요청 값이 올바르지 않습니다."),
    UNAUTHORIZED(HttpStatus.UNAUTHORIZED, "인증이 필요합니다."),
    TOKEN_EXPIRED(HttpStatus.UNAUTHORIZED, "토큰이 만료되었습니다."),
    FORBIDDEN(HttpStatus.FORBIDDEN, "권한이 없습니다."),
    NOT_FOUND(HttpStatus.NOT_FOUND, "리소스를 찾을 수 없습니다."),
    METHOD_NOT_ALLOWED(HttpStatus.METHOD_NOT_ALLOWED, "지원하지 않는 요청 방식입니다."),
    UNSUPPORTED_CONTENT_TYPE(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "지원하지 않는 Content-Type 입니다."),
    CONFLICT(HttpStatus.CONFLICT, "이미 처리됐거나 다른 요청과 겹쳤습니다. 다시 시도해 주세요."),
    TOO_MANY_REQUESTS(HttpStatus.TOO_MANY_REQUESTS, "요청이 너무 많습니다. 잠시 후 다시 시도해 주세요."),
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "서버 오류가 발생했습니다."),

    // 인증 (api.md 2장)
    DUPLICATE_EMAIL(HttpStatus.CONFLICT, "이미 사용 중인 이메일입니다."),
    DUPLICATE_NICKNAME(HttpStatus.CONFLICT, "이미 사용 중인 닉네임입니다."),
    INVALID_CREDENTIALS(HttpStatus.UNAUTHORIZED, "이메일 또는 비밀번호가 올바르지 않습니다."),
    INVALID_REFRESH_TOKEN(HttpStatus.UNAUTHORIZED, "유효하지 않은 Refresh Token입니다."),
    INVALID_OAUTH_TOKEN(HttpStatus.UNAUTHORIZED, "소셜 로그인 토큰이 유효하지 않습니다."),
    INVALID_RESET_CODE(HttpStatus.BAD_REQUEST, "인증 코드가 올바르지 않거나 만료되었습니다."),
    MAIL_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "메일을 보낼 수 없습니다. 잠시 후 다시 시도해 주세요."),
    NO_PASSWORD_SET(HttpStatus.CONFLICT, "소셜 로그인으로 가입한 계정이라 비밀번호가 없습니다."),

    // 사용자 (api.md 3장)
    USER_NOT_FOUND(HttpStatus.NOT_FOUND, "존재하지 않는 사용자입니다."),
    ITEM_NOT_OWNED(HttpStatus.FORBIDDEN, "보유하지 않은 아이템입니다."),
    GENDER_ALREADY_SET(HttpStatus.CONFLICT, "성별은 한 번 정하면 바꿀 수 없습니다."),
    ITEM_GENDER_MISMATCH(HttpStatus.CONFLICT, "내 아바타 체형에 맞지 않는 아이템입니다."),
    // 보상·상점 (api.md 7장)
    ITEM_NOT_FOUND(HttpStatus.NOT_FOUND, "존재하지 않는 아이템입니다."),
    INSUFFICIENT_COINS(HttpStatus.CONFLICT, "코인이 부족합니다."),
    ITEM_ALREADY_OWNED(HttpStatus.CONFLICT, "이미 보유한 아이템입니다."),

    // 데코 (api.md 8장)
    ITEM_NOT_OWNED_IN_ROOM(HttpStatus.FORBIDDEN, "룸 멤버가 보유하지 않은 가구는 배치할 수 없습니다."),
    OWNER_MUST_TRANSFER(HttpStatus.CONFLICT, "방장인 룸이 있어 탈퇴할 수 없습니다. 먼저 방장을 위임하거나 룸을 삭제하세요."),

    // 룸 (api.md 4장)
    ROOM_NOT_FOUND(HttpStatus.NOT_FOUND, "존재하지 않는 룸입니다."),
    ROOM_NOT_PUBLIC(HttpStatus.FORBIDDEN, "비공개 룸은 초대코드로만 참여할 수 있습니다."),
    ROOM_NOT_PRIVATE(HttpStatus.CONFLICT, "공개 룸에는 초대코드가 없습니다."),
    ALREADY_JOINED(HttpStatus.CONFLICT, "이미 참여한 룸입니다."),
    ROOM_FULL(HttpStatus.CONFLICT, "룸 정원이 가득 찼습니다."),
    INVALID_INVITE_CODE(HttpStatus.NOT_FOUND, "유효하지 않은 초대코드입니다."),
    OWNER_CANNOT_LEAVE(HttpStatus.CONFLICT, "방장은 다른 멤버가 남아 있으면 나갈 수 없습니다. 방장을 위임하거나 룸을 삭제하세요."),
    MAX_MEMBERS_BELOW_CURRENT(HttpStatus.CONFLICT, "최대 인원을 현재 멤버 수보다 작게 설정할 수 없습니다."),
    NOT_A_MEMBER(HttpStatus.NOT_FOUND, "룸 멤버가 아닙니다."),
    CANNOT_KICK_SELF(HttpStatus.CONFLICT, "자기 자신은 내보낼 수 없습니다."),
    ALREADY_OWNER(HttpStatus.CONFLICT, "이미 방장입니다."),

    // 미션 (api.md 5장)
    MISSION_NOT_FOUND(HttpStatus.NOT_FOUND, "존재하지 않는 미션입니다."),
    MISSION_HAS_PROOFS(HttpStatus.CONFLICT, "이미 인증이 제출된 미션은 수정·삭제할 수 없습니다."),
    APP_MISSION_IMMUTABLE(HttpStatus.CONFLICT, "APP 미션은 수정·삭제할 수 없습니다."),
    NO_ACTIVE_TEMPLATE(HttpStatus.INTERNAL_SERVER_ERROR, "활성 미션 템플릿이 없습니다."),
    CREATOR_CANNOT_SUBMIT(HttpStatus.FORBIDDEN, "자기가 만든 미션에는 인증을 올릴 수 없습니다."),
    NOT_MISSION_ASSIGNEE(HttpStatus.FORBIDDEN, "이 미션의 대상 멤버만 인증할 수 있습니다."),
    NOT_MISSION_APPROVER(HttpStatus.FORBIDDEN, "멤버 미션은 미션을 만든 사람만 승인·거절할 수 있습니다."),

    // 인증 제출 (api.md 6장)
    PROOF_NOT_FOUND(HttpStatus.NOT_FOUND, "존재하지 않는 인증입니다."),
    MISSION_EXPIRED(HttpStatus.CONFLICT, "마감된 미션입니다."),
    PROOF_ALREADY_SUBMITTED(HttpStatus.CONFLICT, "이 미션에 이미 제출한 인증이 있습니다."),
    CANNOT_VOTE_OWN_PROOF(HttpStatus.FORBIDDEN, "본인 인증에는 투표할 수 없습니다."),
    PROOF_ALREADY_FINALIZED(HttpStatus.CONFLICT, "이미 확정된 인증입니다."),
    INVALID_EMOJI(HttpStatus.BAD_REQUEST, "허용되지 않는 이모지입니다."),
    FILE_TOO_LARGE(HttpStatus.BAD_REQUEST, "파일 용량이 너무 큽니다."),
    UNSUPPORTED_MEDIA_TYPE(HttpStatus.BAD_REQUEST, "지원하지 않는 파일 형식입니다."),
    FILE_EMPTY(HttpStatus.BAD_REQUEST, "파일이 비어 있습니다."),

    // 알림 (api.md 9장)
    NOTIFICATION_NOT_FOUND(HttpStatus.NOT_FOUND, "존재하지 않는 알림입니다."),

    // 신고 · 차단 (api.md 13장)
    CANNOT_REPORT_SELF(HttpStatus.CONFLICT, "자기 자신이나 자신이 올린 것은 신고할 수 없습니다."),
    CANNOT_BLOCK_SELF(HttpStatus.CONFLICT, "자기 자신은 차단할 수 없습니다."),
    CANNOT_SEND_MISSION(HttpStatus.FORBIDDEN, "이 멤버에게는 미션을 보낼 수 없습니다."),
}
