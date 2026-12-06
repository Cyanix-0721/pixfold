package com.cyanix.pixfold.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import com.cyanix.pixfold.R
import com.cyanix.pixfold.ui.theme.pixFoldSurfaceBorder

/**
 * 多项芯片的**统一瀑布流容器**（2026-12-06）：集合选择（排序页/命名页）、
 * 打包卷、元数据卷共用同一套「外层底托 + 内部限高滚动 + 可拖动收放条」。
 *
 * 此前只有集合页有私有拖动条，打包/元数据页只是「不收口」的芯片行 ——
 * 卷多时一直展开、下方预览被挤，用户实测发现「没有按照要求抽象出来」。
 * 本组件把这套交互放到一处，三页一致。
 *
 * - 芯片行不再有「全部 N 项」/「收起」芯片（由 `SingleSelectChipRow` 不收口实现）；
 *   收放只由底部把手负责。
 * - 把手：上拉收起 / 下拉展开 / 轻点切换；pill 在展开与收起态都**水平居中**。
 * - 收起时显示 [collapsedSummary]（当前选中项），让位给下方内容。
 * - 内部限高滚动由 `SingleSelectChipRow` 在「展开或不收口」时自动开启。
 *
 * @param stateKey 芯片组稳定且互不相同的 key，用于在旋转/重建后记住展开态。
 * @param collapsedSummary 收起时显示的当前项摘要；为空串时不渲染摘要行。
 * @param expanded 外部受控展开态；`null` 时本组件自行记住。
 * @param onExpandedChange 与 [expanded] 配合的回调；内部状态模式下可省略。
 * @param content 芯片内容（通常是 `SingleSelectChipRow` / `TwoLevelChipRows`）。
 *   **内部不要再垫底托**，本组件的 Surface 已是唯一一层。
 */
@Composable
fun WaterfallChipSection(
    stateKey: String,
    collapsedSummary: String,
    modifier: Modifier = Modifier,
    expanded: Boolean? = null,
    onExpandedChange: ((Boolean) -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    var localExpanded by rememberSaveable(stateKey) { mutableStateOf(true) }
    val isExpanded = expanded ?: localExpanded
    val setExpanded: (Boolean) -> Unit = { next ->
        localExpanded = next
        onExpandedChange?.invoke(next)
    }

    // ## 2026-12-06 用户裁决：芯片按内容长高，最高长到「碰到底栏」，不得越过底栏
    //
    // 之前用「窗口高 × 28%」封顶，会把最后一行芯片切掉一半。改成实测：
    // 芯片区顶边（自身在窗口里的 y）到「底栏顶边」之间的空间就是它的上限，
    // 超出部分在芯片区内部滚动。底栏高度由 `PageActionBar` 自己实测后写进
    // [LocalBottomBarHeight]（宿主页只需在根部 provide 一个状态实例）。
    var topInWindowPx by remember { mutableFloatStateOf(0f) }
    val density = LocalDensity.current
    val containerHeight = with(density) { LocalWindowInfo.current.containerSize.height.toDp() }
    val available = (
        containerHeight -
            with(density) { topInWindowPx.toDp() } -
            LocalBottomBarHeight.current.height -
            WATERFALL_HANDLE_RESERVE
        ).coerceAtLeast(CHIP_MIN_SECTION_HEIGHT)

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .onGloballyPositioned { topInWindowPx = it.positionInWindow().y }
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
                CompositionLocalProvider(LocalChipMaxHeight provides available) {
                    Box(modifier = Modifier.fillMaxWidth()) { content() }
                }
            }
            WaterfallDragHandle(
                expanded = isExpanded,
                collapsedSummary = collapsedSummary,
                onToggle = { setExpanded(!isExpanded) },
            )
        }
    }
}

/**
 * 瀑布流收放把手：上拉收起 / 下拉展开 / 轻点切换。
 *
 * 注意与旧 `CollectionWaterfallHandle` 的差异（刻意保留的语义）：
 * - 展开态 pill 行高 28dp，收起态 14dp；展开/收起都居中；
 * - 把手整体 48dp 点击/拖动目标（`heightIn(min=48)`），pill 只是视觉。
 */
@Composable
private fun WaterfallDragHandle(
    expanded: Boolean,
    collapsedSummary: String,
    onToggle: () -> Unit,
) {
    val density = LocalDensity.current
    val dragThresholdPx = remember(density) { with(density) { WATERFALL_DRAG_THRESHOLD.toPx() } }
    val currentExpanded by rememberUpdatedState(expanded)
    val currentOnToggle by rememberUpdatedState(onToggle)
    var isDragging by remember { mutableStateOf(false) }
    val pillWidth by animateDpAsState(
        targetValue = if (isDragging) 48.dp else 36.dp,
        label = "waterfall-handle-pill",
    )
    val cd = stringResource(if (expanded) R.string.a_chips_collapse_cd else R.string.a_chips_expand_cd)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = if (expanded) 28.dp else 48.dp)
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
                        if ((currentExpanded && accumulatedDragPx <= -dragThresholdPx) ||
                            (!currentExpanded && accumulatedDragPx >= dragThresholdPx)
                        ) {
                            toggledThisGesture = true
                            currentOnToggle()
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
            .testTag(TAG_WATERFALL_HANDLE),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = 12.dp,
                    end = 12.dp,
                    top = if (expanded) 0.dp else 10.dp,
                    bottom = if (expanded) 0.dp else 2.dp,
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (!expanded && collapsedSummary.isNotEmpty()) {
                Text(
                    text = collapsedSummary,
                    style = MaterialTheme.typography.labelLargeEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics(mergeDescendants = true) {}
                        .testTag(TAG_WATERFALL_COLLAPSED_LABEL),
                )
            }
            Box(
                modifier = Modifier.height(if (expanded) 28.dp else 14.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .width(pillWidth)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(
                                alpha = if (isDragging) 0.72f else 0.42f,
                            ),
                        )
                        .testTag(TAG_WATERFALL_PILL),
                )
            }
        }
    }
}

/** 全站共用把手的 testTag（与集合页历史常量同字符串，既有测试按它点）。 */
const val TAG_WATERFALL_HANDLE = "collection-waterfall-handle"
const val TAG_WATERFALL_PILL = "collection-waterfall-pill"
const val TAG_WATERFALL_COLLAPSED_LABEL = "collection-collapsed-label"

private val WATERFALL_DRAG_THRESHOLD = 16.dp

/**
 * 底栏高度状态（2026-12-06）：`PageActionBar` 实测自己的高度写进来，
 * 芯片区读它把上限算到「刚好碰到底栏」。宿主页在页面根部
 * `CompositionLocalProvider(LocalBottomBarHeight provides remember { BottomBarHeightState() })`。
 */
class BottomBarHeightState {
    var height by mutableStateOf(0.dp)
}

val LocalBottomBarHeight = compositionLocalOf { BottomBarHeightState() }

/**
 * 芯片行可用高度上限。由 [WaterfallChipSection] 实测后下发；
 * [SingleSelectChipRow] 读它决定限高 + 内滚的阈值（没有它时回退到保守常量）。
 */
val LocalChipMaxHeight = compositionLocalOf<Dp?> { null }

/** 把手自身占的高度（收起态摘要 + pill 行），算上限时要先扣掉。 */
private val WATERFALL_HANDLE_RESERVE = 48.dp

/** 芯片区至少保留这么高，避免极端布局下被压成 0。 */
private val CHIP_MIN_SECTION_HEIGHT = 96.dp
