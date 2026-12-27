package com.cyanix.pixfold.ui.bench

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cyanix.pixfold.R
import com.cyanix.pixfold.domain.bench.AddPagePlacement
import com.cyanix.pixfold.domain.bench.BookEditDraft
import com.cyanix.pixfold.domain.bench.PageBadgeKind
import com.cyanix.pixfold.domain.bench.ReplaceMatchMode
import com.cyanix.pixfold.domain.bench.ReplacePair
import com.cyanix.pixfold.domain.bench.buildReplacePairs
import com.cyanix.pixfold.domain.bench.overrideReplacePair
import com.cyanix.pixfold.domain.model.SourceItem
import com.cyanix.pixfold.ui.components.BottomUpSheet
import com.cyanix.pixfold.ui.components.ItemThumb
import com.cyanix.pixfold.ui.components.PageActionBar
import com.cyanix.pixfold.ui.components.PixFoldSectionCard
import com.cyanix.pixfold.ui.components.PixFoldSegmentedItem
import com.cyanix.pixfold.ui.components.PixFoldStatusPill
import com.cyanix.pixfold.ui.theme.pixFoldSurfaceBorder

const val TAG_BOOK_EDIT_TOGGLE = "book-edit-toggle"
const val TAG_BOOK_EDIT_GRID = "book-edit-grid"
const val TAG_BOOK_EDIT_FILTER_CHANGED = "book-edit-filter-changed"
const val TAG_BOOK_EDIT_ADD = "book-edit-add"
const val TAG_BOOK_EDIT_REPLACE = "book-edit-replace"
const val TAG_BOOK_EDIT_DELETE = "book-edit-delete"
const val TAG_BOOK_EDIT_RESET = "book-edit-reset"
const val TAG_BOOK_EDIT_GO_DELIVERY = "book-edit-go-delivery"
const val TAG_BOOK_REPLACE_SHEET = "book-replace-sheet"
const val TAG_BOOK_REPLACE_MODE_ORDER = "book-replace-mode-order"
const val TAG_BOOK_REPLACE_MODE_NUMBER = "book-replace-mode-number"
const val TAG_BOOK_REPLACE_CONFIRM = "book-replace-confirm"
const val TAG_BOOK_ADD_SHEET = "book-add-sheet"
const val TAG_BOOK_ADD_AFTER = "book-add-after"
const val TAG_BOOK_ADD_END = "book-add-end"
const val TAG_BOOK_ADD_NAME = "book-add-name"
const val TAG_BOOK_ADD_CONFIRM = "book-add-confirm"
const val TAG_WORKBENCH_BOOK_DIFF_SUMMARY = "workbench-book-diff-summary"

fun bookEditPageTag(id: String) = "book-edit-page-$id"
fun bookReplacePairTag(targetPageId: String) = "book-replace-pair-$targetPageId"

