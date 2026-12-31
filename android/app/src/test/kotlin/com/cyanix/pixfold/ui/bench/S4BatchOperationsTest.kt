package com.cyanix.pixfold.ui.bench

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import com.cyanix.pixfold.BatchCbzUpdateSessionController
import com.cyanix.pixfold.PixFoldApp
import com.cyanix.pixfold.R
import com.cyanix.pixfold.ReadyWorkspaceSource
import com.cyanix.pixfold.TestText
import com.cyanix.pixfold.mergeProbedArchivePagesForBatchPack
import com.cyanix.pixfold.ui.plan.TAG_PLAN_CONFIRM
import com.cyanix.pixfold.data.task.PackTaskBus
import com.cyanix.pixfold.data.task.PackTaskSettled
import com.cyanix.pixfold.data.task.PackTaskState
import com.cyanix.pixfold.data.task.TaskNotificationTarget
import com.cyanix.pixfold.data.task.UpdateMetadataTaskRequest
import com.cyanix.pixfold.domain.bench.ActivityKind
import com.cyanix.pixfold.domain.bench.BenchSection
import com.cyanix.pixfold.domain.bench.buildBatchCbzUpdateSheet
import com.cyanix.pixfold.domain.plan.ExecutionReport
import com.cyanix.pixfold.domain.task.CancellationToken
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import com.cyanix.pixfold.ui.components.TAG_WATERFALL_HANDLE
import com.cyanix.pixfold.ui.library.packVolumeChipTag
import com.cyanix.pixfold.domain.bench.CandidateDisposition
import com.cyanix.pixfold.domain.bench.buildInitialBenchState
import com.cyanix.pixfold.domain.bench.buildShelfGroups
import com.cyanix.pixfold.domain.bench.confirmAllHighConfidence
import com.cyanix.pixfold.domain.bench.switchSection
import com.cyanix.pixfold.domain.comic.comicVolumesFrom
import com.cyanix.pixfold.domain.model.ComicVolume
import com.cyanix.pixfold.domain.model.ImageCollection
import com.cyanix.pixfold.domain.model.MetaField
import com.cyanix.pixfold.domain.model.SourceItem
import com.cyanix.pixfold.domain.pack.CbzMetaUpdateOutcome
import com.cyanix.pixfold.domain.pack.CbzMetaUpdatePlan
import com.cyanix.pixfold.domain.pack.CbzMetaUpdater
import com.cyanix.pixfold.domain.pack.UpdateFailure
import com.cyanix.pixfold.domain.pack.UpdatePreflight
import com.cyanix.pixfold.domain.source.ArchiveEntryInfo
import com.cyanix.pixfold.domain.source.ArchiveIndexResult
import com.cyanix.pixfold.domain.source.WorkspaceHandle
import com.cyanix.pixfold.domain.source.probeCollection
import com.cyanix.pixfold.ui.library.TAG_PACK_PAGE
import com.cyanix.pixfold.ui.theme.PixFoldTheme
import com.cyanix.pixfold.ui.workspace.WorkspaceState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Collections
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * S4 多系列批处理（书架多选 / 批量设置 / 变更预览 / 批量更新 CBZ / 批量打包）UI 交互测试。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w361dp-h794dp-560dpi")
class S4BatchOperationsTest {

    @get:Rule
    val rule = createComposeRule()

    @Test
    fun `long press enters multi select, overflow menu works outside selection, and select all or clear exits`() {
        val collections = s4TestCollections()
        val volumes = comicVolumesFrom(collections, "test", { false }).associateBy { it.id }
        val handle = WorkspaceHandle(treeUri = "content://test", displayName = "test")
        val benchState = switchSection(
            confirmAllHighConfidence(buildInitialBenchState(handle.treeUri, collections)),
            BenchSection.Shelf,
        )

        rule.setContent {
            PixFoldTheme {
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
                )
            }
        }
        rule.waitForIdle()

        // 非多选态展示独立溢出按钮并可打开单卡菜单
        rule.onNodeWithTag(shelfCardMenuTag("s4-t-v1")).assertIsDisplayed().performClick()
        rule.waitForIdle()
        rule.onNodeWithText(TestText.of(R.string.shelf_menu_open_workbench)).assertIsDisplayed()
        rule.onNodeWithText(TestText.of(R.string.shelf_menu_rename)).assertIsDisplayed()
        rule.onNodeWithText(TestText.of(R.string.shelf_menu_pack)).assertIsDisplayed()
        rule.onNodeWithText(TestText.of(R.string.shelf_menu_move_to_triage)).assertIsDisplayed()
        rule.onNodeWithText(TestText.of(R.string.shelf_menu_open_workbench)).performClick()
        rule.waitForIdle()

