package com.cyanix.pixfold.ui.plan

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.RoundedPolygon
import com.cyanix.pixfold.R
import com.cyanix.pixfold.domain.plan.ExecEntry
import com.cyanix.pixfold.domain.plan.ExecOutcome
import com.cyanix.pixfold.domain.plan.ExecutionReport
import com.cyanix.pixfold.domain.plan.UndoScope
import com.cyanix.pixfold.domain.text.Msg
import com.cyanix.pixfold.domain.text.TextKey
import com.cyanix.pixfold.ui.components.IssueFilterRow
import com.cyanix.pixfold.ui.components.PageActionBar
import com.cyanix.pixfold.ui.components.PixFoldDialogShell
import com.cyanix.pixfold.ui.components.PixFoldSectionCard
import com.cyanix.pixfold.ui.components.PixFoldSegmentedItem
import com.cyanix.pixfold.ui.components.PixFoldShapeBadge
import com.cyanix.pixfold.ui.components.PixFoldStatusPill
import com.cyanix.pixfold.ui.text.textOf
import com.cyanix.pixfold.ui.text.textOfOrNull
import com.cyanix.pixfold.ui.text.warnIcon
import com.cyanix.pixfold.ui.theme.dangerActionButtonColors
import com.cyanix.pixfold.ui.theme.dangerOutlineBorder
import com.cyanix.pixfold.ui.theme.dangerOutlineButtonColors
import com.cyanix.pixfold.ui.theme.pixFoldSurfaceBorder
import com.cyanix.pixfold.ui.theme.pixFoldSafeDrawingInsets

const val TAG_REPORT_PAGE = "report-page"
const val TAG_REPORT_LIST = "report-list"
const val TAG_REPORT_SUMMARY = "report-summary"
const val TAG_REPORT_UNDO = "report-undo"
const val TAG_REPORT_DONE = "report-done"
const val TAG_REPORT_UNDO_MESSAGE = "report-undo-message"
const val TAG_REPORT_EMPTY = "report-empty"
const val TAG_REPORT_FILTER_ALL = "report-filter-all"
const val TAG_REPORT_FILTER_ISSUES = "report-filter-issues"
const val TAG_REPORT_FILTER_NONE = "report-filter-none"
const val TAG_UNDO_SCOPE_DIALOG = "undo-scope-dialog"
const val TAG_UNDO_SCOPE_HERO_BADGE = "undo-scope-hero-badge"
const val TAG_UNDO_SCOPE_THIS_RUN = "undo-scope-this-run"
const val TAG_UNDO_SCOPE_EVERYTHING = "undo-scope-everything"
const val TAG_UNDO_SCOPE_CANCEL = "undo-scope-cancel"

/** 同名无变动跳过项（`OpStatus.Unchanged`）不算报告问题，与计划页 `仅问题` 口径一致。 */
internal fun ExecEntry.isReportIssue(): Boolean =
    outcome == ExecOutcome.Failed ||
        (outcome == ExecOutcome.Skipped && reason?.key != TextKey.OpStatusUnchanged)

/** 报告里第 i 行的 testTag。 */
fun reportRowTag(index: Int) = "report-row-$index"

/** 报告行的结果标签 testTag。 */
fun reportOutcomeTag(index: Int) = "report-row-$index-outcome"

