package com.cyanix.pixfold.ui.bench

import com.cyanix.pixfold.domain.model.ImageCollection
import com.cyanix.pixfold.domain.model.SourceItem
import com.cyanix.pixfold.domain.source.ArchiveEntryInfo
import com.cyanix.pixfold.domain.source.ArchiveIndexProbe
import com.cyanix.pixfold.domain.source.ArchiveIndexResult
import com.cyanix.pixfold.domain.source.ProbedSourceKind
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * [ArchiveProbeLoader] 纯 JVM 协程状态机单测：
 * - 正常探测在注入的 IO 线程执行并回写页数/封面/`hasComicInfo`；
 * - 缓存命中不重复探测；
 * - 工作区切换 / 集合移除 / `generation` 代次守卫丢弃过期与乱序结果；
 * - `cancelAll` 取消在途任务并允许之后重新探测；
 * - 探测返回 `null` 正确记录 `probeFailed = true`；
 * - 非归档集合跳过探测。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ArchiveProbeLoaderTest {

    private fun TestScope.unconfinedScope(): CoroutineScope =
        CoroutineScope(UnconfinedTestDispatcher(testScheduler))

    private fun zipCollection(
        id: String,
        uri: String = "content://test/$id.zip",
        name: String = id,
    ): ImageCollection = ImageCollection(
        id = id,
        name = name,
        rootDirName = name,
        seriesKey = "",
        seriesName = "",
        images = emptyList(),
        sourceZip = SourceItem(
            id = "zip-$id",
            collectionId = id,
            dir = "",
            baseName = name,
            ext = "zip",
            sizeBytes = 1024L,
            modifiedEpochMillis = 1_700_000_000_000L,
            createdEpochMillis = null,
            seed = id.hashCode(),
            uri = uri,
        ),
    )

    private fun cbzCollection(
        id: String,
        uri: String = "content://test/$id.cbz",
        name: String = id,
    ): ImageCollection = ImageCollection(
        id = id,
        name = name,
        rootDirName = name,
        seriesKey = "",
        seriesName = "",
        images = emptyList(),
        packedCbz = SourceItem(
            id = "cbz-$id",
            collectionId = id,
            dir = "",
            baseName = name,
            ext = "cbz",
            sizeBytes = 2048L,
            modifiedEpochMillis = 1_700_000_000_000L,
            createdEpochMillis = null,
            seed = id.hashCode(),
            uri = uri,
        ),
    )

    private fun folderCollection(id: String): ImageCollection = ImageCollection(
        id = id,
        name = id,
        rootDirName = id,
        seriesKey = "",
        seriesName = "",
        images = listOf(
            SourceItem(
                id = "$id-1",
                collectionId = id,
                dir = id,
                baseName = "001",
                ext = "jpg",
                sizeBytes = 512L,
                modifiedEpochMillis = 1_700_000_000_000L,
                createdEpochMillis = null,
                seed = 1,
            ),
        ),
    )

    private fun sampleIndex(pageCount: Int, hasComicInfo: Boolean): ArchiveIndexResult =
        ArchiveIndexResult(
            entries = buildList {
                if (hasComicInfo) {
                    add(ArchiveEntryInfo("ComicInfo.xml", 128L))
                }
                for (i in 1..pageCount) {
                    add(ArchiveEntryInfo("page_${i.toString().padStart(2, '0')}.jpg", 1024L))
                }
            },
            hasComicInfo = hasComicInfo,
        )

    @Test
    fun `probeArchives runs on injected IO dispatcher and ignores non-archive collections`() = runTest {
        val ioExecutor = Executors.newSingleThreadExecutor { r -> Thread(r, "archive-loader-io") }
        val ioDispatcher: CoroutineDispatcher = ioExecutor.asCoroutineDispatcher()
        val callerThread = Thread.currentThread().name
        val observedThreads = mutableListOf<String>()
        val probedUris = mutableListOf<String>()

        try {
            val loader = ArchiveProbeLoader(scope = unconfinedScope(), ioDispatcher = ioDispatcher)
            loader.syncWorkspace("ws-a")
            val cols = listOf(
                folderCollection("folder-1"),
                zipCollection("zip-1"),
                cbzCollection("cbz-1"),
            )
            loader.probeArchives(cols) { uri ->
                observedThreads += Thread.currentThread().name
                probedUris += uri
                if (uri.endsWith(".zip")) sampleIndex(3, hasComicInfo = false) else sampleIndex(2, hasComicInfo = true)
            }

            val deadline = System.currentTimeMillis() + 3_000
            while (loader.probingIds.isNotEmpty() && System.currentTimeMillis() < deadline) {
                Thread.sleep(5)
            }

            assertEquals(listOf("content://test/zip-1.zip", "content://test/cbz-1.cbz"), probedUris)
            assertTrue(observedThreads.all { it.startsWith("archive-loader-io") })
            assertTrue(observedThreads.all { it != callerThread })
            assertTrue(loader.probingIds.isEmpty())

            val zip = assertNotNull(loader.probedByCollectionId["zip-1"])
            assertEquals(ProbedSourceKind.Zip, zip.sourceKind)
            assertEquals(3, zip.pageCount)
            assertTrue(zip.isMissingComicInfo)
            assertNotNull(zip.coverItem)

            val cbz = assertNotNull(loader.probedByCollectionId["cbz-1"])
            assertEquals(ProbedSourceKind.Cbz, cbz.sourceKind)
            assertEquals(2, cbz.pageCount)
            assertFalse(cbz.isMissingComicInfo)
            assertNull(loader.probedByCollectionId["folder-1"])
        } finally {
            ioExecutor.shutdownNow()
        }
    }

    @Test
    fun `cached archive result is not re-probed by probeArchives or probeSingle`() = runTest {
        var calls = 0
        val loader = ArchiveProbeLoader(
            scope = unconfinedScope(),
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
        )
        val zip = zipCollection("zip-1")
        val probe = ArchiveIndexProbe {
            calls++
            sampleIndex(4, hasComicInfo = true)
        }

        loader.syncWorkspace("ws-a")
        loader.probeArchives(listOf(zip), probe)
        loader.probeArchives(listOf(zip), probe)
        loader.probeSingle(zip, probe)

        assertEquals(1, calls)
        assertEquals(4, loader.probedByCollectionId["zip-1"]?.pageCount)
    }

    @Test
    fun `workspace switch drops stale out-of-order result from blocking thread`() = runTest {
        val pool = Executors.newFixedThreadPool(2)
        val ioDispatcher = pool.asCoroutineDispatcher()
        val startedA = CompletableDeferred<Unit>()
        val releaseA = CountDownLatch(1)
        val finishedA = CountDownLatch(1)

        try {
            val loader = ArchiveProbeLoader(scope = unconfinedScope(), ioDispatcher = ioDispatcher)
            val colA = zipCollection("zip-a", uri = "content://ws-a/a.zip")
            val colB = zipCollection("zip-b", uri = "content://ws-b/b.zip")

            loader.syncWorkspace("ws-a")
            loader.probeArchives(listOf(colA)) {
                startedA.complete(Unit)
                releaseA.await()
                finishedA.countDown()
                sampleIndex(9, hasComicInfo = false)
            }
            startedA.await()

            // 切换到工作区 B 并立即完成 B 的探测
            loader.syncWorkspace("ws-b")
            assertTrue(loader.probedByCollectionId.isEmpty())
            assertTrue(loader.probingIds.isEmpty())

            loader.probeArchives(listOf(colB)) {
                sampleIndex(2, hasComicInfo = true)
            }
            val deadline = System.currentTimeMillis() + 3_000
            while (loader.probingIds.isNotEmpty() && System.currentTimeMillis() < deadline) {
                Thread.sleep(5)
            }
            assertEquals(2, loader.probedByCollectionId["zip-b"]?.pageCount)

            // 放行旧工作区 A 的阻塞结果，绝不能污染工作区 B
            releaseA.countDown()
            assertTrue(finishedA.await(3, TimeUnit.SECONDS))
            Thread.sleep(50)

            assertNull(loader.probedByCollectionId["zip-a"])
            assertEquals(2, loader.probedByCollectionId["zip-b"]?.pageCount)
        } finally {
            releaseA.countDown()
            pool.shutdownNow()
        }
    }

    @Test
    fun `cancelAll clears in-flight state drops stale result and allows re-probing`() = runTest {
        val standard = StandardTestDispatcher(testScheduler)
        val loader = ArchiveProbeLoader(
            scope = CoroutineScope(standard),
            ioDispatcher = standard,
        )
        val zip = zipCollection("zip-1")
        var calls = 0

        loader.syncWorkspace("ws-a")
        loader.probeArchives(listOf(zip)) {
            calls++
            sampleIndex(1, hasComicInfo = false)
        }
        assertTrue(loader.isProbing("zip-1"))

        loader.cancelAll()
        assertFalse(loader.isProbing("zip-1"))
        advanceUntilIdle()
        assertNull(loader.probedByCollectionId["zip-1"], "cancelAll 后旧任务不得回写结果")
        assertEquals(0, calls, "未启动批次取消后不应再调用探针")

        // 模拟已在途的慢阻塞 IO 在 cancelAll 后才返回
        val pool = Executors.newSingleThreadExecutor { r -> Thread(r, "archive-cancel-io") }
        val blockingLoader = ArchiveProbeLoader(
            scope = unconfinedScope(),
            ioDispatcher = pool.asCoroutineDispatcher(),
        )
        val started = CompletableDeferred<Unit>()
        val release = CountDownLatch(1)
        val finished = CountDownLatch(1)
        try {
            var blockingCalls = 0
            blockingLoader.syncWorkspace("ws-a")
            blockingLoader.probeArchives(listOf(zip)) {
                blockingCalls++
                started.complete(Unit)
                release.await()
                finished.countDown()
                sampleIndex(2, hasComicInfo = false)
            }
            started.await()
            assertEquals(1, blockingCalls)
            assertTrue(blockingLoader.isProbing("zip-1"))

            blockingLoader.cancelAll()
            assertFalse(blockingLoader.isProbing("zip-1"))
            release.countDown()
            assertTrue(finished.await(3, TimeUnit.SECONDS))
            Thread.sleep(50)
            assertNull(blockingLoader.probedByCollectionId["zip-1"], "cancelAll 后在途慢任务不得回写结果")

            blockingLoader.probeArchives(listOf(zip)) {
                blockingCalls++
                sampleIndex(5, hasComicInfo = true)
            }
            val deadline = System.currentTimeMillis() + 3_000
            while (blockingLoader.probingIds.isNotEmpty() && System.currentTimeMillis() < deadline) {
                Thread.sleep(5)
            }
            assertEquals(2, blockingCalls)
            assertEquals(5, blockingLoader.probedByCollectionId["zip-1"]?.pageCount)
            assertFalse(blockingLoader.isProbing("zip-1"))
        } finally {
            release.countDown()
            pool.shutdownNow()
        }
    }

    @Test
    fun `probe returning null records probeFailed without crashing`() = runTest {
        val loader = ArchiveProbeLoader(
            scope = unconfinedScope(),
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
        )
        val zip = zipCollection("broken-zip")

        loader.syncWorkspace("ws-a")
        loader.probeArchives(listOf(zip)) { null }

        val probed = assertNotNull(loader.probedByCollectionId["broken-zip"])
        assertTrue(probed.probeFailed)
        assertTrue(probed.entries.isEmpty())
        assertNull(probed.pageCount)
        assertNull(probed.hasComicInfo)
        assertFalse(probed.isMissingComicInfo)
        assertFalse(loader.isProbing("broken-zip"))
    }

    @Test
    fun `replacing running batch does not drop in-flight archive or clear new batch probingIds`() = runTest {
        val standard = StandardTestDispatcher(testScheduler)
        val loader = ArchiveProbeLoader(
            scope = CoroutineScope(standard),
            ioDispatcher = standard,
        )
        val zipA = zipCollection("zip-a")
        val zipB = zipCollection("zip-b")
        var callsA = 0
        var callsB = 0

        loader.syncWorkspace("ws-a")
        loader.probeArchives(listOf(zipA)) {
            callsA++
            sampleIndex(3, hasComicInfo = true)
        }
        assertTrue(loader.isProbing("zip-a"))

        // 在批次 1 尚未执行前由批次 2 替换：A 不得因旧令牌残留被跳过，B 也不得被批次 1 finally 清掉 probingIds。
        loader.probeArchives(listOf(zipA, zipB)) { uri ->
            if (uri.endsWith("zip-a.zip")) {
                callsA++
                sampleIndex(3, hasComicInfo = true)
            } else {
                callsB++
                sampleIndex(5, hasComicInfo = false)
            }
        }
        assertTrue(loader.isProbing("zip-a"))
        assertTrue(loader.isProbing("zip-b"))

        advanceUntilIdle()
        assertEquals(1, callsA, "被取代批次中的 A 必须在批次 2 中真正执行探测")
        assertEquals(1, callsB)
        assertEquals(3, loader.probedByCollectionId["zip-a"]?.pageCount)
        assertEquals(5, loader.probedByCollectionId["zip-b"]?.pageCount)
        assertTrue(loader.probingIds.isEmpty())
    }

    @Test
    fun `workspace probeArchives preserves share prefixed probed sources`() = runTest {
        val loader = ArchiveProbeLoader(
            scope = unconfinedScope(),
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
        )
        val shared = cbzCollection("share:batch1:0", uri = "file:///cache/shared.cbz")
        val wsZip = zipCollection("ws-zip-1")

        loader.syncWorkspace("ws-a")
        loader.probeSingle(shared) { sampleIndex(7, hasComicInfo = true) }
        assertEquals(7, loader.probedByCollectionId[shared.id]?.pageCount)

        loader.probeArchives(listOf(wsZip)) { sampleIndex(2, hasComicInfo = false) }
        assertEquals(7, loader.probedByCollectionId[shared.id]?.pageCount, "工作区批量探测不得驱逐 share:* 探测结果")
        assertEquals(2, loader.probedByCollectionId[wsZip.id]?.pageCount)
    }
}
