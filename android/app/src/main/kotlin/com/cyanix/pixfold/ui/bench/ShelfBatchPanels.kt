package com.cyanix.pixfold.ui.bench

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalToggleButton
import androidx.compose.material3.FilledTonalToggleButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cyanix.pixfold.BatchCbzUpdateSessionController
import com.cyanix.pixfold.R
import com.cyanix.pixfold.data.task.ForegroundTaskKind
import com.cyanix.pixfold.data.task.PackTaskBus
import com.cyanix.pixfold.data.task.PackTaskRequest
import com.cyanix.pixfold.data.task.PackTaskSettled
import com.cyanix.pixfold.data.task.PackTaskState
import com.cyanix.pixfold.data.task.TaskNotificationTarget
import com.cyanix.pixfold.data.task.UpdateMetadataTaskRequest
import com.cyanix.pixfold.domain.bench.ActivityKind
import com.cyanix.pixfold.domain.bench.BatchCbzVolumeDiff
import com.cyanix.pixfold.domain.bench.BatchMetaDraft
import com.cyanix.pixfold.domain.bench.BatchMetaRevisionSheet
import com.cyanix.pixfold.domain.bench.BatchMetaTagsMode
import com.cyanix.pixfold.domain.bench.BatchMetaVolumeRevision
import com.cyanix.pixfold.domain.bench.TagLibraryState
import com.cyanix.pixfold.domain.bench.addSavedTags
import com.cyanix.pixfold.domain.bench.buildBatchCbzUpdateSheet
import com.cyanix.pixfold.domain.bench.buildBatchMetaRevisionSheet
import com.cyanix.pixfold.domain.bench.buildCbzUpdateReport
import com.cyanix.pixfold.domain.bench.recordTagUsage
import com.cyanix.pixfold.domain.bench.removeRecentTag
import com.cyanix.pixfold.domain.bench.removeSavedTag
import com.cyanix.pixfold.domain.bench.toggleFavoriteTag
import com.cyanix.pixfold.domain.comic.mergeAppendedTags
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
import com.cyanix.pixfold.domain.plan.UndoScope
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
import com.cyanix.pixfold.ui.components.PixFoldResponsiveContainer
import com.cyanix.pixfold.ui.components.PixFoldTwoPaneScaffold
import com.cyanix.pixfold.ui.library.PackExecutorPort
import com.cyanix.pixfold.ui.library.PackLiveProgress
import com.cyanix.pixfold.ui.library.PackPreflightPanel
import com.cyanix.pixfold.ui.library.PackPreviewPage
import com.cyanix.pixfold.ui.library.PackUiOutcome
import com.cyanix.pixfold.ui.library.PackUiPreflight
import com.cyanix.pixfold.ui.library.TAG_PACK_EXECUTION_ERROR
import com.cyanix.pixfold.ui.library.executePackWithLiveProgress
import com.cyanix.pixfold.ui.plan.ExecutionReportPage
import com.cyanix.pixfold.ui.plan.TAG_PLAN_CONFIRM
import com.cyanix.pixfold.ui.plan.TAG_REPORT_DONE
import com.cyanix.pixfold.ui.plan.TAG_REPORT_UNDO
import com.cyanix.pixfold.ui.plan.TAG_REPORT_UNDO_MESSAGE
import com.cyanix.pixfold.ui.plan.UndoScopeDialog
import com.cyanix.pixfold.ui.task.withCancellationToken
import com.cyanix.pixfold.ui.text.textOf
import com.cyanix.pixfold.ui.text.textOfOrNull
import com.cyanix.pixfold.ui.theme.dangerActionButtonColors
import com.cyanix.pixfold.ui.theme.pixFoldSurfaceBorder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import com.cyanix.pixfold.ui.theme.pixFoldSafeDrawingInsets

const val TAG_BATCH_META_PANEL = "batch-meta-panel"
const val TAG_BATCH_META_SERIES = "batch-meta-series"
const val TAG_BATCH_META_WRITER = "batch-meta-writer"
const val TAG_BATCH_META_LANGUAGE = "batch-meta-language"
const val TAG_BATCH_META_OUTPUT_DIR = "batch-meta-output-dir"
const val TAG_BATCH_META_TAGS_SECTION = "batch-meta-tags-section"
const val TAG_BATCH_META_TAGS_INPUT = "batch-meta-tags-input"
const val TAG_BATCH_META_TAGS_ADD = "batch-meta-tags-add"
const val TAG_BATCH_META_TAGS_LIBRARY = "batch-meta-tags-library"
const val TAG_BATCH_META_TAGS_APPEND = "batch-meta-tags-append"
const val TAG_BATCH_META_TAGS_REPLACE = "batch-meta-tags-replace"
const val TAG_BATCH_META_PROBING = "batch-meta-probing"
const val TAG_BATCH_META_FORCE = "batch-meta-force"
const val TAG_BATCH_META_REVIEW = "batch-meta-review"
const val TAG_BATCH_META_REVISION_LIST = "batch-meta-revision-list"
const val TAG_BATCH_META_APPLY = "batch-meta-apply"
const val TAG_BATCH_META_BACK = "batch-meta-back"

