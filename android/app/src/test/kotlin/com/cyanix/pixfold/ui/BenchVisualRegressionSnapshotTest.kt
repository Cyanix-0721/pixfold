package com.cyanix.pixfold.ui

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import com.cyanix.pixfold.domain.bench.ActivityKind
import com.cyanix.pixfold.domain.bench.ActivityRecord
import com.cyanix.pixfold.domain.bench.AddPagePlacement
import com.cyanix.pixfold.domain.bench.BatchMetaDraft
import com.cyanix.pixfold.domain.bench.BenchSection
import com.cyanix.pixfold.domain.bench.CandidateDisposition
import com.cyanix.pixfold.domain.bench.DeliveryEndpoint
import com.cyanix.pixfold.domain.bench.InMemoryNamingTemplateStore
import com.cyanix.pixfold.domain.bench.ReplaceMatchMode
import com.cyanix.pixfold.domain.bench.ShareImportPlan
import com.cyanix.pixfold.domain.bench.SharedIncomingItem
import com.cyanix.pixfold.domain.bench.WorkbenchTab
import com.cyanix.pixfold.domain.bench.applyAddPages
import com.cyanix.pixfold.domain.bench.applyDeletePages
import com.cyanix.pixfold.domain.bench.applyReplacePairs
import com.cyanix.pixfold.domain.bench.buildInitialBenchState
import com.cyanix.pixfold.domain.bench.buildReplacePairs
import com.cyanix.pixfold.domain.bench.buildShareImportPlan
import com.cyanix.pixfold.domain.bench.confirmAllHighConfidence
import com.cyanix.pixfold.domain.bench.createActivityRecord
import com.cyanix.pixfold.domain.bench.createUserNamingTemplate
import com.cyanix.pixfold.domain.bench.initialBookEditDraft
import com.cyanix.pixfold.domain.bench.markRecentCollection
import com.cyanix.pixfold.domain.bench.switchSection
import com.cyanix.pixfold.domain.comic.comicVolumesFrom
import com.cyanix.pixfold.domain.comic.setMetaValue
import com.cyanix.pixfold.domain.model.ComicVolume
import com.cyanix.pixfold.domain.model.ImageCollection
import com.cyanix.pixfold.domain.model.LangChoice
import com.cyanix.pixfold.domain.model.MetaField
import com.cyanix.pixfold.domain.model.MetaValue
import com.cyanix.pixfold.domain.model.NameComponent
import com.cyanix.pixfold.domain.model.NameComponentKind
import com.cyanix.pixfold.domain.model.NamingScheme
import com.cyanix.pixfold.domain.model.NamingState
import com.cyanix.pixfold.domain.model.SourceItem
import com.cyanix.pixfold.domain.model.Suggestion
import com.cyanix.pixfold.domain.naming.namingSchemeSeedOf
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
import com.cyanix.pixfold.ui.bench.ActivityCenterScreen
import com.cyanix.pixfold.ui.bench.BatchMetaEditPanel
import com.cyanix.pixfold.ui.bench.BatchRenameScreen
import com.cyanix.pixfold.ui.bench.BookEditPagesPanel
import com.cyanix.pixfold.ui.bench.CollectionWorkbenchScreen
import com.cyanix.pixfold.ui.bench.ShareLandingScreen
import com.cyanix.pixfold.ui.bench.WorkspaceBenchScreen
import com.cyanix.pixfold.ui.workspace.WorkspaceState
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.TimeZone

