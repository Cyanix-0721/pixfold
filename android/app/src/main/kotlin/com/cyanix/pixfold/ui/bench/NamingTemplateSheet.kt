package com.cyanix.pixfold.ui.bench

import androidx.annotation.DrawableRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cyanix.pixfold.R
import com.cyanix.pixfold.domain.bench.NamingTemplate
import com.cyanix.pixfold.domain.bench.TEMPLATE_ID_INDEX_3
import com.cyanix.pixfold.domain.bench.TEMPLATE_ID_ROOT_INDEX_2
import com.cyanix.pixfold.domain.bench.TEMPLATE_ID_ROOT_INDEX_3
import com.cyanix.pixfold.domain.bench.TEMPLATE_ID_ROOT_ORIG
import com.cyanix.pixfold.domain.bench.buildNamingTemplateCatalog
import com.cyanix.pixfold.domain.model.NamingState
import com.cyanix.pixfold.domain.model.SortKey
import com.cyanix.pixfold.domain.model.SortRule
import com.cyanix.pixfold.ui.components.BottomUpSheet
import com.cyanix.pixfold.ui.components.PixFoldAlertDialog
import com.cyanix.pixfold.ui.text.textOf
import com.cyanix.pixfold.ui.theme.pixFoldSurfaceBorder

/**
 * S5 纯图标动作按钮：遵循 [com.cyanix.pixfold.ui.components.MetaActionButton] /
 * [com.cyanix.pixfold.ui.components.ResetAllButton] 规范，轻点触发动作、长按浮出完整说明。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun S5TooltipIconButton(
    @DrawableRes iconRes: Int,
    tooltipText: String,
    onClick: () -> Unit,
    tag: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(
            TooltipAnchorPosition.Below,
        ),
        tooltip = { PlainTooltip { Text(text = tooltipText) } },
        state = rememberTooltipState(),
    ) {
        FilledTonalIconButton(
            onClick = onClick,
            enabled = enabled,
            shapes = IconButtonDefaults.shapes(),
            colors = IconButtonDefaults.filledTonalIconButtonColors(
                disabledContainerColor = Color.Transparent,
                disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.34f),
            ),
            modifier = modifier
                .testTag(tag)
                .semantics { contentDescription = tooltipText },
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/**
 * 无边框胶囊排序芯片（`CircleShape` + `secondaryContainer`），避免纯黑模式下内外双描边显硬。
 */
@Composable
internal fun SortKeyPillChip(key: SortKey) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.secondaryContainer,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = textOf(key.field.textKey),
                style = MaterialTheme.typography.labelSmallEmphasized,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                maxLines = 1,
                softWrap = false,
            )
            Icon(
                painter = painterResource(
                    if (key.ascending) R.drawable.ic_arrow_upward else R.drawable.ic_arrow_downward,
                ),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(14.dp),
            )
        }
    }
}

/**
 * 内嵌排序规则芯片框：将每条排序键以独立胶囊芯片横向排布（超出时自动折行），无需打开底部抽屉即可一眼看全排序链路。
 */
