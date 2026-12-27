package com.cyanix.pixfold.ui.bench

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cyanix.pixfold.R
import com.cyanix.pixfold.domain.bench.ActivityKind
import com.cyanix.pixfold.domain.bench.InMemoryNamingTemplateStore
import com.cyanix.pixfold.domain.bench.NamingTemplate
import com.cyanix.pixfold.domain.bench.NamingTemplateStore
import com.cyanix.pixfold.domain.bench.RenameScope
import com.cyanix.pixfold.domain.bench.applyNamingTemplate
import com.cyanix.pixfold.domain.bench.createUserNamingTemplate
import com.cyanix.pixfold.domain.bench.deleteUserTemplate
import com.cyanix.pixfold.domain.bench.evaluateBatchRenameDesk
import com.cyanix.pixfold.domain.bench.isRenameRuleModified
import com.cyanix.pixfold.domain.bench.markTemplateUsed
import com.cyanix.pixfold.domain.bench.resetNamingRule
import com.cyanix.pixfold.domain.bench.toggleTemplateFavorite
import com.cyanix.pixfold.domain.model.ImageCollection
import com.cyanix.pixfold.domain.model.NamingState
import com.cyanix.pixfold.domain.model.SortRule
import com.cyanix.pixfold.domain.model.defaultRule
import com.cyanix.pixfold.domain.model.effectiveScheme
import com.cyanix.pixfold.domain.naming.clearOverride
import com.cyanix.pixfold.domain.naming.namingSummaryLine
import com.cyanix.pixfold.domain.naming.setOverride
import com.cyanix.pixfold.domain.organize.OrganizeState
import com.cyanix.pixfold.domain.organize.applyRuleToCollection
import com.cyanix.pixfold.domain.plan.ConfirmFlowState
import com.cyanix.pixfold.domain.plan.ExecutionReport
import com.cyanix.pixfold.domain.plan.RenameActions
import com.cyanix.pixfold.domain.plan.UndoActions
import com.cyanix.pixfold.domain.plan.buildConfirmSequence
import com.cyanix.pixfold.domain.plan.buildLibraryRenamePlan
import com.cyanix.pixfold.domain.plan.cancel
import com.cyanix.pixfold.domain.plan.confirmCurrent
import com.cyanix.pixfold.domain.plan.executeRenamePlan
import com.cyanix.pixfold.domain.plan.executeRenamePlanReal
import com.cyanix.pixfold.domain.plan.organizeDangerActions
import com.cyanix.pixfold.domain.plan.performUndo
import com.cyanix.pixfold.domain.plan.performUndoReal
import com.cyanix.pixfold.domain.plan.renameSummaryLines
import com.cyanix.pixfold.domain.plan.startConfirmFlow
import com.cyanix.pixfold.domain.plan.undoRecordOf
import com.cyanix.pixfold.domain.sort.pageOrderOf
import com.cyanix.pixfold.domain.task.CancellationToken
import com.cyanix.pixfold.domain.task.TaskProgress
import com.cyanix.pixfold.domain.text.Msg
import com.cyanix.pixfold.ui.components.BottomUpSheet
import com.cyanix.pixfold.ui.components.IssueFilterRow
import com.cyanix.pixfold.ui.components.PageActionBar
import com.cyanix.pixfold.ui.components.PixFoldSectionCard
import com.cyanix.pixfold.ui.components.PixFoldSegmentedItem
import com.cyanix.pixfold.ui.organize.ProposalRow
import com.cyanix.pixfold.ui.organize.RenamePlanPage
import com.cyanix.pixfold.ui.organize.SchemeEditor
import com.cyanix.pixfold.ui.organize.SortRuleEditor
import com.cyanix.pixfold.ui.organize.TAG_SCHEME_BAR
import com.cyanix.pixfold.ui.organize.TAG_SCHEME_TOGGLE
import com.cyanix.pixfold.ui.plan.ExecutionReportPage
import com.cyanix.pixfold.ui.task.withCancellationToken
import com.cyanix.pixfold.ui.text.textOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

