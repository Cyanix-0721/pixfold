package com.cyanix.pixfold.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import com.cyanix.pixfold.ui.theme.pixFoldSurfaceBorder

/**
 * 多项芯片的**统一瀑布流入口**（2026-12-10 起）：集合选择（排序页/命名页）、
 * 打包卷、元数据卷共用。
 *
 * 页面上只有一行可点摘要（[collapsedSummary]）——点击用 [BottomUpSheet] 弹出抽屉，
 * 芯片瀑布流整体在抽屉里（`LocalChipMaxHeight = 10000.dp`，抽屉自己滚动，芯片不限高）。
 *
 * @param stateKey 芯片组稳定且互不相同的 key，用于在旋转/重建后记住抽屉开合。
 * @param collapsedSummary 入口行上显示的当前项摘要。
 * @param expanded 外部受控状态（现在 = 抽屉是否打开）；`null` 时本组件自行记住。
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

/** 瀑布流入口行的 testTag（沿用旧名，既有测试按它点）。 */
const val TAG_WATERFALL_HANDLE = "collection-waterfall-handle"

/**
 * 芯片行可用高度上限，由 [WaterfallChipSection] 在抽屉里下发 (10000.dp = 不限高)；
 * [SingleSelectChipRow] 读它决定限高 + 内滚的阈值（没有它时回退到保守常量）。
 */
val LocalChipMaxHeight = compositionLocalOf<Dp?> { null }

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
