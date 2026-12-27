package com.cyanix.pixfold.ui.bench

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.core.content.edit
import androidx.test.core.app.ApplicationProvider
import com.cyanix.pixfold.PixFoldApp
import com.cyanix.pixfold.R
import com.cyanix.pixfold.ReadyWorkspaceSource
import com.cyanix.pixfold.TestText
import com.cyanix.pixfold.data.SharedPrefsActivityHistoryStore
import com.cyanix.pixfold.domain.bench.ActivityKind
import com.cyanix.pixfold.domain.bench.ActivityRecord
import com.cyanix.pixfold.domain.bench.InMemoryActivityHistoryStore
import com.cyanix.pixfold.domain.bench.InMemoryNamingTemplateStore
import com.cyanix.pixfold.domain.bench.MAX_ACTIVITY_RECORDS
import com.cyanix.pixfold.domain.bench.appendActivityRecord
import com.cyanix.pixfold.domain.bench.buildCbzUpdateReport
import com.cyanix.pixfold.domain.bench.createActivityRecord
import com.cyanix.pixfold.domain.bench.failedEntriesOf
import com.cyanix.pixfold.domain.bench.markActivityUndone
import com.cyanix.pixfold.domain.pack.CbzMetaUpdateOutcome
import com.cyanix.pixfold.domain.pack.UpdateFailure
import com.cyanix.pixfold.domain.model.ImageCollection
import com.cyanix.pixfold.domain.model.SourceItem
import com.cyanix.pixfold.domain.plan.ExecEntry
import com.cyanix.pixfold.domain.plan.ExecKind
import com.cyanix.pixfold.domain.plan.ExecOutcome
import com.cyanix.pixfold.domain.plan.ExecutionReport
import com.cyanix.pixfold.domain.text.Msg
import com.cyanix.pixfold.domain.text.TextKey
import com.cyanix.pixfold.ui.organize.TAG_A_PLAN_CONFIRM
import com.cyanix.pixfold.ui.plan.TAG_CONFIRM_OK
import com.cyanix.pixfold.ui.plan.TAG_REPORT_UNDO
import com.cyanix.pixfold.ui.theme.PixFoldTheme
import kotlinx.coroutines.CompletableDeferred
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * S6 活动中心（历史 / 筛选 / 报告 / 撤销 / 仅重试失败项 / 持久化 / 端到端 Snackbar）UI 测试。
 *
 * 不加 `@GraphicsMode(NATIVE)`，避免污染同进程 classloader。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w361dp-h794dp-560dpi")
class S6ActivityCenterTest {

    @get:Rule
    val rule = createComposeRule()

