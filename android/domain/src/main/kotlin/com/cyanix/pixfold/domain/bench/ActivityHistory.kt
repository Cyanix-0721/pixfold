package com.cyanix.pixfold.domain.bench

import com.cyanix.pixfold.domain.model.ImageCollection
import com.cyanix.pixfold.domain.model.NameProposal
import com.cyanix.pixfold.domain.model.ProposalWarning
import com.cyanix.pixfold.domain.model.ProposalWarningType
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
import java.util.Locale

private const val MILLIS_PER_DAY = 86_400_000L

/** 单机活动历史最多保留条数。 */
const val MAX_ACTIVITY_RECORDS = 100

/** 活动记录所属操作类别（S6，规格 §4.6）。 */
enum class ActivityKind {
    Rename,
    Package,
    UpdateMetadata,
}

/** 活动中心顶部筛选档位。 */
enum class ActivityFilter {
    All,
    Undoable,
    WithFailures,
}

/**
 * 一条已执行的活动记录（供历史列表、复用报告页、撤销与失败项重试）。
 *
 * - `UpdateMetadata` 就地重写了 ComicInfo.xml，无法逆向恢复旧 XML，因此 [canUndo] 恒为 `false`；
 * - 已撤销记录（[undoneAtEpochMs] 非空）不可再次撤销。
 */
data class ActivityRecord(
    val id: String,
    val kind: ActivityKind,
    val timestampEpochMs: Long,
    val workspaceName: String,
    val report: ExecutionReport,
    val undoneCount: Int = 0,
    val undoneAtEpochMs: Long? = null,
    val retriedFromId: String? = null,
    val workspaceTreeUri: String? = null,
) {
    val isUndone: Boolean get() = undoneAtEpochMs != null

    val canUndo: Boolean
        get() = !isUndone && kind != ActivityKind.UpdateMetadata && report.canUndo

    val canRetryFailed: Boolean
        get() = report.failedCount > 0

    val succeededCount: Int get() = report.succeededCount
    val skippedCount: Int get() = report.skippedCount
    val failedCount: Int get() = report.failedCount

    val cancelledCount: Int
        get() = report.entries.count { entry ->
            entry.outcome == ExecOutcome.Skipped &&
                (entry.reason?.key == TextKey.UpdateCancelled || entry.reason?.key == TextKey.PackFailNotStarted)
        }

    val isCancelledRun: Boolean
        get() = cancelledCount > 0 && failedCount == 0
}

/** 按本地自然日分组后的活动列表。 */
data class ActivityDayGroup(
    val epochDay: Long,
    val records: List<ActivityRecord>,
)

/** 活动历史持久化端口。注意：不得列入 `compose_stability.conf`。 */
interface ActivityHistoryStore {
    fun loadRecords(): List<ActivityRecord>
    fun saveRecords(records: List<ActivityRecord>)
}

/** 内存活动历史存储（供单测与回退使用）。 */
class InMemoryActivityHistoryStore(
    initial: List<ActivityRecord> = emptyList(),
) : ActivityHistoryStore {
    private var records: List<ActivityRecord> = initial
        .sortedByDescending { it.timestampEpochMs }
        .take(MAX_ACTIVITY_RECORDS)

    override fun loadRecords(): List<ActivityRecord> = records

    override fun saveRecords(records: List<ActivityRecord>) {
        this.records = records
            .sortedByDescending { it.timestampEpochMs }
            .take(MAX_ACTIVITY_RECORDS)
    }
}

/** 便捷构造活动记录。 */
fun createActivityRecord(
    id: String,
    kind: ActivityKind,
    timestampEpochMs: Long,
    workspaceName: String,
    report: ExecutionReport,
    retriedFromId: String? = null,
    workspaceTreeUri: String? = null,
): ActivityRecord = ActivityRecord(
    id = id,
    kind = kind,
    timestampEpochMs = timestampEpochMs,
    workspaceName = workspaceName,
    report = report,
    retriedFromId = retriedFromId,
    workspaceTreeUri = workspaceTreeUri,
)

/** 追加一条活动记录：头插、按时间倒序稳定排序，并裁剪至 [maxEntries]。 */
fun appendActivityRecord(
    records: List<ActivityRecord>,
    record: ActivityRecord,
    maxEntries: Int = MAX_ACTIVITY_RECORDS,
): List<ActivityRecord> {
    if (maxEntries <= 0) return emptyList()
    return (listOf(record) + records.filterNot { it.id == record.id })
        .sortedByDescending { it.timestampEpochMs }
        .take(maxEntries)
}

/** 按筛选档位过滤活动列表。 */
fun filterActivityRecords(
    records: List<ActivityRecord>,
    filter: ActivityFilter,
): List<ActivityRecord> = when (filter) {
    ActivityFilter.All -> records
    ActivityFilter.Undoable -> records.filter { it.canUndo }
    ActivityFilter.WithFailures -> records.filter { it.canRetryFailed }
}

/** 按固定 UTC 偏移量将活动记录分日，日与日内均按时间倒序。 */
fun groupActivityByDay(
    records: List<ActivityRecord>,
    utcOffsetMillis: Long,
): List<ActivityDayGroup> = groupActivityByDay(records) { utcOffsetMillis }

/** 按每条记录时间戳各自的 UTC 偏移量分日（兼容跨夏令时），日与日内均按时间倒序。 */
fun groupActivityByDay(
    records: List<ActivityRecord>,
    offsetMillisAt: (Long) -> Long,
): List<ActivityDayGroup> {
    if (records.isEmpty()) return emptyList()
    return records
        .sortedByDescending { it.timestampEpochMs }
        .groupBy { Math.floorDiv(it.timestampEpochMs + offsetMillisAt(it.timestampEpochMs), MILLIS_PER_DAY) }
        .entries
        .sortedByDescending { it.key }
        .map { (day, items) -> ActivityDayGroup(epochDay = day, records = items) }
}

