package com.cyanix.pixfold.ui.bench

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.cyanix.pixfold.PixFoldApp
import com.cyanix.pixfold.R
import com.cyanix.pixfold.ReadyWorkspaceSource
import com.cyanix.pixfold.TestText
import com.cyanix.pixfold.domain.bench.buildInitialBenchState
import com.cyanix.pixfold.domain.model.ImageCollection
import com.cyanix.pixfold.domain.model.MetaField
import com.cyanix.pixfold.domain.model.SourceItem
import com.cyanix.pixfold.domain.source.LoadResult
import com.cyanix.pixfold.domain.source.RememberResult
import com.cyanix.pixfold.domain.source.WorkspaceEntry
import com.cyanix.pixfold.domain.source.WorkspaceHandle
import com.cyanix.pixfold.domain.source.WorkspaceListing
import com.cyanix.pixfold.domain.source.WorkspaceSource
import com.cyanix.pixfold.ui.components.TAG_GRID_CARD
import com.cyanix.pixfold.ui.library.TAG_BATCH_ROW
import com.cyanix.pixfold.ui.library.TAG_METADATA_PAGE
import com.cyanix.pixfold.ui.library.TAG_PACK_PAGE
import com.cyanix.pixfold.ui.library.TAG_PACK_VOLUME_SELECTOR
import com.cyanix.pixfold.ui.library.TAG_VOLUME_SELECTOR
import com.cyanix.pixfold.ui.library.metaFieldTag
import com.cyanix.pixfold.ui.organize.TAG_GRID
import com.cyanix.pixfold.ui.organize.TAG_NAMING_PAGE
import com.cyanix.pixfold.ui.organize.TAG_A_PLAN_PAGE
import com.cyanix.pixfold.ui.preview.TAG_PREVIEW
import com.cyanix.pixfold.ui.preview.TAG_PREVIEW_CLOSE
import com.cyanix.pixfold.ui.settings.TAG_SETTINGS_BACK
import com.cyanix.pixfold.ui.settings.TAG_SETTINGS_PAGE
import com.cyanix.pixfold.ui.theme.PixFoldTheme
import com.cyanix.pixfold.ui.workspace.WorkspaceState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * S1 工作区处理台与图集工作台端到端导航测试（使用默认 `PixFoldApp()` 即 `useLegacyHome = false`）。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w361dp-h794dp-560dpi")
class WorkspaceBenchNavigationTest {

    @get:Rule
    val rule = createComposeRule()

    @Test
    fun `empty workspace hides invalid segmented switch and shows pick folder`() {
        rule.setContent { PixFoldApp(workspaceSource = EmptyWorkspaceSource()) }
        rule.waitForIdle()

        rule.onNodeWithTag(TAG_BENCH_ROOT).assertIsDisplayed()
        rule.onNodeWithTag(TAG_BENCH_PICK_FOLDER).assertIsDisplayed()
        rule.onAllNodesWithTag(TAG_BENCH_TAB_TRIAGE).assertCountEquals(0)
        rule.onAllNodesWithTag(TAG_BENCH_TAB_SHELF).assertCountEquals(0)
        rule.onNodeWithText(TestText.of(R.string.bench_empty_share_hint)).assertIsDisplayed()
    }

    @Test
    fun `empty state recent workspaces distinguish granted and needs reauth`() {
        val grantedHandle = WorkspaceHandle("content://test/granted", "AlphaFolder")
        val staleHandle = WorkspaceHandle("content://test/stale", "BetaFolder")
        val listings = listOf(
            WorkspaceListing(WorkspaceEntry(grantedHandle), granted = true),
            WorkspaceListing(WorkspaceEntry(staleHandle), granted = false),
        )
        var loadedUri: String? = null
        var pickCount = 0

        rule.setContent {
            PixFoldTheme {
                WorkspaceBenchScreen(
                    workspaceState = WorkspaceState.None,
                    benchState = buildInitialBenchState(null, emptyList()),
                    onBenchStateChange = {},
                    onPickWorkspace = { pickCount++ },
                    onOpenWorkspaceList = {},
                    onStartScan = { loadedUri = it.treeUri },
                    onOpenCollection = {},
                    onOpenActivity = {},
                    onOpenSettings = {},
                    recentWorkspaces = listings,
                )
            }
        }
        rule.waitForIdle()

        rule.onNodeWithText(TestText.of(R.string.bench_workspace_granted)).assertIsDisplayed()
        rule.onNodeWithText(TestText.of(R.string.bench_workspace_needs_reauth)).assertIsDisplayed()

        rule.onNodeWithTag(recentWorkspaceTag(grantedHandle.treeUri)).performClick()
        assertEquals(grantedHandle.treeUri, loadedUri)

        rule.onNodeWithTag(recentWorkspaceTag(staleHandle.treeUri)).performClick()
        assertEquals(1, pickCount)
    }

