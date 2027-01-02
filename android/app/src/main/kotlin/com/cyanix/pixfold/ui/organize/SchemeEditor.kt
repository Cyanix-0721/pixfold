package com.cyanix.pixfold.ui.organize

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cyanix.pixfold.R
import com.cyanix.pixfold.ui.components.PixFoldAlertDialog
import com.cyanix.pixfold.ui.components.PixFoldSectionCard
import com.cyanix.pixfold.ui.text.textOf
import com.cyanix.pixfold.ui.theme.pixFoldCardContainerColor
import com.cyanix.pixfold.ui.theme.pixFoldSurfaceBorder
import com.cyanix.pixfold.domain.model.CasePolicy
import com.cyanix.pixfold.domain.model.ExtPolicy
import com.cyanix.pixfold.domain.model.NameComponent
import com.cyanix.pixfold.domain.model.NameComponentKind
import com.cyanix.pixfold.domain.model.NamingScheme
import com.cyanix.pixfold.domain.model.NamingScheme.Companion.DEFAULT_REPLACEMENT
import com.cyanix.pixfold.domain.model.NamingState
import com.cyanix.pixfold.domain.naming.addComponent
import com.cyanix.pixfold.domain.naming.moveComponent
import com.cyanix.pixfold.domain.naming.clearRootDirNameOverride
import com.cyanix.pixfold.domain.naming.removeComponent
import com.cyanix.pixfold.domain.naming.sanitizeName
import com.cyanix.pixfold.domain.naming.setRootDirNameOnScheme
import com.cyanix.pixfold.domain.naming.toggleComponent
import com.cyanix.pixfold.domain.naming.updateComponent
import com.cyanix.pixfold.domain.naming.updateScheme

/** 编辑器**完整内容**(展开时才存在;折叠态下不在组合树里)。 */
const val TAG_SCHEME_EDITOR = "scheme-editor"

/** 折叠栏容器(常驻,不随列表滚动)。 */
const val TAG_SCHEME_BAR = "scheme-bar"

/** 折叠栏的点击目标(展开 / 收起)。 */
const val TAG_SCHEME_TOGGLE = "scheme-toggle"

const val TAG_SCHEME_ADD = "scheme-add"
const val TAG_SCHEME_SANITIZE = "scheme-sanitize"
const val TAG_SCHEME_ROOT_DIR = "scheme-root-dir"
const val TAG_SCHEME_INDEX_START = "scheme-index-start"
const val TAG_SCHEME_INDEX_PADDING = "scheme-index-padding"
const val TAG_SCHEME_REPLACEMENT = "scheme-replacement"
const val TAG_SCHEME_REPLACEMENT_RESET = "scheme-replacement-reset"

/** 「清洗」说明对话框里的**实时示例**文案(用真实 sanitizeName 算出,不写死)。 */
const val TAG_SCHEME_SANITIZE_EXAMPLE = "scheme-sanitize-example"

/** "自动清洗"说明入口(圆形感叹号图标)。 */
const val TAG_SCHEME_SANITIZE_INFO = "scheme-sanitize-info"

/** 根目录名跟随状态标签 / 恢复跟随按钮。 */
const val TAG_ROOT_DIR_FOLLOW_LABEL = "root-dir-follow-label"
const val TAG_ROOT_DIR_FOLLOW_RESET = "root-dir-follow-reset"

/** 说明对话框及其确认按钮。 */
const val TAG_SCHEME_SANITIZE_INFO_DIALOG = "scheme-sanitize-info-dialog"
const val TAG_SCHEME_SANITIZE_INFO_OK = "scheme-sanitize-info-ok"

/** 组件 i 的启用开关。 */
fun compToggleTag(i: Int) = "scheme-comp-toggle-$i"

/** 组件 i 的删除按钮。 */
fun compRemoveTag(i: Int) = "scheme-comp-remove-$i"

/** 组件 i 上移 / 下移按钮。 */
fun compMoveUpTag(i: Int) = "scheme-comp-up-$i"
fun compMoveDownTag(i: Int) = "scheme-comp-down-$i"

