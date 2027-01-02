package com.cyanix.pixfold.ui.bench

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.cyanix.pixfold.ActivityCompletionSnackbar
import com.cyanix.pixfold.domain.bench.ActivityKind
import com.cyanix.pixfold.domain.bench.ActivityRecord
import com.cyanix.pixfold.domain.bench.BookEditDraft
import com.cyanix.pixfold.domain.bench.BookPageEntry
import com.cyanix.pixfold.domain.bench.DeliveryEndpoint
import com.cyanix.pixfold.domain.bench.PageBadgeKind
import com.cyanix.pixfold.domain.bench.WorkbenchTab
import com.cyanix.pixfold.domain.comic.comicVolumesFrom
import com.cyanix.pixfold.domain.model.ImageCollection
import com.cyanix.pixfold.domain.model.NameComponent
import com.cyanix.pixfold.domain.model.NameComponentKind
import com.cyanix.pixfold.domain.model.NamingScheme
import com.cyanix.pixfold.domain.model.NamingState
import com.cyanix.pixfold.domain.model.SourceItem
import com.cyanix.pixfold.domain.naming.namingSchemeSeedOf
import com.cyanix.pixfold.domain.organize.organizeStateOf
import com.cyanix.pixfold.domain.plan.ConfirmFlowState
import com.cyanix.pixfold.domain.plan.ExecEntry
import com.cyanix.pixfold.domain.plan.ExecKind
import com.cyanix.pixfold.domain.plan.ExecOutcome
import com.cyanix.pixfold.domain.plan.ExecutionReport
import com.cyanix.pixfold.domain.settings.AccentChoice
import com.cyanix.pixfold.domain.settings.PixFoldSettings
import com.cyanix.pixfold.domain.settings.ThemeMode
import com.cyanix.pixfold.domain.text.TextKey
import com.cyanix.pixfold.domain.text.msg
import com.cyanix.pixfold.ui.LivePreviewConfig
import com.cyanix.pixfold.ui.PixFoldNativeTestHost
import com.cyanix.pixfold.ui.PixFoldUiTestDefaults
import com.cyanix.pixfold.ui.components.BottomBarInsetRegistry
import com.cyanix.pixfold.ui.components.LocalBottomBarInsetRegistry
import com.cyanix.pixfold.ui.organize.RenamePlanPage
import com.cyanix.pixfold.ui.plan.ExecutionReportPage
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assume
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * r13 收尾打磨（`#r7-1` 动态底栏避让 Snackbar / `#r7-3` S7 改书筛选文案与空态）
 * 离线预览出图套件（受 `-Dpixfold.preview.outDir` 门控，不污染既有黄金图）。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = PixFoldUiTestDefaults.QUALIFIER_ZH_PHONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class R13PolishRenderTest {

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
            "R13 polish previews render only when ${LivePreviewConfig.PROP_OUT_DIR} is set",
            !System.getProperty(LivePreviewConfig.PROP_OUT_DIR).isNullOrBlank(),
        )
    }

    @Test
    fun render_r13_r7_1_snackbar() {
        val report = ExecutionReport(
            kind = ExecKind.Rename,
            entries = listOf(
                ExecEntry(
                    id = "r1",
                    label = "page_001.jpg → Vol01_001.jpg",
                    outcome = ExecOutcome.Succeeded,
                    createdPath = "test/Vol01_001.jpg",
                    originalPath = "test/page_001.jpg",
                ),
                ExecEntry(
                    id = "r2",
                    label = "page_002.jpg → Vol01_002.jpg",
                    outcome = ExecOutcome.Succeeded,
                    createdPath = "test/Vol01_002.jpg",
                    originalPath = "test/page_002.jpg",
                ),
            ),
        )
        val record = ActivityRecord(
            id = "act:r13-1",
            kind = ActivityKind.Rename,
            timestampEpochMs = 1_798_385_000_000L,
            workspaceName = "test",
            report = report,
        )
        captureBothThemes("r13_r7_1_snackbar") {
            val context = LocalContext.current
            val registry = remember { BottomBarInsetRegistry() }
            val scope = remember { CoroutineScope(Dispatchers.Main.immediate) }
            CompositionLocalProvider(LocalBottomBarInsetRegistry provides registry) {
                Box(modifier = Modifier.fillMaxSize()) {
                    ExecutionReportPage(
                        report = report,
                        undoMessage = msg(TextKey.UndoNothing),
                        onUndoScope = {},
                        onDone = {},
                        modifier = Modifier.fillMaxSize(),
                    )
                    ActivityCompletionSnackbar(
                        snackRec = record,
                        context = context,
                        packTreeUri = null,
                        appScope = scope,
                        onDismiss = {},
                        onOpenActivityDetail = {},
                        onMarkUndone = { _, _ -> },
                        onRefreshAfterMutation = {},
                    )
                }
            }
        }
    }

    @Test
    fun render_r13_r7_1_snackbar_twoline() {
        val report = ExecutionReport(
            kind = ExecKind.Rename,
            entries = listOf(
                ExecEntry(
                    id = "r1",
                    label = "page_001.jpg → Vol01_001.jpg",
                    outcome = ExecOutcome.Succeeded,
                    createdPath = "test/Vol01_001.jpg",
                    originalPath = "test/page_001.jpg",
                ),
                ExecEntry(
                    id = "r2",
                    label = "page_002.jpg → Vol01_002.jpg",
                    outcome = ExecOutcome.Succeeded,
                    createdPath = "test/Vol01_002.jpg",
                    originalPath = "test/page_002.jpg",
                ),
                ExecEntry(
                    id = "r3",
                    label = "page_003.jpg",
                    outcome = ExecOutcome.Failed,
                    reason = msg(TextKey.RenameFailIo),
                ),
            ),
        )
        val record = ActivityRecord(
            id = "act:r13-1-twoline",
            kind = ActivityKind.Rename,
            timestampEpochMs = 1_798_385_000_000L,
            workspaceName = "test",
            report = report,
        )
        captureBothThemes("r13_r7_1_snackbar_twoline") {
            val context = LocalContext.current
            val registry = remember { BottomBarInsetRegistry() }
            val scope = remember { CoroutineScope(Dispatchers.Main.immediate) }
            CompositionLocalProvider(LocalBottomBarInsetRegistry provides registry) {
                Box(modifier = Modifier.fillMaxSize()) {
                    ExecutionReportPage(
                        report = report,
                        undoMessage = msg(TextKey.UndoNothing),
                        onUndoScope = {},
                        onDone = {},
                        modifier = Modifier.fillMaxSize(),
                    )
                    ActivityCompletionSnackbar(
                        snackRec = record,
                        context = context,
                        packTreeUri = null,
                        appScope = scope,
                        onDismiss = {},
                        onOpenActivityDetail = {},
                        onMarkUndone = { _, _ -> },
                        onRefreshAfterMutation = {},
                    )
                }
            }
        }
    }

    @Test
    fun render_r13_r7_3_deleted_only() {
        val draft = deletedOnlyDraft()
        captureBothThemes("r13_r7_3_deleted_only") {
            BookEditPagesPanel(
                draft = draft,
                selectedIds = emptySet(),
                onSelectedIdsChange = {},
                onRequestAdd = {},
                onRequestReplace = {},
                onDeleteSelected = {},
                onResetEdits = {},
                onExitEdit = {},
                onGoToDelivery = {},
                changedOnlyOverride = true,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }

    @Test
    @Config(sdk = [36], qualifiers = "zh-rCN-w794dp-h361dp-560dpi")
    fun render_r13_r7_3_compact_landscape() {
        val draft = deletedOnlyDraft()
        captureBothThemes("r13_r7_3_compact_landscape") {
            Row(modifier = Modifier.fillMaxSize()) {
                Column(
                    modifier = Modifier
                        .width(270.dp)
                        .fillMaxHeight()
                        .padding(12.dp),
                ) {
                    BookEditControlsSection(
                        draft = draft,
                        selectedIds = emptySet(),
                        changedOnly = true,
                        onChangedOnlyChange = {},
                        onRequestAdd = {},
                        onRequestReplace = {},
                        onDeleteSelected = {},
                        onResetEdits = {},
                        onExitEdit = {},
                        compactStack = true,
                    )
                }
                VerticalDivider()
                BookEditPagesPanel(
                    draft = draft,
                    selectedIds = emptySet(),
                    onSelectedIdsChange = {},
                    onRequestAdd = {},
                    onRequestReplace = {},
                    onDeleteSelected = {},
                    onResetEdits = {},
                    onExitEdit = {},
                    onGoToDelivery = {},
                    showInlineControls = false,
                    showFooter = false,
                    changedOnlyOverride = true,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                )
            }
        }
    }

    @Test
    fun render_r13_r13_2_unchanged_plan() {
        val items = (0..2).map { idx ->
            SourceItem(
                id = "u-$idx",
                collectionId = "r13-unchanged",
                dir = "Book_01",
                baseName = idx.toString().padStart(3, '0'),
                ext = "jpg",
                sizeBytes = 2048L,
                modifiedEpochMillis = 1_734_600_000_000L + idx,
                createdEpochMillis = null,
                seed = idx,
            )
        }
        val collection = ImageCollection("r13-unchanged", "原名集", "原名集", items)
        val naming = NamingState(
            NamingScheme(
                rootDirName = "原名集",
                components = listOf(NameComponent(NameComponentKind.OrigName)),
            ),
        )
        captureBothThemes("r13_r13_2_unchanged_plan") {
            RenamePlanPage(
                collections = listOf(collection),
                orders = emptyMap(),
                namingState = naming,
                cleanEmptyDirs = false,
                onCleanEmptyDirsChange = {},
                flow = ConfirmFlowState(),
                onStartConfirm = {},
                onConfirmStep = {},
                onCancelConfirm = {},
                onExecute = {},
                contentInsets = WindowInsets(0, 0, 0, 0),
                onBack = {},
            )
        }
    }

    @Test
    @Config(sdk = [36], qualifiers = "zh-rCN-w794dp-h361dp-560dpi")
    fun render_r13_s7_controls_landscape_full() {
        val (col, draft) = sampleEditedBook()
        val volume = comicVolumesFrom(listOf(col), "test", { false }).single()
        captureBothThemes(
            baseName = "r13_s7_controls_landscape_full",
            setup = {
                rule.onNodeWithTag(bookEditPageTag("p-1")).performClick()
                rule.onNodeWithTag(bookEditPageTag("p-2")).performClick()
                rule.waitForIdle()
            },
        ) {
            CollectionWorkbenchScreen(
                collection = col,
                volume = volume,
                rootPath = "test",
                organizeState = organizeStateOf(listOf(col)),
                onOrganizeStateChange = {},
                namingState = NamingState(namingSchemeSeedOf(listOf(col))),
                onNamingStateChange = {},
                endpoint = DeliveryEndpoint.PackToCbz,
                onEndpointChange = {},
                onVolumeChange = {},
                onBack = {},
                initialTab = WorkbenchTab.Pages,
                initialBookEditMode = true,
                initialBookEditDraft = draft,
                contentInsets = WindowInsets(left = 40.dp, top = 40.dp),
            )
        }
    }

    @Test
    fun render_r13_s7_controls_portrait_selected() {
        val (_, draft) = sampleEditedBook()
        captureBothThemes("r13_s7_controls_portrait_selected") {
            BookEditPagesPanel(
                draft = draft,
                selectedIds = setOf("p-1", "p-2"),
                onSelectedIdsChange = {},
                onRequestAdd = {},
                onRequestReplace = {},
                onDeleteSelected = {},
                onResetEdits = {},
                onExitEdit = {},
                onGoToDelivery = {},
                changedOnlyOverride = false,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }

    private fun sampleEditedBook(): Pair<ImageCollection, BookEditDraft> {
        val basePages = (1..6).map { idx ->
            SourceItem(
                id = "p-$idx",
                collectionId = "r13-s7-col",
                dir = "Vol_01",
                baseName = "page_${idx.toString().padStart(3, '0')}",
                ext = "jpg",
                sizeBytes = 2048L,
                modifiedEpochMillis = 1_734_600_000_000L + idx,
                createdEpochMillis = null,
                seed = idx,
            )
        }
        val addedPage = SourceItem(
            id = "p-add-7",
            collectionId = "r13-s7-col",
            dir = "Vol_01",
            baseName = "page_007_new",
            ext = "jpg",
            sizeBytes = 4096L,
            modifiedEpochMillis = 1_734_600_000_100L,
            createdEpochMillis = null,
            seed = 77,
        )
        val working = listOf(
            BookPageEntry(item = basePages[0], badge = PageBadgeKind.None),
            BookPageEntry(item = basePages[1], badge = PageBadgeKind.Replaced, replacedOriginal = basePages[1]),
            BookPageEntry(item = basePages[2], badge = PageBadgeKind.None),
            BookPageEntry(item = basePages[3], badge = PageBadgeKind.None),
            BookPageEntry(item = basePages[4], badge = PageBadgeKind.None),
            BookPageEntry(item = addedPage, badge = PageBadgeKind.Added),
        )
        val col = ImageCollection("r13-s7-col", "第01卷", "Vol_01", basePages)
        val draft = BookEditDraft(basePages = basePages, workingPages = working, deletedCount = 1)
        return col to draft
    }

    private fun deletedOnlyDraft(): BookEditDraft {
        val allPages = (1..4).map { idx ->
            SourceItem(
                id = "p-$idx",
                collectionId = "r13-col",
                dir = "Book_01",
                baseName = "page_${idx.toString().padStart(3, '0')}",
                ext = "jpg",
                sizeBytes = 2048L,
                modifiedEpochMillis = 1_734_600_000_000L + idx,
                createdEpochMillis = null,
                seed = idx,
            )
        }
        return BookEditDraft(
            basePages = allPages,
            workingPages = allPages.take(2).map { BookPageEntry(item = it) },
            deletedCount = 2,
        )
    }

    private fun captureBothThemes(
        baseName: String,
        setup: () -> Unit = {},
        content: @Composable (PixFoldSettings) -> Unit,
    ) {
        var settings by mutableStateOf(pureBlackSettings)
        rule.setContent {
            PixFoldNativeTestHost(settings = settings) {
                content(settings)
            }
        }
        rule.waitForIdle()
        setup()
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