/**
 * S1–S8 工作台核心界面的常驻 Roborazzi 视觉回归黄金图套件。
 *
 * 与 [VisualRegressionSnapshotTest] 同口径运行于 `:app:verifyRoborazziDebug`
 * 与 `scripts/live_preview.py`，覆盖 13 个关键画面 × 纯黑深色 / 浅色双主题（共 26 张黄金图），
 * 几何与语言限定符统一对齐真机 PJX110（`zh-rCN-w361dp-h794dp-560dpi`）。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = PixFoldUiTestDefaults.QUALIFIER_ZH_PHONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BenchVisualRegressionSnapshotTest {

    @get:Rule(order = Int.MIN_VALUE)
    val previewFilterRule = PreviewFilterRule()

    @get:Rule
    val rule = createComposeRule()

    private val roborazziOptions = RoborazziOptions(
        compareOptions = RoborazziOptions.CompareOptions(
            changeThreshold = 0.01f,
        ),
    )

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

    private var savedTimeZone: TimeZone? = null

    @Before
    fun pinDeterministicTimeZone() {
        savedTimeZone = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Shanghai"))
    }

    @After
    fun restoreTimeZone() {
        savedTimeZone?.let { TimeZone.setDefault(it) }
        savedTimeZone = null
    }

    // ================= S1: WorkspaceBenchScreen (Triage + Shelf) =================

    @Test
    fun s1_workspaceBench_triage_pureBlack() {
        captureSnapshot("bench_s1_triage_pure_black", pureBlackSettings) {
            S1TriageContent()
        }
    }

    @Test
    fun s1_workspaceBench_triage_light() {
        captureSnapshot("bench_s1_triage_light", lightSettings) {
            S1TriageContent()
        }
    }

    @Test
    fun s1_workspaceBench_shelf_pureBlack() {
        captureSnapshot("bench_s1_shelf_pure_black", pureBlackSettings) {
            S1ShelfContent()
        }
    }

    @Test
    fun s1_workspaceBench_shelf_light() {
        captureSnapshot("bench_s1_shelf_light", lightSettings) {
            S1ShelfContent()
        }
    }

    // ================= S3: CollectionWorkbenchScreen (Pages / Info / Delivery) =================

    @Test
    fun s3_workbench_pages_pureBlack() {
        captureSnapshot("bench_s3_workbench_pages_pure_black", pureBlackSettings) {
            S3WorkbenchPagesContent()
        }
    }

    @Test
    fun s3_workbench_pages_light() {
        captureSnapshot("bench_s3_workbench_pages_light", lightSettings) {
            S3WorkbenchPagesContent()
        }
    }

    @Test
    fun s3_workbench_infoGrouped_pureBlack() {
        captureSnapshot("bench_s3_workbench_info_grouped_pure_black", pureBlackSettings) {
            S3WorkbenchInfoGroupedContent()
        }
    }

    @Test
    fun s3_workbench_infoGrouped_light() {
        captureSnapshot("bench_s3_workbench_info_grouped_light", lightSettings) {
            S3WorkbenchInfoGroupedContent()
        }
    }

    @Test
    fun s3_workbench_deliveryFolder_pureBlack() {
        captureSnapshot("bench_s3_workbench_delivery_folder_pure_black", pureBlackSettings) {
            S3WorkbenchDeliveryFolderContent()
        }
    }

    @Test
    fun s3_workbench_deliveryFolder_light() {
        captureSnapshot("bench_s3_workbench_delivery_folder_light", lightSettings) {
            S3WorkbenchDeliveryFolderContent()
        }
    }

    @Test
    fun s3_workbench_deliveryCbz_pureBlack() {
        captureSnapshot("bench_s3_workbench_delivery_cbz_pure_black", pureBlackSettings) {
            S3WorkbenchDeliveryCbzContent()
        }
    }

    @Test
    fun s3_workbench_deliveryCbz_light() {
        captureSnapshot("bench_s3_workbench_delivery_cbz_light", lightSettings) {
            S3WorkbenchDeliveryCbzContent()
        }
    }

    // ================= S4: Shelf Multi-Select + BatchMetaEditPanel Revision =================

    @Test
    fun s4_shelfMultiSelect_pureBlack() {
        captureSnapshot("bench_s4_shelf_multi_select_pure_black", pureBlackSettings) {
            S4ShelfMultiSelectContent()
        }
    }

    @Test
    fun s4_shelfMultiSelect_light() {
        captureSnapshot("bench_s4_shelf_multi_select_light", lightSettings) {
            S4ShelfMultiSelectContent()
        }
    }

    @Test
    fun s4_batchMetaRevision_pureBlack() {
        captureSnapshot("bench_s4_batch_meta_revision_pure_black", pureBlackSettings) {
            S4BatchMetaRevisionContent()
        }
    }

    @Test
    fun s4_batchMetaRevision_light() {
        captureSnapshot("bench_s4_batch_meta_revision_light", lightSettings) {
            S4BatchMetaRevisionContent()
        }
    }

    // ================= S5: BatchRenameScreen =================

    @Test
    fun s5_batchRename_pureBlack() {
        captureSnapshot("bench_s5_batch_rename_pure_black", pureBlackSettings) {
            S5BatchRenameContent()
        }
    }

    @Test
    fun s5_batchRename_light() {
        captureSnapshot("bench_s5_batch_rename_light", lightSettings) {
            S5BatchRenameContent()
        }
    }

    // ================= S6: ActivityCenterScreen (List + Detail) =================

    @Test
    fun s6_activityList_pureBlack() {
        captureSnapshot("bench_s6_activity_list_pure_black", pureBlackSettings) {
            S6ActivityListContent()
        }
    }

    @Test
    fun s6_activityList_light() {
        captureSnapshot("bench_s6_activity_list_light", lightSettings) {
            S6ActivityListContent()
        }
    }

    @Test
    fun s6_activityDetail_pureBlack() {
        captureSnapshot("bench_s6_activity_detail_pure_black", pureBlackSettings) {
            S6ActivityDetailContent()
        }
    }

    @Test
    fun s6_activityDetail_light() {
        captureSnapshot("bench_s6_activity_detail_light", lightSettings) {
            S6ActivityDetailContent()
        }
    }

    // ================= S7: BookEditPagesPanel =================

    @Test
    fun s7_bookEditPages_pureBlack() {
        captureSnapshot("bench_s7_book_edit_pages_pure_black", pureBlackSettings) {
            S7BookEditPagesContent()
        }
    }

    @Test
    fun s7_bookEditPages_light() {
        captureSnapshot("bench_s7_book_edit_pages_light", lightSettings) {
            S7BookEditPagesContent()
        }
    }

    // ================= S8: ShareLandingScreen =================

    @Test
    fun s8_shareLanding_pureBlack() {
        captureSnapshot("bench_s8_share_landing_pure_black", pureBlackSettings) {
            S8ShareLandingContent()
        }
    }

    @Test
    fun s8_shareLanding_light() {
        captureSnapshot("bench_s8_share_landing_light", lightSettings) {
            S8ShareLandingContent()
        }
    }

    // ================= Shared Capture & Scene Composables =================

    private fun captureSnapshot(
        snapshotName: String,
        settings: PixFoldSettings,
        content: @Composable () -> Unit,
    ) {
        rule.setContent {
            PixFoldNativeTestHost(settings = settings) {
                content()
            }
        }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage(
            filePath = LivePreviewConfig.snapshotPath(snapshotName),
            roborazziOptions = roborazziOptions,
        )
    }

    @Composable
    private fun S1TriageContent() {
        val collections = benchTriageCollections()
        val initial = buildInitialBenchState(
            workspaceKey = workspaceHandle.treeUri,
            collections = collections,
        )
        val benchState = initial.copy(
            expandedFolders = initial.expandedFolders + setOf("みくろぺえじ", "一億万軒茶屋"),
        )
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
            contentInsets = WindowInsets(0, 0, 0, 0),
        )
    }

    @Composable
    private fun S1ShelfContent() {
        val collections = benchShelfCollections()
        val rawVolumes = comicVolumesFrom(
            collections = collections,
            rootDisplayName = workspaceHandle.displayName,
            outputExists = { false },
        )
        val volumeById = rawVolumes.associateBy { it.id }.toMutableMap()
        volumeById["sh-v1"] = volumeById.getValue("sh-v1").copy(language = LangChoice.Ja, volume = 1)
        volumeById["sh-v2"] = volumeById.getValue("sh-v2").copy(title = "", writer = "", volume = 2)
        volumeById["sh-v3"] = volumeById.getValue("sh-v3").copy(volume = null, language = LangChoice.Ja)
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
            contentInsets = WindowInsets(0, 0, 0, 0),
        )
    }

    @Composable
    private fun S3WorkbenchPagesContent() {
        val collection = benchWorkbenchCollection()
        val volume = comicVolumesFrom(
            collections = listOf(collection),
            rootDisplayName = workspaceHandle.displayName,
            outputExists = { false },
        ).single().copy(language = LangChoice.Ja, volume = 1)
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
            contentInsets = WindowInsets(0, 0, 0, 0),
        )
    }

    @Composable
    private fun S3WorkbenchInfoGroupedContent() {
        val collection = benchWorkbenchCollection()
        val base = comicVolumesFrom(
            collections = listOf(collection),
            rootDisplayName = workspaceHandle.displayName,
            outputExists = { false },
        ).single().copy(
            dirTitleSug = Suggestion("海辺の記録 第01巻", "目录名"),
            dirSeriesSug = Suggestion("海辺の記録", "父目录"),
            dirWriterSug = Suggestion("青水庵", "目录前缀"),
            language = LangChoice.Ja,
            volume = null,
        )
        val volume = setMetaValue(base, MetaField.Title, MetaValue.Text("海辺の記録（修正版）"))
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
            contentInsets = WindowInsets(0, 0, 0, 0),
        )
    }

    @Composable
    private fun S3WorkbenchDeliveryFolderContent() {
        val collection = benchWorkbenchCollection()
        val volume = comicVolumesFrom(
            collections = listOf(collection),
            rootDisplayName = workspaceHandle.displayName,
            outputExists = { false },
        ).single().copy(language = LangChoice.Ja, volume = 1)
        val conflictId = collection.images[1].id
        val firstFinalName = "${collection.name}_001.jpg"
        val namingState = NamingState(
            scheme = NamingScheme(rootDirName = collection.name),
            overrides = mapOf(conflictId to firstFinalName),
        )
        CollectionWorkbenchScreen(
            collection = collection,
            volume = volume,
            rootPath = workspaceHandle.displayName,
            organizeState = organizeStateOf(listOf(collection)),
            onOrganizeStateChange = {},
            namingState = namingState,
            onNamingStateChange = {},
            endpoint = DeliveryEndpoint.OrganizeToFolder,
            onEndpointChange = {},
            onVolumeChange = {},
            onBack = {},
            initialTab = WorkbenchTab.Delivery,
            contentInsets = WindowInsets(0, 0, 0, 0),
        )
    }

    @Composable
    private fun S3WorkbenchDeliveryCbzContent() {
        val collection = benchWorkbenchCollection()
        val base = comicVolumesFrom(
            collections = listOf(collection),
            rootDisplayName = workspaceHandle.displayName,
            outputExists = { true },
        ).single().copy(volume = null, outputExists = true)
        val withTitle = setMetaValue(base, MetaField.Title, MetaValue.Text("海辺の記録 改訂版"))
        val volume = setMetaValue(withTitle, MetaField.Language, MetaValue.Language(LangChoice.Ja))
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
            initialTab = WorkbenchTab.Delivery,
            contentInsets = WindowInsets(0, 0, 0, 0),
        )
    }

    @Composable
    private fun S4ShelfMultiSelectContent() {
        val collections = benchS4SampleCollections()
        val volumes = comicVolumesFrom(
            collections = collections,
            rootDisplayName = workspaceHandle.displayName,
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
            confirmAllHighConfidence(buildInitialBenchState(workspaceHandle.treeUri, collections)),
            BenchSection.Shelf,
        )
        WorkspaceBenchScreen(
            workspaceState = WorkspaceState.Ready(handle = workspaceHandle, collections = collections),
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
            contentInsets = WindowInsets(0, 0, 0, 0),
        )
    }

    @Composable
    private fun S4BatchMetaRevisionContent() {
        val volumes = benchS4RevisionVolumes()
        val draft = BatchMetaDraft(
            series = "海辺の記録（统一版）",
            language = LangChoice.Ja,
            forceOverrideExceptions = false,
        )
        BatchMetaEditPanel(
            selectedVolumes = volumes,
            initialDraft = draft,
            initialShowRevision = true,
            onApply = { _, _ -> },
            onDismiss = {},
            contentInsets = WindowInsets(0, 0, 0, 0),
        )
    }

    @Composable
    private fun S5BatchRenameContent() {
        val collections = benchS5SampleCollections()
        val organize = organizeStateOf(collections)
        val naming = NamingState(namingSchemeSeedOf(collections))
        val store = benchS5TemplateStore()
        BatchRenameScreen(
            allFolderCollections = collections,
            initialCollectionIds = listOf(collections.first().id),
            rootPath = workspaceHandle.displayName,
            organizeState = organize,
            onOrganizeStateChange = {},
            namingState = naming,
            onNamingStateChange = {},
            templateStore = store,
            onBack = {},
            contentInsets = WindowInsets(0, 0, 0, 0),
        )
    }

    @Composable
    private fun S6ActivityListContent() {
        ActivityCenterScreen(
            records = benchS6SampleRecords(),
            onBack = {},
            onUndoRecord = { _, _ -> Msg(TextKey.UndoNothing) },
            onRetryFailed = { null },
            contentInsets = WindowInsets(0, 0, 0, 0),
        )
    }

    @Composable
    private fun S6ActivityDetailContent() {
        val records = benchS6SampleRecords()
        val failedRecord = records.first { it.canRetryFailed }
        ActivityCenterScreen(
            records = records,
            initialRecordId = failedRecord.id,
            onBack = {},
            onUndoRecord = { _, _ -> Msg(TextKey.UndoNothing) },
            onRetryFailed = { null },
            contentInsets = WindowInsets(0, 0, 0, 0),
        )
    }

    @Composable
    private fun S7BookEditPagesContent() {
        val col = benchS7SampleCollection()
        val draft = benchS7SampleEditedDraft(col.images)
        BookEditPagesPanel(
            draft = draft,
            selectedIds = setOf(draft.workingPages[0].item.id, draft.workingPages[1].item.id),
            onSelectedIdsChange = {},
            onRequestAdd = {},
            onRequestReplace = {},
            onDeleteSelected = {},
            onResetEdits = {},
            onExitEdit = {},
            onGoToDelivery = {},
        )
    }

    @Composable
    private fun S8ShareLandingContent() {
        val plan = buildShareImportPlan(
            items = listOf(
                SharedIncomingItem(
                    "file:///cache/s/1.cbz",
                    "海辺の記録 第01巻.cbz",
                    "application/vnd.comicbook+zip",
                    42_500_000L,
                ),
                SharedIncomingItem(
                    "file:///cache/s/2.cbz",
                    "海辺の記録 第02巻.cbz",
                    "*/*",
                    38_100_000L,
                ),
                SharedIncomingItem(
                    "file:///cache/s/3.zip",
                    "番外 スケッチ集.zip",
                    "application/zip",
                    15_200_000L,
                ),
            ),
            sourceAppLabel = "微信",
            batchId = "bench_snap_s8",
        ) as ShareImportPlan.MultiArchivePicker
        val probedMap = mapOf(
            plan.collections[0].id to probeCollection(plan.collections[0], benchArchiveProbe(24, true)),
            plan.collections[1].id to probeCollection(plan.collections[1], benchArchiveProbe(18, false)),
            plan.collections[2].id to probeCollection(plan.collections[2], benchArchiveProbe(12, false)),
        )
        ShareLandingScreen(
            plan = plan,
            probedByCollectionId = probedMap,
            saveDestinationName = "Comics",
            onPickSaveDestination = {},
            onOpenCollection = {},
            onBackToHome = {},
            contentInsets = WindowInsets(0, 0, 0, 0),
        )
    }
}

