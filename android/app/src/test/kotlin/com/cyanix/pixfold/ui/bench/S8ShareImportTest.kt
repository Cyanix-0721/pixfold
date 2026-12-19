package com.cyanix.pixfold.ui.bench

import android.content.ClipData
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.cyanix.pixfold.PixFoldApp
import com.cyanix.pixfold.data.clearShareIntentExtras
import com.cyanix.pixfold.data.extractShareRequest
import com.cyanix.pixfold.data.saf.SafArchiveReader
import com.cyanix.pixfold.data.saf.SafPageBytes
import com.cyanix.pixfold.domain.bench.ShareImportPlan
import com.cyanix.pixfold.domain.bench.SharedIncomingItem
import com.cyanix.pixfold.domain.bench.buildShareImportPlan
import com.cyanix.pixfold.domain.settings.InMemorySettingsStore
import com.cyanix.pixfold.domain.settings.PixFoldSettings
import com.cyanix.pixfold.domain.model.SourceItem
import com.cyanix.pixfold.domain.source.ArchiveEntryInfo
import com.cyanix.pixfold.domain.source.ArchiveEntryUri
import com.cyanix.pixfold.domain.source.ArchiveIndexProbe
import com.cyanix.pixfold.domain.source.ArchiveIndexResult
import com.cyanix.pixfold.domain.source.LoadResult
import com.cyanix.pixfold.domain.source.RememberResult
import com.cyanix.pixfold.domain.source.WorkspaceEntry
import com.cyanix.pixfold.domain.source.WorkspaceHandle
import com.cyanix.pixfold.domain.source.WorkspaceSource
import com.cyanix.pixfold.ui.PixFoldUiTestDefaults
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * S8 分享入口交互与平台层单元测试（**严禁**加 `@GraphicsMode(NATIVE)`，避免污染 `CbzCodecContractTest`）。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = PixFoldUiTestDefaults.QUALIFIER_ZH_PHONE)
class S8ShareImportTest {

    @get:Rule
    val rule = createComposeRule()

    private val emptyWorkspaceSource = object : WorkspaceSource {
        override fun workspaces(): List<WorkspaceEntry> = emptyList()
        override fun rememberWorkspace(handle: WorkspaceHandle): RememberResult =
            RememberResult.RejectedAllPinned
        override fun forgetWorkspace(treeUri: String) = Unit
        override fun setPinned(treeUri: String, pinned: Boolean) = Unit
        override fun moveWorkspace(from: Int, to: Int) = Unit
        override fun persistentGrants(): Set<String> = emptySet()
        override fun loadCollections(handle: WorkspaceHandle): LoadResult = LoadResult.Success(emptyList())
        override fun readBytes(item: SourceItem): ByteArray? = null
    }

    @Test
    fun singleCbzShare_bypasses_home_shows_banner_probes_pages_and_consumes_once() {
        var handledCount = 0
        var probeCalls = 0
        val plan = buildShareImportPlan(
            items = listOf(
                SharedIncomingItem("file:///cache/umibe_01.cbz", "海辺の記録 01.cbz", "*/*", 1024L),
            ),
            sourceAppLabel = "QQ",
            batchId = "t1",
        ) as ShareImportPlan.DirectArchiveWorkbench
        val probe = ArchiveIndexProbe {
            probeCalls++
            ArchiveIndexResult(
                entries = listOf(
                    ArchiveEntryInfo("001.jpg", 1200L),
                    ArchiveEntryInfo("002.jpg", 1300L),
                ),
                hasComicInfo = false,
            )
        }

        rule.setContent {
            PixFoldApp(
                store = InMemorySettingsStore(PixFoldSettings()),
                workspaceSource = emptyWorkspaceSource,
                archiveIndexProbe = probe,
                incomingSharePlan = plan,
                onIncomingSharePlanHandled = { handledCount++ },
            )
        }
        rule.waitForIdle()

        rule.onNodeWithTag(TAG_WORKBENCH_ROOT).assertIsDisplayed()
        rule.onNodeWithTag(TAG_SHARE_BANNER).assertIsDisplayed()
        assertTrue(rule.onAllNodesWithText("QQ", substring = true).fetchSemanticsNodes().isNotEmpty())
        assertTrue(rule.onAllNodesWithText("只读", substring = true).fetchSemanticsNodes().isNotEmpty())
        assertEquals(1, handledCount)
        assertTrue(probeCalls >= 1)
    }