    @Test
    fun `empty history renders empty state card`() {
        rule.setContent {
            PixFoldTheme {
                ActivityCenterScreen(
                    records = emptyList(),
                    onBack = {},
                    onUndoRecord = { _, _ -> Msg(TextKey.UndoNothing) },
                    onRetryFailed = { null },
                )
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_ACTIVITY_EMPTY).assertIsDisplayed()
        rule.onNodeWithText(TestText.of(R.string.activity_empty_title)).assertIsDisplayed()
    }

    @Test
    fun `filter chips separate undoable and failed records accurately`() {
        val rename = sampleRenameRecord("r-rename", succeeded = 3, failed = 0)
        val metaFail = sampleMetaFailRecord("r-meta-fail")
        val packSkipped = createActivityRecord(
            id = "r-pack-skip",
            kind = ActivityKind.Package,
            timestampEpochMs = 1_797_700_000_000L - 5000L,
            workspaceName = "test",
            report = ExecutionReport(
                kind = ExecKind.Package,
                entries = listOf(ExecEntry("s1", "Vol.cbz", ExecOutcome.Skipped, reason = Msg(TextKey.OutcomeSkipped))),
            ),
        )

        rule.setContent {
            PixFoldTheme {
                ActivityCenterScreen(
                    records = listOf(metaFail, rename, packSkipped),
                    onBack = {},
                    onUndoRecord = { _, _ -> Msg(TextKey.UndoNothing) },
                    onRetryFailed = { null },
                )
            }
        }
        rule.waitForIdle()

        rule.onNodeWithTag(activityRowTag("r-rename")).assertIsDisplayed()
        rule.onNodeWithTag(activityRowTag("r-meta-fail")).assertIsDisplayed()
        rule.onNodeWithTag(activityRowTag("r-pack-skip")).assertIsDisplayed()

        rule.onNodeWithTag(TAG_ACTIVITY_FILTER_UNDOABLE).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(activityRowTag("r-rename")).assertIsDisplayed()
        rule.onAllNodesWithTag(activityRowTag("r-meta-fail")).assertCountEquals(0)
        rule.onAllNodesWithTag(activityRowTag("r-pack-skip")).assertCountEquals(0)

        rule.onNodeWithTag(TAG_ACTIVITY_FILTER_FAILED).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(activityRowTag("r-meta-fail")).assertIsDisplayed()
        rule.onAllNodesWithTag(activityRowTag("r-rename")).assertCountEquals(0)
        rule.onAllNodesWithTag(activityRowTag("r-pack-skip")).assertCountEquals(0)
    }

    @Test
    fun `opening rename report allows undo once and disables repeated undo`() {
        var records by mutableStateOf(listOf(sampleRenameRecord("r-undo", succeeded = 2, failed = 0)))

        rule.setContent {
            PixFoldTheme {
                ActivityCenterScreen(
                    records = records,
                    onBack = {},
                    onUndoRecord = { target, _ ->
                        records = markActivityUndone(records, target.id, target.succeededCount, 9999L)
                        Msg(TextKey.UndoRecorded, listOf(target.succeededCount))
                    },
                    onRetryFailed = { null },
                )
            }
        }
        rule.waitForIdle()

        rule.onNodeWithTag(activityRowTag("r-undo")).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_ACTIVITY_DETAIL_ROOT).assertIsDisplayed()
        rule.onNodeWithTag(TAG_REPORT_UNDO).assertIsEnabled().performClick()
        rule.waitForIdle()

        rule.onNodeWithTag(TAG_ACTIVITY_UNDONE_BANNER).assertIsDisplayed()
        rule.onNodeWithTag(TAG_REPORT_UNDO).assertIsNotEnabled()
        assertTrue(records.single().isUndone)
    }

    @Test
    fun `retry failed runs only failed entries and creates a new record keeping original`() {
        val original = sampleMetaFailRecord("r-orig")
        var records by mutableStateOf(listOf(original))
        var retriedIds: List<String> = emptyList()

        rule.setContent {
            PixFoldTheme {
                ActivityCenterScreen(
                    records = records,
                    initialRecordId = original.id,
                    onBack = {},
                    onUndoRecord = { _, _ -> Msg(TextKey.UndoNothing) },
                    onRetryFailed = { target ->
                        retriedIds = failedEntriesOf(target).map { it.id }
                        val created = createActivityRecord(
                            id = "r-retried",
                            kind = target.kind,
                            timestampEpochMs = target.timestampEpochMs + 10_000L,
                            workspaceName = target.workspaceName,
                            report = ExecutionReport(
                                kind = ExecKind.Package,
                                entries = retriedIds.map { id ->
                                    ExecEntry(id, "Vol_02.cbz", ExecOutcome.Succeeded, createdPath = "Vol_02.cbz")
                                },
                            ),
                            retriedFromId = target.id,
                        )
                        records = appendActivityRecord(records, created)
                        created
                    },
                )
            }
        }
        rule.waitForIdle()

        // UpdateMetadata 不可撤销且显示精准报告标题
        rule.onNodeWithText(TestText.of(R.string.activity_report_title_update_meta)).assertIsDisplayed()
        rule.onNodeWithTag(TAG_REPORT_UNDO).assertIsNotEnabled()

        rule.onNodeWithTag(TAG_ACTIVITY_RETRY_FAILED).assertIsDisplayed().performClick()
        rule.waitForIdle()

        assertEquals(listOf("v-fail"), retriedIds)
        assertEquals(2, records.size)
        assertEquals("r-orig", records.first { it.id == "r-retried" }.retriedFromId)
        rule.onAllNodesWithTag(TAG_ACTIVITY_RETRY_FAILED).assertCountEquals(0)
    }

    @Test
    fun `shared prefs activity history store roundtrips, caps records, and handles corrupt json`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("pixfold_activity_history", Context.MODE_PRIVATE)
        prefs.edit(commit = true) { clear() }

