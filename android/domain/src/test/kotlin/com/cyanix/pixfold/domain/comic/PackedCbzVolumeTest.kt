package com.cyanix.pixfold.domain.comic

import com.cyanix.pixfold.domain.bench.buildBatchCbzUpdateSheet
import com.cyanix.pixfold.domain.library.LibraryState
import com.cyanix.pixfold.domain.library.reconcileLibrary
import com.cyanix.pixfold.domain.model.ComicVolume
import com.cyanix.pixfold.domain.model.ImageCollection
import com.cyanix.pixfold.domain.model.MetaField
import com.cyanix.pixfold.domain.model.MetaValue
import com.cyanix.pixfold.domain.model.SourceItem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class PackedCbzVolumeTest {

    private val packed = ImageCollection(
        id = "[青水庵] 子産み島/子産み島2&3.cbz",
        name = "子産み島2&3",
        rootDirName = "子産み島2&3",
        images = emptyList(),
        seriesKey = "[青水庵] 子産み島",
        seriesName = "[青水庵] 子産み島",
        packedCbz = SourceItem(
            id = "content://tree/doc/x",
            collectionId = "[青水庵] 子産み島/子産み島2&3.cbz",
            dir = "",
            baseName = "子産み島2&3",
            ext = "cbz",
            sizeBytes = 1000L,
            modifiedEpochMillis = 5L,
            createdEpochMillis = null,
            seed = 1,
            uri = "content://tree/doc/x",
        ),
    )

    @Test
    fun `packed collection becomes a volume whose cbz file name is the real file name`() {
        val vols = comicVolumesFrom(listOf(packed), "test", OutputExistsProbe { false })
        val v = vols.single()
        assertEquals("子産み島2&3.cbz", v.cbzFileName)
        assertTrue(v.pages.isEmpty())
        assertEquals("[青水庵] 子産み島", v.seriesDir)
        assertEquals("[青水庵] 子産み島", v.outputDir)
        assertEquals(0, v.pageCount)
    }

    @Test
    fun `applyPackedPageCounts fills the count only for volumes without pages`() {
        val vol = comicVolumesFrom(listOf(packed), "test", OutputExistsProbe { false }).single()
        val filled = applyPackedPageCounts(listOf(vol)) { 42 }.single()
        assertEquals(42, filled.pageCount)
        assertEquals(42, filled.packedPageCount)
    }

    @Test
    fun `applyPackedPageCounts leaves unknown as unknown`() {
        val vol = comicVolumesFrom(listOf(packed), "test", OutputExistsProbe { false }).single()
        val same = applyPackedPageCounts(listOf(vol)) { null }.single()
        assertEquals(0, same.pageCount)
        assertEquals(null, same.packedPageCount)
    }

    @Test
    fun `sourceZip collection is excluded until images are probed and keeps cbz output name`() {
        val zipCollection = ImageCollection(
            id = "系列A/第02卷.zip",
            name = "第02卷",
            rootDirName = "第02卷",
            images = emptyList(),
            seriesKey = "系列A",
            seriesName = "系列A",
            sourceZip = SourceItem(
                id = "content://tree/doc/z",
                collectionId = "系列A/第02卷.zip",
                dir = "系列A",
                baseName = "第02卷",
                ext = "zip",
                sizeBytes = 2000L,
                modifiedEpochMillis = 9L,
                createdEpochMillis = null,
                seed = 2,
                uri = "content://tree/doc/z",
            ),
        )
        val unprobed = comicVolumesFrom(listOf(zipCollection), "test", OutputExistsProbe { false }).single()
        assertEquals(false, unprobed.included)
        assertTrue(unprobed.pages.isEmpty())
        assertTrue(unprobed.cbzFileName.endsWith(".cbz"))
        assertEquals("系列A", unprobed.outputDir)

        val probedPage = SourceItem(
            id = "pixfold-archive://entry?archive=z&path=001.jpg",
            collectionId = zipCollection.id,
            dir = "",
            baseName = "001",
            ext = "jpg",
            sizeBytes = 500L,
            modifiedEpochMillis = 9L,
            createdEpochMillis = null,
            seed = 3,
            uri = "pixfold-archive://entry?archive=z&path=001.jpg",
        )
        val probed = comicVolumesFrom(
            listOf(zipCollection.copy(images = listOf(probedPage))),
            "test",
            OutputExistsProbe { false },
        ).single()
        assertEquals(true, probed.included)
        assertEquals(1, probed.pages.size)
        assertEquals(2, probed.volume)
        assertEquals(2, probed.volumeSug.value)
        assertTrue(probed.volumeSug.source.isNotEmpty())
        assertEquals(null, probed.writerSug.value)
        assertEquals(null, probed.dirWriterSug.value)
        assertEquals("", probed.writerSug.source)
    }

    @Test
    fun `archive volume extracts writer from series when present and from own name for single volume`() {
        // 系列归档：作者从系列目录 `[青水庵] 子産み島` 提取，卷号缺失
        val seriesVol = comicVolumesFrom(listOf(packed), "test", OutputExistsProbe { true }).single()
        assertEquals("青水庵", seriesVol.writerSug.value)
        assertEquals("青水庵", seriesVol.dirWriterSug.value)
        assertTrue(seriesVol.writerSug.source.isNotEmpty())
        assertTrue(seriesVol.dirWriterSug.source.isNotEmpty())
        assertEquals(null, seriesVol.volume)
        assertEquals(null, seriesVol.volumeSug.value)
        assertEquals("", seriesVol.volumeSug.source)
        assertEquals(true, seriesVol.outputExists)

        // 系列归档但系列目录无作者前缀、归档名带作者前缀 ⇒ 仍以系列目录为准（无作者建议）
        val seriesNoAuthor = packed.copy(
            id = "普通系列/[内层作者] 第05卷.cbz",
            name = "[内层作者] 第05卷",
            seriesKey = "普通系列",
            seriesName = "普通系列",
        )
        val seriesNoAuthorVol = comicVolumesFrom(listOf(seriesNoAuthor), "test", OutputExistsProbe { false }).single()
        assertEquals(null, seriesNoAuthorVol.writerSug.value)
        assertEquals(null, seriesNoAuthorVol.dirWriterSug.value)
        assertEquals(5, seriesNoAuthorVol.volume)
        assertEquals(5, seriesNoAuthorVol.volumeSug.value)

        // 单本归档（无系列）：作者从归档自身名提取，输出目录回退工作区根
        val singleArchive = packed.copy(
            id = "[单本画师] 短篇集 第03卷.cbz",
            name = "[单本画师] 短篇集 第03卷",
            seriesKey = "",
            seriesName = "",
            packedCbz = packed.packedCbz!!.copy(baseName = "[单本画师] 短篇集 第03卷"),
        )
        val singleVol = comicVolumesFrom(listOf(singleArchive), "rootDir", OutputExistsProbe { false }).single()
        assertEquals("单本画师", singleVol.writerSug.value)
        assertEquals("单本画师", singleVol.dirWriterSug.value)
        assertTrue(singleVol.writerSug.source.isNotEmpty())
        assertEquals(3, singleVol.volume)
        assertEquals(3, singleVol.volumeSug.value)
        assertEquals("rootDir", singleVol.outputDir)
        assertEquals("[单本画师] 短篇集 第03卷.cbz", singleVol.cbzFileName)
    }

    @Test
    fun `applyPackedPageCounts skips volumes that already have pages or packedPageCount`() {
        var calls = 0
        val alreadyCounted = comicVolumesFrom(listOf(packed), "test", OutputExistsProbe { false })
            .single()
            .copy(packedPageCount = 15)
        val withPages = alreadyCounted.copy(
            packedPageCount = null,
            pages = listOf(packed.packedCbz!!),
        )
        val result = applyPackedPageCounts(listOf(alreadyCounted, withPages)) {
            calls++
            99
        }
        assertEquals(0, calls)
        assertEquals(15, result[0].packedPageCount)
        assertEquals(null, result[1].packedPageCount)
    }

    @Test
    fun `packed cbz keeps immutable sourceCbzFileName after editing cbzFileName across batch update and reconcile`() {
        val fresh = comicVolumesFrom(listOf(packed), "test", OutputExistsProbe { false }).single()
        assertEquals("子産み島2&3.cbz", fresh.sourceCbzFileName)
        assertEquals("子産み島2&3.cbz", fresh.existingCbzFileName)

        val edited = setMetaValue(fresh, MetaField.CbzName, MetaValue.Text("998855.cbz"))
        assertEquals("998855.cbz", edited.cbzFileName)
        assertEquals("子産み島2&3.cbz", edited.sourceCbzFileName)
        assertEquals("子産み島2&3.cbz", edited.existingCbzFileName)

        val sheet = buildBatchCbzUpdateSheet(listOf(edited))
        assertEquals("子産み島2&3.cbz", sheet.entries.single().plan.targetDisplayName)

        val reconciled = reconcileLibrary(
            previous = LibraryState(rootPath = "test", volumes = listOf(edited), activeVolumeId = edited.id),
            scanned = listOf(fresh),
        ).volumes.single()
        assertEquals("998855.cbz", reconciled.cbzFileName)
        assertEquals("子産み島2&3.cbz", reconciled.sourceCbzFileName)
        assertEquals("子産み島2&3.cbz", reconciled.existingCbzFileName)
    }
}