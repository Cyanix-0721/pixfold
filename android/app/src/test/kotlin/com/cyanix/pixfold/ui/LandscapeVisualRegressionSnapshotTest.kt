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
import com.cyanix.pixfold.ui.bench.BatchPackScreen
import com.cyanix.pixfold.ui.bench.BatchRenameScreen
import com.cyanix.pixfold.ui.bench.CollectionWorkbenchScreen
import com.cyanix.pixfold.ui.bench.ShareLandingScreen
import com.cyanix.pixfold.ui.bench.WorkspaceBenchScreen
import com.cyanix.pixfold.ui.settings.LicensesScreen
import com.cyanix.pixfold.ui.settings.SettingsScreen
import com.cyanix.pixfold.ui.workspace.WorkspaceState
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.mikepenz.aboutlibraries.Libs
import com.mikepenz.aboutlibraries.entity.Developer
import com.mikepenz.aboutlibraries.entity.Library
import com.mikepenz.aboutlibraries.entity.License
import com.mikepenz.aboutlibraries.entity.Scm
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
 * 横屏手机（`w794dp-h361dp-560dpi`）与平板（`w1024dp-h640dp-320dpi`）双栏工作台 Roborazzi 快照套件。
 *
 * - 手机横屏 15 场景 × 纯黑/浅色 = 30 张；
 * - 平板 6 场景 × 纯黑/浅色 = 12 张；
 * 合计 42 张新黄金图，全部使用 `landscape_` 前缀，与既有 60 张竖屏黄金图完全隔离。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "zh-rCN-w794dp-h361dp-560dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LandscapeVisualRegressionSnapshotTest {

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

    // ================= Phone Landscape (794x361dp, 15 scenes x 2 = 30) =================

    @Test fun phone_triage_pureBlack() = captureSnapshot("landscape_phone_triage_pure_black", pureBlackSettings) { TriageContent() }
    @Test fun phone_triage_light() = captureSnapshot("landscape_phone_triage_light", lightSettings) { TriageContent() }

    @Test fun phone_shelf_pureBlack() = captureSnapshot("landscape_phone_shelf_pure_black", pureBlackSettings) { ShelfContent() }
    @Test fun phone_shelf_light() = captureSnapshot("landscape_phone_shelf_light", lightSettings) { ShelfContent() }

    @Test fun phone_shelfMultiSelect_pureBlack() = captureSnapshot("landscape_phone_shelf_multi_select_pure_black", pureBlackSettings) { ShelfMultiSelectContent() }
    @Test fun phone_shelfMultiSelect_light() = captureSnapshot("landscape_phone_shelf_multi_select_light", lightSettings) { ShelfMultiSelectContent() }

    @Test fun phone_workbenchPages_pureBlack() = captureSnapshot("landscape_phone_workbench_pages_pure_black", pureBlackSettings) { WorkbenchPagesContent() }
    @Test fun phone_workbenchPages_light() = captureSnapshot("landscape_phone_workbench_pages_light", lightSettings) { WorkbenchPagesContent() }

    @Test fun phone_workbenchInfo_pureBlack() = captureSnapshot("landscape_phone_workbench_info_pure_black", pureBlackSettings) { WorkbenchInfoContent() }
    @Test fun phone_workbenchInfo_light() = captureSnapshot("landscape_phone_workbench_info_light", lightSettings) { WorkbenchInfoContent() }

    @Test fun phone_workbenchDeliveryFolder_pureBlack() = captureSnapshot("landscape_phone_workbench_delivery_folder_pure_black", pureBlackSettings) { WorkbenchDeliveryFolderContent() }
    @Test fun phone_workbenchDeliveryFolder_light() = captureSnapshot("landscape_phone_workbench_delivery_folder_light", lightSettings) { WorkbenchDeliveryFolderContent() }

    @Test fun phone_workbenchDeliveryCbz_pureBlack() = captureSnapshot("landscape_phone_workbench_delivery_cbz_pure_black", pureBlackSettings) { WorkbenchDeliveryCbzContent() }
    @Test fun phone_workbenchDeliveryCbz_light() = captureSnapshot("landscape_phone_workbench_delivery_cbz_light", lightSettings) { WorkbenchDeliveryCbzContent() }

    @Test fun phone_bookEditPages_pureBlack() = captureSnapshot("landscape_phone_book_edit_pages_pure_black", pureBlackSettings) { BookEditPagesContent() }
    @Test fun phone_bookEditPages_light() = captureSnapshot("landscape_phone_book_edit_pages_light", lightSettings) { BookEditPagesContent() }

    @Test fun phone_batchRename_pureBlack() = captureSnapshot("landscape_phone_batch_rename_pure_black", pureBlackSettings) { BatchRenameContent() }
    @Test fun phone_batchRename_light() = captureSnapshot("landscape_phone_batch_rename_light", lightSettings) { BatchRenameContent() }

    @Test fun phone_batchMetaLive_pureBlack() = captureSnapshot("landscape_phone_batch_meta_live_pure_black", pureBlackSettings) { BatchMetaLiveContent() }
    @Test fun phone_batchMetaLive_light() = captureSnapshot("landscape_phone_batch_meta_live_light", lightSettings) { BatchMetaLiveContent() }

    @Test fun phone_batchPack_pureBlack() = captureSnapshot("landscape_phone_batch_pack_pure_black", pureBlackSettings) { BatchPackContent() }
    @Test fun phone_batchPack_light() = captureSnapshot("landscape_phone_batch_pack_light", lightSettings) { BatchPackContent() }

    @Test fun phone_activityCenter_pureBlack() = captureSnapshot("landscape_phone_activity_center_pure_black", pureBlackSettings) { ActivityCenterContent() }
    @Test fun phone_activityCenter_light() = captureSnapshot("landscape_phone_activity_center_light", lightSettings) { ActivityCenterContent() }

    @Test fun phone_settings_pureBlack() = captureSnapshot("landscape_phone_settings_pure_black", pureBlackSettings) { SettingsContent(pureBlackSettings) }
    @Test fun phone_settings_light() = captureSnapshot("landscape_phone_settings_light", lightSettings) { SettingsContent(lightSettings) }

    @Test fun phone_licenses_pureBlack() = captureSnapshot("landscape_phone_licenses_pure_black", pureBlackSettings) { LicensesContent() }
    @Test fun phone_licenses_light() = captureSnapshot("landscape_phone_licenses_light", lightSettings) { LicensesContent() }

    @Test fun phone_shareLanding_pureBlack() = captureSnapshot("landscape_phone_share_landing_pure_black", pureBlackSettings) { ShareLandingContent() }
    @Test fun phone_shareLanding_light() = captureSnapshot("landscape_phone_share_landing_light", lightSettings) { ShareLandingContent() }

    // ================= Tablet (1024x640dp, 6 scenes x 2 = 12) =================

    @Test @Config(qualifiers = "zh-rCN-w1024dp-h640dp-320dpi")
    fun tablet_shelf_pureBlack() = captureSnapshot("landscape_tablet_shelf_pure_black", pureBlackSettings) { ShelfContent() }
    @Test @Config(qualifiers = "zh-rCN-w1024dp-h640dp-320dpi")
    fun tablet_shelf_light() = captureSnapshot("landscape_tablet_shelf_light", lightSettings) { ShelfContent() }

    @Test @Config(qualifiers = "zh-rCN-w1024dp-h640dp-320dpi")
    fun tablet_workbenchPages_pureBlack() = captureSnapshot("landscape_tablet_workbench_pages_pure_black", pureBlackSettings) { WorkbenchPagesContent() }
    @Test @Config(qualifiers = "zh-rCN-w1024dp-h640dp-320dpi")
    fun tablet_workbenchPages_light() = captureSnapshot("landscape_tablet_workbench_pages_light", lightSettings) { WorkbenchPagesContent() }

    @Test @Config(qualifiers = "zh-rCN-w1024dp-h640dp-320dpi")
    fun tablet_workbenchDeliveryCbz_pureBlack() = captureSnapshot("landscape_tablet_workbench_delivery_cbz_pure_black", pureBlackSettings) { WorkbenchDeliveryCbzContent() }
    @Test @Config(qualifiers = "zh-rCN-w1024dp-h640dp-320dpi")
    fun tablet_workbenchDeliveryCbz_light() = captureSnapshot("landscape_tablet_workbench_delivery_cbz_light", lightSettings) { WorkbenchDeliveryCbzContent() }

    @Test @Config(qualifiers = "zh-rCN-w1024dp-h640dp-320dpi")
    fun tablet_batchMetaLive_pureBlack() = captureSnapshot("landscape_tablet_batch_meta_live_pure_black", pureBlackSettings) { BatchMetaLiveContent() }
    @Test @Config(qualifiers = "zh-rCN-w1024dp-h640dp-320dpi")
    fun tablet_batchMetaLive_light() = captureSnapshot("landscape_tablet_batch_meta_live_light", lightSettings) { BatchMetaLiveContent() }

    @Test @Config(qualifiers = "zh-rCN-w1024dp-h640dp-320dpi")
    fun tablet_activityCenter_pureBlack() = captureSnapshot("landscape_tablet_activity_center_pure_black", pureBlackSettings) { ActivityCenterContent() }
    @Test @Config(qualifiers = "zh-rCN-w1024dp-h640dp-320dpi")
    fun tablet_activityCenter_light() = captureSnapshot("landscape_tablet_activity_center_light", lightSettings) { ActivityCenterContent() }

    @Test @Config(qualifiers = "zh-rCN-w1024dp-h640dp-320dpi")
    fun tablet_settings_pureBlack() = captureSnapshot("landscape_tablet_settings_pure_black", pureBlackSettings) { SettingsContent(pureBlackSettings) }
    @Test @Config(qualifiers = "zh-rCN-w1024dp-h640dp-320dpi")
    fun tablet_settings_light() = captureSnapshot("landscape_tablet_settings_light", lightSettings) { SettingsContent(lightSettings) }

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
    private fun TriageContent() {
        val collections = lsTriageCollections()
        val initial = buildInitialBenchState(workspaceHandle.treeUri, collections)
        val benchState = initial.copy(
            expandedFolders = initial.expandedFolders + setOf("みくろぺえじ", "一億万軒茶屋"),
        )
        WorkspaceBenchScreen(
            workspaceState = WorkspaceState.Ready(workspaceHandle, collections),
            benchState = benchState,
            onBenchStateChange = {},
            onPickWorkspace = {},
            onOpenWorkspaceList = {},
            onStartScan = {},
            onOpenCollection = {},
            onOpenActivity = {},
            onOpenSettings = {},
            contentInsets = WindowInsets(0),
        )
    }

    @Composable
    private fun ShelfContent() {
        val collections = lsShelfCollections()
        val volumes = comicVolumesFrom(collections, workspaceHandle.displayName) { it.id == "sh-cbz" }
            .associateBy { it.id }
        val probed = mapOf("sh-cbz" to probeCollection(collections.last(), lsArchiveProbe(24, true)))
        val benchState = markRecentCollection(
            switchSection(
                confirmAllHighConfidence(buildInitialBenchState(workspaceHandle.treeUri, collections)),
                BenchSection.Shelf,
            ),
            "sh-v1",
        )
        WorkspaceBenchScreen(
            workspaceState = WorkspaceState.Ready(workspaceHandle, collections),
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
            contentInsets = WindowInsets(0),
        )
    }

    @Composable
    private fun ShelfMultiSelectContent() {
        val collections = lsShelfCollections()
        val volumes = comicVolumesFrom(collections, workspaceHandle.displayName) { it.id == "sh-cbz" }
            .associateBy { it.id }
        val probed = mapOf("sh-cbz" to probeCollection(collections.last(), lsArchiveProbe(24, true)))
        val benchState = switchSection(
            confirmAllHighConfidence(buildInitialBenchState(workspaceHandle.treeUri, collections)),
            BenchSection.Shelf,
        )
        WorkspaceBenchScreen(
            workspaceState = WorkspaceState.Ready(workspaceHandle, collections),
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
            initialSelectedShelfIds = setOf("sh-v1", "sh-v2", "sh-cbz"),
            contentInsets = WindowInsets(0),
        )
    }

    @Composable
    private fun WorkbenchPagesContent() {
        val collection = lsWorkbenchCollection()
        val volume = comicVolumesFrom(listOf(collection), workspaceHandle.displayName) { false }
            .single().copy(language = LangChoice.Ja, volume = 1)
        CollectionWorkbenchScreen(
            collection = collection,
            volume = volume,
            rootPath = workspaceHandle.displayName,
            organizeState = organizeStateOf(listOf(collection)),
            onOrganizeStateChange = {},
            namingState = NamingState(NamingScheme(rootDirName = collection.name)),
            onNamingStateChange = {},
            endpoint = DeliveryEndpoint.PackToCbz,
            onEndpointChange = {},
            onVolumeChange = {},
            onBack = {},
            initialTab = WorkbenchTab.Pages,
            contentInsets = WindowInsets(0),
        )
    }

    @Composable
    private fun WorkbenchInfoContent() {
        val collection = lsWorkbenchCollection()
        val base = comicVolumesFrom(listOf(collection), workspaceHandle.displayName) { false }
            .single().copy(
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
            namingState = NamingState(NamingScheme(rootDirName = collection.name)),
            onNamingStateChange = {},
            endpoint = DeliveryEndpoint.PackToCbz,
            onEndpointChange = {},
            onVolumeChange = {},
            onBack = {},
            initialTab = WorkbenchTab.Info,
            contentInsets = WindowInsets(0),
        )
    }

    @Composable
    private fun WorkbenchDeliveryFolderContent() {
        val collection = lsWorkbenchCollection()
        val volume = comicVolumesFrom(listOf(collection), workspaceHandle.displayName) { false }
            .single().copy(language = LangChoice.Ja, volume = 1)
        val conflictId = collection.images[1].id
        val namingState = NamingState(
            scheme = NamingScheme(rootDirName = collection.name),
            overrides = mapOf(conflictId to "${collection.name}_001.jpg"),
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
            contentInsets = WindowInsets(0),
        )
    }

    @Composable
    private fun WorkbenchDeliveryCbzContent() {
        val collection = lsWorkbenchCollection()
        val base = comicVolumesFrom(listOf(collection), workspaceHandle.displayName) { true }
            .single().copy(volume = null, outputExists = true)
        val volume = setMetaValue(
            setMetaValue(base, MetaField.Title, MetaValue.Text("海辺の記録 改訂版")),
            MetaField.Language,
            MetaValue.Language(LangChoice.Ja),
        )
        CollectionWorkbenchScreen(
            collection = collection,
            volume = volume,
            rootPath = workspaceHandle.displayName,
            organizeState = organizeStateOf(listOf(collection)),
            onOrganizeStateChange = {},
            namingState = NamingState(NamingScheme(rootDirName = collection.name)),
            onNamingStateChange = {},
            endpoint = DeliveryEndpoint.PackToCbz,
            onEndpointChange = {},
            onVolumeChange = {},
            onBack = {},
            initialTab = WorkbenchTab.Delivery,
            contentInsets = WindowInsets(0),
        )
    }

    @Composable
    private fun BookEditPagesContent() {
        val col = lsArchiveEditCollection()
        val probed = probeCollection(col, lsArchiveProbe(8, true))
        val draft = lsEditedDraft(probed.entries)
        val volume = comicVolumesFrom(listOf(col), workspaceHandle.displayName) { false }
            .single().copy(language = LangChoice.Ja, volume = 1)
        CollectionWorkbenchScreen(
            collection = col,
            volume = volume,
            rootPath = workspaceHandle.displayName,
            organizeState = organizeStateOf(listOf(col)),
            onOrganizeStateChange = {},
            namingState = NamingState(NamingScheme(rootDirName = col.name)),
            onNamingStateChange = {},
            endpoint = DeliveryEndpoint.PackToCbz,
            onEndpointChange = {},
            onVolumeChange = {},
            onBack = {},
            probedSource = probed,
            initialTab = WorkbenchTab.Pages,
            initialBookEditMode = true,
            initialBookEditDraft = draft,
            contentInsets = WindowInsets(0),
        )
    }

    @Composable
    private fun BatchRenameContent() {
        val collections = lsRenameCollections()
        BatchRenameScreen(
            allFolderCollections = collections,
            initialCollectionIds = listOf(collections.first().id),
            rootPath = workspaceHandle.displayName,
            organizeState = organizeStateOf(collections),
            onOrganizeStateChange = {},
            namingState = NamingState(namingSchemeSeedOf(collections)),
            onNamingStateChange = {},
            templateStore = lsTemplateStore(),
            onBack = {},
            contentInsets = WindowInsets(0),
        )
    }

    @Composable
    private fun BatchMetaLiveContent() {
        val volumes = lsRevisionVolumes()
        BatchMetaEditPanel(
            selectedVolumes = volumes,
            initialDraft = BatchMetaDraft(
                series = "海辺の記録（统一版）",
                language = LangChoice.Ja,
                forceOverrideExceptions = false,
            ),
            onApply = { _, _ -> },
            onDismiss = {},
            contentInsets = WindowInsets(0),
        )
    }

    @Composable
    private fun BatchPackContent() {
        val collections = lsRenameCollections()
        val volumes = comicVolumesFrom(collections, workspaceHandle.displayName) { false }
        BatchPackScreen(
            volumes = volumes,
            rootPath = workspaceHandle.displayName,
            packExecutor = null,
            onVolumesChange = {},
            onWorkspaceMutated = {},
            onBack = {},
            contentInsets = WindowInsets(0),
        )
    }

    @Composable
    private fun ActivityCenterContent() {
        ActivityCenterScreen(
            records = lsActivityRecords(),
            onBack = {},
            onUndoRecord = { _, _ -> Msg(TextKey.UndoNothing) },
            onRetryFailed = { null },
            contentInsets = WindowInsets(0),
        )
    }

    @Composable
    private fun SettingsContent(settings: PixFoldSettings) {
        SettingsScreen(
            settings = settings,
            onChange = {},
            onBack = {},
            onOpenLicenses = {},
            supportedRefreshRates = listOf(60, 120),
            contentInsets = WindowInsets(0),
        )
    }

    @Composable
    private fun LicensesContent() {
        val apache = License(
            name = "Apache-2.0",
            url = "https://www.apache.org/licenses/LICENSE-2.0",
            year = null,
            spdxId = "Apache-2.0",
            licenseContent = null,
            hash = "apache-2.0",
        )
        val mit = License(
            name = "MIT",
            url = "https://opensource.org/licenses/MIT",
            year = null,
            spdxId = "MIT",
            licenseContent = null,
            hash = "mit",
        )
        val mockLibs = Libs(
            libraries = listOf(
                Library(
                    uniqueId = "androidx.compose.material3:material3",
                    artifactVersion = "1.5.0-rc01",
                    name = "Compose Material 3",
                    description = null,
                    website = "https://developer.android.com/jetpack/androidx/releases/compose-material3",
                    developers = listOf(Developer(name = "The Android Open Source Project", organisationUrl = null)),
                    organization = null,
                    scm = Scm(connection = null, developerConnection = null, url = "https://cs.android.com"),
                    licenses = setOf(apache),
                    funding = emptySet(),
                    tag = null,
                    targets = emptySet(),
                ),
                Library(
                    uniqueId = "com.materialkolor:material-color-utilities",
                    artifactVersion = "2.1.20",
                    name = "Material Color Utilities",
                    description = null,
                    website = "https://github.com/jordond/material-kolor",
                    developers = listOf(Developer(name = "Jordon de Hoog", organisationUrl = null)),
                    organization = null,
                    scm = null,
                    licenses = setOf(apache, mit),
                    funding = emptySet(),
                    tag = null,
                    targets = emptySet(),
                ),
            ),
            licenses = setOf(apache, mit),
        )
        LicensesScreen(
            onBack = {},
            librariesOverride = mockLibs,
            contentInsets = WindowInsets(0),
        )
    }

    @Composable
    private fun ShareLandingContent() {
        val plan = buildShareImportPlan(
            items = listOf(
                SharedIncomingItem("file:///cache/s/1.cbz", "海辺の記録 第01巻.cbz", "application/vnd.comicbook+zip", 42_500_000L),
                SharedIncomingItem("file:///cache/s/2.cbz", "海辺の記録 第02巻.cbz", "*/*", 38_100_000L),
                SharedIncomingItem("file:///cache/s/3.zip", "番外 スケッチ集.zip", "application/zip", 15_200_000L),
            ),
            sourceAppLabel = "微信",
            batchId = "ls_snap_s8",
        ) as ShareImportPlan.MultiArchivePicker
        val probedMap = mapOf(
            plan.collections[0].id to probeCollection(plan.collections[0], lsArchiveProbe(24, true)),
            plan.collections[1].id to probeCollection(plan.collections[1], lsArchiveProbe(18, false)),
            plan.collections[2].id to probeCollection(plan.collections[2], lsArchiveProbe(12, false)),
        )
        ShareLandingScreen(
            plan = plan,
            probedByCollectionId = probedMap,
            saveDestinationName = "Comics",
            onPickSaveDestination = {},
            onOpenCollection = {},
            onBackToHome = {},
            contentInsets = WindowInsets(0),
        )
    }
}

