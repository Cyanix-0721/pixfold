package com.cyanix.pixfold.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.cyanix.pixfold.ui.theme.pixFoldSafeDrawingInsets

val TWO_PANE_MIN_WIDTH: Dp = 600.dp
val COMPACT_HEIGHT_THRESHOLD: Dp = 480.dp
val TWO_PANE_DIVIDER_WIDTH: Dp = 1.dp

private val LEFT_PANE_MIN_WIDTH: Dp = 248.dp
private val LEFT_PANE_MAX_WIDTH: Dp = 340.dp
private const val LEFT_PANE_WIDTH_RATIO: Float = 0.34f
private val RIGHT_PANE_MIN_WIDTH: Dp = 320.dp
private val SHELF_HORIZONTAL_PADDING: Dp = 32.dp

const val TAG_TWO_PANE_LEFT = "two-pane-left"
const val TAG_TWO_PANE_LEFT_FOOTER = "two-pane-left-footer"
const val TAG_TWO_PANE_RIGHT = "two-pane-right"

@Immutable
data class PixFoldLayoutMetrics(
    val isTwoPane: Boolean,
    val isCompactHeight: Boolean,
    val leftPaneWidth: Dp,
    val rightPaneWidth: Dp,
)

/**
 * 根据**消费 `contentInsets` 后**的可用内容区宽高计算单/双栏度量。
 *
 * - `availableWidth >= 600.dp` 进入左控右内容双栏；
 * - `availableHeight < 480.dp` 视为矮横屏（收紧左栏垂直间距、头高与导航排布）。
 */
fun computePixFoldLayoutMetrics(
    availableWidth: Dp,
    availableHeight: Dp,
): PixFoldLayoutMetrics {
    val isTwoPane = availableWidth >= TWO_PANE_MIN_WIDTH
    val isCompactHeight = availableHeight < COMPACT_HEIGHT_THRESHOLD
    if (!isTwoPane) {
        return PixFoldLayoutMetrics(
            isTwoPane = false,
            isCompactHeight = isCompactHeight,
            leftPaneWidth = 0.dp,
            rightPaneWidth = availableWidth,
        )
    }
    val leftPaneWidth = (availableWidth * LEFT_PANE_WIDTH_RATIO)
        .coerceIn(LEFT_PANE_MIN_WIDTH, LEFT_PANE_MAX_WIDTH)
    val rightPaneWidth = (availableWidth - leftPaneWidth - TWO_PANE_DIVIDER_WIDTH)
        .coerceAtLeast(RIGHT_PANE_MIN_WIDTH)
    return PixFoldLayoutMetrics(
        isTwoPane = true,
        isCompactHeight = isCompactHeight,
        leftPaneWidth = leftPaneWidth,
        rightPaneWidth = rightPaneWidth,
    )
}

/** 估算给定总宽在双栏模式下的右栏内容宽度（供设置页横屏自适应预览与单测复用）。 */
fun twoPaneRightWidthOf(totalWidth: Dp): Dp =
    computePixFoldLayoutMetrics(totalWidth, COMPACT_HEIGHT_THRESHOLD).rightPaneWidth

/** 计算书架封面网格在双栏右栏下的自适应列数（范围 `3..7`）。 */
fun adaptiveShelfColumnCount(
    rightPaneWidth: Dp,
    cardMinWidth: Dp = 118.dp,
): Int = ((rightPaneWidth - SHELF_HORIZONTAL_PADDING) / cardMinWidth).toInt().coerceIn(3, 7)

/**
 * 响应式断点测量容器：在 [BoxWithConstraints] 内扣除 [contentInsets] 得到真实可用宽高，
 * **不在外层施加 `windowInsetsPadding`**，从而让竖屏 `< 600.dp` 分支直接执行原有组件树、
 * 避免双重 inset 消费并保证既有竖屏黄金图零漂移。
 */
@Composable
fun PixFoldResponsiveContainer(
    modifier: Modifier = Modifier,
    contentInsets: WindowInsets = pixFoldSafeDrawingInsets(),
    content: @Composable (metrics: PixFoldLayoutMetrics) -> Unit,
) {
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val insetHorizontal = with(density) {
            (contentInsets.getLeft(density, layoutDirection) +
                contentInsets.getRight(density, layoutDirection)).toDp()
        }
        val insetVertical = with(density) {
            (contentInsets.getTop(density) + contentInsets.getBottom(density)).toDp()
        }
        val availableWidth = (maxWidth - insetHorizontal).coerceAtLeast(0.dp)
        val availableHeight = (maxHeight - insetVertical).coerceAtLeast(0.dp)
        val metrics = computePixFoldLayoutMetrics(availableWidth, availableHeight)
        content(metrics)
    }
}

