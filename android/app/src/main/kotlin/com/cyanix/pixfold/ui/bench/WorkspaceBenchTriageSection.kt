package com.cyanix.pixfold.ui.bench

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cyanix.pixfold.R
import com.cyanix.pixfold.domain.bench.CandidateDisposition
import com.cyanix.pixfold.domain.bench.CandidateKind
import com.cyanix.pixfold.domain.bench.TriageCandidate
import com.cyanix.pixfold.domain.bench.TriageGroupingMode
import com.cyanix.pixfold.domain.bench.TriageTreeNode
import com.cyanix.pixfold.domain.bench.WorkspaceBenchState
import com.cyanix.pixfold.domain.bench.buildTriageTree
import com.cyanix.pixfold.domain.bench.changeCandidateKind
import com.cyanix.pixfold.domain.bench.confirmAllHighConfidence
import com.cyanix.pixfold.domain.bench.confirmCandidate
import com.cyanix.pixfold.domain.bench.filterActiveCandidates
import com.cyanix.pixfold.domain.bench.ignoreCandidate
import com.cyanix.pixfold.domain.bench.mergeCandidates
import com.cyanix.pixfold.domain.bench.restoreCandidate
import com.cyanix.pixfold.domain.bench.splitCandidate
import com.cyanix.pixfold.domain.bench.switchGroupingMode
import com.cyanix.pixfold.domain.bench.toggleFolderExpanded
import com.cyanix.pixfold.domain.model.ImageCollection
import com.cyanix.pixfold.domain.source.ProbedSource
import com.cyanix.pixfold.ui.components.PixFoldSegmentedItem

/**
 * 待整理分区共享 UI 状态（单栏与双栏共用同一状态机，零复制）。
 */
internal class TriagePaneState {
    var mergeMode by mutableStateOf(false)
    var mergeSelection by mutableStateOf(emptySet<String>())
    var ignoredExpanded by mutableStateOf(false)
    var kindDialogTarget by mutableStateOf<TriageCandidate?>(null)
}