// ================= Deterministic Fixtures =================

private fun lsPreviewImages(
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

private fun lsTriageCollections(): List<ImageCollection> = listOf(
    ImageCollection(
        id = "tr-c106-1",
        name = "C106のおまけ 第01巻",
        rootDirName = "C106のおまけ 第01巻",
        seriesKey = "みくろぺえじ/C106のおまけ",
        seriesName = "C106のおまけ",
        images = lsPreviewImages("tr-c106-1", "みくろぺえじ/C106のおまけ/01", 12, 100),
    ),
    ImageCollection(
        id = "tr-c106-2",
        name = "C106のおまけ 第02巻",
        rootDirName = "C106のおまけ 第02巻",
        seriesKey = "みくろぺえじ/C106のおまけ",
        seriesName = "C106のおまけ",
        images = lsPreviewImages("tr-c106-2", "みくろぺえじ/C106のおまけ/02", 14, 150),
    ),
    ImageCollection(
        id = "tr-loose-mikuro",
        name = "日常スケッチ",
        rootDirName = "日常スケッチ",
        seriesKey = "みくろぺえじ",
        seriesName = "みくろぺえじ",
        images = lsPreviewImages("tr-loose-mikuro", "みくろぺえじ/日常スケッチ", 8, 200),
    ),
    ImageCollection(
        id = "tr-deep-nested",
        name = "番外編スケッチ",
        rootDirName = "番外編スケッチ",
        seriesKey = "一億万軒茶屋/旅の記録/番外編",
        seriesName = "番外編",
        images = lsPreviewImages("tr-deep-nested", "一億万軒茶屋/旅の記録/番外編", 18, 300),
    ),
    ImageCollection(
        id = "tr-download",
        name = "download-2024-10",
        rootDirName = "download-2024-10",
        seriesKey = "",
        seriesName = "",
        images = lsPreviewImages("tr-download", "download-2024-10", 31, 400),
    ),
)

private fun lsShelfCollections(): List<ImageCollection> = listOf(
    ImageCollection(
        id = "sh-v1",
        name = "[青水庵] 海辺の記録 01",
        rootDirName = "[青水庵] 海辺の記録 01",
        seriesKey = "青水庵/海辺の記録",
        seriesName = "[青水庵] 海辺の記録",
        images = lsPreviewImages("sh-v1", "青水庵/海辺の記録/01", 31, 500),
    ),
    ImageCollection(
        id = "sh-v2",
        name = "[青水庵] 海辺の記録 02",
        rootDirName = "[青水庵] 海辺の記録 02",
        seriesKey = "青水庵/海辺の記録",
        seriesName = "[青水庵] 海辺の記録",
        images = lsPreviewImages("sh-v2", "青水庵/海辺の記録/02", 28, 550),
    ),
    ImageCollection(
        id = "sh-v3",
        name = "[青水庵] 海辺の記録 番外",
        rootDirName = "[青水庵] 海辺の記録 番外",
        seriesKey = "青水庵/海辺の記録",
        seriesName = "[青水庵] 海辺の記録",
        images = lsPreviewImages("sh-v3", "青水庵/海辺の記録/ex", 12, 600),
    ),
    ImageCollection(
        id = "sh-loose-1",
        name = "download-2024-10",
        rootDirName = "download-2024-10",
        seriesKey = "",
        seriesName = "",
        images = lsPreviewImages("sh-loose-1", "download-2024-10", 31, 650),
    ),
    ImageCollection(
        id = "sh-loose-2",
        name = "お気に入りのスケッチ集",
        rootDirName = "お気に入りのスケッチ集",
        seriesKey = "",
        seriesName = "",
        images = lsPreviewImages("sh-loose-2", "お気に入りのスケッチ集", 18, 700),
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
            uri = "content://test/sh-cbz.cbz",
        ),
    ),
)