    @Test
    fun `lazy start shows idle card and only scans after tapping start scan`() {
        val source = ReadyWorkspaceSource(collections = sampleCollections())
        rule.setContent {
            PixFoldApp(
                workspaceSource = source,
                lazyWorkspaceStart = true,
            )
        }
        rule.waitForIdle()

        assertEquals(0, source.loadCalls, "懒启动冷启动不应自动扫描")
        rule.onNodeWithTag(TAG_BENCH_START_SCAN).assertIsDisplayed()
        rule.onAllNodesWithTag(TAG_BENCH_TAB_TRIAGE).assertCountEquals(0)

        rule.onNodeWithTag(TAG_BENCH_START_SCAN).performClick()
        rule.waitUntil(timeoutMillis = 5_000) {
            rule.onAllNodesWithTag(TAG_BENCH_TAB_TRIAGE).fetchSemanticsNodes().isNotEmpty()
        }
        rule.waitForIdle()

        assertEquals(1, source.loadCalls, "点击开始扫描后应触发一次加载")
        rule.onNodeWithTag(TAG_BENCH_TAB_TRIAGE).assertIsDisplayed()
        rule.onNodeWithTag(TAG_BENCH_TAB_SHELF).assertIsDisplayed()
    }

    @Test
    fun `triage tree supports expand collapse grouping confirm split and merge`() {
        val source = ReadyWorkspaceSource(collections = sampleCollections())
        rule.setContent { PixFoldApp(workspaceSource = source) }
        rule.waitUntil(timeoutMillis = 5_000) {
            rule.onAllNodesWithTag(TAG_BENCH_TAB_TRIAGE).fetchSemanticsNodes().isNotEmpty()
        }
        rule.waitForIdle()

        // 顶层作者/分组目录默认展开，可收起与再展开
        rule.onNodeWithTag(triageFolderTag("AuthorA")).assertIsDisplayed()
        rule.onNodeWithTag(triageCandidateTag("dir:series:AuthorA/WorkX")).assertIsDisplayed()
        rule.onNodeWithTag(triageFolderTag("AuthorA")).performClick()
        rule.waitForIdle()
        rule.onAllNodesWithTag(triageCandidateTag("dir:series:AuthorA/WorkX")).assertCountEquals(0)
        rule.onNodeWithTag(triageFolderTag("AuthorA")).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(triageCandidateTag("dir:series:AuthorA/WorkX")).assertIsDisplayed()

        // 切换前缀分组再切回目录分组
        rule.onNodeWithTag(TAG_TRIAGE_GROUP_PREFIX).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_TRIAGE_GROUP_DIR).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(triageCandidateTag("dir:series:AuthorA/WorkX")).assertIsDisplayed()

        // 拆分 2 卷系列候选 -> 得到 2 个独立候选
        rule.onNodeWithTag(triageMenuTag("dir:series:AuthorA/WorkX")).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(TestText.of(R.string.triage_action_split)).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(triageCandidateTag("manual:split:col-v1")).assertIsDisplayed()
        rule.onNodeWithTag(triageCandidateTag("manual:split:col-v2")).assertIsDisplayed()

