package com.cyanix.pixfold.domain.bench

import com.cyanix.pixfold.domain.model.ImageCollection
import com.cyanix.pixfold.domain.model.NameProposal
import com.cyanix.pixfold.domain.model.SourceItem
import com.cyanix.pixfold.domain.naming.OpStatus
import com.cyanix.pixfold.domain.naming.RenameOp
import com.cyanix.pixfold.domain.pack.CbzMetaUpdateOutcome
import com.cyanix.pixfold.domain.pack.UpdateFailure
import com.cyanix.pixfold.domain.plan.ExecEntry
import com.cyanix.pixfold.domain.plan.ExecKind
import com.cyanix.pixfold.domain.plan.ExecOutcome
import com.cyanix.pixfold.domain.plan.ExecutionReport
import com.cyanix.pixfold.domain.text.Msg
import com.cyanix.pixfold.domain.text.TextKey
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ActivityHistoryTest {

    @Test
    fun `appendActivityRecord sorts descending and caps at maxEntries`() {
        var list = emptyList<ActivityRecord>()
        for (i in 1..105) {
            val rec = sampleRecord("r-$i", ActivityKind.Rename, i * 1_000L, succeeded = 1, failed = 0)
            list = appendActivityRecord(list, rec)
        }
        assertEquals(MAX_ACTIVITY_RECORDS, list.size)
        assertEquals("r-105", list.first().id)
        assertEquals("r-6", list.last().id)

        // 插入较早时间戳也按倒序排在正确位置，且同 id 去重
        val replaced = sampleRecord("r-100", ActivityKind.Package, 200_000L, succeeded = 2, failed = 0)
        val after = appendActivityRecord(list, replaced)
        assertEquals(MAX_ACTIVITY_RECORDS, after.size)
        assertEquals("r-100", after.first().id)
        assertEquals(1, after.count { it.id == "r-100" })
    }

    @Test
    fun `filterActivityRecords separates undoable and failed records accurately`() {
        val renameOk = sampleRecord("ok", ActivityKind.Rename, 1000L, succeeded = 3, failed = 0)
        val packFailed = sampleRecord("fail-only", ActivityKind.Package, 2000L, succeeded = 0, failed = 2)
        val packMixed = sampleRecord("mixed", ActivityKind.Package, 3000L, succeeded = 1, failed = 1)
        val metaOk = sampleRecord("meta", ActivityKind.UpdateMetadata, 4000L, succeeded = 2, failed = 0)
        val all = listOf(metaOk, packMixed, packFailed, renameOk)

        assertEquals(listOf("meta", "mixed", "fail-only", "ok"), filterActivityRecords(all, ActivityFilter.All).map { it.id })
        assertEquals(listOf("mixed", "ok"), filterActivityRecords(all, ActivityFilter.Undoable).map { it.id })
        assertEquals(listOf("mixed", "fail-only"), filterActivityRecords(all, ActivityFilter.WithFailures).map { it.id })
    }

    @Test
    fun `UpdateMetadata is never undoable even with succeeded entries`() {
        val meta = sampleRecord("meta-1", ActivityKind.UpdateMetadata, 10_000L, succeeded = 5, failed = 0)
        assertFalse(meta.canUndo)

        val marked = markActivityUndone(listOf(meta), "meta-1", undoneCount = 5, nowEpochMs = 20_000L)
        assertFalse(marked.single().isUndone)
        assertFalse(marked.single().canUndo)
    }

    @Test
    fun `groupActivityByDay respects utc offset across midnight`() {
        // 2026-12-19 23:30:00Z -> UTC+8 is 2026-12-20 07:30:00
        val lateUtc = 1_797_723_000_000L
        // 2026-12-19 15:30:00Z -> UTC+8 is 2026-12-19 23:30:00
        val earlierUtc = lateUtc - 8 * 3_600_000L
        val r1 = sampleRecord("r-late", ActivityKind.Rename, lateUtc, succeeded = 1, failed = 0)
        val r2 = sampleRecord("r-early", ActivityKind.Rename, earlierUtc, succeeded = 1, failed = 0)

        val utcGroups = groupActivityByDay(listOf(r1, r2), utcOffsetMillis = 0L)
        assertEquals(1, utcGroups.size)

        val plus8Groups = groupActivityByDay(listOf(r1, r2), utcOffsetMillis = 8 * 3_600_000L)
        assertEquals(2, plus8Groups.size)
        assertEquals(listOf("r-late"), plus8Groups[0].records.map { it.id })
        assertEquals(listOf("r-early"), plus8Groups[1].records.map { it.id })
    }

    @Test
    fun `markActivityUndone disables future undo and keeps record visible`() {
        val rec = sampleRecord("r-1", ActivityKind.Rename, 1000L, succeeded = 3, failed = 0)
        assertTrue(rec.canUndo)

        val updated = markActivityUndone(listOf(rec), "r-1", undoneCount = 3, nowEpochMs = 5000L)
        assertEquals(1, updated.size)
        assertTrue(updated.single().isUndone)
        assertFalse(updated.single().canUndo)
        assertEquals(3, updated.single().undoneCount)
        assertTrue(filterActivityRecords(updated, ActivityFilter.Undoable).isEmpty())
    }

    @Test
    fun `failedEntriesOf and buildCbzUpdateReport preserve exact failed targets and invariants`() {
        val report = buildCbzUpdateReport(
            listOf(
                Triple("cbz-1", "Vol_01.cbz", CbzMetaUpdateOutcome.Updated(entryCount = 12, xmlBytes = 256)),
                Triple("cbz-2", "Vol_02.cbz", CbzMetaUpdateOutcome.Failed(UpdateFailure.ReadFailed, "io")),
            ),
        )
        assertEquals(ExecKind.Package, report.kind)
        assertEquals(1, report.succeededCount)
        assertEquals(1, report.failedCount)
        assertEquals("Vol_01.cbz", report.entries[0].createdPath)
        assertEquals(null, report.entries[1].createdPath)

        val record = createActivityRecord(
            id = "act-meta",
            kind = ActivityKind.UpdateMetadata,
            timestampEpochMs = 10_000L,
            workspaceName = "test",
            report = report,
        )
        val failed = failedEntriesOf(record)
        assertEquals(listOf("cbz-2"), failed.map { it.id })
        assertFalse(record.canUndo)
        assertTrue(record.canRetryFailed)
    }

    @Test
    fun `store sorting capping metadata fields and per-timestamp DST day grouping`() {
        val raw = (1..105).map { i -> sampleRecord("s-$i", ActivityKind.Rename, i * 1_000L, succeeded = 1, failed = 0) }
        val store = InMemoryActivityHistoryStore(raw)
        assertEquals(MAX_ACTIVITY_RECORDS, store.loadRecords().size)
        assertEquals("s-105", store.loadRecords().first().id)

        val extra = (1..110).map { i -> sampleRecord("t-$i", ActivityKind.Package, i * 500L, succeeded = 2, failed = 1) }
        store.saveRecords(extra)
        assertEquals(MAX_ACTIVITY_RECORDS, store.loadRecords().size)
        assertEquals("t-110", store.loadRecords().first().id)

        assertTrue(appendActivityRecord(store.loadRecords(), raw.first(), maxEntries = 0).isEmpty())
        assertEquals(1, appendActivityRecord(store.loadRecords(), raw.first(), maxEntries = 1).size)

        val rec = createActivityRecord(
            id = "dst-1",
            kind = ActivityKind.Rename,
            timestampEpochMs = 1_797_723_000_000L,
            workspaceName = "MainWS",
            report = ExecutionReport(
                entries = listOf(
                    ExecEntry("e1", "a", ExecOutcome.Succeeded, createdPath = "a2"),
                    ExecEntry("e2", "b", ExecOutcome.Skipped),
                    ExecEntry("e3", "c", ExecOutcome.Failed, reason = Msg(TextKey.OutcomeFailed)),
                ),
                kind = ExecKind.Rename,
            ),
            retriedFromId = "orig-1",
            workspaceTreeUri = "content://ws/main",
        )
        assertEquals("MainWS", rec.workspaceName)
        assertEquals("orig-1", rec.retriedFromId)
        assertEquals("content://ws/main", rec.workspaceTreeUri)
        assertEquals(1, rec.succeededCount)
        assertEquals(1, rec.skippedCount)
        assertEquals(1, rec.failedCount)

        val undone = markActivityUndone(listOf(rec), "dst-1", undoneCount = 1, nowEpochMs = 99_999L).single()
        assertEquals(99_999L, undone.undoneAtEpochMs)

        // 空列表分日
        assertTrue(groupActivityByDay(emptyList(), 0L).isEmpty())

        // 跨夏令时：同一天内晚一条 UTC+2，早一条 UTC+1，用按时间戳偏移分日
        val tBase = 1_797_723_000_000L // 2026-12-19 23:30 UTC
        val rDstA = sampleRecord("dst-a", ActivityKind.Rename, tBase, 1, 0)
        val rDstB = sampleRecord("dst-b", ActivityKind.Rename, tBase - 1_800_000L, 1, 0)
        val groups = groupActivityByDay(listOf(rDstB, rDstA)) { ts ->
            if (ts == tBase) 2 * 3_600_000L else 0L
        }
        assertEquals(2, groups.size)
        assertTrue(groups[0].epochDay > groups[1].epochDay)
        assertEquals(listOf("dst-a"), groups[0].records.map { it.id })
        assertEquals(listOf("dst-b"), groups[1].records.map { it.id })
    }

    @Test
    fun `cancelled CBZ update report is recorded as skipped instead of failed`() {
        val report = buildCbzUpdateReport(
            listOf(
                Triple("cbz-1", "Big.cbz", CbzMetaUpdateOutcome.Failed(UpdateFailure.Cancelled)),
            ),
        )
        assertEquals(0, report.failedCount)
        assertEquals(1, report.skippedCount)
        assertEquals(0, report.succeededCount)
        assertEquals(ExecOutcome.Skipped, report.entries.single().outcome)

        val record = createActivityRecord(
            id = "act-cancel",
            kind = ActivityKind.UpdateMetadata,
            timestampEpochMs = 20_000L,
            workspaceName = "test",
            report = report,
        )
        assertFalse(record.canRetryFailed, "取消的元数据更新不得提供重试失败项")
        assertEquals(1, record.cancelledCount)
        assertTrue(record.isCancelledRun)
        assertTrue(filterActivityRecords(listOf(record), ActivityFilter.WithFailures).isEmpty())

        // 真实失败理由保留特定 TextKey（而非退回通用 OutcomeFailed）
        val readFail = buildCbzUpdateReport(
            listOf(Triple("cbz-2", "Bad.cbz", CbzMetaUpdateOutcome.Failed(UpdateFailure.ReadFailed))),
        )
        assertEquals(TextKey.UpdateFailReadFailed, readFail.entries.single().reason?.key)
    }

    @Test
    fun `buildRetryRenameOps preserves intendedTarget, skips collisions, and falls back for legacy entries`() {
        val itemB = SourceItem("b", "c1", "r8_s6_retry_test", "b", "jpg", 10L, 1L, null, 1, uri = "content://b")
        val item001 = SourceItem("a", "c1", "r8_s6_retry_test", "r8_s6_retry_test_001", "jpg", 10L, 2L, null, 2, uri = "content://a")
        val itemC = SourceItem("c", "c1", "r8_s6_retry_test", "c", "jpg", 10L, 3L, null, 3, uri = "content://c")
        val itemD = SourceItem("d", "c1", "r8_s6_retry_test", "d", "jpg", 10L, 4L, null, 4, uri = "content://d")
        val col = ImageCollection(
            id = "c1",
            name = "r8_s6_retry_test",
            rootDirName = "r8_s6_retry_test",
            images = listOf(itemB, item001, itemC, itemD),
        )
        val fallback = listOf(
            RenameOp(NameProposal(itemB, "r8_s6_retry_test_001.jpg"), OpStatus.Ok, null),
            RenameOp(NameProposal(itemD, "fallback_004.jpg"), OpStatus.Ok, null),
        )
        val failedEntries = listOf(
            ExecEntry(
                id = "b",
                label = "b.jpg",
                outcome = ExecOutcome.Failed,
                reason = Msg(TextKey.RenameFailIo),
                intendedTarget = "r8_s6_retry_test_002.jpg",
            ),
            ExecEntry(
                id = "c",
                label = "c.jpg",
                outcome = ExecOutcome.Failed,
                reason = Msg(TextKey.RenameFailIo),
                intendedTarget = "r8_s6_retry_test_001.jpg",
            ),
            ExecEntry(
                id = "d",
                label = "d.jpg",
                outcome = ExecOutcome.Failed,
                reason = Msg(TextKey.RenameFailIo),
                intendedTarget = null,
            ),
        )

        val retryOps = buildRetryRenameOps(listOf(col), failedEntries, fallback)

        assertEquals(3, retryOps.size)
        assertEquals("r8_s6_retry_test_002.jpg", retryOps[0].finalName)
        assertEquals(OpStatus.Ok, retryOps[0].status)
        assertEquals("r8_s6_retry_test_001.jpg", retryOps[1].finalName)
        assertEquals(OpStatus.Skipped, retryOps[1].status, "同目录已有同名文件时应跳过，避免 SAF 自动改名 (1)")
        assertEquals("fallback_004.jpg", retryOps[2].finalName)
        assertEquals(OpStatus.Ok, retryOps[2].status)
    }

    private fun sampleRecord(
        id: String,
        kind: ActivityKind,
        timestampEpochMs: Long,
        succeeded: Int,
        failed: Int,
    ): ActivityRecord {
        val entries = buildList {
            repeat(succeeded) { i ->
                add(
                    ExecEntry(
                        id = "$id-ok-$i",
                        label = "ok_$i.jpg",
                        outcome = ExecOutcome.Succeeded,
                        createdPath = "new_$i.jpg",
                        originalPath = "ok_$i.jpg",
                    ),
                )
            }
            repeat(failed) { i ->
                add(
                    ExecEntry(
                        id = "$id-fail-$i",
                        label = "fail_$i.jpg",
                        outcome = ExecOutcome.Failed,
                        reason = Msg(TextKey.OutcomeFailed),
                    ),
                )
            }
        }
        return createActivityRecord(
            id = id,
            kind = kind,
            timestampEpochMs = timestampEpochMs,
            workspaceName = "test",
            report = ExecutionReport(
                entries = entries,
                kind = if (kind == ActivityKind.Rename) ExecKind.Rename else ExecKind.Package,
            ),
        )
    }
}
