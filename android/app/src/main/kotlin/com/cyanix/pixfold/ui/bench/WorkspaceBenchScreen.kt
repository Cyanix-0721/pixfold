package com.cyanix.pixfold.ui.bench

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.cyanix.pixfold.R
import com.cyanix.pixfold.domain.bench.ActivityKind
import com.cyanix.pixfold.domain.bench.BenchSection
import com.cyanix.pixfold.domain.bench.ShelfBatchCapabilities
import com.cyanix.pixfold.domain.bench.ShelfSeriesGroup
import com.cyanix.pixfold.domain.bench.WorkspaceBenchState
import com.cyanix.pixfold.domain.bench.buildShelfGroups
import com.cyanix.pixfold.domain.bench.computeBenchSummary
import com.cyanix.pixfold.domain.bench.markRecentCollection
import com.cyanix.pixfold.domain.bench.reconcileShelfSelection
import com.cyanix.pixfold.domain.bench.restoreSelectedCollectionsToTriage
import com.cyanix.pixfold.domain.bench.summarizeShelfBatchCapabilities
import com.cyanix.pixfold.domain.bench.switchSection
import com.cyanix.pixfold.domain.bench.toggleSeriesSelection
import com.cyanix.pixfold.domain.bench.toggleShelfSelection
import com.cyanix.pixfold.domain.model.ComicVolume
import com.cyanix.pixfold.domain.model.ImageCollection
import com.cyanix.pixfold.domain.pack.CbzMetaUpdater
import com.cyanix.pixfold.domain.source.ProbedSource
import com.cyanix.pixfold.domain.source.WorkspaceHandle
import com.cyanix.pixfold.domain.source.WorkspaceListing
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
