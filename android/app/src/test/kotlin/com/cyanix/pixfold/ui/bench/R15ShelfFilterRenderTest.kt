package com.cyanix.pixfold.ui.bench

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import com.cyanix.pixfold.domain.bench.BenchSection
import com.cyanix.pixfold.domain.bench.SavedTag
import com.cyanix.pixfold.domain.bench.ShelfFilterState
import com.cyanix.pixfold.domain.bench.ShelfSourceStatusFilter
import com.cyanix.pixfold.domain.bench.TagLibraryState
import com.cyanix.pixfold.domain.bench.WorkspaceBenchState
import com.cyanix.pixfold.domain.bench.buildInitialBenchState
import com.cyanix.pixfold.domain.bench.confirmAllHighConfidence
import com.cyanix.pixfold.domain.bench.switchSection
import com.cyanix.pixfold.domain.model.ComicVolume
import com.cyanix.pixfold.domain.model.ImageCollection
import com.cyanix.pixfold.domain.model.SourceItem
import com.cyanix.pixfold.domain.model.Suggestion
import com.cyanix.pixfold.domain.settings.AccentChoice
import com.cyanix.pixfold.domain.settings.PixFoldSettings
import com.cyanix.pixfold.domain.settings.ThemeMode
import com.cyanix.pixfold.domain.source.WorkspaceHandle
import com.cyanix.pixfold.ui.LivePreviewConfig
import com.cyanix.pixfold.ui.PixFoldNativeTestHost
import com.cyanix.pixfold.ui.PixFoldUiTestDefaults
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

internal data class R15SampleShelf(
    val handle: WorkspaceHandle,
    val collections: List<ImageCollection>,
    val benchState: WorkspaceBenchState,
    val volumes: Map<String, ComicVolume>,
    val tagLibrary: TagLibraryState,
)