/** 组件 i 的类型下拉框。 */
fun compKindTag(i: Int) = "scheme-comp-kind-$i"

/** 组件 i 的分隔符输入框。 */
fun compSepTag(i: Int) = "scheme-comp-sep-$i"

/** 组件 i 的文本输入框(仅 Prefix / CustomText 有意义)。 */
fun compTextTag(i: Int) = "scheme-comp-text-$i"

/** 扩展名策略下拉框。 */
const val TAG_SCHEME_EXT_POLICY = "scheme-ext-policy"

/**
 * 命名结构编辑器的**摘要栏**(常驻在命名页顶部,不随建议表滚动)。
 *
 * 左侧一行摘要([summary],由 `namingSummaryLine` 用**真实建议名**做样本);整行可点,
 * 点击打开底部上滑的编辑面板。
 *
 * **2026-12-07 用户裁决**:编辑器不再「就地展开」(真机实测展开态高达 692dp = 视口 87%,
 * 首屏连一条建议行都放不下),改为 [BottomUpSheet] 底部上滑面板 —— 编辑器有独立空间,
 * 内容可在面板内滚动,主工作区不再被吃掉。三角提示与「是否展开」态一并去掉。
 */
@Composable
fun SchemeSummaryBar(
    summary: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // stringResource 不能进 semantics{} 的 lambda(非 @Composable 上下文),先取出来
    val openCd = stringResource(R.string.a_scheme_toggle_expand_cd)
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 2.dp)
            .testTag(TAG_SCHEME_BAR),
        shape = MaterialTheme.shapes.large,
        color = pixFoldCardContainerColor(),
        border = pixFoldSurfaceBorder(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                // 触控目标 ≥48dp(约束 7);摘要行本身只有一行文字,靠最小高度撑开
                .heightIn(min = 48.dp)
                .clickable(onClick = onClick)
                .padding(horizontal = 12.dp, vertical = 6.dp)
                .testTag(TAG_SCHEME_TOGGLE)
                .semantics { contentDescription = openCd },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val summarySep = " · "
            val sepIdx = summary.indexOf(summarySep)
            if (sepIdx > 0) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clearAndSetSemantics { text = AnnotatedString(summary) },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = summary.substring(0, sepIdx),
                        style = MaterialTheme.typography.titleSmallEmphasized,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.MiddleEllipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Text(
                        text = summary.substring(sepIdx),
                        style = MaterialTheme.typography.titleSmallEmphasized,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            } else {
                Text(
                    text = summary,
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.MiddleEllipsis,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/**
 * 命名结构编辑器(验收第 8 项:组件启用/顺序/分隔符/大小写/补零/扩展名策略可调)。
 *
 * 与 `SortRuleEditor` 同样的设计:**无草稿,单一事实来源** —— 每次改动立刻通过
 * [onChange] 上报新 [NamingState],由上层重新求值建议表。
 *
 * 覆盖(overrides)存放在 [NamingState] 内、**独立于 scheme**,
 * 故改结构不会动到用户已覆盖的名字(验收第 9 项,规格 §6.3)。
 *
 * **只在展开态才组合**(折叠态由 [SchemeSummaryBar] 承担入口,P0,2026-09-24)。
 */
@Composable
fun SchemeEditor(
    state: NamingState,
    onChange: (NamingState) -> Unit,
    modifier: Modifier = Modifier,
    effective: NamingScheme = state.scheme,
) {
    // 显示与编辑一律用**生效结构**:根目录名默认跟随集合,
    // 用户改过则以用户的为准(判定内聚在 effectiveScheme,见 NamingState 注释)。
    val scheme = effective

    // 下面这些要进 semantics{} / 作为 String 参数传给子组件,故必须先取到局部变量
    // —— stringResource 只能在 @Composable 上下文里调用。
    val addCd = stringResource(R.string.a_scheme_add_cd)
    val rootDirLabel = stringResource(R.string.a_scheme_root_dir)
    val indexStartLabel = stringResource(R.string.a_scheme_index_start)
    val indexPaddingLabel = stringResource(R.string.a_scheme_index_padding)
    val rootFollowCd = stringResource(R.string.a_scheme_root_follow_cd)
    val sanitizeCd = stringResource(R.string.a_scheme_sanitize_cd)

    PixFoldSectionCard(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 2.dp)
            .testTag(TAG_SCHEME_EDITOR),
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = pluralStringResource(
                        R.plurals.a_scheme_title,
                        scheme.components.count { it.enabled },
                        scheme.components.count { it.enabled },
                    ),
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                FilledTonalButton(
                    onClick = { onChange(addComponent(state, NameComponentKind.CustomText)) },
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier
                        .testTag(TAG_SCHEME_ADD)
                        .semantics { contentDescription = addCd },
                ) { Text(stringResource(R.string.a_scheme_add)) }
            }

            // ---- 组件列表:启用 / 类型 / 分隔符 / 文本 / 顺序 / 删除 ----
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
            ) {
                scheme.components.forEachIndexed { index, comp ->
                    ComponentRow(
                        index = index,
                        count = scheme.components.size,
                        component = comp,
                        canRemove = scheme.components.size > 1,
                        onChange = onChange,
                        state = state,
                    )
                }
            }

            // ---- 全局选项:根目录名 / 起始序号 / 补零 / 扩展名策略 / 自动清洗 ----
            OutlinedTextField(
                value = scheme.rootDirName,
                onValueChange = { onChange(setRootDirNameOnScheme(state, it)) },
                label = { Text(rootDirLabel, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(TAG_SCHEME_ROOT_DIR),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                NumberField(
                    label = indexStartLabel,
                    value = scheme.indexStart,
                    tag = TAG_SCHEME_INDEX_START,
                    min = 1,
                    onValue = { onChange(updateScheme(state, scheme.copy(indexStart = it))) },
                    modifier = Modifier.weight(1f),
                )
                NumberField(
                    label = indexPaddingLabel,
                    value = scheme.indexPadding,
                    tag = TAG_SCHEME_INDEX_PADDING,
                    min = 1,
                    onValue = { onChange(updateScheme(state, scheme.copy(indexPadding = it))) },
                    modifier = Modifier.weight(1f),
                )
            }

            // 根目录名的跟随状态:默认跟随集合;用户改过则提示并可一键恢复跟随
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = stringResource(
                        if (state.hasRootDirNameOverride) {
                            R.string.a_scheme_root_override
                        } else {
                            R.string.a_scheme_root_follow
                        },
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (state.hasRootDirNameOverride) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .testTag(TAG_ROOT_DIR_FOLLOW_LABEL),
                )
                TextButton(
                    onClick = { onChange(clearRootDirNameOverride(state)) },
                    shapes = ButtonDefaults.shapes(),
                    enabled = state.hasRootDirNameOverride,
                    modifier = Modifier
                        .testTag(TAG_ROOT_DIR_FOLLOW_RESET)
                        .semantics { contentDescription = rootFollowCd },
                ) { Text(stringResource(R.string.a_scheme_root_follow_btn)) }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ExtPolicyField(
                    value = scheme.extPolicy,
                    onValue = { onChange(updateScheme(state, scheme.copy(extPolicy = it))) },
                    modifier = Modifier.weight(1f),
                )

                Text(
                    text = stringResource(R.string.a_scheme_sanitize),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                SanitizeInfoButton(
                    scheme = scheme,
                    onScheme = { onChange(updateScheme(state, it)) },
                )
                Switch(
                    checked = scheme.sanitize,
                    onCheckedChange = { onChange(updateScheme(state, scheme.copy(sanitize = it))) },
                    modifier = Modifier
                        .testTag(TAG_SCHEME_SANITIZE)
                        .semantics { contentDescription = sanitizeCd },
                )
            }
        }
    }
}

/**
 * 清洗示例的**输入**名(含 `:` 与 `?` 两个非法字符 + 扩展名)。
 *
 * 选它是因为它同时演示两件事:非法字符被替换、**扩展名也参与清洗**(§6.1 第 7 步)。
 *
 * 这是**示例数据而非文案**,故不进资源文件:它演示的是"中文文件名里的非法字符"
 * 这一真实场景,与界面语言无关(英文界面下同样展示它,反而更能说明问题)。
 */
private const val SANITIZE_EXAMPLE_INPUT = "封:面?.jpg"

/**
 * "自动清洗"说明入口:圆形感叹号图标,点击弹出说明(用户 2026-09-18 指定)。
 *
 * **为什么不再用行内文案**:原先把说明写成一行长文案,它占满剩余宽度、
 * 把右侧"自动清洗"开关**挤出屏幕**(真机实测)。改为图标后:
 *  - 行内只占一个固定宽度的触控目标(48dp),不再与开关抢宽度;
 *  - 说明内容由对话框承载,反而可以写得更完整(非法字符集 + "不会去重"的提醒)。
 */
@Composable
private fun SanitizeInfoButton(
    scheme: NamingScheme,
    onScheme: (NamingScheme) -> Unit,
) {
    var showInfo by remember { mutableStateOf(false) }

    // 全部先取到局部变量:下面多处要进 semantics{} 或作为 String 分支
    val infoCd = stringResource(R.string.a_scheme_sanitize_info_cd)
    val title = stringResource(R.string.a_scheme_sanitize_title)
    val body = stringResource(R.string.a_scheme_sanitize_body)
    val replaceLabel = stringResource(R.string.a_scheme_replace_label)
    val replaceCd = stringResource(R.string.a_scheme_replace_cd)
    val replaceResetCd = stringResource(R.string.a_scheme_replace_reset_cd)
    val replaceHint = stringResource(
        if (scheme.replacement.isEmpty()) {
            R.string.a_scheme_replace_empty
        } else {
            R.string.a_scheme_replace_hint
        },
    )
    val exampleCd = stringResource(R.string.a_scheme_example_cd)
    val exampleText = stringResource(
        R.string.a_scheme_example,
        SANITIZE_EXAMPLE_INPUT,
        sanitizeName(SANITIZE_EXAMPLE_INPUT, scheme.replacement),
    )
    val gotItCd = stringResource(R.string.a_scheme_got_it_cd)

    IconButton(
        onClick = { showInfo = true },
        shapes = IconButtonDefaults.shapes(),
        modifier = Modifier
            .testTag(TAG_SCHEME_SANITIZE_INFO)
            .semantics { contentDescription = infoCd },
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_exclamation_circle),
            contentDescription = null, // 语义由外层 contentDescription 统一播报
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
        )
    }

    if (showInfo) {
        PixFoldAlertDialog(
            onDismissRequest = { showInfo = false },
            title = { Text(title) },
            text = {
                Column {
                    Text(body)
                    // 替换字符:**仅在开启清洗时可改**。
                    // 关闭时它完全不起作用(领域层 `if (scheme.sanitize)`),
                    // 留个改了没反应的框就是假控件 —— 故此处直接不显示。
                    if (scheme.sanitize) {
                        Spacer(Modifier.size(12.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = replaceLabel,
                                style = MaterialTheme.typography.labelMedium,
                            )
                            OutlinedTextField(
                                value = scheme.replacement,
                                onValueChange = {
                                    // 只取**单个**字符:多于一个会让"一个非法字符"变成多个字符,
                                    // 破坏逐字符替换的可预期性(粘贴多字符时取首个,避免怪结果)。
                                    onScheme(scheme.copy(replacement = it.take(1)))
                                },
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag(TAG_SCHEME_REPLACEMENT)
                                    .semantics { contentDescription = replaceCd },
                            )
                            TextButton(
                                onClick = { onScheme(scheme.copy(replacement = DEFAULT_REPLACEMENT)) },
                                shapes = ButtonDefaults.shapes(),
                                enabled = scheme.replacement != DEFAULT_REPLACEMENT,
                                modifier = Modifier
                                    .testTag(TAG_SCHEME_REPLACEMENT_RESET)
                                    .semantics { contentDescription = replaceResetCd },
                            ) { Text(stringResource(R.string.a_scheme_replace_reset)) }
                        }
                        Text(
                            text = replaceHint,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.size(8.dp))
                        Text(
                            text = exampleText,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .testTag(TAG_SCHEME_SANITIZE_EXAMPLE)
                                .semantics { contentDescription = exampleCd },
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { showInfo = false },
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier
                        .testTag(TAG_SCHEME_SANITIZE_INFO_OK)
                        .semantics { contentDescription = gotItCd },
                ) { Text(stringResource(R.string.a_scheme_got_it)) }
            },
            modifier = Modifier.testTag(TAG_SCHEME_SANITIZE_INFO_DIALOG),
        )
    }
}

/**
 * 单个组件的编辑卡片。
 *
 * **为什么分两行而不是横向滚动的一行**:手机上横向空间最稀缺 —— 若把
 * 类型/分隔符/文本/大小写/上移/下移/删除全排在一行,靠后的控件会落在视口之外,
 * 用户(和测试)都够不到(实测:上移按钮不可见,导致"顺序可调"实际不可操作)。
 * 改为两行后,屏幕宽度内全部可达;纵向空间在手机上更宽裕。
 */
@Composable
private fun ComponentRow(
    index: Int,
    count: Int,
    component: NameComponent,
    canRemove: Boolean,
    state: NamingState,
    onChange: (NamingState) -> Unit,
) {
    // 全部先取到局部变量:要进 semantics{} / 作为 String 参数
    val toggleCd = stringResource(R.string.a_scheme_comp_enable_cd, index + 1)
    val removeCd = stringResource(R.string.a_scheme_comp_remove_cd, index + 1)
    val sepLabel = stringResource(R.string.a_scheme_comp_sep)
    val textLabel = stringResource(R.string.a_scheme_comp_text)
    val upCd = stringResource(R.string.a_scheme_comp_up_cd, index + 1)
    val downCd = stringResource(R.string.a_scheme_comp_down_cd, index + 1)
    val itemShape = ListItemDefaults.segmentedShapes(index = index, count = count).shape

    Surface(
        shape = itemShape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = pixFoldSurfaceBorder(),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            // 第一行:序号 + 启用 + 类型 + 删除
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = "${index + 1}",
                    style = MaterialTheme.typography.labelLargeEmphasized,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Switch(
                    checked = component.enabled,
                    onCheckedChange = { onChange(toggleComponent(state, index)) },
                    modifier = Modifier
                        .testTag(compToggleTag(index))
                        .semantics { contentDescription = toggleCd },
                )
                KindField(
                    value = component.kind,
                    index = index,
                    onValue = { kind -> onChange(updateComponent(state, index) { it.copy(kind = kind) }) },
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    onClick = { onChange(removeComponent(state, index)) },
                    shapes = ButtonDefaults.shapes(),
                    enabled = canRemove,
                    modifier = Modifier
                        .testTag(compRemoveTag(index))
                        .semantics { contentDescription = removeCd },
                ) {
                    Text(
                        text = stringResource(R.string.a_scheme_comp_remove),
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }

            // 第二行:分隔符 + 大小写 + 上下移动（按内容宽度配比，361dp @ 1.0x 下空态「分隔符」与「保持原样」均不截断，1.3x 不溢出）
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = component.separatorBefore,
                    onValueChange = { sep ->
                        onChange(updateComponent(state, index) { it.copy(separatorBefore = sep) })
                    },
                    label = { Text(sepLabel, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    singleLine = true,
                    modifier = Modifier
                        .weight(0.72f)
                        .testTag(compSepTag(index)),
                )

                Spacer(Modifier.size(4.dp))

                CaseField(
                    value = component.casePolicy,
                    index = index,
                    onValue = { p -> onChange(updateComponent(state, index) { it.copy(casePolicy = p) }) },
                    modifier = Modifier.weight(1.28f),
                )

                // 顺序可调:均为 ≥48dp 触控目标(IconButton 默认 48dp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { onChange(moveComponent(state, index, -1)) },
                        shapes = IconButtonDefaults.shapes(),
                        modifier = Modifier
                            .testTag(compMoveUpTag(index))
                            .semantics { contentDescription = upCd },
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_arrow_drop_up),
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    IconButton(
                        onClick = { onChange(moveComponent(state, index, +1)) },
                        shapes = IconButtonDefaults.shapes(),
                        modifier = Modifier
                            .testTag(compMoveDownTag(index))
                            .semantics { contentDescription = downCd },
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_arrow_drop_down),
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }

            // 按需第三行:文本输入(仅 Prefix / CustomText 有意义)，独占整行避免在窄屏下与大小写/顺序按钮抢宽度
            if (component.kind == NameComponentKind.Prefix ||
                component.kind == NameComponentKind.CustomText
            ) {
                OutlinedTextField(
                    value = component.text,
                    onValueChange = { t -> onChange(updateComponent(state, index) { it.copy(text = t) }) },
                    label = { Text(textLabel, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(compTextTag(index)),
                )
            }
        }
    }
}

/** 组件类型下拉。用 ExposedDropdownMenuBox 以符合 M3。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun KindField(
    value: NameComponentKind,
    index: Int,
    onValue: (NameComponentKind) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    // 领域枚举只带 TextKey(语言无关),解析在 UI 层 —— 见 TextKey / Msg 的设计注释
    val currentLabel = textOf(value.textKey)
    val fieldLabel = stringResource(R.string.a_scheme_kind_label)
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = it },
        modifier = modifier,
    ) {
        OutlinedTextField(
            value = currentLabel,
            onValueChange = {},
            readOnly = true,
            singleLine = true,
            label = { Text(fieldLabel, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                .testTag(compKindTag(index)),
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            NameComponentKind.entries.forEach { kind ->
                DropdownMenuItem(
                    text = { Text(textOf(kind.textKey)) },
                    onClick = {
                        onValue(kind)
                        expanded = false
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CaseField(
    value: CasePolicy,
    index: Int,
    onValue: (CasePolicy) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    val currentLabel = textOf(value.textKey)
    val fieldLabel = stringResource(R.string.a_scheme_case_label)
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = it },
        modifier = modifier,
    ) {
        OutlinedTextField(
            value = currentLabel,
            onValueChange = {},
            readOnly = true,
            singleLine = true,
            label = { Text(fieldLabel, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                .testTag("scheme-comp-case-$index"),
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            CasePolicy.entries.forEach { p ->
                DropdownMenuItem(
                    text = { Text(textOf(p.textKey)) },
                    onClick = {
                        onValue(p)
                        expanded = false
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExtPolicyField(
    value: ExtPolicy,
    onValue: (ExtPolicy) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    val currentLabel = textOf(value.textKey)
    val fieldLabel = stringResource(R.string.a_scheme_ext_label)
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = it },
        modifier = modifier,
    ) {
        OutlinedTextField(
            value = currentLabel,
            onValueChange = {},
            readOnly = true,
            singleLine = true,
            label = { Text(fieldLabel, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                .testTag(TAG_SCHEME_EXT_POLICY),
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            ExtPolicy.entries.forEach { p ->
                DropdownMenuItem(
                    text = { Text(textOf(p.textKey)) },
                    onClick = {
                        onValue(p)
                        expanded = false
                    },
                )
            }
        }
    }
}

/** 仅接受数字的小输入框;非法/越界输入回落到 [min]。 */
@Composable
private fun NumberField(
    label: String,
    value: Int,
    tag: String,
    min: Int,
    onValue: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    OutlinedTextField(
        value = value.toString(),
        onValueChange = { text ->
            val n = text.filter { it.isDigit() }.toIntOrNull()
            if (n != null && n >= min) onValue(n)
        },
        label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        singleLine = true,
        modifier = modifier.testTag(tag),
    )
}
