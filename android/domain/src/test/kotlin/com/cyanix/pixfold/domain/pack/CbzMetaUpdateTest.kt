package com.cyanix.pixfold.domain.pack

import java.io.ByteArrayOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * 工作流 C 的纯函数与计划类型。
 *
 * 这里刻意只测**不需要任何 I/O**的部分：条目名判定、条目顺序重排、计划的输入校验。
 * 真正的字节转写在 [CbzMetaRewriterTest]。
 */
class CbzMetaUpdateTest {

    @Test
    fun `isComicInfoEntry ignores case and directory prefix`() {
        assertTrue(isComicInfoEntry("ComicInfo.xml"))
        assertTrue(isComicInfoEntry("comicinfo.xml"))
        assertTrue(isComicInfoEntry("COMICINFO.XML"))
        assertTrue(isComicInfoEntry("meta/ComicInfo.xml"))
        assertFalse(isComicInfoEntry("ComicInfo.xml.bak"))
        assertFalse(isComicInfoEntry("001.jpg"))
    }

    @Test
    fun `rewrittenEntryOrder puts ComicInfo first when it was in the middle`() {
        val old = listOf("001.jpg", "002.jpg", "ComicInfo.xml", "003.jpg")
        assertEquals(
            listOf("ComicInfo.xml", "001.jpg", "002.jpg", "003.jpg"),
            rewrittenEntryOrder(old),
        )
    }

    @Test
    fun `rewrittenEntryOrder drops every case variant of ComicInfo`() {
        val old = listOf("ComicInfo.xml", "001.jpg", "comicinfo.xml")
        assertEquals(listOf("ComicInfo.xml", "001.jpg"), rewrittenEntryOrder(old))
    }

    @Test
    fun `rewrittenEntryOrder works when the archive had no ComicInfo`() {
        assertEquals(
            listOf("ComicInfo.xml", "001.jpg"),
            rewrittenEntryOrder(listOf("001.jpg")),
        )
    }

    @Test
    fun `plan rejects an empty xml and an empty display name`() {
        val ok = CbzMetaUpdatePlan(
            volumeId = "v",
            comicInfoXml = "<x/>",
            targetDisplayName = "a.cbz",
            entryCount = 3,
        )
        assertEquals("v", ok.volumeId)
        assertEquals("a.cbz", ok.targetDisplayName)
        assertEquals(3, ok.entryCount)
        assertTrue(runCatching { ok.copy(comicInfoXml = "") }.isFailure)
        assertTrue(runCatching { ok.copy(targetDisplayName = "") }.isFailure)
    }

    @Test
    fun `meta update outcomes and preflight carry structured counts and byte estimates`() {
        val updated = CbzMetaUpdateOutcome.Updated(entryCount = 12, xmlBytes = 256)
        assertEquals(12, updated.entryCount)
        assertEquals(256, updated.xmlBytes)

        val failedWithDetail = CbzMetaUpdateOutcome.Failed(UpdateFailure.ReadFailed, "truncated")
        assertEquals("truncated", failedWithDetail.detail)
        assertNull(CbzMetaUpdateOutcome.Failed(UpdateFailure.Cancelled).detail)

        val ready = UpdatePreflight.Ready(estimatedReadBytes = 4096L, estimatedWriteBytes = 4608L)
        assertEquals(4096L, ready.estimatedReadBytes)
        assertEquals(4608L, ready.estimatedWriteBytes)

        val noSpace = UpdatePreflight.NoSpace(requiredBytes = 8192L, availableBytes = 1024L)
        assertEquals(8192L, noSpace.requiredBytes)
        assertEquals(1024L, noSpace.availableBytes)
    }

    @Test
    fun `KotlinCbzCodec returns written counts and CbzCodecRegistry supports install and reset`() {
        val pages = listOf(CbzPageEntry("p1", "001.jpg"), CbzPageEntry("p2", "002.jpg"))
        val src = streamingPageByteSource { id -> "data-$id".toByteArray().inputStream() }
        val cbzOut = ByteArrayOutputStream()
        val writtenPages = KotlinCbzCodec.writeStreaming(
            comicInfoXml = "<ComicInfo />",
            pages = pages,
            source = src,
            out = cbzOut,
            timeMillis = 1_700_000_000_000L,
            onPageWritten = { _, _ -> },
        )
        assertEquals(2, writtenPages)

        val rewrittenOut = ByteArrayOutputStream()
        val rewrittenEntries = KotlinCbzCodec.rewrite(
            input = cbzOut.toByteArray().inputStream(),
            out = rewrittenOut,
            comicInfoXml = "<ComicInfo><Title>Updated</Title></ComicInfo>",
            timeMillis = 1_700_000_000_000L,
            spillStore = null,
            onEntryWritten = { _, _ -> },
            shouldStop = { false },
        )
        assertEquals(3, rewrittenEntries)

        val dummy = object : CbzCodec by KotlinCbzCodec {}
        try {
            assertSame(KotlinCbzCodec, CbzCodecRegistry.codec)
            CbzCodecRegistry.install(dummy)
            assertSame(dummy, CbzCodecRegistry.codec)
        } finally {
            CbzCodecRegistry.resetToDefault()
        }
        assertSame(KotlinCbzCodec, CbzCodecRegistry.codec)
    }

    @Test
    fun `isUnsafeZipEntryPath returns false for empty string and safe paths`() {
        assertFalse(isUnsafeZipEntryPath(""))
        assertFalse(isUnsafeZipEntryPath("001.jpg"))
        assertFalse(isUnsafeZipEntryPath("dir/"))
        assertTrue(isUnsafeZipEntryPath("../a.jpg"))
    }
}
