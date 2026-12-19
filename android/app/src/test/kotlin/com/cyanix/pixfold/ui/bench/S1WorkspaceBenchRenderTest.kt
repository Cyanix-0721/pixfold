package com.cyanix.pixfold.ui.bench

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
import com.cyanix.pixfold.domain.source.WorkspaceEntry
import com.cyanix.pixfold.domain.source.WorkspaceHandle
import com.cyanix.pixfold.domain.source.WorkspaceListing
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

/**
 * S1 真实生产画面出图套件（受 `-Dpixfold.preview.outDir` 门控）。
 *
 * 未显式传入 `-Dpixfold.preview.outDir` 时（常规单测与四道闸门）全部跳过，
 * 避免预览截图污染 `src/test/snapshots/` 既有黄金图基线。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = PixFoldUiTestDefaults.QUALIFIER_ZH_PHONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class S1WorkspaceBenchRenderTest {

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

    @Before
    fun requirePreviewOutDir() {
        Assume.assumeTrue(
            "S1 previews render only when ${LivePreviewConfig.PROP_OUT_DIR} is set",
            !System.getProperty(LivePreviewConfig.PROP_OUT_DIR).isNullOrBlank(),
        )
    }

    @Test
    fun render_workspace_empty() {
        val recent = listOf(
            WorkspaceListing(
                entry = WorkspaceEntry(
                    WorkspaceHandle(
                        "content://com.android.externalstorage.documents/tree/primary%3AComics%2Ftest",
                        "test",
                    ),
                ),
                granted = true,
            ),
            WorkspaceListing(
                entry = WorkspaceEntry(
                    WorkspaceHandle(
                        "content://com.android.externalstorage.documents/tree/primary%3ADownload%2Fraw_scans",
                        "Download/raw_scans",
                    ),
                ),
                granted = true,
            ),
            WorkspaceListing(
                entry = WorkspaceEntry(
                    WorkspaceHandle(
                        "content://com.android.externalstorage.documents/tree/primary%3AArchive%2F2025-old-doujin-collection-backup",
                        "2025-old-doujin-collection-backup",
                    ),
                ),
                granted = false,
            ),
        )
        captureBothThemes(baseName = "s1_workspace_empty") {
            WorkspaceBenchScreen(
                workspaceState = WorkspaceState.None,
                benchState = buildInitialBenchState(workspaceKey = null, collections = emptyList()),
                onBenchStateChange = {},
                onPickWorkspace = {},
                onOpenWorkspaceList = {},
                onStartScan = {},
                onOpenCollection = {},
                onOpenActivity = {},
                onOpenSettings = {},
                recentWorkspaces = recent,
            )
        }
    }

    @Test
    fun render_workspace_triage() {
        val collections = triageCollections()
        val initial = buildInitialBenchState(
            workspaceKey = workspaceHandle.treeUri,
            collections = collections,
        )
        val benchState = initial.copy(
            expandedFolders = initial.expandedFolders + setOf("みくろぺえじ", "一億万軒茶屋"),
        )
        captureBothThemes(baseName = "s1_workspace_triage") {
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
            )
        }
    }

    @Test
    fun render_workspace_shelf() {
        val collections = shelfCollections()
        val rawVolumes = comicVolumesFrom(
            collections = collections,
            rootDisplayName = workspaceHandle.displayName,
            outputExists = { false },
        )
        val volumeById = rawVolumes.associateBy { it.id }.toMutableMap()
        // 确保书架各卡能覆盖「可交付 / 待确认 / 卷号缺 / 已打包 CBZ」四类静默状态词。
        volumeById["sh-v1"] = volumeById.getValue("sh-v1").copy(language = LangChoice.Ja, volume = 1)
        volumeById["sh-v2"] = volumeById.getValue("sh-v2").copy(
            title = "",
            writer = "",
            volume = 2,
        )
        volumeById["sh-v3"] = volumeById.getValue("sh-v3").copy(
            volume = null,
            language = LangChoice.Ja,
        )
        volumeById["sh-loose-1"] = volumeById.getValue("sh-loose-1").copy(volume = null)
        volumeById["sh-cbz"] = volumeById.getValue("sh-cbz").copy(packedPageCount = 24)

        val confirmed = confirmAllHighConfidence(
            buildInitialBenchState(workspaceKey = workspaceHandle.treeUri, collections = collections),
        ).let { state ->
            state.copy(
                candidates = state.candidates.map { it.copy(disposition = CandidateDisposition.Confirmed) },
            )
        }
        val shelfState = markRecentCollection(
            switchSection(confirmed, BenchSection.Shelf),
            "sh-v1",
        )

        captureBothThemes(baseName = "s1_workspace_shelf") {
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
            )
        }
    }

    @Test
    fun render_workbench_pages() {
        val collection = workbenchCollection()
        val volume = workbenchVolume(collection)
        captureBothThemes(baseName = "s1_workbench_pages") {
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
            )
        }
    }

    @Test
    fun render_workbench_info() {
        val collection = workbenchCollection()
        val volume = workbenchVolume(collection)
        captureBothThemes(baseName = "s1_workbench_info") {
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
                initialTab = WorkbenchTab.Info,
            )
        }
    }

    @Test
    fun render_workbench_delivery() {
        val collection = workbenchCollection()
        val volume = workbenchVolume(collection)
        // 交付页默认渲染「整理到文件夹」终点，同步展示双终点切换条并核实无 ComicInfo / .cbz 泄露。
        captureBothThemes(baseName = "s1_workbench_delivery") {
            CollectionWorkbenchScreen(
                collection = collection,
                volume = volume,
                rootPath = workspaceHandle.displayName,
                organizeState = organizeStateOf(listOf(collection)),
                onOrganizeStateChange = {},
                namingState = NamingState(scheme = NamingScheme(rootDirName = collection.name)),
                onNamingStateChange = {},
                endpoint = DeliveryEndpoint.OrganizeToFolder,
                onEndpointChange = {},
                onVolumeChange = {},
                onBack = {},
                initialTab = WorkbenchTab.Delivery,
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
                content()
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

private fun previewImage(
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
    ext = "jpg",
    sizeBytes = 240_000L + seed * 1_024L,
    modifiedEpochMillis = 1_734_500_000_000L + seed * 60_000L,
    createdEpochMillis = null,
    seed = seed,
)

private fun previewImages(
    collectionId: String,
    dir: String,
    count: Int,
    seedBase: Int,
): List<SourceItem> = (1..count).map { index ->
    previewImage(
        id = "$collectionId-$index",
        collectionId = collectionId,
        dir = dir,
        baseName = index.toString().padStart(3, '0'),
        seed = seedBase + index,
    )
}

private fun triageCollections(): List<ImageCollection> = listOf(
    ImageCollection(
        id = "tr-c106-1",
        name = "C106のおまけ 第01巻",
        rootDirName = "C106のおまけ 第01巻",
        seriesKey = "みくろぺえじ/C106のおまけ",
        seriesName = "C106のおまけ",
        images = previewImages("tr-c106-1", "みくろぺえじ/C106のおまけ/01", 12, 100),
    ),
    ImageCollection(
        id = "tr-c106-2",
        name = "C106のおまけ 第02巻",
        rootDirName = "C106のおまけ 第02巻",
        seriesKey = "みくろぺえじ/C106のおまけ",
        seriesName = "C106のおまけ",
        images = previewImages("tr-c106-2", "みくろぺえじ/C106のおまけ/02", 14, 150),
    ),
    ImageCollection(
        id = "tr-loose-mikuro",
        name = "日常スケッチ",
        rootDirName = "日常スケッチ",
        seriesKey = "みくろぺえじ",
        seriesName = "みくろぺえじ",
        images = previewImages("tr-loose-mikuro", "みくろぺえじ/日常スケッチ", 8, 200),
    ),
    ImageCollection(
        id = "tr-cbz-mikuro",
        name = "[みくろぺえじ] 旧作総集編",
        rootDirName = "[みくろぺえじ] 旧作総集編",
        seriesKey = "みくろぺえじ",
        seriesName = "みくろぺえじ",
        images = emptyList(),
        packedCbz = SourceItem(
            id = "tr-cbz-file",
            collectionId = "tr-cbz-mikuro",
            dir = "みくろぺえじ",
            baseName = "[みくろぺえじ] 旧作総集編",
            ext = "cbz",
            sizeBytes = 42_000_000L,
            modifiedEpochMillis = 1_734_400_000_000L,
            createdEpochMillis = null,
            seed = 250,
        ),
    ),
    ImageCollection(
        id = "tr-deep-nested",
        name = "番外編スケッチ",
        rootDirName = "番外編スケッチ",
        seriesKey = "一億万軒茶屋/旅の記録/番外編",
        seriesName = "番外編",
        images = previewImages("tr-deep-nested", "一億万軒茶屋/旅の記録/番外編", 18, 300),
    ),
    ImageCollection(
        id = "tr-download",
        name = "download-2024-10",
        rootDirName = "download-2024-10",
        seriesKey = "",
        seriesName = "",
        images = previewImages("tr-download", "download-2024-10", 31, 400),
    ),
    ImageCollection(
        id = "tr-empty",
        name = "empty_draft",
        rootDirName = "empty_draft",
        seriesKey = "",
        seriesName = "",
        images = emptyList(),
    ),
)

private fun shelfCollections(): List<ImageCollection> = listOf(
    ImageCollection(
        id = "sh-v1",
        name = "[青水庵] 海辺の記録 01",
        rootDirName = "[青水庵] 海辺の記録 01",
        seriesKey = "青水庵/海辺の記録",
        seriesName = "[青水庵] 海辺の記録",
        images = previewImages("sh-v1", "青水庵/海辺の記録/01", 31, 500),
    ),
    ImageCollection(
        id = "sh-v2",
        name = "[青水庵] 海辺の記録 02",
        rootDirName = "[青水庵] 海辺の記録 02",
        seriesKey = "青水庵/海辺の記録",
        seriesName = "[青水庵] 海辺の記録",
        images = previewImages("sh-v2", "青水庵/海辺の記録/02", 28, 550),
    ),
    ImageCollection(
        id = "sh-v3",
        name = "[青水庵] 海辺の記録 番外",
        rootDirName = "[青水庵] 海辺の記録 番外",
        seriesKey = "青水庵/海辺の記録",
        seriesName = "[青水庵] 海辺の記録",
        images = previewImages("sh-v3", "青水庵/海辺の記録/ex", 12, 600),
    ),
    ImageCollection(
        id = "sh-loose-1",
        name = "download-2024-10",
        rootDirName = "download-2024-10",
        seriesKey = "",
        seriesName = "",
        images = previewImages("sh-loose-1", "download-2024-10", 31, 650),
    ),
    ImageCollection(
        id = "sh-loose-2",
        name = "お気に入りのスケッチ集",
        rootDirName = "お気に入りのスケッチ集",
        seriesKey = "",
        seriesName = "",
        images = previewImages("sh-loose-2", "お気に入りのスケッチ集", 18, 700),
    ),
    ImageCollection(
        id = "sh-cbz",
        name = "古い単本アーカイブ",
        rootDirName = "古い単本アーカイブ",
        seriesKey = "",
        seriesName = "",
        images = emptyList(),
        packedCbz = SourceItem(
            id = "sh-cbz-file",
            collectionId = "sh-cbz",
            dir = "",
            baseName = "古い単本アーカイブ",
            ext = "cbz",
            sizeBytes = 38_000_000L,
            modifiedEpochMillis = 1_734_300_000_000L,
            createdEpochMillis = null,
            seed = 750,
        ),
    ),
)

private fun workbenchCollection(): ImageCollection = ImageCollection(
    id = "wb-01",
    name = "[青水庵] 海辺の記録 第01巻",
    rootDirName = "[青水庵] 海辺の記録 第01巻",
    seriesKey = "青水庵/海辺の記録",
    seriesName = "[青水庵] 海辺の記録",
    images = previewImages("wb-01", "青水庵/海辺の記録/01", 12, 900),
)

private fun workbenchVolume(collection: ImageCollection) = comicVolumesFrom(
    collections = listOf(collection),
    rootDisplayName = "test",
    outputExists = { false },
).single().copy(
    language = LangChoice.Ja,
    volume = 1,
)
