package com.cyanix.pixfold.ui.bench

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cyanix.pixfold.R
import com.cyanix.pixfold.domain.bench.ShelfFilterState
import com.cyanix.pixfold.domain.bench.ShelfSeriesGroup
import com.cyanix.pixfold.domain.bench.ShelfSourceStatusFilter
import java.util.Locale

private const val DEFAULT_VISIBLE_FILTER_TAGS = 12
const val TAG_BENCH_SEARCH = "bench-search"
const val TAG_SHELF_FILTER_PANEL = "shelf-filter-panel"
const val TAG_SHELF_FILTER_QUERY = "shelf-filter-query"
const val TAG_SHELF_FILTER_QUERY_CLEAR = "shelf-filter-query-clear"
const val TAG_SHELF_FILTER_PROBING = "shelf-filter-probing"
const val TAG_SHELF_FILTER_SUMMARY = "shelf-filter-summary"
const val TAG_SHELF_FILTER_EXPAND = "shelf-filter-expand"
const val TAG_SHELF_FILTER_CLEAR = "shelf-filter-clear"
const val TAG_SHELF_FILTER_CLEAR_EMPTY = "shelf-filter-clear-empty"
const val TAG_SHELF_FILTER_EXPAND_TAGS = "shelf-filter-expand-tags"

fun shelfStatusFilterTag(filter: ShelfSourceStatusFilter): String =
    "shelf-filter-status-${filter.name.lowercase(Locale.ROOT)}"

fun shelfSeriesFilterTag(groupKey: String): String =
    "shelf-filter-series-$groupKey"

fun shelfTagFilterTag(tag: String): String =
    "shelf-filter-tag-${tag.trim().lowercase(Locale.ROOT)}"

