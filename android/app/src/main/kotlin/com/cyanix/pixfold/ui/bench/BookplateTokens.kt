package com.cyanix.pixfold.ui.bench

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.cyanix.pixfold.R
import com.cyanix.pixfold.domain.model.SourceItem
import com.cyanix.pixfold.ui.components.ItemThumb
import com.cyanix.pixfold.ui.theme.pixFoldSurfaceBorder

/**
 * 藏书票长名称「首尾省略」：保留头部语义与尾部卷号，中间使用单字符省略号 `…`。
 */
fun truncateMiddle(text: String, maxChars: Int): String {
    if (text.length <= maxChars || maxChars <= 1) return text
    val remaining = maxChars - 1
    val head = (remaining + 1) / 2
    val tail = remaining - head
    return buildString {
        append(text.take(head))
        append('…')
        if (tail > 0) append(text.takeLast(tail))
    }
}

/**
 * 按视觉宽度估算的长名称「首尾省略」：区分 ASCII/全角字符宽度，避免 3 列窄卡出现双省略。
 */
fun truncateMiddleVisual(text: String, maxVisualUnits: Int): String {
    if (text.isEmpty() || maxVisualUnits <= 0) return text
    if (visualWidthOf(text) <= maxVisualUnits) return text
    val ellipsisUnits = 9
    val budget = maxVisualUnits - ellipsisUnits
    if (budget <= 0) return "…"
    val headBudget = (budget * 55) / 100
    val tailBudget = budget - headBudget

    val head = StringBuilder()
    var usedHead = 0
    for (ch in text) {
        val w = charVisualUnit(ch)
        if (head.isNotEmpty() && usedHead + w > headBudget) break
        if (usedHead + w > headBudget && head.isEmpty()) break
        head.append(ch)
        usedHead += w
    }

    val tailChars = StringBuilder()
    var usedTail = 0
    for (i in text.length - 1 downTo head.length) {
        val ch = text[i]
        val w = charVisualUnit(ch)
        if (usedTail + w > tailBudget) break
        tailChars.append(ch)
        usedTail += w
    }
    return buildString {
        append(head)
        append('…')
        append(tailChars.reverse())
    }
}

private fun visualWidthOf(text: String): Int = text.sumOf { charVisualUnit(it) }

private fun charVisualUnit(ch: Char): Int = when {
    ch in '\u0020'..'\u007E' || ch == '·' -> 6
    ch == '…' -> 9
    else -> 12
}

/**
 * 真实测量驱动的 2 行「首尾省略」文本：在可用宽度下未溢出时显示原文；
 * 溢出时按 55% 头 + `…` + 45% 尾二分查找最大可完整显示预算，并用 `Clip` 收口，杜绝双省略。
 */
@Composable
fun TwoLineMiddleEllipsisText(
    text: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    minLines: Int = 2,
    maxLines: Int = 2,
) {
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(modifier = modifier) {
        val maxWidthPx = constraints.maxWidth
        val display = if (maxWidthPx <= 0 || text.isEmpty()) {
            text
        } else {
            val fullMeasure = measurer.measure(
                text = text,
                style = style,
                maxLines = maxLines,
                constraints = constraints.copy(minWidth = 0, minHeight = 0),
            )
            if (!fullMeasure.hasVisualOverflow) {
                text
            } else {
                var lo = 2
                var hi = text.length - 1
                var best = "…"
                while (lo <= hi) {
                    val mid = (lo + hi) ushr 1
                    val candidate = fitMiddleBudget(text, mid)
                    val measured = measurer.measure(
                        text = candidate,
                        style = style,
                        maxLines = maxLines,
                        constraints = constraints.copy(minWidth = 0, minHeight = 0),
                    )
                    if (!measured.hasVisualOverflow) {
                        best = candidate
                        lo = mid + 1
                    } else {
                        hi = mid - 1
                    }
                }
                best
            }
        }
        Text(
            text = display,
            style = style,
            color = color,
            minLines = minLines,
            maxLines = maxLines,
            overflow = TextOverflow.Clip,
        )
    }
}

private fun fitMiddleBudget(text: String, maxChars: Int): String {
    if (text.length <= maxChars || maxChars <= 1) return text
    val budget = maxChars - 1
    val head = ((budget * 55) + 50) / 100
    val tail = (budget - head).coerceAtLeast(0)
    return buildString {
        append(text.take(head.coerceAtLeast(1)))
        append('…')
        if (tail > 0) append(text.takeLast(tail))
    }
}

/**
 * 统一开启等宽数字（tabular numerals），确保张数、卷号、页码在列间垂直对齐。
 */