        // 合并两个独立候选
        rule.onNodeWithTag(triageMenuTag("manual:split:col-v1")).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(TestText.of(R.string.triage_action_merge)).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(triageCandidateTag("manual:split:col-v2")).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_TRIAGE_CONFIRM_ALL).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(triageCandidateTag("manual:merge:col-v1|col-v2")).assertIsDisplayed()

        // 确认单条散图 -> 切换至书架能看到该散图卡片
        rule.onNodeWithTag(triageConfirmTag("dir:col:col-loose")).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_BENCH_TAB_SHELF).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(shelfCardTag("col-loose")).assertIsDisplayed()
    }

    @Test
    fun `shelf opens workbench supports preview endpoint isolation delivery switch and retains state on back`() {
        val source = ReadyWorkspaceSource(collections = sampleCollections())
        rule.setContent { PixFoldApp(workspaceSource = source) }
        rule.waitUntil(timeoutMillis = 5_000) {
            rule.onAllNodesWithTag(TAG_BENCH_TAB_TRIAGE).fetchSemanticsNodes().isNotEmpty()
        }
        rule.waitForIdle()

        // 一键确认高置信候选 -> 自动切到书架
        rule.onNodeWithTag(TAG_TRIAGE_CONFIRM_ALL).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(shelfCardTag("col-loose")).assertIsDisplayed()

        // 点击散图卡进入图集工作台（默认终点 = 整理到文件夹）
        rule.onNodeWithTag(shelfCardTag("col-loose")).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_WORKBENCH_ROOT).assertIsDisplayed()
        rule.onNodeWithTag(TAG_GRID).assertIsDisplayed()

        // 页面 -> 大图预览 -> 关闭返回页面
        rule.onAllNodesWithTag(TAG_GRID_CARD)[0].performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_PREVIEW).assertIsDisplayed()
        rule.onNodeWithTag(TAG_PREVIEW_CLOSE).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_GRID).assertIsDisplayed()

        // 信息页终点隔离：整理到文件夹下绝不显示 ComicInfo 字段
        rule.onNodeWithTag(TAG_WORKBENCH_TAB_INFO).performClick()
        rule.waitForIdle()
        rule.onAllNodesWithTag(metaFieldTag(MetaField.Title)).assertCountEquals(0)
        rule.onNodeWithTag(TAG_WORKBENCH_SWITCH_TO_CBZ).assertIsDisplayed()

        // 切换到打包成 CBZ 后显示元数据页，且隐藏卷选择器与批量设置区
        rule.onNodeWithTag(TAG_WORKBENCH_SWITCH_TO_CBZ).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_METADATA_PAGE).assertIsDisplayed()
        rule.onNodeWithTag(metaFieldTag(MetaField.Title)).assertExists()
        rule.onAllNodesWithTag(TAG_VOLUME_SELECTOR).assertCountEquals(0)
        rule.onAllNodesWithTag(TAG_BATCH_ROW).assertCountEquals(0)

        // 交付页双终点切换：CBZ 隐藏卷选择器；切回文件夹显示原地输出提示 + 命名规则/改名计划且无 ComicInfo
        rule.onNodeWithTag(TAG_WORKBENCH_TAB_DELIVERY).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_PACK_PAGE).assertIsDisplayed()
        rule.onAllNodesWithTag(TAG_PACK_VOLUME_SELECTOR).assertCountEquals(0)

        rule.onNodeWithTag(TAG_WORKBENCH_ENDPOINT_FOLDER).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(TestText.of(R.string.workbench_inplace_output_title)).assertIsDisplayed()
        rule.onNodeWithTag(TAG_NAMING_PAGE).assertIsDisplayed()
        rule.onAllNodesWithTag(metaFieldTag(MetaField.Title)).assertCountEquals(0)

        rule.onNodeWithTag(TAG_WORKBENCH_FOLDER_PLAN).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_A_PLAN_PAGE).assertIsDisplayed()

        // 返回书架后必须保留确认态与最近打开行（「继续上次」）
        rule.onNodeWithTag(TAG_WORKBENCH_BACK).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_BENCH_ROOT).assertIsDisplayed()
        rule.onNodeWithTag(TAG_SHELF_CONTINUE_LAST).assertIsDisplayed()
        rule.onNodeWithTag(shelfCardTag("col-loose")).assertIsDisplayed()
    }

    @Test
    fun `activity placeholder and settings round trip cleanly`() {
        val source = ReadyWorkspaceSource(collections = sampleCollections())
        rule.setContent { PixFoldApp(workspaceSource = source) }
        rule.waitForIdle()

        // 活动中心往返
        rule.onNodeWithTag(TAG_BENCH_ACTIVITY).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_ACTIVITY_ROOT).assertIsDisplayed()
        rule.onNodeWithText(TestText.of(R.string.activity_title)).assertIsDisplayed()
        rule.onNodeWithContentDescription(TestText.of(R.string.common_back)).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_BENCH_ROOT).assertIsDisplayed()
    }

    @Test
    fun `settings page opens from bench top bar and back restores bench`() {
        val source = ReadyWorkspaceSource(collections = sampleCollections())
        rule.setContent { PixFoldApp(workspaceSource = source) }
        rule.waitForIdle()

        // 先确认 1 项并切到书架
        rule.onNodeWithTag(triageConfirmTag("dir:col:col-loose")).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_BENCH_TAB_SHELF).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(shelfCardTag("col-loose")).assertIsDisplayed()

        // 打开设置再返回到书架，确认态保留
        rule.onNodeWithTag(TAG_BENCH_SETTINGS).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_SETTINGS_PAGE).assertIsDisplayed()
        rule.onNodeWithTag(TAG_SETTINGS_BACK).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_BENCH_ROOT).assertIsDisplayed()
        rule.onNodeWithTag(shelfCardTag("col-loose")).assertIsDisplayed()
        assertTrue(rule.onAllNodesWithTag(TAG_SETTINGS_PAGE).fetchSemanticsNodes().isEmpty())
    }
}

