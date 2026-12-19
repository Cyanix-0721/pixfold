package com.cyanix.pixfold.domain.bench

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