fun TextStyle.withTnum(): TextStyle = copy(fontFeatureSettings = "tnum")

private data class BookplatePalette(
    val paper: Color,
    val spine: Color,
    val ink: Color,
    val accent: Color,
)

private fun paletteIndexFor(title: String, size: Int): Int {
    val hash = title.hashCode()
    return ((hash % size) + size) % size
}

@Composable
private fun rememberSemanticBookplatePalette(title: String): BookplatePalette {
    val scheme = MaterialTheme.colorScheme
    val palettes = listOf(
        BookplatePalette(
            paper = scheme.primaryContainer,
            spine = lerp(scheme.primaryContainer, scheme.onPrimaryContainer, 0.16f),
            ink = scheme.onPrimaryContainer,
            accent = scheme.primary,
        ),
        BookplatePalette(
            paper = scheme.secondaryContainer,
            spine = lerp(scheme.secondaryContainer, scheme.onSecondaryContainer, 0.16f),
            ink = scheme.onSecondaryContainer,
            accent = scheme.secondary,
        ),
        BookplatePalette(
            paper = scheme.tertiaryContainer,
            spine = lerp(scheme.tertiaryContainer, scheme.onTertiaryContainer, 0.16f),
            ink = scheme.onTertiaryContainer,
            accent = scheme.tertiary,
        ),
        BookplatePalette(
            paper = lerp(scheme.surfaceContainerHigh, scheme.primaryContainer, 0.35f),
            spine = lerp(scheme.surfaceContainerHighest, scheme.primary, 0.20f),
            ink = scheme.onSurface,
            accent = scheme.primary,
        ),
        BookplatePalette(
            paper = lerp(scheme.surfaceContainerHigh, scheme.secondaryContainer, 0.45f),
            spine = lerp(scheme.surfaceContainerHighest, scheme.secondary, 0.20f),
            ink = scheme.onSurface,
            accent = scheme.secondary,
        ),
        BookplatePalette(
            paper = lerp(scheme.surfaceContainerHigh, scheme.tertiaryContainer, 0.40f),
            spine = lerp(scheme.surfaceContainerHighest, scheme.tertiary, 0.20f),
            ink = scheme.onSurface,
            accent = scheme.tertiary,
        ),
    )
    return palettes[paletteIndexFor(title, palettes.size)]
}

/**
 * 藏书票风格 2:3 封面组件。
 *
 * - 优先使用 [ItemThumb] 显示 [coverItem]（关闭文件序号文字）；无图片时绘制语义色纸面藏书票封面。
 * - 按 [coverWidth] 严格执行 S0 的 4 档宽度分级避免角标重叠：
 *   1. `< 56.dp`：极小缩略图，不画角标字；
 *   2. `< 90.dp`：仅显示角标其一（优先 `sourceBadge`，否则 `volumeMark`），不叠双标；
 *   3. `< 130.dp`：左上来源微标（`sourceBadge`）+ 右下卷号（`volumeMark`）对角分离；
 *   4. `>= 130.dp`：完整展示封面标题与对角角标。
 */
