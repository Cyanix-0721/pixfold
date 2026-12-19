package com.cyanix.pixfold.ui.bench

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemDefaults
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
import androidx.compose.runtime.rememberCoroutineScope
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
import com.cyanix.pixfold.domain.bench.ActivityKind
import com.cyanix.pixfold.domain.bench.InMemoryNamingTemplateStore
import com.cyanix.pixfold.domain.bench.NamingTemplate
import com.cyanix.pixfold.domain.bench.NamingTemplateStore
import com.cyanix.pixfold.domain.bench.RenameScope
import com.cyanix.pixfold.domain.bench.TEMPLATE_ID_INDEX_3
import com.cyanix.pixfold.domain.bench.TEMPLATE_ID_ROOT_INDEX_2
import com.cyanix.pixfold.domain.bench.TEMPLATE_ID_ROOT_INDEX_3
import com.cyanix.pixfold.domain.bench.TEMPLATE_ID_ROOT_ORIG
import com.cyanix.pixfold.domain.bench.applyNamingTemplate
import com.cyanix.pixfold.domain.bench.buildNamingTemplateCatalog
import com.cyanix.pixfold.domain.bench.createUserNamingTemplate
import com.cyanix.pixfold.domain.bench.deleteUserTemplate
import com.cyanix.pixfold.domain.bench.evaluateBatchRenameDesk
import com.cyanix.pixfold.domain.bench.isRenameRuleModified
import com.cyanix.pixfold.domain.bench.markTemplateUsed
import com.cyanix.pixfold.domain.bench.resetNamingRule
import com.cyanix.pixfold.domain.bench.toggleTemplateFavorite
import com.cyanix.pixfold.domain.model.ImageCollection
import com.cyanix.pixfold.domain.model.NamingState
import com.cyanix.pixfold.domain.model.SortKey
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
import com.cyanix.pixfold.ui.components.PixFoldAlertDialog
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
import com.cyanix.pixfold.ui.theme.pixFoldSurfaceBorder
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
                ExecutionReportPage(
                    report = currentReport,
                    undoMessage = undoMessage,
                    undoing = undoing,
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
                                    undoMessage = applied.message
                                    onWorkspaceMutated()
                                } finally {
                                    undoing = false
                                }
                            }
                        } else {
                            undoMessage = performUndo(record).message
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
                                Text(
                                    text = schemeSummaryText,
                                    style = MaterialTheme.typography.labelMedium.withTnum(),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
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

/**
 * S5 纯图标动作按钮：遵循 [com.cyanix.pixfold.ui.components.MetaActionButton] /
 * [com.cyanix.pixfold.ui.components.ResetAllButton] 规范，轻点触发动作、长按浮出完整说明。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun S5TooltipIconButton(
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
private fun SortKeyPillChip(key: SortKey) {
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
) {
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
