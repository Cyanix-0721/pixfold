package com.cyanix.pixfold.data

import android.content.Context
import androidx.core.net.toUri
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.cyanix.pixfold.ActivityRouteContent
import com.cyanix.pixfold.createDefaultPixFoldSession
import com.cyanix.pixfold.domain.bench.ActivityKind
import com.cyanix.pixfold.domain.bench.createActivityRecord
import com.cyanix.pixfold.domain.comic.ComicInfo
import com.cyanix.pixfold.domain.comic.ComicInfoData
import com.cyanix.pixfold.domain.comic.ExistingComicInfoProbe
import com.cyanix.pixfold.domain.comic.OutputExistsProbe
import com.cyanix.pixfold.domain.comic.comicVolumesFrom
import com.cyanix.pixfold.domain.comic.parseComicInfo
import com.cyanix.pixfold.domain.comic.setMetaValue
import com.cyanix.pixfold.domain.model.ImageCollection
import com.cyanix.pixfold.domain.model.MetaField
import com.cyanix.pixfold.domain.model.MetaValue
import com.cyanix.pixfold.domain.model.PreservedXmlElement
import com.cyanix.pixfold.domain.model.SourceItem
import com.cyanix.pixfold.domain.pack.CbzMetaUpdateOutcome
import com.cyanix.pixfold.domain.pack.CbzMetaUpdatePlan
import com.cyanix.pixfold.domain.pack.CbzMetaUpdater
import com.cyanix.pixfold.domain.pack.UpdateFailure
import com.cyanix.pixfold.domain.pack.UpdatePreflight
import com.cyanix.pixfold.domain.plan.ExecEntry
import com.cyanix.pixfold.domain.plan.ExecKind
import com.cyanix.pixfold.domain.plan.ExecOutcome
import com.cyanix.pixfold.domain.plan.ExecutionReport
import com.cyanix.pixfold.domain.text.Msg
import com.cyanix.pixfold.domain.text.TextKey
import com.cyanix.pixfold.mergeExportDirProbe
import com.cyanix.pixfold.probeAndReconcileVolumes
import com.cyanix.pixfold.probeSharedArchiveComicInfo
import com.cyanix.pixfold.ui.PixFoldNativeTestHost
import com.cyanix.pixfold.ui.bench.TAG_ACTIVITY_RETRY_FAILED
import kotlinx.coroutines.Dispatchers
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * r14 端到端探测与增量对账防覆盖回归测试。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "zh-rCN-w361dp-h794dp-560dpi")
class R14EndToEndProbeTest {

    @get:Rule
    val rule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val tempDir: File = Files.createTempDirectory("pixfold-r14-e2e").toFile()

    @After
    fun cleanup() {
        tempDir.deleteRecursively()
    }

    @Test
    fun `probeAndReconcileVolumes preserves user edits while adopting disk preserved xml and pageCount`() {
        val c1 = cbzCol("e2e-edited", "Vol01")
        val c2 = cbzCol("e2e-fresh", "Vol02")
        val base = comicVolumesFrom(listOf(c1, c2), "Root", { true })
        val editedVol = setMetaValue(
            setMetaValue(base[0], MetaField.Series, MetaValue.Text("新系列")),
            MetaField.Tags,
            MetaValue.Tags(listOf("新标签")),
        ).copy(comicInfoProbed = false)
        val uneditedVol = base[1].copy(comicInfoProbed = false)

        val diskData = ComicInfoData(
            title = "磁盘标题",
            series = "磁盘旧系列",
            tags = listOf("磁盘标签"),
            pageCount = 55,
            extraElements = listOf(
                PreservedXmlElement("summary", "<Summary>保留摘要</Summary>"),
                PreservedXmlElement("pages", "<Pages><Page Image=\"0\" /></Pages>"),
            ),
        )
        val result = probeAndReconcileVolumes(
            context = context,
            treeUri = "content://com.cyanix.test/tree/root".toUri(),
            rootDisplayName = "Root",
            volumes = listOf(editedVol, uneditedVol),
            outputExistsProbe = OutputExistsProbe { true },
            existingComicInfoProbe = ExistingComicInfoProbe { diskData },
        )

        val rEdited = result[0]
        assertTrue(rEdited.comicInfoProbed)
        assertEquals("新系列", rEdited.series)
        assertEquals(listOf("新标签"), rEdited.tags)
        assertEquals(55, rEdited.sourcePageCount)
        assertEquals(listOf("summary", "pages"), rEdited.extraComicInfoElements.map { it.localName })

        val rFresh = result[1]
        assertTrue(rFresh.comicInfoProbed)
        assertEquals("磁盘标题", rFresh.title)
        assertEquals("磁盘旧系列", rFresh.series)
        assertEquals(listOf("磁盘标签"), rFresh.tags)
        assertEquals(55, rFresh.sourcePageCount)
        assertEquals(listOf("summary", "pages"), rFresh.extraComicInfoElements.map { it.localName })
    }