@Composable
fun BookplateCover(
    title: String,
    coverWidth: Dp,
    modifier: Modifier = Modifier,
    coverItem: SourceItem? = null,
    sourceBadge: String? = null,
    volumeMark: String? = null,
    cornerOverlay: (@Composable BoxScope.() -> Unit)? = null,
) {
    val isMini = coverWidth < 56.dp
    val isCompact = coverWidth < 90.dp
    val isShelfMedium = coverWidth < 130.dp

    val shape = MaterialTheme.shapes.small
    val border = pixFoldSurfaceBorder()
    val palette = rememberSemanticBookplatePalette(title)

    val hasSourceBadge = !sourceBadge.isNullOrBlank()
    val hasVolumeMark = !volumeMark.isNullOrBlank()

    // 角标可见性 strictly 遵循 4 档宽度分级：
    // - isMini: 不画任何角标字
    // - isCompact: 仅画其一，绝不叠双标
    // - isShelfMedium / large: 左上来源微标 + 右下卷号对角分离
    val showSourceBadgeChip = !isMini && hasSourceBadge
    val showVolumeMarkChip = when {
        coverItem == null -> false // 程序化纸面封面已在版心内呈现卷号，避免重复叠标
        isMini -> false
        isCompact -> !hasSourceBadge && hasVolumeMark
        else -> hasVolumeMark
    }
    val thumbRequestPx = when {
        isMini -> 128
        isCompact -> 256
        else -> 512
    }

    Box(
        modifier = modifier
            .width(coverWidth)
            .aspectRatio(2f / 3f)
            .clip(shape)
            .then(if (border != null) Modifier.border(border, shape) else Modifier),
    ) {
        // 纸面藏书票底稿：coverItem 为空时作为正式封面；非空时作为加载中/失败的静默托底（不叠字）。
        BookplatePaperCanvas(
            palette = palette,
            drawInnerFrame = !isMini,
            modifier = Modifier.fillMaxSize(),
        )

        if (coverItem != null) {
            ItemThumb(
                item = coverItem,
                showIndex = false,
                requestPx = thumbRequestPx,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            ProceduralCoverTypography(
                title = title,
                volumeMark = volumeMark,
                palette = palette,
                isMini = isMini,
                isCompact = isCompact,
                isShelfMedium = isShelfMedium,
                reserveTopForBadge = showSourceBadgeChip,
            )
        }

        if (showSourceBadgeChip) {
            CoverCornerChip(
                text = sourceBadge.orEmpty(),
                horizontalPadding = if (isCompact || isShelfMedium) 4.dp else 5.dp,
                verticalPadding = if (isCompact || isShelfMedium) 1.dp else 2.dp,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(if (isCompact) 4.dp else if (isShelfMedium) 6.dp else 8.dp),
            )
        }

        if (showVolumeMarkChip) {
            CoverCornerChip(
                text = volumeMark.orEmpty(),
                horizontalPadding = if (isCompact || isShelfMedium) 4.dp else 6.dp,
                verticalPadding = if (isCompact || isShelfMedium) 1.dp else 2.dp,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(if (isCompact) 4.dp else if (isShelfMedium) 6.dp else 8.dp),
            )
        }

        if (cornerOverlay != null) {
            cornerOverlay()
        }
    }
}

@Composable
private fun BookplatePaperCanvas(
    palette: BookplatePalette,
    drawInnerFrame: Boolean,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        drawRect(color = palette.paper, size = size)

        // 左侧装订书脊色带
        val spineW = (w * 0.11f).coerceAtLeast(3f)
        drawRect(color = palette.spine, size = Size(spineW, h))
        drawLine(
            color = palette.ink.copy(alpha = 0.2f),
            start = Offset(spineW, 0f),
            end = Offset(spineW, h),
            strokeWidth = 1f,
        )

        // 极淡斜向纸面纹理
        val grainColor = palette.ink.copy(alpha = 0.05f)
        val step = (w * 0.22f).coerceAtLeast(10f)
        var x = -h
        while (x < w + h) {
            drawLine(
                color = grainColor,
                start = Offset(x, 0f),
                end = Offset(x + h * 0.45f, h),
                strokeWidth = 1f,
            )
            x += step
        }

        // 右侧底部淡色版面层次
        drawRect(
            color = palette.accent.copy(alpha = 0.12f),
            topLeft = Offset(spineW + w * 0.10f, h * 0.62f),
            size = Size(w - spineW - w * 0.20f, h * 0.26f),
        )

        // 藏书票内版心细线
        if (drawInnerFrame) {
            val inset = (w * 0.09f).coerceAtLeast(4f)
            drawRect(
                color = palette.ink.copy(alpha = 0.24f),
                topLeft = Offset(spineW + inset, inset),
                size = Size(w - spineW - inset * 2f, h - inset * 2f),
                style = Stroke(width = 1f),
            )
        }
    }
}

