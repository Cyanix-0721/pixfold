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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.painterResource
import com.cyanix.pixfold.R

internal enum class S0WorkbenchTab { Pages, Info, Delivery }

internal enum class S0DeliveryEndpoint { OrganizeFolder, PackCbz }

/**
 * S0 静态稿 · 屏 2a（图集工作台 · 页面段）& 屏 2b（图集工作台 · 交付段双终点）。
 * 对应 2026-12-15 规格 §0 / §4.3。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun S0CollectionWorkbenchScreen(
    modifier: Modifier = Modifier,
    initialTab: S0WorkbenchTab = S0WorkbenchTab.Pages,
    initialEndpoint: S0DeliveryEndpoint = S0DeliveryEndpoint.PackCbz,
) {
    var activeTab by remember(initialTab) { mutableStateOf(initialTab) }
    var endpoint by remember(initialEndpoint) { mutableStateOf(initialEndpoint) }

    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.surface,
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // 紧凑身份顶栏（总高 ≤ 84dp）：封面 + 名称 + 一行数字摘要，不把标题写成表单
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 68.dp)
                    .padding(start = 4.dp, end = 4.dp, top = 8.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = {}) {
                    Icon(
                        painter = painterResource(R.drawable.ic_arrow_back),
                        contentDescription = "返回书架",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(20.dp),
                    )
                }
                S0BookplateCover(
                    art = S0CoverArt(paletteIndex = 0, spineLabel = "", volumeMark = "01"),
                    modifier = Modifier.width(34.dp),
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = s0TruncateMiddle(S0MockFixtures.ACTIVE_BOOK_TITLE, maxChars = 11),
                        style = MaterialTheme.typography.titleLargeEmphasized,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "31 张 · 卷 01 · 2 项待确认",
                        style = MaterialTheme.typography.bodySmall.withTnum(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = {}) {
                    Icon(
                        painter = painterResource(R.drawable.ic_tune),
                        contentDescription = "更多操作",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            S0SegmentedSwitch(
                options = listOf(
                    S0WorkbenchTab.Pages to "页面",
                    S0WorkbenchTab.Info to "信息",
                    S0WorkbenchTab.Delivery to "交付",
                ),
                selected = activeTab,
                onSelect = { activeTab = it },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                tagPrefix = "s0-wb-tab",
            )

            when (activeTab) {
                S0WorkbenchTab.Pages -> PagesTabBody(modifier = Modifier.weight(1f))
                S0WorkbenchTab.Info -> InfoTabBody(
                    endpoint = endpoint,
                    modifier = Modifier.weight(1f),
                )
                S0WorkbenchTab.Delivery -> DeliveryTabBody(
                    endpoint = endpoint,
                    onSelectEndpoint = { endpoint = it },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PagesTabBody(modifier: Modifier = Modifier) {
    Column(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            // 工具副行：说明 + 「仅看已改」文字按钮 + 列数切换图标
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "长按拖动排序 · 点图看大图",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                TextButton(
                    onClick = {},
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = "仅看已改 4",
                        style = MaterialTheme.typography.labelMediumEmphasized.withTnum(),
                        maxLines = 1,
                        softWrap = false,
                    )
                }
                IconButton(onClick = {}) {
                    Icon(
                        painter = painterResource(R.drawable.ic_view_column),
                        contentDescription = "切换列数",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            // 4 列 2:3 页面缩略图网格：仅 003 标「新增」、005/006 标「替换」并呈多选态
            S0MockFixtures.workbenchPages.chunked(4).forEach { rowPages ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    rowPages.forEach { page ->
                        Column(
                            modifier = Modifier.weight(1f),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            S0BookplateCover(
                                art = S0CoverArt(
                                    paletteIndex = page.paletteIndex,
                                    spineLabel = "",
                                    volumeMark = page.numberLabel,
                                ),
                                modifier = Modifier.fillMaxWidth(),
                                selected = page.selected,
                                cornerBadge = page.badge,
                            )
                            Text(
                                text = page.numberLabel,
                                style = MaterialTheme.typography.labelSmall.withTnum(),
                                color = if (page.selected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                            )
                        }
                    }
                    repeat(4 - rowPages.size) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }

        // 底部锚定：次级页面编辑三项 + 唯一 Filled 主按钮「预览变更」
        S0HairlineDivider()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    onClick = {},
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = "添加页面",
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                TextButton(
                    onClick = {},
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = "替换所选 (2)",
                        style = MaterialTheme.typography.labelLargeEmphasized.withTnum(),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                TextButton(
                    onClick = {},
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = "删除所选",
                        color = MaterialTheme.colorScheme.error,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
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
                    text = "预览变更（2 项待确认）",
                    style = MaterialTheme.typography.labelLargeEmphasized.withTnum(),
                    maxLines = 1,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun InfoTabBody(
    endpoint: S0DeliveryEndpoint,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (endpoint == S0DeliveryEndpoint.OrganizeFolder) {
            S0QuietSection {
                Text(
                    text = "当前终点为「整理到文件夹」",
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "文件夹模式不写入书籍信息；如需补全标题、系列、卷号与作者，请在「交付」里切换终点。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            S0QuietSection {
                LedgerRow(label = "标题", value = S0MockFixtures.ACTIVE_BOOK_TITLE)
                S0HairlineDivider(Modifier.padding(vertical = 10.dp))
                LedgerRow(label = "系列", value = "子産み島")
                S0HairlineDivider(Modifier.padding(vertical = 10.dp))
                LedgerRow(label = "作者", value = "青水庵")
                S0HairlineDivider(Modifier.padding(vertical = 10.dp))
                LedgerRow(label = "卷号", value = "01（建议值）")
                S0HairlineDivider(Modifier.padding(vertical = 10.dp))
                LedgerRow(label = "语言", value = "ja（日文）")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DeliveryTabBody(
    endpoint: S0DeliveryEndpoint,
    onSelectEndpoint: (S0DeliveryEndpoint) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            Spacer(Modifier.height(16.dp))
            Text(
                text = "终点",
                style = MaterialTheme.typography.titleSmallEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(8.dp))
            S0SegmentedSwitch(
                options = listOf(
                    S0DeliveryEndpoint.OrganizeFolder to "整理到文件夹",
                    S0DeliveryEndpoint.PackCbz to "打包成 CBZ",
                ),
                selected = endpoint,
                onSelect = onSelectEndpoint,
                tagPrefix = "s0-endpoint",
            )

            Spacer(Modifier.height(24.dp))

            when (endpoint) {
                S0DeliveryEndpoint.PackCbz -> {
                    Text(
                        text = "交付摘要",
                        style = MaterialTheme.typography.titleSmallEmphasized,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.height(8.dp))
                    S0QuietSection {
                        LedgerRow(
                            label = "输出文件",
                            value = "${s0TruncateMiddle(S0MockFixtures.ACTIVE_BOOK_TITLE, 14)}.cbz",
                        )
                        S0HairlineDivider(Modifier.padding(vertical = 10.dp))
                        LedgerRow(
                            label = "内容变更",
                            value = "31 张（+2 新增 · 2 替换）\nComicInfo 2 字段变更",
                        )
                        S0HairlineDivider(Modifier.padding(vertical = 10.dp))
                        LedgerRow(
                            label = "写入策略",
                            value = "另存新文件（默认）\n可选覆盖原文件（自动 .bak）",
                        )
                        S0HairlineDivider(Modifier.padding(vertical = 10.dp))
                        LedgerRow(
                            label = "源文件",
                            value = "保留源文件（默认）",
                        )
                        S0HairlineDivider(Modifier.padding(vertical = 10.dp))
                        LedgerRow(
                            label = "冲突检查",
                            value = "0 冲突 · 可直接预览",
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "点「预览变更」后才会展示完整计划；执行后自动记入活动中心，可回看或撤销。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                S0DeliveryEndpoint.OrganizeFolder -> {
                    Text(
                        text = "交付摘要",
                        style = MaterialTheme.typography.titleSmallEmphasized,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.height(8.dp))
                    S0QuietSection {
                        LedgerRow(
                            label = "输出",
                            value = "当前工作区（原地改名，不新建文件夹）",
                        )
                        S0HairlineDivider(Modifier.padding(vertical = 10.dp))
                        LedgerRow(
                            label = "预计变更",
                            value = "将改名 31 项 · 0 冲突",
                        )
                        S0HairlineDivider(Modifier.padding(vertical = 10.dp))
                        LedgerRow(
                            label = "完成后",
                            value = "在文件管理器中打开，或回工作台继续增删替换",
                        )
                        S0HairlineDivider(Modifier.padding(vertical = 10.dp))
                        LedgerRow(
                            label = "源文件",
                            value = "仅原地改名，不复制、不搬目录",
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "整理后的图集不会封存，后续随时可以补充新图或调整顺序。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Spacer(Modifier.height(16.dp))
        }

        // 底部唯一 Filled 主按钮
        S0HairlineDivider()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Button(
                onClick = {},
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
            ) {
                Text(
                    text = "预览变更",
                    style = MaterialTheme.typography.labelLargeEmphasized,
                    maxLines = 1,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun LedgerRow(
    label: String,
    value: String,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMediumEmphasized.withTnum(),
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
