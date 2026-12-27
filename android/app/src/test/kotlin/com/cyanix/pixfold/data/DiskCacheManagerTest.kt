package com.cyanix.pixfold.data

import android.net.Uri
import com.cyanix.pixfold.ShareImportSessionController
import com.cyanix.pixfold.domain.bench.ShareImportPlan
import com.cyanix.pixfold.domain.bench.ShareSourceInfo
import com.cyanix.pixfold.domain.model.ImageCollection
import com.cyanix.pixfold.domain.model.SourceItem
import com.cyanix.pixfold.resolveProtectedShareBatchIds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DiskCacheManagerTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun writeSizedFile(file: File, sizeBytes: Int, lastModifiedMillis: Long) {
        file.parentFile?.mkdirs()
        file.writeBytes(ByteArray(sizeBytes))
        file.setLastModified(lastModifiedMillis)
        file.parentFile?.setLastModified(lastModifiedMillis)
    }

    @Test
    fun `measureDiskCache aggregates shared_imports and repack_stage`() {
        val cacheDir = temp.newFolder("cache")
        writeSizedFile(File(cacheDir, "shared_imports/b1/a.cbz"), 1024, 1000L)
        writeSizedFile(File(cacheDir, "shared_imports/b1/b.jpg"), 512, 1000L)
        writeSizedFile(File(cacheDir, "repack_stage/pixfold_repack_1.cbz"), 2048, 2000L)

        val stats = measureDiskCache(cacheDir)
        assertEquals(3, stats.fileCount)
        assertEquals(3584L, stats.totalBytes)
    }

    @Test
    fun `cleanOnLaunch respects protected share batch and skipRepackStage`() {
        val cacheDir = temp.newFolder("cache")
        val now = 10_000_000L
        val oldBatch = File(cacheDir, "shared_imports/old_batch/a.cbz")
        val activeBatch = File(cacheDir, "shared_imports/active_batch/b.cbz")
        val stageFile = File(cacheDir, "repack_stage/live_stage.cbz")
        writeSizedFile(oldBatch, 1000, now - 10_000L)
        writeSizedFile(activeBatch, 2000, now - 5_000L)
        writeSizedFile(stageFile, 3000, now - 1_000L)

        val freed = applyDiskCachePolicy(
            cacheDir = cacheDir,
            cleanOnLaunch = true,
            limitMb = null,
            isAppLaunch = true,
            protectedShareBatchIds = setOf("active_batch"),
            skipRepackStage = true,
        )
        assertEquals(1, freed.fileCount)
        assertEquals(1000L, freed.totalBytes)
        assertFalse(File(cacheDir, "shared_imports/old_batch").exists())
        assertTrue(activeBatch.exists())
        assertTrue(stageFile.exists())

        val freedStage = applyDiskCachePolicy(
            cacheDir = cacheDir,
            cleanOnLaunch = true,
            limitMb = null,
            isAppLaunch = true,
            protectedShareBatchIds = setOf("active_batch"),
            skipRepackStage = false,
        )
        assertEquals(1, freedStage.fileCount)
        assertEquals(3000L, freedStage.totalBytes)
        assertFalse(stageFile.exists())
        assertTrue(activeBatch.exists())
    }

    @Test
    fun `size limit evicts oldest batch first and keeps protected batch`() {
        val cacheDir = temp.newFolder("cache")
        val now = 10_000_000L
        val oldest = File(cacheDir, "shared_imports/oldest/a.bin")
        val middle = File(cacheDir, "shared_imports/middle/b.bin")
        val protectedBatch = File(cacheDir, "shared_imports/protected/c.bin")
        val mb = 1024 * 1024
        writeSizedFile(oldest, mb * 2, now - 30_000L)
        writeSizedFile(middle, mb * 2, now - 20_000L)
        writeSizedFile(protectedBatch, mb * 2, now - 10_000L)

        val freed = applyDiskCachePolicy(
            cacheDir = cacheDir,
            cleanOnLaunch = false,
            limitMb = 4,
            isAppLaunch = false,
            protectedShareBatchIds = setOf("protected"),
            skipRepackStage = false,
        )
        assertEquals(1, freed.fileCount)
        assertEquals((mb * 2).toLong(), freed.totalBytes)
        assertFalse(oldest.exists())
        assertTrue(middle.exists())
        assertTrue(protectedBatch.exists())
    }

    @Test
    fun `clearDiskCache deletes both directories unless protected or skipped`() {
        val cacheDir = temp.newFolder("cache")
        writeSizedFile(File(cacheDir, "shared_imports/s1/a.cbz"), 100, 1000L)
        writeSizedFile(File(cacheDir, "repack_stage/r1.cbz"), 200, 2000L)

        val freed = clearDiskCache(cacheDir, protectedShareBatchIds = emptySet(), skipRepackStage = false)
        assertEquals(2, freed.fileCount)
        assertEquals(300L, freed.totalBytes)
        assertEquals(0, measureDiskCache(cacheDir).fileCount)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `ShareImportSessionController submit sets activeBatchId synchronously before coroutine runs`() {
        val dispatcher = StandardTestDispatcher()
        val scope = TestScope(dispatcher)
        val capturedBatchIds = ArrayList<String>()
        val controller = ShareImportSessionController(
            scope = scope,
            ioDispatcher = dispatcher,
            dialogDelayMillis = 0L,
            stager = { _, _, batchId, _, _ ->
                capturedBatchIds += batchId
                emptyList()
            },
        )
        val req = RawShareRequest(
            uris = listOf(Uri.parse("content://example/a.cbz")),
            mimeType = "application/vnd.comicbook+zip",
            sourceAppLabel = "Test",
        )
        controller.submit(
            context = RuntimeEnvironment.getApplication(),
            request = req,
            looseCollectionName = "Loose",
        )
        val batchIdBeforeRun = controller.activeBatchId
        assertNotNull(batchIdBeforeRun)
        assertTrue(batchIdBeforeRun.isNotBlank())

        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(listOf(batchIdBeforeRun), capturedBatchIds)
        controller.close()
    }

    @Test
    fun `resolveProtectedShareBatchIds ignores finished share plan after leaving share route`() {
        val sampleCol = ImageCollection(
            id = "share:batch-xyz:0",
            name = "Loose",
            rootDirName = "Loose",
            seriesKey = "",
            seriesName = "",
            images = listOf(
                SourceItem(
                    id = "share:batch-xyz:0-0",
                    collectionId = "share:batch-xyz:0",
                    dir = "",
                    baseName = "img1",
                    ext = "jpg",
                    sizeBytes = 100L,
                    modifiedEpochMillis = 1000L,
                    createdEpochMillis = null,
                    seed = 1,
                    uri = "file:///data/user/0/com.cyanix.pixfold/cache/shared_imports/batch-xyz/img1.jpg",
                ),
            ),
        )
        val plan = ShareImportPlan.LooseImagesWorkbench(
            collection = sampleCol,
            source = ShareSourceInfo(sourceAppLabel = "MiXplorer", isTemporaryCopy = true),
        )

        assertEquals(
            emptySet(),
            resolveProtectedShareBatchIds(
                staging = false,
                activeBatchId = "batch-xyz",
                activeSharePlan = plan,
                hasShareRouteOnBackStack = false,
            ),
        )
        assertEquals(
            setOf("batch-xyz"),
            resolveProtectedShareBatchIds(
                staging = true,
                activeBatchId = "batch-xyz",
                activeSharePlan = null,
                hasShareRouteOnBackStack = false,
            ),
        )
        assertEquals(
            setOf("batch-xyz"),
            resolveProtectedShareBatchIds(
                staging = false,
                activeBatchId = null,
                activeSharePlan = plan,
                hasShareRouteOnBackStack = true,
            ),
        )
    }
}
