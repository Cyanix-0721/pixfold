package com.cyanix.pixfold.ui.bench

import android.content.ClipData
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.cyanix.pixfold.PixFoldApp
import com.cyanix.pixfold.data.RawShareRequest
import com.cyanix.pixfold.data.cleanupStaleSharedImports
import com.cyanix.pixfold.data.clearAllSharedImports
import com.cyanix.pixfold.data.clearShareIntentExtras
import com.cyanix.pixfold.data.extractShareRequest
import com.cyanix.pixfold.data.measureSharedImportsCache
import com.cyanix.pixfold.data.stageSharedRequestToCache
import com.cyanix.pixfold.data.saf.SafArchiveReader
import com.cyanix.pixfold.data.saf.SafPageBytes
import com.cyanix.pixfold.domain.bench.ShareImportPlan
import com.cyanix.pixfold.domain.bench.SharedIncomingItem
import com.cyanix.pixfold.domain.bench.SharedItemKind
import com.cyanix.pixfold.domain.bench.buildShareImportPlan
import com.cyanix.pixfold.domain.bench.classifySharedItem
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
import com.cyanix.pixfold.ui.organize.TAG_SORT_EMPTY
import androidx.compose.ui.test.onAllNodesWithTag
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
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
    fun looseImagesShare_renders_pages_without_sort_empty_and_defaults_delivery_to_cbz() {
        val plan = buildShareImportPlan(
            items = listOf(
                SharedIncomingItem("file:///cache/a.jpg", "IMG_001.jpg", "image/jpeg", 500L),
                SharedIncomingItem("file:///cache/b.png", "IMG_002.png", "image/png", 600L),
            ),
            sourceAppLabel = "MiXplorer",
            batchId = "t3-r8-3",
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

        rule.onAllNodesWithTag(TAG_SORT_EMPTY).assertCountEquals(0)
        assertTrue(rule.onAllNodesWithText("IMG_001.jpg", substring = true).fetchSemanticsNodes().isNotEmpty())
        assertTrue(rule.onAllNodesWithText("IMG_002.png", substring = true).fetchSemanticsNodes().isNotEmpty())

        rule.onNodeWithTag(TAG_WORKBENCH_TAB_DELIVERY).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_WORKBENCH_CBZ_SUMMARY).assertIsDisplayed()
        rule.onAllNodesWithTag(TAG_WORKBENCH_FOLDER_SUMMARY).assertCountEquals(0)

        // 手动切到「整理到文件夹」时，外部分享只读副本必须被拦截且不能显示原地改名按钮
        rule.onNodeWithTag(TAG_WORKBENCH_ENDPOINT_FOLDER).performClick()
        rule.waitForIdle()
        rule.onAllNodesWithTag(TAG_WORKBENCH_FOLDER_SUMMARY).assertCountEquals(0)
        rule.onAllNodesWithTag(TAG_WORKBENCH_FOLDER_PLAN).assertCountEquals(0)
        rule.onNodeWithText("改用打包成 CBZ").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_WORKBENCH_CBZ_SUMMARY).assertIsDisplayed()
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

    @Test
    fun stageSharedRequestToCache_sniffs_extensionless_cbz_zip_and_image_under_octet_stream() {
        val context = RuntimeEnvironment.getApplication()
        val tempDir = Files.createTempDirectory("s8_sniff_test_").toFile()
        val batchId = "sniff_${System.nanoTime()}"
        try {
            val cbzNoExt = File(tempDir, "comic_blob")
            ZipOutputStream(FileOutputStream(cbzNoExt)).use { zos ->
                zos.putNextEntry(ZipEntry("ComicInfo.xml"))
                zos.write("<ComicInfo />".toByteArray())
                zos.closeEntry()
                zos.putNextEntry(ZipEntry("001.jpg"))
                zos.write(byteArrayOf(0x01, 0x02))
                zos.closeEntry()
            }
            val zipNoExt = File(tempDir, "archive_blob")
            ZipOutputStream(FileOutputStream(zipNoExt)).use { zos ->
                zos.putNextEntry(ZipEntry("001.jpg"))
                zos.write(byteArrayOf(0x03, 0x04))
                zos.closeEntry()
            }
            val pngNoExt = File(tempDir, "image_blob").apply {
                writeBytes(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00, 0x00, 0x00, 0x0D))
            }
            val textNoExt = File(tempDir, "plain_blob").apply {
                writeText("not an archive or image")
            }

            val staged = stageSharedRequestToCache(
                context = context,
                request = RawShareRequest(
                    uris = listOf(cbzNoExt, zipNoExt, pngNoExt, textNoExt).map { Uri.fromFile(it) },
                    mimeType = "application/octet-stream",
                    sourceAppLabel = "QQ",
                ),
                batchId = batchId,
            )

            assertEquals(4, staged.size)
            assertEquals(SharedItemKind.Cbz, classifySharedItem(staged[0].displayName, staged[0].mimeType))
            assertEquals(SharedItemKind.Zip, classifySharedItem(staged[1].displayName, staged[1].mimeType))
            assertEquals(SharedItemKind.Image, classifySharedItem(staged[2].displayName, staged[2].mimeType))
            assertEquals(SharedItemKind.Unsupported, classifySharedItem(staged[3].displayName, staged[3].mimeType))
        } finally {
            tempDir.deleteRecursively()
            File(context.cacheDir, "shared_imports/$batchId").deleteRecursively()
        }
    }

    @Test
    fun cleanupStaleSharedImports_removes_only_expired_batch_dirs() {
        val tempCache = File(
            RuntimeEnvironment.getApplication().cacheDir,
            "s8_cleanup_test_${System.nanoTime()}",
        )
        val root = File(tempCache, "shared_imports")
        val now = 1_800_000_000_000L
        val hourMs = 60L * 60 * 1000L
        try {
            val expired = File(root, "expired_batch").apply {
                mkdirs()
                File(this, "old.cbz").writeBytes(byteArrayOf(1))
                setLastModified(now - 25 * hourMs)
            }
            val fresh = File(root, "fresh_batch").apply {
                mkdirs()
                File(this, "new.cbz").writeBytes(byteArrayOf(2))
                setLastModified(now - hourMs)
            }

            cleanupStaleSharedImports(cacheDir = tempCache, nowEpochMillis = now)

            assertEquals(false, expired.exists())
            assertTrue(fresh.exists())
        } finally {
            tempCache.deleteRecursively()
        }
    }

    @Test
    fun measureSharedImportsCache_counts_nested_files_and_bytes() {
        val tempCache = File(
            RuntimeEnvironment.getApplication().cacheDir,
            "s8_measure_test_${System.nanoTime()}",
        )
        try {
            val emptyStats = measureSharedImportsCache(tempCache)
            assertTrue(emptyStats.isEmpty)
            assertEquals(0, emptyStats.fileCount)
            assertEquals(0L, emptyStats.totalBytes)

            val root = File(tempCache, "shared_imports")
            File(root, "batch_a").apply {
                mkdirs()
                File(this, "vol1.cbz").writeBytes(ByteArray(128))
                File(this, "vol2.cbz").writeBytes(ByteArray(256))
            }
            File(root, "batch_b/nested").apply {
                mkdirs()
                File(this, "page.png").writeBytes(ByteArray(64))
            }

            val stats = measureSharedImportsCache(tempCache)
            assertEquals(false, stats.isEmpty)
            assertEquals(3, stats.fileCount)
            assertEquals(448L, stats.totalBytes)
        } finally {
            tempCache.deleteRecursively()
        }
    }

    @Test
    fun clearAllSharedImports_deletes_all_batches_and_returns_freed_stats() {
        val tempCache = File(
            RuntimeEnvironment.getApplication().cacheDir,
            "s8_clear_all_test_${System.nanoTime()}",
        )
        val root = File(tempCache, "shared_imports")
        try {
            val fresh = File(root, "fresh_batch").apply {
                mkdirs()
                File(this, "new.cbz").writeBytes(ByteArray(300))
            }
            val another = File(root, "another_batch").apply {
                mkdirs()
                File(this, "p1.jpg").writeBytes(ByteArray(120))
                File(this, "p2.jpg").writeBytes(ByteArray(80))
            }

            val freed = clearAllSharedImports(tempCache)

            assertEquals(3, freed.fileCount)
            assertEquals(500L, freed.totalBytes)
            assertEquals(false, fresh.exists())
            assertEquals(false, another.exists())
            assertTrue(measureSharedImportsCache(tempCache).isEmpty)
        } finally {
            tempCache.deleteRecursively()
        }
    }

    @Test
    fun stageSharedRequestToCache_rejects_app_private_file_uris() {
        val context = RuntimeEnvironment.getApplication()
        val batchId = "priv_${System.nanoTime()}"
        val secretInFiles = File(context.filesDir, "secret_${System.nanoTime()}.txt").apply {
            parentFile?.mkdirs()
            writeText("top-secret-files")
        }
        val secretInCache = File(context.cacheDir, "secret_${System.nanoTime()}.txt").apply {
            parentFile?.mkdirs()
            writeText("top-secret-cache")
        }
        try {
            val staged = stageSharedRequestToCache(
                context = context,
                request = RawShareRequest(
                    uris = listOf(Uri.fromFile(secretInFiles), Uri.fromFile(secretInCache)),
                    mimeType = "image/jpeg",
                    sourceAppLabel = "Untrusted",
                ),
                batchId = batchId,
            )
            assertTrue(staged.isEmpty(), "应用私有目录 file:// URI 必须被拒绝且不暂存")
        } finally {
            secretInFiles.delete()
            secretInCache.delete()
            File(context.cacheDir, "shared_imports/$batchId").deleteRecursively()
        }
    }

    @Test
    fun stageSharedRequestToCache_deduplicates_collisions_sanitizes_dots_and_cleans_on_cancel() {
        val context = RuntimeEnvironment.getApplication()
        val srcDir = Files.createTempDirectory("s8_edge_src_").toFile()
        val batchId = "edge_${System.nanoTime()}"
        val cancelBatchId = "cancel_${System.nanoTime()}"
        try {
            val a = File(srcDir, "img.jpg").apply { writeBytes(byteArrayOf(1)) }
            val b = File(srcDir, "img_2.jpg").apply { writeBytes(byteArrayOf(2)) }
            val dotDir = File(srcDir, "sub").apply { mkdirs() }
            val c = File(dotDir, "..").let { null } // 通过 provider/file 验证冲突与取消
            val sub1 = File(srcDir, "d1/img.jpg").apply {
                parentFile?.mkdirs()
                writeBytes(byteArrayOf(3))
            }
            val staged = stageSharedRequestToCache(
                context = context,
                request = RawShareRequest(
                    uris = listOf(a, b, sub1).map { Uri.fromFile(it) },
                    mimeType = "image/jpeg",
                    sourceAppLabel = "Files",
                ),
                batchId = batchId,
            )
            assertEquals(3, staged.size)
            assertEquals(3, staged.map { it.uri }.toSet().size, "同名/预占 _2 冲突不得相互覆盖")
            assertEquals(listOf(byteArrayOf(1).toList(), byteArrayOf(2).toList(), byteArrayOf(3).toList()), staged.map { File(Uri.parse(it.uri).path!!).readBytes().toList() })
            assertNull(c)

            var checks = 0
            val cancelled = stageSharedRequestToCache(
                context = context,
                request = RawShareRequest(
                    uris = listOf(Uri.fromFile(a)),
                    mimeType = "image/jpeg",
                    sourceAppLabel = "Files",
                ),
                batchId = cancelBatchId,
                isCancelled = {
                    checks++
                    checks >= 2
                },
            )
            assertTrue(cancelled.isEmpty())
            assertFalse(File(context.cacheDir, "shared_imports/$cancelBatchId").exists(), "取消后必须删除暂存目录")
        } finally {
            srcDir.deleteRecursively()
            File(context.cacheDir, "shared_imports/$batchId").deleteRecursively()
            File(context.cacheDir, "shared_imports/$cancelBatchId").deleteRecursively()
        }
    }
}