private fun lsWorkbenchCollection(): ImageCollection = ImageCollection(
    id = "ls-col-01",
    name = "[青水庵] 海辺の記録 第01巻",
    rootDirName = "[青水庵] 海辺の記録 第01巻",
    seriesKey = "青水庵/海辺の記録",
    seriesName = "[青水庵] 海辺の記録",
    images = lsPreviewImages("ls-col-01", "青水庵/海辺の記録/01", 12, 800, prefix = "IMG_"),
)

private fun lsArchiveEditCollection(): ImageCollection = ImageCollection(
    id = "ls-edit-01",
    name = "[青水庵] 海辺の記録 第01巻",
    rootDirName = "[青水庵] 海辺の記録 第01巻",
    seriesKey = "青水庵/海辺の記録",
    seriesName = "[青水庵] 海辺の記録",
    images = emptyList(),
    packedCbz = SourceItem(
        id = "ls-edit-cbz",
        collectionId = "ls-edit-01",
        dir = "青水庵/海辺の記録",
        baseName = "[青水庵] 海辺の記録 第01巻",
        ext = "cbz",
        sizeBytes = 24_000_000L,
        modifiedEpochMillis = 1_734_500_000_000L,
        createdEpochMillis = null,
        seed = 900,
        uri = "content://test/ls-edit-01.cbz",
    ),
)