fun batchMetaTagChipTag(name: String) = "batch-meta-tag-chip-$name"
fun batchMetaTagQuickPickTag(name: String) = "batch-meta-tag-quick-$name"
fun batchMetaRevisionToggleTag(volumeId: String) = "batch-meta-revision-toggle-$volumeId"
fun batchMetaRevisionRowsTag(volumeId: String) = "batch-meta-revision-rows-$volumeId"

const val TAG_BATCH_CBZ_PANEL = "batch-cbz-panel"
const val TAG_BATCH_CBZ_PROBING = "batch-cbz-probing"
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
    tagLibraryState: TagLibraryState = TagLibraryState(),
    onTagLibraryChange: (TagLibraryState) -> Unit = {},
    isProbingSelectedCbz: Boolean = false,
    contentInsets: WindowInsets = pixFoldSafeDrawingInsets(),
    imeVisibleOverride: Boolean? = null,
) {
    var draft by remember { mutableStateOf(initialDraft) }
    var showRevision by remember { mutableStateOf(initialShowRevision) }
    var tagLibrarySheetOpen by remember { mutableStateOf(false) }
    val selectedVolumeIds = remember(selectedVolumes) { selectedVolumes.map { it.id } }
    var expandedVolumeIds by remember(initialShowRevision, selectedVolumeIds) {
        mutableStateOf<Set<String>>(selectedVolumeIds.toSet())
    }
    val revisionSheetState = remember(selectedVolumes) {
        derivedStateOf { buildBatchMetaRevisionSheet(selectedVolumes, draft) }
    }
    val onToggleVolume: (String) -> Unit = remember {
        { volumeId ->
            expandedVolumeIds = if (volumeId in expandedVolumeIds) {
                expandedVolumeIds - volumeId
            } else {
                expandedVolumeIds + volumeId
            }
        }
    }

    val revisionSheet = revisionSheetState.value
    val applyWithUsageRecord: () -> Unit = {
        if (draft.tags.isNotEmpty()) {
            onTagLibraryChange(recordTagUsage(tagLibraryState, draft.tags))
        }
        onApply(draft, revisionSheet)
    }

    PixFoldResponsiveContainer(
        modifier = modifier
            .fillMaxSize()
            .testTag(TAG_BATCH_META_PANEL),
        contentInsets = contentInsets,
    ) { layout ->
        BackHandler(enabled = true) {
            if (!layout.isTwoPane && showRevision) showRevision = false else onDismiss()
        }

        if (layout.isTwoPane) {
            PixFoldTwoPaneScaffold(
                contentInsets = contentInsets,
                imeVisibleOverride = imeVisibleOverride,
                header = {
                    BookplateTopBar(
                        title = stringResource(R.string.batch_meta_title),
                        onBack = onDismiss,
                    )
                },
                leftBody = {
                    BatchMetaFormColumn(
                        draft = draft,
                        onDraftChange = { draft = it },
                        revisionSheet = revisionSheet,
                        tagLibraryState = tagLibraryState,
                        onTagLibraryChange = onTagLibraryChange,
                        onOpenTagLibrary = { tagLibrarySheetOpen = true },
                        isProbingSelectedCbz = isProbingSelectedCbz,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        spacing = 10.dp,
                    )
                },
                leftFooter = {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilledTonalButton(
                            onClick = onDismiss,
                            shapes = ButtonDefaults.shapes(),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.common_cancel),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Button(
                            onClick = applyWithUsageRecord,
                            enabled = !isProbingSelectedCbz && draft.hasAnyActiveField && revisionSheet.changedRowCount > 0,
                            shapes = ButtonDefaults.shapes(),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag(TAG_BATCH_META_APPLY),
                        ) {
                            Text(
                                text = stringResource(R.string.batch_meta_revision_apply),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                },
                rightContent = { _, _ ->
                    BatchMetaRevisionListPane(
                        revisionSheet = revisionSheet,
                        hasAnyActiveField = draft.hasAnyActiveField,
                        expandedVolumeIds = expandedVolumeIds,
                        onToggleVolume = onToggleVolume,
                        showEmptyHint = true,
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                        modifier = Modifier.fillMaxSize(),
                    )
                },
            )
        } else {
            Surface(
                modifier = Modifier.fillMaxSize(),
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
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            item(key = "form-sections") {
                                BatchMetaFormColumn(
                                    draft = draft,
                                    onDraftChange = { draft = it },
                                    revisionSheet = revisionSheet,
                                    tagLibraryState = tagLibraryState,
                                    onTagLibraryChange = onTagLibraryChange,
                                    onOpenTagLibrary = { tagLibrarySheetOpen = true },
                                    isProbingSelectedCbz = isProbingSelectedCbz,
                                    spacing = 12.dp,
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
                                    enabled = !isProbingSelectedCbz && draft.hasAnyActiveField,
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
                        BatchMetaRevisionListPane(
                            revisionSheet = revisionSheet,
                            hasAnyActiveField = draft.hasAnyActiveField,
                            expandedVolumeIds = expandedVolumeIds,
                            onToggleVolume = onToggleVolume,
                            showEmptyHint = false,
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                        )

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
                                    onClick = applyWithUsageRecord,
                                    enabled = !isProbingSelectedCbz && revisionSheet.changedRowCount > 0,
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
    }

    if (tagLibrarySheetOpen) {
        TagLibrarySheet(
            selectedTags = draft.tags,
            libraryState = tagLibraryState,
            onToggleTag = { name ->
                val alreadySelected = draft.tags.any { it.equals(name, ignoreCase = true) }
                val nextTags = if (alreadySelected) {
                    draft.tags.filterNot { it.equals(name, ignoreCase = true) }
                } else {
                    mergeAppendedTags(draft.tags, listOf(name))
                }
                draft = draft.copy(tags = nextTags)
            },
            onAddSavedTags = { raw -> onTagLibraryChange(addSavedTags(tagLibraryState, raw)) },
            onRemoveSavedTag = { name -> onTagLibraryChange(removeSavedTag(tagLibraryState, name)) },
            onToggleFavorite = { name -> onTagLibraryChange(toggleFavoriteTag(tagLibraryState, name)) },
            onPromoteRecent = { name -> onTagLibraryChange(addSavedTags(tagLibraryState, listOf(name))) },
            onRemoveRecent = { name -> onTagLibraryChange(removeRecentTag(tagLibraryState, name)) },
            onDismiss = { tagLibrarySheetOpen = false },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun BatchMetaFormColumn(
    draft: BatchMetaDraft,
    onDraftChange: (BatchMetaDraft) -> Unit,
    revisionSheet: BatchMetaRevisionSheet,
    tagLibraryState: TagLibraryState,
    onTagLibraryChange: (TagLibraryState) -> Unit,
    onOpenTagLibrary: () -> Unit,
    isProbingSelectedCbz: Boolean,
    spacing: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier,
) {
    var languageMenuExpanded by remember { mutableStateOf(false) }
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

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(spacing),
    ) {
        if (isProbingSelectedCbz) {
            QuietSection(
                modifier = Modifier.testTag(TAG_BATCH_META_PROBING),
                contentPadding = PaddingValues(14.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.batch_meta_probing_cbz),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }
        }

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
                        onDraftChange(draft.copy(series = next.replace("\n", "").replace("\r", "")))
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
                        onDraftChange(draft.copy(writer = next.replace("\n", "").replace("\r", "")))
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
                                onDraftChange(draft.copy(language = null))
                                languageMenuExpanded = false
                            },
                        )
                        LangChoice.entries.forEach { choice ->
                            DropdownMenuItem(
                                text = { Text(textOf(choice.textKey)) },
                                onClick = {
                                    onDraftChange(draft.copy(language = choice))
                                    languageMenuExpanded = false
                                },
                            )
                        }
                    }
                }
            }
        }

        QuietSection(
            modifier = Modifier.testTag(TAG_BATCH_META_TAGS_SECTION),
            contentPadding = PaddingValues(14.dp),
        ) {
            val libraryCd = stringResource(R.string.meta_tags_library_cd)
            val appendSelected = draft.tagsMode == BatchMetaTagsMode.Append
            val replaceSelected = draft.tagsMode == BatchMetaTagsMode.Replace
            val toggleColors = FilledTonalToggleButtonDefaults.colors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                checkedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                checkedContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.workbench_meta_group_tags),
                        style = MaterialTheme.typography.titleSmallEmphasized,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    FilledTonalButton(
                        onClick = onOpenTagLibrary,
                        shapes = ButtonDefaults.shapes(),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag(TAG_BATCH_META_TAGS_LIBRARY)
                            .semantics { contentDescription = libraryCd },
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_bookmarks),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.meta_tags_library_btn),
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
                HairlineDivider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FilledTonalToggleButton(
                        checked = appendSelected,
                        onCheckedChange = {
                            onDraftChange(draft.copy(tagsMode = BatchMetaTagsMode.Append))
                        },
                        shapes = ButtonGroupDefaults.connectedLeadingButtonShapes(),
                        colors = toggleColors,
                        border = if (!appendSelected) pixFoldSurfaceBorder() else null,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .heightIn(min = 48.dp)
                            .testTag(TAG_BATCH_META_TAGS_APPEND),
                    ) {
                        Text(
                            text = stringResource(R.string.batch_meta_tags_mode_append),
                            style = if (appendSelected) {
                                MaterialTheme.typography.labelLargeEmphasized
                            } else {
                                MaterialTheme.typography.labelLarge
                            },
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    FilledTonalToggleButton(
                        checked = replaceSelected,
                        onCheckedChange = {
                            onDraftChange(draft.copy(tagsMode = BatchMetaTagsMode.Replace))
                        },
                        shapes = ButtonGroupDefaults.connectedTrailingButtonShapes(),
                        colors = toggleColors,
                        border = if (!replaceSelected) pixFoldSurfaceBorder() else null,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .heightIn(min = 48.dp)
                            .testTag(TAG_BATCH_META_TAGS_REPLACE),
                    ) {
                        Text(
                            text = stringResource(R.string.batch_meta_tags_mode_replace),
                            style = if (replaceSelected) {
                                MaterialTheme.typography.labelLargeEmphasized
                            } else {
                                MaterialTheme.typography.labelLarge
                            },
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                TagChipsEditor(
                    tags = draft.tags,
                    libraryState = tagLibraryState,
                    onAddTags = { toAdd ->
                        onDraftChange(draft.copy(tags = mergeAppendedTags(draft.tags, toAdd)))
                        onTagLibraryChange(recordTagUsage(tagLibraryState, toAdd))
                    },
                    onRemoveTag = { target ->
                        onDraftChange(
                            draft.copy(tags = draft.tags.filterNot { it.equals(target, ignoreCase = true) }),
                        )
                    },
                    inputTag = TAG_BATCH_META_TAGS_INPUT,
                    addButtonTag = TAG_BATCH_META_TAGS_ADD,
                    chipTag = ::batchMetaTagChipTag,
                    quickPickTag = ::batchMetaTagQuickPickTag,
                )
                if (replaceSelected && draft.tags.isEmpty()) {
                    Text(
                        text = stringResource(R.string.batch_meta_tags_replace_empty_hint),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.tertiary,
                    )
                }
            }
        }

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
                        onDraftChange(draft.copy(outputDir = next.replace("\n", "").replace("\r", "")))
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

        FilterChip(
            selected = draft.forceOverrideExceptions,
            onClick = {
                onDraftChange(draft.copy(forceOverrideExceptions = !draft.forceOverrideExceptions))
            },
            label = { Text(stringResource(R.string.batch_meta_force_override)) },
            modifier = Modifier
                .heightIn(min = 48.dp)
                .testTag(TAG_BATCH_META_FORCE),
        )
    }
}

@Composable
private fun BatchMetaRevisionListPane(
    revisionSheet: BatchMetaRevisionSheet,
    hasAnyActiveField: Boolean,
    expandedVolumeIds: Set<String>,
    onToggleVolume: (String) -> Unit,
    showEmptyHint: Boolean,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier.testTag(TAG_BATCH_META_REVISION_LIST),
        contentPadding = contentPadding,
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
        if (showEmptyHint && !hasAnyActiveField) {
            item(key = "revision-empty-hint") {
                QuietSection(contentPadding = PaddingValues(14.dp)) {
                    Text(
                        text = stringResource(R.string.batch_meta_scope_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            items(
                items = revisionSheet.volumeRevisions,
                key = { it.volumeId },
            ) { revision ->
                BatchMetaRevisionCard(
                    revision = revision,
                    expanded = revision.volumeId in expandedVolumeIds,
                    onToggle = onToggleVolume,
                )
            }
        }
    }
}

@Composable
private fun BatchMetaRevisionCard(
    revision: BatchMetaVolumeRevision,
    expanded: Boolean,
    onToggle: (String) -> Unit,
) {
    val emptyValue = stringResource(R.string.meta_no_value)
    QuietSection(contentPadding = PaddingValues(0.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clickable(role = Role.Button, onClick = { onToggle(revision.volumeId) })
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
    contentInsets: WindowInsets = pixFoldSafeDrawingInsets(),
    sessionController: BatchCbzUpdateSessionController? = null,
    imeVisibleOverride: Boolean? = null,
    workspaceTreeUri: String? = null,
    workspaceRootName: String = "",
    foregroundMetaEnqueuer: ((UpdateMetadataTaskRequest) -> Boolean)? = null,
    isProbingSelectedCbz: Boolean = false,
) {
    val sheet = remember(selectedVolumes, probedById) {
        buildBatchCbzUpdateSheet(selectedVolumes, probedById)
    }
    var localRunning by remember { mutableStateOf(false) }
    var localCancelling by remember { mutableStateOf(false) }
    var localCancelToken by remember { mutableStateOf<CancellationToken?>(null) }
    var localCurrentIndex by remember { mutableIntStateOf(0) }
    var localCurrentTotal by remember { mutableIntStateOf(0) }
    var localCurrentName by remember { mutableStateOf("") }
    var localOutcomes by remember { mutableStateOf<Map<String, CbzMetaUpdateOutcome>>(emptyMap()) }
    var localFinishedOnce by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    SideEffect {
        sessionController?.updateCallbacks(
            onVolumeUpdated = onVolumeUpdated,
            onWorkspaceMutated = onWorkspaceMutated,
            onActivityRecorded = onActivityRecorded,
        )
    }

    val running = sessionController?.running ?: localRunning
    val cancelling = sessionController?.cancelling ?: localCancelling
    val currentIndex = sessionController?.currentIndex ?: localCurrentIndex
    val currentTotal = sessionController?.currentTotal ?: localCurrentTotal
    val currentName = sessionController?.currentName ?: localCurrentName
    val outcomes = sessionController?.outcomes ?: localOutcomes
    val finishedOnce = sessionController?.finishedOnce ?: localFinishedOnce

    val failedEntries = remember(sheet.entries, outcomes) {
        sheet.entries.filter {
            val outcome = outcomes[it.volume.id]
            outcome is CbzMetaUpdateOutcome.Failed && outcome.reason != UpdateFailure.Cancelled
        }
    }
    val succeededCount = remember(outcomes) {
        outcomes.values.count { it is CbzMetaUpdateOutcome.Updated }
    }
    val cancelledCount = remember(outcomes) {
        outcomes.values.count { it is CbzMetaUpdateOutcome.Failed && it.reason == UpdateFailure.Cancelled }
    }
    val failedCount = remember(outcomes) {
        outcomes.values.count { it is CbzMetaUpdateOutcome.Failed && it.reason != UpdateFailure.Cancelled }
    }

    val dismissPanel: () -> Unit = {
        sessionController?.reset()
        onDismiss()
    }

    val hasUpdateBackend = metaUpdater != null || (foregroundMetaEnqueuer != null && workspaceTreeUri != null)

    fun runBatch(targets: List<BatchCbzVolumeDiff>) {
        if (targets.isEmpty() || !hasUpdateBackend) return
        if (sessionController != null) {
            sessionController.start(
                targets = targets,
                metaUpdater = metaUpdater,
                onVolumeUpdated = onVolumeUpdated,
                onWorkspaceMutated = onWorkspaceMutated,
                onActivityRecorded = onActivityRecorded,
                workspaceTreeUri = workspaceTreeUri,
                workspaceRootName = workspaceRootName,
                foregroundMetaEnqueuer = foregroundMetaEnqueuer,
            )
            return
        }
        val updater = metaUpdater ?: return
        val token = CancellationToken()
        localCancelToken = token
        localCancelling = false
        localRunning = true
        localCurrentIndex = 0
        localCurrentTotal = targets.size
        localCurrentName = targets.first().displayName
        val nextOutcomes = localOutcomes.toMutableMap()
        targets.forEach { nextOutcomes.remove(it.volume.id) }
        localOutcomes = nextOutcomes

        scope.launch {
            var anyUpdated = false
            try {
                for ((idx, entry) in targets.withIndex()) {
                    if (token.isCancelled) {
                        val cancelledMap = localOutcomes.toMutableMap()
                        cancelledMap[entry.volume.id] = CbzMetaUpdateOutcome.Failed(UpdateFailure.Cancelled)
                        localOutcomes = cancelledMap
                        continue
                    }
                    localCurrentIndex = idx + 1
                    localCurrentName = entry.displayName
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
                    val updatedMap = localOutcomes.toMutableMap()
                    updatedMap[entry.volume.id] = result
                    localOutcomes = updatedMap
                    if (result is CbzMetaUpdateOutcome.Updated) {
                        anyUpdated = true
                        onVolumeUpdated(withComicInfoValues(entry.volume, entry.plan.comicInfoXml))
                    }
                }
            } finally {
                localRunning = false
                localCancelling = false
                localCancelToken = null
                if (localOutcomes.isNotEmpty()) {
                    localFinishedOnce = true
                    val reportEntries = targets.mapNotNull { e ->
                        val outcome = localOutcomes[e.volume.id] ?: return@mapNotNull null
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

    val cancelAction: () -> Unit = {
        if (sessionController != null) {
            sessionController.cancel()
        } else {
            localCancelling = true
            localCancelToken?.cancel()
        }
    }

    val summaryHeader: @Composable () -> Unit = {
        QuietSection(contentPadding = PaddingValues(14.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = if (finishedOnce) {
                        if (cancelledCount > 0 && failedCount == 0) {
                            stringResource(
                                R.string.batch_cbz_update_result_cancelled,
                                succeededCount,
                                cancelledCount,
                            )
                        } else {
                            stringResource(
                                R.string.batch_cbz_update_result_summary,
                                succeededCount,
                                failedCount,
                            )
                        }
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
                            if (!hasUpdateBackend) {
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
                val bannerError = when {
                    sessionController?.busyError == true -> stringResource(R.string.pack_error_busy)
                    else -> sessionController?.errorMessage
                }
                if (!bannerError.isNullOrBlank()) {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = bannerError,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        )
                    }
                }
                if (isProbingSelectedCbz) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag(TAG_BATCH_CBZ_PROBING),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.batch_meta_probing_cbz),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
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

    val leadingActionButton: @Composable (Modifier) -> Unit = { btnMod ->
        if (running) {
            FilledTonalButton(
                onClick = cancelAction,
                enabled = !cancelling,
                shapes = ButtonDefaults.shapes(),
                modifier = btnMod.heightIn(min = 48.dp),
            ) {
                Text(
                    text = stringResource(
                        if (cancelling) R.string.update_meta_cancelling else R.string.common_cancel,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        } else if (finishedOnce && failedEntries.isNotEmpty()) {
            FilledTonalButton(
                onClick = { runBatch(failedEntries) },
                shapes = ButtonDefaults.shapes(),
                modifier = btnMod
                    .heightIn(min = 48.dp)
                    .testTag(TAG_BATCH_CBZ_RETRY),
            ) {
                Text(
                    text = pluralStringResource(
                        R.plurals.batch_cbz_update_retry_failed,
                        failedEntries.size,
                        failedEntries.size,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        } else {
            FilledTonalButton(
                onClick = dismissPanel,
                shapes = ButtonDefaults.shapes(),
                modifier = btnMod
                    .heightIn(min = 48.dp)
                    .testTag(TAG_BATCH_CBZ_CANCEL),
            ) {
                Text(
                    text = stringResource(R.string.common_cancel),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }

    val trailingActionButton: @Composable (Modifier) -> Unit = { btnMod ->
        if (!running && finishedOnce) {
            Button(
                onClick = dismissPanel,
                shapes = ButtonDefaults.shapes(),
                modifier = btnMod
                    .heightIn(min = 48.dp)
                    .testTag(TAG_BATCH_CBZ_DONE),
            ) {
                Text(
                    text = stringResource(R.string.report_done),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        } else if (!running) {
            Button(
                onClick = { runBatch(sheet.entries) },
                enabled = hasUpdateBackend && sheet.entries.isNotEmpty() && !isProbingSelectedCbz,
                shapes = ButtonDefaults.shapes(),
                modifier = btnMod
                    .heightIn(min = 48.dp)
                    .testTag(TAG_BATCH_CBZ_CONFIRM),
            ) {
                Text(
                    text = pluralStringResource(
                        R.plurals.batch_cbz_update_confirm,
                        sheet.volumeCount,
                        sheet.volumeCount,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }

    BackHandler(enabled = !running) {
        dismissPanel()
    }

    PixFoldResponsiveContainer(
        modifier = modifier
            .fillMaxSize()
            .testTag(TAG_BATCH_CBZ_PANEL),
        contentInsets = contentInsets,
    ) { layout ->
        if (layout.isTwoPane) {
            PixFoldTwoPaneScaffold(
                contentInsets = contentInsets,
                imeVisibleOverride = imeVisibleOverride,
                header = {
                    BookplateTopBar(
                        title = stringResource(R.string.batch_cbz_update_title),
                        onBack = if (running) null else dismissPanel,
                    )
                },
                leftBody = {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        summaryHeader()
                    }
                },
                leftFooter = {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        leadingActionButton(Modifier.weight(1f))
                        if (!running) {
                            trailingActionButton(Modifier.weight(1f))
                        }
                    }
                },
                rightContent = { _, _ ->
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(items = sheet.entries, key = { it.volume.id }) { entry ->
                            BatchCbzDiffCard(
                                entry = entry,
                                outcome = outcomes[entry.volume.id],
                            )
                        }
                    }
                },
            )
        } else {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.surface,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(contentInsets),
                ) {
                    BookplateTopBar(
                        title = stringResource(R.string.batch_cbz_update_title),
                        onBack = if (running) null else dismissPanel,
                    )

                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        item(key = "cbz-update-header") {
                            summaryHeader()
                        }

                        items(items = sheet.entries, key = { it.volume.id }) { entry ->
                            BatchCbzDiffCard(
                                entry = entry,
                                outcome = outcomes[entry.volume.id],
                            )
                        }
                    }

                    PageActionBar(
                        leading = { leadingActionButton(Modifier) },
                        trailing = { trailingActionButton(Modifier) },
                    )
                }
            }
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
                    val isCancelled = outcome is CbzMetaUpdateOutcome.Failed &&
                        outcome.reason == UpdateFailure.Cancelled
                    Text(
                        text = when {
                            outcome is CbzMetaUpdateOutcome.Updated -> textOf(ExecOutcome.Succeeded.textKey)
                            isCancelled -> stringResource(R.string.batch_cbz_update_status_cancelled)
                            else -> textOf(ExecOutcome.Failed.textKey)
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = when {
                            outcome is CbzMetaUpdateOutcome.Updated -> MaterialTheme.colorScheme.primary
                            isCancelled -> MaterialTheme.colorScheme.onSurfaceVariant
                            else -> MaterialTheme.colorScheme.error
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
            if (outcome is CbzMetaUpdateOutcome.Failed &&
                outcome.reason != UpdateFailure.Cancelled &&
                !outcome.detail.isNullOrBlank()
            ) {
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
    foregroundPackLauncher: com.cyanix.pixfold.ui.library.ForegroundPackLauncher? = null,
    onActivityRecorded: (ActivityKind, ExecutionReport) -> Unit = { _, _ -> },
    contentInsets: WindowInsets = pixFoldSafeDrawingInsets(),
    probingArchives: Boolean = false,
) {
    var activeVolumeId by remember {
        mutableStateOf(volumes.firstOrNull()?.id.orEmpty())
    }
    var conflictPolicy by remember { mutableStateOf(OutputConflictPolicy.Rename) }
    var sourcePolicy by remember { mutableStateOf(SourcePolicy.Keep) }
    var cleanEmptyDirs by remember { mutableStateOf(false) }
    var confirmFlow by remember { mutableStateOf(ConfirmFlowState()) }
    var packReport by remember { mutableStateOf<ExecutionReport?>(null) }
    var reportEpoch by remember { mutableIntStateOf(0) }
    var packUndoMessage by remember { mutableStateOf<Msg?>(null) }
    var executing by remember { mutableStateOf(false) }
    var cancelling by remember { mutableStateOf(false) }
    val liveProgressState = remember { mutableStateOf<PackLiveProgress?>(null) }
    var executionError by remember { mutableStateOf<String?>(null) }
    var cancelToken by remember { mutableStateOf<CancellationToken?>(null) }
    var preflight by remember { mutableStateOf<PackUiPreflight?>(null) }

    val scope = rememberCoroutineScope()
    val resources = LocalResources.current
    val currentExecutor by rememberUpdatedState(packExecutor)
    val currentForegroundLauncher by rememberUpdatedState(foregroundPackLauncher)
    val busState by PackTaskBus.state.collectAsState()
    val fgRunning = (busState as? PackTaskState.Running)?.takeIf {
        foregroundPackLauncher != null &&
            it.ownerTag == foregroundPackLauncher.ownerTag &&
            it.kind == ForegroundTaskKind.Pack
    }

    LaunchedEffect(busState, foregroundPackLauncher?.ownerTag) {
        val owner = foregroundPackLauncher?.ownerTag ?: return@LaunchedEffect
        val outcome = PackTaskBus.consumeResultFor(owner) ?: return@LaunchedEffect
        when (outcome) {
            is PackTaskSettled.Done -> {
                packReport = outcome.report
                reportEpoch++
                onActivityRecorded(ActivityKind.Package, outcome.report)
                onWorkspaceMutated()
            }
            is PackTaskSettled.Cancelled -> {
                packReport = outcome.report
                reportEpoch++
                onActivityRecorded(ActivityKind.Package, outcome.report)
                onWorkspaceMutated()
            }
            is PackTaskSettled.Rejected -> executionError = outcome.message
            is PackTaskSettled.Error -> executionError = outcome.message
            is PackTaskSettled.MetaUpdateDone -> Unit
        }
    }

    val effectiveExecuting = executing || fgRunning != null
    val effectiveCancelling = if (fgRunning != null) fgRunning.cancelling else cancelling
    val scopedState = remember(rootPath, volumes, activeVolumeId) {
        val resolvedActive = volumes.firstOrNull { it.id == activeVolumeId }?.id
            ?: volumes.firstOrNull()?.id.orEmpty()
        LibraryState(
            rootPath = rootPath,
            volumes = volumes,
            activeVolumeId = resolvedActive,
        )
    }
    val effectiveLiveProgressProvider: () -> PackLiveProgress? = {
        if (fgRunning != null) {
            PackLiveProgress(
                progress = fgRunning.progress,
                pageDone = fgRunning.pageDone,
                pageTotal = fgRunning.pageTotal,
                pagePhase = fgRunning.pagePhase,
                volumeLabel = fgRunning.currentItemName
                    ?: scopedState.activeVolume.dirPath.ifEmpty { scopedState.activeVolume.cbzFileName },
            )
        } else {
            liveProgressState.value
        }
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

    val startConfirmAction: () -> Unit = {
        val plans = buildPackagePlans(volumes, conflictPolicy, sourcePolicy)
        val dangers = effectiveDangerActions(plans, cleanEmptyDirs)
        confirmFlow = startConfirmFlow(
            buildConfirmSequence(
                dangers,
                generalSummaryLines(plans, dangers),
            ),
        )
    }

    val confirmStepAction: () -> Unit = {
        val (next, done) = confirmFlow.confirmCurrent()
        confirmFlow = next
        if (done) {
            val plans = buildPackagePlans(volumes, conflictPolicy, sourcePolicy)
            val fgLauncher = currentForegroundLauncher
            val executor = packExecutor
            if (fgLauncher != null) {
                executionError = null
                val request = PackTaskRequest(
                    treeUri = fgLauncher.treeUri,
                    rootDisplayName = fgLauncher.rootDisplayName,
                    plans = plans,
                    workspaceName = fgLauncher.workspaceName,
                    ownerTag = fgLauncher.ownerTag,
                    returnTarget = TaskNotificationTarget.ResumeCurrentScreen,
                )
                val accepted = try {
                    fgLauncher.enqueue(request)
                } catch (err: Exception) {
                    executionError = err.message ?: resources.getString(R.string.pack_error_unknown)
                    null
                }
                if (accepted == false) {
                    executionError = resources.getString(R.string.pack_error_busy)
                }
            } else if (executor == null) {
                val finished = executePackagePlans(plans)
                packReport = finished
                reportEpoch++
                onActivityRecorded(ActivityKind.Package, finished)
            } else {
                val token = CancellationToken()
                cancelToken = token
                executing = true
                cancelling = false
                liveProgressState.value = null
                executionError = null
                scope.launch {
                    val outcome = try {
                        executePackWithLiveProgress(
                            executor = executor,
                            plans = plans,
                            token = token,
                            onLiveProgress = { p -> liveProgressState.value = p },
                        )
                    } finally {
                        executing = false
                        cancelling = false
                        cancelToken = null
                        liveProgressState.value = null
                    }
                    when (outcome) {
                        is PackUiOutcome.Done -> {
                            packReport = outcome.report
                            reportEpoch++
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
    }

    val cancelExecutionAction: () -> Unit = {
        if (fgRunning != null) {
            PackTaskBus.requestCancel()
        } else {
            cancelling = true
            cancelToken?.cancel()
        }
    }

    val currentReport = packReport
    var packUndoScopeDialogOpen by remember(reportEpoch) { mutableStateOf(false) }
    val pageTitle = pluralStringResource(R.plurals.batch_pack_title, volumes.size, volumes.size)
    val confirmCd = stringResource(R.string.pack_confirm_cd)
    val undoLabel = stringResource(R.string.report_undo)
    val doneLabel = stringResource(R.string.report_done)

    PixFoldResponsiveContainer(
        modifier = modifier.fillMaxSize(),
        contentInsets = contentInsets,
    ) { layout ->
        if (layout.isTwoPane) {
            PixFoldTwoPaneScaffold(
                contentInsets = contentInsets,
                header = {
                    BookplateTopBar(
                        title = pageTitle,
                        onBack = onBack,
                    )
                },
                leftBody = {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (currentReport != null) {
                            QuietSection(contentPadding = PaddingValues(14.dp)) {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        text = pageTitle,
                                        style = MaterialTheme.typography.titleSmallEmphasized.withTnum(),
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    if (!currentReport.canUndo) {
                                        Text(
                                            text = stringResource(R.string.report_nothing_to_undo),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    textOfOrNull(packUndoMessage)?.let { message ->
                                        Text(
                                            text = message,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.tertiary,
                                            modifier = Modifier.testTag(TAG_REPORT_UNDO_MESSAGE),
                                        )
                                    }
                                }
                            }
                        } else {
                            QuietSection(contentPadding = PaddingValues(14.dp)) {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text = pageTitle,
                                        style = MaterialTheme.typography.titleSmallEmphasized.withTnum(),
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    val activeVol = scopedState.activeVolume
                                    Text(
                                        text = activeVol.title.ifEmpty { activeVol.id },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            if (probingArchives) {
                                Text(
                                    text = stringResource(R.string.workbench_archive_loading),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (preflight != null) {
                                PackPreflightPanel(
                                    preflight = requireNotNull(preflight),
                                    horizontalPadding = 0.dp,
                                )
                            }
                            if (executionError != null) {
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = MaterialTheme.shapes.large,
                                    color = MaterialTheme.colorScheme.errorContainer,
                                ) {
                                    Text(
                                        text = executionError.orEmpty(),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 8.dp)
                                            .testTag(TAG_PACK_EXECUTION_ERROR),
                                    )
                                }
                            }
                        }
                    }
                },
                leftFooter = if (currentReport != null || !effectiveExecuting) {
                    {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (currentReport != null) {
                                Button(
                                    onClick = {
                                        if (currentReport.needsUndoWarning) {
                                            packUndoScopeDialogOpen = true
                                        } else {
                                            packUndoMessage = performUndo(
                                                undoRecordOf(currentReport, UndoScope.ThisRun),
                                            ).message
                                        }
                                    },
                                    enabled = currentReport.canUndo,
                                    shapes = ButtonDefaults.shapes(),
                                    colors = dangerActionButtonColors(),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag(TAG_REPORT_UNDO)
                                        .semantics { contentDescription = undoLabel },
                                ) {
                                    Text(
                                        text = undoLabel,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Button(
                                    onClick = onBack,
                                    shapes = ButtonDefaults.shapes(),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag(TAG_REPORT_DONE)
                                        .semantics { contentDescription = doneLabel },
                                ) {
                                    Text(
                                        text = doneLabel,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            } else {
                                Button(
                                    onClick = startConfirmAction,
                                    enabled = !probingArchives,
                                    shapes = ButtonDefaults.shapes(),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag(TAG_PLAN_CONFIRM)
                                        .semantics { contentDescription = confirmCd },
                                ) {
                                    Text(stringResource(R.string.pack_confirm))
                                }
                            }
                        }
                    }
                } else {
                    null
                },
                rightContent = { _, _ ->
                    if (currentReport != null) {
                        ExecutionReportPage(
                            report = currentReport,
                            undoMessage = packUndoMessage,
                            contentInsets = WindowInsets(0),
                            showActionBar = false,
                            onUndoScope = { undoScope ->
                                packUndoMessage = performUndo(undoRecordOf(currentReport, undoScope)).message
                            },
                            onDone = onBack,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        PackPreviewPage(
                            libraryState = scopedState,
                            onLibraryChange = { next ->
                                activeVolumeId = next.activeVolumeId
                                onVolumesChange(next.volumes)
                            },
                            contentInsets = WindowInsets(0),
                            showActionBar = false,
                            showPreflightAndError = false,
                            conflictPolicy = conflictPolicy,
                            sourcePolicy = sourcePolicy,
                            cleanEmptyDirs = cleanEmptyDirs,
                            onConflictPolicyChange = { conflictPolicy = it },
                            onSourcePolicyChange = { sourcePolicy = it },
                            onCleanEmptyDirsChange = { cleanEmptyDirs = it },
                            confirmFlow = confirmFlow,
                            onStartConfirm = startConfirmAction,
                            onConfirmStep = confirmStepAction,
                            onCancelConfirm = { confirmFlow = confirmFlow.cancel() },
                            onExecute = {},
                            showPlanSection = true,
                            onBack = onBack,
                            executing = effectiveExecuting,
                            liveProgressProvider = effectiveLiveProgressProvider,
                            onCancelExecution = cancelExecutionAction,
                            cancelling = effectiveCancelling,
                            executionError = executionError,
                            pagePreflight = preflight,
                            showVolumeSelector = true,
                            confirmEnabled = !probingArchives,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                },
            )
        } else {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.surface,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(contentInsets),
                ) {
                    BookplateTopBar(
                        title = pageTitle,
                        onBack = onBack,
                    )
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
                            onStartConfirm = startConfirmAction,
                            onConfirmStep = confirmStepAction,
                            onCancelConfirm = { confirmFlow = confirmFlow.cancel() },
                            onExecute = {},
                            showPlanSection = true,
                            onBack = onBack,
                            executing = effectiveExecuting,
                            liveProgressProvider = effectiveLiveProgressProvider,
                            onCancelExecution = cancelExecutionAction,
                            cancelling = effectiveCancelling,
                            executionError = executionError,
                            pagePreflight = preflight,
                            showVolumeSelector = true,
                            confirmEnabled = !probingArchives,
                            topHeaderContent = if (probingArchives) {
                                {
                                    Text(
                                        text = stringResource(R.string.workbench_archive_loading),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                    )
                                }
                            } else {
                                null
                            },
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }

    if (packUndoScopeDialogOpen && currentReport != null) {
        UndoScopeDialog(
            overwrittenCount = currentReport.overwrittenCount,
            onChoose = { undoScope ->
                packUndoScopeDialogOpen = false
                packUndoMessage = performUndo(undoRecordOf(currentReport, undoScope)).message
            },
            onCancel = { packUndoScopeDialogOpen = false },
        )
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
