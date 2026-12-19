package com.cyanix.pixfold.ui.bench

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import com.cyanix.pixfold.domain.bench.BatchMetaDraft
import com.cyanix.pixfold.domain.bench.BenchSection
import com.cyanix.pixfold.domain.bench.buildInitialBenchState
import com.cyanix.pixfold.domain.bench.confirmAllHighConfidence
import com.cyanix.pixfold.domain.bench.switchSection
import com.cyanix.pixfold.domain.comic.comicVolumesFrom
import com.cyanix.pixfold.domain.model.ComicVolume
import com.cyanix.pixfold.domain.model.ImageCollection
import com.cyanix.pixfold.domain.model.LangChoice
import com.cyanix.pixfold.domain.model.MetaField
import com.cyanix.pixfold.domain.model.SourceItem
import com.cyanix.pixfold.domain.model.Suggestion
import com.cyanix.pixfold.domain.pack.CbzMetaUpdateOutcome
import com.cyanix.pixfold.domain.pack.CbzMetaUpdatePlan
import com.cyanix.pixfold.domain.pack.CbzMetaUpdater
import com.cyanix.pixfold.domain.pack.UpdatePreflight
import com.cyanix.pixfold.domain.settings.AccentChoice
import com.cyanix.pixfold.domain.settings.PixFoldSettings
import com.cyanix.pixfold.domain.settings.ThemeMode
import com.cyanix.pixfold.domain.source.ArchiveEntryInfo
import com.cyanix.pixfold.domain.source.ArchiveIndexResult
import com.cyanix.pixfold.domain.source.WorkspaceHandle
import com.cyanix.pixfold.domain.source.probeCollection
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
 * S4 多系列批处理（书架多选 / 批量设置 / 修订单 / 批量更新 CBZ）出图套件（受 `-Dpixfold.preview.outDir` 门控）。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = PixFoldUiTestDefaults.QUALIFIER_ZH_PHONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class S4BatchOperationsRenderTest {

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
            "S4 previews render only when ${LivePreviewConfig.PROP_OUT_DIR} is set",
            !System.getProperty(LivePreviewConfig.PROP_OUT_DIR).isNullOrBlank(),
        )
    }

    @Test
    fun render_s4_shelf_multi_select() {
        val collections = s4SampleCollections()
        val volumes = comicVolumesFrom(
            collections = collections,
            rootDisplayName = "test",
            outputExists = { it.id == "s4-cbz-1" },
        ).associateBy { it.id }
        val probed = mapOf(
            "s4-cbz-1" to probeCollection(collections[2]) {
                ArchiveIndexResult(
                    entries = listOf(
                        ArchiveEntryInfo("001.jpg", 120_000L),
                        ArchiveEntryInfo("002.jpg", 118_000L),
                    ),
                    hasComicInfo = true,
                )
            },
        )
        val benchState = switchSection(
            confirmAllHighConfidence(buildInitialBenchState("content://test", collections)),
            BenchSection.Shelf,
        )
        val handle = WorkspaceHandle(treeUri = "content://test", displayName = "test")

        captureBothThemes(baseName = "s4_shelf_multi_select") {
            WorkspaceBenchScreen(
                workspaceState = WorkspaceState.Ready(handle = handle, collections = collections),
                benchState = benchState,
                onBenchStateChange = {},
                onPickWorkspace = {},
                onOpenWorkspaceList = {},
                onStartScan = {},
                onOpenCollection = {},
                onOpenActivity = {},
                onOpenSettings = {},
                volumeByCollectionId = volumes,
                probedByCollectionId = probed,
                initialSelectedShelfIds = setOf("s4-vol-1", "s4-vol-2", "s4-cbz-1"),
            )
        }
    }

    @Test
    fun render_s4_batch_meta_edit() {
        val volumes = s4RevisionVolumes()
        val draft = BatchMetaDraft(
            series = "海辺の記録（统一版）",
            language = LangChoice.Ja,
            forceOverrideExceptions = false,
        )
        captureBothThemes(baseName = "s4_batch_meta_edit") {
            BatchMetaEditPanel(
                selectedVolumes = volumes,
                initialDraft = draft,
                initialShowRevision = false,
                onApply = { _, _ -> },
                onDismiss = {},
            )
        }
    }

    @Test
    fun render_s4_batch_meta_revision() {
        val volumes = s4RevisionVolumes()
        val draft = BatchMetaDraft(
            series = "海辺の記録（统一版）",
            language = LangChoice.Ja,
            forceOverrideExceptions = false,
        )
        captureBothThemes(baseName = "s4_batch_meta_revision") {
            BatchMetaEditPanel(
                selectedVolumes = volumes,
                initialDraft = draft,
                initialShowRevision = true,
                onApply = { _, _ -> },
                onDismiss = {},
            )
        }
    }

    @Test
    fun render_s4_batch_cbz_update() {
        val cbz1 = s4CbzCollection("s4-cbz-1", "[青水庵] 海辺の記録 第01巻")
        val cbz2 = s4CbzCollection("s4-cbz-2", "[青水庵] 海辺の記録 第02巻")
        val base = comicVolumesFrom(listOf(cbz1, cbz2), "test", { true })
        val volumes = listOf(
            base[0].copy(
                titleSug = Suggestion("海辺の記録 01", "ComicInfo"),
                title = "海辺の記録 第01巻（改訂）",
                langSug = Suggestion("", ""),
                language = LangChoice.Ja,
            ),
            base[1].copy(
                titleSug = Suggestion("海辺の記録 第02巻", "dir"),
                title = "海辺の記録 第02巻",
            ),
        )
        val probed = mapOf(
            cbz2.id to probeCollection(cbz2) {
                ArchiveIndexResult(
                    entries = listOf(ArchiveEntryInfo("001.jpg", 100_000L)),
                    hasComicInfo = false,
                )
            },
        )
        val fakeUpdater = object : CbzMetaUpdater {
            override fun targetExists(volume: ComicVolume): Boolean = true
            override fun preflight(plan: CbzMetaUpdatePlan, volume: ComicVolume): UpdatePreflight =
                UpdatePreflight.Unknown
            override fun update(
                plan: CbzMetaUpdatePlan,
                volume: ComicVolume,
                shouldStop: () -> Boolean,
                onProgress: (Int, Int) -> Unit,
            ): CbzMetaUpdateOutcome = CbzMetaUpdateOutcome.Updated(entryCount = 2, xmlBytes = 256)
        }

        captureBothThemes(baseName = "s4_batch_cbz_update") {
            BatchCbzUpdatePanel(
                selectedVolumes = volumes,
                probedById = probed,
                metaUpdater = fakeUpdater,
                onDismiss = {},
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

private fun s4RevisionVolumes(): List<ComicVolume> {
    val collections = s4SampleCollections().take(3)
    val base = comicVolumesFrom(collections, "test", { false })
    return listOf(
        base[0].copy(series = "海辺の記録", volume = 1),
        base[1].copy(
            series = "海辺の記録 特别篇",
            overridden = setOf(MetaField.Series),
            volume = 2,
        ),
        base[2].copy(series = "海辺の記録", volume = 3),
    )
}

private fun s4SampleCollections(): List<ImageCollection> = listOf(
    s4FolderCollection("s4-vol-1", "[青水庵] 海辺の記録 第01巻", "青水庵/海辺の記録", "[青水庵] 海辺の記録", 14),
    s4FolderCollection("s4-vol-2", "[青水庵] 海辺の記録 第02巻", "青水庵/海辺の記録", "[青水庵] 海辺の記録", 18),
    s4CbzCollection("s4-cbz-1", "[青水庵] 海辺の記録 第03巻"),
    s4FolderCollection("s4-loose-1", "夏休みスケッチ集", "", "", 12),
)

private fun s4FolderCollection(
    id: String,
    name: String,
    seriesKey: String,
    seriesName: String,
    pageCount: Int,
): ImageCollection = ImageCollection(
    id = id,
    name = name,
    rootDirName = name,
    seriesKey = seriesKey,
    seriesName = seriesName,
    images = (1..pageCount).map { idx ->
        SourceItem(
            id = "$id-$idx",
            collectionId = id,
            dir = if (seriesKey.isEmpty()) name else "$seriesKey/$name",
            baseName = "IMG_${idx.toString().padStart(3, '0')}",
            ext = "jpg",
            sizeBytes = 200_000L,
            modifiedEpochMillis = 1_734_600_000_000L + idx * 1_000L,
            createdEpochMillis = null,
            seed = id.hashCode() + idx,
        )
    },
)

private fun s4CbzCollection(id: String, name: String): ImageCollection = ImageCollection(
    id = id,
    name = name,
    rootDirName = name,
    seriesKey = "青水庵/海辺の記録",
    seriesName = "[青水庵] 海辺の記録",
    images = emptyList(),
    packedCbz = SourceItem(
        id = "$id-file",
        collectionId = id,
        dir = "青水庵/海辺の記録",
        baseName = name,
        ext = "cbz",
        sizeBytes = 24_000_000L,
        modifiedEpochMillis = 1_734_600_500_000L,
        createdEpochMillis = null,
        seed = id.hashCode(),
        uri = "content://test/$id.cbz",
    ),
)
