package com.cyanix.pixfold.ui.bench

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import com.cyanix.pixfold.R
import com.cyanix.pixfold.domain.bench.BenchSection
import com.cyanix.pixfold.domain.bench.CandidateDisposition
import com.cyanix.pixfold.domain.bench.DeliveryEndpoint
import com.cyanix.pixfold.domain.bench.WorkbenchTab
import com.cyanix.pixfold.domain.bench.buildInitialBenchState
import com.cyanix.pixfold.domain.bench.initialBookEditDraft
import com.cyanix.pixfold.domain.bench.switchSection
import com.cyanix.pixfold.domain.comic.comicVolumesFrom
import com.cyanix.pixfold.domain.model.ImageCollection
import com.cyanix.pixfold.domain.model.NameProposal
import com.cyanix.pixfold.domain.model.NamingScheme
import com.cyanix.pixfold.domain.model.NamingState
import com.cyanix.pixfold.domain.model.SourceItem
import com.cyanix.pixfold.domain.organize.organizeStateOf
import com.cyanix.pixfold.domain.settings.PixFoldSettings
import com.cyanix.pixfold.domain.settings.ThemeMode
import com.cyanix.pixfold.domain.source.WorkspaceHandle
import com.cyanix.pixfold.TestText
import com.cyanix.pixfold.ui.PixFoldNativeTestHost
import com.cyanix.pixfold.ui.PixFoldUiTestDefaults
import com.cyanix.pixfold.ui.components.DraggableThumbCard
import com.cyanix.pixfold.ui.components.pinTag
import com.cyanix.pixfold.ui.organize.ProposalRow
import com.cyanix.pixfold.ui.organize.proposalResetTag
import com.cyanix.pixfold.ui.workspace.WorkspaceState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 2026-12-25 真机复核 r1/r2 发现项回归守卫：
 * - S7 改书底栏在 1599 页四位计数下按钮严格单行且统计文案完整无截断；
 * - 书架 `1.3×` 大字号下系列头保留独立卷数节点，2 行卡片标题零双省略；
 * - 工作区 `Idle` 态仅保留顶部 1 处「切换工作区」入口；
 * - 4 列网格卡片右上 `PinToggle` 保持 48dp×48dp 触控热区。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = PixFoldUiTestDefaults.QUALIFIER_ZH_PHONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class UiPolishRoundRegressionTest {

    @get:Rule
    val rule = createComposeRule()

    private val lightSettings = PixFoldSettings(themeMode = ThemeMode.Light, pureBlack = false)

    @Test
    fun `s7 bottom bar stays single line and shows full counts for 1599 pages`() {
        val pages = (1..1599).map { idx ->
            SourceItem(
                id = "p-$idx",
                collectionId = "cbz-1599",
                dir = "vol",
                baseName = idx.toString().padStart(4, '0'),
                ext = "jpg",
                sizeBytes = 1024L,
                modifiedEpochMillis = 1_734_600_000_000L + idx,
                createdEpochMillis = null,
                seed = idx,
            )
        }
        val draft = initialBookEditDraft(pages)
        val expectedSummary = TestText.of(R.string.book_edit_summary_line, 1599, 0, 0, 0)

        rule.setContent {
            PixFoldNativeTestHost(settings = lightSettings) {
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
                )
            }
        }
        rule.waitForIdle()

        val btnBounds = rule.onNodeWithTag(TAG_BOOK_EDIT_GO_DELIVERY).getUnclippedBoundsInRoot()
        assertTrue(
            btnBounds.height < 64.dp,
            "S7 底栏「去交付重打包」按钮不应被挤成两行，实际高度=${btnBounds.height}",
        )
        val summaryNode = rule.onNodeWithText(expectedSummary)
        summaryNode.assertIsDisplayed()
        val layouts = mutableListOf<TextLayoutResult>()
        summaryNode.fetchSemanticsNode().config.forEach { (key, value) ->
            if (key.name == "GetTextLayoutResult") {
                @Suppress("UNCHECKED_CAST")
                val action = value as androidx.compose.ui.semantics.AccessibilityAction<(MutableList<TextLayoutResult>) -> Boolean>
                val _ = action.action?.invoke(layouts)
            }
        }
        assertTrue(layouts.isNotEmpty(), "应能拿到 S7 统计文本的排版结果")
        assertFalse(
            layouts.first().hasVisualOverflow,
            "S7 1599 页统计文案不应被视觉截断（lineCount=${layouts.first().lineCount}）",
        )
    }

    @Test
    fun `shelf header keeps volume count at 1_3x and card title has no double ellipsis`() {
        val longTitle = "[A極振り (Sian)] ようこそシャイニーソープ283 (アイドルマスター シャイニーカラーズ) [中国翻訳] [DL版]"
        val col1 = ImageCollection(
            id = "c1",
            name = longTitle,
            rootDirName = longTitle,
            seriesKey = "[青水庵] 子産み島～超長タイトルシリーズテスト～",
            seriesName = "[青水庵] 子産み島～超長タイトルシリーズテスト～",
            images = listOf(
                SourceItem("i1", "c1", "d", "001", "jpg", 10, 0, null, 1),
            ),
        )
        val col2 = col1.copy(
            id = "c2",
            images = listOf(SourceItem("i2", "c2", "d", "002", "jpg", 10, 0, null, 2)),
        )
        val collections = listOf(col1, col2)
        val handle = WorkspaceHandle("content://tree/test", "test")
        val confirmed = buildInitialBenchState(handle.treeUri, collections).let { state ->
            switchSection(
                state.copy(candidates = state.candidates.map { it.copy(disposition = CandidateDisposition.Confirmed) }),
                BenchSection.Shelf,
            )
        }

        rule.setContent {
            PixFoldNativeTestHost(settings = lightSettings, fontScale = 1.3f) {
                WorkspaceBenchScreen(
                    workspaceState = WorkspaceState.Ready(handle, collections),
                    benchState = confirmed,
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
        rule.waitForIdle()

        // 卷数必须作为独立 Text 节点保留在系列头右侧，不得被并入系列名后一起省略
        val volSuffix = " · " + TestText.plural(R.plurals.shelf_volume_count, 2, 2)
        val volNode = rule.onNodeWithText(volSuffix)
        volNode.assertIsDisplayed()
        assertTrue(
            volNode.getUnclippedBoundsInRoot().right <= 361.dp,
            "1.3x 下系列头卷数必须完整落在 361dp 视口内",
        )

        // 2 行卡片标题必须无双省略（无连续 `……` 且 `…` 至多出现 1 次）
        val cardNode = rule.onNodeWithTag(shelfCardTag("c1"))
        val cardTexts = mutableListOf<String>()
        fun collect(node: androidx.compose.ui.semantics.SemanticsNode) {
            node.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text)
                ?.forEach { cardTexts.add(it.text) }
            node.children.forEach(::collect)
        }
        collect(cardNode.fetchSemanticsNode())
        val renderedTitle = cardTexts.firstOrNull { it.startsWith("[A極振り") }
        assertTrue(renderedTitle != null, "应渲染长标题卡片文本，实际=$cardTexts")
        assertFalse(renderedTitle.contains("……"), "卡片标题不应出现连续双省略：$renderedTitle")
        assertTrue(renderedTitle.count { it == '…' } <= 1, "卡片标题最多 1 个省略号：$renderedTitle")
    }

    @Test
    fun `idle workspace keeps single switch workspace entry`() {
        val handle = WorkspaceHandle("content://tree/test", "test")
        val state = buildInitialBenchState(handle.treeUri, emptyList())
        rule.setContent {
            PixFoldNativeTestHost(settings = lightSettings) {
                WorkspaceBenchScreen(
                    workspaceState = WorkspaceState.Idle(handle),
                    benchState = state,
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
        rule.waitForIdle()

        rule.onNodeWithTag(TAG_BENCH_SWITCH_WORKSPACE).assertIsDisplayed()
        val switchLabel = TestText.of(R.string.bench_switch_workspace)
        val count = rule.onAllNodesWithText(switchLabel).fetchSemanticsNodes().size
        assertEquals(1, count, "Idle 态「切换工作区」入口应唯一，实际=$count")
    }

    @Test
    fun `grid card pin toggle preserves 48dp touch target`() {
        val item = SourceItem("g1", "c1", "d", "000", "jpg", 10, 0, null, 1)
        rule.setContent {
            PixFoldNativeTestHost(settings = lightSettings) {
                Box(modifier = Modifier.width(86.dp)) {
                    DraggableThumbCard(
                        item = item,
                        isPinned = false,
                        isDragging = false,
                        pageIndex = 1,
                        onClick = {},
                        onPin = {},
                    )
                }
            }
        }
        rule.waitForIdle()

        val pinBounds = rule.onNodeWithTag(pinTag(item.id)).getUnclippedBoundsInRoot()
        assertTrue(pinBounds.width >= 48.dp, "网格图钉热区宽应 ≥48dp，实际=${pinBounds.width}")
        assertTrue(pinBounds.height >= 48.dp, "网格图钉热区高应 ≥48dp，实际=${pinBounds.height}")
    }

    @Test
    fun `s7 bottom bar gives leading full width at 1_3x for 1599 pages`() {
        val pages = (1..1599).map { idx ->
            SourceItem(
                id = "p-$idx",
                collectionId = "cbz-1599",
                dir = "vol",
                baseName = idx.toString().padStart(4, '0'),
                ext = "jpg",
                sizeBytes = 1024L,
                modifiedEpochMillis = 1_734_600_000_000L + idx,
                createdEpochMillis = null,
                seed = idx,
            )
        }
        val draft = initialBookEditDraft(pages)
        val expectedSummary = TestText.of(R.string.book_edit_summary_line, 1599, 0, 0, 0)

        rule.setContent {
            PixFoldNativeTestHost(settings = lightSettings, fontScale = 1.3f) {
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
                )
            }
        }
        rule.waitForIdle()

        val summaryNode = rule.onNodeWithText(expectedSummary)
        summaryNode.assertIsDisplayed()
        val summaryWidth = summaryNode.getUnclippedBoundsInRoot().width
        assertTrue(
            summaryWidth > 180.dp,
            "S7 底栏左侧统计应占满按钮前剩余宽度（>180dp，防止回退成 50/50 竞态），实际=$summaryWidth",
        )
        val layouts = mutableListOf<TextLayoutResult>()
        summaryNode.fetchSemanticsNode().config.forEach { (key, value) ->
            if (key.name == "GetTextLayoutResult") {
                @Suppress("UNCHECKED_CAST")
                val action = value as androidx.compose.ui.semantics.AccessibilityAction<(MutableList<TextLayoutResult>) -> Boolean>
                val _ = action.action?.invoke(layouts)
            }
        }
        assertTrue(layouts.isNotEmpty(), "应能拿到 S7 1.3x 统计文本排版结果")
        assertFalse(
            layouts.first().hasVisualOverflow,
            "S7 1.3x 1599 页统计文案不应被视觉截断（lineCount=${layouts.first().lineCount}）",
        )
    }

    @Test
    fun `grid card keeps short numbered filename readable at 1_3x without ellipsis`() {
        val itemA = SourceItem("n1", "c1", "d", "0033", "jpg", 10, 0, null, 1)
        val itemB = SourceItem("n2", "c1", "d", "1599", "jpg", 10, 0, null, 2)
        rule.setContent {
            PixFoldNativeTestHost(settings = lightSettings, fontScale = 1.3f) {
                Column {
                    Box(modifier = Modifier.width(78.dp)) {
                        DraggableThumbCard(
                            item = itemA,
                            isPinned = false,
                            isDragging = false,
                            pageIndex = 33,
                            onClick = {},
                            onPin = {},
                        )
                    }
                    Box(modifier = Modifier.width(78.dp)) {
                        DraggableThumbCard(
                            item = itemB,
                            isPinned = false,
                            isDragging = false,
                            pageIndex = 1599,
                            onClick = {},
                            onPin = {},
                        )
                    }
                }
            }
        }
        rule.waitForIdle()

        listOf(itemA.fileName, itemB.fileName).forEach { name ->
            val layouts = mutableListOf<TextLayoutResult>()
            rule.onNodeWithText(name, useUnmergedTree = true).fetchSemanticsNode().config.forEach { (key, value) ->
                if (key.name == "GetTextLayoutResult") {
                    @Suppress("UNCHECKED_CAST")
                    val action = value as androidx.compose.ui.semantics.AccessibilityAction<(MutableList<TextLayoutResult>) -> Boolean>
                    val _ = action.action?.invoke(layouts)
                }
            }
            assertTrue(layouts.isNotEmpty(), "应能拿到 $name 的排版结果")
            assertEquals(
                TextOverflow.MiddleEllipsis,
                layouts.first().layoutInput.overflow,
                "$name 仍应保留 TextOverflow.MiddleEllipsis",
            )
            assertFalse(
                layouts.first().isLineEllipsized(0),
                "1.3x 78dp 网格下短序号文件名 $name 不应触发省略（避免吞掉页码尾号）",
            )
        }
    }

    @Test
    fun `workbench preserves delivery tab across saved instance state restoration`() {
        val collection = ImageCollection(
            id = "wb-rot",
            name = "Test Book",
            rootDirName = "Test Book",
            seriesKey = "",
            seriesName = "",
            images = listOf(SourceItem("w1", "wb-rot", "d", "001", "jpg", 10, 0, null, 1)),
        )
        val volume = comicVolumesFrom(
            collections = listOf(collection),
            rootDisplayName = "test",
            outputExists = { false },
        ).single()
        val tester = StateRestorationTester(rule)

        tester.setContent {
            PixFoldNativeTestHost(settings = lightSettings) {
                CollectionWorkbenchScreen(
                    collection = collection,
                    volume = volume,
                    rootPath = "test",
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
        }
        rule.waitForIdle()

        rule.onNodeWithTag(TAG_WORKBENCH_TAB_DELIVERY).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_WORKBENCH_ENDPOINT_FOLDER).assertIsDisplayed()

        tester.emulateSavedInstanceStateRestore()
        rule.waitForIdle()

        rule.onNodeWithTag(TAG_WORKBENCH_ENDPOINT_FOLDER).assertIsDisplayed()
    }

    @Test
    fun `proposal reset button uses filename instead of saf uri in contentDescription`() {
        val safId = "content://com.android.externalstorage.documents/tree/primary%3Atest/document/primary%3Atest%2F000.jpg"
        val item = SourceItem(safId, "c1", "vol", "000", "jpg", 10, 0, null, 1)
        val proposal = NameProposal(
            image = item,
            proposedName = "vol_001.jpg",
            overrideName = "custom_001.jpg",
        )

        rule.setContent {
            PixFoldNativeTestHost(settings = lightSettings) {
                ProposalRow(
                    proposal = proposal,
                    overrideText = "custom_001.jpg",
                    onOverride = { _, _ -> },
                    onResetOverride = {},
                    compact = true,
                    expandedForEdit = true,
                )
            }
        }
        rule.waitForIdle()

        val cd = rule.onNodeWithTag(proposalResetTag(safId))
            .fetchSemanticsNode()
            .config
            .getOrNull(SemanticsProperties.ContentDescription)
            ?.joinToString()
            .orEmpty()
        assertTrue(cd.contains("000.jpg"), "重置按钮无障碍描述应包含展示文件名 000.jpg，实际=$cd")
        assertFalse(cd.contains("content://"), "重置按钮无障碍描述不得泄露原始 SAF URI，实际=$cd")
    }
}
