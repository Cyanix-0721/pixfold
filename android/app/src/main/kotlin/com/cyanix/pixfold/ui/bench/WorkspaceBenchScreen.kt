package com.cyanix.pixfold.ui.bench

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cyanix.pixfold.BatchCbzUpdateSessionController
import com.cyanix.pixfold.R
import com.cyanix.pixfold.data.task.UpdateMetadataTaskRequest
import com.cyanix.pixfold.domain.bench.ActivityKind
import com.cyanix.pixfold.domain.bench.BenchSection
import com.cyanix.pixfold.domain.bench.ShelfBatchCapabilities
import com.cyanix.pixfold.domain.bench.ShelfFilterState
import com.cyanix.pixfold.domain.bench.ShelfSeriesGroup
import com.cyanix.pixfold.domain.bench.ShelfSourceStatusFilter
import com.cyanix.pixfold.domain.bench.TagLibraryState
import com.cyanix.pixfold.domain.bench.WorkspaceBenchState
import com.cyanix.pixfold.domain.bench.availableShelfFilterTags
import com.cyanix.pixfold.domain.bench.buildShelfGroups
import com.cyanix.pixfold.domain.bench.computeBenchSummary
import com.cyanix.pixfold.domain.bench.filterShelfGroups
import com.cyanix.pixfold.domain.bench.markRecentCollection
import com.cyanix.pixfold.domain.bench.reconcileShelfFilter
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
import com.cyanix.pixfold.ui.components.PixFoldPaneNavItem
import com.cyanix.pixfold.ui.components.PixFoldResponsiveContainer
import com.cyanix.pixfold.ui.components.PixFoldTwoPaneScaffold
import com.cyanix.pixfold.ui.components.adaptiveShelfColumnCount
import com.cyanix.pixfold.ui.workspace.WorkspaceState
import com.cyanix.pixfold.ui.theme.pixFoldSafeDrawingInsets

/** R8 安全的 `Set<String>` Saver（仅使用 `ArrayList<String>`）。 */
private val StringSetSaver: Saver<Set<String>, ArrayList<String>> = Saver(
    save = { ArrayList(it) },
    restore = { it.toSet() },
)