    @Test
    fun `ActivityRouteContent UpdateMetadata retry probes unprobed volume without wiping user edits`() {
        val col = cbzCol("e2e-retry", "RetryVol")
        val baseVol = comicVolumesFrom(listOf(col), "Root", { true }).single()
        val editedUnprobed = setMetaValue(baseVol, MetaField.Series, MetaValue.Text("用户改过的系列"))
            .copy(comicInfoProbed = false)

        val record = createActivityRecord(
            id = "act-retry-1",
            kind = ActivityKind.UpdateMetadata,
            timestampEpochMs = 1_798_500_000_000L,
            workspaceName = "Root",
            workspaceTreeUri = "content://com.cyanix.test/tree/root",
            report = ExecutionReport(
                kind = ExecKind.Package,
                entries = listOf(
                    ExecEntry(
                        id = col.id,
                        label = "RetryVol.cbz",
                        outcome = ExecOutcome.Failed,
                        reason = Msg(TextKey.PackFailWrite, listOf("io error")),
                    ),
                ),
            ),
        )
        var capturedXml: String? = null
        val updater = object : CbzMetaUpdater {
            override fun targetExists(volume: com.cyanix.pixfold.domain.model.ComicVolume): Boolean = true
            override fun preflight(
                plan: CbzMetaUpdatePlan,
                volume: com.cyanix.pixfold.domain.model.ComicVolume,
            ): UpdatePreflight = UpdatePreflight.Unknown

            override fun update(
                plan: CbzMetaUpdatePlan,
                volume: com.cyanix.pixfold.domain.model.ComicVolume,
                shouldStop: () -> Boolean,
                onProgress: (Int, Int) -> Unit,
            ): CbzMetaUpdateOutcome {
                capturedXml = plan.comicInfoXml
                return CbzMetaUpdateOutcome.Updated(entryCount = 2, xmlBytes = plan.comicInfoXml.length)
            }
        }
        val session = createDefaultPixFoldSession(context = context)
        var retriedCalled = false

        try {
            rule.setContent {
                PixFoldNativeTestHost {
                    ActivityRouteContent(
                        context = context,
                        records = listOf(record),
                        initialRecordId = record.id,
                        currentTreeUri = "content://com.cyanix.test/tree/root".toUri(),
                        currentWorkspaceLabel = "Root",
                        organizeCollections = emptyList(),
                        libraryVolumes = listOf(editedUnprobed),
                        activeSession = session,
                        resolvedMetaUpdater = updater,
                        outputExistsProbe = OutputExistsProbe { true },
                        existingComicInfoProbe = ExistingComicInfoProbe {
                            ComicInfoData(
                                title = "原标题",
                                series = "磁盘旧系列",
                                tags = listOf("原包标签"),
                                pageCount = 66,
                                extraElements = listOf(
                                    PreservedXmlElement("summary", "<Summary>原简介</Summary>"),
                                    PreservedXmlElement("pages", "<Pages><Page Image=\"0\" Type=\"FrontCover\" /></Pages>"),
                                ),
                            )
                        },
                        probeDispatcher = Dispatchers.Unconfined,
                        onMarkUndone = { _, _ -> },
                        onAppendRetried = { target, _ ->
                            retriedCalled = true
                            target
                        },
                        onRefreshAfterMutation = {},
                        onBack = {},
                    )
                }
            }
            rule.waitForIdle()
            rule.onNodeWithTag(TAG_ACTIVITY_RETRY_FAILED).performClick()
            rule.waitUntil(timeoutMillis = 5_000L) { capturedXml != null }
            rule.waitForIdle()

            val xml = requireNotNull(capturedXml)
            assertTrue("retried report should be appended", retriedCalled)
            assertTrue(xml.contains("<Series>用户改过的系列</Series>"))
            assertTrue(xml.contains("<Tags>原包标签</Tags>"))
            assertTrue(xml.contains("<Summary>原简介</Summary>"))
            assertTrue(xml.contains("<Pages>"))
            assertTrue(xml.contains("<PageCount>66</PageCount>"))
        } finally {
            session.close()
        }
    }

