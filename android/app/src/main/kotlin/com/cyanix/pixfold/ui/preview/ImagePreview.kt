package com.cyanix.pixfold.ui.preview

import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cyanix.pixfold.R
import com.cyanix.pixfold.domain.model.SourceItem
import com.cyanix.pixfold.ui.components.ItemThumb
import com.cyanix.pixfold.ui.components.pixFoldSharedElement
import com.cyanix.pixfold.ui.theme.pixFoldSurfaceBorder
import com.cyanix.pixfold.ui.workspace.LocalThumbnailSource
import com.cyanix.pixfold.ui.workspace.ThumbnailSource
import kotlinx.coroutines.launch
import com.cyanix.pixfold.ui.theme.pixFoldSafeDrawingInsets

const val TAG_PREVIEW = "preview-root"
const val TAG_PREVIEW_IMAGE = "preview-image"
const val TAG_PREVIEW_PAGE_LABEL = "preview-page-label"
const val TAG_PREVIEW_PAGE_PILL = "preview-page-pill"
const val TAG_PREVIEW_TOOLBAR = "preview-floating-toolbar"
const val TAG_PREVIEW_ZOOM_RESET = "preview-zoom-reset"
const val TAG_PREVIEW_NEXT = "preview-next"
const val TAG_PREVIEW_PREV = "preview-prev"
const val TAG_PREVIEW_CLOSE = "preview-close"
const val TAG_PREVIEW_IMAGE_PREV = "preview-image-prev"
const val TAG_PREVIEW_IMAGE_NEXT = "preview-image-next"

/** 仅供测试观测 [ImagePreview] 的重组次数；生产环境下为 null，零运行时开销。 */
internal val LocalPreviewRecompositionObserver = staticCompositionLocalOf<((String) -> Unit)?> { null }

/**
 * 用于可测的状态描述:把当前缩放写成可断言的语义值(避免只测内部数据)。
 *
 * 这里**只有数字,没有文案** —— `缩放` 二字由 `R.string.preview_zoom_cd` 提供。
 * 这样它仍是纯函数(非 `@Composable`),测试可以照旧在组合之外反向调用它做自洽比较,
 * 不因界面语言改变而失配。
 *
 * `Locale.ROOT` 是刻意的:否则德语等区域会格式化成 `1,00`,同一个小数点在不同设备上
 * 表现不同(该值只作参数,不参与任何相等性/文件名判断)。
 */
fun zoomAmount(scale: Float): String = String.format(java.util.Locale.ROOT, "%.2f", scale)

/** 双击放大的目标倍率。 */
private const val DOUBLE_TAP_SCALE = 2f

/** 超过该倍率时切换为可点击的缩放复位胶囊，否则显示手势提示胶囊。 */
private const val ZOOM_PILL_THRESHOLD = 1.05f

/**
 * 预览解码尺寸相对显示尺寸的倍数（至少覆盖双击放大）。
 *
 * 只按显示尺寸解码时，双击放大 2× 后每个屏幕像素只摊到半个源像素，必然发糊
 * （2026-11-15 真机回归）。按 2× 显示尺寸请求，双击后接近 1:1。
 */
private const val PREVIEW_DECODE_SCALE = 2L

/**
 * 预览请求解码尺寸的上限（px）。
 *
 * 手机屏幕的物理长边目前最多 4K 级；即使按 2× 显示尺寸请求，长边也以 4096 兜底，
 * 避免大屏或极端无界约束（Constraints.Infinity）把位图撑爆。
 */
private const val MAX_PREVIEW_REQUEST_PX = 4096

/** 显示边长 → 解码边长；按 [PREVIEW_DECODE_SCALE] 预留放大像素，并以 [MAX_PREVIEW_REQUEST_PX] 封顶。 */
private fun previewRequestPx(displayPx: Int): Int =
    (displayPx.toLong() * PREVIEW_DECODE_SCALE)
        .coerceIn(1L, MAX_PREVIEW_REQUEST_PX.toLong())
        .toInt()

