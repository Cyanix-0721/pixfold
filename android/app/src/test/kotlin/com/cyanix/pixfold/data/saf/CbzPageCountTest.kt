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
}