    @Test
    fun `staged file cbz with namespace prefix CDATA tags pageCount and pages round trips across mergeExportDirProbe`() {
        val cbz = File(tempDir, "shared_ns.cbz")
        val rawXml = """
            <?xml version="1.0" encoding="utf-8"?>
            <ci:ComicInfo xmlns:ci="urn:x">
              <ci:Title>分享卷</ci:Title>
              <Summary><![CDATA[a<b]]></Summary>
              <Tags>全彩, 短篇</Tags>
              <PageCount>77</PageCount>
              <Pages>
                <Page Image="0" />
              </Pages>
              <ci:Custom attr="1">ok</ci:Custom>
            </ci:ComicInfo>
        """.trimIndent().toByteArray(Charsets.UTF_8)
        FileOutputStream(cbz).use { fos ->
            ZipOutputStream(fos).use { zos ->
                val crc = CRC32().apply { update(rawXml) }.value
                zos.putNextEntry(ZipEntry("ComicInfo.xml").apply {
                    method = ZipEntry.STORED
                    size = rawXml.size.toLong()
                    compressedSize = rawXml.size.toLong()
                    this.crc = crc
                })
                zos.write(rawXml)
                zos.closeEntry()
            }
        }
        val uri = cbz.toURI().toString()
        val col = ImageCollection(
            id = "share:e2e:arc-0",
            name = "shared_ns",
            rootDirName = "shared_ns",
            images = emptyList(),
            packedCbz = SourceItem(uri, "share:e2e:arc-0", "", "shared_ns", "cbz", cbz.length(), 0L, null, 1, uri = uri),
        )
        val base = comicVolumesFrom(listOf(col), "ExportDir", { false }).single()
        val probed = probeSharedArchiveComicInfo(listOf(base), mapOf(col.id to uri)).single()
        val exportDirProbe = base.copy(outputExists = true, existingOutputNames = setOf("shared_ns.cbz"), packedPageCount = 12)
        val merged = mergeExportDirProbe(probed, exportDirProbe)

        val rebuilt = ComicInfo.build(merged)
        assertTrue(rebuilt.contains("<Title>分享卷</Title>"))
        assertTrue(rebuilt.contains("<![CDATA[a<b]]>"))
        assertTrue(rebuilt.contains("<Tags>全彩, 短篇</Tags>"))
        assertTrue("packedPageCount=12 应优先于 sourcePageCount=77", rebuilt.contains("<PageCount>12</PageCount>"))
        assertTrue(rebuilt.contains("<Pages>"))
        assertTrue(rebuilt.contains("xmlns:ci=\"urn:x\""))
        assertTrue(rebuilt.contains("<ci:Custom"))

        val mergedNoPackedCount = mergeExportDirProbe(
            probed,
            base.copy(outputExists = true, existingOutputNames = setOf("shared_ns.cbz"), packedPageCount = null),
        )
        assertTrue(
            "packedPageCount 为 null 时应回落保留 sourcePageCount=77",
            ComicInfo.build(mergedNoPackedCount).contains("<PageCount>77</PageCount>"),
        )

        val reparsed = parseComicInfo(rebuilt)
        assertEquals("分享卷", reparsed?.title)
        assertEquals(listOf("全彩", "短篇"), reparsed?.tags)
        assertEquals(12, reparsed?.pageCount)
        assertEquals(listOf("summary", "pages", "custom"), reparsed?.extraElements?.map { it.localName })
    }

    private fun cbzCol(id: String, name: String): ImageCollection = ImageCollection(
        id = id,
        name = name,
        rootDirName = name,
        images = emptyList(),
        packedCbz = SourceItem("content://test/$id.cbz", id, "Series", name, "cbz", 200L, 100L, null, 1, uri = "content://test/$id.cbz"),
    )
}
