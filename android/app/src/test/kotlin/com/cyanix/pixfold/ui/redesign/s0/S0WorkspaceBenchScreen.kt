package com.cyanix.pixfold.ui.redesign.s0

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import com.cyanix.pixfold.ui.theme.pixFoldSurfaceBorder
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cyanix.pixfold.R

internal enum class S0WorkspaceTab { Triage, Shelf }

/**
 * S0 静态稿 · 屏 1a（待整理目录树）& 屏 1b（书架与多选批处理）。
 * 对应 2026-12-15 规格 §4.1.1 / §4.2 / §4.8。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun S0WorkspaceBenchScreen(
    modifier: Modifier = Modifier,
    initialTab: S0WorkspaceTab = S0WorkspaceTab.Triage,
    multiSelectActive: Boolean = false,
    hasWorkspace: Boolean = true,
) {
    var activeTab by remember(initialTab) { mutableStateOf(initialTab) }

    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.surface,
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // 紧凑顶栏：标题 + 活动与设置两个次要图标入口（无底部导航）
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .padding(start = 16.dp, end = 4.dp, top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "PixFold",
                    style = MaterialTheme.typography.headlineMediumEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                )
                IconButton(onClick = {}) {
                    Icon(
                        painter = painterResource(R.drawable.ic_pack_progress),
                        contentDescription = "活动",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
                IconButton(onClick = {}) {
                    Icon(
                        painter = painterResource(R.drawable.ic_settings),
                        contentDescription = "设置",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            if (!hasWorkspace) {
                EmptyWorkspaceBody(modifier = Modifier.weight(1f))
            } else {
                // 当前工作区从属行：不升级为第三张大卡，保持单行紧凑
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_folder_open),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "当前工作区：${S0MockFixtures.WORKSPACE_NAME}",
                        style = MaterialTheme.typography.bodyMedium.withTnum(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    TextButton(
                        onClick = {},
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        Text(
                            text = "切换",
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }

                S0SegmentedSwitch(
                    options = listOf(
                        S0WorkspaceTab.Triage to "待整理 (4)",
                        S0WorkspaceTab.Shelf to "书架 (15)",
                    ),
                    selected = activeTab,
                    onSelect = { activeTab = it },
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    tagPrefix = "s0-ws-tab",
                )

                when (activeTab) {
                    S0WorkspaceTab.Triage -> TriageBody(modifier = Modifier.weight(1f))
                    S0WorkspaceTab.Shelf -> ShelfBody(
                        multiSelectActive = multiSelectActive,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun TriageBody(modifier: Modifier = Modifier) {
    var viewTreeMode by remember { mutableStateOf(true) }
    var groupByDir by remember { mutableStateOf(true) }

    Column(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            Spacer(Modifier.height(12.dp))

            // 扫描概览 + 视图切换（封面 / 目录树）
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "已看 48 个目录 · 2666 张图",
                    style = MaterialTheme.typography.bodyMediumEmphasized.withTnum(),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                TextButton(
                    onClick = { viewTreeMode = false },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = "封面",
                        color = if (!viewTreeMode) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        softWrap = false,
                    )
                }
                TextButton(
                    onClick = { viewTreeMode = true },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = "目录树",
                        color = if (viewTreeMode) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }

            // 安静提醒行：纯文字 + 18dp 线性三角，不用彩色胶囊
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_warning_triangle),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = "2 层嵌套 · 3 个空目录 · 1 个作者目录",
                    style = MaterialTheme.typography.bodySmall.withTnum(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            S0HairlineDivider()

            // 目录假设树：只用缩进与细分隔线，不嵌套卡片框
            S0MockFixtures.triageNodes.forEach { node ->
                TriageTreeRow(node = node)
                S0HairlineDivider()
            }

            Spacer(Modifier.height(16.dp))
            Text(
                text = "分组只改变识别与显示，不会移动或新建文件夹。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(16.dp))
        }

        // 底部锚定区：分组假设策略 + 唯一 Filled 主按钮
        S0HairlineDivider()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    onClick = { groupByDir = true },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = "按目录分组",
                        color = if (groupByDir) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        softWrap = false,
                    )
                }
                TextButton(
                    onClick = { groupByDir = false },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = "按前缀分组",
                        color = if (!groupByDir) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
            Button(
                onClick = {},
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
            ) {
                Text(
                    text = "全部确认 (3)",
                    style = MaterialTheme.typography.labelLargeEmphasized.withTnum(),
                    maxLines = 1,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun TriageTreeRow(node: S0TriageNode) {
    val indent = (node.indentLevel * 18).dp
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .padding(start = indent, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (node.expanded != null) {
            Icon(
                painter = painterResource(
                    if (node.expanded) R.drawable.ic_arrow_drop_down else R.drawable.ic_chevron_right,
                ),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(4.dp))
        } else {
            Spacer(Modifier.width(4.dp))
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = s0TruncateMiddle(node.title, maxChars = 24),
                style = MaterialTheme.typography.bodyMediumEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = "${node.detail} · ${node.assumption}",
                style = MaterialTheme.typography.bodySmall.withTnum(),
                color = if (node.isPendingReview) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        TextButton(
            onClick = {},
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        ) {
            Text(
                text = "改",
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ShelfBody(
    multiSelectActive: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            Spacer(Modifier.height(12.dp))

            // 「继续上次」单层安静条
            S0QuietSection(
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                modifier = Modifier.clickable(onClick = {}),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    S0BookplateCover(
                        art = S0CoverArt(paletteIndex = 0, spineLabel = "", volumeMark = "01"),
                        modifier = Modifier.width(34.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "继续上次",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                        Text(
                            text = "${s0TruncateMiddle(S0MockFixtures.ACTIVE_BOOK_TITLE, 14)} · 31 张",
                            style = MaterialTheme.typography.bodyMediumEmphasized.withTnum(),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Icon(
                        painter = painterResource(R.drawable.ic_chevron_right),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            Spacer(Modifier.height(18.dp))

            // 系列组头：留白分组，无外框
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${S0MockFixtures.ACTIVE_SERIES_TITLE} · ${S0MockFixtures.shelfSeriesCards.size} 卷",
                    style = MaterialTheme.typography.titleMediumEmphasized.withTnum(),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                TextButton(
                    onClick = {},
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = "全选本系列",
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }

            Spacer(Modifier.height(8.dp))

            // 3 列 2:3 紧凑封面墙：无外框卡片、一屏可见 6 本
            S0MockFixtures.shelfSeriesCards.chunked(3).forEach { rowCards ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    rowCards.forEach { card ->
                        ShelfCoverColumn(
                            card = card,
                            showSelected = multiSelectActive && card.selected,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    repeat(3 - rowCards.size) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }

            Spacer(Modifier.height(8.dp))

            // 散图分组：明确指向「整理到文件夹」终态
            Text(
                text = "散图 · 12 组",
                style = MaterialTheme.typography.titleMediumEmphasized.withTnum(),
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(onClick = {})
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                S0BookplateCover(
                    art = S0MockFixtures.looseShelfCover,
                    modifier = Modifier.width(56.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "download-2024-10",
                        style = MaterialTheme.typography.bodyMediumEmphasized,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "31 张 · 原地整理到文件夹",
                        style = MaterialTheme.typography.bodySmall.withTnum(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Icon(
                    painter = painterResource(R.drawable.ic_chevron_right),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }

            Spacer(Modifier.height(16.dp))
        }

        // 多选批量操作坞：单层安静面板 + 唯一 Filled 主按钮
        if (multiSelectActive) {
            S0QuietSection(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "已选 3 项",
                        style = MaterialTheme.typography.labelLargeEmphasized.withTnum(),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    TextButton(
                        onClick = {},
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                    ) {
                        Text(
                            text = "批量设置",
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                    TextButton(
                        onClick = {},
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                    ) {
                        Text(
                            text = "更新元数据",
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                Button(
                    onClick = {},
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                ) {
                    Text(
                        text = "批量打包 (3)",
                        style = MaterialTheme.typography.labelLargeEmphasized.withTnum(),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ShelfCoverColumn(
    card: S0ShelfCard,
    showSelected: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.clickable(onClick = {}),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        S0BookplateCover(
            art = card.cover,
            modifier = Modifier.fillMaxWidth(),
            selected = showSelected,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = s0TruncateMiddle(card.title, maxChars = 8),
            style = MaterialTheme.typography.bodySmallEmphasized,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = card.meta,
            style = MaterialTheme.typography.labelSmall.withTnum(),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = card.status,
            style = MaterialTheme.typography.labelSmall.withTnum(),
            color = if (card.status.contains("待确认")) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun EmptyWorkspaceBody(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
    ) {
        Spacer(Modifier.height(28.dp))

        // 藏书票风格克制引导：直接落于画布上，无大卡包裹
        Surface(
            modifier = Modifier.size(48.dp),
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = pixFoldSurfaceBorder(),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_folder_open),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp),
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        Text(
            text = "选择漫画或图片文件夹",
            style = MaterialTheme.typography.titleLargeEmphasized,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "PixFold 仅在你授权的工作区目录内读取与整理，不会搬动或新建文件夹。",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(20.dp))
        Button(
            onClick = {},
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp),
        ) {
            Text(
                text = "选择文件夹",
                style = MaterialTheme.typography.labelLargeEmphasized,
                maxLines = 1,
            )
        }

        Spacer(Modifier.height(28.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "最近工作区",
                style = MaterialTheme.typography.titleSmallEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
                maxLines = 1,
            )
            TextButton(
                onClick = {},
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
            ) {
                Text(
                    text = "管理全部",
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }

        Spacer(Modifier.height(4.dp))

        S0QuietSection(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
            S0MockFixtures.recentWorkspaces.forEachIndexed { index, ws ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .clickable(onClick = {})
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_folder_open),
                        contentDescription = null,
                        tint = if (ws.needsReauth) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(18.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = ws.name,
                            style = MaterialTheme.typography.bodyMediumEmphasized,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = ws.detail,
                            style = MaterialTheme.typography.bodySmall.withTnum(),
                            color = if (ws.needsReauth) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Icon(
                        painter = painterResource(R.drawable.ic_chevron_right),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
                if (index < S0MockFixtures.recentWorkspaces.lastIndex) {
                    S0HairlineDivider()
                }
            }
        }

        Spacer(Modifier.height(20.dp))
        Text(
            text = "也可从其他应用直接分享 CBZ 或图片进入工作台。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(24.dp))
    }
}
