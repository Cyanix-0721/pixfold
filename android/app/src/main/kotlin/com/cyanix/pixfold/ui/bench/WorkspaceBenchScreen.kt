package com.cyanix.pixfold.ui.bench

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cyanix.pixfold.R
import com.cyanix.pixfold.domain.bench.ActivityKind
import com.cyanix.pixfold.domain.bench.BenchSection
import com.cyanix.pixfold.domain.bench.CandidateDisposition
import com.cyanix.pixfold.domain.bench.CandidateKind
import com.cyanix.pixfold.domain.bench.CollectionSourceKind
import com.cyanix.pixfold.domain.bench.ShelfBatchCapabilities
import com.cyanix.pixfold.domain.bench.ShelfCollectionCard
import com.cyanix.pixfold.domain.bench.ShelfSeriesGroup
import com.cyanix.pixfold.domain.bench.ShelfStatusKind
import com.cyanix.pixfold.domain.bench.TriageCandidate
import com.cyanix.pixfold.domain.bench.TriageGroupingMode
import com.cyanix.pixfold.domain.bench.TriageTreeNode
import com.cyanix.pixfold.domain.bench.WorkspaceBenchState
import com.cyanix.pixfold.domain.bench.buildShelfGroups
import com.cyanix.pixfold.domain.bench.buildTriageTree
import com.cyanix.pixfold.domain.bench.changeCandidateKind
import com.cyanix.pixfold.domain.bench.computeBenchSummary
import com.cyanix.pixfold.domain.bench.confirmAllHighConfidence
import com.cyanix.pixfold.domain.bench.confirmCandidate
import com.cyanix.pixfold.domain.bench.filterActiveCandidates
import com.cyanix.pixfold.domain.bench.ignoreCandidate
import com.cyanix.pixfold.domain.bench.isSeriesFullySelected
import com.cyanix.pixfold.domain.bench.markRecentCollection
import com.cyanix.pixfold.domain.bench.mergeCandidates
import com.cyanix.pixfold.domain.bench.reconcileShelfSelection
import com.cyanix.pixfold.domain.bench.restoreCandidate
import com.cyanix.pixfold.domain.bench.restoreSelectedCollectionsToTriage
import com.cyanix.pixfold.domain.bench.splitCandidate
import com.cyanix.pixfold.domain.bench.summarizeShelfBatchCapabilities
import com.cyanix.pixfold.domain.bench.switchGroupingMode
import com.cyanix.pixfold.domain.bench.switchSection
import com.cyanix.pixfold.domain.bench.toggleFolderExpanded
import com.cyanix.pixfold.domain.bench.toggleSeriesSelection
import com.cyanix.pixfold.domain.bench.toggleShelfSelection
import com.cyanix.pixfold.domain.model.ComicVolume
import com.cyanix.pixfold.domain.model.ImageCollection
import com.cyanix.pixfold.domain.pack.CbzMetaUpdater
import com.cyanix.pixfold.domain.source.ProbedSource
import com.cyanix.pixfold.domain.source.WorkspaceHandle
import com.cyanix.pixfold.domain.source.WorkspaceListing
import com.cyanix.pixfold.ui.components.PixFoldSegmentedItem
import com.cyanix.pixfold.ui.theme.pixFoldSurfaceBorder
import com.cyanix.pixfold.ui.workspace.WorkspaceState

const val TAG_BENCH_ROOT = "bench-root"
const val TAG_BENCH_ACTIVITY = "bench-activity"
const val TAG_BENCH_SETTINGS = "bench-settings"
const val TAG_BENCH_PICK_FOLDER = "bench-pick-folder"
const val TAG_BENCH_START_SCAN = "bench-start-scan"
const val TAG_BENCH_RETRY_SCAN = "bench-retry-scan"
const val TAG_BENCH_SWITCH_WORKSPACE = "bench-switch-workspace"
const val TAG_BENCH_MANAGE_ALL = "bench-manage-all"
const val TAG_BENCH_TAB_TRIAGE = "bench-tab-triage"
const val TAG_BENCH_TAB_SHELF = "bench-tab-shelf"
const val TAG_TRIAGE_GROUP_DIR = "triage-group-dir"
const val TAG_TRIAGE_GROUP_PREFIX = "triage-group-prefix"
const val TAG_TRIAGE_CONFIRM_ALL = "triage-confirm-all"
const val TAG_TRIAGE_IGNORED_HEADER = "triage-ignored-header"
const val TAG_TRIAGE_MERGE_CANCEL = "triage-merge-cancel"
const val TAG_SHELF_CONTINUE_LAST = "shelf-continue-last"
const val TAG_SHELF_SELECTION_BAR = "shelf-selection-bar"
const val TAG_SHELF_SELECTION_CLEAR = "shelf-selection-clear"
const val TAG_SHELF_SELECTION_ALL = "shelf-selection-all"
const val TAG_SHELF_BATCH_BAR = "shelf-batch-bar"
const val TAG_SHELF_BATCH_EDIT = "shelf-batch-edit"
const val TAG_SHELF_BATCH_PACK = "shelf-batch-pack"
const val TAG_SHELF_BATCH_UPDATE_META = "shelf-batch-update-meta"
const val TAG_SHELF_BATCH_MORE = "shelf-batch-more"
const val TAG_SHELF_BATCH_RENAME = "shelf-batch-rename"
const val TAG_SHELF_BATCH_MOVE_TO_TRIAGE = "shelf-batch-move-to-triage"

fun recentWorkspaceTag(treeUri: String): String = "bench-recent-$treeUri"
fun triageFolderTag(path: String): String = "triage-folder-$path"
fun triageCandidateTag(id: String): String = "triage-candidate-$id"
fun triageConfirmTag(id: String): String = "triage-confirm-$id"
fun triageMenuTag(id: String): String = "triage-menu-$id"
fun triageRestoreTag(id: String): String = "triage-restore-$id"
fun shelfCardTag(collectionId: String): String = "shelf-card-$collectionId"
fun shelfCardMenuTag(collectionId: String): String = "shelf-card-menu-$collectionId"
fun shelfSelectSeriesTag(groupKey: String): String = "shelf-select-series-$groupKey"

private const val SHELF_GRID_COLUMNS = 3

