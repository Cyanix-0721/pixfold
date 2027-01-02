package com.cyanix.pixfold.ui.organize

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.cyanix.pixfold.R
import com.cyanix.pixfold.domain.model.ImageCollection
import com.cyanix.pixfold.domain.model.NamingState
import com.cyanix.pixfold.domain.naming.OpStatus
import com.cyanix.pixfold.domain.naming.RenameOp
import com.cyanix.pixfold.domain.plan.ConfirmFlowState
import com.cyanix.pixfold.domain.plan.ConfirmStep
import com.cyanix.pixfold.domain.plan.buildLibraryRenamePlan
import com.cyanix.pixfold.domain.plan.organizeDangerActions
import com.cyanix.pixfold.domain.sort.PageOrderState
import com.cyanix.pixfold.domain.task.TaskProgress
import com.cyanix.pixfold.ui.components.IssueFilterRow
import com.cyanix.pixfold.ui.components.PageActionBar
import com.cyanix.pixfold.ui.components.PixFoldSectionCard
import com.cyanix.pixfold.ui.components.PixFoldSegmentedItem
import com.cyanix.pixfold.ui.components.PixFoldStatusPill
import com.cyanix.pixfold.ui.components.TaskProgressBar
import com.cyanix.pixfold.ui.plan.ConfirmDialog
import com.cyanix.pixfold.ui.plan.PlanHeader
import com.cyanix.pixfold.ui.plan.PlanItemUnit
import com.cyanix.pixfold.ui.plan.planLineTag
import com.cyanix.pixfold.ui.plan.planRowTag
import com.cyanix.pixfold.ui.plan.planSkipTag
import com.cyanix.pixfold.ui.text.WarnLine
import com.cyanix.pixfold.ui.text.textOfOrNull
import com.cyanix.pixfold.ui.theme.pixFoldSafeDrawingInsets

const val TAG_A_PLAN_PAGE = "organize-plan-page"
const val TAG_A_PLAN_LIST = "organize-plan-list"
const val TAG_A_PLAN_CONFIRM = "organize-plan-confirm"
const val TAG_A_PLAN_CLEAN_TOGGLE = "organize-plan-clean-empty-dirs"
const val TAG_A_PLAN_FILTER_ALL = "organize-plan-filter-all"
const val TAG_A_PLAN_FILTER_ISSUES = "organize-plan-filter-issues"
const val TAG_A_PLAN_FILTER_NONE = "organize-plan-filter-none"

/**
 * 工作流 A · 步骤 3:执行计划(验收第 15、16 项)。
 *
 * **计划遍历所有集合**(规格 §6.4 末条):命名的根目录名按集合各自生效,
 * 但重名冲突可能跨集合出现,只看当前集合会让用户在执行后才发现被跳过。
 *
 * 危险动作只有「清理空目录」一项(默认关闭);勾选后需**独立二次确认**(§9.2)。
 * 确认流程由领域层的 [ConfirmFlowState] 驱动 —— UI 只负责按当前步渲染对话框,
 * 不自作判断"该弹几个框"。
 */
