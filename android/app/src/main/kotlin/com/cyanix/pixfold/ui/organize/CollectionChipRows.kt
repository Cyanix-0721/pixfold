package com.cyanix.pixfold.ui.organize

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cyanix.pixfold.R
import com.cyanix.pixfold.domain.model.ImageCollection
import com.cyanix.pixfold.domain.source.groupCollections
import com.cyanix.pixfold.ui.components.ChipRowTags
import com.cyanix.pixfold.ui.components.TwoLevelChipRows
import com.cyanix.pixfold.ui.components.TwoLevelGroup
import com.cyanix.pixfold.ui.theme.pixFoldSurfaceBorder

/** 1 级芯片(series 或单本)的 testTag 生成器 —— 只用于 series,单本沿用 [collectionTag]。 */
fun groupTag(key: String) = "collection-group-$key"

/** 1 级芯片「全部 N 项」入口的 testTag。 */
const val TAG_COLLECTION_GROUP_ALL = "collection-group-all"

/** 2 级芯片(选中 series 下的各单本)整行的 testTag —— 只在浮层打开时存在。 */
const val TAG_COLLECTION_BOOK_ROW = "collection-book-row"

/** 2 级芯片「全部 N 项」入口的 testTag。 */
const val TAG_COLLECTION_BOOK_ALL = "collection-book-all"

/** 集合瀑布流底部的可下拉/上拉收起小横条 testTag。 */
const val TAG_COLLECTION_WATERFALL_HANDLE = "collection-waterfall-handle"

/** 集合瀑布流展开态拉手居中横条的 testTag。 */
const val TAG_COLLECTION_WATERFALL_PILL = "collection-waterfall-pill"

/** 集合瀑布流收起态时展示「当前选中集合」的单行摘要标签 testTag。 */
const val TAG_COLLECTION_COLLAPSED_LABEL = "collection-collapsed-label"

private val WATERFALL_HANDLE_HEIGHT = 28.dp
private val WATERFALL_DRAG_THRESHOLD = 16.dp

/**
 * 集合切换芯片行 —— **两级**(用户 2026-10-19 裁决,原话「芯片分2级别,series或单本作为
 * 1级,series作为2级,如果选择series,收缩series芯片组到一行,下面添加显示2级芯片组选择
 * series下的单本」)。
 *
 * 2026-10-19 起**状态逻辑已抽到 `ui/components/TwoLevelChipRows`**(用户随后要求把同一交互
 * 推广到工作流 A 步骤 2 与工作流 B 元数据步骤 ⇒ 三处共用一份;否则下次改交互只会改到一半,
 * 而这类漂移表现为「某页能切、另一页切不动」,最难归因)。本文件只剩「把图片集合映射成
 * 1 级条目 + 注入集合页的 tag 与文案」这层适配,**对外 tag 体系与文案全部不变**,
 * 既有 18 个按 `collectionTag(...)` 点芯片的测试无需改动。
 *
 * ## 为什么是两级
 *
 * 真实素材的层级是「系列 / 单本 / 页」(市面素材常见形态:一个系列目录下若干本)。
 * 「每个**直接含图片的目录** = 一个集合」之后,一个工作区里可能既有独立单本、又有系列,
 * 平铺成一行时系列名与书名混在一起,用户分不清哪些是同一系列的几本。
 *
 * ## 两条既有语义仍然成立
 *
 * 1. **单本 1 级芯片沿用 [collectionTag]**(不是新 tag):既有测试按它点芯片,语义没变。
 * 2. 切集合必须回到顶部 —— 由调用方在 `onSelect` 里处理(`scrollSignal++`),
 *    本组件只管「选中了哪个 id」。
 */
@Composable
fun CollectionChipRows(
    collections: List<ImageCollection>,
    activeId: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    waterfallExpanded: Boolean? = null,
    onWaterfallExpandedChange: ((Boolean) -> Unit)? = null,
) {
    val groups = remember(collections) {
        groupCollections(collections).map { group ->
            TwoLevelGroup(
                key = group.key,
                name = group.name,
                isSeries = group.isSeries,
                members = group.collections,
            )
        }
    }
    if (groups.sumOf { it.members.size } <= 1) return

    var localExpanded by rememberSaveable { mutableStateOf(true) }
    val isExpanded = waterfallExpanded ?: localExpanded
    val setExpanded: (Boolean) -> Unit = { next ->
        localExpanded = next
        onWaterfallExpandedChange?.invoke(next)
    }

    val activeCollection = collections.firstOrNull { it.id == activeId } ?: collections.firstOrNull()
    val activeDisplayName = activeCollection?.let { c ->
        if (c.seriesName.isNotEmpty()) "${c.seriesName} / ${c.name}" else c.name
    }.orEmpty()
    val activeChipText = activeCollection?.let { c ->
        stringResource(R.string.a_collection_chip, activeDisplayName, c.images.size)
    }.orEmpty()
    val collapsedSummary = stringResource(R.string.a_chips_collapsed_current, activeChipText)

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 2.dp),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = pixFoldSurfaceBorder(),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            AnimatedVisibility(
                visible = isExpanded,
                enter = expandVertically(expandFrom = Alignment.Top) + fadeIn(),
                exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut(),
            ) {
                TwoLevelChipRows(
                    groups = groups,
                    activeItemId = activeId,
                    idOf = { it.id },
                    onSelect = onSelect,
                    topTags = ChipRowTags(
                        selectorTag = TAG_COLLECTION_ROW,
                        chipTag = ::groupTag,
                        allEntryTag = TAG_COLLECTION_GROUP_ALL,
                    ),
                    childTags = ChipRowTags(
                        selectorTag = TAG_COLLECTION_BOOK_ROW,
                        chipTag = ::collectionTag,
                        allEntryTag = TAG_COLLECTION_BOOK_ALL,
                    ),
                    singleTopChipTag = ::collectionTag,
                    topChipDescription = { group ->
                        if (group.isSeries) {
                            stringResource(R.string.a_series_cd, group.name)
                        } else {
                            stringResource(R.string.a_collection_cd, group.name)
                        }
                    },
                    topChipLabel = { group ->
                        stringResource(
                            R.string.a_collection_chip,
                            group.name,
                            group.members.sumOf { it.images.size },
                        )
                    },
                    topAllEntryText = { n -> pluralsAllEntry(n) },
                    childChipDescription = { collection -> stringResource(R.string.a_collection_cd, collection.name) },
                    childChipLabel = { collection ->
                        stringResource(
                            R.string.a_collection_chip,
                            collection.name,
                            collection.images.size,
                        )
                    },
                    childAllEntryText = { n -> pluralsAllEntry(n) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            CollectionWaterfallHandle(
                expanded = isExpanded,
                collapsedSummary = collapsedSummary,
                onExpand = { setExpanded(true) },
                onCollapse = { setExpanded(false) },
                onToggle = { setExpanded(!isExpanded) },
            )
        }
    }
}

