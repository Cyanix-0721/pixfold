package com.cyanix.pixfold.ui.bench

import android.content.ContentProvider
import android.content.ContentValues
import android.content.pm.ProviderInfo
import android.content.res.AssetFileDescriptor
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import com.cyanix.pixfold.DEFAULT_SHARE_DIALOG_DELAY_MILLIS
import com.cyanix.pixfold.ShareImportSessionController
import com.cyanix.pixfold.data.RawShareRequest
import com.cyanix.pixfold.data.ShareStagingProgress
import com.cyanix.pixfold.data.stageSharedRequestToCache
import com.cyanix.pixfold.domain.bench.SharedIncomingItem
import com.cyanix.pixfold.ui.PixFoldNativeTestHost
import com.cyanix.pixfold.ui.PixFoldUiTestDefaults
import com.cyanix.pixfold.ui.assertFitsViewport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowContentResolver
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * S8 外部分享加载态与 `singleTask` 回归测试（Review Focus 1-5 + 静态 Manifest 守卫）。
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = PixFoldUiTestDefaults.QUALIFIER_ZH_PHONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class S8ShareImportLoadingTest {

    @get:Rule
    val rule = createComposeRule()

    @Test
    fun stageSharedRequestToCache_emits_progress_handles_unknown_size_and_cleans_on_cancel() {
        val context = RuntimeEnvironment.getApplication()
        val authority = "com.cyanix.pixfold.test.share.loading.${System.nanoTime()}"
        val tempDir = Files.createTempDirectory("s8_share_loading_").toFile()
        val knownFile = File(tempDir, "share_known.cbz")
        val unknownFile = File(tempDir, "share_unknown.cbz")
        writeTinyCbz(knownFile)
        writeTinyCbz(unknownFile)
        val knownSize = knownFile.length()

        val provider = FakeOpenableProvider(
            entries = mapOf(
                "known.cbz" to FakeEntry(knownFile, "known.cbz", knownSize),
                "unknown.cbz" to FakeEntry(unknownFile, "unknown.cbz", -1L),
            ),
        )
        provider.attachInfo(context, ProviderInfo().apply { this.authority = authority })
        ShadowContentResolver.registerProviderInternal(authority, provider)

        val batchKnown = "batch_known_${System.nanoTime()}"
        val batchMixed = "batch_mixed_${System.nanoTime()}"
        val batchCancel = "batch_cancel_${System.nanoTime()}"
        try {
            // 1) 已知大小：汇总 totalBytes > 0 且末帧 copiedBytes == totalBytes
            val knownSnaps = mutableListOf<ShareStagingProgress>()
            val stagedKnown = stageSharedRequestToCache(
                context = context,
                request = RawShareRequest(
                    uris = listOf(Uri.parse("content://$authority/known.cbz")),
                    mimeType = "application/vnd.comicbook+zip",
                    sourceAppLabel = "MiXplorer",
                ),
                batchId = batchKnown,
                onProgress = { knownSnaps += it },
            )
            assertEquals(1, stagedKnown.size)
            assertTrue(knownSnaps.isNotEmpty())
            assertEquals(knownSize, knownSnaps.first().totalBytes)
            assertEquals(knownSize, knownSnaps.last().copiedBytes)
            assertEquals(1f, knownSnaps.last().fraction)

            // 2) 多文件中任一大小未知（SIZE <= 0）：totalBytes 必须退化为 0L（不确定态）
            val mixedSnaps = mutableListOf<ShareStagingProgress>()
            val stagedMixed = stageSharedRequestToCache(
                context = context,
                request = RawShareRequest(
                    uris = listOf(
                        Uri.parse("content://$authority/known.cbz"),
                        Uri.parse("content://$authority/unknown.cbz"),
                    ),
                    mimeType = "application/vnd.comicbook+zip",
                    sourceAppLabel = "QQ",
                ),
                batchId = batchMixed,
                onProgress = { mixedSnaps += it },
            )
            assertEquals(2, stagedMixed.size)
            assertTrue(mixedSnaps.isNotEmpty())
            assertTrue(mixedSnaps.all { it.totalBytes == 0L && it.fraction == null })
            assertTrue(mixedSnaps.last().copiedBytes > knownSize)

            // 3) 复制途中取消：返回空列表并删除 batchDir
            val cancelledFlag = AtomicBoolean(false)
            val stagedCancel = stageSharedRequestToCache(
                context = context,
                request = RawShareRequest(
                    uris = listOf(
                        Uri.parse("content://$authority/known.cbz"),
                        Uri.parse("content://$authority/unknown.cbz"),
                    ),
                    mimeType = "application/vnd.comicbook+zip",
                    sourceAppLabel = "MiXplorer",
                ),
                batchId = batchCancel,
                isCancelled = { cancelledFlag.get() },
                onProgress = { snap ->
                    if (snap.copiedBytes > 0L) cancelledFlag.set(true)
                },
            )
            assertTrue(stagedCancel.isEmpty())
            assertFalse(File(context.cacheDir, "shared_imports/$batchCancel").exists())
        } finally {
            tempDir.deleteRecursively()
            File(context.cacheDir, "shared_imports/$batchKnown").deleteRecursively()
            File(context.cacheDir, "shared_imports/$batchMixed").deleteRecursively()
            File(context.cacheDir, "shared_imports/$batchCancel").deleteRecursively()
        }
    }

    @Test
    fun shareImportProgressDialog_determinate_clamps_underreported_total_and_checks_touch_target() {
        val overReported = ShareStagingProgress(
            sourceAppLabel = "MiXplorer",
            currentFileIndex = 1,
            totalFiles = 1,
            currentFileName = "VeryLongComicBookVolumeTitle_2026_Edition_Final.cbz",
            copiedBytes = 5_000_000_000L,
            totalBytes = 4_000_000_000L,
        )
        assertEquals(1f, overReported.fraction)

        var cancelled = false
        rule.setContent {
            PixFoldNativeTestHost(fontScale = 1.3f) {
                ShareImportProgressDialog(
                    progress = overReported,
                    cancelling = false,
                    onCancel = { cancelled = true },
                )
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_SHARE_PROGRESS_WAVY).assertIsDisplayed()
        rule.onNodeWithText("100%").assertIsDisplayed()
        rule.onNodeWithTag(TAG_SHARE_PROGRESS_BYTES).assertIsDisplayed()
        // 夹断在 <= totalBytes（3.73 GB / 3.73 GB），不得出现 125% 或 4.66 GB / 3.73 GB
        val expectedCap = "${formatShareBytesCompact(4_000_000_000L)} / ${formatShareBytesCompact(4_000_000_000L)}"
        rule.onNodeWithText(expectedCap).assertIsDisplayed()
        rule.onNodeWithTag(TAG_SHARE_PROGRESS_LOADING).assertDoesNotExist()
        assertFitsViewport(rule.onNodeWithTag(TAG_SHARE_PROGRESS_DIALOG), label = "determinate-dialog-zh-1.3x")
        val cancelBounds = rule.onNodeWithTag(TAG_SHARE_PROGRESS_CANCEL).getUnclippedBoundsInRoot()
        assertTrue(cancelBounds.right - cancelBounds.left >= 48.dp)
        assertTrue(cancelBounds.bottom - cancelBounds.top >= 48.dp)
        assertFalse(cancelled)
    }

    @Test
    @Config(qualifiers = PixFoldUiTestDefaults.QUALIFIER_EN_PHONE)
    fun shareImportProgressDialog_indeterminate_en_shows_contained_loader_without_percentage() {
        val unknownProgress = ShareStagingProgress(
            sourceAppLabel = "QQ",
            currentFileIndex = 2,
            totalFiles = 3,
            currentFileName = "volume_02_extra_pages.cbz",
            copiedBytes = 134_217_728L,
            totalBytes = 0L,
        )
        assertNull(unknownProgress.fraction)

        rule.setContent {
            PixFoldNativeTestHost(fontScale = 1.3f) {
                ShareImportProgressDialog(
                    progress = unknownProgress,
                    cancelling = false,
                    onCancel = {},
                )
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_SHARE_PROGRESS_LOADING).assertIsDisplayed()
        rule.onNodeWithTag(TAG_SHARE_PROGRESS_WAVY).assertDoesNotExist()
        rule.onNodeWithText("%", substring = true).assertDoesNotExist()
        rule.onNodeWithTag(TAG_SHARE_PROGRESS_BYTES).assertIsDisplayed()
        assertFitsViewport(rule.onNodeWithTag(TAG_SHARE_PROGRESS_DIALOG), label = "indeterminate-dialog-en-1.3x")
    }

    @Test
    fun controller_anti_flicker_delay_hides_dialog_for_fast_import_and_shows_after_150ms() = runTest {
        val context = RuntimeEnvironment.getApplication()
        val dispatcher = StandardTestDispatcher(testScheduler)
        val scope = CoroutineScope(SupervisorJob() + dispatcher)
        try {
            // 快速完成（< 150ms）：绝不置 showDialog = true
            val controllerFast = ShareImportSessionController(
                scope = scope,
                ioDispatcher = dispatcher,
                dialogDelayMillis = DEFAULT_SHARE_DIALOG_DELAY_MILLIS,
                stager = { _, _, _, _, _ ->
                    listOf(SharedIncomingItem("file:///tmp/a.cbz", "a.cbz", "application/vnd.comicbook+zip", 10L))
                },
            )
            controllerFast.submit(
                context = context,
                request = RawShareRequest(listOf(Uri.parse("content://x/a.cbz")), "application/vnd.comicbook+zip", "QQ"),
                looseCollectionName = "散图",
            )
            runCurrent()
            assertFalse(controllerFast.showDialog)
            assertNotNull(controllerFast.completedPlan)
            controllerFast.close()

            // 用非阻塞 TestDispatcher 精准测试防闪阈值：ioDispatcher 用独立线程避免堵住虚拟时钟
            val blockRelease = CountDownLatch(1)
            val threadScope = CoroutineScope(SupervisorJob() + dispatcher)
            val bgIo = kotlinx.coroutines.Dispatchers.IO
            val delayedController = ShareImportSessionController(
                scope = threadScope,
                ioDispatcher = bgIo,
                dialogDelayMillis = DEFAULT_SHARE_DIALOG_DELAY_MILLIS,
                stager = { _, _, _, isCancelled, _ ->
                    val deadline = System.currentTimeMillis() + 2_000L
                    while (!isCancelled() && blockRelease.count > 0 && System.currentTimeMillis() < deadline) {
                        Thread.sleep(10)
                    }
                    if (isCancelled()) emptyList()
                    else listOf(SharedIncomingItem("file:///tmp/c.cbz", "c.cbz", "application/vnd.comicbook+zip", 10L))
                },
            )
            delayedController.submit(
                context = context,
                request = RawShareRequest(listOf(Uri.parse("content://x/c.cbz")), "application/vnd.comicbook+zip", "MiXplorer"),
                looseCollectionName = "散图",
            )
            advanceTimeBy(100L)
            runCurrent()
            assertFalse(delayedController.showDialog, "未满 150ms 前不得弹出加载对话框")
            advanceTimeBy(60L)
            runCurrent()
            assertTrue(delayedController.showDialog, "超过 150ms 仍在复制时必须弹出加载对话框")

            // 取消测试：cancel() 后不得产生 completedPlan
            delayedController.cancel()
            blockRelease.countDown()
            runCurrent()
            assertNull(delayedController.completedPlan)
            delayedController.close()
            threadScope.cancel()
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun controller_host_swap_preserves_inflight_import_and_delivers_completed_plan() = runTest {
        val context = RuntimeEnvironment.getApplication()
        val dispatcher = StandardTestDispatcher(testScheduler)
        val sessionScope = CoroutineScope(SupervisorJob() + dispatcher)
        val release = CountDownLatch(1)
        val controller = ShareImportSessionController(
            scope = sessionScope,
            ioDispatcher = kotlinx.coroutines.Dispatchers.IO,
            dialogDelayMillis = 0L,
            stager = { _, _, _, isCancelled, _ ->
                release.await(2, TimeUnit.SECONDS)
                if (isCancelled()) emptyList()
                else listOf(SharedIncomingItem("file:///tmp/rot.cbz", "rot.cbz", "application/vnd.comicbook+zip", 42L))
            },
        )
        try {
            var showHost by mutableStateOf(true)
            var observedShowDialog = false
            rule.setContent {
                if (showHost) {
                    observedShowDialog = controller.showDialog
                } else {
                    observedShowDialog = controller.showDialog
                }
            }
            controller.submit(
                context = context,
                request = RawShareRequest(listOf(Uri.parse("content://x/rot.cbz")), "application/vnd.comicbook+zip", "MiXplorer"),
                looseCollectionName = "散图",
            )
            rule.waitForIdle()
            assertTrue(controller.staging)
            assertTrue(observedShowDialog)

            // 模拟 Activity/宿主销毁重建，控制器仍存活在 session 上
            showHost = false
            rule.waitForIdle()
            assertTrue(controller.staging)

            release.countDown()
            val deadline = System.currentTimeMillis() + 2_000L
            while (controller.completedPlan == null && System.currentTimeMillis() < deadline) {
                runCurrent()
                Thread.sleep(10)
            }
            val plan = assertNotNull(controller.completedPlan)
            controller.consumeCompletedPlan(plan)
            assertNull(controller.completedPlan)
        } finally {
            release.countDown()
            controller.close()
            sessionScope.cancel()
        }
    }

    @Test
    fun controller_rapid_consecutive_submit_ignores_stale_generation_finally() = runTest {
        val context = RuntimeEnvironment.getApplication()
        val dispatcher = StandardTestDispatcher(testScheduler)
        val scope = CoroutineScope(SupervisorJob() + dispatcher)
        val firstStarted = CountDownLatch(1)
        val firstFinish = CountDownLatch(1)
        val secondFinish = CountDownLatch(1)
        val callCount = java.util.concurrent.atomic.AtomicInteger(0)

        val controller = ShareImportSessionController(
            scope = scope,
            ioDispatcher = kotlinx.coroutines.Dispatchers.IO,
            dialogDelayMillis = 0L,
            stager = { _, req, _, _, onProgress ->
                val idx = callCount.incrementAndGet()
                if (idx == 1) {
                    firstStarted.countDown()
                    firstFinish.await(2, TimeUnit.SECONDS)
                    listOf(SharedIncomingItem("file:///tmp/old.cbz", "old.cbz", "application/vnd.comicbook+zip", 1L))
                } else {
                    onProgress(
                        ShareStagingProgress(
                            sourceAppLabel = req.sourceAppLabel,
                            currentFileIndex = 1,
                            totalFiles = 1,
                            currentFileName = "new.cbz",
                            copiedBytes = 50L,
                            totalBytes = 100L,
                        ),
                    )
                    secondFinish.await(2, TimeUnit.SECONDS)
                    listOf(SharedIncomingItem("file:///tmp/new.cbz", "new.cbz", "application/vnd.comicbook+zip", 100L))
                }
            },
        )
        try {
            controller.submit(
                context = context,
                request = RawShareRequest(listOf(Uri.parse("content://x/old.cbz")), "application/vnd.comicbook+zip", "OldApp"),
                looseCollectionName = "散图",
            )
            runCurrent()
            assertTrue(firstStarted.await(2, TimeUnit.SECONDS))

            // 连续快速发起第二次分享
            controller.submit(
                context = context,
                request = RawShareRequest(listOf(Uri.parse("content://x/new.cbz")), "application/vnd.comicbook+zip", "NewApp"),
                looseCollectionName = "散图",
            )
            runCurrent()
            // 先让第一代协程收尾结束
            firstFinish.countDown()
            Thread.sleep(60)
            runCurrent()

            // 若缺少 generation 守卫，旧代际 finally 会把 staging / showDialog / progress 清空
            assertTrue(controller.staging, "旧代际收尾不得把新代际 staging 清为 false")
            assertTrue(controller.showDialog, "旧代际收尾不得把新代际 showDialog 清为 false")
            assertNotNull(controller.progress, "旧代际收尾不得把新代际 progress 清为 null")
            assertEquals("NewApp", controller.progress?.sourceAppLabel)

            secondFinish.countDown()
            val deadline = System.currentTimeMillis() + 2_000L
            while (controller.completedPlan == null && System.currentTimeMillis() < deadline) {
                runCurrent()
                Thread.sleep(10)
            }
            val plan = assertNotNull(controller.completedPlan)
            assertEquals("NewApp", plan.source.sourceAppLabel)
        } finally {
            firstFinish.countDown()
            secondFinish.countDown()
            controller.close()
            scope.cancel()
        }
    }

    @Test
    fun androidManifest_declares_MainActivity_singleTask() {
        val candidates = listOf(
            File("src/main/AndroidManifest.xml"),
            File("android/app/src/main/AndroidManifest.xml"),
        )
        val manifest = candidates.firstOrNull { it.exists() }
            ?: error("AndroidManifest.xml not found from cwd=${File(".").absolutePath}")
        val text = manifest.readText(Charsets.UTF_8)
        assertTrue(
            Regex("""android:name="\.MainActivity"[^>]*android:launchMode="singleTask"""").containsMatchIn(text),
            ".MainActivity 必须声明 android:launchMode=\"singleTask\" 以防止分享产生重复 Task（#r6-1）",
        )
    }

    private fun writeTinyCbz(target: File) {
        ZipOutputStream(FileOutputStream(target)).use { zos ->
            zos.putNextEntry(ZipEntry("001.jpg"))
            zos.write(ByteArray(4096) { 0x42 })
            zos.closeEntry()
        }
    }

    private data class FakeEntry(
        val file: File,
        val displayName: String,
        val sizeBytes: Long,
    )

    private class FakeOpenableProvider(
        private val entries: Map<String, FakeEntry>,
    ) : ContentProvider() {
        override fun onCreate(): Boolean = true
        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?,
        ): Cursor? {
            val key = uri.lastPathSegment ?: return null
            val entry = entries[key] ?: return null
            val cols = arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
            return MatrixCursor(cols).apply {
                addRow(arrayOf<Any?>(entry.displayName, if (entry.sizeBytes > 0L) entry.sizeBytes else null))
            }
        }
        override fun getType(uri: Uri): String = "application/vnd.comicbook+zip"
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
        override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? {
            val key = uri.lastPathSegment ?: return null
            val entry = entries[key] ?: return null
            return ParcelFileDescriptor.open(entry.file, ParcelFileDescriptor.MODE_READ_ONLY)
        }
        override fun openAssetFile(uri: Uri, mode: String): AssetFileDescriptor? {
            val pfd = openFile(uri, mode) ?: return null
            return AssetFileDescriptor(pfd, 0L, AssetFileDescriptor.UNKNOWN_LENGTH)
        }
    }
}
