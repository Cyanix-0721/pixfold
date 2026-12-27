package com.cyanix.pixfold.ui.bench

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.cyanix.pixfold.R
import com.cyanix.pixfold.TestText
import com.cyanix.pixfold.data.task.PackTaskBus
import com.cyanix.pixfold.data.task.PackTaskRequest
import com.cyanix.pixfold.data.task.PackTaskSettled
import com.cyanix.pixfold.data.task.PackTaskState
import com.cyanix.pixfold.data.task.PagePhase
import com.cyanix.pixfold.data.task.TaskNotificationTarget
import com.cyanix.pixfold.domain.bench.ActivityKind
import com.cyanix.pixfold.domain.bench.DeliveryEndpoint
import com.cyanix.pixfold.domain.bench.WorkbenchTab
import com.cyanix.pixfold.domain.comic.comicVolumesFrom
import com.cyanix.pixfold.domain.model.ImageCollection
import com.cyanix.pixfold.domain.model.NamingState
import com.cyanix.pixfold.domain.model.SourceItem
import com.cyanix.pixfold.domain.naming.namingSchemeSeedOf
import com.cyanix.pixfold.domain.organize.organizeStateOf
import com.cyanix.pixfold.domain.pack.PackPreflightResult
import com.cyanix.pixfold.domain.plan.ExecEntry
import com.cyanix.pixfold.domain.plan.ExecKind
import com.cyanix.pixfold.domain.plan.ExecOutcome
import com.cyanix.pixfold.domain.plan.ExecutionReport
import com.cyanix.pixfold.domain.plan.VolumePackPlan
import com.cyanix.pixfold.domain.task.CancellationToken
import com.cyanix.pixfold.domain.task.TaskProgress
import com.cyanix.pixfold.ui.components.TAG_PACK_PROGRESS_CANCEL_CONFIRM
import com.cyanix.pixfold.ui.components.TAG_PACK_PROGRESS_DIALOG
import com.cyanix.pixfold.ui.components.TAG_PACK_PROGRESS_PERCENT
import com.cyanix.pixfold.ui.components.TAG_TASK_CANCEL
import com.cyanix.pixfold.ui.library.ForegroundPackLauncher
import com.cyanix.pixfold.ui.library.PackExecutorPort
import com.cyanix.pixfold.ui.library.PackUiOutcome
import com.cyanix.pixfold.ui.library.PackUiPreflight
import com.cyanix.pixfold.ui.plan.TAG_CONFIRM_OK
import com.cyanix.pixfold.ui.plan.TAG_PLAN_CONFIRM
import com.cyanix.pixfold.ui.plan.TAG_REPORT_PAGE
import com.cyanix.pixfold.ui.theme.PixFoldTheme
import kotlinx.coroutines.CompletableDeferred
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * 工作台与批量打包进程内执行进度对话框回归测试（#r8-5）。
 *
 * 不加 `@GraphicsMode(NATIVE)`，避免污染同进程 classloader。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w361dp-h794dp-560dpi")
class CollectionWorkbenchDeliveryProgressTest {

    @get:Rule
    val rule = createComposeRule()

    @After
    fun resetBus() {
        PackTaskBus.resetForTest()
    }

    @Test
    fun `workbench pack shows real volume count, checking phase, written progress, and closes on done`() {
        val col = sampleFolder("wb-p1", "Book_01", 20)
        val volume = comicVolumesFrom(listOf(col), "test", { false }).single()
        val finishGate = CompletableDeferred<PackUiOutcome>()
        var emitChecked: ((Int, Int, Int) -> Unit)? = null
        var emitWritten: ((Int, Int, Int) -> Unit)? = null
        val executor = object : PackExecutorPort {
            override suspend fun preflight(plans: List<VolumePackPlan>): PackUiPreflight =
                PackUiPreflight.Ready(
                    result = PackPreflightResult(emptyList(), emptyList(), emptyList(), 100L, 10_000L),
                    availableBytes = 10_000L,
                )

            override suspend fun execute(
                plans: List<VolumePackPlan>,
                token: CancellationToken,
                onProgress: (TaskProgress) -> Unit,
                onPageWritten: (volumeIndex: Int, pageDone: Int, pageTotal: Int) -> Unit,
                onPageChecked: (volumeIndex: Int, checked: Int, total: Int) -> Unit,
            ): PackUiOutcome {
                emitChecked = onPageChecked
                emitWritten = onPageWritten
                return finishGate.await()
            }
        }

        rule.setContent {
            PixFoldTheme {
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
                    initialTab = WorkbenchTab.Delivery,
                    packExecutor = executor,
                )
            }
        }
        rule.waitForIdle()