/**
 * 大图预览(验收第 2 项):自适应窗口、可缩放、可拖动平移、可翻页。
 *
 * 实现要点:
 *  - 缩放/平移**自研**(`detectTransformGestures` / `detectTapGestures`),不引入三方库;
 *  - 图片占满可用空间(`fillMaxSize`)即"自适应窗口";
 *  - 缩放的当前值通过 `stateDescription` 暴露,使 UI 测试能断言**界面真的变了**;
 *  - 消费系统栏 inset(P1 真机教训)。
 *
 * @param rename 重命名接线;**为 null 即本页不提供改名**(默认),
 *   [ImagePreviewTest] 等单独使用场景无需构造它。
 *   传值后顶部出现「重命名」按钮,写回的是**命名页同一份**覆盖表。
 * @param imageSource 预览专用图片来源。App 传入**不走 512px 缩略图缓存**的全尺寸解码源;
 *   为 null 时退回 [LocalThumbnailSource],既有测试路径行为不变。
 */
@Composable
fun ImagePreview(
    items: List<SourceItem>,
    initialIndex: Int,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    rename: PreviewRename? = null,
    imageSource: ThumbnailSource? = null,
    /**
     * 共享元素 scope（排序页缩略图 ↔ 全屏大图）。为 null 时不挂共享元素修饰符，
     * 既有单独使用/测试场景行为完全不变。
     */
    sharedTransitionScope: SharedTransitionScope? = null,
) {
    LocalPreviewRecompositionObserver.current?.let { observe ->
        SideEffect { observe("ImagePreview") }
    }
    // 预览专用的图片来源（App 传入不走 512px 缩略图缓存的全尺寸解码源）。
    // 为 null 时退回全局缩略图源：既有 UI 测试路径行为不变。
    val source = imageSource ?: LocalThumbnailSource.current
    if (items.isEmpty()) {
        Box(modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
            Text(stringResource(R.string.preview_no_images), color = Color.White)
        }
        return
    }

    // 页码与缩放/平移状态分离并 keyed on `items.size`（P1 #8）：
    // - `items.size` 变化（工作区实时刷新增删图片）时重算页数上限，防止 `count` 过期；
    // - 缩放与平移只在 draw-phase `graphicsLayer { ... }`、`semantics { ... }` 与隔离的叶子胶囊中读取，
    //   双指缩放、双击弹性放大与拖拽平移期间 ImagePreview / ImagePreviewContent 零组合 phase 重组。
    var pageIndex by remember(items.size) {
        mutableIntStateOf(initialIndex.coerceIn(0, (items.size - 1).coerceAtLeast(0)))
    }
    var chromeVisible by remember { mutableStateOf(true) }
    // 缩放/平移实时值用普通 state **同步**驱动(2026-12-05 真机:放大后拖动滞后、跟不上手指 ——
    // 原 Animatable.snapTo 走协程排队,连续手势事件读到的是上一帧旧值 ⇒ 位移累积丢失、显慢)。
    var scale by remember(items.size) { mutableFloatStateOf(MIN_SCALE) }
    var offsetX by remember(items.size) { mutableFloatStateOf(0f) }
    var offsetY by remember(items.size) { mutableFloatStateOf(0f) }
    // 未缩放左右跟手翻页的横向位移(draw 阶段读取,不触发重组)。
    var swipeOffset by remember(items.size) { mutableFloatStateOf(0f) }
    // 吸附动画进行中时忽略新手势,避免叠加。
    var isAnimating by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val zoomSpring = remember {
        spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessHigh,
            visibilityThreshold = 0.001f,
        )
    }
    val scaleProvider: () -> Float = remember { { scale } }

    fun currentPreviewState(): PreviewState = PreviewState(
        index = pageIndex,
        count = items.size,
        scale = scale,
        offsetX = offsetX,
        offsetY = offsetY,
    )

    fun snapViewTo(newScale: Float, newOffsetX: Float, newOffsetY: Float) {
        scale = newScale
        offsetX = newOffsetX
        offsetY = newOffsetY
    }

    fun animateViewTo(targetScale: Float, targetOffsetX: Float = 0f, targetOffsetY: Float = 0f) {
        scope.launch {
            launch {
                animate(scale, targetScale, animationSpec = zoomSpring) { v, _ -> scale = v }
            }
            launch {
                animate(offsetX, targetOffsetX, animationSpec = zoomSpring) { v, _ -> offsetX = v }
            }
            launch {
                animate(offsetY, targetOffsetY, animationSpec = zoomSpring) { v, _ -> offsetY = v }
            }
        }
    }

    fun switchPage(next: PreviewState) {
        pageIndex = next.index
        snapViewTo(MIN_SCALE, 0f, 0f)
        swipeOffset = 0f
    }

    /** 松手后把三页位移吸附到 [to](翻页则为整页宽),再落定页码;[flipTo] 为 null 即回弹归位。 */
    fun settleSwipe(to: Float, flipTo: Int?) {
        if (isAnimating) return
        isAnimating = true
        scope.launch {
            animate(swipeOffset, to, animationSpec = tween(220, easing = FastOutSlowInEasing)) { v, _ ->
                swipeOffset = v
            }
            if (flipTo != null) {
                switchPage(PreviewState(flipTo, items.size, MIN_SCALE, 0f, 0f))
            } else {
                swipeOffset = 0f
            }
            isAnimating = false
        }
    }

    val safeIndex = pageIndex.coerceIn(0, items.size - 1)
    val current = items[safeIndex]
    val hasPrevious = safeIndex > 0
    val hasNext = safeIndex < items.size - 1
    var renameOpen by remember { mutableStateOf(false) }

    // 语义里带上**当前图片的文件名**:否则"预览显示的到底是哪一张"在测试里无法断言
    // (`ItemThumb` 回退到 `ProceduralThumb` 时只把文件名画进 Canvas,不产生任何 semantics)。
    // 这是本页能被证伪的前提,不是装饰。
    val resources = LocalResources.current
    val imageCd = stringResource(R.string.preview_image_cd, current.fileName)
    val pageLabel = stringResource(R.string.preview_page_label, safeIndex + 1, items.size)
    val closeCd = stringResource(R.string.preview_close_cd)
    val renameCd = stringResource(R.string.preview_rename)
    val prevCd = stringResource(R.string.preview_previous)
    val nextCd = stringResource(R.string.preview_next)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .testTag(TAG_PREVIEW)
            .background(Color.Black),
    ) {
        LocalPreviewRecompositionObserver.current?.let { observe ->
            SideEffect { observe("ImagePreviewContent") }
        }
        // 取图尺寸至少是显示区域的 2 倍，双击放大后才不会发糊；
        // 长边由 MAX_PREVIEW_REQUEST_PX 封顶，ContentScale.Fit 再保证整张图都看得见（不裁边）。
        val requestWidthPx = previewRequestPx(constraints.maxWidth)
        val requestHeightPx = previewRequestPx(constraints.maxHeight)

        // 图片区:三页横排(上一张 / 当前 / 下一张),未缩放时跟手左右滑翻页(2026-12-08)。
        // 位移只走 draw 阶段 graphicsLayer,跟手滑动/缩放期间不触发组合重组。
        val pageWidthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(items.size) {
                    // 未缩放单指左右拖 → 三页跟手平移;松手按位移阈值吸附翻页或回弹。
                    // 已缩放或双指交给下方 detectTransformGestures(平移/缩放),不翻页。
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val startScale = scale
                        var lastX = down.position.x
                        var totalDx = 0f
                        var multiTouch = false
                        while (true) {
                            val event = awaitPointerEvent()
                            if (event.changes.count { it.pressed } > 1) multiTouch = true
                            val primary = event.changes.firstOrNull { it.id == down.id }
                            if (primary == null || !primary.pressed) break
                            val dx = primary.position.x - lastX
                            lastX = primary.position.x
                            if (!multiTouch && startScale <= MIN_SCALE) {
                                totalDx += dx
                                val idx = pageIndex
                                val canGo = (dx < 0f && idx < items.size - 1) || (dx > 0f && idx > 0)
                                // 边界外拖给阻尼,避免整页无限跟手。
                                swipeOffset += if (canGo) dx else dx * 0.3f
                            }
                        }
                        if (!multiTouch && startScale <= MIN_SCALE) {
                            val idx = pageIndex
                            val threshold = pageWidthPx * 0.18f
                            when {
                                totalDx <= -threshold && idx < items.size - 1 -> settleSwipe(-pageWidthPx, idx + 1)
                                totalDx >= threshold && idx > 0 -> settleSwipe(pageWidthPx, idx - 1)
                                else -> settleSwipe(0f, null)
                            }
                        } else {
                            // 双指/缩放路径不翻页:复位位移。
                            swipeOffset = 0f
                        }
                    }
                }
                .pointerInput(items.size) {
                    // 以双指 centroid 为**焦点**缩放 + 跟随 pan（2026-12-05：不再一律从屏幕中心缩放）。
                    detectTransformGestures { centroid, pan, zoom, _ ->
                        val cur = currentPreviewState()
                        val newScale = (cur.scale * zoom).coerceIn(MIN_SCALE, MAX_SCALE)
                        if (newScale <= MIN_SCALE) {
                            snapViewTo(MIN_SCALE, 0f, 0f)
                        } else {
                            val k = if (cur.scale == 0f) 1f else newScale / cur.scale
                            val cx = size.width / 2f
                            val cy = size.height / 2f
                            val ox = (1 - k) * (centroid.x - cx) + k * cur.offsetX + pan.x
                            val oy = (1 - k) * (centroid.y - cy) + k * cur.offsetY + pan.y
                            snapViewTo(newScale, ox, oy)
                        }
                    }
                }
                .pointerInput(items.size) {
                    detectTapGestures(
                        onTap = { chromeVisible = !chromeVisible },
                        onDoubleTap = { tap ->
                            if (scale > MIN_SCALE) {
                                animateViewTo(MIN_SCALE, 0f, 0f)
                            } else {
                                // 以双击点为焦点放大：双击处的内容保持不动，而不是从屏幕中心放大。
                                val s = DOUBLE_TAP_SCALE
                                val cx = size.width / 2f
                                val cy = size.height / 2f
                                animateViewTo(s, (s - 1f) * (cx - tap.x), (s - 1f) * (cy - tap.y))
                            }
                        },
                    )
                },
        ) {
            val pages = buildList {
                // 三页常驻(不随拖动增删):拖动只改 draw 阶段位移,避免 ItemThumb 被重建重解码而闪黑。
                if (safeIndex > 0) add(safeIndex - 1 to -1)
                add(safeIndex to 0)
                if (safeIndex < items.size - 1) add(safeIndex + 1 to 1)
            }
            pages.forEach { (idx, rel) ->
                val item = items[idx]
                key(item.id) {
                ItemThumb(
                    item = item,
                    showIndex = true,
                    captionMaxChars = 28,
                    source = source,
                    requestPx = requestWidthPx,
                    requestHeightPx = requestHeightPx,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .then(
                            if (sharedTransitionScope != null && rel == 0) {
                                Modifier.pixFoldSharedElement(sharedTransitionScope, "preview-${item.id}")
                            } else {
                                Modifier
                            },
                        )
                        .then(
                            when (rel) {
                                -1 -> Modifier.testTag(TAG_PREVIEW_IMAGE_PREV)
                                1 -> Modifier.testTag(TAG_PREVIEW_IMAGE_NEXT)
                                else -> Modifier
                                    .testTag(TAG_PREVIEW_IMAGE)
                                    .semantics {
                                        stateDescription = resources.getString(R.string.preview_zoom_cd, zoomAmount(scale))
                                        contentDescription = imageCd
                                    }
                            },
                        )
                        .graphicsLayer {
                            translationX = rel * pageWidthPx + swipeOffset + if (rel == 0) offsetX else 0f
                            translationY = if (rel == 0) offsetY else 0f
                            val s = if (rel == 0) scale else 1f
                            scaleX = s
                            scaleY = s
                        },
                )
                }
            }
        }

        // 顶部:干净的半透明文件名胶囊 + M3E 形变 tonal 关闭按钮 + 改名反馈（单击图片可沉浸收起）
        AnimatedVisibility(
            visible = chromeVisible,
            enter = fadeIn(animationSpec = tween(120, easing = FastOutSlowInEasing)) +
                slideInVertically(animationSpec = tween(150, easing = FastOutSlowInEasing)) { -it },
            exit = fadeOut(animationSpec = tween(90, easing = FastOutLinearInEasing)) +
                slideOutVertically(animationSpec = tween(90, easing = FastOutLinearInEasing)) { -it },
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(pixFoldSafeDrawingInsets()),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.86f),
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        border = pixFoldSurfaceBorder(),
                        modifier = Modifier.weight(1f, fill = false),
                    ) {
                        Text(
                            text = current.fileName,
                            style = MaterialTheme.typography.titleSmallEmphasized,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        )
                    }
                    FilledTonalIconButton(
                        onClick = onClose,
                        shapes = IconButtonDefaults.shapes(),
                        modifier = Modifier
                            .padding(start = 8.dp)
                            .size(48.dp)
                            .testTag(TAG_PREVIEW_CLOSE)
                            .semantics { contentDescription = closeCd },
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_close),
                            contentDescription = null,
                        )
                    }
                }

                // 改名反馈(仅有覆盖时出现):让"改完了没"这件事在界面上可见。
                // 不加提示的话,保存后画面毫无变化 —— 用户无从确认,UI 层也无从断言。
                if (rename != null && rename.isRenamed(current)) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.94f),
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.preview_renamed, rename.finalNameOf(current)),
                            style = MaterialTheme.typography.labelMediumEmphasized,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                                .testTag(TAG_PREVIEW_RENAMED),
                        )
                    }
                }
            }
        }

        // 底部:缩放提示 / 复位胶囊 + M3E HorizontalFloatingToolbar（上一页 / 页码胶囊 / 重命名 / 下一页）
        AnimatedVisibility(
            visible = chromeVisible,
            enter = fadeIn(animationSpec = tween(120, easing = FastOutSlowInEasing)) +
                slideInVertically(animationSpec = tween(150, easing = FastOutSlowInEasing)) { it },
            exit = fadeOut(animationSpec = tween(90, easing = FastOutLinearInEasing)) +
                slideOutVertically(animationSpec = tween(90, easing = FastOutLinearInEasing)) { it },
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(pixFoldSafeDrawingInsets())
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    PreviewZoomResetPill(
                        scaleProvider = scaleProvider,
                        onReset = { animateViewTo(MIN_SCALE, 0f, 0f) },
                    )
                }
                HorizontalFloatingToolbar(
                    expanded = true,
                    colors = FloatingToolbarDefaults.vibrantFloatingToolbarColors(),
                    modifier = Modifier.testTag(TAG_PREVIEW_TOOLBAR),
                ) {
                    IconButton(
                        onClick = { switchPage(currentPreviewState().previous()) },
                        shapes = IconButtonDefaults.shapes(),
                        enabled = hasPrevious,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag(TAG_PREVIEW_PREV)
                            .semantics { contentDescription = prevCd },
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_chevron_left),
                            contentDescription = null,
                        )
                    }
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.12f),
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier
                            .padding(horizontal = 4.dp)
                            .height(48.dp)
                            .testTag(TAG_PREVIEW_PAGE_PILL),
                    ) {
                        Box(
                            modifier = Modifier.fillMaxHeight(),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = pageLabel,
                                style = MaterialTheme.typography.labelLargeEmphasized,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier
                                    .padding(horizontal = 12.dp)
                                    .semantics(mergeDescendants = true) {}
                                    .testTag(TAG_PREVIEW_PAGE_LABEL),
                            )
                        }
                    }
                    // 改名入口(用户 2026-09-25 裁决):只在传了 `rename` 时出现。
                    // 这一层刻意不自己判断"能不能改名" —— 由调用方传入与否表达,
                    // 否则本页会有第二种"是否可改名"的真相。
                    if (rename != null) {
                        IconButton(
                            onClick = { renameOpen = true },
                            shapes = IconButtonDefaults.shapes(),
                            modifier = Modifier
                                .size(48.dp)
                                .testTag(TAG_PREVIEW_RENAME)
                                .semantics { contentDescription = renameCd },
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_edit_note),
                                contentDescription = null,
                            )
                        }
                    }
                    IconButton(
                        onClick = { switchPage(currentPreviewState().next()) },
                        shapes = IconButtonDefaults.shapes(),
                        enabled = hasNext,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag(TAG_PREVIEW_NEXT)
                            .semantics { contentDescription = nextCd },
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_chevron_right),
                            contentDescription = null,
                        )
                    }
                }
            }
        }

        // 改名对话框:放在 `Box` 内是为了让它盖在本页之上(而不是另开一层)。
        // `key = current.id` 把输入框记忆绑定到"正在改哪一张"。
        if (renameOpen && rename != null) {
            PreviewRenameDialog(
                initialName = rename.finalNameOf(current),
                key = current.id,
                onConfirm = { name ->
                    // 领域层约定:**空串即撤销覆盖**(恢复建议名)。
                    // 这里不做 trim/兜底 —— 那是领域层 `setOverride` 的职责,
                    // 在 UI 再解释一遍就会出现两处不一致的清洗规则。
                    rename.onRename(current, name)
                    renameOpen = false
                },
                onDismiss = { renameOpen = false },
            )
        }
    }
}