internal fun buildR15SampleShelf(): R15SampleShelf {
    val handle = WorkspaceHandle(
        treeUri = "content://com.android.externalstorage.documents/tree/primary%3Atest",
        displayName = "test",
    )
    fun page(colId: String, name: String, seed: Int) = SourceItem(
        id = "$colId-$name",
        collectionId = colId,
        dir = colId,
        baseName = name.substringBeforeLast('.'),
        ext = name.substringAfterLast('.'),
        sizeBytes = 128_000L,
        modifiedEpochMillis = 1_000L,
        createdEpochMillis = 1_000L,
        seed = seed,
    )
    val c1 = ImageCollection(
        id = "col-s1-v1",
        name = "[夜明] 夜航日志 第01卷",
        rootDirName = "夜航日志",
        images = listOf(page("col-s1-v1", "001.jpg", 11), page("col-s1-v1", "002.jpg", 12)),
        seriesKey = "夜航日志",
        seriesName = "夜航日志",
    )
    val c2 = ImageCollection(
        id = "col-s1-v2",
        name = "[夜明] 夜航日志 第02卷",
        rootDirName = "夜航日志",
        images = listOf(page("col-s1-v2", "001.jpg", 21), page("col-s1-v2", "002.jpg", 22)),
        seriesKey = "夜航日志",
        seriesName = "夜航日志",
    )
    val c3 = ImageCollection(
        id = "col-s2-v1",
        name = "[星见] 星海遗录 Vol.01",
        rootDirName = "星海遗录",
        images = listOf(page("col-s2-v1", "001.jpg", 31)),
        seriesKey = "星海遗录",
        seriesName = "星海遗录",
    )
    val c4 = ImageCollection(
        id = "col-s2-v2",
        name = "星海遗录 Vol.02.cbz",
        rootDirName = "星海遗录",
        images = emptyList(),
        seriesKey = "星海遗录",
        seriesName = "星海遗录",
        packedCbz = page("col-s2-v2", "星海遗录 Vol.02.cbz", 41),
    )
    val c5 = ImageCollection(
        id = "col-loose-1",
        name = "夏日短篇集",
        rootDirName = "夏日短篇集",
        images = listOf(page("col-loose-1", "001.jpg", 51)),
    )
    val c6 = ImageCollection(
        id = "col-loose-2",
        name = "未分类草稿图集",
        rootDirName = "未分类草稿图集",
        images = listOf(page("col-loose-2", "001.jpg", 61)),
    )
    val collections = listOf(c1, c2, c3, c4, c5, c6)

    fun vol(
        col: ImageCollection,
        title: String,
        series: String,
        writer: String,
        volumeNo: Int?,
        tags: List<String>,
        cbzName: String,
        sourceCbz: String? = null,
    ) = ComicVolume(
        id = col.id,
        dirPath = "${col.seriesKey}/${col.name}".trimStart('/'),
        pages = col.images,
        titleSug = Suggestion(title, "dir"),
        seriesSug = Suggestion(series, "dir"),
        writerSug = Suggestion(writer, "dir"),
        volumeSug = Suggestion(volumeNo, "dir"),
        langSug = Suggestion(null, ""),
        outputDirSug = "test",
        outputExists = false,
        title = title,
        series = series,
        writer = writer,
        volume = volumeNo,
        cbzFileName = cbzName,
        outputDir = "test",
        tags = tags,
        sourceCbzFileName = sourceCbz,
        packedPageCount = if (sourceCbz != null) 24 else null,
        comicInfoProbed = true,
    )

    val volumes = mapOf(
        c1.id to vol(c1, "夜航日志", "夜航日志", "夜明", 1, listOf("全彩", "单行本", "汉化"), "夜航日志 第01卷.cbz"),
        c2.id to vol(c2, "夜航日志", "夜航日志", "夜明", 2, listOf("全彩", "单行本"), "夜航日志 第02卷.cbz"),
        c3.id to vol(c3, "星海遗录", "星海遗录", "星见", 1, listOf("单行本", "科幻"), "星海遗录 Vol.01.cbz"),
        c4.id to vol(c4, "星海遗录", "星海遗录", "", 2, listOf("全彩", "单行本", "无修"), "星海遗录 Vol.02.cbz", sourceCbz = "星海遗录 Vol.02.cbz"),
        c5.id to vol(c5, "夏日短篇集", "夏日短篇集", "海风", null, listOf("短篇", "全彩"), "夏日短篇集.cbz"),
        c6.id to vol(c6, "未分类草稿图集", "未分类草稿图集", "", null, emptyList(), "未分类草稿图集.cbz"),
    )

    val benchState = switchSection(
        confirmAllHighConfidence(buildInitialBenchState(handle.treeUri, collections)),
        BenchSection.Shelf,
    ).copy(recentCollectionId = c5.id)

    val tagLibrary = TagLibraryState(
        savedTags = listOf(
            SavedTag("全彩", isFavorite = true, lastUsedAtEpochMs = 5_000L, createdAtEpochMs = 1_000L),
            SavedTag("单行本", isFavorite = true, lastUsedAtEpochMs = 4_000L, createdAtEpochMs = 1_000L),
            SavedTag("汉化", isFavorite = false, lastUsedAtEpochMs = 3_000L, createdAtEpochMs = 1_000L),
            SavedTag("无修", isFavorite = false, lastUsedAtEpochMs = 2_000L, createdAtEpochMs = 1_000L),
        ),
        recentTags = listOf("合集"),
    )

    return R15SampleShelf(
        handle = handle,
        collections = collections,
        benchState = benchState,
        volumes = volumes,
        tagLibrary = tagLibrary,
    )
}

