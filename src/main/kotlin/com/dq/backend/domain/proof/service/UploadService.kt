package com.dq.backend.domain.proof.service

import com.dq.backend.domain.proof.dto.UploadResponse
import com.dq.backend.domain.proof.entity.MediaType
import com.dq.backend.global.common.TimeUtils
import com.dq.backend.global.error.BusinessException
import com.dq.backend.global.error.ErrorCode
import com.dq.backend.global.storage.StorageService
import org.springframework.stereotype.Service
import org.springframework.web.multipart.MultipartFile
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.UUID
import javax.imageio.ImageIO

/**
 * 파일 업로드 (api.md 6.1). 이미지는 썸네일(최대 400px)을 함께 만든다.
 * 한도: 이미지 10MB(12장 #14 기본안), 영상 10MB.
 */
@Service
class UploadService(private val storage: StorageService) {

    companion object {
        const val IMAGE_MAX_BYTES = 10L * 1024 * 1024
        const val VIDEO_MAX_BYTES = 10L * 1024 * 1024 // api.md 6.1. 5초 영상은 보통 1~2MB
        const val THUMB_MAX_PX = 400

        /** 이보다 큰 해상도는 받지 않는다 (작은 파일로 위장한 초대형 이미지가 메모리를 다 쓰는 것을 막는다). 1억 화소 = 최신 폰 최고 해상도 수준 */
        const val IMAGE_MAX_PIXELS = 100_000_000L
        private val IMAGE_TYPES = mapOf("image/jpeg" to "jpg", "image/png" to "png", "image/webp" to "webp")
        private val VIDEO_TYPES = mapOf("video/mp4" to "mp4")
    }

    fun upload(file: MultipartFile, purpose: String?): UploadResponse {
        if (file.isEmpty) throw BusinessException(ErrorCode.FILE_EMPTY)
        val contentType = file.contentType?.lowercase() ?: throw BusinessException(ErrorCode.UNSUPPORTED_MEDIA_TYPE)
        val folder = if (purpose?.uppercase() == "ROOM_THUMBNAIL") "rooms" else "proofs"
        val today = TimeUtils.todayKst()
        val keyPrefix = "$folder/${today.year}/%02d/%02d/${UUID.randomUUID()}".format(today.monthValue, today.dayOfMonth)

        return when {
            contentType in IMAGE_TYPES -> {
                if (file.size > IMAGE_MAX_BYTES) throw BusinessException(ErrorCode.FILE_TOO_LARGE, "이미지는 최대 10MB입니다.")
                val bytes = file.bytes
                val ext = IMAGE_TYPES.getValue(contentType)
                val decoded = decodeForThumbnail(bytes) // 해상도 검사를 저장보다 먼저 한다. webp 등 읽지 못하는 형식은 null
                val url = storage.store("$keyPrefix.$ext", bytes, contentType)
                val thumbUrl = decoded?.let { storage.store("${keyPrefix}_thumb.jpg", thumbnail(it.image), "image/jpeg") }
                UploadResponse(url, thumbUrl, MediaType.IMAGE, decoded?.width, decoded?.height)
            }
            contentType in VIDEO_TYPES -> {
                if (file.size > VIDEO_MAX_BYTES) throw BusinessException(ErrorCode.FILE_TOO_LARGE, "영상은 최대 10MB입니다.")
                // 영상은 메모리에 통째로 올리지 않고 흘려보낸다
                val url = file.inputStream.use { storage.store("$keyPrefix.${VIDEO_TYPES.getValue(contentType)}", it, file.size, contentType) }
                UploadResponse(url, null, MediaType.VIDEO, null, null)
            }
            else -> throw BusinessException(ErrorCode.UNSUPPORTED_MEDIA_TYPE, "jpg, png, webp, mp4만 업로드할 수 있습니다.")
        }
    }

    private class Decoded(val image: BufferedImage, val width: Int, val height: Int)

    /**
     * 썸네일용으로만 디코딩한다. 원본 전체를 펼치면 1,200만 화소 사진 한 장이 약 50MB 를 쓰므로,
     * 헤더에서 크기만 먼저 읽고 썸네일의 두 배 정도로 건너뛰며(subsampling) 읽는다. width/height 는 원본 값이다.
     */
    private fun decodeForThumbnail(bytes: ByteArray): Decoded? {
        val input = ImageIO.createImageInputStream(ByteArrayInputStream(bytes)) ?: return null
        input.use {
            val reader = ImageIO.getImageReaders(it).asSequence().firstOrNull() ?: return null
            try {
                reader.setInput(it, true, true)
                val w = reader.getWidth(0)
                val h = reader.getHeight(0)
                if (w.toLong() * h > IMAGE_MAX_PIXELS) throw BusinessException(ErrorCode.FILE_TOO_LARGE, "이미지 해상도가 너무 큽니다.")
                val step = maxOf(1, maxOf(w, h) / (THUMB_MAX_PX * 2))
                val param = reader.defaultReadParam.apply { setSourceSubsampling(step, step, 0, 0) }
                // 폰 사진은 EXIF 방향 값만 적고 픽셀은 눕혀 저장하는 경우가 많다. 썸네일은 픽셀을 돌려 두고, 크기도 보이는 방향으로 알려 준다.
                val orientation = ExifOrientation.read(bytes)
                val image = ExifOrientation.apply(reader.read(0, param), orientation)
                return if (ExifOrientation.swapsDimensions(orientation)) Decoded(image, h, w) else Decoded(image, w, h)
            } catch (e: BusinessException) {
                throw e
            } catch (e: Exception) {
                return null // 깨진 이미지: 원본만 저장하고 썸네일은 생략 (기존 동작)
            } finally {
                reader.dispose()
            }
        }
    }

    private fun thumbnail(src: BufferedImage): ByteArray {
        val scale = minOf(1.0, THUMB_MAX_PX.toDouble() / maxOf(src.width, src.height))
        val w = maxOf(1, (src.width * scale).toInt())
        val h = maxOf(1, (src.height * scale).toInt())
        val out = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB)
        out.createGraphics().apply {
            color = java.awt.Color.WHITE // 투명 PNG 가 검은 배경으로 나오지 않게
            fillRect(0, 0, w, h)
            drawImage(src.getScaledInstance(w, h, java.awt.Image.SCALE_SMOOTH), 0, 0, null)
            dispose()
        }
        return ByteArrayOutputStream().also { ImageIO.write(out, "jpg", it) }.toByteArray()
    }
}
