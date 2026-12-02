package com.cyanix.pixfold.ui.organize

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.cyanix.pixfold.R
import com.cyanix.pixfold.domain.model.SortField
import com.cyanix.pixfold.domain.model.SortKey
import com.cyanix.pixfold.domain.model.SortRule
import com.cyanix.pixfold.ui.components.PixFoldSectionCard
import com.cyanix.pixfold.ui.components.PixFoldSegmentedItem
import com.cyanix.pixfold.ui.components.PixFoldStatusPill
import com.cyanix.pixfold.ui.text.textOf
import com.cyanix.pixfold.ui.theme.pixFoldSurfaceBorder

const val TAG_RULE_LEVEL_PREFIX = "rule-level-"
const val TAG_RULE_ADD = "rule-add"
const val TAG_RULE_REMOVE_PREFIX = "rule-remove-"

/** 规则级 i 的字段选择器 testTag。 */
fun ruleLevelTag(i: Int) = "$TAG_RULE_LEVEL_PREFIX$i"

/** 规则级 i 中「某字段」按钮的 testTag。 */
fun fieldTag(i: Int, field: SortField) = "${ruleLevelTag(i)}-${field.name}"

/**
 * 规则级 i 中「方向三角」的 testTag;**仅当该字段被选中时存在**。
 * 查询需用 `useUnmergedTree = true`(位于可点击 Chip 的合并语义内)。
 */
fun directionTag(i: Int, field: SortField) = "rule-direction-$i-${field.name}"

/** 规则级 i 的删除按钮 testTag。 */
fun ruleRemoveTag(i: Int) = "$TAG_RULE_REMOVE_PREFIX$i"

/**
 * 排序规则编辑器(验收第 7 项):多级排序可**增删改**,每级独立升/降序。
 *
 * 约束(取自 HANDBOOK §4 / 规格 §2 约束 11):
 *  - 最多 4 级(达到上限时"添加"按钮禁用);
 *  - **至少保留 1 级**(只剩 1 级时删除按钮禁用);
 *  - 字段顺序 = [SortField] 枚举声明顺序(产品定序,不得重排)。
 *
 * **变动即自动应用**(用户 2026-09-17 指定):不再有"应用排序"按钮与草稿态 ——
 * 每次改动(换字段 / 翻转方向 / 增删级)立即通过 [onRuleChange] 上报。
 * 注:此前的"草稿 + 手动应用"取自归档语义(规格 §5.4),现按用户决定覆盖。
 *
 * **升降序交互(用户 2026-09-17 指定,替换原独立切换按钮)**:
 *  - 每级默认**升序**;
 *  - **再次点击已选中的字段** → 切换升/降序;点击**其他**字段 → 换字段并回到默认升序;
 *  - 用**实心三角**表示方向(正三角=升序、倒三角=降序),**仅显示在选中字段名之后**;
 *  - 三角为官方 Material Symbols `arrow_drop_up/down` 矢量资源(与图钉同策略:用矢量,不自绘)。
 *  这样把"选谁"和"什么方向"合并在一个控件里,少一行控件、少一次点击。
 *
 * @param scopeLabel 该规则的作用范围说明(批次默认 / 本组独立),
 *   让用户知道当前规则会作用于哪些集合(§5.4)。
 */