@Composable
internal fun rememberTriagePaneState(workspaceKey: String?): TriagePaneState =
    remember(workspaceKey) { TriagePaneState() }

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun TriageControlsSection(
    collections: List<ImageCollection>,
    benchState: WorkspaceBenchState,
    triageState: TriagePaneState,
    totalDirCount: Int,
    totalImageCount: Int,
    nestedWarningCount: Int,
    onBenchStateChange: (WorkspaceBenchState) -> Unit,
    modifier: Modifier = Modifier,
    compactHeight: Boolean = false,
) {
    val emptyDirCount = remember(collections) {
        collections.count { !it.isArchive && it.images.isEmpty() }
    }
    val dirsPart = pluralStringResource(R.plurals.triage_summary_dirs, totalDirCount, totalDirCount)
    val imagesPart = pluralStringResource(R.plurals.triage_summary_images, totalImageCount, totalImageCount)
    val summaryLine = if (emptyDirCount > 0) {
        val emptyPart = pluralStringResource(
            R.plurals.triage_summary_empty_dirs,
            emptyDirCount,
            emptyDirCount,
        )
        "$dirsPart · $imagesPart · $emptyPart"
    } else {
        "$dirsPart · $imagesPart"
    }
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(if (compactHeight) 4.dp else 8.dp),
    ) {
        Text(
            text = summaryLine,
            style = if (compactHeight) {
                MaterialTheme.typography.labelLargeEmphasized.withTnum()
            } else {
                MaterialTheme.typography.bodyMediumEmphasized.withTnum()
            },
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (!triageState.mergeMode) {
            BookplateSegmentedSwitch(
                options = listOf(
                    stringResource(R.string.triage_group_by_dir),
                    stringResource(R.string.triage_group_by_prefix),
                ),
                selectedIndex = if (benchState.groupingMode == TriageGroupingMode.ByDirectory) 0 else 1,
                onSelect = { index ->
                    val target = if (index == 0) {
                        TriageGroupingMode.ByDirectory
                    } else {
                        TriageGroupingMode.ByFilenamePrefix
                    }
                    onBenchStateChange(switchGroupingMode(benchState, collections, target))
                },
                optionTags = listOf(TAG_TRIAGE_GROUP_DIR, TAG_TRIAGE_GROUP_PREFIX),
                selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                selectedContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            )
        }
        if (nestedWarningCount > 0) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_warning_triangle),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = pluralStringResource(
                        R.plurals.triage_nested_warning,
                        nestedWarningCount,
                        nestedWarningCount,
                    ),
                    style = MaterialTheme.typography.bodySmall.withTnum(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun TriageFooterActions(
    benchState: WorkspaceBenchState,
    triageState: TriagePaneState,
    onBenchStateChange: (WorkspaceBenchState) -> Unit,
    modifier: Modifier = Modifier,
    compactHeight: Boolean = false,
) {
    val activeCandidateIds = remember(benchState.candidates) {
        filterActiveCandidates(benchState.candidates).mapTo(HashSet()) { it.id }
    }
    val effectiveMergeSelection = remember(triageState.mergeSelection, activeCandidateIds) {
        triageState.mergeSelection.intersect(activeCandidateIds)
    }
    val highConfidenceCount = remember(benchState.candidates) {
        benchState.candidates.count {
            it.disposition == CandidateDisposition.Unconfirmed && it.isHighConfidence
        }
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(
                horizontal = if (compactHeight) 12.dp else 16.dp,
                vertical = if (compactHeight) 6.dp else 10.dp,
            ),
        verticalArrangement = Arrangement.spacedBy(if (compactHeight) 4.dp else 6.dp),
    ) {
        if (triageState.mergeMode) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(
                    onClick = {
                        triageState.mergeMode = false
                        triageState.mergeSelection = emptySet()
                    },
                    modifier = Modifier.testTag(TAG_TRIAGE_MERGE_CANCEL),
                ) {
                    Text(
                        text = stringResource(R.string.triage_merge_cancel),
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
            Button(
                onClick = {
                    onBenchStateChange(mergeCandidates(benchState, effectiveMergeSelection))
                    triageState.mergeMode = false
                    triageState.mergeSelection = emptySet()
                },
                enabled = effectiveMergeSelection.size >= 2,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag(TAG_TRIAGE_CONFIRM_ALL),
            ) {
                Text(
                    text = stringResource(R.string.triage_merge_confirm, effectiveMergeSelection.size),
                    style = MaterialTheme.typography.labelLargeEmphasized.withTnum(),
                    maxLines = 1,
                )
            }
        } else {
            Button(
                onClick = { onBenchStateChange(confirmAllHighConfidence(benchState)) },
                enabled = highConfidenceCount > 0,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag(TAG_TRIAGE_CONFIRM_ALL),
            ) {
                Text(
                    text = stringResource(R.string.triage_action_confirm_all_high, highConfidenceCount),
                    style = MaterialTheme.typography.labelLargeEmphasized.withTnum(),
                    maxLines = 1,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun TriageSectionContent(
    collections: List<ImageCollection>,
    benchState: WorkspaceBenchState,
    probedByCollectionId: Map<String, ProbedSource>,
    totalDirCount: Int,
    totalImageCount: Int,
    nestedWarningCount: Int,
    onBenchStateChange: (WorkspaceBenchState) -> Unit,
    modifier: Modifier = Modifier,
    triageState: TriagePaneState = rememberTriagePaneState(benchState.workspaceKey),
    showInlineControls: Boolean = true,
    showFooter: Boolean = true,
) {
    var mergeMode by triageState::mergeMode
    var mergeSelection by triageState::mergeSelection
    var ignoredExpanded by triageState::ignoredExpanded
    var kindDialogTarget by triageState::kindDialogTarget

    val activeCandidates = remember(benchState.candidates) {
        filterActiveCandidates(benchState.candidates)
    }
    val activeCandidateIds = remember(activeCandidates) {
        activeCandidates.mapTo(HashSet()) { it.id }
    }
    LaunchedEffect(activeCandidateIds) {
        val pruned = mergeSelection.intersect(activeCandidateIds)
        if (pruned != mergeSelection) mergeSelection = pruned
    }
    val effectiveMergeSelection = remember(mergeSelection, activeCandidateIds) {
        mergeSelection.intersect(activeCandidateIds)
    }
    val ignoredCandidates = remember(benchState.candidates) {
        benchState.candidates.filter { it.disposition == CandidateDisposition.Ignored }
    }
    val treeNodes = remember(benchState.candidates, benchState.expandedFolders, probedByCollectionId) {
        buildTriageTree(
            candidates = benchState.candidates,
            expandedFolders = benchState.expandedFolders,
            probedByCollectionId = probedByCollectionId,
        )
    }
    val highConfidenceCount = remember(benchState.candidates) {
        benchState.candidates.count {
            it.disposition == CandidateDisposition.Unconfirmed && it.isHighConfidence
        }
    }
    val emptyDirCount = remember(collections) {
        collections.count { !it.isArchive && it.images.isEmpty() }
    }
    val dirsPart = pluralStringResource(R.plurals.triage_summary_dirs, totalDirCount, totalDirCount)
    val imagesPart = pluralStringResource(R.plurals.triage_summary_images, totalImageCount, totalImageCount)
    val summaryLine = if (emptyDirCount > 0) {
        val emptyPart = pluralStringResource(
            R.plurals.triage_summary_empty_dirs,
            emptyDirCount,
            emptyDirCount,
        )
        "$dirsPart · $imagesPart · $emptyPart"
    } else {
        "$dirsPart · $imagesPart"
    }

    val startMerge: (String) -> Unit = { candidateId ->
        mergeMode = true
        mergeSelection = if (candidateId in activeCandidateIds) setOf(candidateId) else emptySet()
    }
    val toggleMergeCandidate: (String) -> Unit = { candidateId ->
        if (candidateId in activeCandidateIds) {
            mergeSelection = if (candidateId in effectiveMergeSelection) {
                effectiveMergeSelection - candidateId
            } else {
                effectiveMergeSelection + candidateId
            }
        }
    }

    Column(modifier = modifier.fillMaxWidth()) {
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        ) {
            if (showInlineControls) {
                item(key = "triage-header") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = summaryLine,
                            style = MaterialTheme.typography.bodyMediumEmphasized.withTnum(),
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                if (!mergeMode) {
                    item(key = "triage-grouping") {
                        BookplateSegmentedSwitch(
                            options = listOf(
                                stringResource(R.string.triage_group_by_dir),
                                stringResource(R.string.triage_group_by_prefix),
                            ),
                            selectedIndex = if (benchState.groupingMode == TriageGroupingMode.ByDirectory) 0 else 1,
                            onSelect = { index ->
                                val target = if (index == 0) {
                                    TriageGroupingMode.ByDirectory
                                } else {
                                    TriageGroupingMode.ByFilenamePrefix
                                }
                                onBenchStateChange(switchGroupingMode(benchState, collections, target))
                            },
                            optionTags = listOf(TAG_TRIAGE_GROUP_DIR, TAG_TRIAGE_GROUP_PREFIX),
                            selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                            selectedContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(bottom = 10.dp),
                        )
                    }
                }

                if (nestedWarningCount > 0) {
                    item(key = "triage-nested-warning") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp, bottom = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_warning_triangle),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = pluralStringResource(
                                    R.plurals.triage_nested_warning,
                                    nestedWarningCount,
                                    nestedWarningCount,
                                ),
                                style = MaterialTheme.typography.bodySmall.withTnum(),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            if (activeCandidates.none { it.disposition == CandidateDisposition.Unconfirmed }) {
                item(key = "triage-all-done") {
                    QuietSection(modifier = Modifier.padding(vertical = 8.dp)) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = stringResource(R.string.triage_all_done_title),
                                style = MaterialTheme.typography.titleMediumEmphasized,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = stringResource(R.string.triage_all_done_body),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            val treeCount = treeNodes.size.coerceAtLeast(1)
            itemsIndexed(
                items = treeNodes,
                key = { _, node ->
                    when (node) {
                        is TriageTreeNode.FolderHeader -> "dir:${node.path}"
                        is TriageTreeNode.CandidateRow -> "cand:${node.candidate.id}"
                    }
                },
            ) { index, node ->
                val shapes = ListItemDefaults.segmentedShapes(index = index, count = treeCount)
                when (node) {
                    is TriageTreeNode.FolderHeader -> {
                        TriageFolderRow(
                            node = node,
                            shapes = shapes,
                            onToggle = {
                                onBenchStateChange(toggleFolderExpanded(benchState, node.path))
                            },
                        )
                    }

                    is TriageTreeNode.CandidateRow -> {
                        val candidateProbed = node.candidate.collectionIds.singleOrNull()
                            ?.let { probedByCollectionId[it] }
                        TriageCandidateRow(
                            candidate = node.candidate,
                            probedSource = candidateProbed,
                            depth = node.depth,
                            shapes = shapes,
                            mergeMode = mergeMode,
                            mergeSelected = node.candidate.id in effectiveMergeSelection,
                            onToggleMergeSelect = { toggleMergeCandidate(node.candidate.id) },
                            onConfirm = {
                                onBenchStateChange(confirmCandidate(benchState, node.candidate.id))
                            },
                            onIgnore = {
                                onBenchStateChange(ignoreCandidate(benchState, node.candidate.id))
                            },
                            onRequestChangeKind = { kindDialogTarget = node.candidate },
                            onSplit = {
                                onBenchStateChange(
                                    splitAndReveal(benchState, node.candidate.id, collections),
                                )
                            },
                            onStartMerge = { startMerge(node.candidate.id) },
                        )
                    }
                }
                if (index < treeNodes.lastIndex) {
                    Spacer(Modifier.height(ListItemDefaults.SegmentedGap))
                }
            }

            if (ignoredCandidates.isNotEmpty()) {
                item(key = "ignored-header") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clickable { ignoredExpanded = !ignoredExpanded }
                            .testTag(TAG_TRIAGE_IGNORED_HEADER)
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_chevron_right),
                            contentDescription = null,
                            tint = if (ignoredExpanded) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier
                                .size(18.dp)
                                .rotate(if (ignoredExpanded) 90f else 0f),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.triage_ignored_section, ignoredCandidates.size),
                            style = MaterialTheme.typography.titleSmall.withTnum(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    HairlineDivider()
                }
                if (ignoredExpanded) {
                    val ignoredCount = ignoredCandidates.size.coerceAtLeast(1)
                    itemsIndexed(
                        items = ignoredCandidates,
                        key = { _, it -> "ignored:${it.id}" },
                    ) { index, candidate ->
                        PixFoldSegmentedItem(
                            shapes = ListItemDefaults.segmentedShapes(index = index, count = ignoredCount),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            trailingContent = {
                                TextButton(
                                    onClick = {
                                        onBenchStateChange(restoreCandidate(benchState, candidate.id))
                                    },
                                    modifier = Modifier.testTag(triageRestoreTag(candidate.id)),
                                ) {
                                    Text(
                                        text = stringResource(R.string.triage_action_restore),
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                }
                            },
                            content = {
                                Text(
                                    text = candidate.displayName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.MiddleEllipsis,
                                )
                            },
                        )
                        if (index < ignoredCandidates.lastIndex) {
                            Spacer(Modifier.height(ListItemDefaults.SegmentedGap))
                        }
                    }
                }
            }

            item(key = "triage-grouping-hint") {
                Spacer(Modifier.height(12.dp))
                Text(
                    text = stringResource(R.string.triage_grouping_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
            }
        }

        if (showFooter) {
            HairlineDivider()
            TriageFooterActions(
                benchState = benchState,
                triageState = triageState,
                onBenchStateChange = onBenchStateChange,
            )
        }
    }

    val target = kindDialogTarget
    if (target != null) {
        ChangeCandidateKindDialog(
            candidate = target,
            onSelectKind = { nextKind ->
                onBenchStateChange(changeCandidateKind(benchState, target.id, nextKind))
                kindDialogTarget = null
            },
            onDismiss = { kindDialogTarget = null },
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun TriageFolderRow(
    node: TriageTreeNode.FolderHeader,
    shapes: ListItemShapes,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val indent = (node.depth * 16).dp
    val toggleCd = if (node.isExpanded) {
        stringResource(R.string.triage_collapse_cd, node.name)
    } else {
        stringResource(R.string.triage_expand_cd, node.name)
    }
    val meta = buildString {
        if (node.imageCount > 0) {
            append(pluralStringResource(R.plurals.triage_image_count, node.imageCount, node.imageCount))
        } else {
            append(stringResource(R.string.triage_empty_dir_note))
        }
        if (node.subDirCount > 0) {
            append(" · ")
            append(
                pluralStringResource(
                    R.plurals.triage_child_dirs_count,
                    node.subDirCount,
                    node.subDirCount,
                ),
            )
        }
        if (node.subDirCount == 0) {
            append(" · ")
            append(stringResource(R.string.triage_suggestion_folder))
        }
    }
    PixFoldSegmentedItem(
        onClick = onToggle,
        shapes = shapes,
        contentPadding = PaddingValues(start = 12.dp + indent, end = 12.dp, top = 8.dp, bottom = 8.dp),
        modifier = modifier
            .fillMaxWidth()
            .testTag(triageFolderTag(node.path))
            .semantics { contentDescription = toggleCd },
        leadingContent = {
            Icon(
                painter = painterResource(
                    if (node.isExpanded) {
                        R.drawable.ic_folder_expanded
                    } else {
                        R.drawable.ic_folder_closed
                    },
                ),
                contentDescription = null,
                tint = if (node.isExpanded) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.size(20.dp),
            )
        },
        supportingContent = {
            Text(
                text = meta,
                style = MaterialTheme.typography.bodySmall.withTnum(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        content = {
            Text(
                text = node.name,
                style = MaterialTheme.typography.bodyMediumEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.MiddleEllipsis,
            )
        },
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun TriageCandidateRow(
    candidate: TriageCandidate,
    probedSource: ProbedSource?,
    depth: Int,
    shapes: ListItemShapes,
    mergeMode: Boolean,
    mergeSelected: Boolean,
    onToggleMergeSelect: () -> Unit,
    onConfirm: () -> Unit,
    onIgnore: () -> Unit,
    onRequestChangeKind: () -> Unit,
    onSplit: () -> Unit,
    onStartMerge: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val indent = (depth * 16).dp
    val detail = candidateDetailText(candidate, probedSource)
    val moreCd = stringResource(R.string.triage_more_actions_cd, candidate.displayName)
    val leadingIconRes = when (candidate.kind) {
        CandidateKind.Series, CandidateKind.PackedCbz, CandidateKind.ZipArchive -> R.drawable.ic_auto_stories
        CandidateKind.LooseImages, CandidateKind.Pending -> R.drawable.ic_photo_library
    }
    val rowPadding = PaddingValues(
        start = 12.dp + indent,
        end = 4.dp,
        top = 8.dp,
        bottom = 8.dp,
    )
    val leading: @Composable () -> Unit = {
        if (mergeMode) {
            Checkbox(
                checked = mergeSelected,
                onCheckedChange = { onToggleMergeSelect() },
            )
        } else {
            Icon(
                painter = painterResource(leadingIconRes),
                contentDescription = null,
                tint = if (candidate.kind == CandidateKind.Pending) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.size(18.dp),
            )
        }
    }
    val supporting: @Composable () -> Unit = {
        Text(
            text = detail,
            style = MaterialTheme.typography.bodySmall.withTnum(),
            color = if (candidate.kind == CandidateKind.Pending) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
    val titleContent: @Composable () -> Unit = {
        Text(
            text = candidate.displayName,
            style = MaterialTheme.typography.bodyMediumEmphasized,
            color = if (candidate.disposition == CandidateDisposition.Confirmed) {
                MaterialTheme.colorScheme.onSurfaceVariant
            } else {
                MaterialTheme.colorScheme.onSurface
            },
            maxLines = 1,
            overflow = TextOverflow.MiddleEllipsis,
        )
    }
    val trailing: (@Composable () -> Unit)? = if (mergeMode) {
        null
    } else {
        {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (candidate.disposition == CandidateDisposition.Unconfirmed) {
                    TextButton(
                        onClick = onConfirm,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                        modifier = Modifier.testTag(triageConfirmTag(candidate.id)),
                    ) {
                        Text(
                            text = stringResource(R.string.triage_action_confirm),
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier
                            .testTag(triageMenuTag(candidate.id))
                            .semantics { contentDescription = moreCd },
                    ) {
                        OverflowMoreIcon(tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    CandidateActionMenu(
                        expanded = menuExpanded,
                        candidate = candidate,
                        onDismiss = { menuExpanded = false },
                        onConfirm = onConfirm,
                        onIgnore = onIgnore,
                        onRequestChangeKind = onRequestChangeKind,
                        onSplit = onSplit,
                        onStartMerge = onStartMerge,
                    )
                }
            }
        }
    }

    if (mergeMode) {
        PixFoldSegmentedItem(
            selected = mergeSelected,
            onClick = onToggleMergeSelect,
            shapes = shapes,
            contentPadding = rowPadding,
            modifier = modifier
                .fillMaxWidth()
                .testTag(triageCandidateTag(candidate.id)),
            leadingContent = leading,
            supportingContent = supporting,
            content = titleContent,
        )
    } else {
        PixFoldSegmentedItem(
            shapes = shapes,
            contentPadding = rowPadding,
            modifier = modifier
                .fillMaxWidth()
                .testTag(triageCandidateTag(candidate.id)),
            leadingContent = leading,
            supportingContent = supporting,
            trailingContent = trailing,
            content = titleContent,
        )
    }
}

@Composable
private fun candidateDetailText(
    candidate: TriageCandidate,
    probedSource: ProbedSource?,
): String {
    val countText = when (candidate.kind) {
        CandidateKind.Series -> {
            val vols = pluralStringResource(
                R.plurals.triage_volume_count,
                candidate.volumeCount,
                candidate.volumeCount,
            )
            val imgs = pluralStringResource(
                R.plurals.triage_image_count,
                candidate.imageCount,
                candidate.imageCount,
            )
            "$vols · $imgs"
        }

        CandidateKind.PackedCbz -> archiveCandidateDetailText(
            kindLabel = stringResource(R.string.triage_kind_cbz),
            probedSource = probedSource,
        )

        CandidateKind.ZipArchive -> archiveCandidateDetailText(
            kindLabel = stringResource(R.string.triage_kind_zip),
            probedSource = probedSource,
        )

        CandidateKind.LooseImages, CandidateKind.Pending -> {
            if (candidate.imageCount > 0) {
                pluralStringResource(
                    R.plurals.triage_image_count,
                    candidate.imageCount,
                    candidate.imageCount,
                )
            } else {
                stringResource(R.string.triage_empty_dir_note)
            }
        }
    }
    val hint = when (candidate.kind) {
        CandidateKind.Series -> stringResource(R.string.triage_suggestion_series)
        CandidateKind.LooseImages -> stringResource(R.string.triage_suggestion_loose)
        CandidateKind.PackedCbz, CandidateKind.ZipArchive -> return countText
        CandidateKind.Pending -> stringResource(R.string.triage_kind_pending)
    }
    return "$countText · $hint"
}

@Composable
private fun archiveCandidateDetailText(
    kindLabel: String,
    probedSource: ProbedSource?,
): String {
    if (probedSource == null) return kindLabel
    val parts = ArrayList<String>(3)
    parts += kindLabel
    val pageCount = probedSource.pageCount
    if (pageCount != null) {
        parts += if (pageCount > 0) {
            pluralStringResource(R.plurals.triage_image_count, pageCount, pageCount)
        } else {
            stringResource(R.string.triage_empty_dir_note)
        }
    }
    if (probedSource.isMissingComicInfo) {
        parts += stringResource(R.string.shelf_status_missing_comicinfo)
    }
    return parts.joinToString(" · ")
}

private fun splitAndReveal(
    state: WorkspaceBenchState,
    candidateId: String,
    collections: List<ImageCollection>,
): WorkspaceBenchState {
    val next = splitCandidate(state, candidateId, collections)
    val targetIds = state.candidates
        .firstOrNull { it.id == candidateId }
        ?.collectionIds
        ?.toSet()
        ?: return next
    val collectionById = collections.associateBy { it.id }
    val pathsToExpand = buildSet {
        targetIds.forEach { colId ->
            val parent = collectionById[colId]?.seriesKey.orEmpty()
            var current = ""
            for (segment in parent.split('/').filter { it.isNotEmpty() }) {
                current = if (current.isEmpty()) segment else "$current/$segment"
                add(current)
            }
        }
    }
    return next.copy(expandedFolders = next.expandedFolders + pathsToExpand)
}