/**
 * S7 改书工作区面板（规格 §4.4）：默认 4 列缩略图网格 + 增/删/替换 + 仅看已改筛选 + `新增/替换` 角标。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun BookEditPagesPanel(
    draft: BookEditDraft,
    selectedIds: Set<String>,
    onSelectedIdsChange: (Set<String>) -> Unit,
    onRequestAdd: () -> Unit,
    onRequestReplace: () -> Unit,
    onDeleteSelected: () -> Unit,
    onResetEdits: () -> Unit,
    onExitEdit: () -> Unit,
    onGoToDelivery: () -> Unit,
    modifier: Modifier = Modifier,
    columnsOverride: Int? = null,
    showInlineControls: Boolean = true,
    showFooter: Boolean = true,
    changedOnlyOverride: Boolean? = null,
    onChangedOnlyChange: ((Boolean) -> Unit)? = null,
) {
    var localChangedOnly by remember { mutableStateOf(false) }
    val changedOnly = changedOnlyOverride ?: localChangedOnly
    val setChangedOnly: (Boolean) -> Unit = { next ->
        localChangedOnly = next
        onChangedOnlyChange?.invoke(next)
    }
    val changedCount = draft.addedCount + draft.replacedCount
    val shownEntries = remember(draft, changedOnly) {
        if (changedOnly) draft.editedOnlyPages else draft.workingPages
    }
    val gridColumns = (columnsOverride ?: 4).coerceAtLeast(1)

    Column(modifier = modifier.fillMaxSize()) {
        if (showInlineControls) {
            BookEditControlsSection(
                draft = draft,
                selectedIds = selectedIds,
                changedOnly = changedOnly,
                onChangedOnlyChange = setChangedOnly,
                onRequestAdd = onRequestAdd,
                onRequestReplace = onRequestReplace,
                onDeleteSelected = onDeleteSelected,
                onResetEdits = onResetEdits,
                onExitEdit = onExitEdit,
                compactStack = false,
            )
        }

        // 页缩略图网格（竖屏默认 4 列，双栏按右栏宽度自适应）
        LazyVerticalGrid(
            columns = GridCells.Fixed(gridColumns),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .testTag(TAG_BOOK_EDIT_GRID),
        ) {
            itemsIndexed(
                items = shownEntries,
                key = { _, entry -> entry.item.id },
            ) { _, entry ->
                val globalIndex = draft.workingPages.indexOfFirst { it.item.id == entry.item.id }.coerceAtLeast(0)
                val selected = entry.item.id in selectedIds
                val border = if (selected) {
                    BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
                } else {
                    pixFoldSurfaceBorder()
                }
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = border,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(
                            role = Role.Checkbox,
                            onClick = {
                                val next = if (selected) {
                                    selectedIds - entry.item.id
                                } else {
                                    selectedIds + entry.item.id
                                }
                                onSelectedIdsChange(next)
                            },
                        )
                        .testTag(bookEditPageTag(entry.item.id)),
                ) {
                    Column(
                        modifier = Modifier.padding(4.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(2f / 3f)
                                .clip(MaterialTheme.shapes.small),
                        ) {
                            ItemThumb(
                                item = entry.item,
                                showIndex = false,
                                requestPx = 256,
                                modifier = Modifier.fillMaxSize(),
                            )
                            if (entry.badge != PageBadgeKind.None) {
                                PixFoldStatusPill(
                                    text = stringResource(
                                        if (entry.badge == PageBadgeKind.Added) {
                                            R.string.book_edit_badge_added
                                        } else {
                                            R.string.book_edit_badge_replaced
                                        },
                                    ),
                                    containerColor = if (entry.badge == PageBadgeKind.Added) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.tertiaryContainer
                                    },
                                    contentColor = if (entry.badge == PageBadgeKind.Added) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onTertiaryContainer
                                    },
                                    modifier = Modifier
                                        .align(Alignment.TopStart)
                                        .padding(3.dp),
                                )
                            }
                            if (selected) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(3.dp)
                                        .size(18.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_check),
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onPrimary,
                                            modifier = Modifier.size(12.dp),
                                        )
                                    }
                                }
                            }
                        }
                        Text(
                            text = (globalIndex + 1).toString().padStart(3, '0'),
                            style = MaterialTheme.typography.labelSmall.withTnum(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
            }
        }

        if (showFooter) {
            PageActionBar(
                leadingFillWidth = true,
                leading = {
                    Text(
                        text = stringResource(
                            R.string.book_edit_summary_line,
                            draft.workingPages.size,
                            draft.addedCount,
                            draft.replacedCount,
                            draft.deletedCount,
                        ),
                        style = MaterialTheme.typography.labelMedium.withTnum(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth(),
                    )
                },
                trailing = {
                    Button(
                        onClick = onGoToDelivery,
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag(TAG_BOOK_EDIT_GO_DELIVERY),
                    ) {
                        Text(
                            text = stringResource(R.string.book_edit_go_delivery),
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun BookEditControlsSection(
    draft: BookEditDraft,
    selectedIds: Set<String>,
    changedOnly: Boolean,
    onChangedOnlyChange: (Boolean) -> Unit,
    onRequestAdd: () -> Unit,
    onRequestReplace: () -> Unit,
    onDeleteSelected: () -> Unit,
    onResetEdits: () -> Unit,
    onExitEdit: () -> Unit,
    compactStack: Boolean,
    modifier: Modifier = Modifier,
) {
    val changedCount = draft.addedCount + draft.replacedCount
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = if (compactStack) Arrangement.spacedBy(6.dp) else Arrangement.Top,
    ) {
        if (compactStack) {
            FilledTonalButton(
                onClick = onRequestAdd,
                shapes = ButtonDefaults.shapes(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag(TAG_BOOK_EDIT_ADD),
            ) {
                Text(
                    text = stringResource(R.string.book_edit_add_btn),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                FilledTonalButton(
                    onClick = onRequestReplace,
                    enabled = selectedIds.isNotEmpty(),
                    shapes = ButtonDefaults.shapes(),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag(TAG_BOOK_EDIT_REPLACE),
                ) {
                    Text(
                        text = stringResource(R.string.book_edit_replace_btn),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                FilledTonalButton(
                    onClick = onDeleteSelected,
                    enabled = selectedIds.isNotEmpty(),
                    shapes = ButtonDefaults.shapes(),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag(TAG_BOOK_EDIT_DELETE),
                ) {
                    Text(
                        text = stringResource(R.string.book_edit_delete_btn),
                        color = if (selectedIds.isNotEmpty()) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(0.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                FilterChip(
                    selected = changedOnly,
                    onClick = { onChangedOnlyChange(!changedOnly) },
                    label = {
                        Text(
                            text = stringResource(R.string.book_edit_filter_changed, changedCount),
                            style = MaterialTheme.typography.labelMedium.withTnum(),
                            maxLines = 1,
                            softWrap = false,
                        )
                    },
                    shape = CircleShape,
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    ),
                    border = if (changedOnly) null else FilterChipDefaults.filterChipBorder(enabled = true, selected = false),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag(TAG_BOOK_EDIT_FILTER_CHANGED),
                )
                if (draft.hasChanges) {
                    TextButton(
                        onClick = onResetEdits,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag(TAG_BOOK_EDIT_RESET),
                    ) {
                        Text(stringResource(R.string.book_edit_reset_btn))
                    }
                }
                TextButton(
                    onClick = onExitEdit,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.book_edit_exit))
                }
            }
        } else {
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                FilterChip(
                    selected = changedOnly,
                    onClick = { onChangedOnlyChange(!changedOnly) },
                    label = {
                        Text(
                            text = stringResource(R.string.book_edit_filter_changed, changedCount),
                            style = MaterialTheme.typography.labelMedium.withTnum(),
                            maxLines = 1,
                            softWrap = false,
                        )
                    },
                    shape = CircleShape,
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    ),
                    border = if (changedOnly) null else FilterChipDefaults.filterChipBorder(enabled = true, selected = false),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag(TAG_BOOK_EDIT_FILTER_CHANGED),
                )
                if (selectedIds.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.book_edit_selected_count, selectedIds.size),
                        style = MaterialTheme.typography.labelMediumEmphasized.withTnum(),
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Spacer(Modifier.weight(1f))
                if (draft.hasChanges) {
                    TextButton(
                        onClick = onResetEdits,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag(TAG_BOOK_EDIT_RESET),
                    ) {
                        Text(stringResource(R.string.book_edit_reset_btn))
                    }
                }
                TextButton(
                    onClick = onExitEdit,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.book_edit_exit))
                }
            }
            if (selectedIds.isEmpty()) {
                Text(
                    text = stringResource(R.string.book_edit_pick_images_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilledTonalButton(
                    onClick = onRequestAdd,
                    shapes = ButtonDefaults.shapes(),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag(TAG_BOOK_EDIT_ADD),
                ) {
                    Text(
                        text = stringResource(R.string.book_edit_add_btn),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                FilledTonalButton(
                    onClick = onRequestReplace,
                    enabled = selectedIds.isNotEmpty(),
                    shapes = ButtonDefaults.shapes(),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag(TAG_BOOK_EDIT_REPLACE),
                ) {
                    Text(
                        text = stringResource(R.string.book_edit_replace_btn),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                FilledTonalButton(
                    onClick = onDeleteSelected,
                    enabled = selectedIds.isNotEmpty(),
                    shapes = ButtonDefaults.shapes(),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag(TAG_BOOK_EDIT_DELETE),
                ) {
                    Text(
                        text = stringResource(R.string.book_edit_delete_btn),
                        color = if (selectedIds.isNotEmpty()) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun BookEditFooterBar(
    draft: BookEditDraft,
    onGoToDelivery: () -> Unit,
    modifier: Modifier = Modifier,
    compactHeight: Boolean = false,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = if (compactHeight) 6.dp else 10.dp),
        verticalArrangement = Arrangement.spacedBy(if (compactHeight) 4.dp else 8.dp),
    ) {
        Text(
            text = stringResource(
                if (compactHeight) R.string.book_edit_summary_line_compact else R.string.book_edit_summary_line,
                draft.workingPages.size,
                draft.addedCount,
                draft.replacedCount,
                draft.deletedCount,
            ),
            style = (if (compactHeight) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelMedium).withTnum(),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = if (compactHeight) 1 else 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth(),
        )
        Button(
            onClick = onGoToDelivery,
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag(TAG_BOOK_EDIT_GO_DELIVERY),
        ) {
            Text(
                text = stringResource(R.string.book_edit_go_delivery),
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

/**
 * 替换所选页预览抽屉（S7，规格 §4.4）：按页序 / 按文件名尾号 + `旧 → 新` 双缩略图对照 + 手动纠正。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ReplacePagesSheet(
    targets: List<IndexedValue<SourceItem>>,
    replacements: List<SourceItem>,
    onConfirm: (List<ReplacePair>) -> Unit,
    onDismiss: () -> Unit,
    initialMode: ReplaceMatchMode = ReplaceMatchMode.ByPageOrder,
) {
    var mode by remember(targets, replacements, initialMode) { mutableStateOf(initialMode) }
    var pairs by remember(targets, replacements, mode) {
        mutableStateOf(buildReplacePairs(targets, replacements, mode))
    }
    val matchedCount = pairs.count { it.newItem != null }

    BottomUpSheet(
        onDismissRequest = onDismiss,
        tag = TAG_BOOK_REPLACE_SHEET,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = stringResource(R.string.book_edit_replace_title),
                style = MaterialTheme.typography.titleMediumEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                FilterChip(
                    selected = mode == ReplaceMatchMode.ByPageOrder,
                    onClick = { mode = ReplaceMatchMode.ByPageOrder },
                    label = { Text(stringResource(R.string.book_edit_replace_mode_order)) },
                    shape = CircleShape,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag(TAG_BOOK_REPLACE_MODE_ORDER),
                )
                FilterChip(
                    selected = mode == ReplaceMatchMode.ByTrailingNumber,
                    onClick = { mode = ReplaceMatchMode.ByTrailingNumber },
                    label = { Text(stringResource(R.string.book_edit_replace_mode_number)) },
                    shape = CircleShape,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag(TAG_BOOK_REPLACE_MODE_NUMBER),
                )
            }
            Text(
                text = stringResource(R.string.book_edit_replace_matched, matchedCount, pairs.size),
                style = MaterialTheme.typography.labelMediumEmphasized.withTnum(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                pairs.forEachIndexed { idx, pair ->
                    var menuOpen by remember(pair.targetPageId) { mutableStateOf(false) }
                    val changeCd = stringResource(R.string.book_edit_replace_change_cd, pair.targetIndex + 1)
                    PixFoldSegmentedItem(
                        shapes = ListItemDefaults.segmentedShapes(index = idx, count = pairs.size),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag(bookReplacePairTag(pair.targetPageId)),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            ItemThumb(
                                item = pair.oldItem,
                                showIndex = false,
                                requestPx = 128,
                                modifier = Modifier
                                    .size(width = 36.dp, height = 54.dp)
                                    .clip(MaterialTheme.shapes.extraSmall),
                            )
                            Text(
                                text = "→",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            val newItem = pair.newItem
                            if (newItem != null) {
                                ItemThumb(
                                    item = newItem,
                                    showIndex = false,
                                    requestPx = 128,
                                    modifier = Modifier
                                        .size(width = 36.dp, height = 54.dp)
                                        .clip(MaterialTheme.shapes.extraSmall),
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = pair.oldItem.fileName,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = pair.newItem?.fileName
                                        ?: stringResource(R.string.book_edit_replace_unmatched),
                                    style = MaterialTheme.typography.bodySmallEmphasized,
                                    color = if (pair.newItem != null) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Box {
                                IconButton(
                                    onClick = { menuOpen = true },
                                    modifier = Modifier.semantics { contentDescription = changeCd },
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_tune),
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                                DropdownMenu(
                                    expanded = menuOpen,
                                    onDismissRequest = { menuOpen = false },
                                ) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.book_edit_replace_keep_orig)) },
                                        onClick = {
                                            menuOpen = false
                                            pairs = overrideReplacePair(pairs, pair.targetPageId, null)
                                        },
                                    )
                                    replacements.forEach { candidate ->
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = candidate.fileName,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            },
                                            onClick = {
                                                menuOpen = false
                                                pairs = overrideReplacePair(pairs, pair.targetPageId, candidate)
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            Button(
                onClick = { onConfirm(pairs) },
                enabled = matchedCount > 0,
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag(TAG_BOOK_REPLACE_CONFIRM),
            ) {
                Text(stringResource(R.string.book_edit_replace_confirm, matchedCount))
            }
        }
    }
}

/**
 * 添加页面位置选择抽屉（S7，规格 §4.4）：插在所选之后 / 末尾 / 按名称插入 + 重编号提示。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AddPagesSheet(
    newItems: List<SourceItem>,
    onConfirm: (AddPagePlacement) -> Unit,
    onDismiss: () -> Unit,
    hasSelection: Boolean = false,
) {
    var placement by remember(hasSelection) {
        mutableStateOf(if (hasSelection) AddPagePlacement.AfterSelection else AddPagePlacement.AtEnd)
    }

    BottomUpSheet(
        onDismissRequest = onDismiss,
        tag = TAG_BOOK_ADD_SHEET,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = stringResource(R.string.book_edit_add_title),
                style = MaterialTheme.typography.titleMediumEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
            )
            PixFoldSectionCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(12.dp),
            ) {
                Text(
                    text = stringResource(R.string.book_edit_add_renumber_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            val options = listOf(
                Triple(AddPagePlacement.AfterSelection, R.string.book_edit_add_after, TAG_BOOK_ADD_AFTER),
                Triple(AddPagePlacement.AtEnd, R.string.book_edit_add_end, TAG_BOOK_ADD_END),
                Triple(AddPagePlacement.ByNaturalName, R.string.book_edit_add_name, TAG_BOOK_ADD_NAME),
            )
            Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                options.forEachIndexed { idx, (value, labelRes, tag) ->
                    PixFoldSegmentedItem(
                        onClick = { placement = value },
                        shapes = ListItemDefaults.segmentedShapes(index = idx, count = options.size),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag(tag),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            RadioButton(selected = placement == value, onClick = null)
                            Text(
                                text = stringResource(labelRes),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            Button(
                onClick = { onConfirm(placement) },
                enabled = newItems.isNotEmpty(),
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag(TAG_BOOK_ADD_CONFIRM),
            ) {
                Text(stringResource(R.string.book_edit_add_confirm, newItems.size))
            }
        }
    }
}
