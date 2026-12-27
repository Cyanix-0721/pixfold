package com.cyanix.pixfold.data

import android.content.Context
import androidx.core.content.edit
import com.cyanix.pixfold.domain.bench.ActivityHistoryStore
import com.cyanix.pixfold.domain.bench.ActivityKind
import com.cyanix.pixfold.domain.bench.ActivityRecord
import com.cyanix.pixfold.domain.bench.MAX_ACTIVITY_RECORDS
import com.cyanix.pixfold.domain.plan.ExecEntry
import com.cyanix.pixfold.domain.plan.ExecKind
import com.cyanix.pixfold.domain.plan.ExecOutcome
import com.cyanix.pixfold.domain.plan.ExecutionReport
import com.cyanix.pixfold.domain.text.Msg
import com.cyanix.pixfold.domain.text.TextKey
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * 活动历史持久化（SharedPreferences + JSON）。
 *
 * 与 [SharedPrefsNamingTemplateStore] 一致：
 * - `ignoreUnknownKeys = true`，保证版本升级或回滚安全；
 * - 损坏 JSON 静默回退为空列表；
 * - 每条 [ExecEntry] 反序列化时校验不变式，单行损坏不连累整批历史；
 * - 写入时裁剪到 [MAX_ACTIVITY_RECORDS]。
 */
class SharedPrefsActivityHistoryStore(context: Context) : ActivityHistoryStore {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun loadRecords(): List<ActivityRecord> {
        val raw = prefs.getString(KEY_RECORDS, null)
        if (raw.isNullOrEmpty()) return emptyList()
        val decoded = runCatching {
            json.decodeFromString<List<StoredRecord>>(raw)
        }.getOrNull() ?: return emptyList()
        return decoded.mapNotNull { it.toDomain() }
            .sortedByDescending { it.timestampEpochMs }
            .take(MAX_ACTIVITY_RECORDS)
    }

    override fun saveRecords(records: List<ActivityRecord>) {
        val clean = records
            .sortedByDescending { it.timestampEpochMs }
            .take(MAX_ACTIVITY_RECORDS)
            .map { StoredRecord.of(it) }
        val encoded = json.encodeToString(clean)
        prefs.edit { putString(KEY_RECORDS, encoded) }
    }

    @Serializable
    private data class StoredArg(
        val type: String,
        val value: String,
    ) {
        fun toDomain(): Any? = when (type) {
            TYPE_INT -> value.toIntOrNull()
            TYPE_LONG -> value.toLongOrNull()
            TYPE_STRING -> value
            else -> value
        }

        companion object {
            const val TYPE_INT = "int"
            const val TYPE_LONG = "long"
            const val TYPE_STRING = "str"

            fun of(arg: Any): StoredArg = when (arg) {
                is Int -> StoredArg(TYPE_INT, arg.toString())
                is Long -> StoredArg(TYPE_LONG, arg.toString())
                else -> StoredArg(TYPE_STRING, arg.toString())
            }
        }
    }

    @Serializable
    private data class StoredEntry(
        val id: String,
        val label: String,
        val outcome: String,
        val reasonKey: String? = null,
        val reasonArgs: List<StoredArg> = emptyList(),
        val createdPath: String? = null,
        val originalPath: String? = null,
        val uri: String? = null,
    ) {
        fun toDomain(): ExecEntry? = runCatching {
            val resolvedOutcome = ExecOutcome.entries.firstOrNull { it.name == outcome } ?: return null
            val resolvedReason = reasonKey?.let { keyName ->
                val key = TextKey.entries.firstOrNull { it.name == keyName } ?: return@let null
                val parsedArgs = ArrayList<Any>(reasonArgs.size)
                for (arg in reasonArgs) {
                    val decoded = arg.toDomain() ?: return@let null
                    parsedArgs += decoded
                }
                Msg(key, parsedArgs)
            }
            ExecEntry(
                id = id,
                label = label,
                outcome = resolvedOutcome,
                reason = resolvedReason,
                createdPath = createdPath,
                originalPath = originalPath,
                uri = uri,
            )
        }.getOrNull()

        companion object {
            fun of(entry: ExecEntry) = StoredEntry(
                id = entry.id,
                label = entry.label,
                outcome = entry.outcome.name,
                reasonKey = entry.reason?.key?.name,
                reasonArgs = entry.reason?.args?.map { StoredArg.of(it) }.orEmpty(),
                createdPath = entry.createdPath,
                originalPath = entry.originalPath,
                uri = entry.uri,
            )
        }
    }

    @Serializable
    private data class StoredRecord(
        val id: String,
        val kind: String,
        val timestampEpochMs: Long,
        val workspaceName: String = "",
        val workspaceTreeUri: String? = null,
        val reportKind: String,
        val entries: List<StoredEntry> = emptyList(),
        val undoneCount: Int = 0,
        val undoneAtEpochMs: Long? = null,
        val retriedFromId: String? = null,
    ) {
        fun toDomain(): ActivityRecord? {
            if (id.isBlank()) return null
            val resolvedKind = ActivityKind.entries.firstOrNull { it.name == kind } ?: return null
            val resolvedReportKind = ExecKind.entries.firstOrNull { it.name == reportKind } ?: return null
            val resolvedEntries = entries.mapNotNull { it.toDomain() }
            return ActivityRecord(
                id = id,
                kind = resolvedKind,
                timestampEpochMs = timestampEpochMs,
                workspaceName = workspaceName,
                workspaceTreeUri = workspaceTreeUri,
                report = ExecutionReport(entries = resolvedEntries, kind = resolvedReportKind),
                undoneCount = undoneCount,
                undoneAtEpochMs = undoneAtEpochMs,
                retriedFromId = retriedFromId,
            )
        }

        companion object {
            fun of(record: ActivityRecord) = StoredRecord(
                id = record.id,
                kind = record.kind.name,
                timestampEpochMs = record.timestampEpochMs,
                workspaceName = record.workspaceName,
                workspaceTreeUri = record.workspaceTreeUri,
                reportKind = record.report.kind.name,
                entries = record.report.entries.map { StoredEntry.of(it) },
                undoneCount = record.undoneCount,
                undoneAtEpochMs = record.undoneAtEpochMs,
                retriedFromId = record.retriedFromId,
            )
        }
    }

    private companion object {
        const val PREFS_NAME = "pixfold_activity_history"
        const val KEY_RECORDS = "records_v1"

        val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }
    }
}
