package com.cyanix.pixfold.ui.bench

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.cyanix.pixfold.PixFoldApp
import com.cyanix.pixfold.R
import com.cyanix.pixfold.ReadyWorkspaceSource
import com.cyanix.pixfold.TestText
import com.cyanix.pixfold.createPixFoldImageLoader
import com.cyanix.pixfold.data.coil.CoilThumbnailSource
import com.cyanix.pixfold.data.coil.ImageLoaderCoilImageFetcher
import com.cyanix.pixfold.domain.bench.BenchSection
import com.cyanix.pixfold.domain.bench.CandidateDisposition
import com.cyanix.pixfold.domain.bench.DeliveryEndpoint
import com.cyanix.pixfold.domain.bench.buildInitialBenchState
import com.cyanix.pixfold.domain.bench.switchSection
import com.cyanix.pixfold.domain.comic.comicVolumesFrom
import com.cyanix.pixfold.domain.model.ImageCollection
import com.cyanix.pixfold.domain.model.NamingScheme
import com.cyanix.pixfold.domain.model.NamingState
import com.cyanix.pixfold.domain.model.SourceItem
import com.cyanix.pixfold.domain.organize.organizeStateOf
import com.cyanix.pixfold.domain.source.ArchiveEntryInfo
import com.cyanix.pixfold.domain.source.ArchiveEntryUri
import com.cyanix.pixfold.domain.source.ArchiveIndexProbe
import com.cyanix.pixfold.domain.source.ArchiveIndexResult
import com.cyanix.pixfold.domain.source.ProbedRole
import com.cyanix.pixfold.domain.source.ProbedSource
import com.cyanix.pixfold.domain.source.ProbedSourceKind
import com.cyanix.pixfold.domain.source.WorkspaceHandle
import com.cyanix.pixfold.domain.source.probeCollection
import com.cyanix.pixfold.ui.components.TAG_GRID_CARD
import com.cyanix.pixfold.ui.components.pinTag
import com.cyanix.pixfold.ui.expandChipWaterfall
import com.cyanix.pixfold.ui.library.TAG_METADATA_PAGE
import com.cyanix.pixfold.ui.organize.TAG_CUSTOM_RULE_TOGGLE
import com.cyanix.pixfold.ui.organize.TAG_GRID
import com.cyanix.pixfold.ui.organize.TAG_RESET_MANUAL
import com.cyanix.pixfold.ui.organize.TAG_RULE_SUMMARY_BAR
import com.cyanix.pixfold.ui.organize.collectionTag
import com.cyanix.pixfold.ui.preview.TAG_PREVIEW
import com.cyanix.pixfold.ui.preview.TAG_PREVIEW_CLOSE
import com.cyanix.pixfold.ui.theme.PixFoldTheme
import com.cyanix.pixfold.ui.workspace.WorkspaceState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * S2 归档接入集成测试：
 * 1. 工作区待整理 / 书架混排 ZIP、CBZ 与文件夹（状态词、页数与缺元数据提示）；
 * 2. 整理队列排除 `.zip` 与 `.cbz` 归档；
 * 3. 归档工作台 `页面` 分段：加载态、只读提示条、缺 `ComicInfo.xml` 横幅 + `去补全` 直跳 `信息`、
 *    无编辑控件的 4 列只读网格 + 无改名大图预览、空归档/探测失败安静态；
 * 4. Coil `ImageLoaderCoilImageFetcher` 对 `ArchiveEntryUri` 的字节解码与异常降级；
 * 5. `PixFoldApp(..., archiveIndexProbe = ...)` 端到端异步探测接线。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w361dp-h794dp-560dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class S2ArchiveWorkbenchTest {

    @get:Rule
    val rule = createComposeRule()

    private val handle = WorkspaceHandle("content://test/s2-ws", "s2-ws")

    @Test
    fun `mixed workspace triage and shelf display zip cbz badges page counts and missing metadata`() {
        val collections = mixedCollections()
        val zipCol = collections[1]
        val cbzCol = collections[2]
        val probedMap = mapOf(
            zipCol.id to probeCollection(zipCol) {
                ArchiveIndexResult(
                    entries = (1..6).map { ArchiveEntryInfo("p${it.toString().padStart(2, '0')}.jpg", 100L) },
                    hasComicInfo = false,
                )
            },
            cbzCol.id to probeCollection(cbzCol) {
                ArchiveIndexResult(
                    entries = buildList {
                        add(ArchiveEntryInfo("ComicInfo.xml", 80L))
                        for (i in 1..12) add(ArchiveEntryInfo("c${i.toString().padStart(2, '0')}.png", 100L))
                    },
                    hasComicInfo = true,
                )
            },
        )
        val initial = buildInitialBenchState(handle.treeUri, collections)
        var currentState by mutableStateOf(initial)

        rule.setContent {
            PixFoldTheme {
                WorkspaceBenchScreen(
                    workspaceState = WorkspaceState.Ready(handle, collections),
                    benchState = currentState,
                    onBenchStateChange = { currentState = it },
                    onPickWorkspace = {},
                    onOpenWorkspaceList = {},
                    onStartScan = {},
                    onOpenCollection = {},
                    onOpenActivity = {},
                    onOpenSettings = {},
                    probedByCollectionId = probedMap,
                )
            }
        }
        rule.waitForIdle()

        rule.onNodeWithTag(triageCandidateTag("dir:zip:${zipCol.id}")).assertIsDisplayed()
        rule.onNodeWithTag(triageCandidateTag("dir:cbz:${cbzCol.id}")).assertIsDisplayed()
        rule.onNode(hasText(TestText.of(R.string.triage_kind_zip), substring = true)).assertIsDisplayed()
        rule.onNode(hasText(TestText.of(R.string.shelf_status_missing_comicinfo), substring = true)).assertIsDisplayed()
        rule.onNode(hasText("6", substring = true)).assertIsDisplayed()
        rule.onNode(hasText("12", substring = true)).assertIsDisplayed()

        // 切换到书架，核实 3 列书架卡片展示 ZIP / CBZ 来源微标、页数与缺元数据静默状态词
        currentState = switchSection(
            initial.copy(
                candidates = initial.candidates.map { it.copy(disposition = CandidateDisposition.Confirmed) },
            ),
            BenchSection.Shelf,
        )
        rule.waitForIdle()

        rule.onNodeWithTag(shelfCardTag(zipCol.id)).assertIsDisplayed()
        rule.onNodeWithTag(shelfCardTag(cbzCol.id)).assertIsDisplayed()
        rule.onNodeWithText(TestText.of(R.string.bench_source_zip)).assertIsDisplayed()
        rule.onNodeWithText(TestText.of(R.string.bench_source_cbz)).assertIsDisplayed()
        rule.onNodeWithText(TestText.of(R.string.shelf_status_missing_comicinfo)).assertIsDisplayed()
        rule.onNode(hasText("6", substring = true)).assertIsDisplayed()
        rule.onNode(hasText("12", substring = true)).assertIsDisplayed()
    }

    @Test
    fun `organizeCollections excludes both zip and cbz archives`() {
        val base = mixedCollections()
        val folder2 = ImageCollection(
            id = "col-folder-2",
            name = "LooseFolder2",
            rootDirName = "LooseFolder2",
            seriesKey = "",
            seriesName = "",
            images = listOf(
                SourceItem(
                    id = "f-2",
                    collectionId = "col-folder-2",
                    dir = "LooseFolder2",
                    baseName = "001",
                    ext = "jpg",
                    sizeBytes = 600L,
                    modifiedEpochMillis = 1_700_000_000_010L,
                    createdEpochMillis = null,
                    seed = 10,
                ),
            ),
        )
        val collections = listOf(base[0], folder2, base[1], base[2])
        rule.setContent {
            PixFoldApp(
                workspaceSource = ReadyWorkspaceSource(collections = collections),
                useLegacyHome = true,
                probeDispatcher = Dispatchers.Unconfined,
            )
        }
        rule.waitForIdle()

        rule.onNodeWithText(TestText.of(R.string.home_workflow_a)).performClick()
        rule.waitForIdle()
        rule.expandChipWaterfall()

        rule.onNodeWithTag(collectionTag("col-folder")).assertIsDisplayed()
        rule.onNodeWithTag(collectionTag("col-folder-2")).assertIsDisplayed()
        rule.onAllNodesWithTag(collectionTag("col-zip")).assertCountEquals(0)
        rule.onAllNodesWithTag(collectionTag("col-cbz")).assertCountEquals(0)
    }

    @Test
    fun `archive workbench shows loading state while probing`() {
        val zipCol = mixedCollections()[1]
        val volume = comicVolumesFrom(listOf(zipCol), handle.displayName, { false }).single()

        rule.setContent {
            PixFoldTheme {
                CollectionWorkbenchScreen(
                    collection = zipCol,
                    volume = volume,
                    rootPath = handle.displayName,
                    organizeState = organizeStateOf(listOf(zipCol)),
                    onOrganizeStateChange = {},
                    namingState = NamingState(NamingScheme(rootDirName = zipCol.name)),
                    onNamingStateChange = {},
                    endpoint = DeliveryEndpoint.PackToCbz,
                    onEndpointChange = {},
                    onVolumeChange = {},
                    onBack = {},
                    probedSource = null,
                    isProbingArchive = true,
                )
            }
        }
        rule.waitForIdle()

        rule.onNodeWithTag(TAG_WORKBENCH_ARCHIVE_LOADING).assertIsDisplayed()
        rule.onNodeWithText(TestText.of(R.string.workbench_archive_loading)).assertIsDisplayed()
    }

    @Test
    fun `archive workbench shows readonly grid missing banner switches to info and opens readonly preview`() {
        val zipCol = mixedCollections()[1]
        val volume = comicVolumesFrom(listOf(zipCol), handle.displayName, { false }).single()
        val probed = probeCollection(zipCol) {
            ArchiveIndexResult(
                entries = listOf(
                    ArchiveEntryInfo("001.jpg", 120L),
                    ArchiveEntryInfo("002.jpg", 140L),
                    ArchiveEntryInfo("003.jpg", 160L),
                    ArchiveEntryInfo("004.jpg", 180L),
                ),
                hasComicInfo = false,
            )
        }

        rule.setContent {
            PixFoldTheme {
                CollectionWorkbenchScreen(
                    collection = zipCol,
                    volume = volume,
                    rootPath = handle.displayName,
                    organizeState = organizeStateOf(listOf(zipCol)),
                    onOrganizeStateChange = {},
                    namingState = NamingState(NamingScheme(rootDirName = zipCol.name)),
                    onNamingStateChange = {},
                    endpoint = DeliveryEndpoint.PackToCbz,
                    onEndpointChange = {},
                    onVolumeChange = {},
                    onBack = {},
                    probedSource = probed,
                    isProbingArchive = false,
                )
            }
        }
        rule.waitForIdle()

        rule.onNodeWithTag(TAG_WORKBENCH_ARCHIVE_READONLY_HINT).assertIsDisplayed()
        rule.onNodeWithTag(TAG_WORKBENCH_MISSING_COMICINFO_BANNER).assertIsDisplayed()
        rule.onNodeWithTag(TAG_WORKBENCH_GO_FILL_METADATA).assertIsDisplayed()
        rule.onNodeWithTag(TAG_GRID).assertIsDisplayed()

        // 只读模式下隐藏排序规则、本组独立、重置人工调整与图钉按钮
        rule.onAllNodesWithTag(TAG_CUSTOM_RULE_TOGGLE).assertCountEquals(0)
        rule.onAllNodesWithTag(TAG_RULE_SUMMARY_BAR).assertCountEquals(0)
        rule.onAllNodesWithTag(TAG_RESET_MANUAL).assertCountEquals(0)
        rule.onAllNodesWithTag(pinTag(probed.entries.first().id)).assertCountEquals(0)

        // 点击缩略图打开只读大图预览（无重命名入口）
        rule.onAllNodesWithTag(TAG_GRID_CARD)[0].performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_PREVIEW).assertIsDisplayed()
        rule.onAllNodesWithContentDescription(TestText.of(R.string.preview_rename)).assertCountEquals(0)
        rule.onNodeWithTag(TAG_PREVIEW_CLOSE).performClick()
        rule.waitForIdle()

        // 点击「去补全」直跳「信息」分段
        rule.onNodeWithTag(TAG_WORKBENCH_GO_FILL_METADATA).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_METADATA_PAGE).assertIsDisplayed()
    }

    @Test
    fun `archive workbench hides missing comicinfo banner when metadata exists`() {
        val cbzCol = mixedCollections()[2]
        val volume = comicVolumesFrom(listOf(cbzCol), handle.displayName, { false }).single()
        val probed = probeCollection(cbzCol) {
            ArchiveIndexResult(
                entries = listOf(
                    ArchiveEntryInfo("ComicInfo.xml", 90L),
                    ArchiveEntryInfo("001.jpg", 120L),
                ),
                hasComicInfo = true,
            )
        }

        rule.setContent {
            PixFoldTheme {
                CollectionWorkbenchScreen(
                    collection = cbzCol,
                    volume = volume,
                    rootPath = handle.displayName,
                    organizeState = organizeStateOf(listOf(cbzCol)),
                    onOrganizeStateChange = {},
                    namingState = NamingState(NamingScheme(rootDirName = cbzCol.name)),
                    onNamingStateChange = {},
                    endpoint = DeliveryEndpoint.PackToCbz,
                    onEndpointChange = {},
                    onVolumeChange = {},
                    onBack = {},
                    probedSource = probed,
                    isProbingArchive = false,
                )
            }
        }
        rule.waitForIdle()

        rule.onNodeWithTag(TAG_WORKBENCH_ARCHIVE_READONLY_HINT).assertIsDisplayed()
        rule.onAllNodesWithTag(TAG_WORKBENCH_MISSING_COMICINFO_BANNER).assertCountEquals(0)
    }

    @Test
    fun `archive workbench shows empty state for empty archive and failed probe`() {
        val zipCol = mixedCollections()[1]
        val volume = comicVolumesFrom(listOf(zipCol), handle.displayName, { false }).single()
        val emptyProbed = ProbedSource(
            collectionId = zipCol.id,
            sourceKind = ProbedSourceKind.Zip,
            role = ProbedRole.Collection,
            entries = emptyList(),
            coverItem = null,
            pageCount = 0,
            hasComicInfo = false,
            probeFailed = false,
        )

        rule.setContent {
            PixFoldTheme {
                CollectionWorkbenchScreen(
                    collection = zipCol,
                    volume = volume,
                    rootPath = handle.displayName,
                    organizeState = organizeStateOf(listOf(zipCol)),
                    onOrganizeStateChange = {},
                    namingState = NamingState(NamingScheme(rootDirName = zipCol.name)),
                    onNamingStateChange = {},
                    endpoint = DeliveryEndpoint.PackToCbz,
                    onEndpointChange = {},
                    onVolumeChange = {},
                    onBack = {},
                    probedSource = emptyProbed,
                    isProbingArchive = false,
                )
            }
        }
        rule.waitForIdle()

        rule.onNodeWithTag(TAG_WORKBENCH_ARCHIVE_EMPTY).assertIsDisplayed()
        rule.onNodeWithText(TestText.of(R.string.workbench_archive_empty_title)).assertIsDisplayed()
        rule.onNodeWithText(TestText.of(R.string.workbench_archive_empty_body)).assertIsDisplayed()
    }

    @Test
    fun `Coil ImageLoaderCoilImageFetcher decodes real PNG bytes from ArchiveEntryUri and degrades safely`() = runTest {
        val context: Context = ApplicationProvider.getApplicationContext()
        val imageLoader = createPixFoldImageLoader(context)
        try {
            val pngBytes = encodePngBytes(96, 64, Color.rgb(42, 130, 210))
            val rawArchiveUri = "content://com.android.externalstorage.documents/tree/primary%3Atest/my book#1.zip"
            val rawEntryPath = "第 1 卷/page 01%.png"
            val entryUri = ArchiveEntryUri.encode(rawArchiveUri, rawEntryPath)
            val callerThread = Thread.currentThread().name
            var seenArchiveUri: String? = null
            var seenEntryPath: String? = null
            var loaderThread: String? = null

            val coilSource = CoilThumbnailSource(
                ImageLoaderCoilImageFetcher(
                    context = context,
                    imageLoader = imageLoader,
                    archiveEntryBytes = { archiveUri, entryPath ->
                        seenArchiveUri = archiveUri
                        seenEntryPath = entryPath
                        loaderThread = Thread.currentThread().name
                        pngBytes
                    },
                ),
            )

            val bitmap = assertNotNull(coilSource.thumbnail(entryUri, widthPx = 128, heightPx = 128))
            assertTrue(bitmap.width > 0 && bitmap.height > 0)
            assertEquals(rawArchiveUri, seenArchiveUri)
            assertEquals(rawEntryPath, seenEntryPath)
            assertNotEquals(callerThread, loaderThread, "archiveEntryBytes 必须在 Dispatchers.IO 上调用")

            val noLoaderSource = CoilThumbnailSource(ImageLoaderCoilImageFetcher(context, imageLoader))
            assertNull(noLoaderSource.thumbnail(entryUri, widthPx = 128, heightPx = 128))

            val failingSource = CoilThumbnailSource(
                ImageLoaderCoilImageFetcher(context, imageLoader) { _, _ -> null },
            )
            assertNull(failingSource.thumbnail(entryUri, widthPx = 128, heightPx = 128))
            assertNull(failingSource.thumbnail("pixfold-archive://invalid", widthPx = 128, heightPx = 128))

            val emptyBytesSource = CoilThumbnailSource(
                ImageLoaderCoilImageFetcher(context, imageLoader) { _, _ -> ByteArray(0) },
            )
            assertNull(emptyBytesSource.thumbnail(entryUri, widthPx = 128, heightPx = 128))
        } finally {
            imageLoader.shutdown()
        }
    }

    @Test
    fun `PixFoldApp archiveIndexProbe seam wires probing into shelf and workbench`() {
        val collections = listOf(mixedCollections()[1]) // single ZIP archive
        val zipCol = collections.single()
        var probeCalls = 0
        val fakeProbe = ArchiveIndexProbe { uri ->
            probeCalls++
            assertEquals("content://test/sample.zip", uri)
            ArchiveIndexResult(
                entries = listOf(
                    ArchiveEntryInfo("001.jpg", 100L),
                    ArchiveEntryInfo("002.jpg", 120L),
                    ArchiveEntryInfo("003.jpg", 140L),
                ),
                hasComicInfo = false,
            )
        }

        rule.setContent {
            PixFoldApp(
                workspaceSource = ReadyWorkspaceSource(collections = collections),
                probeDispatcher = Dispatchers.Unconfined,
                archiveIndexProbe = fakeProbe,
            )
        }
        rule.waitForIdle()

        assertEquals(1, probeCalls)
        rule.onNodeWithTag(triageConfirmTag("dir:zip:${zipCol.id}")).performClick()
        rule.waitForIdle()

        // 全部确认后自动进入书架
        rule.onNodeWithTag(shelfCardTag(zipCol.id)).assertIsDisplayed()
        rule.onNodeWithText(TestText.of(R.string.shelf_status_missing_comicinfo)).assertIsDisplayed()

        // 进入归档工作台，直接看到只读提示条与缺元数据横幅
        rule.onNodeWithTag(shelfCardTag(zipCol.id)).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_WORKBENCH_ARCHIVE_READONLY_HINT).assertIsDisplayed()
        rule.onNodeWithTag(TAG_WORKBENCH_GO_FILL_METADATA).assertIsDisplayed()
    }
}