    @Test
    fun multiArchiveShare_shows_received_count_and_opens_selected_book() {
        val plan = buildShareImportPlan(
            items = listOf(
                SharedIncomingItem("file:///cache/1.cbz", "BookOne.cbz", "application/vnd.comicbook+zip", 10_000L),
                SharedIncomingItem("file:///cache/2.zip", "BookTwo.zip", "application/zip", 20_000L),
                SharedIncomingItem("file:///cache/3.cbz", "BookThree.cbz", "*/*", 30_000L),
            ),
            sourceAppLabel = "微信",
            batchId = "t2",
        ) as ShareImportPlan.MultiArchivePicker
        val secondId = plan.collections[1].id

        rule.setContent {
            PixFoldApp(
                store = InMemorySettingsStore(PixFoldSettings()),
                workspaceSource = emptyWorkspaceSource,
                archiveIndexProbe = ArchiveIndexProbe {
                    ArchiveIndexResult(listOf(ArchiveEntryInfo("001.jpg", 500L)), hasComicInfo = true)
                },
                incomingSharePlan = plan,
            )
        }
        rule.waitForIdle()

        rule.onNodeWithTag(TAG_SHARE_LANDING_ROOT).assertIsDisplayed()
        rule.onNodeWithText("收到 3 本").assertIsDisplayed()
        rule.onNodeWithTag(shareBookRowTag(secondId)).performClick()
        rule.waitForIdle()

        rule.onNodeWithTag(TAG_WORKBENCH_ROOT).assertIsDisplayed()
        rule.onNodeWithTag(TAG_SHARE_BANNER).assertIsDisplayed()
        assertTrue(rule.onAllNodesWithText("BookTwo", substring = true).fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    fun looseImagesShare_opens_workbench_directly_with_source_banner() {
        val plan = buildShareImportPlan(
            items = listOf(
                SharedIncomingItem("file:///cache/a.jpg", "IMG_001.jpg", "image/jpeg", 500L),
                SharedIncomingItem("file:///cache/b.png", "IMG_002.png", "image/png", 600L),
            ),
            sourceAppLabel = "相册",
            batchId = "t3",
            looseCollectionName = "分享散图",
        )

        rule.setContent {
            PixFoldApp(
                store = InMemorySettingsStore(PixFoldSettings()),
                workspaceSource = emptyWorkspaceSource,
                incomingSharePlan = plan,
            )
        }
        rule.waitForIdle()

        rule.onNodeWithTag(TAG_WORKBENCH_ROOT).assertIsDisplayed()
        rule.onNodeWithTag(TAG_SHARE_BANNER).assertIsDisplayed()
        assertTrue(rule.onAllNodesWithText("相册", substring = true).fetchSemanticsNodes().isNotEmpty())
        assertTrue(rule.onAllNodesWithText("分享散图", substring = true).fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    fun unsupportedShare_shows_saf_hint_and_returns_to_home() {
        val plan = buildShareImportPlan(
            items = listOf(
                SharedIncomingItem("file:///cache/notes.pdf", "notes.pdf", "application/pdf", 1200L),
            ),
            sourceAppLabel = "Files",
        )

        rule.setContent {
            PixFoldApp(
                store = InMemorySettingsStore(PixFoldSettings()),
                workspaceSource = emptyWorkspaceSource,
                incomingSharePlan = plan,
            )
        }
        rule.waitForIdle()

        rule.onNodeWithTag(TAG_SHARE_UNSUPPORTED).assertIsDisplayed()
        assertTrue(rule.onAllNodesWithText("SAF", substring = true).fetchSemanticsNodes().isNotEmpty())
        rule.onNodeWithTag(TAG_SHARE_OPEN_HOME).performClick()
        rule.waitForIdle()

        rule.onNodeWithTag(TAG_BENCH_ROOT).assertIsDisplayed()
    }

    @Test
    fun shareIntentParser_handles_send_multiple_clipdata_and_clear() {
        val uriA = Uri.parse("content://example.provider/a.cbz")
        val uriB = Uri.parse("content://example.provider/b.zip")

        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "*/*"
            putExtra(Intent.EXTRA_STREAM, uriA)
        }
        val single = extractShareRequest(sendIntent, referrerPackage = "com.tencent.mobileqq") { "QQ" }
        assertNotNull(single)
        assertEquals(listOf(uriA), single.uris)
        assertEquals("QQ", single.sourceAppLabel)

        clearShareIntentExtras(sendIntent)
        assertNull(sendIntent.action)
        assertNull(sendIntent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java))
        assertNull(extractShareRequest(sendIntent))

        val multiIntent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = "image/*"
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, arrayListOf(uriA, uriB, uriA))
        }
        val multi = extractShareRequest(multiIntent)
        assertNotNull(multi)
        assertEquals(listOf(uriA, uriB), multi.uris)

        val clipOnlyIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/zip"
            clipData = ClipData.newRawUri("shared", uriB)
        }
        val fromClip = extractShareRequest(clipOnlyIntent)
        assertNotNull(fromClip)
        assertEquals(listOf(uriB), fromClip.uris)

        val mainIntent = Intent(Intent.ACTION_MAIN)
        assertNull(extractShareRequest(mainIntent))
    }

    @Test
    fun safArchiveReader_and_pageBytes_read_file_scheme_cbz_and_image_accurately() {
        val context = RuntimeEnvironment.getApplication()
        val tempDir = File(context.cacheDir, "s8_file_uri_test_${System.nanoTime()}").apply { mkdirs() }
        try {
            val cbzFile = File(tempDir, "sample.cbz")
            val page1Bytes = byteArrayOf(0x01, 0x02, 0x03, 0x04)
            val page2Bytes = byteArrayOf(0x10, 0x20, 0x30)
            ZipOutputStream(FileOutputStream(cbzFile)).use { zos ->
                zos.putNextEntry(ZipEntry("001.jpg"))
                zos.write(page1Bytes)
                zos.closeEntry()
                zos.putNextEntry(ZipEntry("002.jpg"))
                zos.write(page2Bytes)
                zos.closeEntry()
            }
            val fileUri = Uri.fromFile(cbzFile)
            val reader = SafArchiveReader(context)
            val index = reader.indexOf(fileUri)
            assertNotNull(index)
            assertEquals(listOf("001.jpg", "002.jpg"), index.entries.map { it.name })

            val entryUri = ArchiveEntryUri.encode(fileUri.toString(), "001.jpg")
            val pageBytes = SafPageBytes(context)
            assertContentEquals(page1Bytes, pageBytes.bytesOf(entryUri))
            assertContentEquals(page1Bytes, pageBytes.openStream(entryUri)?.use { it.readBytes() })

            val looseFile = File(tempDir, "loose.jpg").apply { writeBytes(page2Bytes) }
            val looseUri = Uri.fromFile(looseFile).toString()
            assertContentEquals(page2Bytes, pageBytes.bytesOf(looseUri))
            assertContentEquals(page2Bytes, pageBytes.openStream(looseUri)?.use { it.readBytes() })
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