private class EmptyWorkspaceSource : WorkspaceSource {
    override fun workspaces(): List<WorkspaceEntry> = emptyList()
    override fun rememberWorkspace(handle: WorkspaceHandle): RememberResult = RememberResult.Added
    override fun forgetWorkspace(treeUri: String) = Unit
    override fun setPinned(treeUri: String, pinned: Boolean) = Unit
    override fun moveWorkspace(from: Int, to: Int) = Unit
    override fun persistentGrants(): Set<String> = emptySet()
    override fun loadCollections(handle: WorkspaceHandle): LoadResult = LoadResult.Success(emptyList())
    override fun readBytes(item: SourceItem): ByteArray? = null
}

private fun testImage(id: String, collectionId: String, dir: String, baseName: String, seed: Int): SourceItem =
    SourceItem(
        id = id,
        collectionId = collectionId,
        dir = dir,
        baseName = baseName,
        ext = "jpg",
        sizeBytes = 1024L,
        modifiedEpochMillis = 1_700_000_000_000L + seed,
        createdEpochMillis = null,
        seed = seed,
    )

private fun sampleCollections(): List<ImageCollection> {
    val vol1 = ImageCollection(
        id = "col-v1",
        name = "WorkX_01",
        rootDirName = "WorkX_01",
        seriesKey = "AuthorA/WorkX",
        seriesName = "WorkX",
        images = listOf(
            testImage("v1-1", "col-v1", "AuthorA/WorkX/WorkX_01", "001", 1),
            testImage("v1-2", "col-v1", "AuthorA/WorkX/WorkX_01", "002", 2),
        ),
    )
    val vol2 = ImageCollection(
        id = "col-v2",
        name = "WorkX_02",
        rootDirName = "WorkX_02",
        seriesKey = "AuthorA/WorkX",
        seriesName = "WorkX",
        images = listOf(
            testImage("v2-1", "col-v2", "AuthorA/WorkX/WorkX_02", "001", 3),
            testImage("v2-2", "col-v2", "AuthorA/WorkX/WorkX_02", "002", 4),
        ),
    )
    val loose = ImageCollection(
        id = "col-loose",
        name = "LoosePack",
        rootDirName = "LoosePack",
        seriesKey = "",
        seriesName = "",
        images = listOf(
            testImage("l-1", "col-loose", "LoosePack", "a_01", 5),
            testImage("l-2", "col-loose", "LoosePack", "a_02", 6),
        ),
    )
    return listOf(vol1, vol2, loose)
}
