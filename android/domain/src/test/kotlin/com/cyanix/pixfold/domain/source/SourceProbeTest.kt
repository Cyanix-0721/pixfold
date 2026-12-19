package com.cyanix.pixfold.domain.source

import com.cyanix.pixfold.domain.model.ImageCollection
import com.cyanix.pixfold.domain.model.SourceItem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SourceProbeTest {

    private fun image(collectionId: String, name: String) = SourceItem(
        id = "content://doc/$collectionId/$name",
        collectionId = collectionId,
        dir = "",
        baseName = name.substringBeforeLast('.'),
        ext = name.substringAfterLast('.', "jpg"),
        sizeBytes = 512L,
        modifiedEpochMillis = 10L,
        createdEpochMillis = null,
        seed = name.hashCode(),
        uri = "content://doc/$collectionId/$name",
    )

    private fun archiveItem(id: String, name: String) = SourceItem(
        id = "content://doc/$id",
        collectionId = id,
        dir = id.substringBeforeLast('/', ""),
        baseName = name.substringBeforeLast('.'),
        ext = name.substringAfterLast('.'),
        sizeBytes = 4096L,
        modifiedEpochMillis = 20L,
        createdEpochMillis = null,
        seed = id.hashCode(),
        uri = "content://doc/$id",
    )

    private fun folder(id: String, images: List<String>, seriesKey: String = "") = ImageCollection(
        id = id,
        name = id.substringAfterLast('/'),
        rootDirName = id.substringAfterLast('/'),
        images = images.map { image(id, it) },
        seriesKey = seriesKey,
        seriesName = if (seriesKey.isEmpty()) "" else seriesKey.substringAfterLast('/'),
    )

    private fun zipCollection(id: String, seriesKey: String = "") = ImageCollection(
        id = id,
        name = id.substringAfterLast('/').removeSuffix(".zip"),
        rootDirName = id.substringAfterLast('/').removeSuffix(".zip"),
        images = emptyList(),
        seriesKey = seriesKey,
        seriesName = if (seriesKey.isEmpty()) "" else seriesKey.substringAfterLast('/'),
        sourceZip = archiveItem(id, id.substringAfterLast('/')),
    )

    private fun cbzCollection(id: String, seriesKey: String = "") = ImageCollection(
        id = id,
        name = id.substringAfterLast('/').removeSuffix(".cbz"),
        rootDirName = id.substringAfterLast('/').removeSuffix(".cbz"),
        images = emptyList(),
        seriesKey = seriesKey,
        seriesName = if (seriesKey.isEmpty()) "" else seriesKey.substringAfterLast('/'),
        packedCbz = archiveItem(id, id.substringAfterLast('/')),
    )

    @Test
    fun `isArchiveImageEntry 过滤目录 macOS 元数据 隐藏文件 与非图片`() {
        assertTrue(isArchiveImageEntry("001.jpg"))
        assertTrue(isArchiveImageEntry("vol1/002.JPEG"))
        assertTrue(isArchiveImageEntry("vol1/003.png"))
        assertTrue(isArchiveImageEntry("vol1/004.webp"))
        assertTrue(isArchiveImageEntry("vol1/005.avif"))
        assertTrue(isArchiveImageEntry("./006.gif"))
        assertTrue(isArchiveImageEntry("ch1\\007.jxl"))

        assertFalse(isArchiveImageEntry("vol1/", isDirectory = true))
        assertFalse(isArchiveImageEntry("vol1/"))
        assertFalse(isArchiveImageEntry("vol1\\"))
        assertFalse(isArchiveImageEntry("__MACOSX/001.jpg"))
        assertFalse(isArchiveImageEntry("nested/__MACOSX/._001.jpg"))
        assertFalse(isArchiveImageEntry("._001.jpg"))
        assertFalse(isArchiveImageEntry(".hidden/001.jpg"))
        assertFalse(isArchiveImageEntry(".DS_Store"))
        assertFalse(isArchiveImageEntry(".jpg"))
        assertFalse(isArchiveImageEntry("ComicInfo.xml"))
        assertFalse(isArchiveImageEntry("readme.txt"))
        assertFalse(isArchiveImageEntry("Thumbs.db"))
        assertFalse(isArchiveImageEntry(""))
    }

    @Test
    fun `archiveEntriesToSourceItems 按自然序排序并使用 ArchiveEntryUri 编码`() {
        val archiveUri = "content://doc/series/vol 1.zip"
        val entries = listOf(
            ArchiveEntryInfo("ch1/", 0L, isDirectory = true),
            ArchiveEntryInfo("__MACOSX/._ch1_10.jpg", 120L),
            ArchiveEntryInfo("ComicInfo.xml", 300L),
            ArchiveEntryInfo("ch1/10.jpg", 1000L, modifiedEpochMillis = 30L),
            ArchiveEntryInfo("ch1/2.jpg", 800L, modifiedEpochMillis = 40L),
            ArchiveEntryInfo("ch1/1.png", 900L, modifiedEpochMillis = 50L),
            ArchiveEntryInfo("ch1/003.webp", -1L, modifiedEpochMillis = 60L),
            ArchiveEntryInfo(".hidden.jpg", 50L),
        )

        val items = archiveEntriesToSourceItems("series/vol 1.zip", archiveUri, entries)
        assertEquals(
            listOf("ch1/1.png", "ch1/2.jpg", "ch1/003.webp", "ch1/10.jpg"),
            items.map { it.relPath },
        )
        assertEquals(0L, items[2].sizeBytes)
        assertEquals(800L, items[1].sizeBytes)
        assertEquals(40L, items[1].modifiedEpochMillis)
        assertEquals("ch1", items[1].dir)
        assertEquals("2", items[1].baseName)
        assertEquals("jpg", items[1].ext)
        for (item in items) {
            assertEquals(item.id, item.uri)
            val ref = ArchiveEntryUri.parse(item.uri)
            assertNotNull(ref)
            assertEquals(archiveUri, ref.archiveUri)
            assertEquals(item.relPath, ref.entryPath)
        }
    }

    @Test
    fun `probeCollection 统一处理文件夹 ZIP CBZ 角色与 ComicInfo 状态`() {
        var probeCalls = 0
        val probe = ArchiveIndexProbe { uri ->
            probeCalls++
            when {
                uri.endsWith("root.zip") -> ArchiveIndexResult(
                    entries = listOf(
                        ArchiveEntryInfo("p10.jpg", 100L),
                        ArchiveEntryInfo("p2.jpg", 200L),
                        ArchiveEntryInfo("__MACOSX/._p1.jpg", 10L),
                    ),
                )
                uri.endsWith("series/v1.cbz") -> ArchiveIndexResult(
                    entries = listOf(
                        ArchiveEntryInfo("ComicInfo.xml", 256L),
                        ArchiveEntryInfo("01.jpg", 300L),
                    ),
                )
                uri.endsWith("empty.zip") -> ArchiveIndexResult(entries = emptyList())
                else -> null
            }
        }

        val rootFolder = folder("loose", listOf("01.jpg", "02.jpg"))
        val seriesFolder = folder("系列A/第01卷", listOf("01.jpg"), seriesKey = "系列A")
        val rootZip = zipCollection("root.zip")
        val seriesCbz = cbzCollection("series/v1.cbz", seriesKey = "series")
        val emptyZip = zipCollection("empty.zip")
        val brokenCbz = cbzCollection("broken.cbz")

        val pRootFolder = probeCollection(rootFolder, probe)
        assertEquals(0, probeCalls)
        assertEquals(ProbedSourceKind.Folder, pRootFolder.sourceKind)
        assertEquals(ProbedRole.LooseImages, pRootFolder.role)
        assertEquals(2, pRootFolder.pageCount)
        assertEquals(rootFolder.images.first(), pRootFolder.coverItem)
        assertNull(pRootFolder.hasComicInfo)
        assertFalse(pRootFolder.isMissingComicInfo)
        assertFalse(pRootFolder.probeFailed)

        val pSeriesFolder = probeCollection(seriesFolder, probe)
        assertEquals(ProbedSourceKind.Folder, pSeriesFolder.sourceKind)
        assertEquals(ProbedRole.Series, pSeriesFolder.role)

        val pRootZip = probeCollection(rootZip, probe)
        assertEquals(ProbedSourceKind.Zip, pRootZip.sourceKind)
        assertEquals(ProbedRole.Collection, pRootZip.role)
        assertEquals(2, pRootZip.pageCount)
        assertEquals(listOf("p2.jpg", "p10.jpg"), pRootZip.entries.map { it.fileName })
        assertEquals(pRootZip.entries.first(), pRootZip.coverItem)
        assertEquals(false, pRootZip.hasComicInfo)
        assertTrue(pRootZip.isMissingComicInfo)
        assertFalse(pRootZip.probeFailed)

        val pSeriesCbz = probeCollection(seriesCbz, probe)
        assertEquals(ProbedSourceKind.Cbz, pSeriesCbz.sourceKind)
        assertEquals(ProbedRole.Series, pSeriesCbz.role)
        assertEquals(1, pSeriesCbz.pageCount)
        assertEquals(true, pSeriesCbz.hasComicInfo)
        assertFalse(pSeriesCbz.isMissingComicInfo)

        val pEmptyZip = probeCollection(emptyZip, probe)
        assertEquals(0, pEmptyZip.pageCount)
        assertNull(pEmptyZip.coverItem)
        assertEquals(false, pEmptyZip.hasComicInfo)
        assertTrue(pEmptyZip.isMissingComicInfo)
        assertFalse(pEmptyZip.probeFailed)

        val pBrokenCbz = probeCollection(brokenCbz, probe)
        assertEquals(ProbedSourceKind.Cbz, pBrokenCbz.sourceKind)
        assertNull(pBrokenCbz.pageCount)
        assertNull(pBrokenCbz.coverItem)
        assertNull(pBrokenCbz.hasComicInfo)
        assertFalse(pBrokenCbz.isMissingComicInfo)
        assertTrue(pBrokenCbz.probeFailed)
    }

    @Test
    fun `probeWorkspaceCollections 返回按集合 id 索引的完整映射`() {
        val collections = listOf(
            folder("a", listOf("1.jpg")),
            zipCollection("b.zip"),
            cbzCollection("s/c.cbz", seriesKey = "s"),
        )
        val result = probeWorkspaceCollections(collections) {
            ArchiveIndexResult(entries = listOf(ArchiveEntryInfo("01.jpg", 10L)))
        }
        assertEquals(listOf("a", "b.zip", "s/c.cbz"), result.keys.toList())
        assertEquals(ProbedRole.LooseImages, result.getValue("a").role)
        assertEquals(ProbedRole.Collection, result.getValue("b.zip").role)
        assertEquals(ProbedRole.Series, result.getValue("s/c.cbz").role)
    }
}