@Composable
fun RenamePlanPage(
    collections: List<ImageCollection>,
    orders: Map<String, PageOrderState>,
    namingState: NamingState,
    cleanEmptyDirs: Boolean,
    onCleanEmptyDirsChange: (Boolean) -> Unit,
    flow: ConfirmFlowState,
    onStartConfirm: () -> Unit,
    onConfirmStep: () -> Unit,
    onCancelConfirm: () -> Unit,
    onExecute: () -> Unit,
    modifier: Modifier = Modifier,
    contentInsets: WindowInsets = pixFoldSafeDrawingInsets(),
    onBack: (() -> Unit)? = null,
    /**
     * 执行中(D4b 真实改名)。
     *
     * 为 `true` 时底栏整条换成进度条 —— 与库侧打包页同一形态(`PackPreviewPage`)。
     * 计划已经定稿且正在落地,此时「确认执行」再按一次只会再启一次;
     * 左侧「返回命名结构」也会离开这个目的地,而改名还在跑。
     *
     * 默认 `false` = 模拟执行那条路(既有 UI 测试全走它),行为一行不变。
     */
    executing: Boolean = false,
    /** 执行进度。仅 [executing] 为 true 时渲染。 */
    progress: TaskProgress? = null,
    /** 进度按需读取提供者：传入时仅在进度条叶节点内读取，避免高频刷新重组整页计划表。 */
    progressProvider: (() -> TaskProgress?)? = null,
    /** 请求中断。中断只在**项之间**生效(见 `executeRenamePlanReal`)。 */
    onCancelExecution: () -> Unit = {},
    /** 底栏返回按钮文案覆盖；为 null 时沿用工作流 A 默认文案。 */
    backLabel: String? = null,
    /** 是否显示底部 [PageActionBar]；双栏左栏固定主动作时传 false。 */
    showActionBar: Boolean = true,
    /** 可选的随列表滚动收起的顶部内容；非 null 时筛选条随滚动吸顶。 */
    topHeaderContent: (@Composable () -> Unit)? = null,
) {
    // 计划是纯函数的结果,但本页**现在会因本地筛选状态而重组** —— 不再每次重组都重算。
    val plan = remember(collections, orders, namingState) {
        buildLibraryRenamePlan(collections, orders, namingState)
    }
    val dangers = organizeDangerActions(cleanEmptyDirs)
    // 要进 semantics{} / 作为参数传给子组件,故先在组合上下文里解析
    val cleanToggleCd = stringResource(R.string.a_plan_clean_empty_cd)
    val resolvedBackLabel = backLabel ?: stringResource(R.string.a_plan_back)
    val backCd = backLabel ?: stringResource(R.string.a_plan_back_cd)
    val confirmCd = stringResource(R.string.a_plan_confirm_cd)

    // 筛选状态是**本页的**显示偏好,不上报(与 NamingPage 同样的状态提升约定)。
    // 默认「全部」—— 计划页的首要用途是「执行前把整份计划看全」(验收第 15 项)。
    var issuesOnly by remember { mutableStateOf(false) }

    // ⚠️ 过滤后**必须保留原始下标**:`planRowTag(index)` 是「计划第几行」的契约,
    // 报告行序也与计划行序对齐(见 `LibraryRenamePlan` KDoc),两者靠同一个序号核对。
    // 若改用「可见序号」,筛掉前几行后报告第 5 行会对到计划第 3 行。
    val shown = plan.ops.withIndex().filter { !issuesOnly || it.value.isSkipped }

    Column(
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(contentInsets)
            .testTag(TAG_A_PLAN_PAGE),
    ) {
        // 筛选条**常驻**(用户裁决 2026-09-26):56 行的计划滚到一半想改筛选时,
        // 不该被迫先滚回顶部。工作台嵌入带顶部滚动区时放入 stickyHeader 避免压在终点切换之上。
        if (topHeaderContent == null) {
            IssueFilterRow(
                issueCount = plan.conflictSkipped,
                issuesOnly = issuesOnly,
                onIssuesOnlyChange = { issuesOnly = it },
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                allTag = TAG_A_PLAN_FILTER_ALL,
                issuesTag = TAG_A_PLAN_FILTER_ISSUES,
            )
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .testTag(TAG_A_PLAN_LIST),
            contentPadding = PaddingValues(bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
        ) {
            if (topHeaderContent != null) {
                item(key = "top-header") {
                    topHeaderContent()
                }
                stickyHeader(key = "filter-row") {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        IssueFilterRow(
                            issueCount = plan.conflictSkipped,
                            issuesOnly = issuesOnly,
                            onIssuesOnlyChange = { issuesOnly = it },
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                            allTag = TAG_A_PLAN_FILTER_ALL,
                            issuesTag = TAG_A_PLAN_FILTER_ISSUES,
                        )
                    }
                }
            }
            item(key = "header") {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    PlanHeader(
                        counts = plan.counts,
                        dangers = dangers.toList(),
                        unit = PlanItemUnit.Image,
                        hasConflictSkips = plan.conflictSkipped > 0,
                    )

                    // ---- 危险动作开关(默认关闭) ----
                    PixFoldSectionCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            FilterChip(
                                selected = cleanEmptyDirs,
                                onClick = { onCleanEmptyDirsChange(!cleanEmptyDirs) },
                                label = {
                                    Text(
                                        stringResource(
                                            if (cleanEmptyDirs) {
                                                R.string.a_plan_clean_empty_on
                                            } else {
                                                R.string.a_plan_clean_empty_off
                                            },
                                        ),
                                    )
                                },
                                modifier = Modifier
                                    .testTag(TAG_A_PLAN_CLEAN_TOGGLE)
                                    .semantics { contentDescription = cleanToggleCd },
                            )
                            Text(
                                text = stringResource(R.string.a_plan_clean_empty_hint),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            if (issuesOnly && shown.isEmpty()) {
                // 筛选结果的空态:必须说清「不是没有计划,而是筛掉了」,
                // 否则用户会以为计划丢了 —— 这正是「空表 = 重置」那类误判的同源风险。
                // 只在**筛选**造成的空表时出现:计划本身为空是另一回事,不该借用这句话。
                item(key = "filter-none") {
                    Text(
                        text = stringResource(R.string.common_filter_none),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .padding(16.dp)
                            .testTag(TAG_A_PLAN_FILTER_NONE),
                    )
                }
            }

            val shownCount = shown.size.coerceAtLeast(1)
            itemsIndexed(shown, key = { _, it -> it.index }) { visibleIndex, indexed ->
                RenamePlanRow(
                    op = indexed.value,
                    index = indexed.index,
                    collectionName = plan.collectionNames[indexed.value.proposal.image.collectionId],
                    visibleIndex = visibleIndex,
                    visibleCount = shownCount,
                )
            }
        }

        // 终局动作常驻底栏(台账 §2):A 侧整库计划 56 行,原先要连滑 8–12 次才够得到,
        // 且未滚到之前按钮根本没被组合。移出 LazyColumn 后与 [TAG_TO_PLAN] 一致。
        // 左 = 退回(返回命名结构),右 = 终局(确认执行)—— 与全站底栏一致(用户 2026-09-25)。
        // `onBack` 为 null 表示本页被单独使用(无多步骤流程),此时左侧为空槽。
        if (showActionBar) {
            if (executing) {
                // 执行期只留进度条 + 行内取消。取消按钮挂在进度条行内由组件自己负责
                // (见 TaskProgressBar 的 KDoc「为什么取消按钮在进度条行内」)。
                RenameProgressBarHost(
                    progress = progress,
                    progressProvider = progressProvider,
                    onCancel = onCancelExecution,
                )
            } else {
                val back = onBack
                PageActionBar(
                    leading = {
                        if (back != null) {
                            FilledTonalButton(
                                onClick = back,
                                shapes = ButtonDefaults.shapes(),
                                contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
                                modifier = Modifier
                                    .testTag(TAG_STEP_BACK)
                                    .semantics { contentDescription = backCd },
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_arrow_back),
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(resolvedBackLabel)
                            }
                        }
                    },
                    trailing = {
                        Button(
                            onClick = onStartConfirm,
                            shapes = ButtonDefaults.shapes(),
                            modifier = Modifier
                                .testTag(TAG_A_PLAN_CONFIRM)
                                .semantics { contentDescription = confirmCd },
                        ) { Text(stringResource(R.string.a_plan_confirm)) }
                    },
                )
            }
        }
    }

    // 确认对话框:严格按领域层给出的序列推进(通用 → 危险)
    val step: ConfirmStep? = flow.currentStep
    if (step != null) {
        ConfirmDialog(
            step = step,
            stepIndex = flow.stepIndex,
            totalSteps = flow.totalSteps,
            onConfirm = onConfirmStep,
            onCancel = onCancelConfirm,
        )
    }
}

@Composable
private fun RenameProgressBarHost(
    progress: TaskProgress?,
    progressProvider: (() -> TaskProgress?)?,
    onCancel: () -> Unit,
) {
    TaskProgressBar(
        progress = progressProvider?.invoke() ?: progress ?: TaskProgress(total = 0),
        onCancel = onCancel,
    )
}

@Composable
private fun RenamePlanRow(
    op: RenameOp,
    index: Int,
    collectionName: String?,
    visibleIndex: Int,
    visibleCount: Int,
) {
    // `reason` 是领域层的 `Msg`(语言无关),在此现场解析
    val reason = textOfOrNull(op.reason)
    PixFoldSegmentedItem(
        shapes = ListItemDefaults.segmentedShapes(index = visibleIndex, count = visibleCount),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .testTag(planRowTag(index)),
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
                    text = "${collectionName ?: ""} · ${op.proposal.image.relPath}",
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = when (op.status) {
                        OpStatus.Skipped -> MaterialTheme.colorScheme.error
                        OpStatus.Unchanged, OpStatus.Ok -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.weight(1f),
                )
                PixFoldStatusPill(
                    text = when (op.status) {
                        OpStatus.Skipped -> stringResource(R.string.a_plan_status_skip)
                        OpStatus.Unchanged -> stringResource(R.string.domain_op_status_unchanged)
                        OpStatus.Ok -> stringResource(R.string.a_plan_status_rename)
                    },
                    containerColor = when (op.status) {
                        OpStatus.Skipped -> MaterialTheme.colorScheme.errorContainer
                        OpStatus.Unchanged -> MaterialTheme.colorScheme.secondaryContainer
                        OpStatus.Ok -> MaterialTheme.colorScheme.primaryContainer
                    },
                    contentColor = when (op.status) {
                        OpStatus.Skipped -> MaterialTheme.colorScheme.onErrorContainer
                        OpStatus.Unchanged -> MaterialTheme.colorScheme.onSecondaryContainer
                        OpStatus.Ok -> MaterialTheme.colorScheme.onPrimaryContainer
                    },
                    iconRes = when (op.status) {
                        OpStatus.Skipped -> R.drawable.ic_forbidden
                        OpStatus.Unchanged -> null
                        OpStatus.Ok -> R.drawable.ic_check
                    },
                )
            }
            Text(
                text = "→ ${op.finalName}",
                style = MaterialTheme.typography.bodyMedium,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .semantics(mergeDescendants = true) {}
                    .testTag(planLineTag(index, 0)),
            )
            if (op.isSkipped && reason != null) {
                // 原 `a_plan_skip_reason`(⛔ + 裸占位符)已整键删除 —— 去前缀后它不承载文案。
                // 禁止语义改由 `ic_forbidden` 承担;tag 留在 `Text` 上(经 `textModifier`),
                // 因为 `PlanUiTest` 只按 tag 断言"显示",而 `Row` 上挂 tag 也可,但 `Text` 上更稳。
                WarnLine(
                    icon = R.drawable.ic_forbidden,
                    text = reason,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier
                        .semantics(mergeDescendants = true) {}
                        .testTag(planSkipTag(index)),
                )
            }
        }
    }
}