        val store = SharedPrefsActivityHistoryStore(context)
        val recs = (1..105).map { i ->
            createActivityRecord(
                id = "sp-$i",
                kind = if (i % 2 == 0) ActivityKind.Rename else ActivityKind.Package,
                timestampEpochMs = 1_700_000_000_000L + i * 1_000L,
                workspaceName = "ws",
                report = ExecutionReport(
                    kind = if (i % 2 == 0) ExecKind.Rename else ExecKind.Package,
                    entries = listOf(
                        ExecEntry(
                            id = "e-$i",
                            label = "f_$i.jpg",
                            outcome = ExecOutcome.Succeeded,
                            createdPath = "n_$i.jpg",
                            originalPath = "f_$i.jpg",
                            uri = "content://test/$i",
                        ),
                    ),
                ),
            )
        }
        store.saveRecords(recs)
        val loaded = store.loadRecords()
        assertEquals(MAX_ACTIVITY_RECORDS, loaded.size)
        assertEquals("sp-105", loaded.first().id)
        assertEquals("content://test/105", loaded.first().report.entries.single().uri)

        prefs.edit(commit = true) { putString("records_v1", "{bad-json") }
        assertTrue(store.loadRecords().isEmpty())
    }

    @Test
    fun `pixfold app records batch rename run, shows snackbar, and opens activity report`() {
        val col = ImageCollection(
            id = "s6-col-1",
            name = "Series_01",
            rootDirName = "Series_01",
            seriesKey = "Author/Series",
            seriesName = "Series",
            images = (1..2).map { idx ->
                SourceItem(
                    id = "s6-img-$idx",
                    collectionId = "s6-col-1",
                    dir = "Author/Series/Series_01",
                    baseName = "IMG_0$idx",
                    ext = "jpg",
                    sizeBytes = 1024L,
                    modifiedEpochMillis = 1_734_600_000_000L + idx * 1_000L,
                    createdEpochMillis = null,
                    seed = idx,
                )
            },
        )
        val historyStore = InMemoryActivityHistoryStore()
        rule.setContent {
            PixFoldApp(
                workspaceSource = ReadyWorkspaceSource(collections = listOf(col)),
                namingTemplateStore = InMemoryNamingTemplateStore(),
                activityHistoryStore = historyStore,
            )
        }
        rule.waitForIdle()

        rule.onNodeWithTag(TAG_TRIAGE_CONFIRM_ALL).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(shelfCardMenuTag(col.id)).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(TestText.of(R.string.shelf_menu_rename)).performClick()
        rule.waitForIdle()

        rule.onNodeWithTag(TAG_RENAME_DESK_PREVIEW).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_A_PLAN_CONFIRM).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_CONFIRM_OK).performClick()
        rule.waitForIdle()

        assertEquals(1, historyStore.loadRecords().size)
        rule.onNodeWithTag(TAG_ACTIVITY_SNACKBAR).assertIsDisplayed()
        rule.onNodeWithText(TestText.of(R.string.activity_snackbar_view)).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_ACTIVITY_DETAIL_ROOT).assertIsDisplayed()
    }

    @Test
    fun `shared prefs store roundtrips workspaceTreeUri and drops reason when arg fails parsing`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("pixfold_activity_history", Context.MODE_PRIVATE)
        prefs.edit(commit = true) { clear() }

        val store = SharedPrefsActivityHistoryStore(context)
        val rec = createActivityRecord(
            id = "ws-rec",
            kind = ActivityKind.Rename,
            timestampEpochMs = 1_797_700_000_000L,
            workspaceName = "ws",
            workspaceTreeUri = "content://tree/workspace-1",
            report = ExecutionReport(
                kind = ExecKind.Rename,
                entries = listOf(
                    ExecEntry("e1", "a.jpg", ExecOutcome.Succeeded, createdPath = "001.jpg"),
                    ExecEntry("e2", "b.jpg", ExecOutcome.Failed, reason = Msg(TextKey.RenameFailIo), intendedTarget = "002.jpg"),
                ),
            ),
        )
        store.saveRecords(listOf(rec))
        val roundTripped = store.loadRecords().single()
        assertEquals("content://tree/workspace-1", roundTripped.workspaceTreeUri)
        assertEquals("002.jpg", roundTripped.report.entries[1].intendedTarget)

        // 注入损坏 reasonArgs（type=int, value=not_an_int）→ reason 整体置 null 而非静默丢参
        val corruptJson = """
            [{"id":"bad-arg","kind":"Rename","timestampEpochMs":1797700000000,"workspaceName":"ws",
              "workspaceTreeUri":"content://tree/w1","reportKind":"Rename",
              "entries":[{"id":"e1","label":"a.jpg","outcome":"Failed","reasonKey":"OutcomeFailed",
                "reasonArgs":[{"type":"int","value":"not_an_int"}]}]}]
        """.trimIndent()
        prefs.edit(commit = true) { putString("records_v1", corruptJson) }
        val decoded = store.loadRecords().single()
        assertEquals("content://tree/w1", decoded.workspaceTreeUri)
        assertNull(decoded.report.entries.single().reason, "任意 reasonArg 解析失败时应整体丢弃 reason")
    }

    @Test
    fun `pixfold app refuses cross workspace retry and keeps unapplied mock undo unmarked`() {
        val col = ImageCollection(
            id = "s6-x-1",
            name = "Book_01",
            rootDirName = "Book_01",
            seriesKey = "",
            seriesName = "",
            images = listOf(
                SourceItem("s6-x-img-1", "s6-x-1", "Book_01", "IMG_01", "jpg", 1024L, 1_734_600_000_000L, null, 1),
            ),
        )
        val crossWsFail = createActivityRecord(
            id = "r-cross-ws",
            kind = ActivityKind.Rename,
            timestampEpochMs = 1_797_700_000_000L,
            workspaceName = "other-ws",
            workspaceTreeUri = "content://other/workspace",
            report = ExecutionReport(
                kind = ExecKind.Rename,
                entries = listOf(
                    ExecEntry("s6-x-img-1", "IMG_01.jpg", ExecOutcome.Succeeded, createdPath = "001.jpg", originalPath = "IMG_01.jpg"),
                    ExecEntry("s6-x-img-2", "IMG_02.jpg", ExecOutcome.Failed, reason = Msg(TextKey.OutcomeFailed)),
                ),
            ),
        )
        val historyStore = InMemoryActivityHistoryStore(listOf(crossWsFail))
        rule.setContent {
            PixFoldApp(
                workspaceSource = ReadyWorkspaceSource(collections = listOf(col)),
                namingTemplateStore = InMemoryNamingTemplateStore(),
                activityHistoryStore = historyStore,
            )
        }
        rule.waitForIdle()

        rule.onNodeWithTag(TAG_BENCH_ACTIVITY).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(activityRowTag("r-cross-ws")).performClick()
        rule.waitForIdle()

        // 跨工作区重试必须被拒绝并提示不可重试，不新增记录
        rule.onNodeWithTag(TAG_ACTIVITY_RETRY_FAILED).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(TestText.of(R.string.activity_retry_unavailable)).assertIsDisplayed()
        assertEquals(1, historyStore.loadRecords().size)

        // mock undo 未真正执行（applied = false）不得持久化标成已撤销
        rule.onNodeWithTag(TAG_REPORT_UNDO).performClick()
        rule.waitForIdle()
        assertFalse(historyStore.loadRecords().single().isUndone)
        rule.onAllNodesWithTag(TAG_ACTIVITY_UNDONE_BANNER).assertCountEquals(0)
    }

    @Test
    fun `activity center mutually excludes undo and retry and skips stale focus yank`() {
        val original = createActivityRecord(
            id = "r-mix",
            kind = ActivityKind.Rename,
            timestampEpochMs = 1_797_700_000_000L,
            workspaceName = "test",
            report = ExecutionReport(
                kind = ExecKind.Rename,
                entries = listOf(
                    ExecEntry("ok-1", "a.jpg", ExecOutcome.Succeeded, createdPath = "001.jpg", originalPath = "a.jpg"),
                    ExecEntry("fail-1", "b.jpg", ExecOutcome.Failed, reason = Msg(TextKey.OutcomeFailed)),
                ),
            ),
        )
        val retryGate = CompletableDeferred<ActivityRecord?>()
        val undoGate = CompletableDeferred<Msg>()

        rule.setContent {
            PixFoldTheme {
                ActivityCenterScreen(
                    records = listOf(original),
                    initialRecordId = original.id,
                    onBack = {},
                    onUndoRecord = { _, _ -> undoGate.await() },
                    onRetryFailed = { retryGate.await() },
                )
            }
        }
        rule.waitForIdle()

        // 触发 Retry → Undo 必须禁用；期间返回列表后再完成 Retry，不得把焦点抢回详情页。
        rule.onNodeWithTag(TAG_ACTIVITY_RETRY_FAILED).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_REPORT_UNDO).assertIsNotEnabled()
        rule.onNodeWithTag(TAG_ACTIVITY_RETRY_FAILED).assertIsNotEnabled()

        rule.activityRule_backOrTopBar()
        rule.waitForIdle()
        retryGate.complete(
            createActivityRecord(
                id = "r-new",
                kind = ActivityKind.Rename,
                timestampEpochMs = 1_797_700_020_000L,
                workspaceName = "test",
                report = ExecutionReport(kind = ExecKind.Rename, entries = emptyList()),
            ),
        )
        rule.waitForIdle()
        rule.onAllNodesWithTag(TAG_ACTIVITY_DETAIL_ROOT).assertCountEquals(0)
        undoGate.complete(Msg(TextKey.UndoNothing))
    }

    @Test
    fun `cancelled update metadata activity shows cancelled count and hides retry action`() {
        val cancelled = createActivityRecord(
            id = "r-cancelled-meta",
            kind = ActivityKind.UpdateMetadata,
            timestampEpochMs = 1_797_700_050_000L,
            workspaceName = "test",
            report = buildCbzUpdateReport(
                listOf(Triple("cbz-big", "Big.cbz", CbzMetaUpdateOutcome.Failed(UpdateFailure.Cancelled))),
            ),
        )

        rule.setContent {
            PixFoldTheme {
                ActivityCenterScreen(
                    records = listOf(cancelled),
                    onBack = {},
                    onUndoRecord = { _, _ -> Msg(TextKey.UndoNothing) },
                    onRetryFailed = { null },
                )
            }
        }
        rule.waitForIdle()

        rule.onNodeWithText(TestText.of(R.string.activity_counts_ok_cancelled, 0, 1)).assertIsDisplayed()
        rule.onNodeWithText(TestText.of(R.string.activity_action_view_report)).assertIsDisplayed()
        rule.onAllNodesWithText(TestText.of(R.string.activity_counts_ok_fail, 0, 1)).assertCountEquals(0)
        rule.onAllNodesWithText(TestText.of(R.string.activity_action_retry_short, 1)).assertCountEquals(0)
        rule.onNodeWithTag(activityRowTag("r-cancelled-meta")).performClick()
        rule.waitForIdle()
        rule.onAllNodesWithTag(TAG_ACTIVITY_RETRY_FAILED).assertCountEquals(0)
    }

    private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.activityRule_backOrTopBar() {
        onAllNodesWithContentDescription(TestText.of(R.string.common_back))[0].performClick()
    }
}