/**
 * r15 书架「放大镜」折叠检索与多维筛选竖屏双主题预览（受 `-Dpixfold.preview.outDir` 门控）。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = PixFoldUiTestDefaults.QUALIFIER_ZH_PHONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class R15ShelfFilterRenderTest {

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

    @Before
    fun requirePreviewOutDir() {
        Assume.assumeTrue(
            "R15 previews render only when ${LivePreviewConfig.PROP_OUT_DIR} is set",
            !System.getProperty(LivePreviewConfig.PROP_OUT_DIR).isNullOrBlank(),
        )
    }

    @Test
    fun render_r15_shelf_filter_expanded() {
        val sample = buildR15SampleShelf()
        val activeFilter = ShelfFilterState(
            query = "",
            statusFilter = ShelfSourceStatusFilter.All,
            selectedGroupKey = null,
            requiredTags = setOf("全彩", "单行本"),
        )
        captureBothThemes(baseName = "r15_shelf_filter_expanded") {
            WorkspaceBenchScreen(
                workspaceState = WorkspaceState.Ready(sample.handle, sample.collections),
                benchState = sample.benchState,
                onBenchStateChange = {},
                onPickWorkspace = {},
                onOpenWorkspaceList = {},
                onStartScan = {},
                onOpenCollection = {},
                onOpenActivity = {},
                onOpenSettings = {},
                volumeByCollectionId = sample.volumes,
                tagLibraryState = sample.tagLibrary,
                initialShelfFilter = activeFilter,
                initialShelfFilterExpanded = true,
                contentInsets = WindowInsets(0, 0, 0, 0),
            )
        }
    }

    @Test
    fun render_r15_shelf_filter_collapsed_strip() {
        val sample = buildR15SampleShelf()
        val activeFilter = ShelfFilterState(
            statusFilter = ShelfSourceStatusFilter.All,
            requiredTags = setOf("全彩", "单行本"),
        )
        rule.setContent {
            PixFoldNativeTestHost(settings = pureBlackSettings) {
                WorkspaceBenchScreen(
                    workspaceState = WorkspaceState.Ready(sample.handle, sample.collections),
                    benchState = sample.benchState,
                    onBenchStateChange = {},
                    onPickWorkspace = {},
                    onOpenWorkspaceList = {},
                    onStartScan = {},
                    onOpenCollection = {},
                    onOpenActivity = {},
                    onOpenSettings = {},
                    volumeByCollectionId = sample.volumes,
                    tagLibraryState = sample.tagLibrary,
                    initialShelfFilter = activeFilter,
                    initialShelfFilterExpanded = false,
                    contentInsets = WindowInsets(0, 0, 0, 0),
                )
            }
        }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage(
            filePath = LivePreviewConfig.snapshotPath("r15_shelf_filter_collapsed_strip_pureBlack"),
        )
    }

    @Test
    fun render_r15_shelf_filter_empty() {
        val sample = buildR15SampleShelf()
        val unmatchedFilter = ShelfFilterState(
            query = "不存在的关键词",
            statusFilter = ShelfSourceStatusFilter.CbzOnly,
        )
        rule.setContent {
            PixFoldNativeTestHost(settings = lightSettings) {
                WorkspaceBenchScreen(
                    workspaceState = WorkspaceState.Ready(sample.handle, sample.collections),
                    benchState = sample.benchState,
                    onBenchStateChange = {},
                    onPickWorkspace = {},
                    onOpenWorkspaceList = {},
                    onStartScan = {},
                    onOpenCollection = {},
                    onOpenActivity = {},
                    onOpenSettings = {},
                    volumeByCollectionId = sample.volumes,
                    tagLibraryState = sample.tagLibrary,
                    initialShelfFilter = unmatchedFilter,
                    initialShelfFilterExpanded = false,
                    contentInsets = WindowInsets(0, 0, 0, 0),
                )
            }
        }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage(
            filePath = LivePreviewConfig.snapshotPath("r15_shelf_filter_empty_light"),
        )
    }

    private fun captureBothThemes(
        baseName: String,
        content: @Composable () -> Unit,
    ) {
        var settings by mutableStateOf(lightSettings)
        rule.setContent {
            PixFoldNativeTestHost(settings = settings) {
                content()
            }
        }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage(
            filePath = LivePreviewConfig.snapshotPath("${baseName}_light"),
        )

        settings = pureBlackSettings
        rule.waitForIdle()
        rule.onRoot().captureRoboImage(
            filePath = LivePreviewConfig.snapshotPath("${baseName}_pureBlack"),
        )
    }
}
