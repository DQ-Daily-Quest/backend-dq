package com.dq.backend.domain.notification.push

/** 기기 푸시 발송 추상화. 구현: FcmPushSender(운영), LoggingPushSender(자격 증명 없을 때·로컬). */
interface PushSender {
    /**
     * @param tokens FCM 기기 토큰 목록 (비어 있으면 아무 것도 하지 않음)
     * @param data 클릭 시 화면 이동용 키·값 (type, roomId, missionId, proofId 등). 값은 전부 문자열.
     * @return 더 이상 유효하지 않아 삭제해야 할 토큰 목록
     */
    fun send(tokens: List<String>, title: String, body: String, data: Map<String, String>): List<String>
}
