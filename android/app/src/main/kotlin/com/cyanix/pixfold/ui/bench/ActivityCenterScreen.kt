package com.cyanix.pixfold.ui.bench

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cyanix.pixfold.R
import com.cyanix.pixfold.domain.bench.ActivityFilter
import com.cyanix.pixfold.domain.bench.ActivityKind
import com.cyanix.pixfold.domain.bench.ActivityRecord
import com.cyanix.pixfold.domain.bench.filterActivityRecords
import com.cyanix.pixfold.domain.bench.groupActivityByDay
import com.cyanix.pixfold.domain.plan.UndoScope
import com.cyanix.pixfold.domain.text.Msg
import com.cyanix.pixfold.ui.components.PixFoldSectionCard
import com.cyanix.pixfold.ui.components.PixFoldSegmentedItem
import com.cyanix.pixfold.ui.plan.ExecutionReportPage
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

const val TAG_ACTIVITY_ROOT = "activity-root"
const val TAG_ACTIVITY_LIST = "activity-list"
const val TAG_ACTIVITY_EMPTY = "activity-empty"
const val TAG_ACTIVITY_FILTER_ALL = "activity-filter-all"
const val TAG_ACTIVITY_FILTER_UNDOABLE = "activity-filter-undoable"
const val TAG_ACTIVITY_FILTER_FAILED = "activity-filter-failed"
const val TAG_ACTIVITY_RETRY_FAILED = "activity-retry-failed"
const val TAG_ACTIVITY_UNDONE_BANNER = "activity-undone-banner"
const val TAG_ACTIVITY_DETAIL_ROOT = "activity-detail-root"
const val TAG_ACTIVITY_SNACKBAR = "activity-snackbar"

fun activityRowTag(id: String) = "activity-row-$id"

