package com.cyanix.pixfold.domain.source

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 已打包 CBZ 卷的扫描规则（2026-12-16）：`<系列>/<单本>.cbz`（无反嵌套）是正常素材形态。
 */
class PackedCbzCollectTest {

    private fun cbz(path: String, mime: String = "application/zip") = SourceDoc(
        documentUri = "content://tree/doc/$path",
        displayName = path.substringAfterLast('/'),
        mimeType = mime,
        sizeBytes = 1000L,
        lastModifiedEpochMillis = 5L,
        relPath = path,
    )

    private fun img(path: String) = SourceDoc(
        documentUri = "content://tree/doc/$path",
        displayName = path.substringAfterLast('/'),
        mimeType = "image/jpeg",
        sizeBytes = 100L,
        lastModifiedEpochMillis = 5L,
        relPath = path,
    )

    private fun zip(path: String, mime: String = "application/zip") = SourceDoc(
        documentUri = "content://tree/doc/$path",
        displayName = path.substringAfterLast('/'),
        mimeType = mime,
        sizeBytes = 2000L,
        lastModifiedEpochMillis = 7L,
        relPath = path,
    )

    @Test
    fun `a folder of cbz files yields one packed collection per cbz`() {
        val cols = collectionsFrom(
            "test",
            listOf(
                cbz("[青水庵] 子産み島/子産み島2&3.cbz"),
                cbz("[青水庵] 子産み島/子産み島~週7で産めるメスたち~.cbz"),
            ),
        )
        assertEquals(2, cols.size)
        assertTrue(cols.all { it.isPackedCbz })
        assertTrue(cols.all { it.images.isEmpty() })
        assertEquals(
            listOf("[青水庵] 子産み島", "[青水庵] 子産み島"),
            cols.map { it.seriesName },
        )
        assertEquals(
            listOf("子産み島2&3", "子産み島~週7で産めるメスたち~"),
            cols.map { it.name },
        )
    }

    @Test
    fun `cbz is recognised by file suffix not by mime`() {
        val cols = collectionsFrom("test", listOf(cbz("a/b.cbz", mime = "application/octet-stream")))
        assertEquals(1, cols.size)
        assertNotNull(cols.single().packedCbz)
    }

    @Test
    fun `images and cbz can coexist in one workspace`() {
        val cols = collectionsFrom("test", listOf(img("book/001.jpg"), cbz("book2/v.cbz")))
        assertEquals(2, cols.size)
        assertEquals(1, cols.count { it.isPackedCbz })
        assertEquals(1, cols.count { !it.isPackedCbz })
    }

    @Test
    fun `a cbz in the workspace root has no series`() {
        val cols = collectionsFrom("test", listOf(cbz("solo.cbz")))
        assertEquals(1, cols.size)
        assertEquals("", cols.single().seriesName)
        assertEquals("", cols.single().seriesKey)
        assertTrue(cols.single().isArchive)
        assertFalse(cols.single().isZipArchive)
        assertEquals(cols.single().packedCbz, cols.single().archiveItem)
    }

    @Test
    fun `zip files are collected as archive collections alongside images and cbz in natural order`() {
        val cols = collectionsFrom(
            "test",
            listOf(
                img("book/001.jpg"),
                cbz("s/v10.cbz"),
                zip("s/v2.ZIP", mime = "application/octet-stream"),
                zip("solo.zip"),
            ),
        )
        assertEquals(listOf("book", "s/v2.ZIP", "s/v10.cbz", "solo.zip"), cols.map { it.id })

        val v2 = cols[1]
        assertTrue(v2.isZipArchive)
        assertTrue(v2.isArchive)
        assertFalse(v2.isPackedCbz)
        assertNull(v2.packedCbz)
        assertNotNull(v2.sourceZip)
        assertEquals(v2.sourceZip, v2.archiveItem)
        assertEquals("v2", v2.name)
        assertEquals("s", v2.seriesKey)
        assertEquals("s", v2.seriesName)
        assertTrue(v2.images.isEmpty())

        val soloZip = cols[3]
        assertTrue(soloZip.isZipArchive)
        assertEquals("", soloZip.seriesKey)
        assertEquals("", soloZip.seriesName)
        assertEquals("solo", soloZip.name)
    }
}