@Composable
fun SortRuleEditor(
    rule: SortRule,
    onRuleChange: (SortRule) -> Unit,
    modifier: Modifier = Modifier,
    scopeLabel: String? = null,
) {
    // 无草稿:直接以传入规则为唯一事实来源,任何变动立刻上报(单一数据源,避免双份状态不同步)
    val draft = rule.keys
    fun emit(keys: List<SortKey>) = onRuleChange(SortRule(keys))
    // 字段名取自领域 `TextKey`,在 UI 层现场解析。
    val ascendingLabel = stringResource(R.string.a_sort_ascending)
    val descendingLabel = stringResource(R.string.a_sort_descending)
    val addCd = stringResource(R.string.a_sort_add_cd)

    val levelColors = ListItemDefaults.segmentedColors(
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        disabledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
    )

    PixFoldSectionCard(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .testTag(TAG_SORT_RULE_EDITOR),
        contentPadding = PaddingValues(12.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = pluralStringResource(R.plurals.a_sort_levels, draft.size, draft.size, SortRule.MAX_LEVELS),
                        style = MaterialTheme.typography.titleSmallEmphasized,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (scopeLabel != null) {
                        PixFoldStatusPill(
                            text = scopeLabel,
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                }
                FilledTonalButton(
                    onClick = { emit(draft + SortKey(SortField.NaturalName, true)) },
                    shapes = ButtonDefaults.shapes(),
                    enabled = draft.size < SortRule.MAX_LEVELS,
                    modifier = Modifier
                        .testTag(TAG_RULE_ADD)
                        .semantics { contentDescription = addCd },
                ) { Text(stringResource(R.string.a_sort_add)) }
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
            ) {
                draft.forEachIndexed { index, key ->
                    // 要进 semantics{},故先在组合上下文里解析
                    val removeCd = stringResource(R.string.a_sort_remove_cd, index + 1)

                    PixFoldSegmentedItem(
                        shapes = ListItemDefaults.segmentedShapes(index = index, count = draft.size),
                        colors = levelColors,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                PixFoldStatusPill(
                                    text = stringResource(R.string.a_sort_level, index + 1),
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    border = pixFoldSurfaceBorder(),
                                )
                                // 删除该级(至少保留 1 级)
                                TextButton(
                                    onClick = { emit(draft.toMutableList().also { it.removeAt(index) }) },
                                    shapes = ButtonDefaults.shapes(),
                                    enabled = draft.size > 1,
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    modifier = Modifier
                                        .testTag(ruleRemoveTag(index))
                                        .semantics { contentDescription = removeCd },
                                ) { Text(stringResource(R.string.a_sort_remove)) }
                            }

                            // 2026-09-25 真机实测缺陷:原为 `Row + horizontalScroll`。改 FlowRow 自动换行:
                            // 字段再多也只是增高,不会有芯片不可达。
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                itemVerticalAlignment = Alignment.CenterVertically,
                            ) {
                                SortField.entries.forEach { field ->
                                    val selected = key.field == field
                                    // 字段名与方向都要进 semantics{},故先在组合上下文里解析成局部变量
                                    val fieldLabel = textOf(field.textKey)
                                    val direction = if (key.ascending) ascendingLabel else descendingLabel
                                    val levelCd = if (selected) {
                                        stringResource(R.string.a_sort_level_cd, index + 1, fieldLabel, direction)
                                    } else {
                                        stringResource(R.string.a_sort_level_cd_bare, index + 1, fieldLabel)
                                    }

                                    FilterChip(
                                        selected = selected,
                                        onClick = {
                                            emit(draft.toMutableList().also {
                                                it[index] = if (selected) {
                                                    // 再次点击已选中字段 -> 只翻转方向,不换字段
                                                    key.copy(ascending = !key.ascending)
                                                } else {
                                                    // 换字段 -> 回到默认升序
                                                    SortKey(field, true)
                                                }
                                            })
                                        },
                                        label = { Text(fieldLabel) },
                                        // 方向三角只挂在**选中**字段之后(用户指定)
                                        trailingIcon = if (selected) {
                                            {
                                                Icon(
                                                    painter = painterResource(
                                                        if (key.ascending) {
                                                            R.drawable.ic_arrow_drop_up
                                                        } else {
                                                            R.drawable.ic_arrow_drop_down
                                                        },
                                                    ),
                                                    contentDescription = null, // 方向由下方 semantics 统一播报
                                                    modifier = Modifier
                                                        // 18dp + 资源内图形已放大 1.6 倍(见 drawable 注释)
                                                        // -> 实际三角约 12x6dp,比初版(~6.7dp 宽)大约 1.8 倍,
                                                        // 清晰可辨但不与字段名抢视觉重心。
                                                        .size(18.dp)
                                                        .testTag(directionTag(index, field)),
                                                )
                                            }
                                        } else {
                                            null
                                        },
                                        modifier = Modifier
                                            .testTag(fieldTag(index, field))
                                            .semantics {
                                                contentDescription = levelCd
                                            },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