/** R8 安全的 [ShelfFilterState] Saver（仅使用 `ArrayList<String>`）。 */
private val ShelfFilterStateSaver: Saver<ShelfFilterState, ArrayList<String>> = Saver(
    save = { state ->
        ArrayList<String>(3 + state.requiredTags.size).apply {
            add(state.query)
            add(state.statusFilter.ordinal.toString())
            add(state.selectedGroupKey.orEmpty())
            addAll(state.requiredTags)
        }
    },
    restore = { raw ->
        if (raw.size < 3) {
            ShelfFilterState()
        } else {
            val status = ShelfSourceStatusFilter.entries.getOrElse(raw[1].toIntOrNull() ?: 0) {
                ShelfSourceStatusFilter.All
            }
            ShelfFilterState(
                query = raw[0],
                statusFilter = status,
                selectedGroupKey = raw[2].takeIf { it.isNotEmpty() },
                requiredTags = if (raw.size > 3) raw.subList(3, raw.size).toSet() else emptySet(),
            )
        }
    },
)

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
    batchCbzUpdateController: BatchCbzUpdateSessionController? = null,
    workspaceTreeUri: String? = null,
    workspaceRootName: String = "",
    foregroundMetaEnqueuer: ((UpdateMetadataTaskRequest) -> Boolean)? = null,
    tagLibraryState: TagLibraryState = TagLibraryState(),
    onTagLibraryChange: (TagLibraryState) -> Unit = {},
    onProbeVolumes: (suspend (List<ComicVolume>) -> List<ComicVolume>)? = null,
    onWorkspaceMutated: () -> Unit = {},
    onActivityRecorded: (ActivityKind, com.cyanix.pixfold.domain.plan.ExecutionReport) -> Unit = { _, _ -> },
    /** 仅用于单测/预览直达书架多选态。 */
    initialSelectedShelfIds: Set<String> = emptySet(),
    /** 仅用于单测/预览直达书架筛选态。 */
    initialShelfFilter: ShelfFilterState = ShelfFilterState(),
    /** 仅用于单测/预览默认展开书架筛选面板。 */
    initialShelfFilterExpanded: Boolean = false,
    contentInsets: WindowInsets = pixFoldSafeDrawingInsets(),
) {
    val topInset = contentInsets.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
    val bodyInsets = contentInsets.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)
    val activityCd = stringResource(R.string.bench_activity_cd)
    val settingsCd = stringResource(R.string.bench_settings_cd)
    val searchCd = stringResource(R.string.shelf_search_cd)
    val searchActiveCd = stringResource(R.string.shelf_search_active_cd)

    val readyCollections = (workspaceState as? WorkspaceState.Ready)?.collections.orEmpty()
    val collectionsById = remember(readyCollections) { readyCollections.associateBy { it.id } }
    val unfilteredShelfGroups = remember(benchState, readyCollections, volumeByCollectionId, probedByCollectionId) {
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
    var filterState by rememberSaveable(benchState.workspaceKey, stateSaver = ShelfFilterStateSaver) {
        mutableStateOf(initialShelfFilter)
    }
    var isFilterExpanded by rememberSaveable(benchState.workspaceKey) {
        mutableStateOf(initialShelfFilterExpanded)
    }
    LaunchedEffect(unfilteredShelfGroups) {
        val reconciled = reconcileShelfFilter(filterState, unfilteredShelfGroups)
        if (reconciled != filterState) {
            filterState = reconciled
        }
    }
    val shelfGroups = remember(unfilteredShelfGroups, filterState, collectionsById, volumeByCollectionId) {
        filterShelfGroups(
            unfilteredGroups = unfilteredShelfGroups,
            filter = filterState,
            collectionsById = collectionsById,
            volumeByCollectionId = volumeByCollectionId,
        )
    }
    val availableFilterTags = remember(unfilteredShelfGroups, volumeByCollectionId, tagLibraryState) {
        availableShelfFilterTags(
            unfilteredGroups = unfilteredShelfGroups,
            volumeByCollectionId = volumeByCollectionId,
            tagLibraryState = tagLibraryState,
        )
    }
    val visibleShelfIds = remember(shelfGroups) {
        shelfGroups.flatMap { group -> group.cards.map { it.collectionId } }.toSet()
    }
    val totalShelfCount = remember(unfilteredShelfGroups) {
        unfilteredShelfGroups.sumOf { it.cards.size }
    }
    val matchedShelfCount = remember(shelfGroups) {
        shelfGroups.sumOf { it.cards.size }
    }
    var selectedShelfIds by rememberSaveable(benchState.workspaceKey, stateSaver = StringSetSaver) {
        mutableStateOf(initialSelectedShelfIds)
    }
    var showBatchMetaPanel by rememberSaveable(benchState.workspaceKey) { mutableStateOf(false) }
    var showBatchCbzPanel by rememberSaveable(benchState.workspaceKey) { mutableStateOf(false) }
    var lastBatchAppliedCount by remember(benchState.workspaceKey) { mutableStateOf<Int?>(null) }
    var isProbingSelectedCbz by remember(benchState.workspaceKey) { mutableStateOf(false) }
    var isProbingShelfCbz by remember(benchState.workspaceKey) { mutableStateOf(false) }
    var attemptedProbeIds by remember(benchState.workspaceKey) { mutableStateOf<Set<String>>(emptySet()) }

    val batchCapabilities = remember(selectedShelfIds, shelfGroups, collectionsById, volumeByCollectionId) {
        summarizeShelfBatchCapabilities(
            selectedIds = selectedShelfIds,
            shelfGroups = shelfGroups,
            collectionsById = collectionsById,
            volumeByCollectionId = volumeByCollectionId,
        )
    }

    val activeBatchTargetVolumes = remember(
        showBatchMetaPanel,
        showBatchCbzPanel,
        batchCapabilities,
        volumeByCollectionId,
    ) {
        val ids = when {
            showBatchCbzPanel -> batchCapabilities.updatableCbzVolumeIds
            showBatchMetaPanel -> batchCapabilities.selectedVolumeIds
            else -> emptyList()
        }
        ids.mapNotNull { volumeByCollectionId[it] }
    }
    val unprobedBatchKey = remember(activeBatchTargetVolumes, attemptedProbeIds) {
        activeBatchTargetVolumes
            .filter { !it.comicInfoProbed && it.id !in attemptedProbeIds }
            .joinToString(",") { it.id }
    }

    LaunchedEffect(showBatchMetaPanel, showBatchCbzPanel, unprobedBatchKey, onProbeVolumes != null) {
        val probe = onProbeVolumes
        if (!showBatchMetaPanel && !showBatchCbzPanel) {
            isProbingSelectedCbz = false
            return@LaunchedEffect
        }
        if (probe == null || unprobedBatchKey.isEmpty()) {
            isProbingSelectedCbz = false
            return@LaunchedEffect
        }
        val unprobed = activeBatchTargetVolumes.filter { !it.comicInfoProbed && it.id !in attemptedProbeIds }
        if (unprobed.isEmpty()) {
            isProbingSelectedCbz = false
            return@LaunchedEffect
        }
        isProbingSelectedCbz = true
        try {
            val probed = probe(unprobed)
            onBatchVolumesUpdated(probed)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            // Keep panel usable even when an optional on-demand SAF probe fails.
        } finally {
            attemptedProbeIds = attemptedProbeIds + unprobed.map { it.id }
            isProbingSelectedCbz = false
        }
    }

    val shelfCbzVolumes = remember(unfilteredShelfGroups, volumeByCollectionId) {
        unfilteredShelfGroups
            .flatMap { it.cards }
            .mapNotNull { volumeByCollectionId[it.collectionId] }
            .filter { it.sourceCbzFileName != null }
    }
    val probedShelfCbzCount = remember(shelfCbzVolumes, attemptedProbeIds) {
        shelfCbzVolumes.count { it.comicInfoProbed || it.id in attemptedProbeIds }
    }
    val unprobedShelfCbzKey = remember(shelfCbzVolumes, attemptedProbeIds) {
        shelfCbzVolumes
            .filter { !it.comicInfoProbed && it.id !in attemptedProbeIds }
            .joinToString(",") { it.id }
    }

    LaunchedEffect(
        benchState.section,
        isFilterExpanded,
        filterState.isActive,
        unprobedShelfCbzKey,
        onProbeVolumes != null,
    ) {
        val probe = onProbeVolumes
        if (benchState.section != BenchSection.Shelf ||
            (!isFilterExpanded && !filterState.isActive) ||
            probe == null ||
            unprobedShelfCbzKey.isEmpty()
        ) {
            isProbingShelfCbz = false
            return@LaunchedEffect
        }
        val unprobed = shelfCbzVolumes.filter { !it.comicInfoProbed && it.id !in attemptedProbeIds }
        if (unprobed.isEmpty()) {
            isProbingShelfCbz = false
            return@LaunchedEffect
        }
        isProbingShelfCbz = true
        try {
            val probed = probe(unprobed)
            onBatchVolumesUpdated(probed)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            // Keep filter panel usable even when optional CBZ metadata probing fails.
        } finally {
            attemptedProbeIds = attemptedProbeIds + unprobed.map { it.id }
            isProbingShelfCbz = false
        }
    }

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
    val shelfSelectionActive = benchState.section == BenchSection.Shelf &&
        workspaceState is WorkspaceState.Ready &&
        readyCollections.isNotEmpty() &&
        selectedShelfIds.isNotEmpty()

    BackHandler(enabled = shelfSelectionActive && !showBatchMetaPanel && !showBatchCbzPanel) {
        selectedShelfIds = emptySet()
    }

    val showReadyTwoPane = workspaceState is WorkspaceState.Ready && readyCollections.isNotEmpty()
    val showSearchButton = showReadyTwoPane && benchState.section == BenchSection.Shelf && !shelfSelectionActive
    val triageState = rememberTriagePaneState(benchState.workspaceKey)
    val onBatchPackAction: () -> Unit = {
        val ids = batchCapabilities.selectedVolumeIds
        if (ids.isNotEmpty()) {
            selectedShelfIds = emptySet()
            onOpenBatchPack(ids)
        }
    }
    val canBatchRename = batchCapabilities.selectedVolumeIds.any { id ->
        collectionsById[id]?.isArchive == false
    }
    val onBatchRenameAction: () -> Unit = {
        val folderIds = batchCapabilities.selectedVolumeIds.filter { id ->
            collectionsById[id]?.isArchive == false
        }
        if (folderIds.isNotEmpty()) {
            selectedShelfIds = emptySet()
            onOpenBatchRename(folderIds)
        }
    }
    val onBatchMoveToTriageAction: () -> Unit = {
        onBenchStateChange(restoreSelectedCollectionsToTriage(benchState, selectedShelfIds))
        selectedShelfIds = emptySet()
    }
    val onToggleSelectAllShelf: () -> Unit = {
        selectedShelfIds = if (visibleShelfIds.isNotEmpty() && selectedShelfIds.size >= visibleShelfIds.size) {
            emptySet()
        } else {
            visibleShelfIds
        }
    }
    val onClearShelfFilter: () -> Unit = { filterState = ShelfFilterState() }
    val searchIconButton: @Composable () -> Unit = {
        val highlighted = isFilterExpanded || filterState.isActive
        IconButton(
            onClick = { isFilterExpanded = !isFilterExpanded },
            colors = if (!isFilterExpanded && filterState.isActive) {
                IconButtonDefaults.iconButtonColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.primary,
                )
            } else {
                IconButtonDefaults.iconButtonColors()
            },
            modifier = Modifier
                .testTag(TAG_BENCH_SEARCH)
                .semantics {
                    contentDescription = if (filterState.isActive) searchActiveCd else searchCd
                },
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_search),
                contentDescription = null,
                tint = if (highlighted) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.size(20.dp),
            )
        }
    }

    PixFoldResponsiveContainer(
        modifier = modifier
            .fillMaxSize()
            .testTag(TAG_BENCH_ROOT),
        contentInsets = contentInsets,
    ) { metrics ->
        Box(modifier = Modifier.fillMaxSize()) {
            if (metrics.isTwoPane && showReadyTwoPane) {
                val readyState = workspaceState
                val summary = remember(readyState.collections, benchState, probedByCollectionId) {
                    computeBenchSummary(readyState.collections, benchState, probedByCollectionId)
                }
                val recentCollection = remember(benchState.recentCollectionId, readyState.collections) {
                    benchState.recentCollectionId?.let { id ->
                        readyState.collections.firstOrNull { it.id == id }
                    }
                }
                val triageTabLabel = stringResource(R.string.triage_tab_label, summary.unconfirmedCount)
                val shelfTabLabel = stringResource(R.string.shelf_tab_label, summary.confirmedCollectionCount)
                val selectSection: (BenchSection) -> Unit = { target ->
                    onBenchStateChange(switchSection(benchState, target))
                }
                PixFoldTwoPaneScaffold(
                    contentInsets = contentInsets,
                    header = {
                        if (shelfSelectionActive) {
                            ShelfSelectionTopBar(
                                selectedCount = selectedShelfIds.size,
                                allSelected = visibleShelfIds.isNotEmpty() && selectedShelfIds.size >= visibleShelfIds.size,
                                onClear = { selectedShelfIds = emptySet() },
                                onToggleAll = onToggleSelectAllShelf,
                            )
                        } else {
                            BookplateTopBar(
                                title = "PixFold",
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
                    },
                    leftBody = {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(if (metrics.isCompactHeight) 4.dp else 12.dp),
                        ) {
                            WorkspaceStrip(
                                displayName = readyState.handle.displayName,
                                onOpenWorkspaceList = onOpenWorkspaceList,
                                compactLabel = metrics.leftPaneWidth < 310.dp,
                            )
                            if (metrics.isCompactHeight) {
                                BookplateSegmentedSwitch(
                                    options = listOf(triageTabLabel, shelfTabLabel),
                                    selectedIndex = if (benchState.section == BenchSection.Triage) 0 else 1,
                                    onSelect = { index ->
                                        selectSection(if (index == 0) BenchSection.Triage else BenchSection.Shelf)
                                    },
                                    optionTags = listOf(TAG_BENCH_TAB_TRIAGE, TAG_BENCH_TAB_SHELF),
                                )
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    PixFoldPaneNavItem(
                                        label = triageTabLabel,
                                        selected = benchState.section == BenchSection.Triage,
                                        onClick = { selectSection(BenchSection.Triage) },
                                        iconRes = R.drawable.ic_folder_open,
                                        testTag = TAG_BENCH_TAB_TRIAGE,
                                    )
                                    PixFoldPaneNavItem(
                                        label = shelfTabLabel,
                                        selected = benchState.section == BenchSection.Shelf,
                                        onClick = { selectSection(BenchSection.Shelf) },
                                        iconRes = R.drawable.ic_auto_stories,
                                        testTag = TAG_BENCH_TAB_SHELF,
                                    )
                                }
                            }
                            HairlineDivider()
                            when (benchState.section) {
                                BenchSection.Triage -> TriageControlsSection(
                                    collections = readyState.collections,
                                    benchState = benchState,
                                    triageState = triageState,
                                    totalDirCount = summary.totalDirCount,
                                    totalImageCount = summary.totalImageCount,
                                    nestedWarningCount = summary.nestedWarningCount,
                                    onBenchStateChange = onBenchStateChange,
                                    compactHeight = metrics.isCompactHeight,
                                    modifier = Modifier.padding(horizontal = 4.dp),
                                )

                                BenchSection.Shelf -> if (selectedShelfIds.isNotEmpty()) {
                                    ShelfBatchActionsColumn(
                                        capabilities = batchCapabilities,
                                        canBatchRename = canBatchRename,
                                        onBatchEdit = { showBatchMetaPanel = true },
                                        onBatchPack = onBatchPackAction,
                                        onBatchRename = onBatchRenameAction,
                                        onBatchUpdateMeta = { showBatchCbzPanel = true },
                                        onMoveToTriage = onBatchMoveToTriageAction,
                                        compactGrid = metrics.isCompactHeight,
                                        modifier = Modifier.padding(horizontal = 4.dp),
                                    )
                                } else {
                                    if (isFilterExpanded && unfilteredShelfGroups.isNotEmpty()) {
                                        ShelfRailSearchField(
                                            filterState = filterState,
                                            isProbing = isProbingShelfCbz,
                                            probedCount = probedShelfCbzCount,
                                            totalArchiveCount = shelfCbzVolumes.size,
                                            onFilterChange = { filterState = it },
                                        )
                                    } else {
                                        Column(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            if (unfilteredShelfGroups.isNotEmpty()) {
                                                ShelfRailSearchButton(
                                                    isFilterActive = filterState.isActive,
                                                    matchedCount = matchedShelfCount,
                                                    totalCount = totalShelfCount,
                                                    contentDescriptionText = if (filterState.isActive) {
                                                        searchActiveCd
                                                    } else {
                                                        searchCd
                                                    },
                                                    onClick = { isFilterExpanded = true },
                                                )
                                            }
                                            if (filterState.isActive) {
                                                TextButton(
                                                    onClick = onClearShelfFilter,
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .heightIn(min = 48.dp)
                                                        .testTag(TAG_SHELF_FILTER_CLEAR),
                                                ) {
                                                    Text(
                                                        text = stringResource(R.string.shelf_filter_empty_clear),
                                                        maxLines = 1,
                                                        softWrap = false,
                                                    )
                                                }
                                            } else if (recentCollection != null) {
                                                ContinueLastRow(
                                                    collection = recentCollection,
                                                    volume = volumeByCollectionId[recentCollection.id],
                                                    probedSource = probedByCollectionId[recentCollection.id],
                                                    onClick = { onOpenCollection(recentCollection.id) },
                                                    compactLayout = true,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    },
                    leftFooter = if (benchState.section == BenchSection.Triage) {
                        {
                            TriageFooterActions(
                                benchState = benchState,
                                triageState = triageState,
                                onBenchStateChange = onBenchStateChange,
                                compactHeight = metrics.isCompactHeight,
                            )
                        }
                    } else {
                        null
                    },
                    rightContent = { rightPaneWidth, _ ->
                        when (benchState.section) {
                            BenchSection.Triage -> TriageSectionContent(
                                collections = readyState.collections,
                                benchState = benchState,
                                probedByCollectionId = probedByCollectionId,
                                totalDirCount = summary.totalDirCount,
                                totalImageCount = summary.totalImageCount,
                                nestedWarningCount = summary.nestedWarningCount,
                                onBenchStateChange = onBenchStateChange,
                                triageState = triageState,
                                showInlineControls = false,
                                showFooter = false,
                                modifier = Modifier.fillMaxSize(),
                            )

                            BenchSection.Shelf -> if (
                                isFilterExpanded &&
                                !shelfSelectionActive &&
                                unfilteredShelfGroups.isNotEmpty()
                            ) {
                                ShelfFilterFullPane(
                                    filterState = filterState,
                                    matchedCount = matchedShelfCount,
                                    totalCount = totalShelfCount,
                                    seriesGroups = unfilteredShelfGroups,
                                    availableTags = availableFilterTags,
                                    onFilterChange = { filterState = it },
                                    onCollapse = { isFilterExpanded = false },
                                    onClearAll = onClearShelfFilter,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            } else {
                                ShelfSectionContent(
                                    collections = readyState.collections,
                                    benchState = benchState,
                                    shelfGroups = shelfGroups,
                                    volumeByCollectionId = volumeByCollectionId,
                                    probedByCollectionId = probedByCollectionId,
                                    selectedShelfIds = selectedShelfIds,
                                    batchNoticeCount = lastBatchAppliedCount,
                                    onDismissBatchNotice = { lastBatchAppliedCount = null },
                                    onToggleSelect = { id ->
                                        lastBatchAppliedCount = null
                                        selectedShelfIds = toggleShelfSelection(selectedShelfIds, id)
                                    },
                                    onToggleSeries = { group ->
                                        lastBatchAppliedCount = null
                                        selectedShelfIds = toggleSeriesSelection(selectedShelfIds, group)
                                    },
                                    onBenchStateChange = onBenchStateChange,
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
                                    columns = adaptiveShelfColumnCount(rightPaneWidth),
                                    showContinueLastInList = false,
                                    filterPlacement = ShelfFilterPlacement.None,
                                    filterState = filterState,
                                    isFilterExpanded = isFilterExpanded,
                                    isProbingFilterCbz = isProbingShelfCbz,
                                    probedFilterArchiveCount = probedShelfCbzCount,
                                    totalFilterArchiveCount = shelfCbzVolumes.size,
                                    unfilteredShelfGroups = unfilteredShelfGroups,
                                    availableFilterTags = availableFilterTags,
                                    onFilterChange = { filterState = it },
                                    onToggleFilterExpanded = { isFilterExpanded = !isFilterExpanded },
                                    onClearFilter = onClearShelfFilter,
                                    modifier = Modifier.fillMaxSize(),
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
                    Column(modifier = Modifier.fillMaxSize()) {
                        if (shelfSelectionActive) {
                            ShelfSelectionTopBar(
                                selectedCount = selectedShelfIds.size,
                                allSelected = visibleShelfIds.isNotEmpty() && selectedShelfIds.size >= visibleShelfIds.size,
                                onClear = { selectedShelfIds = emptySet() },
                                onToggleAll = onToggleSelectAllShelf,
                                modifier = Modifier.windowInsetsPadding(topInset),
                            )
                        } else {
                            BookplateTopBar(
                                title = "PixFold",
                                modifier = Modifier.windowInsetsPadding(topInset),
                                actions = {
                                    if (showSearchButton) {
                                        searchIconButton()
                                    }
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
                            contentAlignment = if (metrics.isTwoPane) Alignment.TopCenter else Alignment.TopStart,
                        ) {
                            val stateModifier = if (metrics.isTwoPane) {
                                Modifier.widthIn(max = 560.dp)
                            } else {
                                Modifier
                            }
                            when (workspaceState) {
                                WorkspaceState.None -> EmptyWorkspaceContent(
                                    recentWorkspaces = recentWorkspaces,
                                    onPickWorkspace = onPickWorkspace,
                                    onOpenWorkspaceList = onOpenWorkspaceList,
                                    onOpenRecentWorkspace = onOpenRecentWorkspace,
                                    modifier = stateModifier,
                                )

                                is WorkspaceState.Idle -> IdleWorkspaceContent(
                                    handle = workspaceState.handle,
                                    onStartScan = { onStartScan(workspaceState.handle) },
                                    onOpenWorkspaceList = onOpenWorkspaceList,
                                    modifier = stateModifier,
                                )

                                WorkspaceState.Loading -> LoadingWorkspaceContent(
                                    scanningRemainingDirs = scanningRemainingDirs,
                                    modifier = stateModifier,
                                )

                                is WorkspaceState.Denied -> DeniedWorkspaceContent(
                                    handle = workspaceState.handle,
                                    onRepickFolder = onPickWorkspace,
                                    onOpenWorkspaceList = onOpenWorkspaceList,
                                    modifier = stateModifier,
                                )

                                is WorkspaceState.Failed -> FailedWorkspaceContent(
                                    handle = workspaceState.handle,
                                    onRepickFolder = onPickWorkspace,
                                    onRetry = { handle -> onStartScan(handle) },
                                    onOpenWorkspaceList = onOpenWorkspaceList,
                                    modifier = stateModifier,
                                )

                                is WorkspaceState.Ready -> {
                                    if (workspaceState.collections.isEmpty()) {
                                        EmptyReadyWorkspaceContent(
                                            handle = workspaceState.handle,
                                            onOpenWorkspaceList = onOpenWorkspaceList,
                                            modifier = stateModifier,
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
                                            onBatchPack = onBatchPackAction,
                                            canBatchRename = canBatchRename,
                                            onBatchRename = onBatchRenameAction,
                                            onBatchUpdateMeta = { showBatchCbzPanel = true },
                                            onBatchMoveToTriage = onBatchMoveToTriageAction,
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
                                            filterState = filterState,
                                            isFilterExpanded = isFilterExpanded,
                                            isProbingFilterCbz = isProbingShelfCbz,
                                            probedFilterArchiveCount = probedShelfCbzCount,
                                            totalFilterArchiveCount = shelfCbzVolumes.size,
                                            unfilteredShelfGroups = unfilteredShelfGroups,
                                            availableFilterTags = availableFilterTags,
                                            onFilterChange = { filterState = it },
                                            onToggleFilterExpanded = { isFilterExpanded = !isFilterExpanded },
                                            onClearFilter = onClearShelfFilter,
                                            triageState = triageState,
                                        )
                                    }
                                }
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
                    tagLibraryState = tagLibraryState,
                    onTagLibraryChange = onTagLibraryChange,
                    isProbingSelectedCbz = isProbingSelectedCbz,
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
                    sessionController = batchCbzUpdateController,
                    workspaceTreeUri = workspaceTreeUri,
                    workspaceRootName = workspaceRootName,
                    foregroundMetaEnqueuer = foregroundMetaEnqueuer,
                    isProbingSelectedCbz = isProbingSelectedCbz,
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
    filterState: ShelfFilterState,
    isFilterExpanded: Boolean,
    isProbingFilterCbz: Boolean,
    probedFilterArchiveCount: Int,
    totalFilterArchiveCount: Int,
    unfilteredShelfGroups: List<ShelfSeriesGroup>,
    availableFilterTags: List<String>,
    onFilterChange: (ShelfFilterState) -> Unit,
    onToggleFilterExpanded: () -> Unit,
    onClearFilter: () -> Unit,
    triageState: TriagePaneState,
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
                triageState = triageState,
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
                    filterState = filterState,
                    isFilterExpanded = isFilterExpanded,
                    isProbingFilterCbz = isProbingFilterCbz,
                    probedFilterArchiveCount = probedFilterArchiveCount,
                    totalFilterArchiveCount = totalFilterArchiveCount,
                    unfilteredShelfGroups = unfilteredShelfGroups,
                    availableFilterTags = availableFilterTags,
                    onFilterChange = onFilterChange,
                    onToggleFilterExpanded = onToggleFilterExpanded,
                    onClearFilter = onClearFilter,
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
 * 横屏双栏书架左栏「搜索与筛选」控制按钮：使左栏顶栏恒定保持 2 枚全局图标，
 * 避免在挖孔屏窄左栏中挤压 `PixFold` 标题。
 */
@Composable
private fun ShelfRailSearchButton(
    isFilterActive: Boolean,
    matchedCount: Int,
    totalCount: Int,
    contentDescriptionText: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val label = if (isFilterActive) {
        stringResource(R.string.shelf_search_rail_active, matchedCount, totalCount)
    } else {
        stringResource(R.string.shelf_search_rail_idle)
    }
    val buttonModifier = modifier
        .fillMaxWidth()
        .heightIn(min = 48.dp)
        .testTag(TAG_BENCH_SEARCH)
        .semantics { contentDescription = contentDescriptionText }
    if (isFilterActive) {
        FilledTonalButton(
            onClick = onClick,
            modifier = buttonModifier,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_search),
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.withTnum(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    } else {
        OutlinedButton(
            onClick = onClick,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = buttonModifier,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_search),
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.withTnum(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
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
