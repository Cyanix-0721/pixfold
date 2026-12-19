package com.cyanix.pixfold.ui.bench

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import com.cyanix.pixfold.domain.bench.BenchSection
import com.cyanix.pixfold.domain.bench.CandidateDisposition
import com.cyanix.pixfold.domain.bench.DeliveryEndpoint
import com.cyanix.pixfold.domain.bench.WorkbenchTab
import com.cyanix.pixfold.domain.bench.buildInitialBenchState
import com.cyanix.pixfold.domain.bench.confirmAllHighConfidence
import com.cyanix.pixfold.domain.bench.markRecentCollection
import com.cyanix.pixfold.domain.bench.switchSection
import com.cyanix.pixfold.domain.comic.comicVolumesFrom
import com.cyanix.pixfold.domain.model.ImageCollection
import com.cyanix.pixfold.domain.model.LangChoice
import com.cyanix.pixfold.domain.model.NamingScheme
import com.cyanix.pixfold.domain.model.NamingState
import com.cyanix.pixfold.domain.model.SourceItem
import com.cyanix.pixfold.domain.organize.organizeStateOf
import com.cyanix.pixfold.domain.settings.AccentChoice
import com.cyanix.pixfold.domain.settings.PixFoldSettings
import com.cyanix.pixfold.domain.settings.ThemeMode
import com.cyanix.pixfold.domain.source.ArchiveEntryInfo
import com.cyanix.pixfold.domain.source.ArchiveIndexResult
import com.cyanix.pixfold.domain.source.ProbedSource
import com.cyanix.pixfold.domain.source.WorkspaceHandle
import com.cyanix.pixfold.domain.source.probeCollection
import com.cyanix.pixfold.ui.LivePreviewConfig
import com.cyanix.pixfold.ui.PixFoldNativeTestHost
import com.cyanix.pixfold.ui.PixFoldUiTestDefaults
import com.cyanix.pixfold.ui.workspace.LocalThumbnailSource
import com.cyanix.pixfold.ui.workspace.ThumbnailSource
import com.cyanix.pixfold.ui.workspace.WorkspaceState
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assume
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