const val TAG_RENAME_DESK_ROOT = "rename-desk-root"
const val TAG_RENAME_DESK_TEMPLATES = "rename-desk-templates"
const val TAG_RENAME_DESK_RESET = "rename-desk-reset"
const val TAG_RENAME_DESK_SCOPE = "rename-desk-scope"
const val TAG_RENAME_DESK_SORT = "rename-desk-sort"
const val TAG_RENAME_DESK_STATUS = "rename-desk-status"
const val TAG_RENAME_DESK_FILTER_ALL = "rename-desk-filter-all"
const val TAG_RENAME_DESK_FILTER_ISSUES = "rename-desk-filter-issues"
const val TAG_RENAME_DESK_PREVIEW = "rename-desk-preview"
const val TAG_RENAME_DESK_ZERO_STATE = "rename-desk-zero-state"
const val TAG_RENAME_DESK_LIST = "rename-desk-list"

const val TAG_TEMPLATE_SHEET = "template-sheet"
const val TAG_TEMPLATE_SAVE_CURRENT = "template-save-current"
const val TAG_TEMPLATE_SAVE_INPUT = "template-save-input"
const val TAG_TEMPLATE_SAVE_CONFIRM = "template-save-confirm"

fun templateRowTag(id: String) = "template-row-$id"
fun templateFavTag(id: String) = "template-fav-$id"
fun templateDeleteTag(id: String) = "template-delete-$id"

