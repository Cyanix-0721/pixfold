package com.cyanix.pixfold.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

private const val SLOT_MESSAGE = "message"
private const val SLOT_ACTIONS = "actions"

/**
 * 通用自适应单/双行 Snackbar 布局（对齐 Material 3 `actionOnNewLine` 规范）。
 *
 * 采用单次测量 + `maxIntrinsicWidth` 判断：
 * - 单行文案宽度 + 间距 + 按钮区宽度 ≤ 容器可用宽度 → 紧凑单行，垂直居中对齐；
 * - 放不下（如英文、`1.3×` 字体、长操作名或含失败数）→ 上行完整文案（允许折行）、下行右对齐按钮。
 */
@Composable
fun AdaptiveSnackbarLayout(
    message: @Composable () -> Unit,
    actions: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    horizontalGap: Dp = 8.dp,
    verticalGap: Dp = 2.dp,
    twoLineTopExtraPadding: Dp = 6.dp,
    twoLineMessageEndPadding: Dp = 8.dp,
) {
    Layout(
        content = {
            Box(modifier = Modifier.layoutId(SLOT_MESSAGE)) { message() }
            Box(modifier = Modifier.layoutId(SLOT_ACTIONS)) { actions() }
        },
        modifier = modifier,
    ) { measurables, constraints ->
        val messageMeasurable = measurables.first { it.layoutId == SLOT_MESSAGE }
        val actionsMeasurable = measurables.first { it.layoutId == SLOT_ACTIONS }

        val hGapPx = horizontalGap.roundToPx()
        val vGapPx = verticalGap.roundToPx()
        val twoLineTopExtraPx = twoLineTopExtraPadding.roundToPx()
        val twoLineMsgEndPx = twoLineMessageEndPadding.roundToPx()

        val looseConstraints = constraints.copy(minWidth = 0, minHeight = 0)
        val actionsPlaceable = actionsMeasurable.measure(looseConstraints)

        val messageSingleLineWidth = messageMeasurable.maxIntrinsicWidth(Constraints.Infinity)
        val fitsSingleRow = constraints.maxWidth != Constraints.Infinity &&
            messageSingleLineWidth + hGapPx + actionsPlaceable.width <= constraints.maxWidth

        if (fitsSingleRow) {
            val maxMessageWidth = (constraints.maxWidth - actionsPlaceable.width - hGapPx).coerceAtLeast(0)
            val messagePlaceable = messageMeasurable.measure(
                looseConstraints.copy(maxWidth = maxMessageWidth),
            )
            val height = maxOf(messagePlaceable.height, actionsPlaceable.height)
                .coerceIn(constraints.minHeight, constraints.maxHeight)
            val width = constraints.maxWidth
            layout(width, height) {
                messagePlaceable.placeRelative(
                    x = 0,
                    y = (height - messagePlaceable.height) / 2,
                )
                actionsPlaceable.placeRelative(
                    x = (width - actionsPlaceable.width).coerceAtLeast(0),
                    y = (height - actionsPlaceable.height) / 2,
                )
            }
        } else {
            val maxMessageWidth = if (constraints.hasBoundedWidth) {
                (constraints.maxWidth - twoLineMsgEndPx).coerceAtLeast(0)
            } else {
                Constraints.Infinity
            }
            val messagePlaceable = messageMeasurable.measure(
                looseConstraints.copy(maxWidth = maxMessageWidth),
            )
            val desiredWidth = maxOf(messagePlaceable.width + twoLineMsgEndPx, actionsPlaceable.width)
            val width = if (constraints.hasBoundedWidth) {
                constraints.maxWidth
            } else {
                desiredWidth.coerceIn(constraints.minWidth, constraints.maxWidth)
            }
            val height = (twoLineTopExtraPx + messagePlaceable.height + vGapPx + actionsPlaceable.height)
                .coerceIn(constraints.minHeight, constraints.maxHeight)
            layout(width, height) {
                messagePlaceable.placeRelative(
                    x = 0,
                    y = twoLineTopExtraPx,
                )
                actionsPlaceable.placeRelative(
                    x = (width - actionsPlaceable.width).coerceAtLeast(0),
                    y = twoLineTopExtraPx + messagePlaceable.height + vGapPx,
                )
            }
        }
    }
}
