package com.cyanix.pixfold.ui.redesign.s0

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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cyanix.pixfold.R

internal enum class S0ReplaceMatchMode { ByPageOrder, ByFileSuffix }

/**
 * S0 静态稿 · 屏 3（替换清单 · 旧 → 新双缩略图对拍）。
 * 对应 2026-12-15 规格 §4.4：仅支持「按页序」「按文件名尾号」两种匹配，支持人工纠正。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun S0ReplaceManifestScreen(
    modifier: Modifier = Modifier,
    initialMode: S0ReplaceMatchMode = S0ReplaceMatchMode.ByPageOrder,
) {
    var matchMode by remember(initialMode) { mutableStateOf(initialMode) }
    var onlyNeedsReview by remember { mutableStateOf(false) }

    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.surface,
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // 紧凑顶栏（≤ 64dp）
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp)
                    .padding(start = 4.dp, end = 16.dp, top = 8.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = {}) {
                    Icon(
                        painter = painterResource(R.drawable.ic_arrow_back),
                        contentDescription = "返回页面",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "替换页面",
                        style = MaterialTheme.typography.titleLargeEmphasized,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                    )
                    Text(
                        text = "${s0TruncateMiddle(S0MockFixtures.ACTIVE_BOOK_TITLE, 14)} · 已选 31 页",
                        style = MaterialTheme.typography.bodySmall.withTnum(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
            ) {
                Spacer(Modifier.height(8.dp))

                // 来源行与匹配模式直接置于画布上，避免 surfaceContainerLow 嵌套（Spec §5）
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "来源：hd_scans_v2（31 张）",
                        style = MaterialTheme.typography.bodyMediumEmphasized.withTnum(),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    TextButton(
                        onClick = {},
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    ) {
                        Text(
                            text = "换来源",
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                S0SegmentedSwitch(
                    options = listOf(
                        S0ReplaceMatchMode.ByPageOrder to "按页序 (31/31)",
                        S0ReplaceMatchMode.ByFileSuffix to "按文件名尾号",
                    ),
                    selected = matchMode,
                    onSelect = { matchMode = it },
                    tagPrefix = "s0-match",
                )

                // 轻筛选行：纯文字选中态，无彩色胶囊
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp, bottom = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(
                        onClick = { onlyNeedsReview = false },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                    ) {
                        Text(
                            text = "全部 31",
                            style = MaterialTheme.typography.labelLargeEmphasized.withTnum(),
                            color = if (!onlyNeedsReview) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                    TextButton(
                        onClick = { onlyNeedsReview = true },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                    ) {
                        Text(
                            text = "待核对 2",
                            style = MaterialTheme.typography.labelLargeEmphasized.withTnum(),
                            color = if (onlyNeedsReview) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }

                S0HairlineDivider()

                val visiblePairs = if (onlyNeedsReview) {
                    S0MockFixtures.replacePairs.filter { it.needsReview }
                } else {
                    S0MockFixtures.replacePairs
                }
                visiblePairs.forEach { pair ->
                    ReplaceDiffRow(pair = pair)
                    S0HairlineDivider()
                }

                Spacer(Modifier.height(12.dp))
            }

            // 底部提示 + 唯一 Filled 主按钮
            S0HairlineDivider()
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "仅暂存到工作台，点「预览变更」后才写入",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Button(
                    onClick = {},
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                ) {
                    Text(
                        text = "替换 31 页",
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
private fun ReplaceDiffRow(pair: S0ReplacePair) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = pair.pageLabel,
            style = MaterialTheme.typography.labelMediumEmphasized.withTnum(),
            color = if (pair.needsReview) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            modifier = Modifier.width(26.dp),
            maxLines = 1,
        )
        S0BookplateCover(
            art = S0CoverArt(pair.oldPaletteIndex, "", pair.pageLabel),
            modifier = Modifier.width(32.dp),
        )
        Text(
            text = "→",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(14.dp),
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
        S0BookplateCover(
            art = S0CoverArt(pair.newPaletteIndex, "", pair.newMark),
            modifier = Modifier.width(32.dp),
        )
        Spacer(Modifier.width(8.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = "${pair.oldName} → ${pair.newName}",
                style = MaterialTheme.typography.labelMediumEmphasized.withTnum(),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "${pair.oldSize} → ${pair.newSize}",
                style = MaterialTheme.typography.labelSmall.withTnum(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!pair.note.isNullOrBlank()) {
                Text(
                    text = pair.note,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        IconButton(onClick = {}) {
            Icon(
                painter = painterResource(R.drawable.ic_edit_note),
                contentDescription = "手动调整该页匹配",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}
