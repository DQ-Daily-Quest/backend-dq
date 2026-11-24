package com.dq.backend.domain.proof.service

import java.awt.geom.AffineTransform
import java.awt.image.AffineTransformOp
import java.awt.image.BufferedImage

/**
 * JPEG 의 EXIF 방향(Orientation, 태그 0x0112) 처리.
 * 폰 카메라는 세로로 찍어도 픽셀은 가로로 저장하고 "보여 줄 때 돌려라"는 값만 적어 두는 경우가 많다.
 * 썸네일은 다시 인코딩하면서 EXIF 가 사라지므로, 픽셀을 직접 돌려 두지 않으면 옆으로 누워 보인다.
 */
object ExifOrientation {

    /** 1(그대로)~8. JPEG 이 아니거나 값이 없거나 깨져 있으면 1. */
    fun read(bytes: ByteArray): Int = runCatching { parse(bytes) }.getOrDefault(1)

    /** 가로·세로가 바뀌는 방향인가 (90도 또는 270도 회전) */
    fun swapsDimensions(orientation: Int): Boolean = orientation in 5..8

    /** 방향 값대로 픽셀을 돌리거나 뒤집은 새 이미지. 1이면 원본을 그대로 돌려준다. */
    fun apply(src: BufferedImage, orientation: Int): BufferedImage {
        val w = src.width.toDouble()
        val h = src.height.toDouble()
        val t = AffineTransform()
        when (orientation) {
            2 -> { t.scale(-1.0, 1.0); t.translate(-w, 0.0) }
            3 -> { t.translate(w, h); t.rotate(Math.PI) }
            4 -> { t.scale(1.0, -1.0); t.translate(0.0, -h) }
            5 -> { t.rotate(-Math.PI / 2); t.scale(-1.0, 1.0) }
            6 -> { t.translate(h, 0.0); t.rotate(Math.PI / 2) }
            7 -> { t.scale(-1.0, 1.0); t.translate(-h, 0.0); t.translate(0.0, w); t.rotate(3 * Math.PI / 2) }
            8 -> { t.translate(0.0, w); t.rotate(3 * Math.PI / 2) }
            else -> return src
        }
        val (dw, dh) = if (swapsDimensions(orientation)) src.height to src.width else src.width to src.height
        val type = if (src.colorModel.hasAlpha()) BufferedImage.TYPE_INT_ARGB else BufferedImage.TYPE_INT_RGB
        val dst = BufferedImage(dw, dh, type)
        AffineTransformOp(t, AffineTransformOp.TYPE_NEAREST_NEIGHBOR).filter(toCompatible(src, type), dst)
        return dst
    }

    private fun toCompatible(src: BufferedImage, type: Int): BufferedImage {
        if (src.type == type) return src
        return BufferedImage(src.width, src.height, type).also { it.createGraphics().apply { drawImage(src, 0, 0, null); dispose() } }
    }

    private fun parse(b: ByteArray): Int {
        if (b.size < 4 || u8(b, 0) != 0xFF || u8(b, 1) != 0xD8) return 1 // JPEG SOI 아님
        var pos = 2
        while (pos + 4 <= b.size) {
            if (u8(b, pos) != 0xFF) return 1
            val marker = u8(b, pos + 1)
            if (marker == 0xD9 || marker == 0xDA) return 1 // 이미지 데이터 시작 전까지만 본다
            val length = (u8(b, pos + 2) shl 8) or u8(b, pos + 3)
            if (length < 2) return 1
            val start = pos + 4
            val end = pos + 2 + length
            if (end > b.size) return 1
            if (marker == 0xE1 && length >= 8 && String(b, start, 6, Charsets.ISO_8859_1) == "Exif\u0000\u0000") {
                return orientationFromTiff(b, start + 6, end)
            }
            pos = end
        }
        return 1
    }

    private fun orientationFromTiff(b: ByteArray, tiff: Int, end: Int): Int {
        if (tiff + 8 > end) return 1
        val little = when (String(b, tiff, 2, Charsets.ISO_8859_1)) { "II" -> true; "MM" -> false; else -> return 1 }
        fun u16(p: Int) = if (little) u8(b, p) or (u8(b, p + 1) shl 8) else (u8(b, p) shl 8) or u8(b, p + 1)
        fun u32(p: Int) = if (little) u16(p).toLong() or (u16(p + 2).toLong() shl 16) else (u16(p).toLong() shl 16) or u16(p + 2).toLong()
        val ifd = tiff + u32(tiff + 4).toInt()
        if (ifd < tiff || ifd + 2 > end) return 1
        val count = u16(ifd)
        for (i in 0 until count) {
            val entry = ifd + 2 + i * 12
            if (entry + 12 > end) return 1
            if (u16(entry) == 0x0112) return u16(entry + 8).takeIf { it in 1..8 } ?: 1
        }
        return 1
    }

    private fun u8(b: ByteArray, i: Int) = b[i].toInt() and 0xFF
}