@Composable
fun SortRuleChipBox(
    sortRule: SortRule,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val sortSummary = formatSortRuleSummary(sortRule)
    val editCd = stringResource(R.string.rename_desk_sort_edit_cd, sortSummary)
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = pixFoldSurfaceBorder(),
        modifier = modifier
            .heightIn(min = 48.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .testTag(TAG_RENAME_DESK_SORT)
            .semantics { contentDescription = editCd },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = stringResource(R.string.rename_desk_sort_box_title),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                softWrap = false,
            )
            FlowRow(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                sortRule.keys.forEach { key ->
                    SortKeyPillChip(key = key)
                }
            }
            Icon(
                painter = painterResource(R.drawable.ic_tune),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

/**
 * 紧凑规则工具条（供工作台 `交付 · 整理到文件夹` 复用 S5 排序芯片框 + 模板/重置纯图标长按提示按钮）。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun CompactRenameRuleToolbar(
    sortRule: SortRule,
    resetEnabled: Boolean,
    onOpenSort: () -> Unit,
    onOpenTemplates: () -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier,
    compactStacked: Boolean = false,
) {
    if (compactStacked) {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .padding(vertical = 2.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            SortRuleChipBox(
                sortRule = sortRule,
                onClick = onOpenSort,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                S5TooltipIconButton(
                    iconRes = R.drawable.ic_bookmarks,
                    tooltipText = stringResource(R.string.rename_desk_template_tooltip),
                    onClick = onOpenTemplates,
                    tag = TAG_RENAME_DESK_TEMPLATES,
                )
                S5TooltipIconButton(
                    iconRes = R.drawable.ic_restart_alt,
                    tooltipText = stringResource(R.string.rename_desk_reset_tooltip),
                    onClick = onReset,
                    tag = TAG_RENAME_DESK_RESET,
                    enabled = resetEnabled,
                )
            }
        }
    } else {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SortRuleChipBox(
                sortRule = sortRule,
                onClick = onOpenSort,
                modifier = Modifier.weight(1f),
            )
            S5TooltipIconButton(
                iconRes = R.drawable.ic_bookmarks,
                tooltipText = stringResource(R.string.rename_desk_template_tooltip),
                onClick = onOpenTemplates,
                tag = TAG_RENAME_DESK_TEMPLATES,
            )
            S5TooltipIconButton(
                iconRes = R.drawable.ic_restart_alt,
                tooltipText = stringResource(R.string.rename_desk_reset_tooltip),
                onClick = onReset,
                tag = TAG_RENAME_DESK_RESET,
                enabled = resetEnabled,
            )
        }
    }
}

/**
 * 命名模板抽屉（S5，规格 §4.5）：默认 / 收藏 / 最近 / 自定义 分组 + 另存当前规则。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun NamingTemplateSheet(
    currentState: NamingState,
    userTemplates: List<NamingTemplate>,
    onApplyTemplate: (NamingTemplate, String) -> Unit,
    onSaveCurrent: (String) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onDelete: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val catalog = remember(userTemplates) { buildNamingTemplateCatalog(userTemplates) }
    var saveDialogOpen by remember { mutableStateOf(false) }
    var draftName by remember { mutableStateOf("") }

    BottomUpSheet(
        onDismissRequest = onDismiss,
        tag = TAG_TEMPLATE_SHEET,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = stringResource(R.string.template_sheet_title),
                style = MaterialTheme.typography.titleMediumEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(top = 2.dp),
            )

            FilledTonalButton(
                onClick = {
                    draftName = ""
                    saveDialogOpen = true
                },
                enabled = currentState.scheme.components.any { it.enabled },
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag(TAG_TEMPLATE_SAVE_CURRENT),
            ) {
                Text(stringResource(R.string.template_save_current))
            }

            if (catalog.favorites.isNotEmpty()) {
                TemplateSectionBlock(
                    title = stringResource(R.string.template_section_favorites),
                    templates = catalog.favorites,
                    onApply = onApplyTemplate,
                    onToggleFavorite = onToggleFavorite,
                    onDelete = onDelete,
                )
            }
            if (catalog.recent.isNotEmpty()) {
                TemplateSectionBlock(
                    title = stringResource(R.string.template_section_recent),
                    templates = catalog.recent,
                    onApply = onApplyTemplate,
                    onToggleFavorite = onToggleFavorite,
                    onDelete = onDelete,
                )
            }
            TemplateSectionBlock(
                title = stringResource(R.string.template_section_defaults),
                templates = catalog.defaults,
                onApply = onApplyTemplate,
                onToggleFavorite = onToggleFavorite,
                onDelete = onDelete,
            )
            if (catalog.others.isNotEmpty()) {
                TemplateSectionBlock(
                    title = stringResource(R.string.template_section_others),
                    templates = catalog.others,
                    onApply = onApplyTemplate,
                    onToggleFavorite = onToggleFavorite,
                    onDelete = onDelete,
                )
            }
            Spacer(Modifier.height(8.dp))
        }
    }

    if (saveDialogOpen) {
        PixFoldAlertDialog(
            onDismissRequest = { saveDialogOpen = false },
            title = { Text(stringResource(R.string.template_save_dialog_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.template_save_dialog_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = draftName,
                        onValueChange = { draftName = it.replace("\n", "").replace("\r", "") },
                        label = { Text(stringResource(R.string.template_save_name_label)) },
                        placeholder = { Text(stringResource(R.string.template_save_name_placeholder)) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag(TAG_TEMPLATE_SAVE_INPUT),
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { saveDialogOpen = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val trimmed = draftName.trim()
                        if (trimmed.isNotEmpty()) {
                            onSaveCurrent(trimmed)
                            saveDialogOpen = false
                        }
                    },
                    enabled = draftName.isNotBlank(),
                    modifier = Modifier.testTag(TAG_TEMPLATE_SAVE_CONFIRM),
                ) {
                    Text(stringResource(R.string.template_save_confirm))
                }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TemplateSectionBlock(
    title: String,
    templates: List<NamingTemplate>,
    onApply: (NamingTemplate, String) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onDelete: (String) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLargeEmphasized,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp, bottom = 4.dp),
        )
        HairlineDivider()
        templates.forEachIndexed { idx, tpl ->
            val label = localizedTemplateName(tpl)
            val summary = templateRuleSummary(tpl)
            val favCd = stringResource(
                if (tpl.isFavorite) R.string.template_favorite_remove_cd else R.string.template_favorite_add_cd,
                label,
            )
            val deleteCd = stringResource(R.string.template_delete_cd, label)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(role = Role.Button, onClick = { onApply(tpl, label) })
                    .padding(vertical = 6.dp)
                    .testTag(templateRowTag(tpl.id)),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.bodyMediumEmphasized,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = summary,
                        style = MaterialTheme.typography.bodySmall.withTnum(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (!tpl.isBuiltIn) {
                    TooltipBox(
                        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(
                            TooltipAnchorPosition.Below,
                        ),
                        tooltip = { PlainTooltip { Text(text = favCd) } },
                        state = rememberTooltipState(),
                    ) {
                        IconButton(
                            onClick = { onToggleFavorite(tpl.id) },
                            modifier = Modifier
                                .testTag(templateFavTag(tpl.id))
                                .semantics { contentDescription = favCd },
                        ) {
                            Icon(
                                painter = painterResource(
                                    if (tpl.isFavorite) R.drawable.ic_star_filled else R.drawable.ic_star_outlined,
                                ),
                                contentDescription = null,
                                tint = if (tpl.isFavorite) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                    TooltipBox(
                        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(
                            TooltipAnchorPosition.Below,
                        ),
                        tooltip = { PlainTooltip { Text(text = deleteCd) } },
                        state = rememberTooltipState(),
                    ) {
                        IconButton(
                            onClick = { onDelete(tpl.id) },
                            modifier = Modifier
                                .testTag(templateDeleteTag(tpl.id))
                                .semantics { contentDescription = deleteCd },
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_close),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
            if (idx < templates.lastIndex) {
                HairlineDivider()
            }
        }
    }
}

@Composable
private fun localizedTemplateName(template: NamingTemplate): String = when (template.id) {
    TEMPLATE_ID_ROOT_INDEX_3 -> stringResource(R.string.template_builtin_root_index_3)
    TEMPLATE_ID_INDEX_3 -> stringResource(R.string.template_builtin_index_3)
    TEMPLATE_ID_ROOT_INDEX_2 -> stringResource(R.string.template_builtin_root_index_2)
    TEMPLATE_ID_ROOT_ORIG -> stringResource(R.string.template_builtin_root_orig)
    else -> template.name
}

@Composable
private fun templateRuleSummary(template: NamingTemplate): String {
    val active = template.scheme.components.filter { it.enabled }
    if (active.isEmpty()) return stringResource(R.string.template_summary_empty)
    val parts = active.map { comp ->
        if (comp.text.isNotEmpty()) comp.text else textOf(comp.kind.textKey)
    }
    return parts.joinToString(" + ") + " · " + stringResource(
        R.string.template_summary_padding,
        template.scheme.indexPadding,
    )
}

@Composable
internal fun formatSortRuleSummary(rule: SortRule): String =
    rule.keys.map { key ->
        val arrow = if (key.ascending) "↑" else "↓"
        "${textOf(key.field.textKey)}$arrow"
    }.joinToString(" · ")
