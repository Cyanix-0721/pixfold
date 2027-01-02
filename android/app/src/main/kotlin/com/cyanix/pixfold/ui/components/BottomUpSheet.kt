package com.cyanix.pixfold.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.cyanix.pixfold.R

/** 底部上滑面板容器 tag（所有走本抽象的弹窗共用）。 */
const val TAG_BOTTOM_SHEET = "bottom-up-sheet"

/** 顶部拖拽把手 tag。 */
const val TAG_BOTTOM_SHEET_HANDLE = "bottom-up-sheet-handle"

/** 下拉超过这个距离即视为「收回」。 */
private val SHEET_DRAG_DISMISS = 76.dp

/**
 * 全站统一的**底部上滑面板**（2026-12-07 用户裁决）。
 *
 * 排序规则编辑器与命名结构编辑器原先各自在页面里「就地展开」：占掉主工作区高度、
 * 内容一多就被页面布局挤成只剩两行可见。改成从底部升起的面板后，编辑器有了独立空间，
 * 内容可在面板内滚动，主工作区不再被吃掉。
 *
 * ## 与既有弹窗共用同一套模糊
 *
 * 沿用 [DialogBlurRegistration]，背景模糊/压暗由 [DialogBlurHost] 统一施加 —— 与确认框、
 * 撤销范围弹窗完全一致，不另造一套视觉。
 *
 * ## 收回方式
 *
 * 三选一：顶部把手**下拉超过阈值**、**点面板外空白**、**系统返回键**。
 * 编辑器是「改动即时生效」，所以不需要「确定」按钮。
 *
 * @param onDismissRequest 请求关闭（下拉/点外部/返回键都会走到这里）。
 * @param maxHeightFraction 面板最高占屏高的比例；内容更多时在面板内滚动。
 * @param content 面板内容（已在内部套好 verticalScroll，调用方不必再包）。
 */
@Composable
fun BottomUpSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    tag: String? = TAG_BOTTOM_SHEET,
    maxHeightFraction: Float = 0.86f,
    content: @Composable ColumnScope.() -> Unit,
) {
    DialogBlurRegistration()
    val density = LocalDensity.current
    // 用窗口真实高度/宽度（containerSize）而非 Configuration.screenHeightDp/WidthDp
    val containerSize = LocalWindowInfo.current.containerSize
    val windowHeightPx = containerSize.height
    val windowWidthDp = with(density) { containerSize.width.toDp() }
    val maxHeight = with(density) { (windowHeightPx * maxHeightFraction).toDp() }
    val wideWindow = windowWidthDp >= TWO_PANE_MIN_WIDTH
    val thresholdPx = with(density) { SHEET_DRAG_DISMISS.toPx() }
    val handleCd = stringResource(R.string.bottom_sheet_drag_cd)

    // 首次组合时把 shown 置 true，触发一次「从底部滑入」；Dialog 自身不提供入场动画。
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    var dragOffset by remember { mutableFloatStateOf(0f) }

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // 面板之外的透明区域：点它关闭。全屏 Dialog 下系统的「点外部」判定不到，
            // 必须自己铺一层；它盖在面板下面，点面板不会穿透（Surface 会吃掉点击）。
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    // 纯装饰性遮罩：用 pointerInput 接收「点空白关闭」，不产生 OnClick 语义 ——
                    // 既满足无障碍（读屏不该聚焦一块全屏空白），又不引入无标签可点节点。
                    .pointerInput(Unit) { detectTapGestures { onDismissRequest() } },
            )
            AnimatedVisibility(
                visible = shown,
                modifier = Modifier.align(Alignment.BottomCenter),
                enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
                exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
            ) {
                Surface(
                    modifier = modifier
                        .then(if (wideWindow) Modifier.widthIn(max = 560.dp) else Modifier)
                        .fillMaxWidth()
                        .heightIn(max = maxHeight)
                        .graphicsLayer { translationY = dragOffset }
                        .then(if (tag != null) Modifier.testTag(tag) else Modifier),
                    shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    tonalElevation = 6.dp,
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        // 顶部拖拽把手：下滑跟手，松开超阈值即收回。
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .pointerInput(thresholdPx) {
                                    detectVerticalDragGestures(
                                        onVerticalDrag = { _, dragAmount ->
                                            dragOffset = (dragOffset + dragAmount).coerceAtLeast(0f)
                                        },
                                        onDragEnd = {
                                            if (dragOffset > thresholdPx) onDismissRequest() else dragOffset = 0f
                                        },
                                        onDragCancel = { dragOffset = 0f },
                                    )
                                }
                                .testTag(TAG_BOTTOM_SHEET_HANDLE)
                                .semantics { contentDescription = handleCd }
                                .padding(vertical = 14.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(36.dp)
                                    .height(4.dp)
                                    .background(
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                                        shape = RoundedCornerShape(percent = 50),
                                    ),
                            )
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState())
                                // 水平内边距交给内容自己（编辑器自带 12dp），这里只兜底部安全间距，
                                // 否则两页叠两层 padding 会把内部两列布局压窄（命名页「分隔符/大小写」截断）。
                                .padding(bottom = 24.dp),
                            content = content,
                        )
                    }
                }
            }
        }
    }
}
