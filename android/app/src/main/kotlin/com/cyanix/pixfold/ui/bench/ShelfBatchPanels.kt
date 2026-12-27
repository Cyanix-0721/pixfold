package com.cyanix.pixfold.ui.bench

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cyanix.pixfold.R
import com.cyanix.pixfold.domain.bench.ActivityKind
import com.cyanix.pixfold.domain.bench.BatchCbzVolumeDiff
import com.cyanix.pixfold.domain.bench.BatchMetaDraft
import com.cyanix.pixfold.domain.bench.BatchMetaRevisionSheet
import com.cyanix.pixfold.domain.bench.BatchMetaVolumeRevision
import com.cyanix.pixfold.domain.bench.buildBatchCbzUpdateSheet
import com.cyanix.pixfold.domain.bench.buildBatchMetaRevisionSheet
import com.cyanix.pixfold.domain.bench.buildCbzUpdateReport
import com.cyanix.pixfold.domain.comic.withComicInfoValues
import com.cyanix.pixfold.domain.library.LibraryState
import com.cyanix.pixfold.domain.model.ComicVolume
import com.cyanix.pixfold.domain.model.LangChoice
import com.cyanix.pixfold.domain.model.MetaField
import com.cyanix.pixfold.domain.pack.CbzMetaUpdateOutcome
import com.cyanix.pixfold.domain.pack.CbzMetaUpdater
import com.cyanix.pixfold.domain.pack.PackBlocker
import com.cyanix.pixfold.domain.pack.UpdateFailure
import com.cyanix.pixfold.domain.plan.ConfirmFlowState
import com.cyanix.pixfold.domain.plan.ExecOutcome
import com.cyanix.pixfold.domain.plan.ExecutionReport
import com.cyanix.pixfold.domain.plan.OutputConflictPolicy
import com.cyanix.pixfold.domain.plan.SourcePolicy
import com.cyanix.pixfold.domain.plan.buildConfirmSequence
import com.cyanix.pixfold.domain.plan.buildPackagePlans
import com.cyanix.pixfold.domain.plan.cancel
import com.cyanix.pixfold.domain.plan.confirmCurrent
import com.cyanix.pixfold.domain.plan.effectiveDangerActions
import com.cyanix.pixfold.domain.plan.executePackagePlans
import com.cyanix.pixfold.domain.plan.generalSummaryLines
import com.cyanix.pixfold.domain.plan.performUndo
import com.cyanix.pixfold.domain.plan.startConfirmFlow
import com.cyanix.pixfold.domain.plan.undoRecordOf
import com.cyanix.pixfold.domain.source.ProbedSource
import com.cyanix.pixfold.domain.task.CancellationToken
import com.cyanix.pixfold.domain.task.TaskProgress
import com.cyanix.pixfold.domain.text.Msg
import com.cyanix.pixfold.ui.components.PageActionBar
import com.cyanix.pixfold.ui.library.PackExecutorPort
import com.cyanix.pixfold.ui.library.PackPreviewPage
import com.cyanix.pixfold.ui.library.PackUiOutcome
import com.cyanix.pixfold.ui.library.PackUiPreflight
import com.cyanix.pixfold.ui.plan.ExecutionReportPage
import com.cyanix.pixfold.ui.task.withCancellationToken
import com.cyanix.pixfold.ui.text.textOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

const val TAG_BATCH_META_PANEL = "batch-meta-panel"
const val TAG_BATCH_META_SERIES = "batch-meta-series"
const val TAG_BATCH_META_WRITER = "batch-meta-writer"
const val TAG_BATCH_META_LANGUAGE = "batch-meta-language"
const val TAG_BATCH_META_OUTPUT_DIR = "batch-meta-output-dir"
const val TAG_BATCH_META_FORCE = "batch-meta-force"
const val TAG_BATCH_META_REVIEW = "batch-meta-review"
const val TAG_BATCH_META_REVISION_LIST = "batch-meta-revision-list"
const val TAG_BATCH_META_APPLY = "batch-meta-apply"
const val TAG_BATCH_META_BACK = "batch-meta-back"

