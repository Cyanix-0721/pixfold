package com.cyanix.pixfold.ui.bench

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalToggleButton
import androidx.compose.material3.FilledTonalToggleButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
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
const val TAG_BOOK_EDIT_FILTER_ALL = "book-edit-filter-all"
const val TAG_BOOK_EDIT_FILTER_CHANGED = "book-edit-filter-changed"
const val TAG_BOOK_EDIT_FILTER_EMPTY = "book-edit-filter-empty"
const val TAG_BOOK_EDIT_ADD = "book-edit-add"
const val TAG_BOOK_EDIT_REPLACE = "book-edit-replace"
const val TAG_BOOK_EDIT_DELETE = "book-edit-delete"
const val TAG_BOOK_EDIT_RESET = "book-edit-reset"
const val TAG_BOOK_EDIT_EXIT = "book-edit-exit"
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

        // 页缩略图网格（竖屏默认 4 列，双栏按右栏宽度自适应）；筛选为空时给出明确说明（#r7-3）
        if (changedOnly && shownEntries.isEmpty()) {
            val emptyMessage = if (draft.deletedCount > 0) {
                pluralStringResource(
                    R.plurals.book_edit_filter_empty_deleted_only,
                    draft.deletedCount,
                    draft.deletedCount,
                )
            } else {
                stringResource(R.string.book_edit_filter_empty_none)
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = 24.dp, vertical = 16.dp)
                    .testTag(TAG_BOOK_EDIT_FILTER_EMPTY),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = emptyMessage,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        } else {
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

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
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
    val verticalGap = if (compactStack) 4.dp else 8.dp
    val horizontalGap = if (compactStack) 6.dp else 8.dp
    val allSelected = !changedOnly
    val toggleColors = FilledTonalToggleButtonDefaults.colors(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        checkedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
        checkedContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    )
    val addLabel = stringResource(R.string.book_edit_add_btn)
    val replaceLabel = stringResource(R.string.book_edit_replace_btn)
    val deleteLabel = stringResource(R.string.book_edit_delete_btn)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(
                horizontal = if (compactStack) 0.dp else 12.dp,
                vertical = if (compactStack) 0.dp else 6.dp,
            ),
        verticalArrangement = Arrangement.spacedBy(verticalGap),
    ) {
        // 行 1：页面编辑动作（3 等分纯图标 FilledTonalButton，48dp 最小触控高度，长按提示 + 无障碍描述）
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(horizontalGap),
        ) {
            Box(modifier = Modifier.weight(1f)) {
                TooltipBox(
                    positionProvider = TooltipDefaults.rememberTooltipPositionProvider(
                        TooltipAnchorPosition.Below,
                    ),
                    tooltip = { PlainTooltip { Text(addLabel) } },
                    state = rememberTooltipState(),
                ) {
                    FilledTonalButton(
                        onClick = onRequestAdd,
                        shapes = ButtonDefaults.shapes(),
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag(TAG_BOOK_EDIT_ADD)
                            .semantics { contentDescription = addLabel },
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_add_photo_alternate),
                            contentDescription = null,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
            }
            Box(modifier = Modifier.weight(1f)) {
                TooltipBox(
                    positionProvider = TooltipDefaults.rememberTooltipPositionProvider(
                        TooltipAnchorPosition.Below,
                    ),
                    tooltip = { PlainTooltip { Text(replaceLabel) } },
                    state = rememberTooltipState(),
                ) {
                    FilledTonalButton(
                        onClick = onRequestReplace,
                        enabled = selectedIds.isNotEmpty(),
                        shapes = ButtonDefaults.shapes(),
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag(TAG_BOOK_EDIT_REPLACE)
                            .semantics { contentDescription = replaceLabel },
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_swap_horiz),
                            contentDescription = null,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
            }
            Box(modifier = Modifier.weight(1f)) {
                TooltipBox(
                    positionProvider = TooltipDefaults.rememberTooltipPositionProvider(
                        TooltipAnchorPosition.Below,
                    ),
                    tooltip = { PlainTooltip { Text(deleteLabel) } },
                    state = rememberTooltipState(),
                ) {
                    FilledTonalButton(
                        onClick = onDeleteSelected,
                        enabled = selectedIds.isNotEmpty(),
                        shapes = ButtonDefaults.shapes(),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer,
                        ),
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag(TAG_BOOK_EDIT_DELETE)
                            .semantics { contentDescription = deleteLabel },
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_delete),
                            contentDescription = null,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
            }
        }

        // 行 2：列表筛选（与全站筛选条同源的 M3E Connected Toggle Group，34% / 66%）
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilledTonalToggleButton(
                checked = allSelected,
                onCheckedChange = { onChangedOnlyChange(false) },
                shapes = ButtonGroupDefaults.connectedLeadingButtonShapes(),
                colors = toggleColors,
                border = if (!allSelected) pixFoldSurfaceBorder() else null,
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                modifier = Modifier
                    .weight(0.34f)
                    .fillMaxHeight()
                    .heightIn(min = 48.dp)
                    .testTag(TAG_BOOK_EDIT_FILTER_ALL),
            ) {
                Text(
                    text = stringResource(R.string.common_filter_all),
                    style = if (allSelected) {
                        MaterialTheme.typography.labelMediumEmphasized
                    } else {
                        MaterialTheme.typography.labelMedium
                    },
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            FilledTonalToggleButton(
                checked = changedOnly,
                onCheckedChange = { onChangedOnlyChange(it) },
                shapes = ButtonGroupDefaults.connectedTrailingButtonShapes(),
                colors = toggleColors,
                border = if (!changedOnly) pixFoldSurfaceBorder() else null,
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                modifier = Modifier
                    .weight(0.66f)
                    .fillMaxHeight()
                    .heightIn(min = 48.dp)
                    .testTag(TAG_BOOK_EDIT_FILTER_CHANGED),
            ) {
                Text(
                    text = stringResource(R.string.book_edit_filter_changed, changedCount),
                    style = (if (changedOnly) {
                        MaterialTheme.typography.labelMediumEmphasized
                    } else {
                        MaterialTheme.typography.labelMedium
                    }).withTnum(),
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        // 行 3：会话控制（2 等分对称 OutlinedButton，无改动置灰不跳动）
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(horizontalGap),
        ) {
            OutlinedButton(
                onClick = onResetEdits,
                enabled = draft.hasChanges,
                shapes = ButtonDefaults.shapes(),
                border = BorderStroke(
                    1.dp,
                    if (draft.hasChanges) {
                        MaterialTheme.colorScheme.outlineVariant
                    } else {
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.38f)
                    },
                ),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag(TAG_BOOK_EDIT_RESET),
            ) {
                Text(
                    text = stringResource(R.string.book_edit_reset_btn),
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            OutlinedButton(
                onClick = onExitEdit,
                shapes = ButtonDefaults.shapes(),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag(TAG_BOOK_EDIT_EXIT),
            ) {
                Text(
                    text = stringResource(R.string.book_edit_exit),
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        // 竖屏静态状态提示行（单行占位高度稳定，避免选中/取消时网格上下跳动）
        if (!compactStack) {
            Text(
                text = if (selectedIds.isNotEmpty()) {
                    stringResource(R.string.book_edit_selected_count, selectedIds.size)
                } else {
                    stringResource(R.string.book_edit_pick_images_hint)
                },
                style = if (selectedIds.isNotEmpty()) {
                    MaterialTheme.typography.labelMediumEmphasized.withTnum()
                } else {
                    MaterialTheme.typography.bodySmall
                },
                color = if (selectedIds.isNotEmpty()) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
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
            .padding(horizontal = 12.dp, vertical = if (compactHeight) 4.dp else 10.dp),
        verticalArrangement = Arrangement.spacedBy(if (compactHeight) 2.dp else 8.dp),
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