/**
 * 执行报告页(验收第 17 项:成功 / 跳过 / 失败 + **撤销入口**)。
 *
 * 三类结果**各自带原因**;撤销入口在无可撤销项时**禁用**并有说明 ——
 * 不显示一个点了没反应的假按钮(P4/P5 的一贯做法)。
 *
 * 撤销是 mock(规格 §9.2),界面必须**如实**说明,不能显示"已撤销"这种
 * D1 做不到的结论。
 *
 * ## 撤销前先问范围(用户 2026-10-04,m04079 第③项)
 *
 * 一次成功的执行可能是**新建**,也可能是**覆盖掉用户原本已存在的文件**。
 * 后者删掉就等于把用户原有的内容一并抹掉(已被覆盖,找不回来),所以
 * [ExecutionReport.needsUndoWarning] 为真时,点「撤销」**不直接执行**,
 * 而是先弹 [UndoScopeDialog] 让用户选范围:
 *
 *  - **安全档**「仅撤销本次生成的」→ [UndoScope.ThisRun](默认,也不删覆盖项);
 *  - **危险档**「全部删除(含被覆盖的)」→ [UndoScope.Everything];
 *  - **取消** → 关掉对话框,什么都不做。
 *
 * 没有覆盖项时**不弹**:两种范围的结果逐字相同,弹框只是多一次无谓点击。
 *
 * ## 为什么 [onUndoScope] 必须带 [UndoScope] 参数
 *
 * 用户选的档位**必须**传到领域层。若这里仍收 `() -> Unit`,界面就能让用户确认
 * "全部删除"而调用方照旧按安全档回滚 —— 警告弹了、选择也做了,结果什么都没变,
 * 那比不弹更糟(用户以为自己授权了删除)。故形参显式带上范围,**没有默认值**:
 * 每个调用点都得表态,不存在"忘了传就静默走安全档"的路径。
 */