/**
 * 隔离的手势提示胶囊：仅在缩放 `<= 1.05×` 时显示，读取 [scaleProvider] 仅限本叶子作用域，
 * 不触发外层 [ImagePreview] / `ImagePreviewContent` 重组。
 */
/**
 * 隔离的缩放复位胶囊：仅在缩放 `> 1.05×` 时出现，显示当前倍率（如 `2.0×`）并满足 `>= 48dp` 触控区，
 * 点击后平滑复位回 `1×` 与居中偏移，不触发外层 [ImagePreview] / `ImagePreviewContent` 重组。
 */
@Composable
private fun PreviewZoomResetPill(
    scaleProvider: () -> Float,
    onReset: () -> Unit,
) {
    val scale = scaleProvider()
    val visible = scale > ZOOM_PILL_THRESHOLD
    val lastZoomLabel = remember { arrayOf("2.0×") }
    if (visible) {
        lastZoomLabel[0] = String.format(java.util.Locale.ROOT, "%.1f×", scale)
    }
    val resetCd = stringResource(R.string.preview_zoom_reset_cd)
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(animationSpec = tween(120, easing = FastOutSlowInEasing)) +
            scaleIn(initialScale = 0.88f, animationSpec = tween(120, easing = FastOutSlowInEasing)),
        exit = fadeOut(animationSpec = tween(90, easing = FastOutLinearInEasing)) +
            scaleOut(targetScale = 0.88f, animationSpec = tween(90, easing = FastOutLinearInEasing)),
    ) {
        Surface(
            onClick = onReset,
            shape = CircleShape,
            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.92f),
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            border = pixFoldSurfaceBorder(),
            modifier = Modifier
                .defaultMinSize(minWidth = 64.dp, minHeight = 48.dp)
                .testTag(TAG_PREVIEW_ZOOM_RESET)
                .semantics { contentDescription = resetCd },
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_restart_alt),
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = lastZoomLabel[0],
                    style = MaterialTheme.typography.labelLargeEmphasized,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}
