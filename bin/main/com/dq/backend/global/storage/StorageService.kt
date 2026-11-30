package com.dq.backend.global.storage

import java.io.InputStream

/**
 * 업로드 파일 저장소 추상화 (api.md 6.1 구현 메모).
 * 지금은 로컬 디스크(LocalStorageService), 배포 시 S3/Firebase Storage 구현으로 교체한다.
 */
interface StorageService {
    /** 바이트를 저장하고 공개 URL 을 돌려준다. key 예: proofs/2026/11/09/uuid.jpg */
    fun store(key: String, bytes: ByteArray, contentType: String): String

    /** 큰 파일(영상)용: 메모리에 올리지 않고 스트림에서 바로 저장한다. size 는 정확한 바이트 수 */
    fun store(key: String, input: InputStream, size: Long, contentType: String): String

    /** 이 저장소가 내준 URL 이면 저장 key 를 돌려준다(예: rooms/2026/11/29/uuid.png). 다른 곳의 URL 이면 null */
    fun keyOf(url: String): String?

    /** key 의 파일을 지운다. 없는 파일이면 아무 일도 하지 않는다. */
    fun delete(key: String)
}

/** baseUrl 아래의 URL 에서 key 를 떼어 낸다. 쿼리·상위 경로(..)가 섞인 값은 받지 않는다. */
internal fun keyUnder(baseUrl: String, url: String): String? {
    val base = baseUrl.trimEnd('/') + "/"
    if (!url.startsWith(base)) return null
    val key = url.removePrefix(base)
    if (key.isEmpty() || key.contains("..") || key.any { it == '?' || it == '#' || it == '\\' || it.isWhitespace() }) return null
    return key
}