/**
 * S5 批量改名规则台（规格 §4.5）：一屏承载 `范围 / 排序 / 规则 / 模板 / 实时预览 / 预览变更`。
 *
 * - 模板只存规则不存数据（`rootDirName` 强制置空）；
 * - 复用 [SortRuleEditor]、[SchemeSummaryBar]、[SchemeEditor]、[ProposalRow]、[RenamePlanPage] 与 [ExecutionReportPage]。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun BatchRenameScreen(
    allFolderCollections: List<ImageCollection>,
    initialCollectionIds: List<String>,
    rootPath: String,
    organizeState: OrganizeState,
    onOrganizeStateChange: (OrganizeState) -> Unit,
    namingState: NamingState,
    onNamingStateChange: (NamingState) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    templateStore: NamingTemplateStore? = null,
    renameActions: RenameActions? = null,
    undoActions: UndoActions? = null,
    onOpenInFileManager: (() -> Boolean)? = null,
    onWorkspaceMutated: () -> Unit = {},
    onActivityRecorded: (ActivityKind, ExecutionReport) -> Unit = { _, _ -> },
    initialTemplateSheetOpen: Boolean = false,
    contentInsets: WindowInsets = WindowInsets.safeDrawing,
) {
    val folderCollections = remember(allFolderCollections) {
        allFolderCollections.filterNot { it.isArchive }
    }
    val initialScopedIds = remember(initialCollectionIds, folderCollections) {
        val valid = folderCollections.mapTo(HashSet()) { it.id }
        val picked = initialCollectionIds.filter { it in valid }
        picked.ifEmpty { folderCollections.map { it.id } }
    }
    var scopeState by remember(initialScopedIds) {
        mutableStateOf<RenameScope>(
            if (initialScopedIds.size == 1) {
                RenameScope.SingleCollection(initialScopedIds.single())
            } else {
                RenameScope.MultiCollections(initialScopedIds)
            },
        )
    }
    val effectiveStore = remember(templateStore) { templateStore ?: InMemoryNamingTemplateStore() }
    var userTemplates by remember(effectiveStore) { mutableStateOf(effectiveStore.loadUserTemplates()) }

    var schemeSheetOpen by remember { mutableStateOf(false) }
    var sortSheetOpen by remember { mutableStateOf(false) }
    var templateSheetOpen by remember { mutableStateOf(initialTemplateSheetOpen) }
    var scopeMenuExpanded by remember { mutableStateOf(false) }
    var issuesOnly by remember { mutableStateOf(false) }
    var editingItemId by remember { mutableStateOf<String?>(null) }
    var statusNotice by remember { mutableStateOf<String?>(null) }

    // 计划与执行态
    var planMode by remember { mutableStateOf(false) }
    var cleanEmptyDirs by remember { mutableStateOf(false) }
    var confirmFlow by remember { mutableStateOf(ConfirmFlowState()) }
    var report by remember { mutableStateOf<ExecutionReport?>(null) }
    var undoMessage by remember { mutableStateOf<Msg?>(null) }
    var openFileManagerFailed by remember(report) { mutableStateOf(false) }
    var executing by remember { mutableStateOf(false) }
    var undoing by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf<TaskProgress?>(null) }
    var cancelToken by remember { mutableStateOf<CancellationToken?>(null) }

    val coroutineScope = rememberCoroutineScope()
    val summary = remember(folderCollections, scopeState, organizeState, namingState) {
        evaluateBatchRenameDesk(folderCollections, scopeState, organizeState, namingState)
    }
    val primaryCollection = summary.targetCollections.firstOrNull()
    val effectiveSample = remember(namingState, primaryCollection) {
        primaryCollection?.let { effectiveScheme(namingState, it) } ?: namingState.scheme
    }
    val activeSortRule = remember(primaryCollection, organizeState) {
        primaryCollection?.let { organizeState.effectiveRule(it.id) } ?: organizeState.batchRule
    }
    val ruleModified = remember(namingState, activeSortRule) {
        isRenameRuleModified(namingState, activeSortRule)
    }

    val appliedTemplateFmt = stringResource(R.string.rename_desk_applied_template)
    val savedTemplateFmt = stringResource(R.string.rename_desk_saved_template)
    val resetDoneText = stringResource(R.string.rename_desk_reset_done)

    BackHandler(enabled = report != null || planMode) {
        if (report != null) {
            report = null
            undoMessage = null
            openFileManagerFailed = false
            planMode = false
        } else {
            planMode = false
        }
    }

    fun updateTemplates(next: List<NamingTemplate>) {
        userTemplates = next
        effectiveStore.saveUserTemplates(next)
    }

    fun applySortRule(nextRule: SortRule) {
        val anchorId = primaryCollection?.id ?: return
        onOrganizeStateChange(applyRuleToCollection(organizeState, anchorId, nextRule))
    }

    fun resetRule() {
        onNamingStateChange(resetNamingRule(namingState, summary.targetCollections))
        applySortRule(defaultRule())
        statusNotice = resetDoneText
    }

    Surface(
        modifier = modifier
            .fillMaxSize()
            .testTag(TAG_RENAME_DESK_ROOT),
        color = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(contentInsets),
        ) {
            if (summary.targetCollections.isEmpty()) {
                BookplateTopBar(
                    title = stringResource(R.string.rename_desk_title, 0),
                    onBack = onBack,
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 16.dp),
                ) {
                    QuietSection {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = stringResource(R.string.rename_desk_empty_title),
                                style = MaterialTheme.typography.titleMediumEmphasized,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = stringResource(R.string.rename_desk_empty_body),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                return@Column
            }

            val currentReport = report
            if (currentReport != null) {
                BookplateTopBar(
                    title = stringResource(R.string.rename_desk_title, summary.totalCount),
                    onBack = {
                        report = null
                        undoMessage = null
                        openFileManagerFailed = false
                        planMode = false
                    },
                )
                var renameUndone by remember(currentReport) { mutableStateOf(false) }
                ExecutionReportPage(
                    report = currentReport,
                    undoMessage = undoMessage,
                    undoing = undoing,
                    undoEnabled = currentReport.canUndo && !renameUndone,
                    contentInsets = WindowInsets(0),
                    topHeaderContent = {
                        FolderResultBanner(
                            succeededCount = currentReport.succeededCount,
                            rootPath = rootPath,
                            openFileManagerFailed = openFileManagerFailed,
                            onOpenInFileManager = {
                                val opened = onOpenInFileManager?.invoke() ?: false
                                openFileManagerFailed = !opened
                            },
                            onBackToPages = {
                                report = null
                                undoMessage = null
                                openFileManagerFailed = false
                                planMode = false
                            },
                        )
                    },
                    onUndoScope = { undoScope ->
                        val record = undoRecordOf(currentReport, undoScope)
                        val platformUndo = undoActions
                        if (platformUndo != null) {
                            val undoToken = CancellationToken()
                            undoing = true
                            coroutineScope.launch {
                                try {
                                    val applied = withCancellationToken(undoToken) {
                                        withContext(Dispatchers.IO) {
                                            performUndoReal(record, platformUndo, token = undoToken)
                                        }
                                    }
                                    if (applied.applied) renameUndone = true
                                    undoMessage = applied.message
                                    onWorkspaceMutated()
                                } finally {
                                    undoing = false
                                }
                            }
                        } else {
                            val applied = performUndo(record)
                            if (applied.applied) renameUndone = true
                            undoMessage = applied.message
                        }
                    },
                    onDone = onBack,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                )
                return@Column
            }

            if (planMode) {
                val scopedOrders = remember(organizeState.orders, summary.targetCollections, activeSortRule) {
                    summary.targetCollections.associate { col ->
                        col.id to (organizeState.orders[col.id] ?: pageOrderOf(col.images, activeSortRule))
                    }
                }
                BookplateTopBar(
                    title = stringResource(R.string.rename_desk_title, summary.totalCount),
                    onBack = { planMode = false },
                )
                RenamePlanPage(
                    collections = summary.targetCollections,
                    orders = scopedOrders,
                    namingState = namingState,
                    cleanEmptyDirs = cleanEmptyDirs,
                    onCleanEmptyDirsChange = { cleanEmptyDirs = it },
                    flow = confirmFlow,
                    onStartConfirm = {
                        val plan = buildLibraryRenamePlan(summary.targetCollections, scopedOrders, namingState)
                        val dangers = organizeDangerActions(cleanEmptyDirs)
                        confirmFlow = startConfirmFlow(
                            buildConfirmSequence(dangers, renameSummaryLines(plan, dangers)),
                        )
                    },
                    onConfirmStep = {
                        val (next, done) = confirmFlow.confirmCurrent()
                        confirmFlow = next
                        if (done) {
                            val plan = buildLibraryRenamePlan(summary.targetCollections, scopedOrders, namingState)
                            val platformActions = renameActions
                            if (platformActions != null) {
                                val token = CancellationToken()
                                cancelToken = token
                                executing = true
                                progress = TaskProgress(total = plan.ops.size)
                                coroutineScope.launch {
                                    val finished = try {
                                        withCancellationToken(token) {
                                            withContext(Dispatchers.IO) {
                                                executeRenamePlanReal(
                                                    plan.ops,
                                                    platformActions,
                                                    token = token,
                                                    onProgress = { p -> progress = p },
                                                )
                                            }
                                        }
                                    } finally {
                                        executing = false
                                        cancelToken = null
                                    }
                                    report = finished
                                    progress = null
                                    onActivityRecorded(ActivityKind.Rename, finished)
                                    onWorkspaceMutated()
                                }
                            } else {
                                val finished = executeRenamePlan(plan.ops)
                                report = finished
                                onActivityRecorded(ActivityKind.Rename, finished)
                            }
                        }
                    },
                    onCancelConfirm = { confirmFlow = confirmFlow.cancel() },
                    onExecute = {},
                    contentInsets = WindowInsets(0),
                    onBack = { planMode = false },
                    backLabel = stringResource(R.string.rename_desk_back_to_desk),
                    executing = executing,
                    progress = progress,
                    onCancelExecution = { cancelToken?.cancel() },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                )
                return@Column
            }

            BookplateTopBar(
                title = stringResource(R.string.rename_desk_title, summary.totalCount),
                onBack = onBack,
                actions = {
                    S5TooltipIconButton(
                        iconRes = R.drawable.ic_bookmarks,
                        tooltipText = stringResource(R.string.rename_desk_template_tooltip),
                        onClick = { templateSheetOpen = true },
                        tag = TAG_RENAME_DESK_TEMPLATES,
                    )
                    S5TooltipIconButton(
                        iconRes = R.drawable.ic_restart_alt,
                        tooltipText = stringResource(R.string.rename_desk_reset_tooltip),
                        onClick = { resetRule() },
                        tag = TAG_RENAME_DESK_RESET,
                        enabled = ruleModified,
                    )
                },
            )

            val shownRows = remember(summary.rows, issuesOnly) {
                if (issuesOnly) summary.rows.filter { it.proposal.warnings.isNotEmpty() } else summary.rows
            }
            val sampleName = summary.rows.firstOrNull()?.proposal?.finalName
            val manualCount = summary.targetCollections.sumOf { col ->
                organizeState.orders[col.id]?.manualCount ?: 0
            }
            val schemeSummaryText = namingSummaryLine(effectiveSample, sampleName, manualCount)
                .map { textOf(it) }
                .joinToString("")
            val scopeLabel = if (summary.targetCollections.size <= 1) {
                stringResource(R.string.rename_desk_scope_single, summary.totalCount)
            } else {
                stringResource(R.string.rename_desk_scope_multi, summary.targetCollections.size, summary.totalCount)
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .testTag(TAG_RENAME_DESK_LIST),
                contentPadding = PaddingValues(bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                item(key = "desk-controls") {
                    val sortSummary = formatSortRuleSummary(activeSortRule)
                    val editSortCd = stringResource(R.string.rename_desk_sort_edit_cd, sortSummary)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
                    ) {
                        // Row 0: 范围
                        Box(modifier = Modifier.fillMaxWidth()) {
                            val scopeContent: @Composable () -> Unit = {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Text(
                                        text = stringResource(R.string.rename_desk_scope_box_title),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.widthIn(min = 32.dp),
                                    )
                                    Text(
                                        text = scopeLabel,
                                        style = MaterialTheme.typography.labelMedium.withTnum(),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (folderCollections.size > 1) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_arrow_drop_down),
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            }
                            if (folderCollections.size > 1) {
                                PixFoldSegmentedItem(
                                    onClick = { scopeMenuExpanded = true },
                                    shapes = ListItemDefaults.segmentedShapes(index = 0, count = 3),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag(TAG_RENAME_DESK_SCOPE),
                                    content = scopeContent,
                                )
                            } else {
                                PixFoldSegmentedItem(
                                    shapes = ListItemDefaults.segmentedShapes(index = 0, count = 3),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag(TAG_RENAME_DESK_SCOPE),
                                    content = scopeContent,
                                )
                            }
                            DropdownMenu(
                                expanded = scopeMenuExpanded,
                                onDismissRequest = { scopeMenuExpanded = false },
                            ) {
                                val allIds = folderCollections.map { it.id }
                                val allImages = folderCollections.sumOf { it.images.size }
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            stringResource(
                                                R.string.rename_desk_scope_multi,
                                                allIds.size,
                                                allImages,
                                            ),
                                        )
                                    },
                                    onClick = {
                                        scopeMenuExpanded = false
                                        scopeState = RenameScope.MultiCollections(allIds)
                                    },
                                )
                                folderCollections.forEach { col ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                "${col.derived.title.ifEmpty { col.name }} (${col.images.size})",
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        },
                                        onClick = {
                                            scopeMenuExpanded = false
                                            scopeState = RenameScope.SingleCollection(col.id)
                                        },
                                    )
                                }
                            }
                        }

                        // Row 1: 排序
                        PixFoldSegmentedItem(
                            onClick = { sortSheetOpen = true },
                            shapes = ListItemDefaults.segmentedShapes(index = 1, count = 3),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag(TAG_RENAME_DESK_SORT)
                                .semantics { contentDescription = editSortCd },
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.rename_desk_sort_box_title),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.widthIn(min = 32.dp),
                                )
                                FlowRow(
                                    modifier = Modifier.weight(1f),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    activeSortRule.keys.forEach { key ->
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

                        // Row 2: 规则
                        PixFoldSegmentedItem(
                            onClick = { schemeSheetOpen = true },
                            shapes = ListItemDefaults.segmentedShapes(index = 2, count = 3),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag(TAG_SCHEME_BAR),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag(TAG_SCHEME_TOGGLE),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.rename_desk_rule_box_title),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.widthIn(min = 32.dp),
                                )
                                val summarySep = " · "
                                val sepIdx = schemeSummaryText.indexOf(summarySep)
                                if (sepIdx > 0) {
                                    Row(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clearAndSetSemantics {
                                                text = AnnotatedString(schemeSummaryText)
                                            },
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = schemeSummaryText.substring(0, sepIdx),
                                            style = MaterialTheme.typography.labelMedium.withTnum(),
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.MiddleEllipsis,
                                            modifier = Modifier.weight(1f, fill = false),
                                        )
                                        Text(
                                            text = schemeSummaryText.substring(sepIdx),
                                            style = MaterialTheme.typography.labelMedium.withTnum(),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            softWrap = false,
                                        )
                                    }
                                } else {
                                    Text(
                                        text = schemeSummaryText,
                                        style = MaterialTheme.typography.labelMedium.withTnum(),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.MiddleEllipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                Icon(
                                    painter = painterResource(R.drawable.ic_chevron_right),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }

                        if (statusNotice != null) {
                            Text(
                                text = statusNotice.orEmpty(),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 4.dp),
                            )
                        }
                    }
                }

                stickyHeader(key = "desk-status") {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 6.dp)
                                    .testTag(TAG_RENAME_DESK_STATUS),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = if (!summary.hasActiveRule) {
                                        stringResource(R.string.rename_desk_zero_state_title)
                                    } else {
                                        stringResource(
                                            R.string.rename_desk_status_summary,
                                            summary.totalCount,
                                            summary.changedCount,
                                            summary.conflictCount,
                                        )
                                    },
                                    style = MaterialTheme.typography.labelMediumEmphasized.withTnum(),
                                    color = when {
                                        summary.conflictCount > 0 -> MaterialTheme.colorScheme.error
                                        !summary.hasActiveRule -> MaterialTheme.colorScheme.onSurfaceVariant
                                        else -> MaterialTheme.colorScheme.onSurface
                                    },
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                if (summary.hasActiveRule && (summary.conflictCount + summary.warningOnlyCount) > 0) {
                                    IssueFilterRow(
                                        issueCount = summary.conflictCount + summary.warningOnlyCount,
                                        issuesOnly = issuesOnly,
                                        onIssuesOnlyChange = { issuesOnly = it },
                                        allTag = TAG_RENAME_DESK_FILTER_ALL,
                                        issuesTag = TAG_RENAME_DESK_FILTER_ISSUES,
                                    )
                                }
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        }
                    }
                }

                if (!summary.hasActiveRule) {
                    item(key = "zero-state") {
                        PixFoldSectionCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp)
                                .testTag(TAG_RENAME_DESK_ZERO_STATE),
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(
                                    text = stringResource(R.string.rename_desk_zero_state_title),
                                    style = MaterialTheme.typography.titleMediumEmphasized,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = stringResource(R.string.rename_desk_zero_state_body),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilledTonalButton(
                                        onClick = { schemeSheetOpen = true },
                                        shapes = ButtonDefaults.shapes(),
                                        modifier = Modifier.heightIn(min = 48.dp),
                                    ) {
                                        Text(stringResource(R.string.rename_desk_open_rules))
                                    }
                                    FilledTonalButton(
                                        onClick = { templateSheetOpen = true },
                                        shapes = ButtonDefaults.shapes(),
                                        modifier = Modifier.heightIn(min = 48.dp),
                                    ) {
                                        Text(stringResource(R.string.rename_desk_template_btn))
                                    }
                                }
                            }
                        }
                    }
                } else {
                    val showSectionTitles = summary.targetCollections.size > 1
                    var lastCollectionId: String? = null
                    itemsIndexed(
                        items = shownRows,
                        key = { _, row -> "${row.collectionId}:${row.proposal.image.id}" },
                        contentType = { _, _ -> "rename-desk-row" },
                    ) { index, row ->
                        Column(modifier = Modifier.fillMaxWidth()) {
                            if (showSectionTitles && row.collectionId != lastCollectionId) {
                                lastCollectionId = row.collectionId
                                Text(
                                    text = row.collectionTitle,
                                    style = MaterialTheme.typography.labelLargeEmphasized,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 2.dp),
                                )
                            }
                            ProposalRow(
                                proposal = row.proposal,
                                overrideText = namingState.overrides[row.proposal.image.id],
                                onOverride = { id, name -> onNamingStateChange(setOverride(namingState, id, name)) },
                                onResetOverride = { id -> onNamingStateChange(clearOverride(namingState, id)) },
                                index = index,
                                count = shownRows.size,
                                compact = true,
                                expandedForEdit = editingItemId == row.proposal.image.id,
                                onToggleEdit = {
                                    editingItemId = if (editingItemId == row.proposal.image.id) {
                                        null
                                    } else {
                                        row.proposal.image.id
                                    }
                                },
                            )
                        }
                    }
                }
            }

            PageActionBar(
                trailing = {
                    Button(
                        onClick = { planMode = true },
                        enabled = summary.canPreviewChanges,
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag(TAG_RENAME_DESK_PREVIEW),
                    ) {
                        Text(stringResource(R.string.rename_desk_preview_changes))
                    }
                },
            )
        }
    }

    if (schemeSheetOpen) {
        BottomUpSheet(onDismissRequest = { schemeSheetOpen = false }) {
            SchemeEditor(
                state = namingState,
                effective = effectiveSample,
                onChange = { next ->
                    statusNotice = null
                    onNamingStateChange(next)
                },
            )
        }
    }

    if (sortSheetOpen) {
        BottomUpSheet(onDismissRequest = { sortSheetOpen = false }) {
            SortRuleEditor(
                rule = activeSortRule,
                onRuleChange = { nextRule ->
                    statusNotice = null
                    applySortRule(nextRule)
                },
            )
        }
    }

    if (templateSheetOpen) {
        NamingTemplateSheet(
            currentState = namingState,
            userTemplates = userTemplates,
            onApplyTemplate = { tpl, label ->
                onNamingStateChange(applyNamingTemplate(namingState, tpl))
                if (!tpl.isBuiltIn) {
                    updateTemplates(markTemplateUsed(userTemplates, tpl.id, System.currentTimeMillis()))
                }
                statusNotice = appliedTemplateFmt.format(label)
                templateSheetOpen = false
            },
            onSaveCurrent = { rawName ->
                val created = createUserNamingTemplate(
                    id = "tpl:${UUID.randomUUID()}",
                    name = rawName,
                    scheme = namingState.scheme,
                    nowEpochMs = System.currentTimeMillis(),
                )
                updateTemplates(listOf(created) + userTemplates)
                statusNotice = savedTemplateFmt.format(created.name)
            },
            onToggleFavorite = { tplId ->
                updateTemplates(toggleTemplateFavorite(userTemplates, tplId))
            },
            onDelete = { tplId ->
                updateTemplates(deleteUserTemplate(userTemplates, tplId))
            },
            onDismiss = { templateSheetOpen = false },
        )
    }
}
