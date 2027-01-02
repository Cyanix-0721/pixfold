package com.cyanix.pixfold.ui.bench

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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.cyanix.pixfold.R
import com.cyanix.pixfold.domain.bench.CollectionSourceKind
import com.cyanix.pixfold.domain.bench.ShelfBatchCapabilities
import com.cyanix.pixfold.domain.bench.ShelfCollectionCard
import com.cyanix.pixfold.domain.bench.ShelfFilterState
import com.cyanix.pixfold.domain.bench.ShelfSeriesGroup
import com.cyanix.pixfold.domain.bench.ShelfStatusKind
import com.cyanix.pixfold.domain.bench.WorkspaceBenchState
import com.cyanix.pixfold.domain.bench.isSeriesFullySelected
import com.cyanix.pixfold.domain.bench.restoreCandidate
import com.cyanix.pixfold.domain.model.ComicVolume
import com.cyanix.pixfold.domain.model.ImageCollection
import com.cyanix.pixfold.domain.source.ProbedSource

private const val SHELF_GRID_COLUMNS = 3

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
internal enum class ShelfFilterPlacement { Full, None }

@Composable
internal fun ShelfSectionContent(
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
    columns: Int = SHELF_GRID_COLUMNS,
    showContinueLastInList: Boolean = true,
    filterState: ShelfFilterState = ShelfFilterState(),
    isFilterExpanded: Boolean = false,
    isProbingFilterCbz: Boolean = false,
    probedFilterArchiveCount: Int = 0,
    totalFilterArchiveCount: Int = 0,
    unfilteredShelfGroups: List<ShelfSeriesGroup> = shelfGroups,
    availableFilterTags: List<String> = emptyList(),
    onFilterChange: (ShelfFilterState) -> Unit = {},
    onToggleFilterExpanded: () -> Unit = {},
    onClearFilter: () -> Unit = {},
    filterPlacement: ShelfFilterPlacement = ShelfFilterPlacement.Full,
) {
    val safeColumns = columns.coerceAtLeast(1)
    val selectionActive = selectedShelfIds.isNotEmpty()
    val totalShelfCount = remember(unfilteredShelfGroups) {
        unfilteredShelfGroups.sumOf { it.cards.size }
    }
    val matchedShelfCount = remember(shelfGroups) {
        shelfGroups.sumOf { it.cards.size }
    }
    val showFilterSlot = when (filterPlacement) {
        ShelfFilterPlacement.Full -> isFilterExpanded || filterState.isActive
        ShelfFilterPlacement.None -> false
    }
    val recentCollection = remember(benchState.recentCollectionId, collections) {
        benchState.recentCollectionId?.let { id -> collections.firstOrNull { it.id == id } }
    }
    val listState = rememberLazyListState()
    LaunchedEffect(recentCollection?.id, batchNoticeCount, isFilterExpanded, filterPlacement) {
        if ((showContinueLastInList && recentCollection != null && !filterState.isActive) ||
            batchNoticeCount != null ||
            (filterPlacement != ShelfFilterPlacement.None && isFilterExpanded)
        ) {
            listState.scrollToItem(0)
        }
    }

    val chunkedGroups = remember(shelfGroups, safeColumns) {
        shelfGroups.map { group -> group to group.cards.chunked(safeColumns) }
    }
    val density = LocalDensity.current
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val (cardBaseWidthPx, cardWidthRemainder) = with(density) {
            val hPadPx = 16.dp.roundToPx() * 2
            val gapPx = 10.dp.roundToPx() * (safeColumns - 1)
            val remainingPx = (constraints.maxWidth - hPadPx - gapPx).coerceAtLeast(0)
            (remainingPx / safeColumns) to (remainingPx % safeColumns)
        }
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        ) {
            if (showFilterSlot) {
                item(key = "shelf-filter") {
                    when (filterPlacement) {
                        ShelfFilterPlacement.Full -> ShelfFilterPanel(
                            filterState = filterState,
                            isExpanded = isFilterExpanded,
                            isProbing = isProbingFilterCbz,
                            probedCount = probedFilterArchiveCount,
                            totalArchiveCount = totalFilterArchiveCount,
                            matchedCount = matchedShelfCount,
                            totalCount = totalShelfCount,
                            seriesGroups = unfilteredShelfGroups,
                            availableTags = availableFilterTags,
                            onFilterChange = onFilterChange,
                            onToggleExpanded = onToggleFilterExpanded,
                            onClearAll = onClearFilter,
                        )
                        ShelfFilterPlacement.None -> Unit
                    }
                    Spacer(Modifier.height(12.dp))
                }
            }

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

            if (showContinueLastInList && recentCollection != null && !selectionActive && !filterState.isActive) {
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
                    if (unfilteredShelfGroups.isNotEmpty() && filterState.isActive) {
                        ShelfFilterEmptySection(onClearAll = onClearFilter)
                    } else {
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
                }
            } else {
                chunkedGroups.forEach { (group, rows) ->
                    item(key = "group-header:${group.key}") {
                        ShelfGroupHeader(
                            group = group,
                            allSelected = isSeriesFullySelected(selectedShelfIds, group),
                            onToggleSelectSeries = { onToggleSeries(group) },
                        )
                        Spacer(Modifier.height(4.dp))
                    }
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
                            rowCards.forEachIndexed { colIndex, card ->
                                val cardWidth = with(density) {
                                    (cardBaseWidthPx + if (colIndex < cardWidthRemainder) 1 else 0)
                                        .coerceAtLeast(1)
                                        .toDp()
                                }
                                ShelfGridCard(
                                    card = card,
                                    coverWidth = cardWidth,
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
                            repeat(safeColumns - rowCards.size) {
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
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ContinueLastRow(
    collection: ImageCollection,
    volume: ComicVolume?,
    probedSource: ProbedSource?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    compactLayout: Boolean = false,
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
            if (compactLayout) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(1.dp),
                ) {
                    Text(
                        text = stringResource(R.string.shelf_continue_last),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                    Text(
                        text = collection.name,
                        style = MaterialTheme.typography.bodyMediumEmphasized.withTnum(),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.MiddleEllipsis,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.labelSmall.withTnum(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            } else {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.shelf_continue_last),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = collection.name,
                            style = MaterialTheme.typography.bodyMediumEmphasized.withTnum(),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.MiddleEllipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Text(
                            text = " · $meta",
                            style = MaterialTheme.typography.bodyMediumEmphasized.withTnum(),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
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
internal fun ShelfSelectionTopBar(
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
internal fun ShelfBatchActionBar(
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

/** 双栏左栏内的书架多选纵向动作组（替代右栏底部横条，保留右栏 100% 纵高）。 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ShelfBatchActionsColumn(
    capabilities: ShelfBatchCapabilities,
    canBatchRename: Boolean,
    onBatchEdit: () -> Unit,
    onBatchPack: () -> Unit,
    onBatchRename: () -> Unit,
    onBatchUpdateMeta: () -> Unit,
    onMoveToTriage: () -> Unit,
    modifier: Modifier = Modifier,
    compactGrid: Boolean = false,
) {
    val cbzPart = if (capabilities.updatableCbzVolumeIds.isNotEmpty()) {
        pluralStringResource(
            R.plurals.shelf_selected_cbz_count,
            capabilities.updatableCbzVolumeIds.size,
            capabilities.updatableCbzVolumeIds.size,
        )
    } else {
        null
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag(TAG_SHELF_BATCH_BAR),
        verticalArrangement = Arrangement.spacedBy(if (compactGrid) 6.dp else 8.dp),
    ) {
        if (cbzPart != null) {
            Text(
                text = cbzPart,
                style = MaterialTheme.typography.bodySmall.withTnum(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (compactGrid) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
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
                        maxLines = 1,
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
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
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
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (canBatchRename) {
                    FilledTonalButton(
                        onClick = onBatchRename,
                        shapes = ButtonDefaults.shapes(),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag(TAG_SHELF_BATCH_RENAME),
                    ) {
                        Text(
                            text = stringResource(R.string.shelf_batch_rename),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            TextButton(
                onClick = onMoveToTriage,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag(TAG_SHELF_BATCH_MOVE_TO_TRIAGE),
            ) {
                Text(
                    text = stringResource(R.string.shelf_batch_move_to_triage),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        } else {
            FilledTonalButton(
                onClick = onBatchEdit,
                enabled = capabilities.canBatchEdit,
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag(TAG_SHELF_BATCH_EDIT),
            ) {
                Text(
                    text = stringResource(R.string.shelf_batch_edit),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            FilledTonalButton(
                onClick = onBatchPack,
                enabled = capabilities.canBatchPack,
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag(TAG_SHELF_BATCH_PACK),
            ) {
                Text(
                    text = stringResource(R.string.shelf_batch_pack),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            FilledTonalButton(
                onClick = onBatchUpdateMeta,
                enabled = capabilities.canBatchUpdateMeta,
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag(TAG_SHELF_BATCH_UPDATE_META),
            ) {
                Text(
                    text = stringResource(R.string.shelf_batch_update_meta),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (canBatchRename) {
                FilledTonalButton(
                    onClick = onBatchRename,
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag(TAG_SHELF_BATCH_RENAME),
                ) {
                    Text(
                        text = stringResource(R.string.shelf_batch_rename),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            TextButton(
                onClick = onMoveToTriage,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag(TAG_SHELF_BATCH_MOVE_TO_TRIAGE),
            ) {
                Text(
                    text = stringResource(R.string.shelf_batch_move_to_triage),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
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
    val titlePart = if (group.isLooseGroup) {
        stringResource(R.string.shelf_loose_group_title)
    } else {
        group.name
    }
    val countPart = if (group.isLooseGroup) {
        " · ${group.cards.size}"
    } else {
        " · ${pluralStringResource(R.plurals.shelf_volume_count, group.cards.size, group.cards.size)}"
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = titlePart,
                style = MaterialTheme.typography.titleMediumEmphasized.withTnum(),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Text(
                text = countPart,
                style = MaterialTheme.typography.titleMediumEmphasized.withTnum(),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                softWrap = false,
            )
        }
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
    coverWidth: Dp,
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
            Box(modifier = Modifier.fillMaxWidth()) {
                val coverShape = MaterialTheme.shapes.small
                BookplateCover(
                    title = card.title,
                    coverWidth = coverWidth,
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
            TwoLineMiddleEllipsisText(
                text = card.title,
                style = MaterialTheme.typography.bodySmallEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
                minLines = 2,
                maxLines = 2,
                modifier = Modifier.fillMaxWidth(),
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
