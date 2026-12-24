package com.dongdong.unlock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ImageMimeSnifferTest {
    @Test
    fun detectsPng() {
        val bytes = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        assertEquals("image/png", ImageMimeSniffer.sniff(bytes))
    }

    @Test
    fun detectsJpeg() {
        assertEquals("image/jpeg", ImageMimeSniffer.sniff(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte())))
    }

    @Test
    fun detectsGif() {
        assertEquals("image/gif", ImageMimeSniffer.sniff("GIF89a".toByteArray()))
    }

    @Test
    fun detectsWebp() {
        val header = "RIFF".toByteArray() + byteArrayOf(0, 0, 0, 0) + "WEBP".toByteArray()
        assertEquals("image/webp", ImageMimeSniffer.sniff(header))
    }

    @Test
    fun detectsBmp() {
        assertEquals("image/bmp", ImageMimeSniffer.sniff(byteArrayOf(0x42, 0x4D, 0, 0)))
    }

    @Test
    fun rejectsUnknownAndShortInput() {
        assertNull(ImageMimeSniffer.sniff(byteArrayOf(1, 2, 3)))
        assertNull(ImageMimeSniffer.sniff(ByteArray(0)))
    }
}