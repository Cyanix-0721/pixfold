package com.cyanix.pixfold.data.saf

import java.io.File
import java.nio.channels.FileChannel
import java.nio.file.StandardOpenOption
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * [countCbzImageEntries] 的规则守卫（2026-12-16）：只读中央目录数条目，不解压。
 */
class CbzPageCountTest {

    private fun zipFile(entries: List<String>): File {
        val f = File.createTempFile("cbz-page-count", ".cbz")
        ZipOutputStream(f.outputStream()).use { z ->
            for (name in entries) {
                z.putNextEntry(ZipEntry(name))
                if (!name.endsWith("/")) z.write("x".repeat(16).toByteArray())
                z.closeEntry()
            }
        }
        return f
    }

    private fun countOf(f: File): Int? =
        FileChannel.open(f.toPath(), StandardOpenOption.READ).use { ch ->
            countCbzImageEntries(ch, f.length())
        }

    @Test
    fun `counts image entries and excludes ComicInfo and directories`() {
        val f = zipFile(listOf("ComicInfo.xml", "pages/", "001.jpg", "002.png"))
        try {
            assertEquals(2, countOf(f))
        } finally { f.delete() }
    }

    @Test
    fun `a cbz with only ComicInfo has zero images`() {
        val f = zipFile(listOf("ComicInfo.xml"))
        try {
            assertEquals(0, countOf(f))
        } finally { f.delete() }
    }

    @Test
    fun `a non zip returns null`() {
        val f = File.createTempFile("not-zip", ".txt")
        f.writeText("not a zip at all")
        try {
            assertNull(countOf(f))
        } finally { f.delete() }
    }

    @Test
    fun `a truncated zip64 locator returns null instead of crashing or returning fake count`() {
        val f = File.createTempFile("bad-z64", ".cbz")
        val bytes = ByteArray(128)
        // Zip64 locator sig at offset 86 (EOCD at 106 = 128 - 22)
        bytes[86] = 0x50; bytes[87] = 0x4B; bytes[88] = 0x06; bytes[89] = 0x07
        // Bad z64Offset = 0x7FFF_FFFF
        bytes[94] = 0xFF.toByte(); bytes[95] = 0xFF.toByte(); bytes[96] = 0xFF.toByte(); bytes[97] = 0x7F
        // Classic EOCD with overflow sentinels
        bytes[106] = 0x50; bytes[107] = 0x4B; bytes[108] = 0x05; bytes[109] = 0x06
        bytes[116] = 0xFF.toByte(); bytes[117] = 0xFF.toByte()
        bytes[118] = 0xFF.toByte(); bytes[119] = 0xFF.toByte(); bytes[120] = 0xFF.toByte(); bytes[121] = 0xFF.toByte()
        bytes[122] = 0xFF.toByte(); bytes[123] = 0xFF.toByte(); bytes[124] = 0xFF.toByte(); bytes[125] = 0xFF.toByte()
        f.writeBytes(bytes)
        try {
            assertNull(countOf(f))
        } finally { f.delete() }
    }
}