        // 长按卡片进入多选态，单卡溢出菜单隐藏
        rule.onNodeWithTag(shelfCardTag("s4-t-v1")).performTouchInput { longClick() }
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_SHELF_SELECTION_BAR).assertIsDisplayed()
        rule.onNodeWithTag(TAG_SHELF_BATCH_BAR).assertIsDisplayed()
        rule.onAllNodesWithTag(shelfCardMenuTag("s4-t-v1")).assertCountEquals(0)
        rule.onNode(
            hasText(TestText.plural(R.plurals.shelf_selected_count, 1, 1)) and
                hasAnyAncestor(hasTestTag(TAG_SHELF_SELECTION_BAR)),
        ).assertIsDisplayed()

        // 点击第二张卡片追加选中
        rule.onNodeWithTag(shelfCardTag("s4-t-v2")).performClick()
        rule.waitForIdle()
        rule.onNode(
            hasText(TestText.plural(R.plurals.shelf_selected_count, 2, 2)) and
                hasAnyAncestor(hasTestTag(TAG_SHELF_SELECTION_BAR)),
        ).assertIsDisplayed()

        // 全选 / 取消全选 / 退出多选
        rule.onNodeWithTag(TAG_SHELF_SELECTION_ALL).performClick()
        rule.waitForIdle()
        rule.onNode(
            hasText(TestText.plural(R.plurals.shelf_selected_count, 4, 4)) and
                hasAnyAncestor(hasTestTag(TAG_SHELF_SELECTION_BAR)),
        ).assertIsDisplayed()
        rule.onNodeWithTag(TAG_SHELF_SELECTION_ALL).performClick()
        rule.waitForIdle()
        rule.onAllNodesWithTag(TAG_SHELF_SELECTION_BAR).assertCountEquals(0)

        // 重新进入后点退出按钮
        rule.onNodeWithTag(shelfCardTag("s4-t-v1")).performTouchInput { longClick() }
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_SHELF_SELECTION_CLEAR).performClick()
        rule.waitForIdle()
        rule.onAllNodesWithTag(TAG_SHELF_SELECTION_BAR).assertCountEquals(0)
        rule.onNodeWithTag(shelfCardMenuTag("s4-t-v1")).assertIsDisplayed()
    }

    @Test
    fun `series toggle, capability gating, and non-destructive move back to triage work`() {
        val collections = s4TestCollections()
        val volumes = comicVolumesFrom(collections, "test", { it.id == "s4-t-cbz" }).associateBy { it.id }
        val handle = WorkspaceHandle(treeUri = "content://test", displayName = "test")
        val initialBench = switchSection(
            confirmAllHighConfidence(buildInitialBenchState(handle.treeUri, collections)),
            BenchSection.Shelf,
        )
        val seriesGroup = buildShelfGroups(initialBench, collections, volumes).first { !it.isLooseGroup }
        var currentBench by mutableStateOf(initialBench)

        rule.setContent {
            PixFoldTheme {
                WorkspaceBenchScreen(
                    workspaceState = WorkspaceState.Ready(handle = handle, collections = collections),
                    benchState = currentBench,
                    onBenchStateChange = { currentBench = it },
                    onPickWorkspace = {},
                    onOpenWorkspaceList = {},
                    onStartScan = {},
                    onOpenCollection = {},
                    onOpenActivity = {},
                    onOpenSettings = {},
                    volumeByCollectionId = volumes,
                )
            }
        }
        rule.waitForIdle()

        // 只选普通文件夹时：批量设置与批量打包可用，更新元数据禁用
        rule.onNodeWithTag(shelfCardTag("s4-t-v1")).performTouchInput { longClick() }
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_SHELF_BATCH_EDIT).assertIsEnabled()
        rule.onNodeWithTag(TAG_SHELF_BATCH_PACK).assertIsEnabled()
        rule.onNodeWithTag(TAG_SHELF_BATCH_UPDATE_META).assertIsNotEnabled()

        // 点击系列头全选本系列（含 CBZ）→ 按钮文案翻转为取消本系列，更新元数据启用
        rule.onNodeWithTag(shelfSelectSeriesTag(seriesGroup.key)).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(TestText.of(R.string.shelf_deselect_series)).assertIsDisplayed()
        rule.onNodeWithTag(TAG_SHELF_BATCH_UPDATE_META).assertIsEnabled()

        // 溢出菜单执行无损退回待整理：选中清空、系列回到待整理（待整理计数 > 0）
        rule.onNodeWithTag(TAG_SHELF_BATCH_MORE).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_SHELF_BATCH_MOVE_TO_TRIAGE).performClick()
        rule.waitForIdle()
        rule.onAllNodesWithTag(TAG_SHELF_SELECTION_BAR).assertCountEquals(0)
        assertTrue(
            currentBench.candidates.any { it.disposition == CandidateDisposition.Unconfirmed },
            "退回待整理后应出现未确认候选",
        )
    }

    @Test
    fun `batch edit preview starts expanded, collapses on demand, preserves or overrides exceptions, and applies`() {
        val collections = s4TestCollections().take(3)
        val base = comicVolumesFrom(collections, "test", { false })
        val volumes = listOf(
            base[0].copy(series = "OldSeries", volume = 1),
            base[1].copy(
                series = "CustomSeries",
                overridden = setOf(MetaField.Series),
                volume = 2,
            ),
            base[2].copy(series = "OldSeries", volume = 3),
        )
        var appliedVolumes: List<ComicVolume>? = null

        rule.setContent {
            PixFoldTheme {
                BatchMetaEditPanel(
                    selectedVolumes = volumes,
                    onApply = { _, sheet -> appliedVolumes = sheet.updatedVolumes },
                    onDismiss = {},
                )
            }
        }
        rule.waitForIdle()

        rule.onNodeWithTag(TAG_BATCH_META_SERIES).performTextReplacement("UnifiedSeries")
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_BATCH_META_REVIEW)
            .assertIsEnabled()
            .assertTextContains(TestText.plural(R.plurals.batch_meta_review_action, 2, 2))
            .performClick()
        rule.waitForIdle()

        // 标题统一为「变更预览」，默认全部展开且保留逐项例外
        rule.onNodeWithText(TestText.of(R.string.batch_meta_revision_title)).assertIsDisplayed()
        rule.onNodeWithTag(batchMetaRevisionRowsTag(volumes[0].id)).assertIsDisplayed()
        rule.onNodeWithTag(batchMetaRevisionRowsTag(volumes[1].id)).assertIsDisplayed()
        rule.onNodeWithTag(batchMetaRevisionRowsTag(volumes[2].id)).assertIsDisplayed()
        rule.onNodeWithText(TestText.of(R.string.batch_meta_revision_skipped_tag), substring = true).assertIsDisplayed()

        // 点击卡片头按需收起，再点击展开
        rule.onNodeWithTag(batchMetaRevisionToggleTag(volumes[1].id)).performClick()
        rule.waitForIdle()
        rule.onAllNodesWithTag(batchMetaRevisionRowsTag(volumes[1].id)).assertCountEquals(0)
        rule.onNodeWithTag(batchMetaRevisionToggleTag(volumes[1].id)).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(batchMetaRevisionRowsTag(volumes[1].id)).assertIsDisplayed()

        // 返回修改并打开强制覆盖，再次预览后逐项例外不再保留，应用后回写全部 3 卷
        rule.onNodeWithTag(TAG_BATCH_META_BACK).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_BATCH_META_FORCE).performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_BATCH_META_REVIEW)
            .assertTextContains(TestText.plural(R.plurals.batch_meta_review_action, 3, 3))
            .performClick()
        rule.waitForIdle()
        rule.onAllNodesWithText(TestText.of(R.string.batch_meta_revision_skipped_tag), substring = true)
            .assertCountEquals(0)

        rule.onNodeWithTag(TAG_BATCH_META_APPLY).performClick()
        rule.waitForIdle()
        assertEquals(listOf("UnifiedSeries", "UnifiedSeries", "UnifiedSeries"), appliedVolumes?.map { it.series })
    }

    @Test
    fun `batch cbz update retries only failed volumes and shows warning and missing comicinfo hint`() {
        val cbz1 = s4TestCbz("s4-u-1", "Series_01")
        val cbz2 = s4TestCbz("s4-u-2", "Series_02")
        val volumes = comicVolumesFrom(listOf(cbz1, cbz2), "test", { true })
        val probed = mapOf(
            cbz2.id to probeCollection(cbz2) {
                ArchiveIndexResult(
                    entries = listOf(ArchiveEntryInfo("001.jpg", 100_000L)),
                    hasComicInfo = false,
                )
            },
        )
        val invokedIds: MutableList<String> = Collections.synchronizedList(mutableListOf())
        var failSecondOnce = true
        val fakeUpdater = object : CbzMetaUpdater {
            override fun targetExists(volume: ComicVolume): Boolean = true
            override fun preflight(plan: CbzMetaUpdatePlan, volume: ComicVolume): UpdatePreflight =
                UpdatePreflight.Unknown

            override fun update(
                plan: CbzMetaUpdatePlan,
                volume: ComicVolume,
                shouldStop: () -> Boolean,
                onProgress: (Int, Int) -> Unit,
            ): CbzMetaUpdateOutcome {
                invokedIds += volume.id
                return if (volume.id == cbz2.id && failSecondOnce) {
                    failSecondOnce = false
                    CbzMetaUpdateOutcome.Failed(reason = UpdateFailure.ReadFailed, detail = "io error")
                } else {
                    CbzMetaUpdateOutcome.Updated(entryCount = 2, xmlBytes = 256)
                }
            }
        }

        rule.setContent {
            PixFoldTheme {
                BatchCbzUpdatePanel(
                    selectedVolumes = volumes,
                    probedById = probed,
                    metaUpdater = fakeUpdater,
                    onDismiss = {},
                )
            }
        }
        rule.waitForIdle()

        rule.onNodeWithText(TestText.of(R.string.batch_cbz_update_warning)).assertIsDisplayed()
        rule.onNodeWithText(TestText.of(R.string.batch_cbz_update_missing_info)).assertIsDisplayed()

        rule.onNodeWithTag(TAG_BATCH_CBZ_CONFIRM).performClick()
        rule.waitUntil(timeoutMillis = 5_000) {
            rule.onAllNodesWithTag(TAG_BATCH_CBZ_RETRY).fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText(TestText.of(R.string.batch_cbz_update_result_summary, 1, 1)).assertIsDisplayed()
        assertEquals(listOf(cbz1.id, cbz2.id), invokedIds.toList())

        // 重试只重跑失败项 cbz2，不再触碰已成功的 cbz1
        rule.onNodeWithTag(TAG_BATCH_CBZ_RETRY).performClick()
        rule.waitUntil(timeoutMillis = 5_000) {
            rule.onAllNodesWithText(TestText.of(R.string.batch_cbz_update_result_summary, 2, 0))
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
        assertEquals(listOf(cbz1.id, cbz2.id, cbz2.id), invokedIds.toList())
        rule.onAllNodesWithTag(TAG_BATCH_CBZ_RETRY).assertCountEquals(0)
        rule.onNodeWithTag(TAG_BATCH_CBZ_DONE).assertIsDisplayed()
    }

    @Test
    fun `pixfold app navigates from shelf multi select to batch pack route and back`() {
        val collections = s4TestCollections()
        val source = ReadyWorkspaceSource(collections = collections)
        rule.setContent { PixFoldApp(workspaceSource = source) }
        rule.waitForIdle()

        rule.onNodeWithTag(TAG_TRIAGE_CONFIRM_ALL).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(shelfCardTag("s4-t-v1")).performTouchInput { longClick() }
        rule.waitForIdle()
        rule.onNodeWithTag(shelfCardTag("s4-t-v2")).performClick()
        rule.waitForIdle()

        rule.onNodeWithTag(TAG_SHELF_BATCH_PACK).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_PACK_PAGE).assertIsDisplayed()
        rule.onNodeWithText(TestText.plural(R.plurals.batch_pack_title, 2, 2)).assertIsDisplayed()

        rule.onNodeWithTag(TAG_BENCH_ROOT).assertDoesNotExist()
        rule.onNodeWithTag(TAG_PACK_PAGE).assertIsDisplayed()
        rule.onAllNodesWithContentDescription(TestText.of(R.string.common_back))[0].performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_BENCH_ROOT).assertIsDisplayed()
    }

    @Test
    fun `batch cbz update reports all updated entries even when selectedVolumes shrinks mid-batch`() {
        val cbz1 = s4TestCbz("s4-sh-1", "Series_01")
        val cbz2 = s4TestCbz("s4-sh-2", "Series_02")
        var volumes by mutableStateOf(comicVolumesFrom(listOf(cbz1, cbz2), "test", { true }))
        var recordedReport: ExecutionReport? = null
        val updater = object : CbzMetaUpdater {
            override fun targetExists(volume: ComicVolume): Boolean = true
            override fun preflight(plan: CbzMetaUpdatePlan, volume: ComicVolume): UpdatePreflight =
                UpdatePreflight.Unknown
            override fun update(
                plan: CbzMetaUpdatePlan,
                volume: ComicVolume,
                shouldStop: () -> Boolean,
                onProgress: (Int, Int) -> Unit,
            ): CbzMetaUpdateOutcome = CbzMetaUpdateOutcome.Updated(entryCount = 2, xmlBytes = 128)
        }

        rule.setContent {
            PixFoldTheme {
                BatchCbzUpdatePanel(
                    selectedVolumes = volumes,
                    metaUpdater = updater,
                    onVolumeUpdated = { updated ->
                        // 模拟更新成功后上游把该卷移出选中/差异集合（导致 sheet.entries 中途变空）
                        volumes = volumes.filterNot { it.id == updated.id }
                    },
                    onActivityRecorded = { kind, report ->
                        if (kind == ActivityKind.UpdateMetadata) recordedReport = report
                    },
                    onDismiss = {},
                )
            }
        }
        rule.waitForIdle()

        rule.onNodeWithTag(TAG_BATCH_CBZ_CONFIRM).performClick()
        rule.waitUntil(timeoutMillis = 5_000) { recordedReport != null }
        assertEquals(2, recordedReport?.succeededCount, "reportEntries 必须使用快照 targets 而非中途重算的 sheet.entries")
    }

    @Test
    fun `batch pack screen preserves activeVolumeId when volume metadata is edited`() {
        val collections = listOf(
            s4TestFolder("s4-p-v1", "Book_01", "", "", 2),
            s4TestFolder("s4-p-v2", "Book_02", "", "", 2),
        )
        var volumes by mutableStateOf(comicVolumesFrom(collections, "test", { false }))
        val v2Id = volumes[1].id

        rule.setContent {
            PixFoldTheme {
                BatchPackScreen(
                    volumes = volumes,
                    rootPath = "test",
                    packExecutor = null,
                    onVolumesChange = { volumes = it },
                    onWorkspaceMutated = {},
                    onBack = {},
                )
            }
        }
        rule.waitForIdle()

        // 展开底部卷选择抽屉并切到第 2 卷后更新第 2 卷属性（List 引用变化但 ID 列表不变）→ 焦点必须仍留在第 2 卷
        rule.onNodeWithTag(TAG_WATERFALL_HANDLE).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(packVolumeChipTag(v2Id)).performClick()
        rule.waitForIdle()
        volumes = volumes.map { if (it.id == v2Id) it.copy(included = !it.included) else it }
        rule.waitForIdle()

        // 断言折叠摘要仍显示第 2 卷（未被 remember(volumes) 重置回第 1 卷）
        rule.onNodeWithTag(TAG_WATERFALL_HANDLE).assertTextContains("Book_02", substring = true)
        rule.onNodeWithTag(packVolumeChipTag(v2Id)).assertExists()
        val v2Node = rule.onNodeWithTag(packVolumeChipTag(v2Id)).fetchSemanticsNode()
        val selected = v2Node.config.getOrElse(androidx.compose.ui.semantics.SemanticsProperties.Selected) { false }
        assertTrue(selected, "编辑卷属性后 BatchPackScreen 不得把 activeVolumeId 重置回第 1 卷")
    }

    @Test
    fun `cancelling batch cbz update shows cancelled status instead of failure or retry`() {
        val cbz1 = s4TestCbz("s4-c-1", "Series_01")
        val volumes = comicVolumesFrom(listOf(cbz1), "test", { true })
        val updater = object : CbzMetaUpdater {
            override fun targetExists(volume: ComicVolume): Boolean = true
            override fun preflight(plan: CbzMetaUpdatePlan, volume: ComicVolume): UpdatePreflight =
                UpdatePreflight.Unknown
            override fun update(
                plan: CbzMetaUpdatePlan,
                volume: ComicVolume,
                shouldStop: () -> Boolean,
                onProgress: (Int, Int) -> Unit,
            ): CbzMetaUpdateOutcome = CbzMetaUpdateOutcome.Failed(reason = UpdateFailure.Cancelled)
        }

        rule.setContent {
            PixFoldTheme {
                BatchCbzUpdatePanel(
                    selectedVolumes = volumes,
                    metaUpdater = updater,
                    onDismiss = {},
                )
            }
        }
        rule.waitForIdle()

        rule.onNodeWithTag(TAG_BATCH_CBZ_CONFIRM).performClick()
        rule.waitUntil(timeoutMillis = 5_000) {
            rule.onAllNodesWithTag(TAG_BATCH_CBZ_DONE).fetchSemanticsNodes().isNotEmpty()
        }
        rule.onAllNodesWithTag(TAG_BATCH_CBZ_RETRY).assertCountEquals(0)
        rule.onAllNodesWithText(TestText.of(R.string.batch_cbz_update_result_summary, 0, 1))
            .assertCountEquals(0)
        rule.onNodeWithText(TestText.of(R.string.batch_cbz_update_result_cancelled, 0, 1))
            .assertIsDisplayed()
        rule.onNodeWithText(TestText.of(R.string.batch_cbz_update_status_cancelled))
            .assertIsDisplayed()
    }

    @Test
    fun `batch cbz update session controller with foregroundMetaEnqueuer mirrors bus progress, cancels, and consumes once`() {
        PackTaskBus.resetForTest()
        val cbz1 = s4TestCbz("s4-fg-1", "Series_01")
        val cbz2 = s4TestCbz("s4-fg-2", "Series_02")
        val volumes = comicVolumesFrom(listOf(cbz1, cbz2), "test", { true })
        val targets = buildBatchCbzUpdateSheet(
            volumes.map { it.copy(series = "NewSeries") },
            emptyMap(),
        ).entries
        assertEquals(2, targets.size)

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val controller = BatchCbzUpdateSessionController(scope = scope, ioDispatcher = Dispatchers.IO)
        val updatedIds = Collections.synchronizedList(mutableListOf<String>())
        val reports = Collections.synchronizedList(mutableListOf<ExecutionReport>())
        var mutatedCount = 0
        var capturedRequest: UpdateMetadataTaskRequest? = null
        var activeToken: CancellationToken? = null
        var allowEnqueue = false

        try {
            // 1. 忙碌拒收
            controller.start(
                targets = targets,
                metaUpdater = null,
                onVolumeUpdated = { updatedIds += it.id },
                onWorkspaceMutated = { mutatedCount++ },
                onActivityRecorded = { kind, report ->
                    if (kind == ActivityKind.UpdateMetadata) reports += report
                },
                workspaceTreeUri = "content://test/tree",
                workspaceRootName = "test",
                foregroundMetaEnqueuer = { req ->
                    capturedRequest = req
                    if (!allowEnqueue) {
                        false
                    } else {
                        activeToken = PackTaskBus.requestStartMetaUpdateToken(req)
                        activeToken != null
                    }
                },
            )
            assertEquals(true, controller.busyError)
            assertEquals(false, controller.running)
            assertEquals(TaskNotificationTarget.ResumeCurrentScreen, capturedRequest?.returnTarget)

            // 2. 正常入队并镜像总线
            allowEnqueue = true
            controller.start(
                targets = targets,
                metaUpdater = null,
                onVolumeUpdated = { updatedIds += it.id },
                onWorkspaceMutated = { mutatedCount++ },
                onActivityRecorded = { kind, report ->
                    if (kind == ActivityKind.UpdateMetadata) reports += report
                },
                workspaceTreeUri = "content://test/tree",
                workspaceRootName = "test",
                foregroundMetaEnqueuer = { req ->
                    capturedRequest = req
                    activeToken = PackTaskBus.requestStartMetaUpdateToken(req)
                    activeToken != null
                },
            )
            assertEquals(false, controller.busyError)
            assertTrue(controller.running)
            val token = activeToken!!

            val partialOutcomes = mapOf(cbz1.id to CbzMetaUpdateOutcome.Updated(2, 100))
            rule.runOnIdle {
                PackTaskBus.publishMetaProgress(
                    doneCount = 1,
                    totalCount = 2,
                    currentItemName = targets[1].displayName,
                    entryDone = 5,
                    entryTotal = 10,
                    latestOutcomes = partialOutcomes,
                )
            }
            rule.waitUntil(timeoutMillis = 3_000) {
                org.robolectric.shadows.ShadowLooper.idleMainLooper()
                controller.currentIndex == 1 && updatedIds.contains(cbz1.id)
            }

            controller.cancel()
            assertTrue(controller.cancelling)
            assertTrue(token.isCancelled)

            val allOutcomes = mapOf(
                cbz1.id to CbzMetaUpdateOutcome.Updated(2, 100),
                cbz2.id to CbzMetaUpdateOutcome.Failed(UpdateFailure.Cancelled),
            )
            rule.runOnIdle {
                PackTaskBus.settle(
                    PackTaskSettled.MetaUpdateDone(outcomes = allOutcomes, cancelled = true),
                    token,
                )
            }
            rule.waitUntil(timeoutMillis = 3_000) {
                org.robolectric.shadows.ShadowLooper.idleMainLooper()
                !controller.running && controller.finishedOnce
            }
            assertEquals(1, reports.size)
            assertEquals(1, mutatedCount)
            assertEquals(PackTaskState.Idle, PackTaskBus.state.value)
        } finally {
            controller.close()
            scope.cancel()
            PackTaskBus.resetForTest()
        }
    }

    @Test
    fun `mergeProbedArchivePagesForBatchPack populates pages for unloaded archives`() {
        val cbz = s4TestCbz("s4-probe-cbz", "Vol_01")
        val rawVol = comicVolumesFrom(listOf(cbz), "test", { false }).single().copy(included = true)
        assertEquals(0, rawVol.pages.size)
        val probed = mapOf(
            cbz.id to probeCollection(cbz) {
                ArchiveIndexResult(
                    entries = listOf(
                        ArchiveEntryInfo("001.jpg", 100L),
                        ArchiveEntryInfo("002.jpg", 120L),
                    ),
                    hasComicInfo = false,
                )
            },
        )
        val merged = mergeProbedArchivePagesForBatchPack(
            volumes = listOf(rawVol),
            collectionsById = mapOf(cbz.id to cbz),
            probedById = probed,
        ).single()
        assertEquals(2, merged.pages.size)
        assertEquals(2, merged.pageCount)
    }

    @Test
    fun `batch pack screen disables confirm and shows probing hint while archives load`() {
        val cbz = s4TestCbz("s4-wait-cbz", "Vol_02")
        val vol = comicVolumesFrom(listOf(cbz), "test", { false }).single().copy(included = true)
        rule.setContent {
            PixFoldTheme {
                BatchPackScreen(
                    volumes = listOf(vol),
                    rootPath = "test",
                    packExecutor = null,
                    probingArchives = true,
                    onVolumesChange = {},
                    onWorkspaceMutated = {},
                    onBack = {},
                )
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_PLAN_CONFIRM).assertIsNotEnabled()
        rule.onNodeWithText(TestText.of(R.string.workbench_archive_loading)).assertIsDisplayed()
    }
}

private fun s4TestCollections(): List<ImageCollection> = listOf(
    s4TestFolder("s4-t-v1", "Series_01", "Author/Series", "Series", 3),
    s4TestFolder("s4-t-v2", "Series_02", "Author/Series", "Series", 3),
    s4TestCbz("s4-t-cbz", "Series_03"),
    s4TestFolder("s4-t-loose", "LooseArt", "", "", 2),
)

private fun s4TestFolder(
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
            sizeBytes = 1024L,
            modifiedEpochMillis = 1_700_000_000_000L + idx,
            createdEpochMillis = null,
            seed = id.hashCode() + idx,
        )
    },
)

private fun s4TestCbz(id: String, name: String): ImageCollection = ImageCollection(
    id = id,
    name = name,
    rootDirName = name,
    seriesKey = "Author/Series",
    seriesName = "Series",
    images = emptyList(),
    packedCbz = SourceItem(
        id = "$id-file",
        collectionId = id,
        dir = "Author/Series",
        baseName = name,
        ext = "cbz",
        sizeBytes = 2048L,
        modifiedEpochMillis = 1_700_000_100_000L,
        createdEpochMillis = null,
        seed = id.hashCode(),
        uri = "content://test/$id.cbz",
    ),
)