/**
 * 书架「放大镜」折叠检索与多维整理筛选面板：
 * - 展开态：单层 `QuietSection`，含关键词输入框、可选探测进度、状态单选、系列（>1 非散图系列时显示）与标签 AND 多选；
 * - 收起且有激活筛选态：紧凑单行摘要条（命中 N / M · 展开 · 清空）。
 *
 * 所有胶囊均置于自动换行 `FlowRow`，统一 `CircleShape`（选中无边框 `secondaryContainer`，未选中 `outlineVariant` 描边）。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ShelfFilterPanel(
    filterState: ShelfFilterState,
    isExpanded: Boolean,
    isProbing: Boolean,
    probedCount: Int,
    totalArchiveCount: Int,
    matchedCount: Int,
    totalCount: Int,
    seriesGroups: List<ShelfSeriesGroup>,
    availableTags: List<String>,
    onFilterChange: (ShelfFilterState) -> Unit,
    onToggleExpanded: () -> Unit,
    onClearAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!isExpanded) {
        if (!filterState.isActive) return
        QuietSection(
            contentPadding = PaddingValues(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            modifier = modifier.testTag(TAG_SHELF_FILTER_SUMMARY),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.shelf_filter_summary, matchedCount, totalCount),
                        style = MaterialTheme.typography.bodySmallEmphasized.withTnum(),
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (isProbing) {
                        Text(
                            text = if (totalArchiveCount > 0) {
                                stringResource(
                                    R.string.shelf_filter_probing_count,
                                    probedCount,
                                    totalArchiveCount,
                                )
                            } else {
                                stringResource(R.string.shelf_filter_probing)
                            },
                            style = MaterialTheme.typography.labelSmall.withTnum(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag(TAG_SHELF_FILTER_PROBING),
                        )
                    }
                }
                TextButton(
                    onClick = onToggleExpanded,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag(TAG_SHELF_FILTER_EXPAND),
                ) {
                    Text(
                        text = stringResource(R.string.shelf_filter_expand),
                        maxLines = 1,
                        softWrap = false,
                    )
                }
                TextButton(
                    onClick = onClearAll,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag(TAG_SHELF_FILTER_CLEAR),
                ) {
                    Text(
                        text = stringResource(R.string.shelf_filter_clear),
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
        return
    }

    val showSeriesRow = remember(seriesGroups) {
        seriesGroups.count { !it.isLooseGroup } > 1
    }
    var tagsExpanded by rememberSaveable { mutableStateOf(false) }

    val selectedTagKeys = remember(filterState.requiredTags) {
        filterState.requiredTags.mapTo(HashSet()) { it.trim().lowercase(Locale.ROOT) }
    }
    val orderedTags = remember(availableTags, selectedTagKeys) {
        orderFilterTags(availableTags, filterState.requiredTags, selectedTagKeys)
    }

    QuietSection(
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        modifier = modifier.testTag(TAG_SHELF_FILTER_PANEL),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            ShelfFilterQueryField(
                query = filterState.query,
                onQueryChange = { next -> onFilterChange(filterState.copy(query = next)) },
            )
            if (isProbing) {
                ShelfFilterProbeProgress(
                    probedCount = probedCount,
                    totalArchiveCount = totalArchiveCount,
                )
            }
            ShelfFilterChipsContent(
                filterState = filterState,
                seriesGroups = seriesGroups,
                showSeriesRow = showSeriesRow,
                orderedTags = orderedTags,
                selectedTagKeys = selectedTagKeys,
                tagsExpanded = tagsExpanded,
                onTagsExpandedChange = { tagsExpanded = it },
                onFilterChange = onFilterChange,
            )
            HairlineDivider()
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.shelf_filter_match_count, matchedCount, totalCount),
                    style = MaterialTheme.typography.labelLargeEmphasized.withTnum(),
                    color = if (filterState.isActive) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    onClick = onClearAll,
                    enabled = filterState.isActive,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag(TAG_SHELF_FILTER_CLEAR),
                ) {
                    Text(
                        text = stringResource(R.string.shelf_filter_clear),
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
    }
}

/**
 * 横屏双栏左栏展开态控制区：仅保留单一搜索框与可选探测提示，
 * 状态 / 系列 / 标签胶囊与计数底栏由右侧主区 [ShelfFilterFullPane] 铺满承载。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ShelfRailSearchField(
    filterState: ShelfFilterState,
    isProbing: Boolean,
    probedCount: Int,
    totalArchiveCount: Int,
    onFilterChange: (ShelfFilterState) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        ShelfFilterQueryField(
            query = filterState.query,
            onQueryChange = { next -> onFilterChange(filterState.copy(query = next)) },
        )
        if (isProbing) {
            ShelfFilterProbeProgress(
                probedCount = probedCount,
                totalArchiveCount = totalArchiveCount,
            )
        }
    }
}

/**
 * 横屏双栏右栏展开态铺满筛选面板：上方滚动展示状态 / 系列 / 标签胶囊（无外框），
 * 底部固定底栏展示命中计数、`清空` 与 `收起筛选`。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ShelfFilterFullPane(
    filterState: ShelfFilterState,
    matchedCount: Int,
    totalCount: Int,
    seriesGroups: List<ShelfSeriesGroup>,
    availableTags: List<String>,
    onFilterChange: (ShelfFilterState) -> Unit,
    onCollapse: () -> Unit,
    onClearAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val searchCd = stringResource(R.string.shelf_search_cd)
    val searchActiveCd = stringResource(R.string.shelf_search_active_cd)
    val showSeriesRow = remember(seriesGroups) {
        seriesGroups.count { !it.isLooseGroup } > 1
    }
    var tagsExpanded by rememberSaveable { mutableStateOf(false) }
    val selectedTagKeys = remember(filterState.requiredTags) {
        filterState.requiredTags.mapTo(HashSet()) { it.trim().lowercase(Locale.ROOT) }
    }
    val orderedTags = remember(availableTags, selectedTagKeys) {
        orderFilterTags(availableTags, filterState.requiredTags, selectedTagKeys)
    }
    Column(
        modifier = modifier
            .fillMaxSize()
            .testTag(TAG_SHELF_FILTER_PANEL),
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ShelfFilterChipsContent(
                filterState = filterState,
                seriesGroups = seriesGroups,
                showSeriesRow = showSeriesRow,
                orderedTags = orderedTags,
                selectedTagKeys = selectedTagKeys,
                tagsExpanded = tagsExpanded,
                onTagsExpandedChange = { tagsExpanded = it },
                onFilterChange = onFilterChange,
            )
        }
        HairlineDivider()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = stringResource(R.string.shelf_filter_match_count, matchedCount, totalCount),
                style = MaterialTheme.typography.titleSmallEmphasized.withTnum(),
                color = if (filterState.isActive) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = onClearAll,
                enabled = filterState.isActive,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag(TAG_SHELF_FILTER_CLEAR),
            ) {
                Text(
                    text = stringResource(R.string.shelf_filter_clear),
                    maxLines = 1,
                    softWrap = false,
                )
            }
            FilledTonalButton(
                onClick = onCollapse,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag(TAG_BENCH_SEARCH)
                    .semantics {
                        contentDescription = if (filterState.isActive) searchActiveCd else searchCd
                    },
            ) {
                Text(
                    text = stringResource(R.string.shelf_filter_collapse),
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

private fun orderFilterTags(
    availableTags: List<String>,
    requiredTags: Set<String>,
    selectedTagKeys: Set<String>,
): List<String> = if (selectedTagKeys.isEmpty()) {
    availableTags
} else {
    val selected = availableTags.filter { it.trim().lowercase(Locale.ROOT) in selectedTagKeys }
    val unselected = availableTags.filterNot { it.trim().lowercase(Locale.ROOT) in selectedTagKeys }
    val extraSelected = requiredTags.filter { req ->
        val reqKey = req.trim().lowercase(Locale.ROOT)
        availableTags.none { it.trim().lowercase(Locale.ROOT) == reqKey }
    }
    selected + extraSelected + unselected
}

@Composable
private fun ShelfFilterQueryField(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val keyboardController = LocalSoftwareKeyboardController.current
    val clearQueryCd = stringResource(R.string.shelf_filter_query_clear_cd)
    OutlinedTextField(
        value = query,
        onValueChange = { incoming ->
            // 仅移除换行符，绝不在输入中途对逗号同步清空/改写缓冲区（规避 IME restartInput 吞字）
            onQueryChange(incoming.replace("\n", "").replace("\r", ""))
        },
        placeholder = {
            Text(
                text = stringResource(R.string.shelf_filter_query_placeholder),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        leadingIcon = {
            Icon(
                painter = painterResource(R.drawable.ic_search),
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
        },
        trailingIcon = if (query.isNotEmpty()) {
            {
                IconButton(
                    onClick = { onQueryChange("") },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag(TAG_SHELF_FILTER_QUERY_CLEAR)
                        .semantics { contentDescription = clearQueryCd },
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_close),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        } else {
            null
        },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { keyboardController?.hide() }),
        modifier = modifier
            .fillMaxWidth()
            .testTag(TAG_SHELF_FILTER_QUERY),
    )
}

@Composable
private fun ShelfFilterProbeProgress(
    probedCount: Int,
    totalArchiveCount: Int,
    modifier: Modifier = Modifier,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier.testTag(TAG_SHELF_FILTER_PROBING),
    ) {
        CircularProgressIndicator(
            strokeWidth = 2.dp,
            modifier = Modifier.size(14.dp),
        )
        Text(
            text = if (totalArchiveCount > 0) {
                stringResource(
                    R.string.shelf_filter_probing_count,
                    probedCount,
                    totalArchiveCount,
                )
            } else {
                stringResource(R.string.shelf_filter_probing)
            },
            style = MaterialTheme.typography.labelSmall.withTnum(),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ShelfFilterChipsContent(
    filterState: ShelfFilterState,
    seriesGroups: List<ShelfSeriesGroup>,
    showSeriesRow: Boolean,
    orderedTags: List<String>,
    selectedTagKeys: Set<String>,
    tagsExpanded: Boolean,
    onTagsExpandedChange: (Boolean) -> Unit,
    onFilterChange: (ShelfFilterState) -> Unit,
) {
    val hasOverflowTags = orderedTags.size > DEFAULT_VISIBLE_FILTER_TAGS
    val visibleTags = remember(orderedTags, tagsExpanded, selectedTagKeys) {
        if (!hasOverflowTags || tagsExpanded) {
            orderedTags
        } else {
            val minCount = maxOf(
                DEFAULT_VISIBLE_FILTER_TAGS,
                orderedTags.count { it.trim().lowercase(Locale.ROOT) in selectedTagKeys },
            )
            orderedTags.take(minCount)
        }
    }

    // 来源与整理状态（单选）
    FilterRowBlock(label = stringResource(R.string.shelf_filter_section_status)) {
        ShelfSourceStatusFilter.entries.forEach { status ->
            ShelfPillChip(
                label = stringResource(statusLabelRes(status)),
                selected = filterState.statusFilter == status,
                onClick = { onFilterChange(filterState.copy(statusFilter = status)) },
                testTag = shelfStatusFilterTag(status),
            )
        }
    }

    // 系列分组（仅当非散图系列 > 1 时显示）
    if (showSeriesRow) {
        FilterRowBlock(label = stringResource(R.string.shelf_filter_section_series)) {
            ShelfPillChip(
                label = stringResource(R.string.shelf_filter_series_all),
                selected = filterState.selectedGroupKey == null,
                onClick = { onFilterChange(filterState.copy(selectedGroupKey = null)) },
                testTag = shelfSeriesFilterTag("all"),
            )
            seriesGroups.forEach { group ->
                ShelfPillChip(
                    label = if (group.isLooseGroup) {
                        stringResource(R.string.shelf_loose_group_title)
                    } else {
                        group.name
                    },
                    selected = filterState.selectedGroupKey == group.key,
                    onClick = {
                        val nextKey = if (filterState.selectedGroupKey == group.key) {
                            null
                        } else {
                            group.key
                        }
                        onFilterChange(filterState.copy(selectedGroupKey = nextKey))
                    },
                    testTag = shelfSeriesFilterTag(group.key),
                )
            }
        }
    }

    // 标签（同时包含 / AND）
    if (orderedTags.isNotEmpty()) {
        FilterRowBlock(label = stringResource(R.string.shelf_filter_section_tags)) {
            visibleTags.forEach { tag ->
                val key = tag.trim().lowercase(Locale.ROOT)
                val isSelected = key in selectedTagKeys
                ShelfPillChip(
                    label = tag,
                    selected = isSelected,
                    onClick = {
                        val nextTags = if (isSelected) {
                            filterState.requiredTags.filterNot {
                                it.trim().lowercase(Locale.ROOT) == key
                            }.toSet()
                        } else {
                            filterState.requiredTags + tag
                        }
                        onFilterChange(filterState.copy(requiredTags = nextTags))
                    },
                    testTag = shelfTagFilterTag(tag),
                )
            }
            if (hasOverflowTags && visibleTags.size < orderedTags.size) {
                AssistChip(
                    onClick = { onTagsExpandedChange(true) },
                    label = {
                        Text(
                            text = stringResource(R.string.shelf_filter_tags_expand, orderedTags.size),
                            maxLines = 1,
                            softWrap = false,
                        )
                    },
                    shape = CircleShape,
                    modifier = Modifier.testTag(TAG_SHELF_FILTER_EXPAND_TAGS),
                )
            } else if (hasOverflowTags && tagsExpanded) {
                AssistChip(
                    onClick = { onTagsExpandedChange(false) },
                    label = {
                        Text(
                            text = stringResource(R.string.shelf_filter_tags_collapse),
                            maxLines = 1,
                            softWrap = false,
                        )
                    },
                    shape = CircleShape,
                    modifier = Modifier.testTag(TAG_SHELF_FILTER_EXPAND_TAGS),
                )
            }
        }
    }
}

@Composable
internal fun ShelfFilterEmptySection(
    onClearAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    QuietSection(modifier = modifier) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.shelf_filter_empty_title),
                style = MaterialTheme.typography.titleMediumEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = stringResource(R.string.shelf_filter_empty_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.heightIn(min = 2.dp))
            OutlinedButton(
                onClick = onClearAll,
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag(TAG_SHELF_FILTER_CLEAR_EMPTY),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_close),
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.shelf_filter_empty_clear),
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

@Composable
private fun FilterRowBlock(
    label: String,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(0.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(0.dp),
        ) {
            content()
        }
    }
}

@Composable
private fun ShelfPillChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = {
            Text(
                text = label,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        leadingIcon = if (selected) {
            {
                Icon(
                    painter = painterResource(R.drawable.ic_check),
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
            }
        } else {
            null
        },
        shape = CircleShape,
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
            selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
            selectedLeadingIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
        ),
        border = if (selected) {
            null
        } else {
            BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        },
        modifier = Modifier.testTag(testTag),
    )
}

private fun statusLabelRes(status: ShelfSourceStatusFilter): Int = when (status) {
    ShelfSourceStatusFilter.All -> R.string.shelf_filter_status_all
    ShelfSourceStatusFilter.FoldersOnly -> R.string.shelf_filter_status_folders
    ShelfSourceStatusFilter.CbzOnly -> R.string.shelf_filter_status_cbz
    ShelfSourceStatusFilter.NeedsConfirmation -> R.string.shelf_filter_status_pending
    ShelfSourceStatusFilter.Untagged -> R.string.shelf_filter_status_untagged
}
