package com.cyanix.pixfold.ui.bench

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.cyanix.pixfold.R
import com.cyanix.pixfold.domain.bench.ActivityKind
import com.cyanix.pixfold.domain.bench.BookEditDraft
import com.cyanix.pixfold.domain.bench.CbzDeliverySummary
import com.cyanix.pixfold.domain.bench.DeliveryEndpoint
import com.cyanix.pixfold.domain.bench.FolderDeliverySummary
import com.cyanix.pixfold.domain.bench.ShareSourceInfo
import com.cyanix.pixfold.domain.bench.isRenameRuleModified
import com.cyanix.pixfold.domain.bench.resetNamingRule
import com.cyanix.pixfold.domain.library.LibraryState
import com.cyanix.pixfold.domain.model.ComicVolume
import com.cyanix.pixfold.domain.model.ImageCollection
import com.cyanix.pixfold.domain.model.LangChoice
import com.cyanix.pixfold.domain.model.NamingState
import com.cyanix.pixfold.domain.model.defaultRule
import com.cyanix.pixfold.domain.model.effectiveScheme
import com.cyanix.pixfold.domain.naming.buildProposals
import com.cyanix.pixfold.domain.naming.namingSummaryLine
import com.cyanix.pixfold.domain.organize.OrganizeState
import com.cyanix.pixfold.domain.organize.applyRuleToCollection
import com.cyanix.pixfold.domain.pack.PackBlocker
import com.cyanix.pixfold.domain.plan.ConfirmFlowState
import com.cyanix.pixfold.domain.plan.ExecutionReport
import com.cyanix.pixfold.domain.plan.OutputConflictPolicy
import com.cyanix.pixfold.domain.plan.RenameActions
import com.cyanix.pixfold.domain.plan.SourcePolicy
import com.cyanix.pixfold.domain.plan.UndoActions
import com.cyanix.pixfold.domain.plan.UndoScope
import com.cyanix.pixfold.domain.plan.buildConfirmSequence
import com.cyanix.pixfold.domain.plan.buildLibraryRenamePlan
import com.cyanix.pixfold.domain.plan.buildPackagePlans
import com.cyanix.pixfold.domain.plan.cancel
import com.cyanix.pixfold.domain.plan.confirmCurrent
import com.cyanix.pixfold.domain.plan.effectiveDangerActions
import com.cyanix.pixfold.domain.plan.executePackagePlans
import com.cyanix.pixfold.domain.plan.executeRenamePlan
import com.cyanix.pixfold.domain.plan.executeRenamePlanReal
import com.cyanix.pixfold.domain.plan.generalSummaryLines
import com.cyanix.pixfold.domain.plan.organizeDangerActions
import com.cyanix.pixfold.domain.plan.performUndo
import com.cyanix.pixfold.domain.plan.performUndoReal
import com.cyanix.pixfold.domain.plan.renameSummaryLines
import com.cyanix.pixfold.domain.plan.startConfirmFlow
import com.cyanix.pixfold.domain.plan.undoRecordOf
import com.cyanix.pixfold.domain.sort.PageOrderState
import com.cyanix.pixfold.domain.source.ProbedSource
import com.cyanix.pixfold.domain.task.CancellationToken
import com.cyanix.pixfold.domain.task.TaskProgress
import com.cyanix.pixfold.domain.text.Msg
import com.cyanix.pixfold.ui.components.TaskProgressBar
import com.cyanix.pixfold.ui.library.PackExecutorPort
import com.cyanix.pixfold.ui.library.PackPreflightPanel
import com.cyanix.pixfold.ui.library.PackPreviewPage
import com.cyanix.pixfold.ui.library.PackUiOutcome
import com.cyanix.pixfold.ui.library.PackUiPreflight
import com.cyanix.pixfold.ui.library.TAG_PACK_EXCLUDED
import com.cyanix.pixfold.ui.library.TAG_PACK_EXECUTION_ERROR
import com.cyanix.pixfold.ui.library.TAG_PACK_PENDING
import com.cyanix.pixfold.ui.plan.TAG_PLAN_CONFIRM
import com.cyanix.pixfold.ui.organize.NamingPage
import com.cyanix.pixfold.ui.organize.ProposalSummary
import com.cyanix.pixfold.ui.organize.RenamePlanPage
import com.cyanix.pixfold.ui.organize.SchemeSummaryBar
import com.cyanix.pixfold.ui.organize.TAG_A_PLAN_CONFIRM
import com.cyanix.pixfold.ui.organize.TAG_STEP_BACK
import com.cyanix.pixfold.ui.plan.ExecutionReportPage
import com.cyanix.pixfold.ui.plan.TAG_REPORT_DONE
import com.cyanix.pixfold.ui.plan.TAG_REPORT_UNDO
import com.cyanix.pixfold.ui.plan.TAG_REPORT_UNDO_MESSAGE
import com.cyanix.pixfold.ui.plan.UndoScopeDialog
import com.cyanix.pixfold.ui.task.withCancellationToken
import com.cyanix.pixfold.ui.text.WarnLine
import com.cyanix.pixfold.ui.text.textOf
import com.cyanix.pixfold.ui.text.textOfOrNull
import com.cyanix.pixfold.ui.text.warnIcon
import com.cyanix.pixfold.ui.theme.dangerActionButtonColors
import com.cyanix.pixfold.ui.theme.pixFoldSurfaceBorder
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ColumnScope.WorkbenchDeliveryTabContent(
    collection: ImageCollection,
    rootPath: String,
    endpoint: DeliveryEndpoint,
    onEndpointChange: (DeliveryEndpoint) -> Unit,
    organizeState: OrganizeState,
    onOrganizeStateChange: (OrganizeState) -> Unit,
    namingState: NamingState,
    onNamingStateChange: (NamingState) -> Unit,
    pageOrderState: PageOrderState,
    scopedLibraryState: LibraryState,
    effectiveVolume: ComicVolume?,
    onEmitVolumeEdit: (ComicVolume) -> Unit,
    folderSummary: FolderDeliverySummary,
    cbzSummary: CbzDeliverySummary?,
    bookEditDraft: BookEditDraft,
    resetEpoch: Int,
    onIncrementResetEpoch: () -> Unit,
    folderPlanMode: Boolean,
    onFolderPlanModeChange: (Boolean) -> Unit,
    folderSummaryExpanded: Boolean,
    onFolderSummaryExpandedChange: (Boolean) -> Unit,
    onOpenFolderSortSheet: () -> Unit,
    onOpenFolderTemplateSheet: () -> Unit,
    renameCleanEmptyDirs: Boolean,
    onRenameCleanEmptyDirsChange: (Boolean) -> Unit,
    renameConfirmFlow: ConfirmFlowState,
    onRenameConfirmFlowChange: (ConfirmFlowState) -> Unit,
    renameReport: ExecutionReport?,
    onRenameReportChange: (ExecutionReport?) -> Unit,
    renameUndoMessage: Msg?,
    onRenameUndoMessageChange: (Msg?) -> Unit,
    openFileManagerFailed: Boolean,
    onOpenFileManagerFailedChange: (Boolean) -> Unit,
    renameExecuting: Boolean,
    onRenameExecutingChange: (Boolean) -> Unit,
    renameUndoing: Boolean,
    onRenameUndoingChange: (Boolean) -> Unit,
    renameProgressProvider: () -> TaskProgress?,
    onRenameProgressChange: (TaskProgress?) -> Unit,
    renameCancelToken: CancellationToken?,
    onRenameCancelTokenChange: (CancellationToken?) -> Unit,
    packConflictPolicy: OutputConflictPolicy,
    onPackConflictPolicyChange: (OutputConflictPolicy) -> Unit,
    packSourcePolicy: SourcePolicy,
    onPackSourcePolicyChange: (SourcePolicy) -> Unit,
    packCleanEmptyDirs: Boolean,
    onPackCleanEmptyDirsChange: (Boolean) -> Unit,
    packConfirmFlow: ConfirmFlowState,
    onPackConfirmFlowChange: (ConfirmFlowState) -> Unit,
    packReport: ExecutionReport?,
    onPackReportChange: (ExecutionReport?) -> Unit,
    packUndoMessage: Msg?,
    onPackUndoMessageChange: (Msg?) -> Unit,
    packExecuting: Boolean,
    onPackExecutingChange: (Boolean) -> Unit,
    packCancelling: Boolean,
    onPackCancellingChange: (Boolean) -> Unit,
    packProgressProvider: () -> TaskProgress?,
    onPackProgressChange: (TaskProgress?) -> Unit,
    packError: String?,
    onPackErrorChange: (String?) -> Unit,
    packCancelToken: CancellationToken?,
    onPackCancelTokenChange: (CancellationToken?) -> Unit,
    packPreflight: PackUiPreflight?,
    renameActions: RenameActions?,
    undoActions: UndoActions?,
    packExecutor: PackExecutorPort?,
    shareSource: ShareSourceInfo?,
    onPickSaveDestination: (() -> Unit)?,
    onOpenInFileManager: (() -> Boolean)?,
    onWorkspaceMutated: () -> Unit,
    onActivityRecorded: (ActivityKind, ExecutionReport) -> Unit,
    onBackToPages: () -> Unit,
    onGoToInfo: () -> Unit,
    scope: CoroutineScope,
    resources: android.content.res.Resources,
) {
    val endpointSwitch: @Composable () -> Unit = {
        BookplateSegmentedSwitch(
            options = listOf(
                stringResource(R.string.workbench_endpoint_folder),
                stringResource(R.string.workbench_endpoint_cbz),
            ),
            selectedIndex = if (endpoint == DeliveryEndpoint.OrganizeToFolder) 0 else 1,
            onSelect = { index ->
                onEndpointChange(
                    if (index == 0) {
                        DeliveryEndpoint.OrganizeToFolder
                    } else {
                        DeliveryEndpoint.PackToCbz
                    },
                )
            },
            optionTags = listOf(
                TAG_WORKBENCH_ENDPOINT_FOLDER,
                TAG_WORKBENCH_ENDPOINT_CBZ,
            ),
            selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
            selectedContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
        )
    }
    Column(
        modifier = Modifier
            .weight(1f)
            .fillMaxWidth(),
    ) {
        when (endpoint) {
            DeliveryEndpoint.OrganizeToFolder -> {
                if (collection.isArchive) {
                    endpointSwitch()
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                    ) {
                        QuietSection(
                            modifier = Modifier.testTag(TAG_WORKBENCH_ARCHIVE_NO_INPLACE),
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(
                                    text = stringResource(R.string.workbench_archive_no_inplace_title),
                                    style = MaterialTheme.typography.titleMediumEmphasized,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = stringResource(R.string.workbench_archive_no_inplace_body),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Spacer(Modifier.height(4.dp))
                                Button(
                                    onClick = { onEndpointChange(DeliveryEndpoint.PackToCbz) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag(TAG_WORKBENCH_ARCHIVE_SWITCH_TO_CBZ),
                                ) {
                                    Text(
                                        text = stringResource(R.string.workbench_switch_to_cbz),
                                        style = MaterialTheme.typography.labelLargeEmphasized,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                } else if (renameReport != null) {
                    var renameUndone by remember(renameReport) { mutableStateOf(false) }
                    ExecutionReportPage(
                        report = renameReport,
                        undoMessage = renameUndoMessage,
                        undoing = renameUndoing,
                        undoEnabled = renameReport.canUndo && !renameUndone,
                        contentInsets = WindowInsets(0),
                        topHeaderContent = {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                endpointSwitch()
                                FolderResultBanner(
                                    succeededCount = renameReport.succeededCount,
                                    rootPath = rootPath,
                                    openFileManagerFailed = openFileManagerFailed,
                                    onOpenInFileManager = {
                                        val opened = onOpenInFileManager?.invoke() ?: false
                                        onOpenFileManagerFailedChange(!opened)
                                    },
                                    onBackToPages = onBackToPages,
                                )
                            }
                        },
                        onUndoScope = { undoScope ->
                            val record = undoRecordOf(renameReport, undoScope)
                            val platformUndo = undoActions
                            if (platformUndo != null) {
                                val undoToken = CancellationToken()
                                onRenameUndoingChange(true)
                                scope.launch {
                                    try {
                                        val applied = withCancellationToken(undoToken) {
                                            withContext(Dispatchers.IO) {
                                                performUndoReal(record, platformUndo, token = undoToken)
                                            }
                                        }
                                        if (applied.applied) renameUndone = true
                                        onRenameUndoMessageChange(applied.message)
                                        onWorkspaceMutated()
                                    } finally {
                                        onRenameUndoingChange(false)
                                    }
                                }
                            } else {
                                val applied = performUndo(record)
                                if (applied.applied) renameUndone = true
                                onRenameUndoMessageChange(applied.message)
                            }
                        },
                        onDone = {
                            onRenameReportChange(null)
                            onRenameUndoMessageChange(null)
                            onOpenFileManagerFailedChange(false)
                            onFolderPlanModeChange(false)
                        },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    )
                } else {
                    val folderSortRule = organizeState.effectiveRule(collection.id)
                    val folderRuleModified = isRenameRuleModified(namingState, folderSortRule)
                    val folderTopHeader: @Composable () -> Unit = {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            endpointSwitch()
                            FolderDeliverySummaryCard(
                                summary = folderSummary,
                                expanded = folderSummaryExpanded,
                                onToggle = { onFolderSummaryExpandedChange(!folderSummaryExpanded) },
                            )
                            if (!folderPlanMode) {
                                CompactRenameRuleToolbar(
                                    sortRule = folderSortRule,
                                    resetEnabled = folderRuleModified,
                                    onOpenSort = onOpenFolderSortSheet,
                                    onOpenTemplates = onOpenFolderTemplateSheet,
                                    onReset = {
                                        onNamingStateChange(resetNamingRule(namingState, listOf(collection)))
                                        onOrganizeStateChange(
                                            applyRuleToCollection(organizeState, collection.id, defaultRule()),
                                        )
                                        onIncrementResetEpoch()
                                    },
                                )
                            }
                        }
                    }
                    if (!folderPlanMode) {
                        key(resetEpoch) {
                            NamingPage(
                                collection = collection,
                                order = pageOrderState,
                                contentInsets = WindowInsets(0),
                                initialState = namingState,
                                onStateChange = onNamingStateChange,
                                onNext = { onFolderPlanModeChange(true) },
                                showTitle = false,
                                compactRows = true,
                                scrollableTopHeader = folderTopHeader,
                                nextLabel = stringResource(R.string.workbench_folder_generate_preview),
                                nextTag = TAG_WORKBENCH_FOLDER_PLAN,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth(),
                            )
                        }
                    } else {
                        val scopedOrders = remember(organizeState.orders, collection.id, pageOrderState) {
                            mapOf(collection.id to (organizeState.orders[collection.id] ?: pageOrderState))
                        }
                        RenamePlanPage(
                            collections = listOf(collection),
                            orders = scopedOrders,
                            namingState = namingState,
                            cleanEmptyDirs = renameCleanEmptyDirs,
                            onCleanEmptyDirsChange = onRenameCleanEmptyDirsChange,
                            flow = renameConfirmFlow,
                            onStartConfirm = {
                                val plan = buildLibraryRenamePlan(
                                    listOf(collection),
                                    scopedOrders,
                                    namingState,
                                )
                                val dangers = organizeDangerActions(renameCleanEmptyDirs)
                                onRenameConfirmFlowChange(
                                    startConfirmFlow(
                                        buildConfirmSequence(
                                            dangers,
                                            renameSummaryLines(plan, dangers),
                                        ),
                                    ),
                                )
                            },
                            onConfirmStep = {
                                val (next, done) = renameConfirmFlow.confirmCurrent()
                                onRenameConfirmFlowChange(next)
                                if (done) {
                                    val plan = buildLibraryRenamePlan(
                                        listOf(collection),
                                        scopedOrders,
                                        namingState,
                                    )
                                    val platformActions = renameActions
                                    if (platformActions != null) {
                                        val token = CancellationToken()
                                        onRenameCancelTokenChange(token)
                                        onRenameExecutingChange(true)
                                        onRenameProgressChange(TaskProgress(total = plan.ops.size))
                                        scope.launch {
                                            val finished = try {
                                                withCancellationToken(token) {
                                                    withContext(Dispatchers.IO) {
                                                        executeRenamePlanReal(
                                                            plan.ops,
                                                            platformActions,
                                                            token = token,
                                                            onProgress = onRenameProgressChange,
                                                        )
                                                    }
                                                }
                                            } finally {
                                                onRenameExecutingChange(false)
                                                onRenameCancelTokenChange(null)
                                            }
                                            onRenameReportChange(finished)
                                            onRenameProgressChange(null)
                                            onActivityRecorded(ActivityKind.Rename, finished)
                                            onWorkspaceMutated()
                                        }
                                    } else {
                                        val finished = executeRenamePlan(plan.ops)
                                        onRenameReportChange(finished)
                                        onActivityRecorded(ActivityKind.Rename, finished)
                                    }
                                }
                            },
                            onCancelConfirm = { onRenameConfirmFlowChange(renameConfirmFlow.cancel()) },
                            onExecute = {},
                            contentInsets = WindowInsets(0),
                            onBack = { onFolderPlanModeChange(false) },
                            backLabel = stringResource(R.string.workbench_folder_back_to_rules),
                            topHeaderContent = folderTopHeader,
                            executing = renameExecuting,
                            progressProvider = renameProgressProvider,
                            onCancelExecution = { renameCancelToken?.cancel() },
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                        )
                    }
                }
            }

            DeliveryEndpoint.PackToCbz -> {
                if (packReport != null) {
                    ExecutionReportPage(
                        report = packReport,
                        undoMessage = packUndoMessage,
                        contentInsets = WindowInsets(0),
                        topHeaderContent = endpointSwitch,
                        onUndoScope = { undoScope ->
                            onPackUndoMessageChange(
                                performUndo(undoRecordOf(packReport, undoScope)).message,
                            )
                        },
                        onDone = {
                            onPackReportChange(null)
                            onPackUndoMessageChange(null)
                        },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    )
                } else {
                    PackPreviewPage(
                        libraryState = scopedLibraryState,
                        onLibraryChange = { next ->
                            next.volumes.firstOrNull()?.let(onEmitVolumeEdit)
                        },
                        contentInsets = WindowInsets(0),
                        conflictPolicy = packConflictPolicy,
                        sourcePolicy = packSourcePolicy,
                        cleanEmptyDirs = packCleanEmptyDirs,
                        onConflictPolicyChange = onPackConflictPolicyChange,
                        onSourcePolicyChange = onPackSourcePolicyChange,
                        onCleanEmptyDirsChange = onPackCleanEmptyDirsChange,
                        confirmFlow = packConfirmFlow,
                        onStartConfirm = {
                            val targetVol = effectiveVolume ?: return@PackPreviewPage
                            val plans = buildPackagePlans(
                                listOf(targetVol),
                                packConflictPolicy,
                                packSourcePolicy,
                            )
                            val dangers = effectiveDangerActions(plans, packCleanEmptyDirs)
                            onPackConfirmFlowChange(
                                startConfirmFlow(
                                    buildConfirmSequence(
                                        dangers,
                                        generalSummaryLines(plans, dangers),
                                    ),
                                ),
                            )
                        },
                        onConfirmStep = {
                            val (next, done) = packConfirmFlow.confirmCurrent()
                            onPackConfirmFlowChange(next)
                            if (done) {
                                val targetVol = effectiveVolume ?: return@PackPreviewPage
                                val plans = buildPackagePlans(
                                    listOf(targetVol),
                                    packConflictPolicy,
                                    packSourcePolicy,
                                )
                                val executor = packExecutor
                                if (executor == null) {
                                    val finished = executePackagePlans(plans)
                                    onPackReportChange(finished)
                                    onActivityRecorded(ActivityKind.Package, finished)
                                } else {
                                    val token = CancellationToken()
                                    onPackCancelTokenChange(token)
                                    onPackExecutingChange(true)
                                    onPackCancellingChange(false)
                                    onPackProgressChange(null)
                                    onPackErrorChange(null)
                                    scope.launch {
                                        val outcome = try {
                                            withCancellationToken(token) {
                                                executor.execute(
                                                    plans = plans,
                                                    token = token,
                                                    onProgress = onPackProgressChange,
                                                )
                                            }
                                        } finally {
                                            onPackExecutingChange(false)
                                            onPackCancellingChange(false)
                                            onPackCancelTokenChange(null)
                                        }
                                        when (outcome) {
                                            is PackUiOutcome.Done -> {
                                                onPackReportChange(outcome.report)
                                                onActivityRecorded(ActivityKind.Package, outcome.report)
                                                onWorkspaceMutated()
                                            }
                                            is PackUiOutcome.Rejected -> {
                                                onPackErrorChange(workbenchRejectionText(resources, outcome))
                                            }
                                            is PackUiOutcome.Error -> onPackErrorChange(outcome.message)
                                        }
                                    }
                                }
                            }
                        },
                        onCancelConfirm = { onPackConfirmFlowChange(packConfirmFlow.cancel()) },
                        onExecute = {},
                        showPlanSection = true,
                        onBack = null,
                        executing = packExecuting,
                        progressProvider = packProgressProvider,
                        onCancelExecution = {
                            onPackCancellingChange(true)
                            packCancelToken?.cancel()
                        },
                        cancelling = packCancelling,
                        executionError = packError,
                        pagePreflight = packPreflight,
                        showVolumeSelector = false,
                        showHeader = false,
                        topHeaderContent = {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                endpointSwitch()
                                if (shareSource != null && packExecutor == null && onPickSaveDestination != null) {
                                    QuietSection(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                                        contentPadding = PaddingValues(14.dp),
                                    ) {
                                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Text(
                                                text = stringResource(R.string.share_delivery_pick_dir_hint),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                            FilledTonalButton(
                                                onClick = onPickSaveDestination,
                                                shapes = ButtonDefaults.shapes(),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .heightIn(min = 48.dp),
                                            ) {
                                                Text(stringResource(R.string.share_pick_save_dir))
                                            }
                                        }
                                    }
                                }
                                if (effectiveVolume != null && cbzSummary != null) {
                                    CbzDeliverySummaryCard(
                                        collectionName = collection.name,
                                        volume = effectiveVolume,
                                        summary = cbzSummary,
                                        bookEditDraft = bookEditDraft.takeIf { it.hasChanges },
                                        onGoToInfo = onGoToInfo,
                                    )
                                }
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    )
                }
            }
        }
    }
}

@Composable
private fun FolderDeliverySummaryCard(
    summary: FolderDeliverySummary,
    expanded: Boolean,
    onToggle: () -> Unit,
    horizontalPadding: Dp = 12.dp,
) {
    val statsText = if (summary.renameCount == 0 && summary.conflictOrSkipCount == 0) {
        stringResource(R.string.workbench_folder_summary_no_changes)
    } else {
        stringResource(
            R.string.workbench_folder_summary_counts,
            summary.renameCount,
            summary.conflictOrSkipCount,
        )
    }
    QuietSection(
        modifier = Modifier
            .padding(horizontal = horizontalPadding, vertical = 4.dp)
            .testTag(TAG_WORKBENCH_FOLDER_SUMMARY),
        contentPadding = PaddingValues(0.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clickable(role = Role.Button, onClick = onToggle)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.workbench_inplace_output_title),
                style = MaterialTheme.typography.titleSmallEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                softWrap = false,
            )
            Text(
                text = statsText,
                style = MaterialTheme.typography.bodySmall.withTnum(),
                color = if (summary.conflictOrSkipCount > 0) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.primary
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Icon(
                painter = painterResource(R.drawable.ic_chevron_right),
                contentDescription = null,
                tint = if (expanded) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier
                    .size(18.dp)
                    .rotate(if (expanded) 90f else 0f),
            )
        }
        if (expanded) {
            HairlineDivider(modifier = Modifier.padding(horizontal = 14.dp))
            Text(
                text = stringResource(R.string.workbench_inplace_output_body),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            )
        }
    }
}

@Composable
internal fun FolderResultBanner(
    succeededCount: Int,
    rootPath: String,
    openFileManagerFailed: Boolean,
    onOpenInFileManager: () -> Unit,
    onBackToPages: () -> Unit,
    horizontalPadding: Dp = 12.dp,
) {
    QuietSection(
        modifier = Modifier
            .padding(horizontal = horizontalPadding, vertical = 4.dp)
            .testTag(TAG_WORKBENCH_FOLDER_RESULT_BANNER),
        contentPadding = PaddingValues(14.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = stringResource(
                    R.string.workbench_folder_result_title,
                    succeededCount,
                    rootPath,
                ),
                style = MaterialTheme.typography.titleSmallEmphasized.withTnum(),
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = stringResource(R.string.workbench_folder_result_unsealed_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                FilledTonalButton(
                    onClick = onOpenInFileManager,
                    shapes = ButtonDefaults.shapes(),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag(TAG_WORKBENCH_OPEN_FILE_MANAGER),
                ) {
                    Text(
                        text = stringResource(R.string.workbench_open_in_file_manager),
                        maxLines = 1,
                        softWrap = false,
                    )
                }
                FilledTonalButton(
                    onClick = onBackToPages,
                    shapes = ButtonDefaults.shapes(),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag(TAG_WORKBENCH_BACK_TO_PAGES),
                ) {
                    Text(
                        text = stringResource(R.string.workbench_back_to_pages),
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
            if (openFileManagerFailed) {
                Text(
                    text = stringResource(R.string.workbench_open_file_manager_failed),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.testTag(TAG_WORKBENCH_OPEN_FILE_MANAGER_ERROR),
                )
            }
        }
    }
}

@Composable
private fun CbzDeliverySummaryCard(
    collectionName: String,
    volume: ComicVolume,
    summary: CbzDeliverySummary,
    onGoToInfo: () -> Unit,
    bookEditDraft: BookEditDraft? = null,
    horizontalPadding: Dp = 12.dp,
) {
    val pagePart = pluralStringResource(
        R.plurals.shelf_image_count,
        summary.pageCount,
        summary.pageCount,
    )
    val metaPart = if (summary.changedMetaFieldCount > 0) {
        pluralStringResource(
            R.plurals.workbench_cbz_summary_meta_changes,
            summary.changedMetaFieldCount,
            summary.changedMetaFieldCount,
        )
    } else {
        stringResource(R.string.workbench_cbz_summary_meta_default)
    }
    val languageLabel = when (volume.language) {
        LangChoice.Zh -> "zh"
        LangChoice.Ja -> "ja"
        LangChoice.Unset -> stringResource(R.string.pack_lang_unset)
    }
    val languagePart = stringResource(R.string.pack_language_iso, languageLabel)
    val issuesText = volume.pendingIssues.map { textOf(it) }.joinToString(" / ")

    QuietSection(
        modifier = Modifier
            .padding(horizontal = horizontalPadding, vertical = 4.dp)
            .testTag(TAG_WORKBENCH_CBZ_SUMMARY),
        contentPadding = PaddingValues(14.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = collectionName,
                style = MaterialTheme.typography.titleMediumEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stringResource(
                    R.string.workbench_cbz_summary_target,
                    summary.outputPath,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = if (summary.hasOutputConflict) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "$pagePart · $metaPart · $languagePart",
                style = MaterialTheme.typography.bodySmall.withTnum(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (bookEditDraft != null) {
                Text(
                    text = stringResource(
                        R.string.book_edit_delivery_diff,
                        bookEditDraft.workingPages.size,
                        bookEditDraft.addedCount,
                        bookEditDraft.replacedCount,
                        bookEditDraft.deletedCount,
                    ),
                    style = MaterialTheme.typography.labelMediumEmphasized.withTnum(),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.testTag(TAG_WORKBENCH_BOOK_DIFF_SUMMARY),
                )
            }
            if (summary.hasOutputConflict) {
                Text(
                    text = stringResource(R.string.workbench_cbz_summary_conflict),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            if (!volume.included) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.errorContainer,
                ) {
                    WarnLine(
                        icon = warnIcon(R.string.pack_excluded_warning) ?: R.drawable.ic_warning_triangle,
                        text = stringResource(R.string.pack_excluded_warning),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                            .testTag(TAG_PACK_EXCLUDED),
                    )
                }
            }
            if (volume.pendingIssues.isNotEmpty()) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = pluralStringResource(
                                R.plurals.workbench_cbz_summary_pending,
                                volume.pendingIssues.size,
                                volume.pendingIssues.size,
                            ) + "：" + issuesText,
                            style = MaterialTheme.typography.labelMedium.withTnum(),
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier
                                .weight(1f)
                                .testTag(TAG_PACK_PENDING),
                        )
                        TextButton(
                            onClick = onGoToInfo,
                            colors = ButtonDefaults.textButtonColors(
                                contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                            ),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag(TAG_WORKBENCH_CBZ_GO_INFO),
                        ) {
                            Text(
                                text = stringResource(R.string.workbench_cbz_go_info),
                                style = MaterialTheme.typography.labelLargeEmphasized,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun buildWorkbenchSummary(
    collection: ImageCollection,
    volume: ComicVolume?,
    volumeMark: String?,
    probedSource: ProbedSource?,
    endpoint: DeliveryEndpoint,
    folderSummary: FolderDeliverySummary,
): String {
    val parts = ArrayList<String>(4)
    if (collection.isArchive) {
        parts += stringResource(
            if (collection.isPackedCbz) R.string.bench_source_cbz else R.string.bench_source_zip,
        )
        val count = probedSource?.pageCount ?: volume?.packedPageCount ?: 0
        if (count > 0) {
            parts += pluralStringResource(R.plurals.shelf_image_count, count, count)
        }
    } else {
        val count = collection.images.size
        parts += pluralStringResource(R.plurals.shelf_image_count, count, count)
    }
    if (endpoint == DeliveryEndpoint.OrganizeToFolder) {
        parts += stringResource(R.string.workbench_header_folder_inplace)
        if (!collection.isArchive && folderSummary.conflictOrSkipCount > 0) {
            parts += pluralStringResource(
                R.plurals.workbench_header_rename_conflicts,
                folderSummary.conflictOrSkipCount,
                folderSummary.conflictOrSkipCount,
            )
        }
        return parts.joinToString(" · ")
    }
    if (volumeMark != null) {
        parts += stringResource(R.string.shelf_volume_label, volumeMark)
    }
    val issueCount = volume?.pendingIssues?.size ?: 0
    if (issueCount > 0) {
        parts += pluralStringResource(R.plurals.shelf_status_pending_issues, issueCount, issueCount)
    }
    return parts.joinToString(" · ")
}

private fun workbenchRejectionText(
    resources: android.content.res.Resources,
    outcome: PackUiOutcome.Rejected,
): String {
    val result = outcome.preflight
    val blocker = result.blockers.firstOrNull()
    return when (blocker) {
        is PackBlocker.SpaceInsufficient ->
            resources.getString(
                R.string.pack_error_space,
                formatBytesCompact(blocker.shortfallBytes),
                formatBytesCompact(result.availableBytes),
            )

        is PackBlocker.OutputNameCollision ->
            resources.getQuantityString(
                R.plurals.pack_error_collision,
                blocker.collidingCount,
                blocker.collidingCount,
                blocker.outputPath,
            ) + "\n" + resources.getString(R.string.pack_error_collision_hint)

        null -> resources.getString(R.string.pack_error_unknown)
    }
}

private fun formatBytesCompact(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.ROOT, "%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024.0) return String.format(Locale.ROOT, "%.1f MB", mb)
    val gb = mb / 1024.0
    return String.format(Locale.ROOT, "%.2f GB", gb)
}

/** 双栏模式「交付」Tab 的左栏控制区（选项 A 最小侵入拆分）。 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun WorkbenchDeliveryTwoPaneLeftControls(
    collection: ImageCollection,
    rootPath: String,
    endpoint: DeliveryEndpoint,
    onEndpointChange: (DeliveryEndpoint) -> Unit,
    organizeState: OrganizeState,
    onOrganizeStateChange: (OrganizeState) -> Unit,
    namingState: NamingState,
    onNamingStateChange: (NamingState) -> Unit,
    pageOrderState: PageOrderState,
    effectiveVolume: ComicVolume?,
    folderSummary: FolderDeliverySummary,
    cbzSummary: CbzDeliverySummary?,
    bookEditDraft: BookEditDraft,
    onIncrementResetEpoch: () -> Unit,
    folderPlanMode: Boolean,
    folderSummaryExpanded: Boolean,
    onFolderSummaryExpandedChange: (Boolean) -> Unit,
    folderConflictOnly: Boolean,
    onFolderConflictOnlyChange: (Boolean) -> Unit,
    onOpenFolderSortSheet: () -> Unit,
    onOpenFolderTemplateSheet: () -> Unit,
    onOpenFolderSchemeSheet: () -> Unit,
    renameReport: ExecutionReport?,
    renameUndoMessage: Msg?,
    renameUndone: Boolean,
    openFileManagerFailed: Boolean,
    onOpenFileManagerFailedChange: (Boolean) -> Unit,
    packReport: ExecutionReport?,
    packUndoMessage: Msg?,
    packError: String?,
    packPreflight: PackUiPreflight?,
    packExecutor: PackExecutorPort?,
    shareSource: ShareSourceInfo?,
    onPickSaveDestination: (() -> Unit)?,
    onOpenInFileManager: (() -> Boolean)?,
    onBackToPages: () -> Unit,
    onGoToInfo: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        BookplateSegmentedSwitch(
            options = listOf(
                stringResource(R.string.workbench_endpoint_folder),
                stringResource(R.string.workbench_endpoint_cbz),
            ),
            selectedIndex = if (endpoint == DeliveryEndpoint.OrganizeToFolder) 0 else 1,
            onSelect = { index ->
                onEndpointChange(
                    if (index == 0) DeliveryEndpoint.OrganizeToFolder else DeliveryEndpoint.PackToCbz,
                )
            },
            optionTags = listOf(TAG_WORKBENCH_ENDPOINT_FOLDER, TAG_WORKBENCH_ENDPOINT_CBZ),
            selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
            selectedContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        )

        when (endpoint) {
            DeliveryEndpoint.OrganizeToFolder -> {
                if (collection.isArchive) {
                    Text(
                        text = stringResource(R.string.workbench_archive_no_inplace_title),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else if (renameReport != null) {
                    FolderResultBanner(
                        succeededCount = renameReport.succeededCount,
                        rootPath = rootPath,
                        openFileManagerFailed = openFileManagerFailed,
                        onOpenInFileManager = {
                            val opened = onOpenInFileManager?.invoke() ?: false
                            onOpenFileManagerFailedChange(!opened)
                        },
                        onBackToPages = onBackToPages,
                        horizontalPadding = 0.dp,
                    )
                    if (!renameReport.canUndo || renameUndone) {
                        Text(
                            text = stringResource(R.string.report_nothing_to_undo),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    textOfOrNull(renameUndoMessage)?.let { message ->
                        Text(
                            text = message,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.testTag(TAG_REPORT_UNDO_MESSAGE),
                        )
                    }
                } else {
                    val folderSortRule = organizeState.effectiveRule(collection.id)
                    val folderRuleModified = isRenameRuleModified(namingState, folderSortRule)
                    FolderDeliverySummaryCard(
                        summary = folderSummary,
                        expanded = folderSummaryExpanded,
                        onToggle = { onFolderSummaryExpandedChange(!folderSummaryExpanded) },
                        horizontalPadding = 0.dp,
                    )
                    if (!folderPlanMode) {
                        CompactRenameRuleToolbar(
                            sortRule = folderSortRule,
                            resetEnabled = folderRuleModified,
                            compactStacked = true,
                            onOpenSort = onOpenFolderSortSheet,
                            onOpenTemplates = onOpenFolderTemplateSheet,
                            onReset = {
                                onNamingStateChange(resetNamingRule(namingState, listOf(collection)))
                                onOrganizeStateChange(
                                    applyRuleToCollection(organizeState, collection.id, defaultRule()),
                                )
                                onIncrementResetEpoch()
                            },
                        )
                        val effective = remember(namingState, collection) {
                            effectiveScheme(namingState, collection)
                        }
                        val proposals = remember(pageOrderState, effective, namingState.overrides) {
                            buildProposals(pageOrderState.order, effective, overrides = namingState.overrides)
                        }
                        val conflictCount = remember(proposals) { proposals.count { it.hasConflict } }
                        val warningOnlyCount = remember(proposals) {
                            proposals.count { !it.hasConflict && it.hasWarningOnly }
                        }
                        val schemeSummary = namingSummaryLine(
                            effective,
                            proposals.firstOrNull()?.finalName,
                            pageOrderState.manualCount,
                        ).map { textOf(it) }.joinToString("")
                        SchemeSummaryBar(
                            summary = schemeSummary,
                            onClick = onOpenFolderSchemeSheet,
                        )
                        ProposalSummary(
                            total = proposals.size,
                            conflictCount = conflictCount,
                            warningOnlyCount = warningOnlyCount,
                            conflictOnly = folderConflictOnly,
                            onConflictOnlyChange = onFolderConflictOnlyChange,
                        )
                    }
                }
            }

            DeliveryEndpoint.PackToCbz -> {
                if (packReport != null) {
                    if (!packReport.canUndo) {
                        Text(
                            text = stringResource(R.string.report_nothing_to_undo),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    textOfOrNull(packUndoMessage)?.let { message ->
                        Text(
                            text = message,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.testTag(TAG_REPORT_UNDO_MESSAGE),
                        )
                    }
                } else {
                    if (shareSource != null && packExecutor == null && onPickSaveDestination != null) {
                        QuietSection(contentPadding = PaddingValues(12.dp)) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = stringResource(R.string.share_delivery_pick_dir_hint),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                FilledTonalButton(
                                    onClick = onPickSaveDestination,
                                    shapes = ButtonDefaults.shapes(),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp),
                                ) {
                                    Text(stringResource(R.string.share_pick_save_dir))
                                }
                            }
                        }
                    }
                    if (effectiveVolume != null && cbzSummary != null) {
                        CbzDeliverySummaryCard(
                            collectionName = collection.name,
                            volume = effectiveVolume,
                            summary = cbzSummary,
                            bookEditDraft = bookEditDraft.takeIf { it.hasChanges },
                            onGoToInfo = onGoToInfo,
                            horizontalPadding = 0.dp,
                        )
                    }
                    if (packPreflight != null) {
                        PackPreflightPanel(
                            preflight = packPreflight,
                            horizontalPadding = 0.dp,
                        )
                    }
                    if (packError != null) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.large,
                            color = MaterialTheme.colorScheme.errorContainer,
                            border = pixFoldSurfaceBorder(),
                        ) {
                            WarnLine(
                                icon = warnIcon(R.string.pack_error_space) ?: R.drawable.ic_warning_triangle,
                                text = packError,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                                    .testTag(TAG_PACK_EXECUTION_ERROR),
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 双栏模式「交付」Tab 的左栏固定主动作区。 */
@Composable
private fun WorkbenchRenameProgressBar(
    progressProvider: () -> TaskProgress?,
    onCancel: () -> Unit,
) {
    TaskProgressBar(
        progress = progressProvider() ?: TaskProgress(total = 0),
        onCancel = onCancel,
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun WorkbenchDeliveryTwoPaneFooter(
    collection: ImageCollection,
    endpoint: DeliveryEndpoint,
    folderPlanMode: Boolean,
    onEnterFolderPlan: () -> Unit,
    onBackFromFolderPlan: () -> Unit,
    renameExecuting: Boolean,
    renameProgressProvider: () -> TaskProgress?,
    onCancelRenameExecution: () -> Unit,
    onStartRenameConfirm: () -> Unit,
    renameReport: ExecutionReport?,
    renameUndoing: Boolean,
    renameUndone: Boolean,
    onRequestRenameUndo: () -> Unit,
    onDoneRenameReport: () -> Unit,
    packReport: ExecutionReport?,
    onRequestPackUndo: () -> Unit,
    onDonePackReport: () -> Unit,
    packExecuting: Boolean,
    onStartPackConfirm: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        when (endpoint) {
            DeliveryEndpoint.OrganizeToFolder -> {
                if (collection.isArchive) return@Column
                if (renameReport != null) {
                    val undoLabel = stringResource(R.string.report_undo)
                    val doneLabel = stringResource(R.string.report_done)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = onRequestRenameUndo,
                            shapes = ButtonDefaults.shapes(),
                            enabled = renameReport.canUndo && !renameUndone && !renameUndoing,
                            colors = dangerActionButtonColors(),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag(TAG_REPORT_UNDO)
                                .semantics { contentDescription = undoLabel },
                        ) {
                            Text(
                                text = if (renameUndoing) stringResource(R.string.report_undoing) else undoLabel,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Button(
                            onClick = onDoneRenameReport,
                            shapes = ButtonDefaults.shapes(),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag(TAG_REPORT_DONE)
                                .semantics { contentDescription = doneLabel },
                        ) {
                            Text(doneLabel, maxLines = 1)
                        }
                    }
                } else if (folderPlanMode) {
                    if (renameExecuting) {
                        WorkbenchRenameProgressBar(
                            progressProvider = renameProgressProvider,
                            onCancel = onCancelRenameExecution,
                        )
                    } else {
                        val backLabel = stringResource(R.string.workbench_folder_back_to_rules)
                        val confirmCd = stringResource(R.string.a_plan_confirm_cd)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            FilledTonalButton(
                                onClick = onBackFromFolderPlan,
                                shapes = ButtonDefaults.shapes(),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag(TAG_STEP_BACK)
                                    .semantics { contentDescription = backLabel },
                            ) {
                                Text(backLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Button(
                                onClick = onStartRenameConfirm,
                                shapes = ButtonDefaults.shapes(),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag(TAG_A_PLAN_CONFIRM)
                                    .semantics { contentDescription = confirmCd },
                            ) {
                                Text(stringResource(R.string.a_plan_confirm), maxLines = 1)
                            }
                        }
                    }
                } else {
                    Button(
                        onClick = onEnterFolderPlan,
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag(TAG_WORKBENCH_FOLDER_PLAN),
                    ) {
                        Text(stringResource(R.string.workbench_folder_generate_preview), maxLines = 1)
                    }
                }
            }

            DeliveryEndpoint.PackToCbz -> {
                if (packReport != null) {
                    val undoLabel = stringResource(R.string.report_undo)
                    val doneLabel = stringResource(R.string.report_done)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = onRequestPackUndo,
                            shapes = ButtonDefaults.shapes(),
                            enabled = packReport.canUndo,
                            colors = dangerActionButtonColors(),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag(TAG_REPORT_UNDO)
                                .semantics { contentDescription = undoLabel },
                        ) {
                            Text(undoLabel, maxLines = 1)
                        }
                        Button(
                            onClick = onDonePackReport,
                            shapes = ButtonDefaults.shapes(),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag(TAG_REPORT_DONE)
                                .semantics { contentDescription = doneLabel },
                        ) {
                            Text(doneLabel, maxLines = 1)
                        }
                    }
                } else {
                    val confirmCd = stringResource(R.string.pack_confirm_cd)
                    Button(
                        onClick = onStartPackConfirm,
                        enabled = !packExecuting,
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag(TAG_PLAN_CONFIRM)
                            .semantics { contentDescription = confirmCd },
                    ) {
                        Text(stringResource(R.string.pack_confirm), maxLines = 1)
                    }
                }
            }
        }
    }
}

/** 双栏模式「交付」Tab 的右栏滚动主体（隐藏内嵌 `PageActionBar` 与已左移的预检/报错）。 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun WorkbenchDeliveryTwoPaneRightContent(
    collection: ImageCollection,
    endpoint: DeliveryEndpoint,
    onEndpointChange: (DeliveryEndpoint) -> Unit,
    organizeState: OrganizeState,
    namingState: NamingState,
    onNamingStateChange: (NamingState) -> Unit,
    pageOrderState: PageOrderState,
    scopedLibraryState: LibraryState,
    effectiveVolume: ComicVolume?,
    onEmitVolumeEdit: (ComicVolume) -> Unit,
    resetEpoch: Int,
    folderPlanMode: Boolean,
    onFolderPlanModeChange: (Boolean) -> Unit,
    folderConflictOnly: Boolean,
    onFolderConflictOnlyChange: (Boolean) -> Unit,
    folderSchemeSheetOpen: Boolean,
    onFolderSchemeSheetOpenChange: (Boolean) -> Unit,
    renameCleanEmptyDirs: Boolean,
    onRenameCleanEmptyDirsChange: (Boolean) -> Unit,
    renameConfirmFlow: ConfirmFlowState,
    onRenameConfirmFlowChange: (ConfirmFlowState) -> Unit,
    renameReport: ExecutionReport?,
    onRenameReportChange: (ExecutionReport?) -> Unit,
    renameUndoMessage: Msg?,
    renameUndoing: Boolean,
    renameExecuting: Boolean,
    onRenameExecutingChange: (Boolean) -> Unit,
    renameProgressProvider: () -> TaskProgress?,
    onRenameProgressChange: (TaskProgress?) -> Unit,
    renameCancelToken: CancellationToken?,
    onRenameCancelTokenChange: (CancellationToken?) -> Unit,
    packConflictPolicy: OutputConflictPolicy,
    onPackConflictPolicyChange: (OutputConflictPolicy) -> Unit,
    packSourcePolicy: SourcePolicy,
    onPackSourcePolicyChange: (SourcePolicy) -> Unit,
    packCleanEmptyDirs: Boolean,
    onPackCleanEmptyDirsChange: (Boolean) -> Unit,
    packConfirmFlow: ConfirmFlowState,
    onPackConfirmFlowChange: (ConfirmFlowState) -> Unit,
    packReport: ExecutionReport?,
    onPackReportChange: (ExecutionReport?) -> Unit,
    packUndoMessage: Msg?,
    onPackUndoMessageChange: (Msg?) -> Unit,
    packExecuting: Boolean,
    onPackExecutingChange: (Boolean) -> Unit,
    packCancelling: Boolean,
    onPackCancellingChange: (Boolean) -> Unit,
    packProgressProvider: () -> TaskProgress?,
    onPackProgressChange: (TaskProgress?) -> Unit,
    packError: String?,
    onPackErrorChange: (String?) -> Unit,
    packCancelToken: CancellationToken?,
    onPackCancelTokenChange: (CancellationToken?) -> Unit,
    packPreflight: PackUiPreflight?,
    renameActions: RenameActions?,
    packExecutor: PackExecutorPort?,
    onWorkspaceMutated: () -> Unit,
    onActivityRecorded: (ActivityKind, ExecutionReport) -> Unit,
    onRequestRenameUndoScope: (UndoScope) -> Unit,
    scope: CoroutineScope,
    resources: android.content.res.Resources,
) {
    when (endpoint) {
        DeliveryEndpoint.OrganizeToFolder -> {
            if (collection.isArchive) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    QuietSection(
                        modifier = Modifier
                            .widthIn(max = 560.dp)
                            .testTag(TAG_WORKBENCH_ARCHIVE_NO_INPLACE),
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                text = stringResource(R.string.workbench_archive_no_inplace_title),
                                style = MaterialTheme.typography.titleMediumEmphasized,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = stringResource(R.string.workbench_archive_no_inplace_body),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.height(4.dp))
                            Button(
                                onClick = { onEndpointChange(DeliveryEndpoint.PackToCbz) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag(TAG_WORKBENCH_ARCHIVE_SWITCH_TO_CBZ),
                            ) {
                                Text(
                                    text = stringResource(R.string.workbench_switch_to_cbz),
                                    style = MaterialTheme.typography.labelLargeEmphasized,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            } else if (renameReport != null) {
                ExecutionReportPage(
                    report = renameReport,
                    undoMessage = renameUndoMessage,
                    undoing = renameUndoing,
                    undoEnabled = renameReport.canUndo,
                    showActionBar = false,
                    contentInsets = WindowInsets(0),
                    onUndoScope = onRequestRenameUndoScope,
                    onDone = {
                        onRenameReportChange(null)
                        onFolderPlanModeChange(false)
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            } else if (!folderPlanMode) {
                key(resetEpoch) {
                    NamingPage(
                        collection = collection,
                        order = pageOrderState,
                        contentInsets = WindowInsets(0),
                        initialState = namingState,
                        onStateChange = onNamingStateChange,
                        onNext = { onFolderPlanModeChange(true) },
                        showTitle = false,
                        compactRows = true,
                        showActionBar = false,
                        showInlineSummaryHeader = false,
                        externalConflictOnly = folderConflictOnly,
                        onConflictOnlyChange = onFolderConflictOnlyChange,
                        externalSchemeSheetOpen = folderSchemeSheetOpen,
                        onSchemeSheetOpenChange = onFolderSchemeSheetOpenChange,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            } else {
                val scopedOrders = remember(organizeState.orders, collection.id, pageOrderState) {
                    mapOf(collection.id to (organizeState.orders[collection.id] ?: pageOrderState))
                }
                RenamePlanPage(
                    collections = listOf(collection),
                    orders = scopedOrders,
                    namingState = namingState,
                    cleanEmptyDirs = renameCleanEmptyDirs,
                    onCleanEmptyDirsChange = onRenameCleanEmptyDirsChange,
                    flow = renameConfirmFlow,
                    onStartConfirm = {
                        val plan = buildLibraryRenamePlan(listOf(collection), scopedOrders, namingState)
                        val dangers = organizeDangerActions(renameCleanEmptyDirs)
                        onRenameConfirmFlowChange(
                            startConfirmFlow(buildConfirmSequence(dangers, renameSummaryLines(plan, dangers))),
                        )
                    },
                    onConfirmStep = {
                        val (next, done) = renameConfirmFlow.confirmCurrent()
                        onRenameConfirmFlowChange(next)
                        if (done) {
                            val plan = buildLibraryRenamePlan(listOf(collection), scopedOrders, namingState)
                            val platformActions = renameActions
                            if (platformActions != null) {
                                val token = CancellationToken()
                                onRenameCancelTokenChange(token)
                                onRenameExecutingChange(true)
                                onRenameProgressChange(TaskProgress(total = plan.ops.size))
                                scope.launch {
                                    val finished = try {
                                        withCancellationToken(token) {
                                            withContext(Dispatchers.IO) {
                                                executeRenamePlanReal(
                                                    plan.ops,
                                                    platformActions,
                                                    token = token,
                                                    onProgress = onRenameProgressChange,
                                                )
                                            }
                                        }
                                    } finally {
                                        onRenameExecutingChange(false)
                                        onRenameCancelTokenChange(null)
                                    }
                                    onRenameReportChange(finished)
                                    onRenameProgressChange(null)
                                    onActivityRecorded(ActivityKind.Rename, finished)
                                    onWorkspaceMutated()
                                }
                            } else {
                                val finished = executeRenamePlan(plan.ops)
                                onRenameReportChange(finished)
                                onActivityRecorded(ActivityKind.Rename, finished)
                            }
                        }
                    },
                    onCancelConfirm = { onRenameConfirmFlowChange(renameConfirmFlow.cancel()) },
                    onExecute = {},
                    showActionBar = false,
                    contentInsets = WindowInsets(0),
                    onBack = { onFolderPlanModeChange(false) },
                    backLabel = stringResource(R.string.workbench_folder_back_to_rules),
                    executing = renameExecuting,
                    progressProvider = renameProgressProvider,
                    onCancelExecution = { renameCancelToken?.cancel() },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }

        DeliveryEndpoint.PackToCbz -> {
            if (packReport != null) {
                ExecutionReportPage(
                    report = packReport,
                    undoMessage = packUndoMessage,
                    showActionBar = false,
                    contentInsets = WindowInsets(0),
                    onUndoScope = { undoScope ->
                        onPackUndoMessageChange(performUndo(undoRecordOf(packReport, undoScope)).message)
                    },
                    onDone = {
                        onPackReportChange(null)
                        onPackUndoMessageChange(null)
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                PackPreviewPage(
                    libraryState = scopedLibraryState,
                    onLibraryChange = { next -> next.volumes.firstOrNull()?.let(onEmitVolumeEdit) },
                    contentInsets = WindowInsets(0),
                    conflictPolicy = packConflictPolicy,
                    sourcePolicy = packSourcePolicy,
                    cleanEmptyDirs = packCleanEmptyDirs,
                    onConflictPolicyChange = onPackConflictPolicyChange,
                    onSourcePolicyChange = onPackSourcePolicyChange,
                    onCleanEmptyDirsChange = onPackCleanEmptyDirsChange,
                    confirmFlow = packConfirmFlow,
                    onStartConfirm = {
                        val targetVol = effectiveVolume ?: return@PackPreviewPage
                        val plans = buildPackagePlans(listOf(targetVol), packConflictPolicy, packSourcePolicy)
                        val dangers = effectiveDangerActions(plans, packCleanEmptyDirs)
                        onPackConfirmFlowChange(
                            startConfirmFlow(buildConfirmSequence(dangers, generalSummaryLines(plans, dangers))),
                        )
                    },
                    onConfirmStep = {
                        val (next, done) = packConfirmFlow.confirmCurrent()
                        onPackConfirmFlowChange(next)
                        if (done) {
                            val targetVol = effectiveVolume ?: return@PackPreviewPage
                            val plans = buildPackagePlans(listOf(targetVol), packConflictPolicy, packSourcePolicy)
                            val executor = packExecutor
                            if (executor == null) {
                                val finished = executePackagePlans(plans)
                                onPackReportChange(finished)
                                onActivityRecorded(ActivityKind.Package, finished)
                            } else {
                                val token = CancellationToken()
                                onPackCancelTokenChange(token)
                                onPackExecutingChange(true)
                                onPackCancellingChange(false)
                                onPackProgressChange(null)
                                onPackErrorChange(null)
                                scope.launch {
                                    val outcome = try {
                                        withCancellationToken(token) {
                                            executor.execute(
                                                plans = plans,
                                                token = token,
                                                onProgress = onPackProgressChange,
                                            )
                                        }
                                    } finally {
                                        onPackExecutingChange(false)
                                        onPackCancellingChange(false)
                                        onPackCancelTokenChange(null)
                                    }
                                    when (outcome) {
                                        is PackUiOutcome.Done -> {
                                            onPackReportChange(outcome.report)
                                            onActivityRecorded(ActivityKind.Package, outcome.report)
                                            onWorkspaceMutated()
                                        }
                                        is PackUiOutcome.Rejected -> {
                                            onPackErrorChange(workbenchRejectionText(resources, outcome))
                                        }
                                        is PackUiOutcome.Error -> onPackErrorChange(outcome.message)
                                    }
                                }
                            }
                        }
                    },
                    onCancelConfirm = { onPackConfirmFlowChange(packConfirmFlow.cancel()) },
                    onExecute = {},
                    showPlanSection = true,
                    onBack = null,
                    executing = packExecuting,
                    progressProvider = packProgressProvider,
                    onCancelExecution = {
                        onPackCancellingChange(true)
                        packCancelToken?.cancel()
                    },
                    cancelling = packCancelling,
                    executionError = packError,
                    pagePreflight = packPreflight,
                    showVolumeSelector = false,
                    showHeader = false,
                    showActionBar = false,
                    showPreflightAndError = false,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}