/**
 * 集合瀑布流底部的收放拉手横条：上拉或轻点隐藏瀑布流为下方网格/列表腾出显示空间，
 * 下拉或轻点重新展开；收起态下展示当前选中集合的单行摘要与旋转箭头，避免失去位置感。
 */
@Composable
private fun CollectionWaterfallHandle(
    expanded: Boolean,
    collapsedSummary: String,
    onExpand: () -> Unit,
    onCollapse: () -> Unit,
    onToggle: () -> Unit,
) {
    val density = LocalDensity.current
    val dragThresholdPx = remember(density) { with(density) { WATERFALL_DRAG_THRESHOLD.toPx() } }
    val currentExpanded by rememberUpdatedState(expanded)
    val currentOnExpand by rememberUpdatedState(onExpand)
    val currentOnCollapse by rememberUpdatedState(onCollapse)
    var isDragging by remember { mutableStateOf(false) }
    val pillWidth by animateDpAsState(
        targetValue = if (isDragging) 48.dp else 36.dp,
        label = "collection-handle-pill",
    )
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "collection-handle-chevron",
    )
    val cd = stringResource(if (expanded) R.string.a_chips_collapse_cd else R.string.a_chips_expand_cd)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = if (expanded) WATERFALL_HANDLE_HEIGHT else 48.dp)
            .pointerInput(dragThresholdPx) {
                var accumulatedDragPx = 0f
                var toggledThisGesture = false
                detectVerticalDragGestures(
                    onDragStart = {
                        accumulatedDragPx = 0f
                        toggledThisGesture = false
                        isDragging = true
                    },
                    onDragEnd = {
                        accumulatedDragPx = 0f
                        toggledThisGesture = false
                        isDragging = false
                    },
                    onDragCancel = {
                        accumulatedDragPx = 0f
                        toggledThisGesture = false
                        isDragging = false
                    },
                    onVerticalDrag = { change, dragAmount ->
                        change.consume()
                        if (toggledThisGesture) return@detectVerticalDragGestures
                        accumulatedDragPx += dragAmount
                        if (currentExpanded && accumulatedDragPx <= -dragThresholdPx) {
                            toggledThisGesture = true
                            currentOnCollapse()
                        } else if (!currentExpanded && accumulatedDragPx >= dragThresholdPx) {
                            toggledThisGesture = true
                            currentOnExpand()
                        }
                    },
                )
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Button,
                onClick = onToggle,
            )
            .semantics { contentDescription = cd }
            .testTag(TAG_COLLECTION_WATERFALL_HANDLE),
        contentAlignment = Alignment.Center,
    ) {
        if (expanded) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(WATERFALL_HANDLE_HEIGHT)
                    .padding(horizontal = 12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .width(pillWidth)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(
                                alpha = if (isDragging) 0.72f else 0.42f,
                            ),
                        )
                        .testTag(TAG_COLLECTION_WATERFALL_PILL),
                )
                Icon(
                    painter = painterResource(R.drawable.ic_arrow_drop_down),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(
                        alpha = if (isDragging) 0.85f else 0.65f,
                    ),
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .size(18.dp)
                        .graphicsLayer { rotationZ = chevronRotation },
                )
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = collapsedSummary,
                    style = MaterialTheme.typography.labelLargeEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .semantics(mergeDescendants = true) {}
                        .testTag(TAG_COLLECTION_COLLAPSED_LABEL),
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .width(20.dp)
                            .height(3.dp)
                            .clip(CircleShape)
                            .background(
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(
                                    alpha = if (isDragging) 0.72f else 0.42f,
                                ),
                            ),
                    )
                    Icon(
                        painter = painterResource(R.drawable.ic_arrow_drop_down),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .size(20.dp)
                            .graphicsLayer { rotationZ = chevronRotation },
                    )
                }
            }
        }
    }
}

/**
 * 「全部 N 项」的文案 —— 集合芯片不论量词是系列还是单本,都统一叫「项」。
 *
 * ⚠️ 必须是 `@Composable`:`pluralStringResource` 只能在组合里调。写成普通函数会让
 * `allEntryText: @Composable (Int) -> String` 的 lambda 无法直接引用。
 */
@Composable
private fun pluralsAllEntry(n: Int): String =
    pluralStringResource(R.plurals.collection_all, n, n)
