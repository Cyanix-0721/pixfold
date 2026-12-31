package com.cyanix.pixfold.data

import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ShareIntentParserTest {

    private val tempDir: File = Files.createTempDirectory("pixfold-magic").toFile()

    @After
    fun cleanup() {
        tempDir.deleteRecursively()
    }

    private fun writeBytes(name: String, bytes: ByteArray): File =
        File(tempDir, name).apply { writeBytes(bytes) }

    @Test
    fun sniffFallbackMime_detects_bmp_tiff_and_jxl_variants() {
        assertEquals("image/bmp", sniffFallbackMime(writeBytes("a", byteArrayOf('B'.code.toByte(), 'M'.code.toByte(), 0, 0))))
        assertEquals("image/tiff", sniffFallbackMime(writeBytes("b", byteArrayOf(0x49, 0x49, 0x2A, 0x00))))
        assertEquals("image/tiff", sniffFallbackMime(writeBytes("c", byteArrayOf(0x4D, 0x4D, 0x00, 0x2A))))
        assertEquals("image/jxl", sniffFallbackMime(writeBytes("d", byteArrayOf(0xFF.toByte(), 0x0A, 0x00))))
        assertEquals(
            "image/jxl",
            sniffFallbackMime(
                writeBytes(
                    "e",
                    byteArrayOf(
                        0x00, 0x00, 0x00, 0x0C,
                        0x4A, 0x58, 0x4C, 0x20,
                        0x0D, 0x0A, 0x87.toByte(), 0x0A,
                    ),
                ),
            ),
        )
    }

    @Test
    fun sniffFallbackMime_detects_iso_bmff_brands_and_prioritizes_avif_over_mif1() {
        fun ftyp(major: String, vararg compat: String): ByteArray {
            val out = mutableListOf<Byte>(0x00, 0x00, 0x00, 0x18)
            out.addAll("ftyp".encodeToByteArray().toList())
            out.addAll(major.encodeToByteArray().toList())
            out.addAll(listOf(0x00, 0x00, 0x00, 0x00))
            for (c in compat) out.addAll(c.encodeToByteArray().toList())
            return out.toByteArray()
        }

        assertEquals("image/avif", sniffFallbackMime(writeBytes("avif", ftyp("avif", "mif1"))))
        assertEquals("image/avif", sniffFallbackMime(writeBytes("mif1_avif", ftyp("mif1", "miaf", "avif"))))
        assertEquals("image/heic", sniffFallbackMime(writeBytes("heic", ftyp("heic", "mif1"))))
        assertEquals("image/heif", sniffFallbackMime(writeBytes("heif", ftyp("mif1", "miaf"))))
        assertNull(sniffFallbackMime(writeBytes("mp4", ftyp("isom", "mp42"))))
    }

    @Test
    fun sniffFallbackMime_handles_short_and_unknown_files() {
        assertNull(sniffFallbackMime(writeBytes("tiny", byteArrayOf(0x01))))
        assertNull(sniffFallbackMime(writeBytes("txt", "hello world".encodeToByteArray())))
    }
}