        rule.onNodeWithTag(TAG_PLAN_CONFIRM).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_CONFIRM_OK).performClick()
        rule.waitUntil(timeoutMillis = 5_000) {
            emitChecked != null &&
                rule.onAllNodesWithText(TestText.of(R.string.pack_progress_volumes, 0, 1))
                    .fetchSemanticsNodes().isNotEmpty()
        }

        rule.onNodeWithTag(TAG_PACK_PROGRESS_DIALOG).assertIsDisplayed()
        assertTrue(
            rule.onNodeWithTag(TAG_PACK_PROGRESS_PERCENT).fetchSemanticsNode().let { node ->
                node.config.toString().contains("0%")
            },
            "开始执行但尚无页回调时百分比必须为 0% 而非 100%",
        )
        rule.onNodeWithText(TestText.of(R.string.pack_progress_volumes, 0, 1)).assertIsDisplayed()

        rule.runOnIdle { emitChecked?.invoke(0, 5, 20) }
        rule.waitForIdle()
        rule.onNodeWithText("7%").assertIsDisplayed()
        rule.onNodeWithText(TestText.of(R.string.pack_progress_checking_pages, 5, 20)).assertIsDisplayed()

        rule.runOnIdle { emitWritten?.invoke(0, 10, 20) }
        rule.waitForIdle()
        rule.onNodeWithText("65%").assertIsDisplayed()
        rule.onNodeWithText(TestText.of(R.string.pack_progress_pages, 10, 20)).assertIsDisplayed()

        finishGate.complete(
            PackUiOutcome.Done(
                ExecutionReport(
                    kind = ExecKind.Package,
                    entries = listOf(
                        ExecEntry(volume.id, volume.cbzFileName, ExecOutcome.Succeeded, createdPath = "${volume.outputDir}/${volume.cbzFileName}"),
                    ),
                ),
            ),
        )
        rule.waitUntil(timeoutMillis = 5_000) {
            rule.onAllNodesWithText(TestText.of(R.string.pack_progress_volumes, 0, 1))
                .fetchSemanticsNodes().isEmpty()
        }
        rule.onNodeWithTag(TAG_REPORT_PAGE).assertIsDisplayed()
    }

    @Test
    fun `batch pack shows live volume and page progress`() {
        val v1 = sampleFolder("bp-1", "Book_01", 20)
        val v2 = sampleFolder("bp-2", "Book_02", 20)
        val volumes = comicVolumesFrom(listOf(v1, v2), "test", { false })
        val finishGate = CompletableDeferred<PackUiOutcome>()
        var emitWritten: ((Int, Int, Int) -> Unit)? = null
        val executor = object : PackExecutorPort {
            override suspend fun preflight(plans: List<VolumePackPlan>): PackUiPreflight =
                PackUiPreflight.Ready(
                    result = PackPreflightResult(emptyList(), emptyList(), emptyList(), 100L, 10_000L),
                    availableBytes = 10_000L,
                )

            override suspend fun execute(
                plans: List<VolumePackPlan>,
                token: CancellationToken,
                onProgress: (TaskProgress) -> Unit,
                onPageWritten: (volumeIndex: Int, pageDone: Int, pageTotal: Int) -> Unit,
                onPageChecked: (volumeIndex: Int, checked: Int, total: Int) -> Unit,
            ): PackUiOutcome {
                emitWritten = onPageWritten
                return finishGate.await()
            }
        }

        rule.setContent {
            PixFoldTheme {
                BatchPackScreen(
                    volumes = volumes,
                    rootPath = "test",
                    packExecutor = executor,
                    onVolumesChange = {},
                    onWorkspaceMutated = {},
                    onBack = {},
                )
            }
        }
        rule.waitForIdle()

        rule.onNodeWithTag(TAG_PLAN_CONFIRM).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_CONFIRM_OK).performClick()
        rule.waitUntil(timeoutMillis = 5_000) {
            emitWritten != null &&
                rule.onAllNodesWithText(TestText.of(R.string.pack_progress_volumes, 0, 2))
                    .fetchSemanticsNodes().isNotEmpty()
        }

        rule.onNodeWithText(TestText.of(R.string.pack_progress_volumes, 0, 2)).assertIsDisplayed()
        rule.onNodeWithText("0%").assertIsDisplayed()

        rule.runOnIdle { emitWritten?.invoke(0, 10, 20) }
        rule.waitForIdle()
        rule.onNodeWithText("32%").assertIsDisplayed()
        rule.onNodeWithText(TestText.of(R.string.pack_progress_pages, 10, 20)).assertIsDisplayed()

        finishGate.complete(
            PackUiOutcome.Done(
                ExecutionReport(
                    kind = ExecKind.Package,
                    entries = volumes.map { v ->
                        ExecEntry(v.id, v.cbzFileName, ExecOutcome.Succeeded, createdPath = "${v.outputDir}/${v.cbzFileName}")
                    },
                ),
            ),
        )
        rule.waitUntil(timeoutMillis = 5_000) {
            rule.onAllNodesWithText(TestText.of(R.string.pack_progress_volumes, 0, 2))
                .fetchSemanticsNodes().isEmpty()
        }
        rule.onNodeWithTag(TAG_REPORT_PAGE).assertIsDisplayed()
    }

    @Test
    fun `workbench with foreground pack launcher enqueues ResumeCurrentScreen, mirrors bus progress, cancels, consumes once, and shows busy error`() {
        val col = sampleFolder("wb-fg", "Book_FG", 20)
        val volume = comicVolumesFrom(listOf(col), "test", { false }).single()
        var capturedRequest: PackTaskRequest? = null
        var activeToken: CancellationToken? = null
        var allowEnqueue = true
        var activityCount = 0
        var mutatedCount = 0
        val launcher = ForegroundPackLauncher(
            treeUri = "content://test/tree",
            rootDisplayName = "test",
            workspaceName = "test",
            ownerTag = "workbench:${col.id}",
            enqueue = { req ->
                capturedRequest = req
                if (!allowEnqueue) {
                    false
                } else {
                    activeToken = PackTaskBus.requestStartToken(req)
                    activeToken != null
                }
            },
        )

        rule.setContent {
            PixFoldTheme {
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
                    initialTab = WorkbenchTab.Delivery,
                    foregroundPackLauncher = launcher,
                    onWorkspaceMutated = { mutatedCount++ },
                    onActivityRecorded = { kind, _ ->
                        if (kind == ActivityKind.Package) activityCount++
                    },
                )
            }
        }
        rule.waitForIdle()

        // 1. 忙碌分支展示 pack_error_busy
        allowEnqueue = false
        rule.onNodeWithTag(TAG_PLAN_CONFIRM).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_CONFIRM_OK).performClick()
        rule.waitForIdle()
        assertNotNull(capturedRequest)
        assertEquals(TaskNotificationTarget.ResumeCurrentScreen, capturedRequest.returnTarget)
        assertEquals("workbench:${col.id}", capturedRequest.ownerTag)
        rule.onNodeWithText(TestText.of(R.string.pack_error_busy)).assertIsDisplayed()

        // 2. 正常入队 → 镜像总线页进度 → 取消置位令牌 → 终态单次消费
        allowEnqueue = true
        rule.onNodeWithTag(TAG_PLAN_CONFIRM).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_CONFIRM_OK).performClick()
        rule.waitForIdle()

        val token = assertNotNull(activeToken)
        rule.onNodeWithTag(TAG_PACK_PROGRESS_DIALOG).assertIsDisplayed()
        rule.onNodeWithText(TestText.of(R.string.pack_progress_volumes, 0, 1)).assertIsDisplayed()

        rule.runOnIdle { PackTaskBus.publishPage(5, 20, PagePhase.Checking) }
        rule.waitForIdle()
        rule.onNodeWithText("7%").assertIsDisplayed()
        rule.onNodeWithText(TestText.of(R.string.pack_progress_checking_pages, 5, 20)).assertIsDisplayed()

        rule.runOnIdle { PackTaskBus.publishPage(10, 20, PagePhase.Writing) }
        rule.waitForIdle()
        rule.onNodeWithText("65%").assertIsDisplayed()
        rule.onNodeWithText(TestText.of(R.string.pack_progress_pages, 10, 20)).assertIsDisplayed()

        rule.onNodeWithTag(TAG_TASK_CANCEL).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_PACK_PROGRESS_CANCEL_CONFIRM).performClick()
        rule.waitForIdle()
        assertTrue(token.isCancelled, "取消必须经 PackTaskBus 置位当前任务令牌")

        val report = ExecutionReport(
            kind = ExecKind.Package,
            entries = listOf(
                ExecEntry(volume.id, volume.cbzFileName, ExecOutcome.Succeeded, createdPath = "${volume.outputDir}/${volume.cbzFileName}"),
            ),
        )
        rule.runOnIdle { PackTaskBus.settle(PackTaskSettled.Done(report), token) }
        rule.waitUntil(timeoutMillis = 5_000) {
            rule.onAllNodesWithText(TestText.of(R.string.pack_progress_volumes, 0, 1))
                .fetchSemanticsNodes().isEmpty()
        }
        rule.onNodeWithTag(TAG_REPORT_PAGE).assertIsDisplayed()
        assertEquals(1, activityCount)
        assertEquals(1, mutatedCount)
        assertEquals(PackTaskState.Idle, PackTaskBus.state.value)
    }

    @Test
    fun `batch pack with foreground pack launcher enqueues ResumeCurrentScreen, mirrors bus progress, and consumes once`() {
        val v1 = sampleFolder("bp-fg-1", "Book_01", 20)
        val v2 = sampleFolder("bp-fg-2", "Book_02", 20)
        val volumes = comicVolumesFrom(listOf(v1, v2), "test", { false })
        var capturedRequest: PackTaskRequest? = null
        var activeToken: CancellationToken? = null
        var activityCount = 0
        var mutatedCount = 0
        val launcher = ForegroundPackLauncher(
            treeUri = "content://test/tree",
            rootDisplayName = "test",
            workspaceName = "test",
            ownerTag = "batch_pack",
            enqueue = { req ->
                capturedRequest = req
                activeToken = PackTaskBus.requestStartToken(req)
                activeToken != null
            },
        )

        rule.setContent {
            PixFoldTheme {
                BatchPackScreen(
                    volumes = volumes,
                    rootPath = "test",
                    packExecutor = null,
                    foregroundPackLauncher = launcher,
                    onVolumesChange = {},
                    onWorkspaceMutated = { mutatedCount++ },
                    onActivityRecorded = { kind, _ ->
                        if (kind == ActivityKind.Package) activityCount++
                    },
                    onBack = {},
                )
            }
        }
        rule.waitForIdle()

        rule.onNodeWithTag(TAG_PLAN_CONFIRM).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_CONFIRM_OK).performClick()
        rule.waitForIdle()

        val token = assertNotNull(activeToken)
        assertEquals("batch_pack", capturedRequest?.ownerTag)
        assertEquals(TaskNotificationTarget.ResumeCurrentScreen, capturedRequest?.returnTarget)
        rule.onNodeWithText(TestText.of(R.string.pack_progress_volumes, 0, 2)).assertIsDisplayed()

        rule.runOnIdle { PackTaskBus.publishPage(10, 20, PagePhase.Writing) }
        rule.waitForIdle()
        rule.onNodeWithText("32%").assertIsDisplayed()

        val report = ExecutionReport(
            kind = ExecKind.Package,
            entries = volumes.map { v ->
                ExecEntry(v.id, v.cbzFileName, ExecOutcome.Succeeded, createdPath = "${v.outputDir}/${v.cbzFileName}")
            },
        )
        rule.runOnIdle { PackTaskBus.settle(PackTaskSettled.Done(report), token) }
        rule.waitUntil(timeoutMillis = 5_000) {
            rule.onAllNodesWithText(TestText.of(R.string.pack_progress_volumes, 0, 2))
                .fetchSemanticsNodes().isEmpty()
        }
        rule.onNodeWithTag(TAG_REPORT_PAGE).assertIsDisplayed()
        assertEquals(1, activityCount)
        assertEquals(1, mutatedCount)
        assertEquals(PackTaskState.Idle, PackTaskBus.state.value)
    }

    private fun sampleFolder(id: String, name: String, pageCount: Int): ImageCollection = ImageCollection(
        id = id,
        name = name,
        rootDirName = name,
        seriesKey = "",
        seriesName = "",
        images = (1..pageCount).map { idx ->
            SourceItem(
                id = "$id-$idx",
                collectionId = id,
                dir = name,
                baseName = idx.toString().padStart(3, '0'),
                ext = "jpg",
                sizeBytes = 1024L,
                modifiedEpochMillis = 1_700_000_000_000L + idx,
                createdEpochMillis = null,
                seed = idx,
            )
        },
    )
}
