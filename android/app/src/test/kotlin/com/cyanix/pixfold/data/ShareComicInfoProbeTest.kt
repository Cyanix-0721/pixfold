package com.cyanix.pixfold.data

import com.cyanix.pixfold.mergeExportDirProbe
import com.cyanix.pixfold.probeSharedArchiveComicInfo
import com.cyanix.pixfold.domain.comic.comicVolumesFrom
import com.cyanix.pixfold.domain.model.ImageCollection
import com.cyanix.pixfold.domain.model.PreservedXmlElement
import com.cyanix.pixfold.domain.model.SourceItem
import com.cyanix.pixfold.domain.model.Suggestion
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ShareComicInfoProbeTest {

    private val tempDir: File = Files.createTempDirectory("pixfold-share-probe").toFile()

    @After
    fun cleanup() {
        tempDir.deleteRecursively()
    }

    @Test
    fun `probeSharedArchiveComicInfo reads staged file cbz and mergeExportDirProbe preserves it`() {
        val cbz = File(tempDir, "shared.cbz")
        val xml = """
            <?xml version="1.0" encoding="utf-8"?>
            <ComicInfo>
              <Title>共享标题</Title>
              <Summary>简介保留</Summary>
              <Tags>全彩, 短篇</Tags>
              <PageCount>88</PageCount>
              <Pages>
                <Page Image="0" Type="FrontCover" />
              </Pages>
            </ComicInfo>
        """.trimIndent().toByteArray(Charsets.UTF_8)
        FileOutputStream(cbz).use { fos ->
            ZipOutputStream(fos).use { zos ->
                val crc = CRC32().apply { update(xml) }.value
                zos.putNextEntry(ZipEntry("ComicInfo.xml").apply {
                    method = ZipEntry.STORED
                    size = xml.size.toLong()
                    compressedSize = xml.size.toLong()
                    this.crc = crc
                })
                zos.write(xml)
                zos.closeEntry()
            }
        }
        val uri = cbz.toURI().toString()
        val archiveItem = SourceItem(
            id = uri,
            collectionId = "share:b1:arc-0",
            dir = "",
            baseName = "shared",
            ext = "cbz",
            sizeBytes = cbz.length(),
            modifiedEpochMillis = 0L,
            createdEpochMillis = null,
            seed = 1,
            uri = uri,
        )
        val col = ImageCollection(
            id = "share:b1:arc-0",
            name = "shared",
            rootDirName = "shared",
            images = emptyList(),
            packedCbz = archiveItem,
        )
        val base = comicVolumesFrom(listOf(col), "ExportDir", { false }).single()
        val probedSource = probeSharedArchiveComicInfo(
            volumes = listOf(base),
            archiveUriById = mapOf(col.id to uri),
        ).single()

        assertTrue(probedSource.comicInfoProbed)
        assertEquals(listOf("全彩", "短篇"), probedSource.tags)
        assertEquals(listOf("全彩", "短篇"), probedSource.tagsSug.value)
        assertEquals(88, probedSource.sourcePageCount)
        assertEquals(listOf("summary", "pages"), probedSource.extraComicInfoElements.map { it.localName })

        // 模拟导出目录探测返回了一个无标签、无未知元素、无源页数的 SAF 结果。
        val exportProbe = base.copy(
            outputExists = true,
            existingOutputNames = setOf("shared.cbz"),
            packedPageCount = 12,
            tags = emptyList(),
            tagsSug = Suggestion(emptyList(), ""),
            extraComicInfoElements = emptyList(),
            sourcePageCount = null,
            comicInfoProbed = true,
        )
        val merged = mergeExportDirProbe(probedSource, exportProbe)

        assertTrue(merged.outputExists)
        assertEquals(setOf("shared.cbz"), merged.existingOutputNames)
        assertEquals(12, merged.packedPageCount)
        assertEquals(listOf("全彩", "短篇"), merged.tags)
        assertEquals(listOf("全彩", "短篇"), merged.tagsSug.value)
        assertEquals(88, merged.sourcePageCount)
        assertEquals(
            listOf(PreservedXmlElement("summary", probedSource.extraComicInfoElements[0].xml),
                PreservedXmlElement("pages", probedSource.extraComicInfoElements[1].xml)),
            merged.extraComicInfoElements,
        )
        assertTrue(merged.comicInfoProbed)
    }
}
