package com.cyanix.pixfold.ui.bench

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import com.cyanix.pixfold.domain.bench.ActivityKind
import com.cyanix.pixfold.domain.bench.BenchSection
import com.cyanix.pixfold.domain.bench.DeliveryEndpoint
import com.cyanix.pixfold.domain.bench.PageBadgeKind
import com.cyanix.pixfold.domain.bench.ReplaceMatchMode
import com.cyanix.pixfold.domain.bench.ShareImportPlan
import com.cyanix.pixfold.domain.bench.ShareSourceInfo
import com.cyanix.pixfold.domain.bench.SharedIncomingItem
import com.cyanix.pixfold.domain.bench.WorkbenchTab
import com.cyanix.pixfold.domain.bench.applyAddPages
import com.cyanix.pixfold.domain.bench.applyReplacePairs
import com.cyanix.pixfold.domain.bench.buildInitialBenchState
import com.cyanix.pixfold.domain.bench.buildReplacePairs
import com.cyanix.pixfold.domain.bench.buildShareImportPlan
import com.cyanix.pixfold.domain.bench.confirmAllHighConfidence
import com.cyanix.pixfold.domain.bench.createActivityRecord
import com.cyanix.pixfold.domain.bench.initialBookEditDraft
import com.cyanix.pixfold.domain.bench.switchSection
import com.cyanix.pixfold.domain.bench.AddPagePlacement
import com.cyanix.pixfold.domain.comic.comicVolumesFrom
import com.cyanix.pixfold.domain.model.ImageCollection
import com.cyanix.pixfold.domain.model.NamingScheme
import com.cyanix.pixfold.domain.model.NamingState
import com.cyanix.pixfold.domain.model.SourceItem
import com.cyanix.pixfold.domain.model.Suggestion
import com.cyanix.pixfold.domain.organize.organizeStateOf
import com.cyanix.pixfold.domain.plan.ExecEntry
import com.cyanix.pixfold.domain.plan.ExecKind
import com.cyanix.pixfold.domain.plan.ExecOutcome
import com.cyanix.pixfold.domain.plan.ExecutionReport
import com.cyanix.pixfold.domain.settings.AccentChoice
import com.cyanix.pixfold.domain.settings.PixFoldSettings
import com.cyanix.pixfold.domain.settings.ThemeMode
import com.cyanix.pixfold.domain.source.ArchiveEntryInfo
import com.cyanix.pixfold.domain.source.ArchiveIndexProbe
import com.cyanix.pixfold.domain.source.ArchiveIndexResult
import com.cyanix.pixfold.domain.source.WorkspaceHandle
import com.cyanix.pixfold.domain.source.probeCollection
import com.cyanix.pixfold.domain.text.Msg
import com.cyanix.pixfold.domain.text.TextKey
import com.cyanix.pixfold.ui.PixFoldNativeTestHost
import com.cyanix.pixfold.ui.PixFoldUiTestDefaults
import com.cyanix.pixfold.ui.assertAccessibleTargets
import com.cyanix.pixfold.ui.assertAllNodesFitViewport
import com.cyanix.pixfold.ui.workspace.WorkspaceState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * S1–S8 全部新界面的纯 JVM 原生渲染（`@GraphicsMode(NATIVE)`）视口防溢出与 ≥48dp 无障碍触控守卫。
 *
 * 覆盖矩阵：`zh-rCN` / `en` × `fontScale = 1.0f / 1.3f` @ `361dp × 794dp`（PJX110 视口）。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = PixFoldUiTestDefaults.QUALIFIER_ZH_PHONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class S1ToS8BenchLayoutA11yTest {

    @get:Rule
    val rule = createComposeRule()

    private val darkSettings = PixFoldSettings(
        themeMode = ThemeMode.Dark,
        accent = AccentChoice.Default,
        pureBlack = false,
    )

    // ================= 1. WorkspaceBenchScreen (Triage & Shelf Multi-select) =================

    @Test
    fun workspaceBench_triage_and_shelf_multiselect_zh() {
        verifyWorkspaceBench()
    }

    @Test
    @Config(sdk = [36], qualifiers = PixFoldUiTestDefaults.QUALIFIER_EN_PHONE)
    fun workspaceBench_triage_and_shelf_multiselect_en() {
        verifyWorkspaceBench()
    }

    private fun verifyWorkspaceBench() {
        val folder1 = sampleFolder("SeriesA/Vol01", "Vol 01", seriesKey = "SeriesA", count = 8)
        val folder2 = sampleFolder("SeriesA/Vol02", "Vol 02", seriesKey = "SeriesA", count = 6)
        val cbz = sampleCbz("SeriesA/Vol03.cbz", "Vol 03", seriesKey = "SeriesA")
        val collections = listOf(folder1, folder2, cbz)
        val ready = WorkspaceState.Ready(
            handle = WorkspaceHandle("content://test/tree/ws", "VeryLongWorkspaceFolderNameForLayoutCheck"),
            collections = collections,
        )
        val volumes = comicVolumesFrom(collections, "ws", { it.id.endsWith(".cbz") }).associateBy { it.id }
        val triageState = buildInitialBenchState("ws", collections)
        val shelfState = switchSection(confirmAllHighConfidence(triageState), BenchSection.Shelf)

        var mode by mutableStateOf(0)
        verifyAtBothScales(
            states = listOf(0, 1),
            onState = { mode = it },
        ) {
            WorkspaceBenchScreen(
                workspaceState = ready,
                benchState = if (mode == 0) triageState else shelfState,
                onBenchStateChange = {},
                onPickWorkspace = {},
                onOpenWorkspaceList = {},
                onStartScan = {},
                onOpenCollection = {},
                onOpenActivity = {},
                onOpenSettings = {},
                volumeByCollectionId = volumes,
                initialSelectedShelfIds = if (mode == 1) setOf(folder1.id, cbz.id) else emptySet(),
                contentInsets = WindowInsets(0),
            )
        }
    }

    // ================= 2. CollectionWorkbenchScreen (Pages / Info / Delivery) =================

    @Test
    fun collectionWorkbench_pages_info_delivery_zh() {
        verifyCollectionWorkbench()
    }

    @Test
    @Config(sdk = [36], qualifiers = PixFoldUiTestDefaults.QUALIFIER_EN_PHONE)
    fun collectionWorkbench_pages_info_delivery_en() {
        verifyCollectionWorkbench()
    }

    private fun verifyCollectionWorkbench() {
        val col = sampleFolder("SeriesA/LongTitleVolume01", "LongTitleVolume01", seriesKey = "SeriesA", count = 8)
        val baseVol = comicVolumesFrom(listOf(col), "ws", { false }).single().copy(
            titleSug = Suggestion("Very Long Suggested Manga Volume Title", "dir"),
            title = "Very Long Suggested Manga Volume Title",
            seriesSug = Suggestion("SeriesA", "dir"),
            series = "SeriesA",
            outputExists = true,
        )
        val organize = organizeStateOf(listOf(col))
        val naming = NamingState(NamingScheme(rootDirName = col.rootDirName))
        val editedDraft = applyAddPages(
            applyReplacePairs(
                initialBookEditDraft(col.images),
                buildReplacePairs(
                    listOf(IndexedValue(0, col.images.first())),
                    listOf(sampleImage("rep-1", col.id, "001_hd")),
                    ReplaceMatchMode.ByPageOrder,
                ),
            ),
            listOf(sampleImage("add-1", col.id, "extra_01")),
            AddPagePlacement.AtEnd,
        )
        val shareInfo = ShareSourceInfo(sourceAppLabel = "QQ Messenger", ignoredCount = 1, isTemporaryCopy = true)

        // 0: Pages + ShareSourceBanner, 1: Info (PackToCbz), 2: Delivery (OrganizeToFolder), 3: Delivery (PackToCbz + BookEdit diff)
        var scene by mutableStateOf(0)
        verifyAtBothScales(
            states = listOf(0, 1, 2, 3),
            onState = { scene = it },
        ) {
            val tab = when (scene) {
                0 -> WorkbenchTab.Pages
                1 -> WorkbenchTab.Info
                else -> WorkbenchTab.Delivery
            }
            val endpoint = if (scene == 2) DeliveryEndpoint.OrganizeToFolder else DeliveryEndpoint.PackToCbz
            CollectionWorkbenchScreen(
                collection = col,
                volume = baseVol,
                rootPath = "Workspace",
                organizeState = organize,
                onOrganizeStateChange = {},
                namingState = naming,
                onNamingStateChange = {},
                endpoint = endpoint,
                onEndpointChange = {},
                onVolumeChange = {},
                onBack = {},
                initialTab = tab,
                initialBookEditDraft = if (scene == 3) editedDraft else null,
                shareSource = if (scene == 0) shareInfo else null,
                saveDestinationName = null,
                onPickSaveDestination = if (scene == 0) ({}) else null,
                contentInsets = WindowInsets(0),
            )
        }
    }

    // ================= 3. ShelfBatchPanels (MetaEdit / Revision / CbzUpdate / Pack) =================

    @Test
    fun shelfBatch_meta_cbzUpdate_and_pack_zh() {
        verifyShelfBatchPanels()
    }

    @Test
    @Config(sdk = [36], qualifiers = PixFoldUiTestDefaults.QUALIFIER_EN_PHONE)
    fun shelfBatch_meta_cbzUpdate_and_pack_en() {
        verifyShelfBatchPanels()
    }

    private fun verifyShelfBatchPanels() {
        val f1 = sampleFolder("SeriesA/V01", "V01", seriesKey = "SeriesA", count = 4)
        val c1 = sampleCbz("SeriesA/V02.cbz", "V02", seriesKey = "SeriesA")
        val vols = comicVolumesFrom(listOf(f1, c1), "ws", { it.id.endsWith(".cbz") })
        val editedVols = listOf(
            vols[0],
            vols[1].copy(
                titleSug = Suggestion("Old Title", "ComicInfo"),
                title = "Updated Title",
            ),
        )
        // 0: BatchMetaEditPanel form, 1: BatchMetaEditPanel revision, 2: BatchCbzUpdatePanel, 3: BatchPackScreen
        var scene by mutableStateOf(0)
        verifyAtBothScales(
            states = listOf(0, 1, 2, 3),
            onState = { scene = it },
        ) {
            when (scene) {
                0 -> BatchMetaEditPanel(
                    selectedVolumes = editedVols,
                    onApply = { _, _ -> },
                    onDismiss = {},
                    contentInsets = WindowInsets(0),
                )
                1 -> BatchMetaEditPanel(
                    selectedVolumes = editedVols,
                    onApply = { _, _ -> },
                    onDismiss = {},
                    initialShowRevision = true,
                    contentInsets = WindowInsets(0),
                )
                2 -> BatchCbzUpdatePanel(
                    selectedVolumes = listOf(editedVols[1]),
                    metaUpdater = null,
                    onDismiss = {},
                    contentInsets = WindowInsets(0),
                )
                else -> BatchPackScreen(
                    volumes = editedVols,
                    rootPath = "Workspace",
                    packExecutor = null,
                    onVolumesChange = {},
                    onWorkspaceMutated = {},
                    onBack = {},
                    contentInsets = WindowInsets(0),
                )
            }
        }
    }

    // ================= 4. BatchRenameScreen (Desk & Template Sheet) =================

    @Test
    fun batchRename_desk_and_templateSheet_zh() {
        verifyBatchRename()
    }

    @Test
    @Config(sdk = [36], qualifiers = PixFoldUiTestDefaults.QUALIFIER_EN_PHONE)
    fun batchRename_desk_and_templateSheet_en() {
        verifyBatchRename()
    }

    private fun verifyBatchRename() {
        val col = sampleFolder("SeriesA/Book01", "Book01", seriesKey = "SeriesA", count = 6)
        val organize = organizeStateOf(listOf(col))
        val naming = NamingState(NamingScheme(rootDirName = col.rootDirName))
        var openSheet by mutableStateOf(false)
        verifyAtBothScales(
            states = listOf(false, true),
            onState = { openSheet = it },
        ) {
            BatchRenameScreen(
                allFolderCollections = listOf(col),
                initialCollectionIds = listOf(col.id),
                rootPath = "Workspace",
                organizeState = organize,
                onOrganizeStateChange = {},
                namingState = naming,
                onNamingStateChange = {},
                onBack = {},
                initialTemplateSheetOpen = openSheet,
                contentInsets = WindowInsets(0),
            )
        }
    }

    // ================= 5. ActivityCenterScreen (List & Detail Retry) =================

    @Test
    fun activityCenter_list_and_detailRetry_zh() {
        verifyActivityCenter()
    }

    @Test
    @Config(sdk = [36], qualifiers = PixFoldUiTestDefaults.QUALIFIER_EN_PHONE)
    fun activityCenter_list_and_detailRetry_en() {
        verifyActivityCenter()
    }

    private fun verifyActivityCenter() {
        val records = listOf(
            createActivityRecord(
                id = "a1",
                kind = ActivityKind.Rename,
                timestampEpochMs = 1_797_700_000_000L,
                workspaceName = "MainWS",
                report = ExecutionReport(
                    kind = ExecKind.Rename,
                    entries = listOf(
                        ExecEntry("e1", "001.jpg", ExecOutcome.Succeeded, createdPath = "Book_001.jpg", originalPath = "001.jpg"),
                        ExecEntry("e2", "002.jpg", ExecOutcome.Skipped),
                    ),
                ),
            ),
            createActivityRecord(
                id = "a2",
                kind = ActivityKind.UpdateMetadata,
                timestampEpochMs = 1_797_690_000_000L,
                workspaceName = "MainWS",
                report = ExecutionReport(
                    kind = ExecKind.Package,
                    entries = listOf(
                        ExecEntry("u1", "Vol01.cbz", ExecOutcome.Succeeded, createdPath = "Vol01.cbz"),
                        ExecEntry("u2", "Vol02.cbz", ExecOutcome.Failed, reason = Msg(TextKey.OutcomeFailed)),
                    ),
                ),
            ),
        )
        var initialId by mutableStateOf<String?>(null)
        verifyAtBothScales(
            states = listOf(null, "a2"),
            onState = { initialId = it },
        ) {
            ActivityCenterScreen(
                records = records,
                onBack = {},
                onUndoRecord = { _, _ -> Msg(TextKey.UndoNothing) },
                onRetryFailed = { null },
                initialRecordId = initialId,
                contentInsets = WindowInsets(0),
            )
        }
    }

    // ================= 6. BookEditPanels (Grid / ReplaceSheet / AddSheet) =================

    @Test
    fun bookEdit_panel_replaceSheet_and_addSheet_zh() {
        verifyBookEditPanels()
    }

    @Test
    @Config(sdk = [36], qualifiers = PixFoldUiTestDefaults.QUALIFIER_EN_PHONE)
    fun bookEdit_panel_replaceSheet_and_addSheet_en() {
        verifyBookEditPanels()
    }

    private fun verifyBookEditPanels() {
        val pages = (1..6).map { idx -> sampleImage("p$idx", "col", idx.toString().padStart(3, '0')) }
        val reps = (1..3).map { idx -> sampleImage("hd$idx", "hd", "hd_${idx.toString().padStart(3, '0')}") }
        val base = initialBookEditDraft(pages)
        val draft = base.copy(
            workingPages = base.workingPages.mapIndexed { idx, entry ->
                when (idx) {
                    0 -> entry.copy(badge = PageBadgeKind.Replaced, replacedOriginal = entry.item)
                    1 -> entry.copy(badge = PageBadgeKind.Added)
                    else -> entry
                }
            },
        )
        val targets = listOf(IndexedValue(0, pages[0]), IndexedValue(1, pages[1]))
        var scene by mutableStateOf(0)
        verifyAtBothScales(
            states = listOf(0, 1, 2),
            onState = { scene = it },
        ) {
            when (scene) {
                0 -> BookEditPagesPanel(
                    draft = draft,
                    selectedIds = setOf(pages[0].id),
                    onSelectedIdsChange = {},
                    onRequestAdd = {},
                    onRequestReplace = {},
                    onDeleteSelected = {},
                    onResetEdits = {},
                    onExitEdit = {},
                    onGoToDelivery = {},
                )
                1 -> ReplacePagesSheet(
                    targets = targets,
                    replacements = reps,
                    onConfirm = {},
                    onDismiss = {},
                )
                else -> AddPagesSheet(
                    newItems = reps,
                    onConfirm = {},
                    onDismiss = {},
                    hasSelection = true,
                )
            }
        }
    }

    // ================= 7. ShareLandingScreen (MultiArchivePicker & UnsupportedPayload) =================

    @Test
    fun shareLanding_multiBooks_and_unsupported_zh() {
        verifyShareLanding()
    }

    @Test
    @Config(sdk = [36], qualifiers = PixFoldUiTestDefaults.QUALIFIER_EN_PHONE)
    fun shareLanding_multiBooks_and_unsupported_en() {
        verifyShareLanding()
    }

    private fun verifyShareLanding() {
        val multiPlan = buildShareImportPlan(
            items = listOf(
                SharedIncomingItem("file:///c/1.cbz", "Very Long Comic Title Vol 01.cbz", "application/vnd.comicbook+zip", 42_500_000L),
                SharedIncomingItem("file:///c/2.zip", "Extra Sketchbook Archive.zip", "application/zip", 15_200_000L),
            ),
            sourceAppLabel = "QQ Messenger",
            batchId = "a11y",
        ) as ShareImportPlan.MultiArchivePicker
        val probedMap = multiPlan.collections.associate { col ->
            col.id to probeCollection(col, ArchiveIndexProbe {
                ArchiveIndexResult(
                    entries = listOf(ArchiveEntryInfo("001.jpg", 128_000L)),
                    hasComicInfo = col.isPackedCbz,
                )
            })
        }
        val unsupportedPlan = buildShareImportPlan(
            items = listOf(SharedIncomingItem("file:///c/a.pdf", "doc.pdf", "application/pdf", 100L)),
            sourceAppLabel = "Files",
        )
        var showUnsupported by mutableStateOf(false)
        verifyAtBothScales(
            states = listOf(false, true),
            onState = { showUnsupported = it },
        ) {
            ShareLandingScreen(
                plan = if (showUnsupported) unsupportedPlan else multiPlan,
                probedByCollectionId = probedMap,
                saveDestinationName = null,
                onPickSaveDestination = {},
                onOpenCollection = {},
                onBackToHome = {},
                contentInsets = WindowInsets(0),
            )
        }
    }

    private fun <S> verifyAtBothScales(
        states: List<S>,
        onState: (S) -> Unit,
        content: @Composable () -> Unit,
    ) {
        var fontScale by mutableFloatStateOf(1.0f)
        rule.setContent {
            PixFoldNativeTestHost(settings = darkSettings, fontScale = fontScale) {
                content()
            }
        }
        for (state in states) {
            onState(state)
            for (scale in listOf(1.0f, 1.3f)) {
                fontScale = scale
                rule.waitForIdle()
                assertAllNodesFitViewport(rule)
                assertAccessibleTargets(rule)
            }
        }
    }

    private fun sampleImage(id: String, collectionId: String, baseName: String) = SourceItem(
        id = id,
        collectionId = collectionId,
        dir = collectionId,
        baseName = baseName,
        ext = "jpg",
        sizeBytes = 256_000L,
        modifiedEpochMillis = 1_700_000_000_000L,
        createdEpochMillis = null,
        seed = id.hashCode(),
        uri = "content://test/$id.jpg",
    )

    private fun sampleFolder(id: String, name: String, seriesKey: String, count: Int) = ImageCollection(
        id = id,
        name = name,
        rootDirName = name,
        seriesKey = seriesKey,
        seriesName = seriesKey,
        images = (1..count).map { idx ->
            sampleImage("$id-$idx", id, "IMG_${idx.toString().padStart(3, '0')}")
        },
    )

    private fun sampleCbz(id: String, name: String, seriesKey: String) = ImageCollection(
        id = id,
        name = name,
        rootDirName = name,
        seriesKey = seriesKey,
        seriesName = seriesKey,
        images = emptyList(),
        packedCbz = SourceItem(
            id = "$id:file",
            collectionId = id,
            dir = seriesKey,
            baseName = name,
            ext = "cbz",
            sizeBytes = 12_000_000L,
            modifiedEpochMillis = 1_700_000_000_000L,
            createdEpochMillis = null,
            seed = id.hashCode(),
            uri = "content://test/$id",
        ),
    )
}
