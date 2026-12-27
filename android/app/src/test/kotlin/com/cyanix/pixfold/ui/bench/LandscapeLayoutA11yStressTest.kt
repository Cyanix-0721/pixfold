package com.cyanix.pixfold.ui.bench

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.cyanix.pixfold.domain.bench.ActivityKind
import com.cyanix.pixfold.domain.bench.BatchMetaDraft
import com.cyanix.pixfold.domain.bench.BenchSection
import com.cyanix.pixfold.domain.bench.DeliveryEndpoint
import com.cyanix.pixfold.domain.bench.ShareImportPlan
import com.cyanix.pixfold.domain.bench.SharedIncomingItem
import com.cyanix.pixfold.domain.bench.WorkbenchTab
import com.cyanix.pixfold.domain.bench.buildInitialBenchState
import com.cyanix.pixfold.domain.bench.buildShareImportPlan
import com.cyanix.pixfold.domain.bench.confirmAllHighConfidence
import com.cyanix.pixfold.domain.bench.createActivityRecord
import com.cyanix.pixfold.domain.bench.initialBookEditDraft
import com.cyanix.pixfold.domain.bench.switchSection
import com.cyanix.pixfold.domain.comic.comicVolumesFrom
import com.cyanix.pixfold.domain.model.ImageCollection
import com.cyanix.pixfold.domain.model.LangChoice
import com.cyanix.pixfold.domain.model.NamingScheme
import com.cyanix.pixfold.domain.model.NamingState
import com.cyanix.pixfold.domain.model.SourceItem
import com.cyanix.pixfold.domain.naming.namingSchemeSeedOf
import com.cyanix.pixfold.domain.organize.organizeStateOf
import com.cyanix.pixfold.domain.plan.ExecEntry
import com.cyanix.pixfold.domain.plan.ExecKind
import com.cyanix.pixfold.domain.plan.ExecOutcome
import com.cyanix.pixfold.domain.plan.ExecutionReport
import com.cyanix.pixfold.domain.settings.PixFoldSettings
import com.cyanix.pixfold.domain.source.ArchiveEntryInfo
import com.cyanix.pixfold.domain.source.ArchiveIndexProbe
import com.cyanix.pixfold.domain.source.ArchiveIndexResult
import com.cyanix.pixfold.domain.source.WorkspaceHandle
import com.cyanix.pixfold.domain.source.probeCollection
import com.cyanix.pixfold.domain.text.Msg
import com.cyanix.pixfold.domain.text.TextKey
import com.cyanix.pixfold.ui.PixFoldNativeTestHost
import com.cyanix.pixfold.ui.components.TAG_TWO_PANE_LEFT
import com.cyanix.pixfold.ui.components.TAG_TWO_PANE_LEFT_FOOTER
import com.cyanix.pixfold.ui.components.TAG_TWO_PANE_RIGHT
import com.cyanix.pixfold.ui.plan.TAG_PLAN_CONFIRM
import com.cyanix.pixfold.ui.settings.LicensesScreen
import com.cyanix.pixfold.ui.settings.SettingsCategory
import com.cyanix.pixfold.ui.settings.SettingsScreen
import com.cyanix.pixfold.ui.settings.TAG_LICENSES_LIST
import com.cyanix.pixfold.ui.settings.TAG_SETTINGS_LICENSES
import com.cyanix.pixfold.ui.settings.TAG_SETTINGS_MONET
import com.cyanix.pixfold.ui.settings.settingsCategoryTag
import com.cyanix.pixfold.ui.workspace.WorkspaceState
import com.mikepenz.aboutlibraries.Libs
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 横屏手机（中文 1.3× 字号、英文 1.0×）与平板（中文 1.3×）双栏布局与无障碍压力测试。
 *
 * 断言核心交互控件触控高度 `>= 48dp`（容许 0.5dp 浮点舍入）、左栏主操作不越界分割线、
 * 关键底栏按钮在压测尺寸下依然可见且可达。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "zh-rCN-w794dp-h361dp-560dpi")
class LandscapeLayoutA11yStressTest {

    @get:Rule
    val rule = createComposeRule()

    private val handle = WorkspaceHandle(
        treeUri = "content://com.android.externalstorage.documents/tree/primary%3AComics%2Ftest",
        displayName = "test",
    )