/**
 * S6 活动中心（规格 §4.6）：按日分组的执行历史 → 复用 [ExecutionReportPage] → 撤销 / 仅重试失败项。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ActivityCenterScreen(
    records: List<ActivityRecord>,
    onBack: () -> Unit,
    onUndoRecord: suspend (ActivityRecord, UndoScope) -> Msg,
    onRetryFailed: suspend (ActivityRecord) -> ActivityRecord?,
    modifier: Modifier = Modifier,
    initialRecordId: String? = null,
    contentInsets: WindowInsets = WindowInsets.safeDrawing,
) {
    var filter by remember { mutableStateOf(ActivityFilter.All) }
    var selectedRecordId by remember(initialRecordId) { mutableStateOf(initialRecordId) }
    var undoMessageById by remember { mutableStateOf<Map<String, Msg>>(emptyMap()) }
    var undoing by remember { mutableStateOf(false) }
    var retrying by remember { mutableStateOf(false) }
    var retryUnavailable by remember(selectedRecordId) { mutableStateOf(false) }
    val coroutineScope = rememberCoroutineScope()

    val selectedRecord = remember(records, selectedRecordId) {
        selectedRecordId?.let { id -> records.firstOrNull { it.id == id } }
    }

    val dayFormatter = remember {
        SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
    }
    val timeFormatter = remember {
        SimpleDateFormat("HH:mm", Locale.getDefault())
    }

    BackHandler(enabled = selectedRecord != null) {
        selectedRecordId = null
        retryUnavailable = false
    }

    Surface(
        modifier = modifier
            .fillMaxSize()
            .testTag(TAG_ACTIVITY_ROOT),
        color = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(contentInsets),
        ) {
            if (selectedRecord != null) {
                val timeText = remember(selectedRecord.timestampEpochMs) {
                    timeFormatter.format(Date(selectedRecord.timestampEpochMs))
                }
                val kindLabel = activityKindLabel(selectedRecord.kind)
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag(TAG_ACTIVITY_DETAIL_ROOT),
                ) {
                    BookplateTopBar(
                        title = "$kindLabel · $timeText",
                        onBack = {
                            selectedRecordId = null
                            retryUnavailable = false
                        },
                    )
                    ExecutionReportPage(
                        report = selectedRecord.report,
                        undoMessage = undoMessageById[selectedRecord.id],
                        undoing = undoing,
                        undoEnabled = selectedRecord.canUndo && !retrying,
                        titleOverride = if (selectedRecord.kind == ActivityKind.UpdateMetadata) {
                            stringResource(R.string.activity_report_title_update_meta)
                        } else {
                            null
                        },
                        contentInsets = WindowInsets(0),
                        topHeaderContent = if (selectedRecord.canRetryFailed || selectedRecord.isUndone || retryUnavailable) {
                            {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 4.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    if (selectedRecord.isUndone) {
                                        PixFoldSectionCard(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag(TAG_ACTIVITY_UNDONE_BANNER),
                                            contentPadding = PaddingValues(14.dp),
                                        ) {
                                            Text(
                                                text = stringResource(
                                                    R.string.activity_undone_badge,
                                                    selectedRecord.undoneCount,
                                                ),
                                                style = MaterialTheme.typography.titleSmallEmphasized.withTnum(),
                                                color = MaterialTheme.colorScheme.tertiary,
                                            )
                                        }
                                    }
                                    if (selectedRecord.canRetryFailed) {
                                        PixFoldSectionCard(
                                            modifier = Modifier.fillMaxWidth(),
                                            contentPadding = PaddingValues(14.dp),
                                        ) {
                                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                                Text(
                                                    text = stringResource(R.string.activity_retry_failed_hint),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                                FilledTonalButton(
                                                    onClick = {
                                                        if (!retrying && !undoing) {
                                                            val startedForId = selectedRecord.id
                                                            retryUnavailable = false
                                                            retrying = true
                                                            coroutineScope.launch {
                                                                val retried = try {
                                                                    onRetryFailed(selectedRecord)
                                                                } finally {
                                                                    retrying = false
                                                                }
                                                                if (selectedRecordId == startedForId) {
                                                                    if (retried != null) {
                                                                        selectedRecordId = retried.id
                                                                    } else {
                                                                        retryUnavailable = true
                                                                    }
                                                                }
                                                            }
                                                        }
                                                    },
                                                    enabled = !retrying && !undoing,
                                                    shapes = ButtonDefaults.shapes(),
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .heightIn(min = 48.dp)
                                                        .testTag(TAG_ACTIVITY_RETRY_FAILED),
                                                ) {
                                                    Text(
                                                        text = if (retrying) {
                                                            stringResource(R.string.activity_retrying)
                                                        } else {
                                                            stringResource(
                                                                R.string.activity_retry_failed_btn,
                                                                selectedRecord.failedCount,
                                                            )
                                                        },
                                                    )
                                                }
                                                if (retryUnavailable) {
                                                    Text(
                                                        text = stringResource(R.string.activity_retry_unavailable),
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.error,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                            null
                        },
                        onUndoScope = { scope ->
                            if (!undoing && !retrying) {
                                undoing = true
                                coroutineScope.launch {
                                    val msg = try {
                                        onUndoRecord(selectedRecord, scope)
                                    } finally {
                                        undoing = false
                                    }
                                    undoMessageById = undoMessageById + (selectedRecord.id to msg)
                                }
                            }
                        },
                        onDone = {
                            selectedRecordId = null
                            retryUnavailable = false
                        },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    )
                }
                return@Column
            }

            BookplateTopBar(
                title = stringResource(R.string.activity_title),
                onBack = onBack,
            )

            val undoableCount = remember(records) { records.count { it.canUndo } }
            val failedCount = remember(records) { records.count { it.canRetryFailed } }
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                ActivityFilterChip(
                    label = if (records.isNotEmpty()) {
                        "${stringResource(R.string.activity_filter_all)} (${records.size})"
                    } else {
                        stringResource(R.string.activity_filter_all)
                    },
                    selected = filter == ActivityFilter.All,
                    onClick = { filter = ActivityFilter.All },
                    tag = TAG_ACTIVITY_FILTER_ALL,
                )
                ActivityFilterChip(
                    label = if (undoableCount > 0) {
                        "${stringResource(R.string.activity_filter_undoable)} ($undoableCount)"
                    } else {
                        stringResource(R.string.activity_filter_undoable)
                    },
                    selected = filter == ActivityFilter.Undoable,
                    onClick = { filter = ActivityFilter.Undoable },
                    tag = TAG_ACTIVITY_FILTER_UNDOABLE,
                )
                ActivityFilterChip(
                    label = if (failedCount > 0) {
                        "${stringResource(R.string.activity_filter_failed)} ($failedCount)"
                    } else {
                        stringResource(R.string.activity_filter_failed)
                    },
                    selected = filter == ActivityFilter.WithFailures,
                    onClick = { filter = ActivityFilter.WithFailures },
                    tag = TAG_ACTIVITY_FILTER_FAILED,
                )
            }

            val filtered = remember(records, filter) { filterActivityRecords(records, filter) }
            val dayGroups = remember(filtered) {
                groupActivityByDay(filtered) { ts -> TimeZone.getDefault().getOffset(ts).toLong() }
            }

            if (dayGroups.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                ) {
                    PixFoldSectionCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag(TAG_ACTIVITY_EMPTY),
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(
                                painter = painterResource(R.drawable.ic_history),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(28.dp),
                            )
                            Text(
                                text = stringResource(
                                    if (records.isEmpty()) {
                                        R.string.activity_empty_title
                                    } else {
                                        R.string.activity_filter_empty_title
                                    },
                                ),
                                style = MaterialTheme.typography.titleMediumEmphasized,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = stringResource(
                                    if (records.isEmpty()) {
                                        R.string.activity_empty_body
                                    } else {
                                        R.string.activity_filter_empty_body
                                    },
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .testTag(TAG_ACTIVITY_LIST),
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 16.dp),
                ) {
                    dayGroups.forEach { group ->
                        val headerDate = dayFormatter.format(Date(group.records.first().timestampEpochMs))
                        item(key = "day-${group.epochDay}") {
                            Text(
                                text = headerDate,
                                style = MaterialTheme.typography.labelLargeEmphasized.withTnum(),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 12.dp, bottom = 6.dp),
                            )
                        }
                        itemsIndexed(
                            items = group.records,
                            key = { _, rec -> rec.id },
                        ) { index, rec ->
                            val timeText = timeFormatter.format(Date(rec.timestampEpochMs))
                            Column(modifier = Modifier.fillMaxWidth()) {
                                ActivityRecordRow(
                                    record = rec,
                                    timeText = timeText,
                                    index = index,
                                    count = group.records.size,
                                    onClick = {
                                        retryUnavailable = false
                                        selectedRecordId = rec.id
                                    },
                                )
                                if (index < group.records.lastIndex) {
                                    Spacer(Modifier.height(ListItemDefaults.SegmentedGap))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ActivityFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    tag: String,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.withTnum(),
                maxLines = 1,
                softWrap = false,
            )
        },
        shape = CircleShape,
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
            selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
        ),
        border = if (selected) null else FilterChipDefaults.filterChipBorder(enabled = true, selected = false),
        modifier = Modifier
            .heightIn(min = 48.dp)
            .testTag(tag),
    )
}

@Composable
private fun ActivityRecordRow(
    record: ActivityRecord,
    timeText: String,
    index: Int,
    count: Int,
    onClick: () -> Unit,
) {
    val kindLabel = activityKindLabel(record.kind)
    val countsText = if (record.failedCount > 0) {
        stringResource(R.string.activity_counts_ok_fail, record.succeededCount, record.failedCount)
    } else {
        stringResource(R.string.activity_counts_ok_skip, record.succeededCount, record.skippedCount)
    }
    val actionText = if (record.canRetryFailed) {
        stringResource(R.string.activity_action_retry_short, record.failedCount)
    } else {
        stringResource(R.string.activity_action_view_report)
    }
    PixFoldSegmentedItem(
        onClick = onClick,
        shapes = ListItemDefaults.segmentedShapes(index = index, count = count),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(activityRowTag(record.id)),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = timeText,
                        style = MaterialTheme.typography.labelMedium.withTnum(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = kindLabel,
                        style = MaterialTheme.typography.bodyMediumEmphasized,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (record.retriedFromId != null) {
                        Text(
                            text = stringResource(R.string.activity_retried_tag),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                    if (record.workspaceName.isNotBlank()) {
                        Text(
                            text = record.workspaceName,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = countsText,
                        style = MaterialTheme.typography.bodySmall.withTnum(),
                        color = if (record.failedCount > 0) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (record.isUndone) {
                        Text(
                            text = stringResource(R.string.activity_undone_badge, record.undoneCount),
                            style = MaterialTheme.typography.labelSmall.withTnum(),
                            color = MaterialTheme.colorScheme.tertiary,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = actionText,
                    style = MaterialTheme.typography.labelMediumEmphasized.withTnum(),
                    color = if (record.canRetryFailed) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                    maxLines = 1,
                    softWrap = false,
                )
                Icon(
                    painter = painterResource(R.drawable.ic_chevron_right),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
internal fun activityKindLabel(kind: ActivityKind): String = when (kind) {
    ActivityKind.Rename -> stringResource(R.string.activity_kind_rename)
    ActivityKind.Package -> stringResource(R.string.activity_kind_package)
    ActivityKind.UpdateMetadata -> stringResource(R.string.activity_kind_update_meta)
}