private fun lsPickedItem(id: String, name: String, seed: Int): SourceItem = SourceItem(
    id = id,
    collectionId = "ls-edit-01",
    dir = "",
    baseName = name,
    ext = "png",
    sizeBytes = 900_000L,
    modifiedEpochMillis = 1_734_700_000_000L + seed,
    createdEpochMillis = null,
    seed = seed,
)

private fun lsEditedDraft(pages: List<SourceItem>) =
    applyDeletePages(
        applyAddPages(
            applyReplacePairs(
                initialBookEditDraft(pages),
                buildReplacePairs(
                    targets = listOf(IndexedValue(1, pages[1])),
                    replacements = listOf(lsPickedItem("hd-2", "HD_002", 202)),
                    mode = ReplaceMatchMode.ByPageOrder,
                ),
            ),
            newItems = listOf(lsPickedItem("extra-1", "Bonus_009", 303)),
            placement = AddPagePlacement.AtEnd,
        ),
        targetPageIds = setOf(pages.last().id),
    )

private fun lsRenameCollections(): List<ImageCollection> = listOf(
    ImageCollection(
        id = "ls-ren-1",
        name = "[青水庵] 海辺の記録 第01巻",
        rootDirName = "[青水庵] 海辺の記録 第01巻",
        seriesKey = "青水庵/海辺の記録",
        seriesName = "[青水庵] 海辺の記録",
        images = lsPreviewImages("ls-ren-1", "海辺の記録 第01巻", 8, 1500, prefix = "IMG_2026_"),
    ),
    ImageCollection(
        id = "ls-ren-2",
        name = "[青水庵] 海辺の記録 第02巻",
        rootDirName = "[青水庵] 海辺の記録 第02巻",
        seriesKey = "青水庵/海辺の記録",
        seriesName = "[青水庵] 海辺の記録",
        images = lsPreviewImages("ls-ren-2", "海辺の記録 第02巻", 4, 1600, prefix = "RAW_", ext = "png"),
    ),
)

