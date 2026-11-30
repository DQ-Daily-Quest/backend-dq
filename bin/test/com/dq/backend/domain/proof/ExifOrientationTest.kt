package com.dq.backend.domain.proof

import com.dq.backend.domain.proof.service.ExifOrientation
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals

class ExifOrientationTest {

    companion object {
        /** ImageIO 가 만든 JPEG 의 SOI 바로 뒤에 Orientation 태그 하나만 든 EXIF(APP1) 조각을 끼워 넣는다. */
        fun jpegWithOrientation(image: BufferedImage, orientation: Int, littleEndian: Boolean = false): ByteArray {
            val jpeg = ByteArrayOutputStream().also { ImageIO.write(image, "jpg", it) }.toByteArray()
            val tiff = if (littleEndian) {
                byteArrayOf(0x49, 0x49, 0x2A, 0, 8, 0, 0, 0, 1, 0, 0x12, 0x01, 3, 0, 1, 0, 0, 0, orientation.toByte(), 0, 0, 0, 0, 0, 0, 0)
            } else {
                byteArrayOf(0x4D, 0x4D, 0, 0x2A, 0, 0, 0, 8, 0, 1, 0x01, 0x12, 0, 3, 0, 0, 0, 1, 0, orientation.toByte(), 0, 0, 0, 0, 0, 0)
            }
            val payload = "Exif\u0000\u0000".toByteArray(Charsets.ISO_8859_1) + tiff
            val length = payload.size + 2
            val app1 = byteArrayOf(0xFF.toByte(), 0xE1.toByte(), (length shr 8).toByte(), (length and 0xFF).toByte()) + payload
            return jpeg.copyOfRange(0, 2) + app1 + jpeg.copyOfRange(2, jpeg.size)
        }
    }

    @Test
    fun `EXIF 방향 값을 두 바이트 순서 모두에서 읽고 없거나 JPEG 이 아니면 1 이다`() {
        val img = BufferedImage(40, 20, BufferedImage.TYPE_INT_RGB)
        (1..8).forEach { o ->
            assertEquals(o, ExifOrientation.read(jpegWithOrientation(img, o)))
            assertEquals(o, ExifOrientation.read(jpegWithOrientation(img, o, littleEndian = true)))
        }
        assertEquals(1, ExifOrientation.read(ByteArrayOutputStream().also { ImageIO.write(img, "jpg", it) }.toByteArray()))
        assertEquals(1, ExifOrientation.read(ByteArrayOutputStream().also { ImageIO.write(img, "png", it) }.toByteArray()))
        assertEquals(1, ExifOrientation.read(byteArrayOf(1, 2, 3)))
        assertEquals(1, ExifOrientation.read(jpegWithOrientation(img, 6).copyOfRange(0, 20))) // 잘린 파일
    }

    @Test
    fun `방향 6 은 시계 방향 90도로 돌려 왼쪽 위 픽셀이 오른쪽 위로 간다`() {
        // 가로 40 x 세로 20, 왼쪽 위만 빨강
        val src = BufferedImage(40, 20, BufferedImage.TYPE_INT_RGB).apply {
            createGraphics().apply { color = Color.WHITE; fillRect(0, 0, 40, 20); color = Color.RED; fillRect(0, 0, 10, 10); dispose() }
        }
        fun red(img: BufferedImage, x: Int, y: Int) = Color(img.getRGB(x, y)).let { it.red > 200 && it.green < 80 }

        val r6 = ExifOrientation.apply(src, 6)
        assertEquals(20 to 40, r6.width to r6.height)
        assertEquals(true, red(r6, 15, 4)); assertEquals(false, red(r6, 4, 4))

        val r8 = ExifOrientation.apply(src, 8) // 반시계 90도: 왼쪽 위 → 왼쪽 아래
        assertEquals(20 to 40, r8.width to r8.height)
        assertEquals(true, red(r8, 4, 35)); assertEquals(false, red(r8, 4, 4))

        val r3 = ExifOrientation.apply(src, 3) // 180도: 왼쪽 위 → 오른쪽 아래
        assertEquals(40 to 20, r3.width to r3.height)
        assertEquals(true, red(r3, 35, 15)); assertEquals(false, red(r3, 4, 4))

        val r2 = ExifOrientation.apply(src, 2) // 좌우 반전: 왼쪽 위 → 오른쪽 위
        assertEquals(true, red(r2, 35, 4)); assertEquals(false, red(r2, 4, 4))
        val r4 = ExifOrientation.apply(src, 4) // 상하 반전: 왼쪽 위 → 왼쪽 아래
        assertEquals(true, red(r4, 4, 15)); assertEquals(false, red(r4, 4, 4))
        val r5 = ExifOrientation.apply(src, 5) // 대각선 반전(전치): 왼쪽 위 그대로, 크기만 바뀜
        assertEquals(20 to 40, r5.width to r5.height); assertEquals(true, red(r5, 4, 4))
        val r7 = ExifOrientation.apply(src, 7) // 반대 대각선 반전: 왼쪽 위 → 오른쪽 아래
        assertEquals(20 to 40, r7.width to r7.height); assertEquals(true, red(r7, 15, 35)); assertEquals(false, red(r7, 4, 4))

        assertEquals(true, ExifOrientation.apply(src, 1) === src)
    }
}