@Composable
fun ExecutionReportPage(
    report: ExecutionReport,
    undoMessage: Msg?,
    onUndoScope: (UndoScope) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    contentInsets: WindowInsets = pixFoldSafeDrawingInsets(),
    /**
     * 撤销正在执行（D4b）。
     *
     * 撤销是**一次文件操作序列** —— 120 项就是 120 次 Binder 往返，跑在
     * `Dispatchers.IO` 上。这段时间里按钮若仍可点，用户会以为没反应而连点：
     * 每次都派发一整轮撤销。故执行期间禁用，并把按钮文案换成「撤销中…」。
     *
     * 默认 `false` = 模拟路径（既有 UI 测试全走它），行为一行不变。
     */
    undoing: Boolean = false,
    /** 允许调用方在业务上禁用撤销（如活动记录已撤销或元数据就地更新不可逆）。 */
    undoEnabled: Boolean = report.canUndo,
    /** 允许调用方覆盖报告主标题（如「更新元数据报告」）。 */
    titleOverride: String? = null,
    /** 是否显示底部 [PageActionBar]；双栏左栏固定主动作时传 false。 */
    showActionBar: Boolean = true,
    /** 是否显示「完成」按钮；双栏详情常驻右侧（如活动中心）时传 false，避免无意义的空退出按钮。 */
    showDoneButton: Boolean = true,
    /** 可选的随列表滚动收起的顶部内容；非 null 时汇总卡与筛选条并入滚动流（筛选条吸顶）。 */
    topHeaderContent: (@Composable () -> Unit)? = null,
) {
    // 筛选状态是**本页的**显示偏好。默认「全部」是硬约束而不是口味:
    // 报告是「刚才到底跑了什么」的凭证,默认收窄会让用户以为成功项根本没执行
    // (验收第 17 项要的是"成功/跳过/失败三类都看得见")。
    var issuesOnly by remember { mutableStateOf(false) }

    // 撤销范围警告是否正开着。用 `remember` 持有:它是纯显示状态,
    // 对话框关掉就该复位(不跨报告残留)。
    var scopeDialogOpen by remember { mutableStateOf(false) }

    // 台账 §3:56 行的报告里通常只有少数是「跳过/失败」,却要滚完全部。
    // 成功项与同名无变动项（保持原样）无需逐条核对,所以「仅问题」排除二者。
    val issueCount = report.entries.count { it.isReportIssue() }

    // ⚠️ 过滤后**必须保留原始下标**:报告 KDoc 明示 entries 顺序 = 计划顺序,
    // 「报告第 3 行」要能与「计划第 3 行」对得上。用 `withIndex()` 存原始下标,
    // 只把可见序号当渲染顺序,两者不能混。
    val shown = report.entries.withIndex().filter { !issuesOnly || it.value.isReportIssue() }

    Column(
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(contentInsets)
            .testTag(TAG_REPORT_PAGE),
    ) {
        if (topHeaderContent == null) {
            ReportSummaryCard(report = report, titleOverride = titleOverride)

            // 筛选条常驻(与计划页同一形态):报告 56 行,滚到一半想改筛选不该被迫滚回顶部。
            if (report.entries.isNotEmpty()) {
                IssueFilterRow(
                    issueCount = issueCount,
                    issuesOnly = issuesOnly,
                    onIssuesOnlyChange = { issuesOnly = it },
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                    allTag = TAG_REPORT_FILTER_ALL,
                    issuesTag = TAG_REPORT_FILTER_ISSUES,
                )
            }
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .testTag(TAG_REPORT_LIST),
            contentPadding = PaddingValues(top = 4.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
        ) {
            if (topHeaderContent != null) {
                item(key = "top-header") {
                    topHeaderContent()
                }
                item(key = "report-summary") {
                    ReportSummaryCard(report = report, titleOverride = titleOverride)
                }
                if (report.entries.isNotEmpty()) {
                    stickyHeader(key = "report-filter") {
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            IssueFilterRow(
                                issueCount = issueCount,
                                issuesOnly = issuesOnly,
                                onIssuesOnlyChange = { issuesOnly = it },
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                                allTag = TAG_REPORT_FILTER_ALL,
                                issuesTag = TAG_REPORT_FILTER_ISSUES,
                            )
                        }
                    }
                }
            }
            if (report.entries.isEmpty()) {
                item(key = "report-empty") {
                    ReportEmptyState()
                }
            } else if (issuesOnly && shown.isEmpty()) {
                // 全绿时点「仅问题」会得到空列表。必须说清是**筛空了**而不是报告丢了。
                item(key = "filter-none") {
                    ReportFilterNoneState()
                }
            }
            val shownCount = shown.size.coerceAtLeast(1)
            itemsIndexed(shown, key = { _, it -> it.index }) { visibleIndex, indexed ->
                ReportRow(
                    entry = indexed.value,
                    index = indexed.index,
                    visibleIndex = visibleIndex,
                    visibleCount = shownCount,
                )
            }
        }

        // 终局动作常驻底栏(A 侧整库报告有 56 行,原先要滚到底才够得到撤销入口)。
        // 左 = 退回(撤销本次执行),右 = 推进(完成)—— 与全站底栏一致(用户 2026-09-25)。
        if (showActionBar) {
            PageActionBar(
                leading = {
                    // ⚠️ 无障碍文案必须在 `semantics {}` **外面**解析(那个 lambda 不是 `@Composable`)。
                    val undoLabel = stringResource(R.string.report_undo)
                    // 撤销是**破坏性 / 回退类**动作,用「危险动作」配色着底
                    // (用户 2026-09-25:「步骤3的撤销按钮背景改红色」;
                    //  2026-09-25 收紧为「表示这是个危险性质的按钮」)。
                    // 深浅两种模式要取 error 族的**不同档位**:浅色 `error`(#B3261E 深红)、
                    // 深色 `errorContainer`(#8C1D18 深红)—— 深色的 `error` 是 #F2B8B5 淡粉,
                    // 当底色不像危险动作。完整理由见 `dangerActionButtonColors()` 的 KDoc。
                    Button(
                        onClick = {
                            // 有覆盖项 ⇒ 先问范围,不直接执行(用户 m04079 第③项)。
                            if (report.needsUndoWarning) scopeDialogOpen = true else onUndoScope(UndoScope.ThisRun)
                        },
                        shapes = ButtonDefaults.shapes(),
                        enabled = undoEnabled && !undoing,
                        colors = dangerActionButtonColors(),
                        modifier = Modifier
                            .testTag(TAG_REPORT_UNDO)
                            .semantics { contentDescription = undoLabel },
                    ) {
                        Text(
                            if (undoing) stringResource(R.string.report_undoing) else undoLabel,
                        )
                    }
                },
                trailing = {
                    if (showDoneButton) {
                        val done = stringResource(R.string.report_done)
                        Button(
                            onClick = onDone,
                            shapes = ButtonDefaults.shapes(),
                            modifier = Modifier
                                .testTag(TAG_REPORT_DONE)
                                .semantics { contentDescription = done },
                        ) { Text(done) }
                    }
                },
                extraContent = {
                    if (!undoEnabled && !report.canUndo) {
                        Text(
                            text = stringResource(R.string.report_nothing_to_undo),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    textOfOrNull(undoMessage)?.let { message ->
                        Text(
                            text = message,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.testTag(TAG_REPORT_UNDO_MESSAGE),
                        )
                    }
                },
            )
        }
    }

    if (scopeDialogOpen) {
        UndoScopeDialog(
            overwrittenCount = report.overwrittenCount,
            onChoose = { scope ->
                scopeDialogOpen = false
                // ⚠️ 选了危险档就必须让调用方**知道**选了它 —— 否则界面上让用户
                // 确认了"全部删除",实际回滚的仍是安全档那一份,等于白警告一场。
                onUndoScope(scope)
            },
            onCancel = { scopeDialogOpen = false },
        )
    }
}

@Composable
private fun ReportSummaryCard(
    report: ExecutionReport,
    titleOverride: String? = null,
) {
    PixFoldSectionCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentPadding = PaddingValues(14.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = titleOverride ?: textOf(report.kind.titleKey),
                style = MaterialTheme.typography.titleLargeEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = textOf(report.summary),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag(TAG_REPORT_SUMMARY),
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                PixFoldStatusPill(
                    text = "${textOf(ExecOutcome.Succeeded.textKey)} ${report.succeededCount}",
                    containerColor = if (report.succeededCount > 0) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHighest
                    },
                    contentColor = if (report.succeededCount > 0) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    iconRes = if (report.succeededCount > 0) R.drawable.ic_check else null,
                    border = if (report.succeededCount == 0) pixFoldSurfaceBorder() else null,
                )
                PixFoldStatusPill(
                    text = "${textOf(ExecOutcome.Skipped.textKey)} ${report.skippedCount}",
                    containerColor = if (report.skippedCount > 0) {
                        MaterialTheme.colorScheme.secondaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHighest
                    },
                    contentColor = if (report.skippedCount > 0) {
                        MaterialTheme.colorScheme.onSecondaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    iconRes = if (report.skippedCount > 0) R.drawable.ic_forbidden else null,
                    border = if (report.skippedCount == 0) pixFoldSurfaceBorder() else null,
                )
                PixFoldStatusPill(
                    text = "${textOf(ExecOutcome.Failed.textKey)} ${report.failedCount}",
                    containerColor = if (report.failedCount > 0) {
                        MaterialTheme.colorScheme.errorContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHighest
                    },
                    contentColor = if (report.failedCount > 0) {
                        MaterialTheme.colorScheme.onErrorContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    iconRes = if (report.failedCount > 0) R.drawable.ic_warning_triangle else null,
                    border = if (report.failedCount == 0) pixFoldSurfaceBorder() else null,
                )
            }
        }
    }
}

/**
 * 撤销范围警告(用户 m04079 第③项)。
 *
 * 「警告 + 三选一 + 按钮颜色区分 + 取消放最后」这四条都是用户明说的,逐条对应:
 *
 *  1. **警告**:标题带警示图标、正文说清"覆盖掉的内容已经找不回来了";
 *  2. **三选一**:两个可执行档 + 取消,没有第四条路;
 *  3. **颜色区分**:两档都是**破坏性**动作,但删得多少不同 ⇒ 用**视觉重量**分级
 *     (O1,2026-10-07 用户「o1o2都要」):
 *     危险档(连用户原有的也删)= [dangerActionButtonColors] 深红**填充**;
 *     安全档(只删本次产物)= [OutlinedButton] + 红**描边**、底色透明;
 *     取消 = [TextButton](无底色、无描边)。三档重量递减,一眼能分;
 *  4. **取消在最后**:按钮顺序 = 安全档 → 危险档 → 取消。
 *
 * 为什么危险档排在安全档**后面**却仍在取消**前面**:两档都是"会删东西"的动作,
 * 按危险程度递增排列(删本次产物 → 连用户原有的也删),最后才是非动作的取消。
 *
 * ⚠️ 两档为什么不用**两个不同的红色角色**(如台账 O1 举例的 `error`/`errorContainer`)?
 * 因为 M3 的 error 族**按模式反转**(见 [dangerActionButtonColors] 的 KDoc):
 * 换角色会得到一个随深浅模式**互换**的分级,而且每个模式下总有一档是**淡粉**
 * (`#F9DEDC`/`#F2B8B5`)—— 恰恰是"不像危险动作"的颜色。故两档同用红色系,
 * 只改**填充 / 描边 / 无**这三种视觉重量。
 *
 * ⚠️ 两个 Button 用的是 `AlertDialog` 的 `confirmButton` / `dismissButton` 槽位吗?
 * **不是**。Material3 的 `AlertDialog` 只有这两个槽位,摆不下三个同级按钮,
 * 且槽位位置会随平台排版改变"取消在最后"这条明说的要求。
 *
 * 外观与模糊仍由 [PixFoldDialogShell] 提供(全站唯一来源),这里只把按钮区
 * 换成竖排 —— 这正是该 Shell 把 `buttons` 设计成任意槽的原因。
 */
@Composable
internal fun UndoScopeDialog(
    overwrittenCount: Int,
    onChoose: (UndoScope) -> Unit,
    onCancel: () -> Unit,
) {
    // ⚠️ 文案一律在 `Dialog` 的 lambda **外面**解析(理由同 `semantics {}`:
    // 那些 lambda 不是 `@Composable`,里面调 `stringResource` 编译失败)。
    val title = stringResource(R.string.report_undo_warning_title)
    val body = pluralStringResource(
        R.plurals.report_undo_warning_body,
        overwrittenCount,
        overwrittenCount,
    )
    val thisRun = stringResource(R.string.report_undo_this_run)
    val everything = stringResource(R.string.report_undo_everything)
    val cancel = stringResource(R.string.common_cancel)

    // 统一弹窗效果（2026-10-20 用户要求「所有弹窗都是这个效果」）。
    // 外观 / 模糊 / 内边距 / 标题间距全由 `PixFoldDialogShell` 提供 ——
    // 本处只决定**按钮怎么摆**：三颗全宽竖排，顺序即语义。
    PixFoldDialogShell(
        onDismissRequest = onCancel,
        tag = TAG_UNDO_SCOPE_DIALOG,
        heroBadge = { UndoScopeHeroBadge() },
        title = {
            // 警示由居中的 M3E SoftBurst 徽章承载，标题保持干净居中的 headlineSmallEmphasized；
            // `Text` 节点本身仍只含标题文本，`UndoScopeDialogTest` 的 `onNodeWithText` 不受影响。
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmallEmphasized.copy(
                    lineBreak = LineBreak.Heading,
                ),
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        buttons = {
            // 顺序即语义:安全 → 危险 → 取消(用户明说"取消放到最后边")。
            // 安全档只删**本次产物**,故用描边(透明底)而非填充 —— 与危险档分级(O1)。
            OutlinedButton(
                onClick = { onChoose(UndoScope.ThisRun) },
                shapes = ButtonDefaults.shapes(),
                colors = dangerOutlineButtonColors(),
                border = dangerOutlineBorder(),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(TAG_UNDO_SCOPE_THIS_RUN)
                    .semantics { contentDescription = thisRun },
            ) { Text(thisRun) }
            Spacer(Modifier.height(6.dp))
            Button(
                onClick = { onChoose(UndoScope.Everything) },
                shapes = ButtonDefaults.shapes(),
                colors = dangerActionButtonColors(),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(TAG_UNDO_SCOPE_EVERYTHING)
                    .semantics { contentDescription = everything },
            ) { Text(everything) }
            Spacer(Modifier.height(4.dp))
            TextButton(
                onClick = onCancel,
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(TAG_UNDO_SCOPE_CANCEL)
                    .semantics { contentDescription = cancel },
            ) { Text(cancel) }
        },
    ) {
        Text(
            text = body,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ReportEmptyState() {
    ReportEmptyPlaceholder(
        polygon = MaterialShapes.Arch,
        iconRes = R.drawable.ic_description,
        containerColor = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        message = stringResource(R.string.report_empty),
        textTag = TAG_REPORT_EMPTY,
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ReportFilterNoneState() {
    ReportEmptyPlaceholder(
        polygon = MaterialShapes.Cookie9Sided,
        iconRes = R.drawable.ic_check,
        containerColor = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        message = stringResource(R.string.common_filter_none),
        textTag = TAG_REPORT_FILTER_NONE,
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ReportEmptyPlaceholder(
    polygon: RoundedPolygon,
    @DrawableRes iconRes: Int,
    containerColor: Color,
    contentColor: Color,
    message: String,
    textTag: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        PixFoldShapeBadge(
            polygon = polygon,
            containerColor = containerColor,
            contentColor = contentColor,
            iconRes = iconRes,
            size = 48.dp,
            iconSize = 24.dp,
        )
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.testTag(textTag),
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun UndoScopeHeroBadge() {
    PixFoldShapeBadge(
        polygon = MaterialShapes.SoftBurst,
        containerColor = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        iconRes = warnIcon(R.string.report_undo_warning_title) ?: R.drawable.ic_warning_triangle,
        size = 56.dp,
        iconSize = 28.dp,
        modifier = Modifier.testTag(TAG_UNDO_SCOPE_HERO_BADGE),
    )
}

@Composable
private fun ReportRow(
    entry: ExecEntry,
    index: Int,
    visibleIndex: Int,
    visibleCount: Int,
) {
    // ⚠️ `semantics {}` 的 lambda 不是 `@Composable`,故无障碍文案必须在外面取好。
    val outcomeCd = stringResource(R.string.report_outcome_cd, textOf(entry.outcome.textKey))
    val (pillContainer, pillContent, pillIcon) = when (entry.outcome) {
        ExecOutcome.Succeeded -> Triple(
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer,
            R.drawable.ic_check,
        )
        ExecOutcome.Skipped -> Triple(
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.onSecondaryContainer,
            R.drawable.ic_forbidden,
        )
        ExecOutcome.Failed -> Triple(
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer,
            R.drawable.ic_warning_triangle,
        )
    }
    PixFoldSegmentedItem(
        shapes = ListItemDefaults.segmentedShapes(index = visibleIndex, count = visibleCount),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .testTag(reportRowTag(index)),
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
                PixFoldStatusPill(
                    text = textOf(entry.outcome.textKey),
                    containerColor = pillContainer,
                    contentColor = pillContent,
                    iconRes = pillIcon,
                    modifier = Modifier
                        .semantics(mergeDescendants = true) { contentDescription = outcomeCd }
                        .testTag(reportOutcomeTag(index)),
                )
                Text(
                    text = entry.label,
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
            }
            textOfOrNull(entry.reason)?.let { reason ->
                Text(
                    text = stringResource(R.string.report_reason, reason),
                    style = MaterialTheme.typography.labelSmall,
                    color = outcomeColor(entry.outcome),
                )
            }
            if (entry.createdPath != null) {
                Text(
                    text = "→ ${entry.createdPath}",
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun outcomeColor(outcome: ExecOutcome) = when (outcome) {
    ExecOutcome.Succeeded -> MaterialTheme.colorScheme.primary
    ExecOutcome.Skipped -> MaterialTheme.colorScheme.onSurfaceVariant
    ExecOutcome.Failed -> MaterialTheme.colorScheme.error
}