fun batchMetaRevisionToggleTag(volumeId: String) = "batch-meta-revision-toggle-$volumeId"
fun batchMetaRevisionRowsTag(volumeId: String) = "batch-meta-revision-rows-$volumeId"

const val TAG_BATCH_CBZ_PANEL = "batch-cbz-panel"
const val TAG_BATCH_CBZ_CONFIRM = "batch-cbz-confirm"
const val TAG_BATCH_CBZ_CANCEL = "batch-cbz-cancel"
const val TAG_BATCH_CBZ_RETRY = "batch-cbz-retry"
const val TAG_BATCH_CBZ_DONE = "batch-cbz-done"

/**
 * 书架多选 · 批量设置面板（编辑态 ⇄ 修订单确认态）。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun BatchMetaEditPanel(
    selectedVolumes: List<ComicVolume>,
    onApply: (BatchMetaDraft, BatchMetaRevisionSheet) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    initialDraft: BatchMetaDraft = BatchMetaDraft(),
    initialShowRevision: Boolean = false,
    contentInsets: WindowInsets = WindowInsets.safeDrawing,
) {
    var draft by remember { mutableStateOf(initialDraft) }
    var showRevision by remember { mutableStateOf(initialShowRevision) }
    var expandedVolumeIds by remember(initialShowRevision, selectedVolumes) {
        mutableStateOf<Set<String>>(selectedVolumes.map { it.id }.toSet())
    }
    var languageMenuExpanded by remember { mutableStateOf(false) }

    val revisionSheet = remember(selectedVolumes, draft) {
        buildBatchMetaRevisionSheet(selectedVolumes, draft)
    }

    BackHandler(enabled = true) {
        if (showRevision) showRevision = false else onDismiss()
    }

    Surface(
        modifier = modifier
            .fillMaxSize()
            .testTag(TAG_BATCH_META_PANEL),
        color = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(contentInsets),
        ) {
            BookplateTopBar(
                title = stringResource(
                    if (showRevision) R.string.batch_meta_revision_title else R.string.batch_meta_title,
                ),
                onBack = {
                    if (showRevision) showRevision = false else onDismiss()
                },
            )

            if (!showRevision) {
                val summaryText = when {
                    !draft.hasAnyActiveField -> stringResource(R.string.batch_meta_scope_empty)
                    revisionSheet.skippedExceptionVolumeCount > 0 -> stringResource(
                        R.string.batch_meta_scope_summary,
                        revisionSheet.affectedVolumeCount,
                        revisionSheet.skippedExceptionVolumeCount,
                    )
                    else -> pluralStringResource(
                        R.plurals.batch_meta_scope_all,
                        revisionSheet.affectedVolumeCount,
                        revisionSheet.affectedVolumeCount,
                    )
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item(key = "scope-summary") {
                        QuietSection(contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
                            Text(
                                text = summaryText,
                                style = MaterialTheme.typography.bodyMedium.withTnum(),
                                color = if (draft.hasAnyActiveField) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                    }

                    item(key = "group-work-info") {
                        QuietSection(contentPadding = PaddingValues(14.dp)) {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text(
                                    text = stringResource(R.string.workbench_meta_group_identity),
                                    style = MaterialTheme.typography.titleSmallEmphasized,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                HairlineDivider()
                                OutlinedTextField(
                                    value = draft.series.orEmpty(),
                                    onValueChange = { next ->
                                        draft = draft.copy(series = next.replace("\n", "").replace("\r", ""))
                                    },
                                    label = { Text(textOf(MetaField.Series.textKey)) },
                                    placeholder = { Text(stringResource(R.string.batch_meta_keep_unchanged)) },
                                    singleLine = true,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag(TAG_BATCH_META_SERIES),
                                )
                                OutlinedTextField(
                                    value = draft.writer.orEmpty(),
                                    onValueChange = { next ->
                                        draft = draft.copy(writer = next.replace("\n", "").replace("\r", ""))
                                    },
                                    label = { Text(textOf(MetaField.Writer.textKey)) },
                                    placeholder = { Text(stringResource(R.string.batch_meta_keep_unchanged)) },
                                    singleLine = true,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag(TAG_BATCH_META_WRITER),
                                )
                            }
                        }
                    }

                    item(key = "group-volume-language") {
                        QuietSection(contentPadding = PaddingValues(14.dp)) {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text(
                                    text = stringResource(R.string.workbench_meta_group_numbering),
                                    style = MaterialTheme.typography.titleSmallEmphasized,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                HairlineDivider()
                                val selectedLang = draft.language
                                val langDisplay = if (selectedLang == null) {
                                    stringResource(R.string.batch_meta_keep_unchanged)
                                } else {
                                    textOf(selectedLang.textKey)
                                }
                                ExposedDropdownMenuBox(
                                    expanded = languageMenuExpanded,
                                    onExpandedChange = { languageMenuExpanded = it },
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    OutlinedTextField(
                                        value = langDisplay,
                                        onValueChange = {},
                                        readOnly = true,
                                        label = { Text(textOf(MetaField.Language.textKey)) },
                                        trailingIcon = {
                                            ExposedDropdownMenuDefaults.TrailingIcon(expanded = languageMenuExpanded)
                                        },
                                        modifier = Modifier
                                            .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                                            .fillMaxWidth()
                                            .testTag(TAG_BATCH_META_LANGUAGE),
                                    )
                                    ExposedDropdownMenu(
                                        expanded = languageMenuExpanded,
                                        onDismissRequest = { languageMenuExpanded = false },
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.batch_meta_keep_unchanged)) },
                                            onClick = {
                                                draft = draft.copy(language = null)
                                                languageMenuExpanded = false
                                            },
                                        )
                                        LangChoice.entries.forEach { choice ->
                                            DropdownMenuItem(
                                                text = { Text(textOf(choice.textKey)) },
                                                onClick = {
                                                    draft = draft.copy(language = choice)
                                                    languageMenuExpanded = false
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    item(key = "group-output") {
                        QuietSection(contentPadding = PaddingValues(14.dp)) {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text(
                                    text = stringResource(R.string.workbench_meta_group_output),
                                    style = MaterialTheme.typography.titleSmallEmphasized,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                HairlineDivider()
                                OutlinedTextField(
                                    value = draft.outputDir.orEmpty(),
                                    onValueChange = { next ->
                                        draft = draft.copy(outputDir = next.replace("\n", "").replace("\r", ""))
                                    },
                                    label = { Text(textOf(MetaField.OutputDir.textKey)) },
                                    placeholder = { Text(stringResource(R.string.batch_meta_keep_unchanged)) },
                                    singleLine = true,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag(TAG_BATCH_META_OUTPUT_DIR),
                                )
                            }
                        }
                    }

                    item(key = "force-chip") {
                        FilterChip(
                            selected = draft.forceOverrideExceptions,
                            onClick = {
                                draft = draft.copy(forceOverrideExceptions = !draft.forceOverrideExceptions)
                            },
                            label = { Text(stringResource(R.string.batch_meta_force_override)) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag(TAG_BATCH_META_FORCE),
                        )
                    }
                }

                PageActionBar(
                    leading = {
                        FilledTonalButton(
                            onClick = onDismiss,
                            shapes = ButtonDefaults.shapes(),
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text(stringResource(R.string.common_cancel))
                        }
                    },
                    trailing = {
                        Button(
                            onClick = { showRevision = true },
                            enabled = draft.hasAnyActiveField,
                            shapes = ButtonDefaults.shapes(),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag(TAG_BATCH_META_REVIEW),
                        ) {
                            Text(
                                pluralStringResource(
                                    R.plurals.batch_meta_review_action,
                                    revisionSheet.changedRowCount,
                                    revisionSheet.changedRowCount,
                                ),
                            )
                        }
                    },
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .testTag(TAG_BATCH_META_REVISION_LIST),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    item(key = "revision-summary") {
                        QuietSection(contentPadding = PaddingValues(14.dp)) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = stringResource(
                                        R.string.batch_meta_revision_summary,
                                        revisionSheet.affectedVolumeCount,
                                        revisionSheet.changedRowCount,
                                        revisionSheet.conflictCount,
                                    ),
                                    style = MaterialTheme.typography.titleMediumEmphasized.withTnum(),
                                    color = if (revisionSheet.conflictCount > 0) {
                                        MaterialTheme.colorScheme.error
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                )
                                if (revisionSheet.skippedExceptionVolumeCount > 0) {
                                    Text(
                                        text = pluralStringResource(
                                            R.plurals.batch_meta_revision_skipped,
                                            revisionSheet.skippedExceptionVolumeCount,
                                            revisionSheet.skippedExceptionVolumeCount,
                                        ),
                                        style = MaterialTheme.typography.bodySmall.withTnum(),
                                        color = MaterialTheme.colorScheme.tertiary,
                                    )
                                }
                            }
                        }
                    }

                    items(
                        items = revisionSheet.volumeRevisions,
                        key = { it.volumeId },
                    ) { revision ->
                        BatchMetaRevisionCard(
                            revision = revision,
                            expanded = revision.volumeId in expandedVolumeIds,
                            onToggle = {
                                expandedVolumeIds = if (revision.volumeId in expandedVolumeIds) {
                                    expandedVolumeIds - revision.volumeId
                                } else {
                                    expandedVolumeIds + revision.volumeId
                                }
                            },
                        )
                    }
                }

                PageActionBar(
                    leading = {
                        FilledTonalButton(
                            onClick = { showRevision = false },
                            shapes = ButtonDefaults.shapes(),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag(TAG_BATCH_META_BACK),
                        ) {
                            Text(stringResource(R.string.batch_meta_revision_back))
                        }
                    },
                    trailing = {
                        Button(
                            onClick = { onApply(draft, revisionSheet) },
                            enabled = revisionSheet.changedRowCount > 0,
                            shapes = ButtonDefaults.shapes(),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag(TAG_BATCH_META_APPLY),
                        ) {
                            Text(stringResource(R.string.batch_meta_revision_apply))
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun BatchMetaRevisionCard(
    revision: BatchMetaVolumeRevision,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    val emptyValue = stringResource(R.string.meta_no_value)
    QuietSection(contentPadding = PaddingValues(0.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clickable(role = Role.Button, onClick = onToggle)
                .padding(horizontal = 14.dp, vertical = 10.dp)
                .testTag(batchMetaRevisionToggleTag(revision.volumeId)),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = revision.volumeTitle,
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (revision.seriesName.isNotEmpty()) {
                    Text(
                        text = revision.seriesName,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Icon(
                painter = painterResource(R.drawable.ic_chevron_right),
                contentDescription = null,
                tint = if (expanded) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier
                    .size(18.dp)
                    .rotate(if (expanded) -90f else 90f),
            )
        }
        if (expanded) {
            HairlineDivider(modifier = Modifier.padding(horizontal = 14.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp)
                    .testTag(batchMetaRevisionRowsTag(revision.volumeId)),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                revision.rows.forEach { row ->
                    val fieldName = textOf(row.field.textKey)
                    val before = row.beforeText.ifEmpty { emptyValue }
                    val after = row.afterText.ifEmpty { emptyValue }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = fieldName,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (row.skippedByException) {
                            Text(
                                text = "$before · ${stringResource(R.string.batch_meta_revision_skipped_tag)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.tertiary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                        } else {
                            Text(
                                text = "$before → $after",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * 书架多选 · 批量更新 CBZ 元数据面板（修订单 → 进度/取消 → 结果与失败项重试）。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun BatchCbzUpdatePanel(
    selectedVolumes: List<ComicVolume>,
    metaUpdater: CbzMetaUpdater?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    probedById: Map<String, ProbedSource> = emptyMap(),
    onVolumeUpdated: (ComicVolume) -> Unit = {},
    onWorkspaceMutated: () -> Unit = {},
    onActivityRecorded: (ActivityKind, ExecutionReport) -> Unit = { _, _ -> },
    contentInsets: WindowInsets = WindowInsets.safeDrawing,
) {
    val sheet = remember(selectedVolumes, probedById) {
        buildBatchCbzUpdateSheet(selectedVolumes, probedById)
    }
    var running by remember { mutableStateOf(false) }
    var cancelling by remember { mutableStateOf(false) }
    var cancelToken by remember { mutableStateOf<CancellationToken?>(null) }
    var currentIndex by remember { mutableIntStateOf(0) }
    var currentTotal by remember { mutableIntStateOf(0) }
    var currentName by remember { mutableStateOf("") }
    var outcomes by remember { mutableStateOf<Map<String, CbzMetaUpdateOutcome>>(emptyMap()) }
    var finishedOnce by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    val failedEntries = remember(sheet.entries, outcomes) {
        sheet.entries.filter { outcomes[it.volume.id] is CbzMetaUpdateOutcome.Failed }
    }
    val succeededCount = remember(outcomes) {
        outcomes.values.count { it is CbzMetaUpdateOutcome.Updated }
    }
    val failedCount = remember(outcomes) {
        outcomes.values.count { it is CbzMetaUpdateOutcome.Failed }
    }

    fun runBatch(targets: List<BatchCbzVolumeDiff>) {
        val updater = metaUpdater ?: return
        if (targets.isEmpty()) return
        val token = CancellationToken()
        cancelToken = token
        cancelling = false
        running = true
        currentIndex = 0
        currentTotal = targets.size
        currentName = targets.first().displayName
        val nextOutcomes = outcomes.toMutableMap()
        targets.forEach { nextOutcomes.remove(it.volume.id) }
        outcomes = nextOutcomes

        scope.launch {
            var anyUpdated = false
            try {
                for ((idx, entry) in targets.withIndex()) {
                    if (token.isCancelled) break
                    currentIndex = idx + 1
                    currentName = entry.displayName
                    val result = withCancellationToken(token) {
                        withContext(Dispatchers.IO) {
                            runCatching {
                                updater.update(
                                    plan = entry.plan,
                                    volume = entry.volume,
                                    shouldStop = { token.isCancelled },
                                    onProgress = { _, _ -> },
                                )
                            }.getOrElse { err ->
                                if (err is CancellationException) throw err
                                CbzMetaUpdateOutcome.Failed(
                                    reason = UpdateFailure.ReadFailed,
                                    detail = err.message ?: err::class.simpleName,
                                )
                            }
                        }
                    }
                    val updatedMap = outcomes.toMutableMap()
                    updatedMap[entry.volume.id] = result
                    outcomes = updatedMap
                    if (result is CbzMetaUpdateOutcome.Updated) {
                        anyUpdated = true
                        onVolumeUpdated(withComicInfoValues(entry.volume, entry.plan.comicInfoXml))
                    }
                }
            } finally {
                running = false
                cancelling = false
                cancelToken = null
                if (outcomes.isNotEmpty()) {
                    finishedOnce = true
                    val reportEntries = targets.mapNotNull { e ->
                        val outcome = outcomes[e.volume.id] ?: return@mapNotNull null
                        Triple(e.volume.id, e.displayName, outcome)
                    }
                    if (reportEntries.isNotEmpty()) {
                        onActivityRecorded(ActivityKind.UpdateMetadata, buildCbzUpdateReport(reportEntries))
                    }
                }
                if (anyUpdated) onWorkspaceMutated()
            }
        }
    }

    BackHandler(enabled = !running) {
        onDismiss()
    }

    Surface(
        modifier = modifier
            .fillMaxSize()
            .testTag(TAG_BATCH_CBZ_PANEL),
        color = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(contentInsets),
        ) {
            BookplateTopBar(
                title = stringResource(R.string.batch_cbz_update_title),
                onBack = if (running) null else onDismiss,
            )

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item(key = "cbz-update-header") {
                    QuietSection(contentPadding = PaddingValues(14.dp)) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = if (finishedOnce) {
                                    stringResource(
                                        R.string.batch_cbz_update_result_summary,
                                        succeededCount,
                                        failedCount,
                                    )
                                } else {
                                    stringResource(
                                        R.string.batch_cbz_update_summary,
                                        sheet.volumeCount,
                                        sheet.changedFieldRowCount,
                                    )
                                },
                                style = MaterialTheme.typography.titleMediumEmphasized.withTnum(),
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Surface(
                                shape = MaterialTheme.shapes.medium,
                                color = MaterialTheme.colorScheme.tertiaryContainer,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = stringResource(
                                        if (metaUpdater == null) {
                                            R.string.batch_cbz_update_unavailable
                                        } else {
                                            R.string.batch_cbz_update_warning
                                        },
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                )
                            }
                            if (running) {
                                Text(
                                    text = stringResource(
                                        R.string.batch_cbz_update_progress,
                                        currentIndex.coerceAtLeast(1),
                                        currentTotal.coerceAtLeast(1),
                                        currentName,
                                    ),
                                    style = MaterialTheme.typography.bodySmall.withTnum(),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                LinearProgressIndicator(
                                    progress = {
                                        if (currentTotal > 0) {
                                            currentIndex.toFloat() / currentTotal.toFloat()
                                        } else {
                                            0f
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                }

                items(items = sheet.entries, key = { it.volume.id }) { entry ->
                    BatchCbzDiffCard(
                        entry = entry,
                        outcome = outcomes[entry.volume.id],
                    )
                }
            }

            PageActionBar(
                leading = {
                    if (running) {
                        FilledTonalButton(
                            onClick = {
                                cancelling = true
                                cancelToken?.cancel()
                            },
                            enabled = !cancelling,
                            shapes = ButtonDefaults.shapes(),
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text(
                                stringResource(
                                    if (cancelling) R.string.update_meta_cancelling else R.string.common_cancel,
                                ),
                            )
                        }
                    } else if (finishedOnce && failedEntries.isNotEmpty()) {
                        FilledTonalButton(
                            onClick = { runBatch(failedEntries) },
                            shapes = ButtonDefaults.shapes(),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag(TAG_BATCH_CBZ_RETRY),
                        ) {
                            Text(
                                pluralStringResource(
                                    R.plurals.batch_cbz_update_retry_failed,
                                    failedEntries.size,
                                    failedEntries.size,
                                ),
                            )
                        }
                    } else {
                        FilledTonalButton(
                            onClick = onDismiss,
                            shapes = ButtonDefaults.shapes(),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag(TAG_BATCH_CBZ_CANCEL),
                        ) {
                            Text(stringResource(R.string.common_cancel))
                        }
                    }
                },
                trailing = {
                    if (!running && finishedOnce) {
                        Button(
                            onClick = onDismiss,
                            shapes = ButtonDefaults.shapes(),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag(TAG_BATCH_CBZ_DONE),
                        ) {
                            Text(stringResource(R.string.report_done))
                        }
                    } else if (!running) {
                        Button(
                            onClick = { runBatch(sheet.entries) },
                            enabled = metaUpdater != null && sheet.entries.isNotEmpty(),
                            shapes = ButtonDefaults.shapes(),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag(TAG_BATCH_CBZ_CONFIRM),
                        ) {
                            Text(
                                pluralStringResource(
                                    R.plurals.batch_cbz_update_confirm,
                                    sheet.volumeCount,
                                    sheet.volumeCount,
                                ),
                            )
                        }
                    }
                },
            )
        }
    }
}

@Composable
private fun BatchCbzDiffCard(
    entry: BatchCbzVolumeDiff,
    outcome: CbzMetaUpdateOutcome?,
) {
    val emptyValue = stringResource(R.string.meta_no_value)
    QuietSection(contentPadding = PaddingValues(14.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = entry.displayName,
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (outcome != null) {
                    Text(
                        text = when (outcome) {
                            is CbzMetaUpdateOutcome.Updated -> textOf(ExecOutcome.Succeeded.textKey)
                            is CbzMetaUpdateOutcome.Failed -> textOf(ExecOutcome.Failed.textKey)
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = when (outcome) {
                            is CbzMetaUpdateOutcome.Updated -> MaterialTheme.colorScheme.primary
                            is CbzMetaUpdateOutcome.Failed -> MaterialTheme.colorScheme.error
                        },
                    )
                }
            }
            Text(
                text = entry.plan.targetDisplayName,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            when {
                entry.fieldChanges.isNotEmpty() -> {
                    HairlineDivider()
                    entry.fieldChanges.forEach { change ->
                        val before = change.beforeText.ifEmpty { emptyValue }
                        val after = change.afterText.ifEmpty { emptyValue }
                        Text(
                            text = "${textOf(change.field.textKey)}: $before → $after",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                entry.missingComicInfo -> Text(
                    text = stringResource(R.string.batch_cbz_update_missing_info),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.tertiary,
                )
                else -> Text(
                    text = stringResource(R.string.batch_cbz_update_no_field_diff),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (outcome is CbzMetaUpdateOutcome.Failed && !outcome.detail.isNullOrBlank()) {
                Text(
                    text = outcome.detail.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * 书架多选 · 批量打包页面（复用 [PackPreviewPage] 与 [ExecutionReportPage]）。
 */