private fun lsRevisionVolumes(): List<ComicVolume> {
    val cols = lsShelfCollections().take(3)
    val base = comicVolumesFrom(cols, "test") { false }
    return listOf(
        base[0].copy(series = "海辺の記録", volume = 1),
        base[1].copy(series = "海辺の記録 特别篇", overridden = setOf(MetaField.Series), volume = 2),
        base[2].copy(series = "海辺の記録", volume = 3),
    )
}

private fun lsTemplateStore(): InMemoryNamingTemplateStore {
    val fav = createUserNamingTemplate(
        id = "user-fav-1",
        name = "漫画标准（两位）",
        scheme = NamingScheme(
            rootDirName = "",
            components = listOf(NameComponent(NameComponentKind.RootDir), NameComponent(NameComponentKind.ImageIndex)),
            indexPadding = 2,
        ),
        nowEpochMs = 1_734_600_900_000L,
        isFavorite = true,
    )
    return InMemoryNamingTemplateStore(listOf(fav))
}

private fun lsActivityRecords(): List<ActivityRecord> {
    val day2 = 1_797_700_000_000L
    val day1 = day2 - 86_400_000L
    return listOf(
        createActivityRecord(
            id = "ls-meta-fail",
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
            id = "ls-rename-ok",
            kind = ActivityKind.Rename,
            timestampEpochMs = day2 - 1_200_000L,
            workspaceName = "test",
            report = ExecutionReport(
                kind = ExecKind.Rename,
                entries = (1..6).map { i ->
                    ExecEntry("r-$i", "IMG_0$i.jpg", ExecOutcome.Succeeded, createdPath = "海辺の記録_00$i.jpg", originalPath = "IMG_0$i.jpg")
                },
            ),
        ),
        createActivityRecord(
            id = "ls-pack-undone",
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

private fun lsArchiveProbe(pageCount: Int, hasComicInfo: Boolean): ArchiveIndexProbe = ArchiveIndexProbe {
    val entries = (1..pageCount).map { idx ->
        val pad = idx.toString().padStart(3, '0')
        ArchiveEntryInfo(entryPath = "$pad.jpg", uncompressedSizeBytes = 256_000L)
    }
    ArchiveIndexResult(entries = entries, hasComicInfo = hasComicInfo)
}