private fun sampleRenameRecord(id: String, succeeded: Int, failed: Int): ActivityRecord {
    val entries = buildList {
        repeat(succeeded) { i ->
            add(ExecEntry("$id-ok-$i", "old_$i.jpg", ExecOutcome.Succeeded, createdPath = "new_$i.jpg", originalPath = "old_$i.jpg"))
        }
        repeat(failed) { i ->
            add(ExecEntry("$id-fail-$i", "fail_$i.jpg", ExecOutcome.Failed, reason = Msg(TextKey.OutcomeFailed)))
        }
    }
    return createActivityRecord(
        id = id,
        kind = ActivityKind.Rename,
        timestampEpochMs = 1_797_700_000_000L,
        workspaceName = "test",
        report = ExecutionReport(entries = entries, kind = ExecKind.Rename),
    )
}

private fun sampleMetaFailRecord(id: String): ActivityRecord = createActivityRecord(
    id = id,
    kind = ActivityKind.UpdateMetadata,
    timestampEpochMs = 1_797_700_010_000L,
    workspaceName = "test",
    report = ExecutionReport(
        kind = ExecKind.Package,
        entries = listOf(
            ExecEntry("v-ok", "Vol_01.cbz", ExecOutcome.Succeeded, createdPath = "Vol_01.cbz"),
            ExecEntry("v-fail", "Vol_02.cbz", ExecOutcome.Failed, reason = Msg(TextKey.OutcomeFailed)),
        ),
    ),
)