@Composable
fun BatchPackScreen(
    volumes: List<ComicVolume>,
    rootPath: String,
    packExecutor: PackExecutorPort?,
    onVolumesChange: (List<ComicVolume>) -> Unit,
    onWorkspaceMutated: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onActivityRecorded: (ActivityKind, ExecutionReport) -> Unit = { _, _ -> },
    contentInsets: WindowInsets = WindowInsets.safeDrawing,
) {
    var activeVolumeId by remember(volumes.map { it.id }) {
        mutableStateOf(volumes.firstOrNull()?.id.orEmpty())
    }
    var conflictPolicy by remember { mutableStateOf(OutputConflictPolicy.Rename) }
    var sourcePolicy by remember { mutableStateOf(SourcePolicy.Keep) }
    var cleanEmptyDirs by remember { mutableStateOf(false) }
    var confirmFlow by remember { mutableStateOf(ConfirmFlowState()) }
    var packReport by remember { mutableStateOf<ExecutionReport?>(null) }
    var packUndoMessage by remember { mutableStateOf<Msg?>(null) }
    var executing by remember { mutableStateOf(false) }
    var cancelling by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf<TaskProgress?>(null) }
    var executionError by remember { mutableStateOf<String?>(null) }
    var cancelToken by remember { mutableStateOf<CancellationToken?>(null) }
    var preflight by remember { mutableStateOf<PackUiPreflight?>(null) }

    val scope = rememberCoroutineScope()
    val resources = LocalResources.current
    val currentExecutor by rememberUpdatedState(packExecutor)
    val scopedState = remember(rootPath, volumes, activeVolumeId) {
        val resolvedActive = volumes.firstOrNull { it.id == activeVolumeId }?.id
            ?: volumes.firstOrNull()?.id.orEmpty()
        LibraryState(
            rootPath = rootPath,
            volumes = volumes,
            activeVolumeId = resolvedActive,
        )
    }

    LaunchedEffect(volumes, conflictPolicy, sourcePolicy) {
        val executor = currentExecutor ?: return@LaunchedEffect
        if (volumes.isEmpty()) return@LaunchedEffect
        preflight = null
        val plans = buildPackagePlans(volumes, conflictPolicy, sourcePolicy)
        preflight = runCatching { executor.preflight(plans) }.getOrElse { err ->
            PackUiPreflight.Unavailable(err.message ?: err::class.simpleName ?: "")
        }
    }

    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(contentInsets),
        ) {
            BookplateTopBar(
                title = pluralStringResource(R.plurals.batch_pack_title, volumes.size, volumes.size),
                onBack = onBack,
            )
            val currentReport = packReport
            if (currentReport != null) {
                ExecutionReportPage(
                    report = currentReport,
                    undoMessage = packUndoMessage,
                    contentInsets = WindowInsets(0),
                    onUndoScope = { undoScope ->
                        packUndoMessage = performUndo(undoRecordOf(currentReport, undoScope)).message
                    },
                    onDone = onBack,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                )
            } else {
                PackPreviewPage(
                    libraryState = scopedState,
                    onLibraryChange = { next ->
                        activeVolumeId = next.activeVolumeId
                        onVolumesChange(next.volumes)
                    },
                    contentInsets = WindowInsets(0),
                    conflictPolicy = conflictPolicy,
                    sourcePolicy = sourcePolicy,
                    cleanEmptyDirs = cleanEmptyDirs,
                    onConflictPolicyChange = { conflictPolicy = it },
                    onSourcePolicyChange = { sourcePolicy = it },
                    onCleanEmptyDirsChange = { cleanEmptyDirs = it },
                    confirmFlow = confirmFlow,
                    onStartConfirm = {
                        val plans = buildPackagePlans(volumes, conflictPolicy, sourcePolicy)
                        val dangers = effectiveDangerActions(plans, cleanEmptyDirs)
                        confirmFlow = startConfirmFlow(
                            buildConfirmSequence(
                                dangers,
                                generalSummaryLines(plans, dangers),
                            ),
                        )
                    },
                    onConfirmStep = {
                        val (next, done) = confirmFlow.confirmCurrent()
                        confirmFlow = next
                        if (done) {
                            val plans = buildPackagePlans(volumes, conflictPolicy, sourcePolicy)
                            val executor = packExecutor
                            if (executor == null) {
                                val finished = executePackagePlans(plans)
                                packReport = finished
                                onActivityRecorded(ActivityKind.Package, finished)
                            } else {
                                val token = CancellationToken()
                                cancelToken = token
                                executing = true
                                cancelling = false
                                progress = null
                                executionError = null
                                scope.launch {
                                    val outcome = try {
                                        withCancellationToken(token) {
                                            executor.execute(
                                                plans = plans,
                                                token = token,
                                                onProgress = { p -> progress = p },
                                            )
                                        }
                                    } finally {
                                        executing = false
                                        cancelling = false
                                        cancelToken = null
                                    }
                                    when (outcome) {
                                        is PackUiOutcome.Done -> {
                                            packReport = outcome.report
                                            onActivityRecorded(ActivityKind.Package, outcome.report)
                                            onWorkspaceMutated()
                                        }
                                        is PackUiOutcome.Rejected -> {
                                            executionError = batchPackRejectionText(resources, outcome)
                                        }
                                        is PackUiOutcome.Error -> executionError = outcome.message
                                    }
                                }
                            }
                        }
                    },
                    onCancelConfirm = { confirmFlow = confirmFlow.cancel() },
                    onExecute = {},
                    showPlanSection = true,
                    onBack = onBack,
                    executing = executing,
                    progress = progress,
                    onCancelExecution = {
                        cancelling = true
                        cancelToken?.cancel()
                    },
                    cancelling = cancelling,
                    executionError = executionError,
                    pagePreflight = preflight,
                    showVolumeSelector = true,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                )
            }
        }
    }
}

private fun batchPackRejectionText(
    resources: android.content.res.Resources,
    outcome: PackUiOutcome.Rejected,
): String {
    val result = outcome.preflight
    val blocker = result.blockers.firstOrNull()
    return when (blocker) {
        is PackBlocker.SpaceInsufficient -> resources.getString(
            R.string.pack_error_space,
            formatPackBytes(blocker.shortfallBytes),
            formatPackBytes(result.availableBytes),
        )
        is PackBlocker.OutputNameCollision -> resources.getQuantityString(
            R.plurals.pack_error_collision,
            blocker.collidingCount,
            blocker.collidingCount,
            blocker.outputPath,
        ) + "\n" + resources.getString(R.string.pack_error_collision_hint)
        null -> resources.getString(R.string.pack_error_unknown)
    }
}

private fun formatPackBytes(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.ROOT, "%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024.0) return String.format(Locale.ROOT, "%.1f MB", mb)
    val gb = mb / 1024.0
    return String.format(Locale.ROOT, "%.2f GB", gb)
}