/**
 * S2 归档探测与只读预览出图套件（受 `-Dpixfold.preview.outDir` 门控）。
 *
 * 未显式传入 `-Dpixfold.preview.outDir` 时（常规单测与四道闸门）全部跳过，
 * 避免预览截图污染 `src/test/snapshots/` 既有黄金图基线。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = PixFoldUiTestDefaults.QUALIFIER_ZH_PHONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class S2SourceProbeRenderTest {

    @get:Rule
    val rule = createComposeRule()

    private val pureBlackSettings = PixFoldSettings(
        themeMode = ThemeMode.Dark,
        accent = AccentChoice.Default,
        pureBlack = true,
    )

    private val lightSettings = PixFoldSettings(
        themeMode = ThemeMode.Light,
        accent = AccentChoice.Default,
        pureBlack = false,
    )

    private val workspaceHandle = WorkspaceHandle(
        treeUri = "content://com.android.externalstorage.documents/tree/primary%3AComics%2Ftest",
        displayName = "test",
    )

    private val sampleThumbs = SampleArchiveThumbnailSource()

    @Before
    fun requirePreviewOutDir() {
        Assume.assumeTrue(
            "S2 previews render only when ${LivePreviewConfig.PROP_OUT_DIR} is set",
            !System.getProperty(LivePreviewConfig.PROP_OUT_DIR).isNullOrBlank(),
        )
    }

    @Test
    fun render_s2_triage_mixed() {
        val collections = s2TriageCollections()
        val probedMap = s2TriageProbedMap(collections)
        val initial = buildInitialBenchState(
            workspaceKey = workspaceHandle.treeUri,
            collections = collections,
        )
        val benchState = initial.copy(
            expandedFolders = initial.expandedFolders + setOf("みくろぺえじ"),
        )
        captureBothThemes(baseName = "s2_triage_mixed") {
            WorkspaceBenchScreen(
                workspaceState = WorkspaceState.Ready(
                    handle = workspaceHandle,
                    collections = collections,
                ),
                benchState = benchState,
                onBenchStateChange = {},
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

    @Test
    fun render_s2_shelf_mixed() {
        val collections = s2ShelfCollections()
        val probedMap = s2ShelfProbedMap(collections)
        val rawVolumes = comicVolumesFrom(
            collections = collections,
            rootDisplayName = workspaceHandle.displayName,
            outputExists = { false },
        )
        val volumeById = rawVolumes.associateBy { it.id }.toMutableMap()
        volumeById["s2-sh-folder-v1"] = volumeById.getValue("s2-sh-folder-v1").copy(
            language = LangChoice.Ja,
            volume = 1,
        )
        volumeById["s2-sh-zip-v2"] = volumeById.getValue("s2-sh-zip-v2").copy(
            language = LangChoice.Ja,
            volume = 2,
        )
        volumeById["s2-sh-cbz-v3"] = volumeById.getValue("s2-sh-cbz-v3").copy(
            language = LangChoice.Ja,
            volume = 3,
            packedPageCount = 24,
        )
        volumeById["s2-sh-loose-folder"] = volumeById.getValue("s2-sh-loose-folder").copy(
            volume = null,
        )

        val confirmed = confirmAllHighConfidence(
            buildInitialBenchState(workspaceKey = workspaceHandle.treeUri, collections = collections),
        ).let { state ->
            state.copy(
                candidates = state.candidates.map { it.copy(disposition = CandidateDisposition.Confirmed) },
            )
        }
        val shelfState = markRecentCollection(
            switchSection(confirmed, BenchSection.Shelf),
            "s2-sh-zip-v2",
        )

        captureBothThemes(baseName = "s2_shelf_mixed") {
            WorkspaceBenchScreen(
                workspaceState = WorkspaceState.Ready(
                    handle = workspaceHandle,
                    collections = collections,
                ),
                benchState = shelfState,
                onBenchStateChange = {},
                onPickWorkspace = {},
                onOpenWorkspaceList = {},
                onStartScan = {},
                onOpenCollection = {},
                onOpenActivity = {},
                onOpenSettings = {},
                volumeByCollectionId = volumeById,
                probedByCollectionId = probedMap,
            )
        }
    }

    @Test
    fun render_s2_workbench_archive_pages() {
        val collection = s2ArchiveWorkbenchCollection()
        val probed = probeArchive(
            collection = collection,
            pageCount = 12,
            hasComicInfo = false,
            ext = "jpg",
        )
        val volume = comicVolumesFrom(
            collections = listOf(collection),
            rootDisplayName = workspaceHandle.displayName,
            outputExists = { false },
        ).single().copy(
            language = LangChoice.Ja,
            volume = 2,
        )

        captureBothThemes(baseName = "s2_workbench_archive_pages") {
            CollectionWorkbenchScreen(
                collection = collection,
                volume = volume,
                rootPath = workspaceHandle.displayName,
                organizeState = organizeStateOf(listOf(collection)),
                onOrganizeStateChange = {},
                namingState = NamingState(scheme = NamingScheme(rootDirName = collection.name)),
                onNamingStateChange = {},
                endpoint = DeliveryEndpoint.PackToCbz,
                onEndpointChange = {},
                onVolumeChange = {},
                onBack = {},
                initialTab = WorkbenchTab.Pages,
                probedSource = probed,
                isProbingArchive = false,
            )
        }
    }

    private fun captureBothThemes(
        baseName: String,
        content: @Composable () -> Unit,
    ) {
        var settings by mutableStateOf(pureBlackSettings)
        rule.setContent {
            PixFoldNativeTestHost(settings = settings) {
                CompositionLocalProvider(LocalThumbnailSource provides sampleThumbs) {
                    content()
                }
            }
        }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage(
            filePath = LivePreviewConfig.snapshotPath("${baseName}_pure_black"),
        )

        settings = lightSettings
        rule.waitForIdle()
        rule.onRoot().captureRoboImage(
            filePath = LivePreviewConfig.snapshotPath("${baseName}_light"),
        )
    }
}

private fun s2PreviewImages(
    collectionId: String,
    dir: String,
    count: Int,
    seedBase: Int,
): List<SourceItem> = (1..count).map { index ->
    SourceItem(
        id = "$collectionId-$index",
        collectionId = collectionId,
        dir = dir,
        baseName = index.toString().padStart(3, '0'),
        ext = "jpg",
        sizeBytes = 240_000L + (seedBase + index) * 1_024L,
        modifiedEpochMillis = 1_734_500_000_000L + index * 60_000L,
        createdEpochMillis = null,
        seed = seedBase + index,
    )
}

private fun s2ZipItem(
    id: String,
    collectionId: String,
    dir: String,
    baseName: String,
    seed: Int,
): SourceItem = SourceItem(
    id = id,
    collectionId = collectionId,
    dir = dir,
    baseName = baseName,
    ext = "zip",
    sizeBytes = 28_500_000L,
    modifiedEpochMillis = 1_734_480_000_000L + seed * 1_000L,
    createdEpochMillis = null,
    seed = seed,
    uri = "content://com.android.externalstorage.documents/tree/primary%3AComics%2Ftest/$baseName.zip",
)

private fun s2CbzItem(
    id: String,
    collectionId: String,
    dir: String,
    baseName: String,
    seed: Int,
): SourceItem = SourceItem(
    id = id,
    collectionId = collectionId,
    dir = dir,
    baseName = baseName,
    ext = "cbz",
    sizeBytes = 41_200_000L,
    modifiedEpochMillis = 1_734_450_000_000L + seed * 1_000L,
    createdEpochMillis = null,
    seed = seed,
    uri = "content://com.android.externalstorage.documents/tree/primary%3AComics%2Ftest/$baseName.cbz",
)

private fun probeArchive(
    collection: ImageCollection,
    pageCount: Int,
    hasComicInfo: Boolean,
    ext: String = "jpg",
): ProbedSource = probeCollection(collection) {
    ArchiveIndexResult(
        entries = buildList {
            if (hasComicInfo) add(ArchiveEntryInfo("ComicInfo.xml", 640L))
            for (i in 1..pageCount) {
                add(ArchiveEntryInfo("${i.toString().padStart(3, '0')}.$ext", 220_000L + i * 2_048L))
            }
        },
        hasComicInfo = hasComicInfo,
    )
}

private fun s2TriageCollections(): List<ImageCollection> = listOf(
    ImageCollection(
        id = "s2-tr-c106-1",
        name = "C106のおまけ 第01巻",
        rootDirName = "C106のおまけ 第01巻",
        seriesKey = "みくろぺえじ/C106のおまけ",
        seriesName = "C106のおまけ",
        images = s2PreviewImages("s2-tr-c106-1", "みくろぺえじ/C106のおまけ/01", 12, 100),
    ),
    ImageCollection(
        id = "s2-tr-c106-2",
        name = "C106のおまけ 第02巻",
        rootDirName = "C106のおまけ 第02巻",
        seriesKey = "みくろぺえじ/C106のおまけ",
        seriesName = "C106のおまけ",
        images = s2PreviewImages("s2-tr-c106-2", "みくろぺえじ/C106のおまけ/02", 14, 150),
    ),
    ImageCollection(
        id = "s2-tr-zip-mikuro",
        name = "[みくろぺえじ] おまけラフ集",
        rootDirName = "[みくろぺえじ] おまけラフ集",
        seriesKey = "みくろぺえじ",
        seriesName = "みくろぺえじ",
        images = emptyList(),
        sourceZip = s2ZipItem(
            id = "s2-tr-zip-mikuro-file",
            collectionId = "s2-tr-zip-mikuro",
            dir = "みくろぺえじ",
            baseName = "[みくろぺえじ] おまけラフ集",
            seed = 210,
        ),
    ),
    ImageCollection(
        id = "s2-tr-cbz-mikuro",
        name = "[みくろぺえじ] 旧作総集編",
        rootDirName = "[みくろぺえじ] 旧作総集編",
        seriesKey = "みくろぺえじ",
        seriesName = "みくろぺえじ",
        images = emptyList(),
        packedCbz = s2CbzItem(
            id = "s2-tr-cbz-mikuro-file",
            collectionId = "s2-tr-cbz-mikuro",
            dir = "みくろぺえじ",
            baseName = "[みくろぺえじ] 旧作総集編",
            seed = 250,
        ),
    ),
    ImageCollection(
        id = "s2-tr-root-zip",
        name = "[青水庵] 夏コミ新刊",
        rootDirName = "[青水庵] 夏コミ新刊",
        seriesKey = "",
        seriesName = "",
        images = emptyList(),
        sourceZip = s2ZipItem(
            id = "s2-tr-root-zip-file",
            collectionId = "s2-tr-root-zip",
            dir = "",
            baseName = "[青水庵] 夏コミ新刊",
            seed = 310,
        ),
    ),
    ImageCollection(
        id = "s2-tr-root-cbz",
        name = "[青水庵] 海辺の記録 総集編",
        rootDirName = "[青水庵] 海辺の記録 総集編",
        seriesKey = "",
        seriesName = "",
        images = emptyList(),
        packedCbz = s2CbzItem(
            id = "s2-tr-root-cbz-file",
            collectionId = "s2-tr-root-cbz",
            dir = "",
            baseName = "[青水庵] 海辺の記録 総集編",
            seed = 360,
        ),
    ),
    ImageCollection(
        id = "s2-tr-download",
        name = "download-2024-10",
        rootDirName = "download-2024-10",
        seriesKey = "",
        seriesName = "",
        images = s2PreviewImages("s2-tr-download", "download-2024-10", 31, 400),
    ),
)

private fun s2TriageProbedMap(collections: List<ImageCollection>): Map<String, ProbedSource> {
    val byId = collections.associateBy { it.id }
    return mapOf(
        "s2-tr-zip-mikuro" to probeArchive(
            collection = byId.getValue("s2-tr-zip-mikuro"),
            pageCount = 8,
            hasComicInfo = false,
            ext = "jpg",
        ),
        "s2-tr-cbz-mikuro" to probeArchive(
            collection = byId.getValue("s2-tr-cbz-mikuro"),
            pageCount = 32,
            hasComicInfo = true,
            ext = "png",
        ),
        "s2-tr-root-zip" to probeArchive(
            collection = byId.getValue("s2-tr-root-zip"),
            pageCount = 18,
            hasComicInfo = false,
            ext = "jpg",
        ),
        "s2-tr-root-cbz" to probeArchive(
            collection = byId.getValue("s2-tr-root-cbz"),
            pageCount = 24,
            hasComicInfo = true,
            ext = "webp",
        ),
    )
}

private fun s2ShelfCollections(): List<ImageCollection> = listOf(
    ImageCollection(
        id = "s2-sh-folder-v1",
        name = "[青水庵] 海辺の記録 01",
        rootDirName = "[青水庵] 海辺の記録 01",
        seriesKey = "青水庵/海辺の記録",
        seriesName = "[青水庵] 海辺の記録",
        images = s2PreviewImages("s2-sh-folder-v1", "青水庵/海辺の記録/01", 31, 500),
    ),
    ImageCollection(
        id = "s2-sh-zip-v2",
        name = "[青水庵] 海辺の記録 02",
        rootDirName = "[青水庵] 海辺の記録 02",
        seriesKey = "青水庵/海辺の記録",
        seriesName = "[青水庵] 海辺の記録",
        images = emptyList(),
        sourceZip = s2ZipItem(
            id = "s2-sh-zip-v2-file",
            collectionId = "s2-sh-zip-v2",
            dir = "青水庵/海辺の記録",
            baseName = "[青水庵] 海辺の記録 02",
            seed = 550,
        ),
    ),
    ImageCollection(
        id = "s2-sh-cbz-v3",
        name = "[青水庵] 海辺の記録 03",
        rootDirName = "[青水庵] 海辺の記録 03",
        seriesKey = "青水庵/海辺の記録",
        seriesName = "[青水庵] 海辺の記録",
        images = emptyList(),
        packedCbz = s2CbzItem(
            id = "s2-sh-cbz-v3-file",
            collectionId = "s2-sh-cbz-v3",
            dir = "青水庵/海辺の記録",
            baseName = "[青水庵] 海辺の記録 03",
            seed = 600,
        ),
    ),
    ImageCollection(
        id = "s2-sh-loose-folder",
        name = "download-2024-10",
        rootDirName = "download-2024-10",
        seriesKey = "",
        seriesName = "",
        images = s2PreviewImages("s2-sh-loose-folder", "download-2024-10", 18, 650),
    ),
    ImageCollection(
        id = "s2-sh-loose-zip-paper",
        name = "ラフ画アーカイブ",
        rootDirName = "ラフ画アーカイブ",
        seriesKey = "",
        seriesName = "",
        images = emptyList(),
        sourceZip = s2ZipItem(
            id = "s2-sh-loose-zip-paper-file",
            collectionId = "s2-sh-loose-zip-paper",
            dir = "",
            baseName = "ラフ画アーカイブ",
            seed = 700,
        ),
    ),
    ImageCollection(
        id = "s2-sh-loose-cbz-missing",
        name = "古い単本アーカイブ",
        rootDirName = "古い単本アーカイブ",
        seriesKey = "",
        seriesName = "",
        images = emptyList(),
        packedCbz = s2CbzItem(
            id = "s2-sh-loose-cbz-missing-file",
            collectionId = "s2-sh-loose-cbz-missing",
            dir = "",
            baseName = "古い単本アーカイブ",
            seed = 750,
        ),
    ),
)

private fun s2ShelfProbedMap(collections: List<ImageCollection>): Map<String, ProbedSource> {
    val byId = collections.associateBy { it.id }
    return mapOf(
        "s2-sh-zip-v2" to probeArchive(
            collection = byId.getValue("s2-sh-zip-v2"),
            pageCount = 28,
            hasComicInfo = false,
            ext = "jpg",
        ),
        "s2-sh-cbz-v3" to probeArchive(
            collection = byId.getValue("s2-sh-cbz-v3"),
            pageCount = 24,
            hasComicInfo = true,
            ext = "png",
        ),
        "s2-sh-loose-cbz-missing" to probeArchive(
            collection = byId.getValue("s2-sh-loose-cbz-missing"),
            pageCount = 40,
            hasComicInfo = false,
            ext = "webp",
        ),
    )
}

private fun s2ArchiveWorkbenchCollection(): ImageCollection = ImageCollection(
    id = "s2-wb-zip",
    name = "[青水庵] 海辺の記録 第02巻",
    rootDirName = "[青水庵] 海辺の記録 第02巻",
    seriesKey = "青水庵/海辺の記録",
    seriesName = "[青水庵] 海辺の記録",
    images = emptyList(),
    sourceZip = s2ZipItem(
        id = "s2-wb-zip-file",
        collectionId = "s2-wb-zip",
        dir = "青水庵/海辺の記録",
        baseName = "[青水庵] 海辺の記録 第02巻",
        seed = 900,
    ),
)

/**
 * 同步返回确定性示例封页/漫画页位图，使 `pixfold-archive://` URI 在预览出图中呈现真实画面层级。
 */