/**
 * 全站统一「左控右内容」双栏脚手架。
 *
 * - 外层单次消费 [contentInsets]，右栏内嵌子页面一律传 `WindowInsets(0)`；
 * - 左右两栏在浅色、深色与纯黑 OLED 全主题统一使用 `MaterialTheme.colorScheme.surface`
 *   （禁用 `surfaceContainerLow`，防止与左栏内部卡片融色或产生双层描边）；
 * - 矮横屏（`availableHeight < 480.dp`）且软键盘弹起时，自动将 [leftFooter] 解固至可滚
 *   [leftBody] 尾部，确保输入框区不被 `header + leftFooter` 压扁。
 */
@Composable
fun PixFoldTwoPaneScaffold(
    modifier: Modifier = Modifier,
    contentInsets: WindowInsets = pixFoldSafeDrawingInsets(),
    imeVisibleOverride: Boolean? = null,
    header: @Composable ColumnScope.() -> Unit,
    leftBody: @Composable ColumnScope.() -> Unit,
    leftFooter: (@Composable ColumnScope.() -> Unit)? = null,
    rightContent: @Composable BoxScope.(rightPaneWidth: Dp, metrics: PixFoldLayoutMetrics) -> Unit,
) {
    val density = LocalDensity.current
    val surfaceColor = MaterialTheme.colorScheme.surface
    val dividerColor = MaterialTheme.colorScheme.outlineVariant
    val imeVisible = imeVisibleOverride ?: (WindowInsets.ime.getBottom(density) > 0)

    Surface(
        modifier = modifier.fillMaxSize(),
        color = surfaceColor,
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(contentInsets),
        ) {
            val metrics = computePixFoldLayoutMetrics(maxWidth, maxHeight)
            val leftWidth = if (metrics.isTwoPane) {
                metrics.leftPaneWidth
            } else {
                (maxWidth * LEFT_PANE_WIDTH_RATIO).coerceIn(LEFT_PANE_MIN_WIDTH, LEFT_PANE_MAX_WIDTH)
            }
            val rightWidth = if (metrics.isTwoPane) {
                metrics.rightPaneWidth
            } else {
                (maxWidth - leftWidth - TWO_PANE_DIVIDER_WIDTH).coerceAtLeast(0.dp)
            }
            val pinFooter = leftFooter != null && !(metrics.isCompactHeight && imeVisible)

            Row(modifier = Modifier.fillMaxSize()) {
                Column(
                    modifier = Modifier
                        .width(leftWidth)
                        .fillMaxHeight()
                        .background(surfaceColor)
                        .testTag(TAG_TWO_PANE_LEFT),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        content = header,
                    )
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                    ) {
                        leftBody()
                        if (leftFooter != null && !pinFooter) {
                            HorizontalDivider(
                                thickness = TWO_PANE_DIVIDER_WIDTH,
                                color = dividerColor,
                            )
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                content = leftFooter,
                            )
                        }
                    }
                    if (leftFooter != null && pinFooter) {
                        HorizontalDivider(
                            thickness = TWO_PANE_DIVIDER_WIDTH,
                            color = dividerColor,
                        )
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag(TAG_TWO_PANE_LEFT_FOOTER),
                            content = leftFooter,
                        )
                    }
                }
                VerticalDivider(
                    thickness = TWO_PANE_DIVIDER_WIDTH,
                    color = dividerColor,
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .background(surfaceColor)
                        .testTag(TAG_TWO_PANE_RIGHT),
                ) {
                    rightContent(rightWidth, metrics)
                }
            }
        }
    }
}

/**
 * 左栏纵向导航项原语：最小高度 `48.dp`，全圆角胶囊选中底色（`secondaryContainer`）。
 */
@Composable
fun PixFoldPaneNavItem(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    @DrawableRes iconRes: Int? = null,
    badgeText: String? = null,
    testTag: String? = null,
) {
    val containerColor = if (selected) {
        MaterialTheme.colorScheme.secondaryContainer
    } else {
        Color.Transparent
    }
    val contentColor = if (selected) {
        MaterialTheme.colorScheme.onSecondaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(CircleShape)
            .background(containerColor)
            .selectable(
                selected = selected,
                role = Role.Tab,
                onClick = onClick,
            )
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (iconRes != null) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(20.dp),
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (!badgeText.isNullOrEmpty()) {
            Text(
                text = badgeText,
                style = MaterialTheme.typography.labelMedium,
                color = contentColor,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}
