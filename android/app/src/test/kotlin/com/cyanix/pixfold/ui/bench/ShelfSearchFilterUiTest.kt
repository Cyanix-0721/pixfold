package com.cyanix.pixfold.ui.bench

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import com.cyanix.pixfold.R
import com.cyanix.pixfold.domain.bench.BenchSection
import com.cyanix.pixfold.domain.bench.ShelfFilterState
import com.cyanix.pixfold.domain.bench.ShelfSourceStatusFilter
import com.cyanix.pixfold.domain.bench.switchSection
import com.cyanix.pixfold.domain.model.ComicVolume
import com.cyanix.pixfold.domain.settings.AccentChoice
import com.cyanix.pixfold.domain.settings.PixFoldSettings
import com.cyanix.pixfold.domain.settings.ThemeMode
import com.cyanix.pixfold.TestText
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
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = PixFoldUiTestDefaults.QUALIFIER_ZH_PHONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ShelfSearchFilterUiTest {

    @get:Rule
    val rule = createComposeRule()

    private val lightSettings = PixFoldSettings(
        themeMode = ThemeMode.Light,
        accent = AccentChoice.Default,
        pureBlack = false,
    )

    @Test
    fun `search icon visible only on shelf and lazy probe runs only after first expand`() {
        val sample = buildR15SampleShelf()
        val unprobedVolumes = sample.volumes.mapValues { (id, vol) ->
            if (id == "col-s2-v2") vol.copy(comicInfoProbed = false) else vol
        }
        val probeCalls = mutableListOf<List<ComicVolume>>()
        var benchState by mutableStateOf(switchSection(sample.benchState, BenchSection.Triage))
        var volumesState by mutableStateOf(unprobedVolumes)

        rule.setContent {
            PixFoldNativeTestHost(settings = lightSettings) {
                WorkspaceBenchScreen(
                    workspaceState = WorkspaceState.Ready(sample.handle, sample.collections),
                    benchState = benchState,
                    onBenchStateChange = { benchState = it },
                    onPickWorkspace = {},
                    onOpenWorkspaceList = {},
                    onStartScan = {},
                    onOpenCollection = {},
                    onOpenActivity = {},
                    onOpenSettings = {},
                    volumeByCollectionId = volumesState,
                    tagLibraryState = sample.tagLibrary,
                    onProbeVolumes = { vols ->
                        probeCalls += vols
                        vols.map { it.copy(comicInfoProbed = true) }
                    },
                    onBatchVolumesUpdated = { updated ->
                        volumesState = volumesState + updated.associateBy { it.id }
                    },
                    contentInsets = WindowInsets(0, 0, 0, 0),
                )
            }
        }
        rule.waitForIdle()

        // Triage 不显示放大镜
        rule.onNodeWithTag(TAG_BENCH_SEARCH).assertDoesNotExist()

        // 切到 Shelf 后默认折叠且 0 次探测
        benchState = switchSection(benchState, BenchSection.Shelf)
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_BENCH_SEARCH).assertIsDisplayed()
        rule.onNodeWithTag(TAG_SHELF_FILTER_PANEL).assertDoesNotExist()
        assertEquals(0, probeCalls.size, "进书架默认收起时不得触发 CBZ 元数据探测")

        // 首次点放大镜展开：触发 1 次探测且仅含未探测的 CBZ 卷（不含普通文件夹）
        rule.onNodeWithTag(TAG_BENCH_SEARCH).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_SHELF_FILTER_PANEL).assertIsDisplayed()
        assertEquals(1, probeCalls.size, "首次展开筛选面板应触发一次按需探测")
        assertEquals(listOf("col-s2-v2"), probeCalls.single().map { it.id })
    }

    @Test
    fun `keyword, status, series visibility, and AND tag filters work accurately`() {
        val sample = buildR15SampleShelf()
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
                    initialShelfFilterExpanded = true,
                    contentInsets = WindowInsets(0, 0, 0, 0),
                )
            }
        }
        rule.waitForIdle()

        // > 1 非散图系列时显示系列胶囊行
        rule.onNodeWithTag(shelfSeriesFilterTag("all")).assertExists()

        // 关键词输入与清空
        rule.onNodeWithTag(TAG_SHELF_FILTER_QUERY).performTextInput("星海")
        rule.waitForIdle()
        assertTrue(rule.onNodeWithText(TestText.of(R.string.shelf_filter_match_count, 2, 6)).fetchSemanticsNode().let { true })
        rule.onNodeWithTag(TAG_SHELF_FILTER_QUERY_CLEAR).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(TestText.of(R.string.shelf_filter_match_count, 6, 6)).assertExists()

        // 仅 CBZ：仅 1 本
        rule.onNodeWithTag(shelfStatusFilterTag(ShelfSourceStatusFilter.CbzOnly)).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(TestText.of(R.string.shelf_filter_match_count, 1, 6)).assertExists()

        // 恢复全部并选 双标签 AND（全彩 + 单行本）-> 3 项（v1/v2/cbz_v2）
        rule.onNodeWithTag(shelfStatusFilterTag(ShelfSourceStatusFilter.All)).performClick()
        rule.onNodeWithTag(shelfTagFilterTag("全彩")).performClick()
        rule.onNodeWithTag(shelfTagFilterTag("单行本")).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(TestText.of(R.string.shelf_filter_match_count, 3, 6)).assertExists()

        // 无标签：仅 col-loose-2 -> 与全彩+单行本交集为 0，展示无命中空态
        rule.onNodeWithTag(shelfStatusFilterTag(ShelfSourceStatusFilter.Untagged)).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(TestText.of(R.string.shelf_filter_match_count, 0, 6)).assertExists()
        rule.onNodeWithTag(TAG_SHELF_FILTER_CLEAR_EMPTY).assertExists()

        // 点空态清空恢复全部 6 项
        rule.onNodeWithTag(TAG_SHELF_FILTER_CLEAR_EMPTY).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(TestText.of(R.string.shelf_filter_match_count, 6, 6)).assertExists()
    }

    @Test
    fun `series filter row hides when only one non-loose series exists`() {
        val sample = buildR15SampleShelf()
        val singleSeriesCols = sample.collections.filter { it.seriesKey != "星海遗录" }
        val singleSeriesState = sample.benchState.copy(
            candidates = sample.benchState.candidates.filterNot { it.displayName == "星海遗录" },
        )
        rule.setContent {
            PixFoldNativeTestHost(settings = lightSettings) {
                WorkspaceBenchScreen(
                    workspaceState = WorkspaceState.Ready(sample.handle, singleSeriesCols),
                    benchState = singleSeriesState,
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
                    contentInsets = WindowInsets(0, 0, 0, 0),
                )
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag(shelfSeriesFilterTag("all")).assertDoesNotExist()
    }

    @Test
    fun `collapsed active filter shows summary strip, hides continue last, highlights icon, and clears`() {
        val sample = buildR15SampleShelf()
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
                    initialShelfFilter = ShelfFilterState(requiredTags = setOf("全彩", "单行本")),
                    initialShelfFilterExpanded = false,
                    contentInsets = WindowInsets(0, 0, 0, 0),
                )
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_SHELF_FILTER_SUMMARY).assertIsDisplayed()
        rule.onNodeWithTag(TAG_SHELF_CONTINUE_LAST).assertDoesNotExist()
        rule.onNodeWithContentDescription(TestText.of(R.string.shelf_search_active_cd)).assertExists()

        rule.onNodeWithTag(TAG_SHELF_FILTER_CLEAR).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_SHELF_FILTER_SUMMARY).assertDoesNotExist()
        rule.onNodeWithTag(TAG_SHELF_CONTINUE_LAST).assertExists()
    }

    @Test
    fun `select all selects only filtered visible items and narrowing reconciles hidden selection`() {
        val sample = buildR15SampleShelf()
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
                    initialShelfFilter = ShelfFilterState(
                        requiredTags = setOf("全彩", "单行本"),
                    ),
                    initialShelfFilterExpanded = false,
                    contentInsets = WindowInsets(0, 0, 0, 0),
                )
            }
        }
        rule.waitForIdle()

        // 筛选后可见 3 项（col-s1-v1 / col-s1-v2 / col-s2-v2）
        rule.onNodeWithTag(shelfCardTag("col-s1-v1")).performTouchInput { longClick() }
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_SHELF_SELECTION_ALL).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(TestText.plural(R.plurals.shelf_selected_count, 3, 3)).assertExists()

        // 再展开筛选面板并切为「仅 CBZ」（仅剩 col-s2-v2 可见）-> 隐藏的 2 项自动剔除，已选收敛为 1 项
        rule.onNodeWithTag(TAG_SHELF_FILTER_EXPAND).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(shelfStatusFilterTag(ShelfSourceStatusFilter.CbzOnly)).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(TestText.plural(R.plurals.shelf_selected_count, 1, 1)).assertExists()
    }

    @Test
    fun `expanded filter panel satisfies 1_3x viewport and 48dp touch targets in portrait`() {
        val sample = buildR15SampleShelf()
        rule.setContent {
            PixFoldNativeTestHost(settings = lightSettings, fontScale = 1.3f) {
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
        assertAllNodesFitViewport(rule)
        assertAccessibleTargets(rule)
    }

    @Test
    fun `ShelfFilterPanel avoids horizontalScroll and hardcoded RoundedCornerShape`() {
        val rel = "src/main/kotlin/com/cyanix/pixfold/ui/bench/ShelfFilterPanel.kt"
        val file = File(rel).takeIf { it.exists() } ?: File("android/app/$rel")
        assertTrue(file.exists(), "源码文件不存在: ${file.path}")
        val code = file.readLines().map { it.substringBefore("//") }.joinToString("\n")
        assertFalse(code.contains("horizontalScroll"), "ShelfFilterPanel 不得使用 horizontalScroll")
        assertFalse(code.contains("RoundedCornerShape("), "ShelfFilterPanel 不得硬编码 RoundedCornerShape(")
    }

    @Test
    fun `portrait search button contentDescription reflects filterState isActive rather than expansion`() {
        val sample = buildR15SampleShelf()
        val idleCd = TestText.of(R.string.shelf_search_cd)
        val activeCd = TestText.of(R.string.shelf_search_active_cd)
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
                    contentInsets = WindowInsets(0, 0, 0, 0),
                )
            }
        }
        rule.waitForIdle()

        fun searchCd(): List<String> = rule.onNodeWithTag(TAG_BENCH_SEARCH)
            .fetchSemanticsNode()
            .config[SemanticsProperties.ContentDescription]

        assertEquals(listOf(idleCd), searchCd(), "收起且未激活筛选时应播报默认搜索描述")

        rule.onNodeWithTag(TAG_BENCH_SEARCH).performClick()
        rule.waitForIdle()
        assertEquals(listOf(idleCd), searchCd(), "展开但未激活任何筛选条件时不得误播报已启用筛选")

        rule.onNodeWithTag(shelfTagFilterTag("全彩")).performClick()
        rule.waitForIdle()
        assertEquals(listOf(activeCd), searchCd(), "选中筛选条件后应播报已启用筛选")
    }
}