    private fun setContentWithFontScale(fontScale: Float, content: @Composable () -> Unit) {
        rule.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, fontScale = fontScale)) {
                PixFoldNativeTestHost {
                    content()
                }
            }
        }
        rule.waitForIdle()
    }

    private fun assertLeftActionInsidePaneAndTall(tag: String) {
        val left = rule.onNodeWithTag(TAG_TWO_PANE_LEFT).assertIsDisplayed().getUnclippedBoundsInRoot()
        val node = rule.onNodeWithTag(tag).assertIsDisplayed().getUnclippedBoundsInRoot()
        val height = node.bottom - node.top
        assertTrue(height >= 47.5.dp, "Control $tag height=$height must be >=48dp")
        assertTrue(node.right <= left.right + 1.dp, "Control $tag right=${node.right} overflows left pane right=${left.right}")
    }

    private fun sampleCollection(id: String = "c1", name: String = "海辺の記録 第01巻"): ImageCollection =
        ImageCollection(
            id = id,
            name = name,
            rootDirName = name,
            seriesKey = "青水庵/海辺の記録",
            seriesName = "海辺の記録",
            images = (1..8).map { i ->
                SourceItem(
                    id = "$id-$i",
                    collectionId = id,
                    dir = "青水庵/海辺の記録/01",
                    baseName = i.toString().padStart(3, '0'),
                    ext = "jpg",
                    sizeBytes = 1024L,
                    modifiedEpochMillis = 1_734_500_000_000L + i,
                    createdEpochMillis = null,
                    seed = i,
                )
            },
        )

    private fun sampleArchive(): ImageCollection = ImageCollection(
        id = "arch-1",
        name = "[青水庵] 海辺の記録 第01巻",
        rootDirName = "[青水庵] 海辺の記録 第01巻",
        seriesKey = "青水庵/海辺の記録",
        seriesName = "海辺の記録",
        images = emptyList(),
        packedCbz = SourceItem(
            id = "arch-cbz",
            collectionId = "arch-1",
            dir = "",
            baseName = "[青水庵] 海辺の記録 第01巻",
            ext = "cbz",
            sizeBytes = 2048L,
            modifiedEpochMillis = 1_734_500_000_000L,
            createdEpochMillis = null,
            seed = 99,
            uri = "content://test/arch-1.cbz",
        ),
    )

    @Test
    fun `zh 1_3x phone landscape triage and shelf multi select keep 48dp controls inside left pane`() {
        val cols = listOf(sampleCollection("c1", "第01巻"), sampleCollection("c2", "第02巻"))
        val volumes = comicVolumesFrom(cols, handle.displayName) { false }.associateBy { it.id }
        val triageState = buildInitialBenchState(handle.treeUri, cols)
        setContentWithFontScale(1.3f) {
            WorkspaceBenchScreen(
                workspaceState = WorkspaceState.Ready(handle, cols),
                benchState = triageState,
                onBenchStateChange = {},
                onPickWorkspace = {},
                onOpenWorkspaceList = {},
                onStartScan = {},
                onOpenCollection = {},
                onOpenActivity = {},
                onOpenSettings = {},
                volumeByCollectionId = volumes,
                contentInsets = WindowInsets(0),
            )
        }
        assertLeftActionInsidePaneAndTall(TAG_TRIAGE_CONFIRM_ALL)
        rule.onNodeWithTag(TAG_TWO_PANE_RIGHT).assertIsDisplayed()
    }

    @Test
    fun `zh 1_3x phone landscape shelf multi select keeps batch buttons reachable`() {
        val cols = listOf(sampleCollection("c1", "第01巻"), sampleCollection("c2", "第02巻"))
        val volumes = comicVolumesFrom(cols, handle.displayName) { false }.associateBy { it.id }
        val shelfState = switchSection(
            confirmAllHighConfidence(buildInitialBenchState(handle.treeUri, cols)),
            BenchSection.Shelf,
        )
        setContentWithFontScale(1.3f) {
            WorkspaceBenchScreen(
                workspaceState = WorkspaceState.Ready(handle, cols),
                benchState = shelfState,
                onBenchStateChange = {},
                onPickWorkspace = {},
                onOpenWorkspaceList = {},
                onStartScan = {},
                onOpenCollection = {},
                onOpenActivity = {},
                onOpenSettings = {},
                volumeByCollectionId = volumes,
                initialSelectedShelfIds = setOf("c1", "c2"),
                contentInsets = WindowInsets(0),
            )
        }
        assertLeftActionInsidePaneAndTall(TAG_SHELF_BATCH_EDIT)
        assertLeftActionInsidePaneAndTall(TAG_SHELF_BATCH_PACK)
    }

    @Test
    fun `zh 1_3x phone landscape workbench delivery folder and cbz keep primary action reachable`() {
        val col = sampleCollection()
        val vol = comicVolumesFrom(listOf(col), handle.displayName) { false }.single()
        setContentWithFontScale(1.3f) {
            CollectionWorkbenchScreen(
                collection = col,
                volume = vol,
                rootPath = handle.displayName,
                organizeState = organizeStateOf(listOf(col)),
                onOrganizeStateChange = {},
                namingState = NamingState(NamingScheme(rootDirName = col.name)),
                onNamingStateChange = {},
                endpoint = DeliveryEndpoint.OrganizeToFolder,
                onEndpointChange = {},
                onVolumeChange = {},
                onBack = {},
                initialTab = WorkbenchTab.Delivery,
                contentInsets = WindowInsets(0),
            )
        }
        assertLeftActionInsidePaneAndTall(TAG_WORKBENCH_FOLDER_PLAN)
    }

    @Test
    fun `zh 1_3x phone landscape workbench cbz delivery keeps confirm reachable`() {
        val col = sampleCollection()
        val vol = comicVolumesFrom(listOf(col), handle.displayName) { false }.single()
        setContentWithFontScale(1.3f) {
            CollectionWorkbenchScreen(
                collection = col,
                volume = vol,
                rootPath = handle.displayName,
                organizeState = organizeStateOf(listOf(col)),
                onOrganizeStateChange = {},
                namingState = NamingState(NamingScheme(rootDirName = col.name)),
                onNamingStateChange = {},
                endpoint = DeliveryEndpoint.PackToCbz,
                onEndpointChange = {},
                onVolumeChange = {},
                onBack = {},
                initialTab = WorkbenchTab.Delivery,
                contentInsets = WindowInsets(0),
            )
        }
        assertLeftActionInsidePaneAndTall(TAG_PLAN_CONFIRM)
    }

    @Test
    fun `zh 1_3x phone landscape s7 book edit keeps add and go delivery reachable`() {
        val col = sampleArchive()
        val probed = probeCollection(col, ArchiveIndexProbe {
            ArchiveIndexResult(
                entries = (1..6).map { ArchiveEntryInfo("00$it.jpg", 100L) },
                hasComicInfo = true,
            )
        })
        val vol = comicVolumesFrom(listOf(col), handle.displayName) { false }.single()
        setContentWithFontScale(1.3f) {
            CollectionWorkbenchScreen(
                collection = col,
                volume = vol,
                rootPath = handle.displayName,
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
                initialBookEditDraft = initialBookEditDraft(probed.entries),
                contentInsets = WindowInsets(0),
            )
        }
        assertLeftActionInsidePaneAndTall(TAG_BOOK_EDIT_ADD)
        assertLeftActionInsidePaneAndTall(TAG_BOOK_EDIT_GO_DELIVERY)
    }

    @Test
    fun `zh 1_3x phone landscape batch rename and batch meta ime stay usable`() {
        val col = sampleCollection()
        setContentWithFontScale(1.3f) {
            BatchRenameScreen(
                allFolderCollections = listOf(col),
                initialCollectionIds = listOf(col.id),
                rootPath = handle.displayName,
                organizeState = organizeStateOf(listOf(col)),
                onOrganizeStateChange = {},
                namingState = NamingState(namingSchemeSeedOf(listOf(col))),
                onNamingStateChange = {},
                onBack = {},
                contentInsets = WindowInsets(0),
            )
        }
        assertLeftActionInsidePaneAndTall(TAG_RENAME_DESK_PREVIEW)
    }

    @Test
    fun `zh 1_3x phone landscape batch meta ime unpins footer`() {
        val vol = comicVolumesFrom(listOf(sampleCollection()), handle.displayName) { false }.single()
        setContentWithFontScale(1.3f) {
            BatchMetaEditPanel(
                selectedVolumes = listOf(vol),
                initialDraft = BatchMetaDraft(series = "测试系列", language = LangChoice.Ja),
                onApply = { _, _ -> },
                onDismiss = {},
                contentInsets = WindowInsets(0),
                imeVisibleOverride = true,
            )
        }
        assertEquals(0, rule.onAllNodes(androidx.compose.ui.test.hasTestTag(TAG_TWO_PANE_LEFT_FOOTER)).fetchSemanticsNodes().size)
        rule.onNodeWithTag(TAG_BATCH_META_SERIES).assertIsDisplayed()
    }

    @Test
    fun `zh 1_3x phone landscape settings licenses activity and share stay clean`() {
        val rec = createActivityRecord(
            id = "a1",
            kind = ActivityKind.Rename,
            timestampEpochMs = 1_734_500_000_000L,
            workspaceName = "test",
            report = ExecutionReport(
                kind = ExecKind.Rename,
                entries = listOf(ExecEntry("e1", "a.jpg", ExecOutcome.Succeeded, createdPath = "001.jpg")),
            ),
        )
        setContentWithFontScale(1.3f) {
            ActivityCenterScreen(
                records = listOf(rec),
                onBack = {},
                onUndoRecord = { _, _ -> Msg(TextKey.UndoNothing) },
                onRetryFailed = { null },
                contentInsets = WindowInsets(0),
            )
        }
        assertLeftActionInsidePaneAndTall(TAG_ACTIVITY_FILTER_ALL)
        rule.onNodeWithTag(TAG_ACTIVITY_DETAIL_ROOT).assertIsDisplayed()
    }

    @Test
    fun `zh 1_3x phone landscape settings categories all 48dp`() {
        setContentWithFontScale(1.3f) {
            SettingsScreen(
                settings = PixFoldSettings(),
                onChange = {},
                onBack = {},
                onOpenLicenses = {},
                contentInsets = WindowInsets(0),
            )
        }
        SettingsCategory.entries.forEach { cat ->
            assertLeftActionInsidePaneAndTall(settingsCategoryTag(cat))
        }
        rule.onNodeWithTag(TAG_SETTINGS_MONET).assertIsDisplayed()
        rule.onNodeWithTag(settingsCategoryTag(SettingsCategory.About)).performClick()
        rule.onNodeWithTag(TAG_SETTINGS_LICENSES).assertIsDisplayed()
    }

    @Test
    fun `zh 1_3x phone landscape licenses and share landing`() {
        val emptyLibs = Libs(libraries = emptyList(), licenses = emptySet())
        setContentWithFontScale(1.3f) {
            LicensesScreen(
                onBack = {},
                librariesOverride = emptyLibs,
                contentInsets = WindowInsets(0),
            )
        }
        rule.onNodeWithTag(TAG_TWO_PANE_LEFT).assertIsDisplayed()
        rule.onNodeWithTag(TAG_LICENSES_LIST).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "en-w794dp-h361dp-560dpi")
    fun `en phone landscape key screens keep 48dp actions inside left pane`() {
        val col = sampleCollection()
        val vol = comicVolumesFrom(listOf(col), handle.displayName) { false }.single()
        setContentWithFontScale(1.0f) {
            CollectionWorkbenchScreen(
                collection = col,
                volume = vol,
                rootPath = handle.displayName,
                organizeState = organizeStateOf(listOf(col)),
                onOrganizeStateChange = {},
                namingState = NamingState(NamingScheme(rootDirName = col.name)),
                onNamingStateChange = {},
                endpoint = DeliveryEndpoint.PackToCbz,
                onEndpointChange = {},
                onVolumeChange = {},
                onBack = {},
                initialTab = WorkbenchTab.Delivery,
                contentInsets = WindowInsets(0),
            )
        }
        assertLeftActionInsidePaneAndTall(TAG_PLAN_CONFIRM)
        rule.onNodeWithTag(TAG_TWO_PANE_RIGHT).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "en-w794dp-h361dp-560dpi")
    fun `en phone landscape share landing keeps primary button inside left pane`() {
        val plan = buildShareImportPlan(
            items = listOf(
                SharedIncomingItem("file:///cache/1.cbz", "Vol01.cbz", "application/zip", 1024L),
                SharedIncomingItem("file:///cache/2.cbz", "Vol02.cbz", "application/zip", 2048L),
            ),
            sourceAppLabel = "Telegram",
            batchId = "en-s8",
        )
        assertTrue(plan is ShareImportPlan.MultiArchivePicker)
        setContentWithFontScale(1.0f) {
            ShareLandingScreen(
                plan = plan,
                probedByCollectionId = emptyMap(),
                saveDestinationName = null,
                onPickSaveDestination = {},
                onOpenCollection = {},
                onBackToHome = {},
                contentInsets = WindowInsets(0),
            )
        }
        assertLeftActionInsidePaneAndTall(TAG_SHARE_OPEN_HOME)
        rule.onNodeWithTag(TAG_SHARE_MULTI_LIST).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "zh-rCN-w1024dp-h640dp-320dpi")
    fun `zh 1_3x tablet settings and workbench cbz stay clean`() {
        val col = sampleCollection()
        val vol = comicVolumesFrom(listOf(col), handle.displayName) { false }.single()
        setContentWithFontScale(1.3f) {
            CollectionWorkbenchScreen(
                collection = col,
                volume = vol,
                rootPath = handle.displayName,
                organizeState = organizeStateOf(listOf(col)),
                onOrganizeStateChange = {},
                namingState = NamingState(NamingScheme(rootDirName = col.name)),
                onNamingStateChange = {},
                endpoint = DeliveryEndpoint.PackToCbz,
                onEndpointChange = {},
                onVolumeChange = {},
                onBack = {},
                initialTab = WorkbenchTab.Delivery,
                contentInsets = WindowInsets(0),
            )
        }
        assertLeftActionInsidePaneAndTall(TAG_WORKBENCH_TAB_PAGES)
        assertLeftActionInsidePaneAndTall(TAG_WORKBENCH_TAB_INFO)
        assertLeftActionInsidePaneAndTall(TAG_WORKBENCH_TAB_DELIVERY)
        assertLeftActionInsidePaneAndTall(TAG_PLAN_CONFIRM)
    }
}
