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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.safeDrawing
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
import androidx.compose.ui.draw.clipToBounds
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
    // 2026-12-10 用户裁决：芯片瀑布流从「页内拖动条展开」改为「底部抽屉」——
    // 页面上只留一行可点入口（当前选中摘要），点击用现成的 [BottomUpSheet] 弹出，
    // 芯片瀑布流整体搬进抽屉。去掉外部拖动条，收放不再改页面布局（零抖动）。
    var localOpen by rememberSaveable(stateKey) { mutableStateOf(false) }
    val isOpen = expanded ?: localOpen
    val setOpen: (Boolean) -> Unit = { next ->
        localOpen = next
        onExpandedChange?.invoke(next)
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 2.dp),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = pixFoldSurfaceBorder(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { setOpen(true) }
                .padding(horizontal = 16.dp, vertical = 14.dp)
                .testTag(TAG_WATERFALL_HANDLE),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = collapsedSummary,
                style = MaterialTheme.typography.labelLargeEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
    }

    if (isOpen) {
        BottomUpSheet(onDismissRequest = { setOpen(false) }) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp),
            ) {
                // 抽屉里单层滚动：芯片全展开（给一个极大的可用高度，等于不限高），
                // 由 BottomUpSheet 自己的 verticalScroll 负责滚动，避免双层滚动。
                CompositionLocalProvider(LocalChipMaxHeight provides 10000.dp) {
                    content()
                }
            }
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

    /**
     * 底栏**顶边**在窗口里的 y（像素），取历史最小值。
     *
     * 为什么用顶边而不是 [height]：底栏被芯片区压扁后，自报的 height 就是压扁值，
     * 芯片区再拿它算上限 ⇒ 压扁状态自洽、永远恢复不了（2026-12-06 真机：命名页底栏
     * 稳定停在 133px 而排序页 140px）。底栏贴屏底，只要没被顶出屏幕，顶边坐标与
     * 「当前被压多扁」无关，是真实可用的底边。
     *
     * 取最小值是为了抗「被顶出屏幕」：一旦被顶出，顶边会**变大**（更靠下），
     * 不更新最小值，上限就不会被越撑越高（旧实现的正反馈失控）。
     */
    var topInWindowPx by mutableFloatStateOf(Float.MAX_VALUE)
}

val LocalBottomBarHeight = compositionLocalOf { BottomBarHeightState() }

/**
 * 芯片行可用高度上限。由 [WaterfallChipSection] 实测后下发；
 * [SingleSelectChipRow] 读它决定限高 + 内滚的阈值（没有它时回退到保守常量）。
 */
val LocalChipMaxHeight = compositionLocalOf<Dp?> { null }

/**
 * 卡片内部「把手 + 各层内边距」占的高度，算上限时要先扣掉。
 * 组成：把手行 28dp + 内容区上内边距 8dp + Surface 上下各 2dp
 * + `SingleSelectChipRow` 外层 Column 的纵向 2dp × 2 = 44dp。
 * 注意 `ChipFlow` 自己的 `padding(vertical = 2.dp)` 写在 `heightIn(max)` **之后**，
 * 已含在限高约束内，不能重复扣；外层那 4dp 在限高之外，漏扣就会让卡片比上限高 4dp，
 * 底栏作为 Column 非加权末项被等量压扁（2026-12-06 真机：展开态底栏 133px vs 收起态 140px）。
 */
private val WATERFALL_HANDLE_RESERVE = 44.dp

/** 芯片区至少保留这么高，避免极端布局下被压成 0。 */
private val CHIP_MIN_SECTION_HEIGHT = 96.dp

/**
 * 芯片区之下的「有界 + 裁剪」区域（2026-12-06 用户要求抽出来，别每页各写一遍）。
 *
 * 三个页面的共同结构是：芯片瀑布流（非加权、按内容长到碰底栏）→ 下面的内容 → 底栏。
 * 中间内容必须**可压缩且被裁剪**，否则芯片区一长高，它们被压到 0 高仍会画出来、
 * 把底栏顶出屏幕。各页只需把「芯片之下的全部内容」放进这里，底栏留在外层即可。
 *
 * 必须是 `ColumnScope` 扩展：`weight` 只在 Column 作用域里可用。
 */
@Composable
fun ColumnScope.BoundedBelowChipsRegion(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .weight(1f)
            .clipToBounds(),
        content = content,
    )
}

/** 底栏保留量的下限（PageActionBar 实测约 40dp；只防「被压到 0 高」的正反馈）。 */
private val BOTTOM_BAR_MIN_RESERVE = 40.dp