/**
 * 工作区处理台（S1 首页）：围绕「待整理」候选假设与「书架」已确认总览组织，
 * 取代旧双工作流入口卡片。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun WorkspaceBenchScreen(
    workspaceState: WorkspaceState,
    benchState: WorkspaceBenchState,
    onBenchStateChange: (WorkspaceBenchState) -> Unit,
    onPickWorkspace: () -> Unit,
    onOpenWorkspaceList: () -> Unit,
    onStartScan: (WorkspaceHandle) -> Unit,
    onOpenCollection: (String) -> Unit,
    onOpenActivity: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
    recentWorkspaces: List<WorkspaceListing> = emptyList(),
    onOpenRecentWorkspace: (WorkspaceListing) -> Unit = { listing ->
        if (listing.granted) onStartScan(listing.entry.handle) else onPickWorkspace()
    },
    volumeByCollectionId: Map<String, ComicVolume> = emptyMap(),
    probedByCollectionId: Map<String, ProbedSource> = emptyMap(),
    scanningRemainingDirs: Int? = null,
    onOpenCollectionRename: (String) -> Unit = onOpenCollection,
    onOpenCollectionPack: (String) -> Unit = onOpenCollection,
    onBatchVolumesUpdated: (List<ComicVolume>) -> Unit = {},
    onOpenBatchPack: (List<String>) -> Unit = {},
    onOpenBatchRename: (List<String>) -> Unit = {},
    metaUpdater: CbzMetaUpdater? = null,
    onWorkspaceMutated: () -> Unit = {},
    onActivityRecorded: (ActivityKind, com.cyanix.pixfold.domain.plan.ExecutionReport) -> Unit = { _, _ -> },
    /** 仅用于单测/预览直达书架多选态。 */
    initialSelectedShelfIds: Set<String> = emptySet(),
    contentInsets: WindowInsets = WindowInsets.safeDrawing,
) {
    val topInset = contentInsets.only(WindowInsetsSides.Top)
    val bodyInsets = contentInsets.exclude(topInset)
    val activityCd = stringResource(R.string.bench_activity_cd)
    val settingsCd = stringResource(R.string.bench_settings_cd)

    val readyCollections = (workspaceState as? WorkspaceState.Ready)?.collections.orEmpty()
    val collectionsById = remember(readyCollections) { readyCollections.associateBy { it.id } }
    val shelfGroups = remember(benchState, readyCollections, volumeByCollectionId, probedByCollectionId) {
        if (readyCollections.isEmpty()) {
            emptyList()
        } else {
            buildShelfGroups(
                state = benchState,
                collections = readyCollections,
                volumeByCollectionId = volumeByCollectionId,
                probedByCollectionId = probedByCollectionId,
            )
        }
    }
    val allShelfIds = remember(shelfGroups) {
        shelfGroups.flatMap { group -> group.cards.map { it.collectionId } }.toSet()
    }
    var selectedShelfIds by remember(benchState.workspaceKey) { mutableStateOf(initialSelectedShelfIds) }
    var showBatchMetaPanel by remember(benchState.workspaceKey) { mutableStateOf(false) }
    var showBatchCbzPanel by remember(benchState.workspaceKey) { mutableStateOf(false) }
    var lastBatchAppliedCount by remember(benchState.workspaceKey) { mutableStateOf<Int?>(null) }

    LaunchedEffect(benchState.section, shelfGroups) {
        if (benchState.section != BenchSection.Shelf) {
            if (selectedShelfIds.isNotEmpty()) selectedShelfIds = emptySet()
            showBatchMetaPanel = false
            showBatchCbzPanel = false
        } else if (selectedShelfIds.isNotEmpty()) {
            val reconciled = reconcileShelfSelection(selectedShelfIds, shelfGroups)
            if (reconciled != selectedShelfIds) selectedShelfIds = reconciled
        }
    }

    val batchCapabilities = remember(selectedShelfIds, shelfGroups, collectionsById, volumeByCollectionId) {
        summarizeShelfBatchCapabilities(
            selectedIds = selectedShelfIds,
            shelfGroups = shelfGroups,
            collectionsById = collectionsById,
            volumeByCollectionId = volumeByCollectionId,
        )
    }
    val shelfSelectionActive = benchState.section == BenchSection.Shelf &&
        workspaceState is WorkspaceState.Ready &&
        readyCollections.isNotEmpty() &&
        selectedShelfIds.isNotEmpty()

    BackHandler(enabled = shelfSelectionActive && !showBatchMetaPanel && !showBatchCbzPanel) {
        selectedShelfIds = emptySet()
    }

    Surface(
        modifier = modifier
            .fillMaxSize()
            .testTag(TAG_BENCH_ROOT),
        color = MaterialTheme.colorScheme.surface,
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize()) {
                if (shelfSelectionActive) {
                    ShelfSelectionTopBar(
                        selectedCount = selectedShelfIds.size,
                        allSelected = allShelfIds.isNotEmpty() && selectedShelfIds.size >= allShelfIds.size,
                        onClear = { selectedShelfIds = emptySet() },
                        onToggleAll = {
                            selectedShelfIds = if (allShelfIds.isNotEmpty() && selectedShelfIds.size >= allShelfIds.size) {
                                emptySet()
                            } else {
                                allShelfIds
                            }
                        },
                        modifier = Modifier.windowInsetsPadding(topInset),
                    )
                } else {
                    BookplateTopBar(
                        title = "PixFold",
                        modifier = Modifier.windowInsetsPadding(topInset),
                        actions = {
                            IconButton(
                                onClick = onOpenActivity,
                                modifier = Modifier
                                    .testTag(TAG_BENCH_ACTIVITY)
                                    .semantics { contentDescription = activityCd },
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_history),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            IconButton(
                                onClick = onOpenSettings,
                                modifier = Modifier
                                    .testTag(TAG_BENCH_SETTINGS)
                                    .semantics { contentDescription = settingsCd },
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_settings),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        },
                    )
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .windowInsetsPadding(bodyInsets),
                ) {
                    when (workspaceState) {
                        WorkspaceState.None -> EmptyWorkspaceContent(
                            recentWorkspaces = recentWorkspaces,
                            onPickWorkspace = onPickWorkspace,
                            onOpenWorkspaceList = onOpenWorkspaceList,
                            onOpenRecentWorkspace = onOpenRecentWorkspace,
                        )

                        is WorkspaceState.Idle -> IdleWorkspaceContent(
                            handle = workspaceState.handle,
                            onStartScan = { onStartScan(workspaceState.handle) },
                            onOpenWorkspaceList = onOpenWorkspaceList,
                        )

                        WorkspaceState.Loading -> LoadingWorkspaceContent(
                            scanningRemainingDirs = scanningRemainingDirs,
                        )

                        is WorkspaceState.Denied -> DeniedWorkspaceContent(
                            handle = workspaceState.handle,
                            onRepickFolder = onPickWorkspace,
                            onOpenWorkspaceList = onOpenWorkspaceList,
                        )

                        is WorkspaceState.Failed -> FailedWorkspaceContent(
                            handle = workspaceState.handle,
                            onRepickFolder = onPickWorkspace,
                            onRetry = { handle -> onStartScan(handle) },
                            onOpenWorkspaceList = onOpenWorkspaceList,
                        )

                        is WorkspaceState.Ready -> {
                            if (workspaceState.collections.isEmpty()) {
                                EmptyReadyWorkspaceContent(
                                    handle = workspaceState.handle,
                                    onOpenWorkspaceList = onOpenWorkspaceList,
                                )
                            } else {
                                ReadyWorkspaceContent(
                                    handle = workspaceState.handle,
                                    collections = workspaceState.collections,
                                    benchState = benchState,
                                    shelfGroups = shelfGroups,
                                    volumeByCollectionId = volumeByCollectionId,
                                    probedByCollectionId = probedByCollectionId,
                                    selectedShelfIds = selectedShelfIds,
                                    batchNoticeCount = lastBatchAppliedCount,
                                    onDismissBatchNotice = { lastBatchAppliedCount = null },
                                    batchCapabilities = batchCapabilities,
                                    onToggleShelfItem = { id ->
                                        lastBatchAppliedCount = null
                                        selectedShelfIds = toggleShelfSelection(selectedShelfIds, id)
                                    },
                                    onToggleShelfSeries = { group ->
                                        lastBatchAppliedCount = null
                                        selectedShelfIds = toggleSeriesSelection(selectedShelfIds, group)
                                    },
                                    onBatchEdit = { showBatchMetaPanel = true },
                                    onBatchPack = {
                                        val ids = batchCapabilities.selectedVolumeIds
                                        if (ids.isNotEmpty()) {
                                            selectedShelfIds = emptySet()
                                            onOpenBatchPack(ids)
                                        }
                                    },
                                    canBatchRename = batchCapabilities.selectedVolumeIds.any { id ->
                                        collectionsById[id]?.isArchive == false
                                    },
                                    onBatchRename = {
                                        val folderIds = batchCapabilities.selectedVolumeIds.filter { id ->
                                            collectionsById[id]?.isArchive == false
                                        }
                                        if (folderIds.isNotEmpty()) {
                                            selectedShelfIds = emptySet()
                                            onOpenBatchRename(folderIds)
                                        }
                                    },
                                    onBatchUpdateMeta = { showBatchCbzPanel = true },
                                    onBatchMoveToTriage = {
                                        onBenchStateChange(restoreSelectedCollectionsToTriage(benchState, selectedShelfIds))
                                        selectedShelfIds = emptySet()
                                    },
                                    onBenchStateChange = onBenchStateChange,
                                    onOpenWorkspaceList = onOpenWorkspaceList,
                                    onOpenCollection = { id ->
                                        onBenchStateChange(markRecentCollection(benchState, id))
                                        onOpenCollection(id)
                                    },
                                    onOpenCollectionRename = { id ->
                                        onBenchStateChange(markRecentCollection(benchState, id))
                                        onOpenCollectionRename(id)
                                    },
                                    onOpenCollectionPack = { id ->
                                        onBenchStateChange(markRecentCollection(benchState, id))
                                        onOpenCollectionPack(id)
                                    },
                                )
                            }
                        }
                    }
                }
            }

            if (showBatchMetaPanel) {
                val selectedVolumes = remember(batchCapabilities.selectedVolumeIds, volumeByCollectionId) {
                    batchCapabilities.selectedVolumeIds.mapNotNull { volumeByCollectionId[it] }
                }
                BatchMetaEditPanel(
                    selectedVolumes = selectedVolumes,
                    onApply = { _, sheet ->
                        onBatchVolumesUpdated(sheet.updatedVolumes)
                        lastBatchAppliedCount = sheet.affectedVolumeCount
                        showBatchMetaPanel = false
                        selectedShelfIds = emptySet()
                    },
                    onDismiss = { showBatchMetaPanel = false },
                    contentInsets = contentInsets,
                )
            }

            if (showBatchCbzPanel) {
                val cbzVolumes = remember(batchCapabilities.updatableCbzVolumeIds, volumeByCollectionId) {
                    batchCapabilities.updatableCbzVolumeIds.mapNotNull { volumeByCollectionId[it] }
                }
                BatchCbzUpdatePanel(
                    selectedVolumes = cbzVolumes,
                    probedById = probedByCollectionId,
                    metaUpdater = metaUpdater,
                    onVolumeUpdated = { updated -> onBatchVolumesUpdated(listOf(updated)) },
                    onWorkspaceMutated = onWorkspaceMutated,
                    onActivityRecorded = onActivityRecorded,
                    onDismiss = {
                        showBatchCbzPanel = false
                        selectedShelfIds = emptySet()
                    },
                    contentInsets = contentInsets,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun EmptyWorkspaceContent(
    recentWorkspaces: List<WorkspaceListing>,
    onPickWorkspace: () -> Unit,
    onOpenWorkspaceList: () -> Unit,
    onOpenRecentWorkspace: (WorkspaceListing) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
    ) {
        Spacer(Modifier.height(16.dp))

        // 藏书票风格克制引导：直接落于画布上，无大卡包裹（对齐 S0 空态稿）。
        Surface(
            modifier = Modifier.size(48.dp),
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = pixFoldSurfaceBorder(),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_folder_open),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp),
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        Text(
            text = stringResource(R.string.bench_empty_title),
            style = MaterialTheme.typography.titleLargeEmphasized,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.bench_empty_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(20.dp))
        Button(
            onClick = onPickWorkspace,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag(TAG_BENCH_PICK_FOLDER),
        ) {
            Text(
                text = stringResource(R.string.bench_pick_folder),
                style = MaterialTheme.typography.labelLargeEmphasized,
                maxLines = 1,
            )
        }

        if (recentWorkspaces.isNotEmpty()) {
            Spacer(Modifier.height(28.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.bench_recent_workspaces),
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                TextButton(
                    onClick = onOpenWorkspaceList,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                    modifier = Modifier.testTag(TAG_BENCH_MANAGE_ALL),
                ) {
                    Text(
                        text = stringResource(R.string.bench_manage_all_workspaces),
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            QuietSection(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
                recentWorkspaces.forEachIndexed { index, listing ->
                    RecentWorkspaceRow(
                        listing = listing,
                        onClick = { onOpenRecentWorkspace(listing) },
                    )
                    if (index < recentWorkspaces.lastIndex) {
                        HairlineDivider()
                    }
                }
            }
        }

        Spacer(Modifier.height(20.dp))
        Text(
            text = stringResource(R.string.bench_empty_share_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(24.dp))
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RecentWorkspaceRow(
    listing: WorkspaceListing,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val label = listing.entry.handle.displayName.ifBlank { listing.entry.handle.treeUri }
    val status = if (listing.granted) {
        stringResource(R.string.bench_workspace_granted)
    } else {
        stringResource(R.string.bench_workspace_needs_reauth)
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clickable(onClick = onClick)
            .testTag(recentWorkspaceTag(listing.entry.handle.treeUri))
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_folder_open),
            contentDescription = null,
            tint = if (listing.granted) {
                MaterialTheme.colorScheme.onSurfaceVariant
            } else {
                MaterialTheme.colorScheme.primary
            },
            modifier = Modifier.size(18.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = truncateMiddle(label, maxChars = 28),
                style = MaterialTheme.typography.bodyMediumEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = status,
                style = MaterialTheme.typography.bodySmall,
                color = if (listing.granted) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.primary
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(
            painter = painterResource(R.drawable.ic_chevron_right),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun WorkspaceStrip(
    displayName: String,
    onOpenWorkspaceList: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_folder_open),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = stringResource(R.string.bench_current_workspace, displayName),
            style = MaterialTheme.typography.bodyMedium.withTnum(),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        TextButton(
            onClick = onOpenWorkspaceList,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            modifier = Modifier.testTag(TAG_BENCH_SWITCH_WORKSPACE),
        ) {
            Text(
                text = stringResource(R.string.bench_switch_workspace),
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun IdleWorkspaceContent(
    handle: WorkspaceHandle,
    onStartScan: () -> Unit,
    onOpenWorkspaceList: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize()) {
        WorkspaceStrip(
            displayName = handle.displayName,
            onOpenWorkspaceList = onOpenWorkspaceList,
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            QuietSection {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = stringResource(R.string.bench_idle_title),
                        style = MaterialTheme.typography.titleMediumEmphasized,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.bench_idle_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(4.dp))
                    Button(
                        onClick = onStartScan,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag(TAG_BENCH_START_SCAN),
                    ) {
                        Text(
                            text = stringResource(R.string.bench_start_scan),
                            style = MaterialTheme.typography.labelLargeEmphasized,
                            maxLines = 1,
                        )
                    }
                    TextButton(
                        onClick = onOpenWorkspaceList,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.bench_switch_workspace),
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun LoadingWorkspaceContent(
    scanningRemainingDirs: Int?,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 16.dp),
    ) {
        QuietSection {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    LoadingIndicator(modifier = Modifier.size(24.dp))
                    Text(
                        text = stringResource(R.string.bench_scanning_title),
                        style = MaterialTheme.typography.titleMediumEmphasized,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                val remaining = scanningRemainingDirs
                if (remaining != null && remaining > 0) {
                    Text(
                        text = pluralStringResource(
                            R.plurals.bench_scanning_remaining_dirs,
                            remaining,
                            remaining,
                        ),
                        style = MaterialTheme.typography.bodyMedium.withTnum(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DeniedWorkspaceContent(
    handle: WorkspaceHandle?,
    onRepickFolder: () -> Unit,
    onOpenWorkspaceList: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 16.dp),
    ) {
        QuietSection {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(
                    painter = painterResource(R.drawable.ic_warning_triangle),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(24.dp),
                )
                Text(
                    text = stringResource(R.string.bench_denied_title),
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(R.string.bench_denied_body, handle?.displayName.orEmpty()),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(4.dp))
                Button(
                    onClick = onRepickFolder,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag(TAG_BENCH_PICK_FOLDER),
                ) {
                    Text(
                        text = stringResource(R.string.bench_repick_folder),
                        style = MaterialTheme.typography.labelLargeEmphasized,
                        maxLines = 1,
                    )
                }
                TextButton(
                    onClick = onOpenWorkspaceList,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                ) {
                    Text(
                        text = stringResource(R.string.bench_switch_workspace),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun FailedWorkspaceContent(
    handle: WorkspaceHandle?,
    onRepickFolder: () -> Unit,
    onRetry: (WorkspaceHandle) -> Unit,
    onOpenWorkspaceList: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 16.dp),
    ) {
        QuietSection {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(
                    painter = painterResource(R.drawable.ic_warning_triangle),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(24.dp),
                )
                Text(
                    text = stringResource(R.string.bench_failed_title),
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(R.string.bench_failed_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(4.dp))
                Button(
                    onClick = onRepickFolder,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag(TAG_BENCH_PICK_FOLDER),
                ) {
                    Text(
                        text = stringResource(R.string.bench_repick_folder),
                        style = MaterialTheme.typography.labelLargeEmphasized,
                        maxLines = 1,
                    )
                }
                if (handle != null) {
                    TextButton(
                        onClick = { onRetry(handle) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag(TAG_BENCH_RETRY_SCAN),
                    ) {
                        Text(
                            text = stringResource(R.string.bench_retry_scan),
                            maxLines = 1,
                        )
                    }
                }
                TextButton(
                    onClick = onOpenWorkspaceList,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                ) {
                    Text(
                        text = stringResource(R.string.bench_switch_workspace),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun EmptyReadyWorkspaceContent(
    handle: WorkspaceHandle,
    onOpenWorkspaceList: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize()) {
        WorkspaceStrip(
            displayName = handle.displayName,
            onOpenWorkspaceList = onOpenWorkspaceList,
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            QuietSection {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = stringResource(R.string.bench_ready_empty_title),
                        style = MaterialTheme.typography.titleMediumEmphasized,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.bench_ready_empty_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(4.dp))
                    Button(
                        onClick = onOpenWorkspaceList,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.bench_switch_workspace),
                            style = MaterialTheme.typography.labelLargeEmphasized,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ReadyWorkspaceContent(
    handle: WorkspaceHandle,
    collections: List<ImageCollection>,
    benchState: WorkspaceBenchState,
    shelfGroups: List<ShelfSeriesGroup>,
    volumeByCollectionId: Map<String, ComicVolume>,
    probedByCollectionId: Map<String, ProbedSource>,
    selectedShelfIds: Set<String>,
    batchNoticeCount: Int?,
    onDismissBatchNotice: () -> Unit,
    batchCapabilities: ShelfBatchCapabilities,
    onToggleShelfItem: (String) -> Unit,
    onToggleShelfSeries: (ShelfSeriesGroup) -> Unit,
    onBatchEdit: () -> Unit,
    onBatchPack: () -> Unit,
    canBatchRename: Boolean,
    onBatchRename: () -> Unit,
    onBatchUpdateMeta: () -> Unit,
    onBatchMoveToTriage: () -> Unit,
    onBenchStateChange: (WorkspaceBenchState) -> Unit,
    onOpenWorkspaceList: () -> Unit,
    onOpenCollection: (String) -> Unit,
    onOpenCollectionRename: (String) -> Unit,
    onOpenCollectionPack: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val summary = remember(collections, benchState, probedByCollectionId) {
        computeBenchSummary(collections, benchState, probedByCollectionId)
    }
    Column(modifier = modifier.fillMaxSize()) {
        WorkspaceStrip(
            displayName = handle.displayName,
            onOpenWorkspaceList = onOpenWorkspaceList,
        )
        BookplateSegmentedSwitch(
            options = listOf(
                stringResource(R.string.triage_tab_label, summary.unconfirmedCount),
                stringResource(R.string.shelf_tab_label, summary.confirmedCollectionCount),
            ),
            selectedIndex = if (benchState.section == BenchSection.Triage) 0 else 1,
            onSelect = { index ->
                val target = if (index == 0) BenchSection.Triage else BenchSection.Shelf
                onBenchStateChange(switchSection(benchState, target))
            },
            optionTags = listOf(TAG_BENCH_TAB_TRIAGE, TAG_BENCH_TAB_SHELF),
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        )

        when (benchState.section) {
            BenchSection.Triage -> TriageSectionContent(
                collections = collections,
                benchState = benchState,
                probedByCollectionId = probedByCollectionId,
                totalDirCount = summary.totalDirCount,
                totalImageCount = summary.totalImageCount,
                nestedWarningCount = summary.nestedWarningCount,
                onBenchStateChange = onBenchStateChange,
                modifier = Modifier.weight(1f),
            )

            BenchSection.Shelf -> {
                ShelfSectionContent(
                    collections = collections,
                    benchState = benchState,
                    shelfGroups = shelfGroups,
                    volumeByCollectionId = volumeByCollectionId,
                    probedByCollectionId = probedByCollectionId,
                    selectedShelfIds = selectedShelfIds,
                    batchNoticeCount = batchNoticeCount,
                    onDismissBatchNotice = onDismissBatchNotice,
                    onToggleSelect = onToggleShelfItem,
                    onToggleSeries = onToggleShelfSeries,
                    onBenchStateChange = onBenchStateChange,
                    onOpenCollection = onOpenCollection,
                    onOpenCollectionRename = onOpenCollectionRename,
                    onOpenCollectionPack = onOpenCollectionPack,
                    modifier = Modifier.weight(1f),
                )
                if (selectedShelfIds.isNotEmpty()) {
                    ShelfBatchActionBar(
                        capabilities = batchCapabilities,
                        canBatchRename = canBatchRename,
                        onBatchEdit = onBatchEdit,
                        onBatchPack = onBatchPack,
                        onBatchRename = onBatchRename,
                        onBatchUpdateMeta = onBatchUpdateMeta,
                        onMoveToTriage = onBatchMoveToTriage,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun TriageSectionContent(
    collections: List<ImageCollection>,
    benchState: WorkspaceBenchState,
    probedByCollectionId: Map<String, ProbedSource>,
    totalDirCount: Int,
    totalImageCount: Int,
    nestedWarningCount: Int,
    onBenchStateChange: (WorkspaceBenchState) -> Unit,
    modifier: Modifier = Modifier,
) {
    var mergeMode by remember(benchState.workspaceKey) { mutableStateOf(false) }
    var mergeSelection by remember(benchState.workspaceKey) { mutableStateOf(emptySet<String>()) }
    var ignoredExpanded by remember(benchState.workspaceKey) { mutableStateOf(false) }
    var kindDialogTarget by remember { mutableStateOf<TriageCandidate?>(null) }

    val activeCandidates = remember(benchState.candidates) {
        filterActiveCandidates(benchState.candidates)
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
        mergeSelection = setOf(candidateId)
    }
    val toggleMergeCandidate: (String) -> Unit = { candidateId ->
        mergeSelection = if (candidateId in mergeSelection) {
            mergeSelection - candidateId
        } else {
            mergeSelection + candidateId
        }
    }

    Column(modifier = modifier.fillMaxWidth()) {
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        ) {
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
                            mergeSelected = node.candidate.id in mergeSelection,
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
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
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
                                    text = truncateMiddle(candidate.displayName, maxChars = 22),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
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

        HairlineDivider()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (mergeMode) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(
                        onClick = {
                            mergeMode = false
                            mergeSelection = emptySet()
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
                        onBenchStateChange(mergeCandidates(benchState, mergeSelection))
                        mergeMode = false
                        mergeSelection = emptySet()
                    },
                    enabled = mergeSelection.size >= 2,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag(TAG_TRIAGE_CONFIRM_ALL),
                ) {
                    Text(
                        text = stringResource(R.string.triage_merge_confirm, mergeSelection.size),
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
                painter = painterResource(R.drawable.ic_chevron_right),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .size(20.dp)
                    .rotate(if (node.isExpanded) 90f else 0f),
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
                text = truncateMiddle(node.name, maxChars = 24),
                style = MaterialTheme.typography.bodyMediumEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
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
            text = truncateMiddle(candidate.displayName, maxChars = 22),
            style = MaterialTheme.typography.bodyMediumEmphasized,
            color = if (candidate.disposition == CandidateDisposition.Confirmed) {
                MaterialTheme.colorScheme.onSurfaceVariant
            } else {
                MaterialTheme.colorScheme.onSurface
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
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
private fun CandidateActionMenu(
    expanded: Boolean,
    candidate: TriageCandidate,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    onIgnore: () -> Unit,
    onRequestChangeKind: () -> Unit,
    onSplit: () -> Unit,
    onStartMerge: () -> Unit,
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        if (candidate.disposition == CandidateDisposition.Unconfirmed) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.triage_action_confirm)) },
                onClick = {
                    onDismiss()
                    onConfirm()
                },
            )
        }
        DropdownMenuItem(
            text = { Text(stringResource(R.string.triage_action_change_kind)) },
            onClick = {
                onDismiss()
                onRequestChangeKind()
            },
        )
        if (candidate.collectionIds.size >= 2) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.triage_action_split)) },
                onClick = {
                    onDismiss()
                    onSplit()
                },
            )
        }
        DropdownMenuItem(
            text = { Text(stringResource(R.string.triage_action_merge)) },
            onClick = {
                onDismiss()
                onStartMerge()
            },
        )
        if (candidate.disposition != CandidateDisposition.Ignored) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.triage_action_ignore)) },
                onClick = {
                    onDismiss()
                    onIgnore()
                },
            )
        }
    }
}

@Composable
private fun ChangeCandidateKindDialog(
    candidate: TriageCandidate,
    onSelectKind: (CandidateKind) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(R.string.triage_action_change_kind),
                style = MaterialTheme.typography.titleLarge,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = truncateMiddle(candidate.displayName, maxChars = 28),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                CandidateKind.entries.forEach { kind ->
                    val label = candidateKindLabel(kind)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clickable { onSelectKind(kind) }
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = label,
                            style = if (kind == candidate.kind) {
                                MaterialTheme.typography.bodyLargeEmphasized
                            } else {
                                MaterialTheme.typography.bodyLarge
                            },
                            color = if (kind == candidate.kind) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                        )
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.triage_merge_cancel))
            }
        },
    )
}

@Composable
private fun candidateKindLabel(kind: CandidateKind): String = when (kind) {
    CandidateKind.Series -> stringResource(R.string.triage_kind_series)
    CandidateKind.LooseImages -> stringResource(R.string.triage_kind_loose)
    CandidateKind.PackedCbz -> stringResource(R.string.triage_kind_cbz)
    CandidateKind.ZipArchive -> stringResource(R.string.triage_kind_zip)
    CandidateKind.Pending -> stringResource(R.string.triage_kind_pending)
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

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ShelfSectionContent(
    collections: List<ImageCollection>,
    benchState: WorkspaceBenchState,
    shelfGroups: List<ShelfSeriesGroup>,
    volumeByCollectionId: Map<String, ComicVolume>,
    probedByCollectionId: Map<String, ProbedSource>,
    selectedShelfIds: Set<String>,
    batchNoticeCount: Int?,
    onDismissBatchNotice: () -> Unit,
    onToggleSelect: (String) -> Unit,
    onToggleSeries: (ShelfSeriesGroup) -> Unit,
    onBenchStateChange: (WorkspaceBenchState) -> Unit,
    onOpenCollection: (String) -> Unit,
    onOpenCollectionRename: (String) -> Unit,
    onOpenCollectionPack: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val selectionActive = selectedShelfIds.isNotEmpty()
    val recentCollection = remember(benchState.recentCollectionId, collections) {
        benchState.recentCollectionId?.let { id -> collections.firstOrNull { it.id == id } }
    }
    val listState = rememberLazyListState()
    LaunchedEffect(recentCollection?.id, batchNoticeCount) {
        if (recentCollection != null || batchNoticeCount != null) {
            listState.scrollToItem(0)
        }
    }

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
    ) {
        if (batchNoticeCount != null) {
            item(key = "batch-notice") {
                QuietSection(
                    contentPadding = PaddingValues(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = pluralStringResource(
                                R.plurals.batch_meta_applied_notice,
                                batchNoticeCount,
                                batchNoticeCount,
                            ),
                            style = MaterialTheme.typography.bodySmall.withTnum(),
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(
                            onClick = onDismissBatchNotice,
                            modifier = Modifier.size(48.dp),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_close),
                                contentDescription = stringResource(R.string.shelf_selection_clear_cd),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
        }

        if (recentCollection != null && !selectionActive) {
            item(key = "shelf-continue-last") {
                ContinueLastRow(
                    collection = recentCollection,
                    volume = volumeByCollectionId[recentCollection.id],
                    probedSource = probedByCollectionId[recentCollection.id],
                    onClick = { onOpenCollection(recentCollection.id) },
                )
                Spacer(Modifier.height(18.dp))
            }
        }

        if (shelfGroups.isEmpty()) {
            item(key = "shelf-empty") {
                QuietSection {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = stringResource(R.string.shelf_empty_title),
                            style = MaterialTheme.typography.titleMediumEmphasized,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(R.string.shelf_empty_body),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        } else {
            shelfGroups.forEach { group ->
                item(key = "group-header:${group.key}") {
                    ShelfGroupHeader(
                        group = group,
                        allSelected = isSeriesFullySelected(selectedShelfIds, group),
                        onToggleSelectSeries = { onToggleSeries(group) },
                    )
                    Spacer(Modifier.height(4.dp))
                }
                val rows = group.cards.chunked(SHELF_GRID_COLUMNS)
                items(
                    items = rows,
                    key = { row -> "group:${group.key}:row:${row.first().collectionId}" },
                ) { rowCards ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        rowCards.forEach { card ->
                            ShelfGridCard(
                                card = card,
                                selectionActive = selectionActive,
                                selected = card.collectionId in selectedShelfIds,
                                onToggleSelect = { onToggleSelect(card.collectionId) },
                                onClick = { onOpenCollection(card.collectionId) },
                                onRename = { onOpenCollectionRename(card.collectionId) },
                                onPackOrRepack = { onOpenCollectionPack(card.collectionId) },
                                onMoveBackToTriage = {
                                    val candidate = benchState.candidates.firstOrNull {
                                        card.collectionId in it.collectionIds
                                    }
                                    if (candidate != null) {
                                        onBenchStateChange(restoreCandidate(benchState, candidate.id))
                                    }
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        repeat(SHELF_GRID_COLUMNS - rowCards.size) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
                item(key = "group-spacer:${group.key}") {
                    Spacer(Modifier.height(8.dp))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ContinueLastRow(
    collection: ImageCollection,
    volume: ComicVolume?,
    probedSource: ProbedSource?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val probedPageCount = probedSource?.pageCount
    val pageCount = when {
        probedPageCount != null -> probedPageCount
        collection.isArchive -> volume?.packedPageCount ?: 0
        else -> collection.images.size
    }
    val sourceLabel = when {
        collection.isPackedCbz -> stringResource(R.string.bench_source_cbz)
        collection.isZipArchive -> stringResource(R.string.bench_source_zip)
        else -> null
    }
    val meta = when {
        sourceLabel != null && pageCount > 0 ->
            "$sourceLabel · ${pluralStringResource(R.plurals.shelf_image_count, pageCount, pageCount)}"
        sourceLabel != null -> sourceLabel
        else -> pluralStringResource(R.plurals.shelf_image_count, pageCount, pageCount)
    }
    QuietSection(
        modifier = modifier
            .clickable(onClick = onClick)
            .testTag(TAG_SHELF_CONTINUE_LAST),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            BookplateCover(
                title = collection.name,
                coverWidth = 36.dp,
                coverItem = probedSource?.coverItem ?: collection.images.firstOrNull(),
                volumeMark = volume?.volume?.toString()?.padStart(2, '0'),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.shelf_continue_last),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
                Text(
                    text = "${truncateMiddle(collection.name, maxChars = 14)} · $meta",
                    style = MaterialTheme.typography.bodyMediumEmphasized.withTnum(),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                painter = painterResource(R.drawable.ic_chevron_right),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ShelfSelectionTopBar(
    selectedCount: Int,
    allSelected: Boolean,
    onClear: () -> Unit,
    onToggleAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val clearCd = stringResource(R.string.shelf_selection_clear_cd)
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier
            .fillMaxWidth()
            .testTag(TAG_SHELF_SELECTION_BAR),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = onClear,
                modifier = Modifier
                    .testTag(TAG_SHELF_SELECTION_CLEAR)
                    .semantics { contentDescription = clearCd },
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_close),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(20.dp),
                )
            }
            Text(
                text = pluralStringResource(R.plurals.shelf_selected_count, selectedCount, selectedCount),
                style = MaterialTheme.typography.titleMediumEmphasized.withTnum(),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = onToggleAll,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag(TAG_SHELF_SELECTION_ALL),
            ) {
                Text(
                    text = stringResource(
                        if (allSelected) R.string.shelf_deselect_all else R.string.shelf_select_all,
                    ),
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ShelfBatchActionBar(
    capabilities: ShelfBatchCapabilities,
    canBatchRename: Boolean,
    onBatchEdit: () -> Unit,
    onBatchPack: () -> Unit,
    onBatchRename: () -> Unit,
    onBatchUpdateMeta: () -> Unit,
    onMoveToTriage: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var moreExpanded by remember { mutableStateOf(false) }
    val moreCd = stringResource(R.string.shelf_batch_more_cd)
    val selectedSummary = pluralStringResource(
        R.plurals.shelf_selected_count,
        capabilities.selectedCount,
        capabilities.selectedCount,
    )
    val cbzPart = if (capabilities.updatableCbzVolumeIds.isNotEmpty()) {
        " · " + pluralStringResource(
            R.plurals.shelf_selected_cbz_count,
            capabilities.updatableCbzVolumeIds.size,
            capabilities.updatableCbzVolumeIds.size,
        )
    } else {
        ""
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag(TAG_SHELF_BATCH_BAR),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 4.dp, top = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "$selectedSummary$cbzPart",
                    style = MaterialTheme.typography.labelLargeEmphasized.withTnum(),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Box {
                    IconButton(
                        onClick = { moreExpanded = true },
                        modifier = Modifier
                            .testTag(TAG_SHELF_BATCH_MORE)
                            .semantics { contentDescription = moreCd },
                    ) {
                        OverflowMoreIcon(tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    DropdownMenu(
                        expanded = moreExpanded,
                        onDismissRequest = { moreExpanded = false },
                    ) {
                        if (canBatchRename) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.shelf_batch_rename)) },
                                onClick = {
                                    moreExpanded = false
                                    onBatchRename()
                                },
                                modifier = Modifier.testTag(TAG_SHELF_BATCH_RENAME),
                            )
                        }
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.shelf_batch_move_to_triage)) },
                            onClick = {
                                moreExpanded = false
                                onMoveToTriage()
                            },
                            modifier = Modifier.testTag(TAG_SHELF_BATCH_MOVE_TO_TRIAGE),
                        )
                    }
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, bottom = 12.dp, top = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilledTonalButton(
                    onClick = onBatchEdit,
                    enabled = capabilities.canBatchEdit,
                    shapes = ButtonDefaults.shapes(),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag(TAG_SHELF_BATCH_EDIT),
                ) {
                    Text(
                        text = stringResource(R.string.shelf_batch_edit),
                        maxLines = 2,
                        textAlign = TextAlign.Center,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                FilledTonalButton(
                    onClick = onBatchPack,
                    enabled = capabilities.canBatchPack,
                    shapes = ButtonDefaults.shapes(),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag(TAG_SHELF_BATCH_PACK),
                ) {
                    Text(
                        text = stringResource(R.string.shelf_batch_pack),
                        maxLines = 2,
                        textAlign = TextAlign.Center,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                FilledTonalButton(
                    onClick = onBatchUpdateMeta,
                    enabled = capabilities.canBatchUpdateMeta,
                    shapes = ButtonDefaults.shapes(),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag(TAG_SHELF_BATCH_UPDATE_META),
                ) {
                    Text(
                        text = stringResource(R.string.shelf_batch_update_meta),
                        maxLines = 2,
                        textAlign = TextAlign.Center,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ShelfGroupHeader(
    group: ShelfSeriesGroup,
    allSelected: Boolean,
    onToggleSelectSeries: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val label = if (group.isLooseGroup) {
        "${stringResource(R.string.shelf_loose_group_title)} · ${group.cards.size}"
    } else {
        val vols = pluralStringResource(
            R.plurals.shelf_volume_count,
            group.cards.size,
            group.cards.size,
        )
        "${group.name} · $vols"
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleMediumEmphasized.withTnum(),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        TextButton(
            onClick = onToggleSelectSeries,
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
            modifier = Modifier
                .heightIn(min = 48.dp)
                .testTag(shelfSelectSeriesTag(group.key)),
        ) {
            Text(
                text = stringResource(
                    if (allSelected) R.string.shelf_deselect_series else R.string.shelf_select_series,
                ),
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ShelfGridCard(
    card: ShelfCollectionCard,
    selectionActive: Boolean,
    selected: Boolean,
    onToggleSelect: () -> Unit,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onPackOrRepack: () -> Unit,
    onMoveBackToTriage: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val sourceBadge = when (card.sourceKind) {
        CollectionSourceKind.Folder -> stringResource(R.string.bench_source_folder)
        CollectionSourceKind.Zip -> stringResource(R.string.bench_source_zip)
        CollectionSourceKind.Cbz -> stringResource(R.string.bench_source_cbz)
    }
    val openCd = if (selected) {
        stringResource(R.string.shelf_card_selected_cd, card.title)
    } else {
        stringResource(R.string.shelf_cover_cd, card.title)
    }
    val menuCd = stringResource(R.string.shelf_card_menu_cd, card.title)
    val metaLine = buildShelfMetaLine(card)
    val statusLine = buildShelfStatusLine(card.status)

    Box(modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .combinedClickable(
                    onClick = { if (selectionActive) onToggleSelect() else onClick() },
                    onLongClick = onToggleSelect,
                )
                .testTag(shelfCardTag(card.collectionId))
                .semantics { contentDescription = openCd },
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val coverShape = MaterialTheme.shapes.small
                BookplateCover(
                    title = card.title,
                    coverWidth = maxWidth,
                    coverItem = card.coverItem,
                    sourceBadge = sourceBadge,
                    volumeMark = card.volumeMark,
                    modifier = if (selected) {
                        Modifier.border(2.dp, MaterialTheme.colorScheme.primary, coverShape)
                    } else {
                        Modifier
                    },
                    cornerOverlay = {
                        if (selectionActive) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(6.dp)
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (selected) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.surface.copy(alpha = 0.72f)
                                        },
                                    )
                                    .border(
                                        width = 1.5.dp,
                                        color = if (selected) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.outline
                                        },
                                        shape = CircleShape,
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (selected) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_check),
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.size(14.dp),
                                    )
                                }
                            }
                        }
                    },
                )
                if (!selectionActive) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .size(48.dp)
                            .clickable(onClick = { menuExpanded = true })
                            .testTag(shelfCardMenuTag(card.collectionId))
                            .semantics { contentDescription = menuCd },
                        contentAlignment = Alignment.TopEnd,
                    ) {
                        Box(
                            modifier = Modifier
                                .padding(4.dp)
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.78f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            OverflowMoreIcon(
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }
            Text(
                text = truncateMiddleVisual(card.title, maxVisualUnits = 184),
                style = MaterialTheme.typography.bodySmallEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
                minLines = 2,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = metaLine,
                style = MaterialTheme.typography.labelSmall.withTnum(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (statusLine != null) {
                Text(
                    text = statusLine,
                    style = MaterialTheme.typography.labelSmall.withTnum(),
                    color = if (card.status is ShelfStatusKind.PendingIssues ||
                        card.status is ShelfStatusKind.MissingVolumeNumber ||
                        card.status is ShelfStatusKind.MissingComicInfo
                    ) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.shelf_menu_open_workbench)) },
                onClick = {
                    menuExpanded = false
                    onClick()
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.shelf_menu_rename)) },
                onClick = {
                    menuExpanded = false
                    onRename()
                },
            )
            DropdownMenuItem(
                text = {
                    Text(
                        stringResource(
                            if (card.sourceKind == CollectionSourceKind.Cbz) {
                                R.string.shelf_menu_repack
                            } else {
                                R.string.shelf_menu_pack
                            },
                        ),
                    )
                },
                onClick = {
                    menuExpanded = false
                    onPackOrRepack()
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.shelf_menu_move_to_triage)) },
                onClick = {
                    menuExpanded = false
                    onMoveBackToTriage()
                },
            )
        }
    }
}

@Composable
private fun buildShelfMetaLine(card: ShelfCollectionCard): String {
    val images = when {
        card.sourceKind == CollectionSourceKind.Cbz && card.imageCount == 0 ->
            stringResource(R.string.bench_source_cbz)
        card.sourceKind == CollectionSourceKind.Zip && card.imageCount == 0 ->
            stringResource(R.string.bench_source_zip)
        else ->
            pluralStringResource(R.plurals.shelf_image_count, card.imageCount, card.imageCount)
    }
    val volMark = card.volumeMark
    return if (volMark != null) {
        "$images · ${stringResource(R.string.shelf_volume_label, volMark)}"
    } else {
        images
    }
}

@Composable
private fun buildShelfStatusLine(status: ShelfStatusKind): String? = when (status) {
    ShelfStatusKind.Ready -> stringResource(R.string.shelf_status_ready)
    is ShelfStatusKind.PendingIssues -> pluralStringResource(
        R.plurals.shelf_status_pending_issues,
        status.count,
        status.count,
    )
    ShelfStatusKind.MissingVolumeNumber -> stringResource(R.string.shelf_volume_missing)
    ShelfStatusKind.PackedCbz -> stringResource(R.string.shelf_status_packed_cbz)
    ShelfStatusKind.MissingComicInfo -> stringResource(R.string.shelf_status_missing_comicinfo)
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

/**
 * 紧凑三点更多图标（避免新增 drawable 资源文件，纯矢量圆点绘制）。
 */
@Composable
internal fun OverflowMoreIcon(
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.size(20.dp)) {
        val radius = size.minDimension * 0.095f
        val cx = size.width / 2f
        drawCircle(color = tint, radius = radius, center = Offset(cx, size.height * 0.25f))
        drawCircle(color = tint, radius = radius, center = Offset(cx, size.height * 0.50f))
        drawCircle(color = tint, radius = radius, center = Offset(cx, size.height * 0.75f))
    }
}