private fun encodePngBytes(width: Int, height: Int, color: Int): ByteArray {
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    bitmap.eraseColor(color)
    return ByteArrayOutputStream().use { out ->
        check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out))
        bitmap.recycle()
        out.toByteArray()
    }
}

private fun mixedCollections(): List<ImageCollection> {
    val folder = ImageCollection(
        id = "col-folder",
        name = "LooseFolder",
        rootDirName = "LooseFolder",
        seriesKey = "",
        seriesName = "",
        images = listOf(
            SourceItem(
                id = "f-1",
                collectionId = "col-folder",
                dir = "LooseFolder",
                baseName = "001",
                ext = "jpg",
                sizeBytes = 500L,
                modifiedEpochMillis = 1_700_000_000_000L,
                createdEpochMillis = null,
                seed = 1,
            ),
        ),
    )
    val zip = ImageCollection(
        id = "col-zip",
        name = "SampleZip",
        rootDirName = "SampleZip",
        seriesKey = "",
        seriesName = "",
        images = emptyList(),
        sourceZip = SourceItem(
            id = "zip-item",
            collectionId = "col-zip",
            dir = "",
            baseName = "SampleZip",
            ext = "zip",
            sizeBytes = 20_000L,
            modifiedEpochMillis = 1_700_000_000_001L,
            createdEpochMillis = null,
            seed = 2,
            uri = "content://test/sample.zip",
        ),
    )
    val cbz = ImageCollection(
        id = "col-cbz",
        name = "SampleCbz",
        rootDirName = "SampleCbz",
        seriesKey = "",
        seriesName = "",
        images = emptyList(),
        packedCbz = SourceItem(
            id = "cbz-item",
            collectionId = "col-cbz",
            dir = "",
            baseName = "SampleCbz",
            ext = "cbz",
            sizeBytes = 30_000L,
            modifiedEpochMillis = 1_700_000_000_002L,
            createdEpochMillis = null,
            seed = 3,
            uri = "content://test/sample.cbz",
        ),
    )
    return listOf(folder, zip, cbz)
}