// ================= Deterministic Fixtures =================

private fun benchPreviewImages(
    collectionId: String,
    dir: String,
    count: Int,
    seedBase: Int,
    prefix: String = "",
    ext: String = "jpg",
): List<SourceItem> = (1..count).map { index ->
    SourceItem(
        id = "$collectionId-$index",
        collectionId = collectionId,
        dir = dir,
        baseName = "$prefix${index.toString().padStart(3, '0')}",
        ext = ext,
        sizeBytes = 240_000L + (seedBase + index) * 1_024L,
        modifiedEpochMillis = 1_734_500_000_000L + index * 60_000L,
        createdEpochMillis = null,
        seed = seedBase + index,
    )
}

private fun benchTriageCollections(): List<ImageCollection> = listOf(
    ImageCollection(
        id = "tr-c106-1",
        name = "C106のおまけ 第01巻",
        rootDirName = "C106のおまけ 第01巻",
        seriesKey = "みくろぺえじ/C106のおまけ",
        seriesName = "C106のおまけ",
        images = benchPreviewImages("tr-c106-1", "みくろぺえじ/C106のおまけ/01", 12, 100),
    ),
    ImageCollection(
        id = "tr-c106-2",
        name = "C106のおまけ 第02巻",
        rootDirName = "C106のおまけ 第02巻",
        seriesKey = "みくろぺえじ/C106のおまけ",
        seriesName = "C106のおまけ",
        images = benchPreviewImages("tr-c106-2", "みくろぺえじ/C106のおまけ/02", 14, 150),
    ),
    ImageCollection(
        id = "tr-loose-mikuro",
        name = "日常スケッチ",
        rootDirName = "日常スケッチ",
        seriesKey = "みくろぺえじ",
        seriesName = "みくろぺえじ",
        images = benchPreviewImages("tr-loose-mikuro", "みくろぺえじ/日常スケッチ", 8, 200),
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
        images = benchPreviewImages("tr-deep-nested", "一億万軒茶屋/旅の記録/番外編", 18, 300),
    ),
    ImageCollection(
        id = "tr-download",
        name = "download-2024-10",
        rootDirName = "download-2024-10",
        seriesKey = "",
        seriesName = "",
        images = benchPreviewImages("tr-download", "download-2024-10", 31, 400),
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

private fun benchShelfCollections(): List<ImageCollection> = listOf(
    ImageCollection(
        id = "sh-v1",
        name = "[青水庵] 海辺の記録 01",
        rootDirName = "[青水庵] 海辺の記録 01",
        seriesKey = "青水庵/海辺の記録",
        seriesName = "[青水庵] 海辺の記録",
        images = benchPreviewImages("sh-v1", "青水庵/海辺の記録/01", 31, 500),
    ),
    ImageCollection(
        id = "sh-v2",
        name = "[青水庵] 海辺の記録 02",
        rootDirName = "[青水庵] 海辺の記録 02",
        seriesKey = "青水庵/海辺の記録",
        seriesName = "[青水庵] 海辺の記録",
        images = benchPreviewImages("sh-v2", "青水庵/海辺の記録/02", 28, 550),
    ),
    ImageCollection(
        id = "sh-v3",
        name = "[青水庵] 海辺の記録 番外",
        rootDirName = "[青水庵] 海辺の記録 番外",
        seriesKey = "青水庵/海辺の記録",
        seriesName = "[青水庵] 海辺の記録",
        images = benchPreviewImages("sh-v3", "青水庵/海辺の記録/ex", 12, 600),
    ),
    ImageCollection(
        id = "sh-loose-1",
        name = "download-2024-10",
        rootDirName = "download-2024-10",
        seriesKey = "",
        seriesName = "",
        images = benchPreviewImages("sh-loose-1", "download-2024-10", 31, 650),
    ),
    ImageCollection(
        id = "sh-loose-2",
        name = "お気に入りのスケッチ集",
        rootDirName = "お気に入りのスケッチ集",
        seriesKey = "",
        seriesName = "",
        images = benchPreviewImages("sh-loose-2", "お気に入りのスケッチ集", 18, 700),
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

private fun benchWorkbenchCollection(): ImageCollection = ImageCollection(
    id = "s3-col-01",
    name = "[青水庵] 海辺の記録 第01巻",
    rootDirName = "[青水庵] 海辺の記録 第01巻",
    seriesKey = "青水庵/海辺の記録",
    seriesName = "[青水庵] 海辺の記録",
    images = benchPreviewImages("s3-col-01", "青水庵/海辺の記録/01", 8, 800, prefix = "IMG_"),
)

private fun benchS4SampleCollections(): List<ImageCollection> = listOf(
    ImageCollection(
        id = "s4-vol-1",
        name = "[青水庵] 海辺の記録 第01巻",
        rootDirName = "[青水庵] 海辺の記録 第01巻",
        seriesKey = "青水庵/海辺の記録",
        seriesName = "[青水庵] 海辺の記録",
        images = benchPreviewImages("s4-vol-1", "青水庵/海辺の記録/01", 14, 1100, prefix = "IMG_"),
    ),
    ImageCollection(
        id = "s4-vol-2",
        name = "[青水庵] 海辺の記録 第02巻",
        rootDirName = "[青水庵] 海辺の記録 第02巻",
        seriesKey = "青水庵/海辺の記録",
        seriesName = "[青水庵] 海辺の記録",
        images = benchPreviewImages("s4-vol-2", "青水庵/海辺の記録/02", 18, 1200, prefix = "IMG_"),
    ),
    ImageCollection(
        id = "s4-cbz-1",
        name = "[青水庵] 海辺の記録 第03巻",
        rootDirName = "[青水庵] 海辺の記録 第03巻",
        seriesKey = "青水庵/海辺の記録",
        seriesName = "[青水庵] 海辺の記録",
        images = emptyList(),
        packedCbz = SourceItem(
            id = "s4-cbz-1-file",
            collectionId = "s4-cbz-1",
            dir = "青水庵/海辺の記録",
            baseName = "[青水庵] 海辺の記録 第03巻",
            ext = "cbz",
            sizeBytes = 24_000_000L,
            modifiedEpochMillis = 1_734_600_500_000L,
            createdEpochMillis = null,
            seed = 1300,
        ),
    ),
    ImageCollection(
        id = "s4-loose-1",
        name = "夏休みスケッチ集",
        rootDirName = "夏休みスケッチ集",
        seriesKey = "",
        seriesName = "",
        images = benchPreviewImages("s4-loose-1", "夏休みスケッチ集", 12, 1400, prefix = "IMG_"),
    ),
)

private fun benchS4RevisionVolumes(): List<ComicVolume> {
    val collections = benchS4SampleCollections().take(3)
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

private fun benchS5SampleCollections(): List<ImageCollection> = listOf(
    ImageCollection(
        id = "s5-col-1",
        name = "[青水庵] 海辺の記録 第01巻",
        rootDirName = "[青水庵] 海辺の記録 第01巻",
        seriesKey = "青水庵/海辺の記録",
        seriesName = "[青水庵] 海辺の記録",
        images = benchPreviewImages("s5-col-1", "海辺の記録 第01巻", 8, 1500, prefix = "IMG_2026_"),
    ),
    ImageCollection(
        id = "s5-col-2",
        name = "[青水庵] 海辺の記録 第02巻",
        rootDirName = "[青水庵] 海辺の記録 第02巻",
        seriesKey = "青水庵/海辺の記録",
        seriesName = "[青水庵] 海辺の記録",
        images = benchPreviewImages("s5-col-2", "海辺の記録 第02巻", 4, 1600, prefix = "RAW_", ext = "png"),
    ),
)

private fun benchS5TemplateStore(): InMemoryNamingTemplateStore {
    val fav = createUserNamingTemplate(
        id = "user-fav-1",
        name = "漫画标准（两位）",
        scheme = NamingScheme(
            rootDirName = "",
            components = listOf(
                NameComponent(NameComponentKind.RootDir),
                NameComponent(NameComponentKind.ImageIndex),
            ),
            indexPadding = 2,
        ),
        nowEpochMs = 1_734_600_900_000L,
        isFavorite = true,
    )
    val recent = createUserNamingTemplate(
        id = "user-rec-1",
        name = "纯序号保留原名",
        scheme = NamingScheme(
            rootDirName = "",
            components = listOf(
                NameComponent(NameComponentKind.ImageIndex),
                NameComponent(NameComponentKind.OrigName),
            ),
            indexPadding = 3,
        ),
        nowEpochMs = 1_734_600_800_000L,
        isFavorite = false,
    )
    return InMemoryNamingTemplateStore(listOf(fav, recent))
}

private fun benchS6SampleRecords(): List<ActivityRecord> {
    val day2 = 1_797_700_000_000L
    val day1 = day2 - 86_400_000L
    return listOf(
        createActivityRecord(
            id = "s6-meta-fail",
            kind = ActivityKind.UpdateMetadata,
            timestampEpochMs = day2,
            workspaceName = "test",
            report = ExecutionReport(
                kind = ExecKind.Package,
                entries = listOf(
                    ExecEntry("v1", "[青水庵] 第01卷.cbz", ExecOutcome.Succeeded, createdPath = "[青水庵] 第01卷.cbz"),
                    ExecEntry("v2", "[青水庵] 第02卷.cbz", ExecOutcome.Succeeded, createdPath = "[青水庵] 第02卷.cbz"),
                    ExecEntry("v3", "[青水庵] 第03卷.cbz", ExecOutcome.Failed, reason = Msg(TextKey.OutcomeFailed)),
                ),
            ),
        ),
        createActivityRecord(
            id = "s6-rename-ok",
            kind = ActivityKind.Rename,
            timestampEpochMs = day2 - 1_200_000L,
            workspaceName = "test",
            report = ExecutionReport(
                kind = ExecKind.Rename,
                entries = (1..8).map { i ->
                    ExecEntry(
                        "r-$i",
                        "IMG_0$i.jpg",
                        ExecOutcome.Succeeded,
                        createdPath = "海辺の記録_00$i.jpg",
                        originalPath = "IMG_0$i.jpg",
                    )
                },
            ),
        ),
        createActivityRecord(
            id = "s6-pack-undone",
            kind = ActivityKind.Package,
            timestampEpochMs = day1,
            workspaceName = "manga",
            report = ExecutionReport(
                kind = ExecKind.Package,
                entries = listOf(
                    ExecEntry("p1", "Series_01.cbz", ExecOutcome.Succeeded, createdPath = "Series_01.cbz"),
                    ExecEntry("p2", "Series_02.cbz", ExecOutcome.Skipped, reason = Msg(TextKey.OutcomeSkipped)),
                ),
            ),
        ).copy(undoneCount = 1, undoneAtEpochMs = day1 + 600_000L),
    )
}

private fun benchS7SampleCollection(): ImageCollection = ImageCollection(
    id = "s7-col-1",
    name = "[青水庵] 海辺の記録 第01巻",
    rootDirName = "[青水庵] 海辺の記録 第01巻",
    seriesKey = "青水庵/海辺の記録",
    seriesName = "[青水庵] 海辺の記録",
    images = benchPreviewImages("s7-col-1", "海辺の記録 第01巻", 8, 1700, prefix = "page_"),
)

private fun benchS7PickedItem(id: String, name: String, seed: Int): SourceItem = SourceItem(
    id = id,
    collectionId = "s7-col-1",
    dir = "",
    baseName = name,
    ext = "png",
    sizeBytes = 900_000L,
    modifiedEpochMillis = 1_734_700_000_000L + seed,
    createdEpochMillis = null,
    seed = seed,
)

private fun benchS7SampleEditedDraft(pages: List<SourceItem>) =
    applyDeletePages(
        applyAddPages(
            applyReplacePairs(
                initialBookEditDraft(pages),
                buildReplacePairs(
                    targets = listOf(IndexedValue(1, pages[1])),
                    replacements = listOf(benchS7PickedItem("hd-2", "HD_002", 202)),
                    mode = ReplaceMatchMode.ByPageOrder,
                ),
            ),
            newItems = listOf(benchS7PickedItem("extra-1", "Bonus_009", 303)),
            placement = AddPagePlacement.AtEnd,
        ),
        targetPageIds = setOf(pages.last().id),
    )

private fun benchArchiveProbe(pageCount: Int, hasComicInfo: Boolean): ArchiveIndexProbe = ArchiveIndexProbe {
    val entries = (1..pageCount).map { idx ->
        val pad = idx.toString().padStart(3, '0')
        ArchiveEntryInfo(entryPath = "$pad.jpg", uncompressedSizeBytes = 256_000L)
    }
    ArchiveIndexResult(entries = entries, hasComicInfo = hasComicInfo)
}
