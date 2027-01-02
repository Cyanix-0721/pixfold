package com.cyanix.pixfold.ui.redesign.s0

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cyanix.pixfold.R
import com.cyanix.pixfold.ui.theme.pixFoldSurfaceBorder
import kotlin.math.abs

/**
 * 藏书票静态稿长名称「首尾省略」：保留头部语义与尾部卷号，中间使用单字符省略号 `…`。
 */
internal fun s0TruncateMiddle(text: String, maxChars: Int = 18): String {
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
 * 统一开启等宽数字（tabular numerals），确保张数、卷号、页码与匹配比在列间垂直对齐。
 */
internal fun TextStyle.withTnum(): TextStyle = copy(fontFeatureSettings = "tnum")

internal data class S0CoverArt(
    val paletteIndex: Int,
    val spineLabel: String,
    val volumeMark: String,
    val sourceBadge: String? = null,
)

private data class BookplatePalette(
    val paper: Color,
    val spine: Color,
    val ink: Color,
    val accent: Color,
)

/**
 * 低饱和印刷纸墨色板（藏青、赭褐、黛绿、绛紫、暖赭、炭灰），
 * 让封面像真实的漫画/同人志书衣一样成为画面的主色块，而不喧宾夺主。
 */
private val BOOKPLATE_PALETTES = listOf(
    BookplatePalette(
        paper = Color(0xFF25344F),
        spine = Color(0xFF1A253A),
        ink = Color(0xFFF3EFE6),
        accent = Color(0xFF9EB4D8),
    ),
    BookplatePalette(
        paper = Color(0xFF6B3A2E),
        spine = Color(0xFF4F281F),
        ink = Color(0xFFF7F0E8),
        accent = Color(0xFFDDA895),
    ),
    BookplatePalette(
        paper = Color(0xFF2B463C),
        spine = Color(0xFF1D322A),
        ink = Color(0xFFF0F2EC),
        accent = Color(0xFF9BC2B2),
    ),
    BookplatePalette(
        paper = Color(0xFF46324B),
        spine = Color(0xFF332338),
        ink = Color(0xFFF4EEF5),
        accent = Color(0xFFC5A8CE),
    ),
    BookplatePalette(
        paper = Color(0xFF785A2F),
        spine = Color(0xFF5A4220),
        ink = Color(0xFFFAF3E6),
        accent = Color(0xFFE3C89A),
    ),
    BookplatePalette(
        paper = Color(0xFF333C45),
        spine = Color(0xFF232A31),
        ink = Color(0xFFEEF1F4),
        accent = Color(0xFFA9B7C5),
    ),
)

/**
 * 藏书票风格 2:3 封面组件：仅用印刷纸墨色带、细框版心、书脊折痕与等宽卷标绘制，
 * 避免测试色格的廉价感。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun S0BookplateCover(
    art: S0CoverArt,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    cornerBadge: String? = null,
) {
    val palette = BOOKPLATE_PALETTES[abs(art.paletteIndex) % BOOKPLATE_PALETTES.size]
    val shape = MaterialTheme.shapes.small
    val selectionBorder = if (selected) {
        BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
    } else {
        null
    }

    BoxWithConstraints(
        modifier = modifier
            .aspectRatio(2f / 3f)
            .clip(shape)
            .then(
                if (selectionBorder != null) {
                    Modifier.border(selectionBorder, shape)
                } else {
                    Modifier
                },
            ),
    ) {
        val isMini = maxWidth < 56.dp
        val isCompact = maxWidth < 90.dp
        val isShelfMedium = maxWidth < 130.dp

        Canvas(modifier = Modifier.fillMaxSize()) {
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

            // 右侧底部淡色斜切版面层次（呼应画集/书衣印刷感）
            drawRect(
                color = palette.accent.copy(alpha = 0.14f),
                topLeft = Offset(spineW + w * 0.10f, h * 0.62f),
                size = Size(w - spineW - w * 0.20f, h * 0.26f),
            )

            // 藏书票内版心细线
            if (!isMini) {
                val inset = (w * 0.09f).coerceAtLeast(4f)
                drawRect(
                    color = palette.ink.copy(alpha = 0.26f),
                    topLeft = Offset(spineW + inset, inset),
                    size = Size(w - spineW - inset * 2f, h - inset * 2f),
                    style = Stroke(width = 1f),
                )
            }
        }

        // 封面文字主体：
        // - 迷你封面（<56dp）：居中显示卷号/页号
        // - 紧凑网格（56..90dp）：居中于版心，彻底避开左上角标/右上对勾/左下微标
        // - 3 列书架中等封面（90..130dp）：紧凑书衣标题 + 右下卷号，避免挤压
        // - 大封面（>=130dp）：书衣标题靠上（留出右上角对勾位），卷号靠右下（彻底避开左下来源微标）
        if (isMini) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 5.dp, end = 3.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = art.volumeMark,
                    style = MaterialTheme.typography.labelSmall.withTnum(),
                    color = palette.ink,
                    maxLines = 1,
                )
            }
        } else if (isCompact) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 10.dp, end = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = art.volumeMark,
                    style = MaterialTheme.typography.titleMediumEmphasized.withTnum(),
                    color = palette.ink,
                    maxLines = 1,
                )
            }
        } else if (isShelfMedium) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 6.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                if (art.spineLabel.isNotBlank()) {
                    Text(
                        text = s0TruncateMiddle(art.spineLabel, maxChars = 6),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                        color = palette.ink.copy(alpha = 0.88f),
                        modifier = Modifier.padding(end = if (selected) 22.dp else 0.dp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                } else {
                    Spacer(Modifier.size(0.dp))
                }
                Text(
                    text = art.volumeMark,
                    style = MaterialTheme.typography.titleMediumEmphasized.withTnum(),
                    color = palette.ink,
                    modifier = Modifier.align(Alignment.End),
                    maxLines = 1,
                )
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 22.dp, end = 12.dp, top = 12.dp, bottom = 10.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                if (art.spineLabel.isNotBlank()) {
                    Text(
                        text = s0TruncateMiddle(art.spineLabel, maxChars = 10),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                        color = palette.ink.copy(alpha = 0.88f),
                        modifier = Modifier.padding(end = if (selected) 26.dp else 0.dp),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                } else {
                    Spacer(Modifier.size(0.dp))
                }
                Text(
                    text = art.volumeMark,
                    style = MaterialTheme.typography.headlineSmallEmphasized.withTnum(),
                    color = palette.ink,
                    modifier = Modifier.align(Alignment.End),
                    maxLines = 1,
                )
            }
        }

        // 左上角变更角标（仅限「新增」「替换」两种）
        if (!cornerBadge.isNullOrBlank()) {
            val isAdded = cornerBadge == "新增"
            Surface(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(if (isCompact) 4.dp else 8.dp),
                shape = MaterialTheme.shapes.extraSmall,
                color = if (isAdded) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.tertiaryContainer
                },
                contentColor = if (isAdded) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onTertiaryContainer
                },
            ) {
                Text(
                    text = cornerBadge,
                    style = MaterialTheme.typography.labelSmallEmphasized,
                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                    maxLines = 1,
                )
            }
        }

        // 右上角多选对勾圆标
        if (selected) {
            Surface(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(if (isCompact) 4.dp else if (isShelfMedium) 6.dp else 8.dp)
                    .size(if (isShelfMedium) 20.dp else 24.dp),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        painter = painterResource(R.drawable.ic_check),
                        contentDescription = null,
                        modifier = Modifier.size(if (isShelfMedium) 13.dp else 15.dp),
                    )
                }
            }
        }

        // 左下角来源微标（CBZ / ZIP / 文件夹），保持克制低对比
        if (!isMini && !art.sourceBadge.isNullOrBlank()) {
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(if (isCompact) 4.dp else if (isShelfMedium) 6.dp else 8.dp),
                shape = MaterialTheme.shapes.extraSmall,
                color = Color.Black.copy(alpha = 0.56f),
                contentColor = Color.White.copy(alpha = 0.94f),
            ) {
                Text(
                    text = art.sourceBadge,
                    style = MaterialTheme.typography.labelSmall.withTnum(),
                    modifier = Modifier.padding(
                        horizontal = if (isShelfMedium) 4.dp else 5.dp,
                        vertical = if (isShelfMedium) 1.dp else 2.dp,
                    ),
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * 藏书票单层安静面板：常规浅/深色靠 `surfaceContainerLow` 区分且无边框，
 * 纯黑模式下自动由 [pixFoldSurfaceBorder] 补 `1.dp` `outlineVariant` 描边。
 */
@Composable
internal fun S0QuietSection(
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
internal fun S0HairlineDivider(modifier: Modifier = Modifier) {
    HorizontalDivider(
        modifier = modifier,
        thickness = 0.5.dp,
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
    )
}

/**
 * 藏书票等宽分段切换条：每段 ≥ 48dp 触控高度，纯黑模式自动补边框。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun <T> S0SegmentedSwitch(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    tagPrefix: String = "s0-seg",
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = pixFoldSurfaceBorder(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            options.forEachIndexed { index, (value, label) ->
                val isSelected = value == selected
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(MaterialTheme.shapes.small)
                        .background(
                            if (isSelected) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                Color.Transparent
                            },
                        )
                        .selectable(
                            selected = isSelected,
                            role = Role.Tab,
                            onClick = { onSelect(value) },
                        )
                        .testTag("$tagPrefix-$index")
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
                            MaterialTheme.colorScheme.onPrimaryContainer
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

internal data class S0TriageNode(
    val id: String,
    val title: String,
    val detail: String,
    val assumption: String,
    val indentLevel: Int,
    val expanded: Boolean? = null,
    val isPendingReview: Boolean = false,
)

internal data class S0ShelfCard(
    val id: String,
    val title: String,
    val meta: String,
    val status: String,
    val cover: S0CoverArt,
    val selected: Boolean = false,
)

internal data class S0WorkbenchPage(
    val numberLabel: String,
    val paletteIndex: Int,
    val badge: String? = null,
    val selected: Boolean = false,
)

internal data class S0ReplacePair(
    val pageLabel: String,
    val newMark: String,
    val oldName: String,
    val oldSize: String,
    val newName: String,
    val newSize: String,
    val oldPaletteIndex: Int,
    val newPaletteIndex: Int,
    val needsReview: Boolean = false,
    val note: String? = null,
)

internal data class S0RecentWorkspace(
    val name: String,
    val detail: String,
    val needsReauth: Boolean = false,
)

/**
 * 复用 2026-12-15 规格里的真实场景样本（零 emoji）。
 */
internal object S0MockFixtures {
    const val WORKSPACE_NAME = "test"
    const val ACTIVE_SERIES_TITLE = "[青水庵] 子産み島"
    const val ACTIVE_BOOK_TITLE = "ようこそシャイニーソープ283"

    val recentWorkspaces = listOf(
        S0RecentWorkspace(
            name = "test",
            detail = "已授权 · 上次 12-16",
        ),
        S0RecentWorkspace(
            name = "Downloads/comics",
            detail = "已授权 · 上次 12-12",
        ),
        S0RecentWorkspace(
            name = "SDCard/doujin",
            detail = "需重新授权",
            needsReauth = true,
        ),
    )

    val triageNodes = listOf(
        S0TriageNode(
            id = "author-1",
            title = "[作者] みくろぺえじ",
            detail = "3 个子目录 · 45 张",
            assumption = "作者目录",
            indentLevel = 0,
            expanded = true,
        ),
        S0TriageNode(
            id = "author-1-c1",
            title = "系列 · C106のおまけ",
            detail = "1 卷 · 12 张",
            assumption = "像系列",
            indentLevel = 1,
        ),
        S0TriageNode(
            id = "author-1-c2",
            title = "系列 · 性悪ギャル総集編",
            detail = "2 卷 · 21 张",
            assumption = "像系列",
            indentLevel = 1,
        ),
        S0TriageNode(
            id = "author-1-c3",
            title = "散图 · 未分组插画",
            detail = "12 张",
            assumption = "像散图",
            indentLevel = 1,
        ),
        S0TriageNode(
            id = "author-2",
            title = "[一億万軒茶屋] 作品合集",
            detail = "2 个子目录 · 68 张",
            assumption = "待定",
            indentLevel = 0,
            expanded = false,
            isPendingReview = true,
        ),
        S0TriageNode(
            id = "loose-1",
            title = "散图 · download-2024-10",
            detail = "31 张 · 原地改名",
            assumption = "像散图",
            indentLevel = 0,
        ),
    )

    val shelfSeriesCards = listOf(
        S0ShelfCard(
            id = "v1",
            title = "ようこそシャイニーソープ283",
            meta = "31 张 · 卷 01",
            status = "2 项待确认",
            cover = S0CoverArt(0, "シャイニー283", "01", sourceBadge = "CBZ"),
            selected = true,
        ),
        S0ShelfCard(
            id = "v2",
            title = "C106のおまけ",
            meta = "12 张 · 卷号缺",
            status = "可交付",
            cover = S0CoverArt(1, "C106 おまけ", "—", sourceBadge = "ZIP"),
            selected = true,
        ),
        S0ShelfCard(
            id = "v3",
            title = "子産み島 本編総集編",
            meta = "48 张 · 卷 03",
            status = "已确认",
            cover = S0CoverArt(2, "子産み島", "03", sourceBadge = "CBZ"),
            selected = true,
        ),
        S0ShelfCard(
            id = "v4",
            title = "番外ラフ集 2026",
            meta = "19 张 · 卷 04",
            status = "上次整理 12-14",
            cover = S0CoverArt(3, "ラフ集 2026", "04", sourceBadge = "文件夹"),
            selected = false,
        ),
        S0ShelfCard(
            id = "v5",
            title = "設定資料集",
            meta = "24 张 · 卷 05",
            status = "已确认",
            cover = S0CoverArt(4, "設定資料", "05", sourceBadge = "CBZ"),
            selected = false,
        ),
        S0ShelfCard(
            id = "v6",
            title = "冬コミ新刊おまけ",
            meta = "16 张 · 卷 06",
            status = "可交付",
            cover = S0CoverArt(5, "冬コミ新刊", "06", sourceBadge = "ZIP"),
            selected = false,
        ),
    )

    val looseShelfCover = S0CoverArt(
        paletteIndex = 4,
        spineLabel = "download-2024",
        volumeMark = "31",
        sourceBadge = "文件夹",
    )

    val workbenchPages = (1..12).map { index ->
        S0WorkbenchPage(
            numberLabel = "%03d".format(index),
            paletteIndex = when (index) {
                3 -> 2
                5, 6 -> 1
                else -> (index - 1) % BOOKPLATE_PALETTES.size
            },
            badge = when (index) {
                3 -> "新增"
                5, 6 -> "替换"
                else -> null
            },
            selected = index == 5 || index == 6,
        )
    }

    val replacePairs = listOf(
        S0ReplacePair(
            pageLabel = "001",
            newMark = "001",
            oldName = "001.jpg",
            oldSize = "420 KB",
            newName = "HD_001.png",
            newSize = "2.4 MB",
            oldPaletteIndex = 5,
            newPaletteIndex = 0,
        ),
        S0ReplacePair(
            pageLabel = "002",
            newMark = "002",
            oldName = "002.jpg",
            oldSize = "390 KB",
            newName = "HD_002.png",
            newSize = "2.1 MB",
            oldPaletteIndex = 5,
            newPaletteIndex = 2,
        ),
        S0ReplacePair(
            pageLabel = "003",
            newMark = "003",
            oldName = "003.jpg",
            oldSize = "510 KB",
            newName = "HD_003.png",
            newSize = "2.8 MB",
            oldPaletteIndex = 5,
            newPaletteIndex = 4,
        ),
        S0ReplacePair(
            pageLabel = "004",
            newMark = "005",
            oldName = "004_edit.jpg",
            oldSize = "460 KB",
            newName = "HD_005.png",
            newSize = "2.5 MB",
            oldPaletteIndex = 5,
            newPaletteIndex = 1,
            needsReview = true,
            note = "尾号不同 · 待核对",
        ),
        S0ReplacePair(
            pageLabel = "005",
            newMark = "006",
            oldName = "005.jpg",
            oldSize = "445 KB",
            newName = "HD_006.png",
            newSize = "2.3 MB",
            oldPaletteIndex = 5,
            newPaletteIndex = 3,
            needsReview = true,
            note = "尾号不同 · 待核对",
        ),
    )
}
