package com.cyanix.pixfold.data

import android.content.Context
import androidx.core.content.edit
import androidx.test.core.app.ApplicationProvider
import com.cyanix.pixfold.domain.bench.ActivityKind
import com.cyanix.pixfold.domain.bench.ActivityRecord
import com.cyanix.pixfold.domain.bench.MAX_ACTIVITY_RECORDS
import com.cyanix.pixfold.domain.plan.ExecEntry
import com.cyanix.pixfold.domain.plan.ExecKind
import com.cyanix.pixfold.domain.plan.ExecOutcome
import com.cyanix.pixfold.domain.plan.ExecutionReport
import com.cyanix.pixfold.domain.text.Msg
import com.cyanix.pixfold.domain.text.TextKey
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * [SharedPrefsActivityHistoryStore] 独立持久化测试：
 * 覆盖往返保真（含 `Int`/`Long`/`String` 参数）、排序与 [MAX_ACTIVITY_RECORDS] 裁剪、
 * 未知字段前向兼容，以及损坏 JSON / 单条坏记录 / 单行坏 entry 的隔离恢复。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SharedPrefsActivityHistoryStoreTest {

    private companion object {
        const val PREFS_NAME = "pixfold_activity_history"
        const val KEY_RECORDS = "records_v1"
    }

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        prefs().edit(commit = true) { clear() }
    }

    private fun prefs() = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun store() = SharedPrefsActivityHistoryStore(context)

    private fun sampleRecord(
        id: String,
        timestampEpochMs: Long,
        entries: List<ExecEntry> = emptyList(),
    ) = ActivityRecord(
        id = id,
        kind = ActivityKind.Package,
        timestampEpochMs = timestampEpochMs,
        workspaceName = "test",
        workspaceTreeUri = "content://test/tree",
        report = ExecutionReport(entries = entries, kind = ExecKind.Package),
        undoneCount = 1,
        undoneAtEpochMs = timestampEpochMs + 10L,
        retriedFromId = "prev-id",
    )

    @Test
    fun `missing prefs returns empty list`() {
        assertTrue(store().loadRecords().isEmpty())
    }

    @Test
    fun `round trips full record with typed msg args and paths`() {
        val failedEntry = ExecEntry(
            id = "e1",
            label = "Vol 01.cbz",
            outcome = ExecOutcome.Failed,
            reason = Msg(TextKey.UndoNothing, listOf(42, 9_000_000_000L, "detail")),
        )
        val okEntry = ExecEntry(
            id = "e2",
            label = "Vol 02.cbz",
            outcome = ExecOutcome.Succeeded,
            createdPath = "out/Vol 02.cbz",
            originalPath = "src/Vol 02",
            uri = "content://test/doc/2",
        )
        val record = sampleRecord("rec-1", timestampEpochMs = 1_734_500_000_000L, entries = listOf(failedEntry, okEntry))

        store().saveRecords(listOf(record))
        val loaded = store().loadRecords()

        assertEquals(1, loaded.size)
        val got = loaded.single()
        assertEquals(record.id, got.id)
        assertEquals(record.kind, got.kind)
        assertEquals(record.timestampEpochMs, got.timestampEpochMs)
        assertEquals(record.workspaceName, got.workspaceName)
        assertEquals(record.workspaceTreeUri, got.workspaceTreeUri)
        assertEquals(record.undoneCount, got.undoneCount)
        assertEquals(record.undoneAtEpochMs, got.undoneAtEpochMs)
        assertEquals(record.retriedFromId, got.retriedFromId)
        assertEquals(record.report.kind, got.report.kind)

        val gotFailed = got.report.entries[0]
        assertEquals(failedEntry.id, gotFailed.id)
        assertEquals(failedEntry.label, gotFailed.label)
        assertEquals(failedEntry.outcome, gotFailed.outcome)
        assertNull(gotFailed.createdPath)
        assertNull(gotFailed.originalPath)
        assertEquals(TextKey.UndoNothing, gotFailed.reason?.key)
        assertEquals(listOf<Any>(42, 9_000_000_000L, "detail"), gotFailed.reason?.args)

        val gotOk = got.report.entries[1]
        assertEquals(okEntry.id, gotOk.id)
        assertEquals(okEntry.createdPath, gotOk.createdPath)
        assertEquals(okEntry.originalPath, gotOk.originalPath)
        assertEquals(okEntry.uri, gotOk.uri)
    }

    @Test
    fun `sorts descending and caps to MAX_ACTIVITY_RECORDS on save`() {
        val total = MAX_ACTIVITY_RECORDS + 15
        val records = (1..total).map { idx -> sampleRecord("r-$idx", timestampEpochMs = idx.toLong()) }

        store().saveRecords(records)
        val loaded = store().loadRecords()

        assertEquals(MAX_ACTIVITY_RECORDS, loaded.size)
        assertEquals("r-$total", loaded.first().id)
        assertEquals("r-${total - MAX_ACTIVITY_RECORDS + 1}", loaded.last().id)
    }

    @Test
    fun `corrupt json falls back safely to empty list`() {
        prefs().edit(commit = true) { putString(KEY_RECORDS, "{not-valid-json") }
        assertTrue(store().loadRecords().isEmpty())

        prefs().edit(commit = true) { putString(KEY_RECORDS, "") }
        assertTrue(store().loadRecords().isEmpty())
    }

    @Test
    fun `skips malformed records and entries without losing valid siblings`() {
        val raw = """
            [
              {"id":"","kind":"Package","timestampEpochMs":50,"reportKind":"Package","entries":[]},
              {"id":"bad-kind","kind":"UnknownKind","timestampEpochMs":40,"reportKind":"Package","entries":[]},
              {"id":"bad-report-kind","kind":"Package","timestampEpochMs":30,"reportKind":"UnknownExec","entries":[]},
              {
                "id":"good",
                "kind":"Rename",
                "timestampEpochMs":20,
                "reportKind":"Rename",
                "unknownFutureField":true,
                "entries":[
                  {"id":"bad-entry","label":"bad","outcome":"NoSuchOutcome"},
                  {"id":"bad-key","label":"k","outcome":"Skipped","reasonKey":"NoSuchTextKey","reasonArgs":[]},
                  {"id":"bad-int","label":"i","outcome":"Failed","reasonKey":"UndoNothing","reasonArgs":[{"type":"int","value":"NaN"}]},
                  {"id":"bad-long","label":"l","outcome":"Failed","reasonKey":"UndoNothing","reasonArgs":[{"type":"long","value":"NaN"}]},
                  {"id":"other-type","label":"o","outcome":"Failed","reasonKey":"UndoNothing","reasonArgs":[{"type":"custom","value":"abc"}]}
                ]
              }
            ]
        """.trimIndent()
        prefs().edit(commit = true) { putString(KEY_RECORDS, raw) }

        val loaded = store().loadRecords()
        assertEquals(1, loaded.size)
        val got = loaded.single()
        assertEquals("good", got.id)
        assertEquals(ActivityKind.Rename, got.kind)
        assertEquals(ExecKind.Rename, got.report.kind)

        // bad-entry dropped; 4 valid entries preserved
        assertEquals(listOf("bad-key", "bad-int", "bad-long", "other-type"), got.report.entries.map { it.id })
        assertNull(got.report.entries[0].reason)
        assertNull(got.report.entries[1].reason)
        assertNull(got.report.entries[2].reason)
        assertEquals(Msg(TextKey.UndoNothing, listOf("abc")), got.report.entries[3].reason)
    }

    @Test
    fun `load also sorts descending and caps oversize stored array`() {
        val total = MAX_ACTIVITY_RECORDS + 5
        val jsonRows = (1..total).joinToString(",") { i ->
            """{"id":"x-$i","kind":"Package","timestampEpochMs":$i,"reportKind":"Package","entries":[]}"""
        }
        prefs().edit(commit = true) { putString(KEY_RECORDS, "[$jsonRows]") }

        val loaded = store().loadRecords()
        assertEquals(MAX_ACTIVITY_RECORDS, loaded.size)
        assertEquals("x-$total", loaded.first().id)
        assertEquals("x-${total - MAX_ACTIVITY_RECORDS + 1}", loaded.last().id)
    }

    @Test
    fun `caps entries per record prioritizing Failed then Skipped then Succeeded while preserving plan order`() {
        val failedIndices = setOf(10, 80, 150, 260, 340)
        val skippedIndices = setOf(20, 90, 200, 310, 345)
        val entries = (0 until 350).map { i ->
            when (i) {
                in failedIndices -> ExecEntry(
                    id = "e-$i",
                    label = "item-$i",
                    outcome = ExecOutcome.Failed,
                    reason = Msg(TextKey.OutcomeFailed),
                )
                in skippedIndices -> ExecEntry(
                    id = "e-$i",
                    label = "item-$i",
                    outcome = ExecOutcome.Skipped,
                    reason = Msg(TextKey.OutcomeFailed),
                )
                else -> ExecEntry(
                    id = "e-$i",
                    label = "item-$i",
                    outcome = ExecOutcome.Succeeded,
                    createdPath = "out/$i.cbz",
                )
            }
        }
        val record = sampleRecord("big-rec", timestampEpochMs = 1_000L, entries = entries)

        store().saveRecords(listOf(record))
        val got = store().loadRecords().single().report.entries

        assertEquals(300, got.size)
        assertTrue(failedIndices.all { idx -> got.any { it.id == "e-$idx" } }, "All Failed entries must be retained")
        assertTrue(skippedIndices.all { idx -> got.any { it.id == "e-$idx" } }, "All Skipped entries must be retained")
        assertEquals(290, got.count { it.outcome == ExecOutcome.Succeeded })
        val indices = got.map { it.id.removePrefix("e-").toInt() }
        assertEquals(indices.sorted(), indices, "Original plan order must be preserved")
    }

    @Test
    fun `caps cumulative entries across many records while keeping older records non empty`() {
        val records = (1..20).map { r ->
            val entries = (0 until 255).map { i ->
                if (i < 5) {
                    ExecEntry(
                        id = "r$r-e$i",
                        label = "f-$i",
                        outcome = ExecOutcome.Failed,
                        reason = Msg(TextKey.OutcomeFailed),
                    )
                } else {
                    ExecEntry(
                        id = "r$r-e$i",
                        label = "ok-$i",
                        outcome = ExecOutcome.Succeeded,
                        createdPath = "out/$r-$i.cbz",
                    )
                }
            }
            sampleRecord("rec-$r", timestampEpochMs = r.toLong(), entries = entries)
        }

        store().saveRecords(records)
        val loaded = store().loadRecords()
        val totalEntries = loaded.sumOf { it.report.entries.size }

        assertEquals(20, loaded.size)
        assertTrue(totalEntries <= 3_000, "Cumulative stored entries=$totalEntries must be <= 3000")
        assertEquals(255, loaded.first().report.entries.size, "Newest record should keep full 255 entries")
        loaded.forEach { rec ->
            assertTrue(rec.report.entries.size >= 10, "Older record ${rec.id} must retain >= 10 entries")
            assertEquals(5, rec.report.entries.count { it.outcome == ExecOutcome.Failed }, "Failed entries must survive on ${rec.id}")
        }
    }

    @Test
    fun `loadRecords caps legacy oversized stored entries and clamps negative undoneCount`() {
        val entriesJson = (0 until 350).joinToString(",") { i ->
            """{"id":"e-$i","label":"l-$i","outcome":"Succeeded","createdPath":"out/$i.cbz"}"""
        }
        val raw = """[{"id":"legacy","kind":"Package","timestampEpochMs":10,"reportKind":"Package","undoneCount":-5,"entries":[$entriesJson]}]"""
        prefs().edit(commit = true) { putString(KEY_RECORDS, raw) }

        val loaded = store().loadRecords().single()
        assertEquals(0, loaded.undoneCount)
        assertEquals(300, loaded.report.entries.size)
    }
}