@Composable
private fun ProceduralCoverTypography(
    title: String,
    volumeMark: String?,
    palette: BookplatePalette,
    isMini: Boolean,
    isCompact: Boolean,
    isShelfMedium: Boolean,
    reserveTopForBadge: Boolean,
) {
    val cleanTitle = title.trim()
    val cleanVol = volumeMark?.trim().orEmpty()

    when {
        isMini -> {
            // 极小缩略图（< 56dp）：不画角标字，仅保留纸面与书脊层次。
        }

        isCompact -> {
            // 紧凑档（56..89dp）：仅保留单元素（若顶部已显示来源微标，不再叠第二枚文字）。
            if (!reserveTopForBadge && cleanVol.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(start = 10.dp, end = 4.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = cleanVol,
                        style = MaterialTheme.typography.titleMediumEmphasized.withTnum(),
                        color = palette.ink,
                        maxLines = 1,
                    )
                }
            }
        }

        isShelfMedium -> {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(
                        start = 14.dp,
                        end = 8.dp,
                        top = if (reserveTopForBadge) 34.dp else 8.dp,
                        bottom = 6.dp,
                    ),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                if (cleanTitle.isNotEmpty()) {
                    Text(
                        text = truncateMiddle(cleanTitle, maxChars = 6),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                        color = palette.ink.copy(alpha = 0.88f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                } else {
                    Spacer(Modifier.size(0.dp))
                }
                if (cleanVol.isNotEmpty()) {
                    Text(
                        text = cleanVol,
                        style = MaterialTheme.typography.titleMediumEmphasized.withTnum(),
                        color = palette.ink,
                        modifier = Modifier.align(Alignment.End),
                        maxLines = 1,
                    )
                }
            }
        }

        else -> {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(
                        start = 22.dp,
                        end = 12.dp,
                        top = if (reserveTopForBadge) 38.dp else 12.dp,
                        bottom = 10.dp,
                    ),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                if (cleanTitle.isNotEmpty()) {
                    Text(
                        text = truncateMiddle(cleanTitle, maxChars = 10),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                        color = palette.ink.copy(alpha = 0.88f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                } else {
                    Spacer(Modifier.size(0.dp))
                }
                if (cleanVol.isNotEmpty()) {
                    Text(
                        text = cleanVol,
                        style = MaterialTheme.typography.headlineSmallEmphasized.withTnum(),
                        color = palette.ink,
                        modifier = Modifier.align(Alignment.End),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun CoverCornerChip(
    text: String,
    horizontalPadding: Dp,
    verticalPadding: Dp,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.extraSmall,
        color = MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.86f),
        contentColor = MaterialTheme.colorScheme.inverseOnSurface,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.withTnum(),
            modifier = Modifier.padding(horizontal = horizontalPadding, vertical = verticalPadding),
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * 藏书票单层安静面板：常规浅/深色靠 `surfaceContainerLow` 区分且无边框，
 * 纯黑模式下自动由 [pixFoldSurfaceBorder] 补 `1.dp` `outlineVariant` 描边。
 */
@Composable
fun QuietSection(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = pixFoldSurfaceBorder(),
    ) {
        Column(
            modifier = Modifier.padding(contentPadding),
            content = content,
        )
    }
}

/**
 * 纸面细分隔线：以极轻水平线代替卡片外框堆叠。
 */
@Composable
fun HairlineDivider(modifier: Modifier = Modifier) {
    HorizontalDivider(
        modifier = modifier,
        thickness = 0.5.dp,
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
    )
}

/**
 * 藏书票等宽分段切换条：每段触控高度 ≥ 48dp，使用 `MaterialTheme.shapes`，纯黑模式自动补边框。
 */
@Composable
fun BookplateSegmentedSwitch(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    optionTags: List<String> = emptyList(),
    selectedContainerColor: Color = MaterialTheme.colorScheme.primaryContainer,
    selectedContentColor: Color = MaterialTheme.colorScheme.onPrimaryContainer,
) {
    if (options.isEmpty()) return
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = pixFoldSurfaceBorder(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .selectableGroup()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            options.forEachIndexed { index, label ->
                val isSelected = index == selectedIndex
                val tag = optionTags.getOrNull(index)?.takeIf { it.isNotBlank() }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(MaterialTheme.shapes.small)
                        .background(
                            if (isSelected) {
                                selectedContainerColor
                            } else {
                                Color.Transparent
                            },
                        )
                        .selectable(
                            selected = isSelected,
                            role = Role.Tab,
                            onClick = { onSelect(index) },
                        )
                        .then(if (tag != null) Modifier.testTag(tag) else Modifier)
                        .padding(horizontal = 6.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = label,
                        style = (
                            if (isSelected) {
                                MaterialTheme.typography.labelLargeEmphasized
                            } else {
                                MaterialTheme.typography.labelLarge
                            }
                            ).withTnum(),
                        color = if (isSelected) {
                            selectedContentColor
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

/**
 * 藏书票紧凑顶栏：无返回按钮时使用 `headlineMediumEmphasized`（首页），
 * 有返回按钮时使用 `titleLargeEmphasized`（二级页）并保证 ≥ 48dp 返回触控目标。
 */
@Composable
fun BookplateTopBar(
    title: String,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .padding(
                    start = if (onBack != null) 4.dp else 16.dp,
                    end = 4.dp,
                    top = 4.dp,
                    bottom = 4.dp,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (onBack != null) {
                IconButton(onClick = onBack) {
                    Icon(
                        painter = painterResource(R.drawable.ic_arrow_back),
                        contentDescription = stringResource(R.string.common_back),
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(Modifier.width(4.dp))
            }
            Text(
                text = title,
                style = if (onBack != null) {
                    MaterialTheme.typography.titleLargeEmphasized
                } else {
                    MaterialTheme.typography.headlineMediumEmphasized
                },
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            actions()
        }
    }
}