private class SampleArchiveThumbnailSource : ThumbnailSource {
    private val cache = HashMap<String, ImageBitmap>()

    private val palettes = listOf(
        intArrayOf(Color.rgb(224, 206, 186), Color.rgb(168, 134, 108), Color.rgb(66, 50, 42)),
        intArrayOf(Color.rgb(198, 214, 226), Color.rgb(112, 146, 174), Color.rgb(42, 62, 78)),
        intArrayOf(Color.rgb(212, 222, 202), Color.rgb(130, 156, 118), Color.rgb(48, 66, 46)),
        intArrayOf(Color.rgb(232, 210, 208), Color.rgb(176, 128, 132), Color.rgb(74, 46, 52)),
        intArrayOf(Color.rgb(216, 208, 228), Color.rgb(138, 124, 168), Color.rgb(54, 46, 76)),
        intArrayOf(Color.rgb(228, 222, 198), Color.rgb(166, 150, 98), Color.rgb(68, 58, 38)),
    )

    override suspend fun thumbnail(uri: String, widthPx: Int, heightPx: Int): ImageBitmap =
        render(uri)

    override fun peek(uri: String): ImageBitmap? =
        if (uri.startsWith("pixfold-archive://")) render(uri) else null

    private fun render(uri: String): ImageBitmap = cache.getOrPut(uri) {
        val hash = abs(uri.hashCode())
        val pal = palettes[hash % palettes.size]
        val w = 240
        val h = 360
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), pal[0], pal[1], Shader.TileMode.CLAMP)
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bgPaint)

        // 模拟漫画内页分格 / 封面构图线条
        val panelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pal[2]
            alpha = 46
        }
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pal[2]
            alpha = 110
            style = Paint.Style.STROKE
            strokeWidth = 3f
        }
        val margin = 16f
        val splitY = 128f + (hash % 5) * 14f
        val topRect = RectF(margin, margin, w - margin, splitY)
        val bottomLeft = RectF(margin, splitY + 12f, w * 0.56f, h - margin)
        val bottomRight = RectF(w * 0.56f + 10f, splitY + 12f, w - margin, h - margin)

        canvas.drawRoundRect(topRect, 6f, 6f, panelPaint)
        canvas.drawRoundRect(topRect, 6f, 6f, strokePaint)
        canvas.drawCircle(
            topRect.left + topRect.width() * (0.3f + (hash % 4) * 0.12f),
            topRect.centerY(),
            28f + (hash % 3) * 8f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = pal[2]
                alpha = 72
            },
        )
        canvas.drawRoundRect(bottomLeft, 6f, 6f, panelPaint)
        canvas.drawRoundRect(bottomLeft, 6f, 6f, strokePaint)
        canvas.drawRoundRect(bottomRight, 6f, 6f, strokePaint)

        val stripePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = pal[2]
            alpha = 60
            strokeWidth = 4f
        }
        canvas.drawLine(bottomRight.left + 12f, bottomRight.top + 28f, bottomRight.right - 12f, bottomRight.top + 28f, stripePaint)
        canvas.drawLine(bottomRight.left + 12f, bottomRight.top + 48f, bottomRight.right - 22f, bottomRight.top + 48f, stripePaint)
        canvas.drawLine(bottomRight.left + 12f, bottomRight.top + 68f, bottomRight.right - 16f, bottomRight.top + 68f, stripePaint)

        bmp.asImageBitmap()
    }
}