/** 标记指定活动记录为已撤销（保留历史记录，禁用重复撤销）。 */
fun markActivityUndone(
    records: List<ActivityRecord>,
    recordId: String,
    undoneCount: Int,
    nowEpochMs: Long,
): List<ActivityRecord> = records.map { rec ->
    if (rec.id == recordId && !rec.isUndone && rec.kind != ActivityKind.UpdateMetadata) {
        rec.copy(
            undoneCount = undoneCount.coerceAtLeast(1),
            undoneAtEpochMs = nowEpochMs,
        )
    } else {
        rec
    }
}

/** 返回该记录中需要重试的失败项（跳过成功与跳过项）。 */
fun failedEntriesOf(record: ActivityRecord): List<ExecEntry> =
    record.report.entries.filter { it.outcome == ExecOutcome.Failed }

/**
 * 构建重命名失败项的重试操作列表：优先沿用失败当时记录的 [ExecEntry.intendedTarget]，
 * 避免目录中已改名成功的文件与未改名文件重排后从 `001` 重新编号。
 * 若目标名在同目录已存在或与本批重试目标撞车，则标记为 [OpStatus.Skipped] 防止 SAF 自动追加 ` (1)`。
 */
fun buildRetryRenameOps(
    collections: List<ImageCollection>,
    failedEntries: List<ExecEntry>,
    fallbackOps: List<RenameOp>,
): List<RenameOp> {
    val itemById = HashMap<String, Pair<ImageCollection, SourceItem>>()
    for (col in collections) {
        for (item in col.images) {
            itemById[item.id] = col to item
        }
    }
    val fallbackById = fallbackOps.associateBy { it.id }
    val claimedLowerByCol = HashMap<String, MutableSet<String>>()
    val result = ArrayList<RenameOp>(failedEntries.size)
    for (entry in failedEntries) {
        val (col, item) = itemById[entry.id] ?: continue
        val target = entry.intendedTarget?.takeIf { it.isNotBlank() }
        if (target != null) {
            val targetLower = target.lowercase(Locale.ROOT)
            val siblingCollision = col.images.any {
                it.id != item.id && it.fileName.equals(target, ignoreCase = true)
            }
            val batchClaimed = claimedLowerByCol.getOrPut(col.id) { HashSet() }
            val duplicate = siblingCollision || targetLower in batchClaimed
            if (duplicate) {
                val warnMsg = Msg(TextKey.WarnDuplicate, listOf(2, target))
                result += RenameOp(
                    proposal = NameProposal(
                        image = item,
                        proposedName = target,
                        overrideName = target,
                        warnings = listOf(ProposalWarning(ProposalWarningType.Duplicate, warnMsg)),
                    ),
                    status = OpStatus.Skipped,
                    reason = warnMsg,
                )
            } else {
                batchClaimed += targetLower
                result += RenameOp(
                    proposal = NameProposal(
                        image = item,
                        proposedName = target,
                        overrideName = target,
                    ),
                    status = OpStatus.Ok,
                    reason = null,
                )
            }
        } else {
            fallbackById[entry.id]?.let { result += it }
        }
    }
    return result
}

private fun updateFailureTextKey(reason: UpdateFailure): TextKey = when (reason) {
    UpdateFailure.TargetMissing -> TextKey.UpdateFailTargetMissing
    UpdateFailure.PermissionLost -> TextKey.UpdateFailPermissionLost
    UpdateFailure.NoSpace -> TextKey.UpdateFailNoSpace
    UpdateFailure.NotAZip -> TextKey.UpdateFailNotAZip
    UpdateFailure.ReadFailed -> TextKey.UpdateFailReadFailed
    UpdateFailure.ReplaceFailed -> TextKey.UpdateFailReplaceFailed
    UpdateFailure.Cancelled -> TextKey.UpdateCancelled
}

/**
 * 将批量更新 CBZ 元数据结果列表转换为统一 [ExecutionReport]（供活动中心与报告页复用）。
 *
 * 严格遵循 `ExecEntry` 不变式：`Succeeded` 必带非空 `createdPath`；`Skipped`/`Failed` 必为 `null`。
 * 用户主动取消（[UpdateFailure.Cancelled]）记为 `Skipped` + [TextKey.UpdateCancelled]，不计入失败或可重试项。
 */
fun buildCbzUpdateReport(
    entries: List<Triple<String, String, CbzMetaUpdateOutcome>>,
): ExecutionReport = ExecutionReport(
    kind = ExecKind.Package,
    entries = entries.map { (id, label, outcome) ->
        when (outcome) {
            is CbzMetaUpdateOutcome.Updated -> ExecEntry(
                id = id,
                label = label,
                outcome = ExecOutcome.Succeeded,
                createdPath = label,
            )

            is CbzMetaUpdateOutcome.Failed -> if (outcome.reason == UpdateFailure.Cancelled) {
                ExecEntry(
                    id = id,
                    label = label,
                    outcome = ExecOutcome.Skipped,
                    reason = Msg(TextKey.UpdateCancelled),
                )
            } else {
                ExecEntry(
                    id = id,
                    label = label,
                    outcome = ExecOutcome.Failed,
                    reason = Msg(updateFailureTextKey(outcome.reason)),
                )
            }
        }
    },
)
