package com.cyanix.pixfold.ui.bench

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import com.cyanix.pixfold.R
import com.cyanix.pixfold.TestText
import com.cyanix.pixfold.domain.bench.ShelfFilterState
import com.cyanix.pixfold.domain.settings.AccentChoice
import com.cyanix.pixfold.domain.settings.PixFoldSettings
import com.cyanix.pixfold.domain.settings.ThemeMode
import com.cyanix.pixfold.ui.PixFoldNativeTestHost
import com.cyanix.pixfold.ui.assertAccessibleTargets
import com.cyanix.pixfold.ui.assertAllNodesFitViewport
import com.cyanix.pixfold.ui.workspace.WorkspaceState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "zh-rCN-w794dp-h361dp-560dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ShelfSearchFilterLandscapeUiTest {

    @get:Rule
    val rule = createComposeRule()

    private val pureBlackSettings = PixFoldSettings(
        themeMode = ThemeMode.Dark,
        accent = AccentChoice.Default,
        pureBlack = true,
    )

    @Test
    fun `landscape two-pane expanded filter satisfies 1_3x viewport and 48dp touch targets`() {
        val sample = buildR15SampleShelf()
        rule.setContent {
            PixFoldNativeTestHost(settings = pureBlackSettings, fontScale = 1.3f) {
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
                    initialShelfFilter = ShelfFilterState(requiredTags = setOf("全彩", "单行本")),
                    initialShelfFilterExpanded = true,
                    contentInsets = WindowInsets(0, 0, 0, 0),
                )
            }
        }
        rule.waitForIdle()
        assertAllNodesFitViewport(rule, maxWidthDp = 794.dp)
        assertAccessibleTargets(rule)
    }

    @Test
    fun `landscape 56dp cutout keeps PixFold title untruncated with single search control`() {
        val sample = buildR15SampleShelf()
        val idleCd = TestText.of(R.string.shelf_search_cd)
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
                    initialShelfFilterExpanded = false,
                    contentInsets = WindowInsets(left = 56.dp),
                )
            }
        }
        rule.waitForIdle()

        val layouts = mutableListOf<TextLayoutResult>()
        val _ = rule.onNodeWithText("PixFold", useUnmergedTree = true)
            .fetchSemanticsNode()
            .config[SemanticsActions.GetTextLayoutResult]
            .action
            ?.invoke(layouts)
        val titleLayout = layouts.firstOrNull()
        assertTrue(titleLayout != null, "应能读取左栏顶栏 PixFold 的 TextLayoutResult")
        assertEquals(1, titleLayout.lineCount, "56dp 挖孔下 PixFold 应保持单行")
        assertFalse(titleLayout.hasVisualOverflow, "56dp 挖孔下 PixFold 不得被截断为省略号")
        assertFalse(titleLayout.didOverflowWidth, "56dp 挖孔下 PixFold 宽度不得溢出")

        rule.onNodeWithTag(TAG_BENCH_ACTIVITY).assertExists()
        rule.onNodeWithTag(TAG_BENCH_SETTINGS).assertExists()
        rule.onAllNodesWithTag(TAG_BENCH_SEARCH).assertCountEquals(1)
        rule.onNodeWithTag(TAG_SHELF_FILTER_QUERY).assertDoesNotExist()
        rule.onNodeWithTag(TAG_SHELF_FILTER_PANEL).assertDoesNotExist()

        rule.onNodeWithTag(TAG_BENCH_SEARCH).performClick()
        rule.waitForIdle()

        rule.onNodeWithTag(TAG_SHELF_FILTER_PANEL).assertIsDisplayed()
        rule.onAllNodesWithTag(TAG_SHELF_FILTER_QUERY).assertCountEquals(1)
        rule.onNodeWithTag(TAG_SHELF_FILTER_CLEAR).assertIsNotEnabled()
        assertEquals(
            listOf(idleCd),
            rule.onNodeWithTag(TAG_BENCH_SEARCH).fetchSemanticsNode().config[SemanticsProperties.ContentDescription],
            "横屏展开但无激活条件时收起按钮不得误播报已启用筛选",
        )
    }

    @Test
    fun `landscape expanded filter pane updates match count, clears via TextButton, and collapses to rail summary`() {
        val sample = buildR15SampleShelf()
        val activeCd = TestText.of(R.string.shelf_search_active_cd)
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
                    initialShelfFilterExpanded = true,
                    contentInsets = WindowInsets(left = 56.dp),
                )
            }
        }
        rule.waitForIdle()

        rule.onNodeWithTag(shelfTagFilterTag("全彩")).performClick()
        rule.onNodeWithTag(shelfTagFilterTag("单行本")).performClick()
        rule.waitForIdle()

        rule.onNodeWithText(TestText.of(R.string.shelf_filter_match_count, 3, 6)).assertExists()
        rule.onNodeWithTag(TAG_SHELF_FILTER_CLEAR).assertIsEnabled()
        assertEquals(
            listOf(activeCd),
            rule.onNodeWithTag(TAG_BENCH_SEARCH).fetchSemanticsNode().config[SemanticsProperties.ContentDescription],
        )

        // 收起后回到左栏筛选摘要按钮 + 清空筛选条件
        rule.onNodeWithTag(TAG_BENCH_SEARCH).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_SHELF_FILTER_PANEL).assertDoesNotExist()
        rule.onNodeWithTag(TAG_SHELF_FILTER_QUERY).assertDoesNotExist()
        rule.onNodeWithText(TestText.of(R.string.shelf_search_rail_active, 3, 6), useUnmergedTree = true).assertExists()
        rule.onNodeWithTag(TAG_SHELF_FILTER_CLEAR).assertExists()

        // 清空筛选后恢复「继续上次」入口与默认文案
        rule.onNodeWithTag(TAG_SHELF_FILTER_CLEAR).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_SHELF_CONTINUE_LAST).assertExists()
        rule.onNodeWithText(TestText.of(R.string.shelf_search_rail_idle), useUnmergedTree = true).assertExists()
    }

    @Test
    fun `ShelfFilterFullPane clear button uses TextButton unified with portrait`() {
        val rel = "src/main/kotlin/com/cyanix/pixfold/ui/bench/ShelfFilterPanel.kt"
        val file = File(rel).takeIf { it.exists() } ?: File("android/app/$rel")
        assertTrue(file.exists(), "源码文件不存在: ${file.path}")
        val source = file.readText()
        val start = source.indexOf("internal fun ShelfFilterFullPane")
        val end = source.indexOf("private fun orderFilterTags", startIndex = maxOf(0, start))
        assertTrue(start >= 0 && end > start, "未能定位 ShelfFilterFullPane 函数体")
        val body = source.substring(start, end)
        assertTrue(body.contains("TextButton("), "ShelfFilterFullPane 清空按钮应与竖屏统一为 TextButton")
        assertFalse(body.contains("OutlinedButton("), "ShelfFilterFullPane 不得再使用 OutlinedButton 作为清空按钮")
    }
}
