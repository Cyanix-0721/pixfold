package com.cyanix.pixfold

import android.content.Context
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cyanix.pixfold.ui.components.AdaptiveSnackbarLayout
import com.cyanix.pixfold.ui.components.LocalBottomBarInsetRegistry
import androidx.core.net.toUri
import com.cyanix.pixfold.data.saf.SafPackExecutor
import com.cyanix.pixfold.data.saf.SafRenameActions
import com.cyanix.pixfold.data.saf.SafUndoActions
import com.cyanix.pixfold.data.saf.openWorkspaceInFileManager
import com.cyanix.pixfold.data.task.PackTaskService
import com.cyanix.pixfold.domain.bench.ActivityKind
import com.cyanix.pixfold.domain.bench.ActivityRecord
import com.cyanix.pixfold.domain.bench.DeliveryEndpoint
import com.cyanix.pixfold.domain.bench.NamingTemplateStore
import com.cyanix.pixfold.domain.bench.ShareImportPlan
import com.cyanix.pixfold.domain.bench.TagLibraryState
import com.cyanix.pixfold.domain.bench.WorkbenchTab
import com.cyanix.pixfold.domain.bench.buildBatchCbzUpdateSheet
import com.cyanix.pixfold.domain.bench.buildCbzUpdateReport
import com.cyanix.pixfold.domain.bench.buildRetryRenameOps
import com.cyanix.pixfold.domain.bench.failedEntriesOf
import com.cyanix.pixfold.domain.comic.ExistingComicInfoProbe
import com.cyanix.pixfold.domain.comic.OutputExistsProbe
import com.cyanix.pixfold.domain.model.ComicVolume
import com.cyanix.pixfold.domain.model.ImageCollection
import com.cyanix.pixfold.domain.pack.CbzMetaUpdateOutcome
import com.cyanix.pixfold.domain.pack.CbzMetaUpdater
import com.cyanix.pixfold.domain.pack.UpdateFailure
import com.cyanix.pixfold.domain.plan.ExecutionReport
import com.cyanix.pixfold.domain.plan.OutputConflictPolicy
import com.cyanix.pixfold.domain.plan.SourcePolicy
import com.cyanix.pixfold.domain.plan.UndoScope
import com.cyanix.pixfold.domain.plan.buildLibraryRenamePlan
import com.cyanix.pixfold.domain.plan.buildPackagePlans
import com.cyanix.pixfold.domain.plan.executePackagePlans
import com.cyanix.pixfold.domain.plan.executeRenamePlan
import com.cyanix.pixfold.domain.plan.executeRenamePlanReal
import com.cyanix.pixfold.domain.plan.performUndo
import com.cyanix.pixfold.domain.plan.performUndoReal
import com.cyanix.pixfold.domain.plan.undoRecordOf
import com.cyanix.pixfold.domain.settings.PixFoldSettings
import com.cyanix.pixfold.domain.sort.PageOrderState
import com.cyanix.pixfold.domain.sort.pageOrderOf
import com.cyanix.pixfold.domain.source.ArchiveIndexProbe
import com.cyanix.pixfold.domain.source.ProbedSource
import com.cyanix.pixfold.domain.source.WorkspaceHandle
import com.cyanix.pixfold.domain.task.CancellationToken
import com.cyanix.pixfold.domain.text.Msg
import com.cyanix.pixfold.domain.text.TextKey
import com.cyanix.pixfold.nav.DestinationSurface
import com.cyanix.pixfold.ui.bench.ActivityCenterScreen
import com.cyanix.pixfold.ui.bench.BatchPackScreen
import com.cyanix.pixfold.ui.bench.BatchRenameScreen
import com.cyanix.pixfold.ui.bench.CollectionWorkbenchScreen
import com.cyanix.pixfold.ui.bench.ShareLandingScreen
import com.cyanix.pixfold.ui.bench.TAG_ACTIVITY_SNACKBAR
import com.cyanix.pixfold.ui.bench.TAG_ACTIVITY_SNACKBAR_ACTIONS
import com.cyanix.pixfold.ui.bench.TAG_ACTIVITY_SNACKBAR_MESSAGE
import com.cyanix.pixfold.ui.bench.activityKindLabel
import com.cyanix.pixfold.ui.bench.withTnum
import com.cyanix.pixfold.ui.bench.resetSingleCollectionOrganize
import com.cyanix.pixfold.ui.library.PackUiOutcome
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext
import com.cyanix.pixfold.ui.theme.pixFoldSafeDrawingInsets

internal fun mergeProbedArchivePagesForBatchPack(
    volumes: List<ComicVolume>,
    collectionsById: Map<String, ImageCollection>,
    probedById: Map<String, ProbedSource>,
): List<ComicVolume> = volumes.map { vol ->
    val col = collectionsById[vol.id]
    if (col?.isArchive != true) return@map vol
    val entries = probedById[vol.id]?.entries.orEmpty()
    if (entries.isEmpty()) return@map vol
    vol.copy(
        pages = entries,
        pageOrder = PageOrderState(
            images = entries,
            rule = vol.pageOrder.rule,
            order = entries,
        ),
        included = true,
    )
}

@Composable
internal fun BatchPackRouteContent(
    context: Context,
    collectionIds: List<String>,
    collections: List<ImageCollection>,
    readyWorkspaceHandle: WorkspaceHandle?,
    workspaceHandle: WorkspaceHandle?,
    packTreeUri: Uri?,
    libraryRootPath: String,
    baseVolumes: List<ComicVolume>,
    libraryVolumes: List<ComicVolume>,
    activeSession: PixFoldSession,
    resolvedArchiveIndexProbe: ArchiveIndexProbe,
    outputExistsProbe: OutputExistsProbe?,
    existingComicInfoProbe: ExistingComicInfoProbe?,
    onRefreshAfterMutation: () -> Unit,
    onRecordActivity: (ActivityKind, ExecutionReport) -> Unit,
    onBack: () -> Unit,
) {
    val volumeLoader = activeSession.volumeLoader
    LaunchedEffect(
        readyWorkspaceHandle,
        baseVolumes,
        outputExistsProbe,
        existingComicInfoProbe,
    ) {
        val handle = readyWorkspaceHandle ?: return@LaunchedEffect
        val uri = handle.treeUri.toUri()
        val rootName = handle.displayName
        volumeLoader.requestProbe(
            workspaceKey = handle.treeUri,
            rootPath = libraryRootPath,
            baseVolumes = baseVolumes,
        ) { vols ->
            probeVolumesWithSaf(
                context = context,
                treeUri = uri,
                rootDisplayName = rootName,
                volumes = vols,
                outputExistsProbe = outputExistsProbe,
                existingComicInfoProbe = existingComicInfoProbe,
            )
        }
    }
    DisposableEffect(volumeLoader) {
        onDispose { volumeLoader.cancelProbe() }
    }
    val archiveProbeLoader = activeSession.archiveProbeLoader
    val collectionsById = remember(collections) { collections.associateBy { it.id } }
    val selectedArchiveCollections = remember(collectionIds, collectionsById) {
        collectionIds.mapNotNull { collectionsById[it]?.takeIf { col -> col.isArchive } }
    }
    LaunchedEffect(readyWorkspaceHandle?.treeUri, selectedArchiveCollections, resolvedArchiveIndexProbe) {
        val handle = readyWorkspaceHandle ?: return@LaunchedEffect
        if (selectedArchiveCollections.isEmpty()) return@LaunchedEffect
        archiveProbeLoader.syncWorkspace(handle.treeUri)
        for (col in selectedArchiveCollections) {
            archiveProbeLoader.probeSingle(col, resolvedArchiveIndexProbe)
        }
    }
    val probingArchives = selectedArchiveCollections.any { col ->
        val probed = archiveProbeLoader.probedByCollectionId[col.id]
        archiveProbeLoader.isProbing(col.id) || (probed == null && readyWorkspaceHandle != null)
    }
    val targetVolumes = remember(
        libraryVolumes,
        collectionIds,
        collectionsById,
        archiveProbeLoader.probedByCollectionId,
    ) {
        val byId = libraryVolumes.associateBy { it.id }
        val base = collectionIds.mapNotNull { byId[it]?.copy(included = true) }
        mergeProbedArchivePagesForBatchPack(base, collectionsById, archiveProbeLoader.probedByCollectionId)
    }
    val batchPackExecutor = remember(packTreeUri, workspaceHandle?.displayName) {
        packTreeUri?.let { uri ->
            SafPackExecutor(
                context = context,
                treeUri = uri,
                rootDisplayName = workspaceHandle?.displayName.orEmpty(),
            )
        }
    }
    val batchForegroundLauncher = remember(packTreeUri, workspaceHandle?.displayName) {
        packTreeUri?.let { uri ->
            val rootName = workspaceHandle?.displayName.orEmpty()
            com.cyanix.pixfold.ui.library.ForegroundPackLauncher(
                treeUri = uri.toString(),
                rootDisplayName = rootName,
                workspaceName = rootName,
                ownerTag = "batch_pack",
                enqueue = { req -> PackTaskService.enqueue(context, req) },
            )
        }
    }
    DestinationSurface {
        BatchPackScreen(
            volumes = targetVolumes,
            rootPath = libraryRootPath,
            packExecutor = batchPackExecutor,
            foregroundPackLauncher = batchForegroundLauncher,
            probingArchives = probingArchives,
            onVolumesChange = { edited ->
                val byId = edited.associateBy { it.id }
                volumeLoader.applyUserEdit(
                    libraryVolumes.map { byId[it.id] ?: it },
                )
            },
            onWorkspaceMutated = onRefreshAfterMutation,
            onActivityRecorded = onRecordActivity,
            onBack = onBack,
        )
    }
}

@Composable
internal fun BatchRenameRouteContent(
    context: Context,
    collectionIds: List<String>,
    packTreeUri: Uri?,
    libraryRootPath: String,
    organizeCollections: List<ImageCollection>,
    activeSession: PixFoldSession,
    templateStore: NamingTemplateStore,
    onRefreshAfterMutation: () -> Unit,
    onRecordActivity: (ActivityKind, ExecutionReport) -> Unit,
    onBack: () -> Unit,
) {
    val renameActions = remember(packTreeUri) {
        packTreeUri?.let { SafRenameActions(context) }
    }
    val undoActions = remember(packTreeUri) {
        packTreeUri?.let { SafUndoActions(context) }
    }
    DestinationSurface {
        BatchRenameScreen(
            allFolderCollections = organizeCollections,
            initialCollectionIds = collectionIds,
            rootPath = libraryRootPath,
            organizeState = activeSession.organizeState,
            onOrganizeStateChange = { activeSession.organizeState = it },
            namingState = activeSession.namingState,
            onNamingStateChange = { activeSession.namingState = it },
            templateStore = templateStore,
            renameActions = renameActions,
            undoActions = undoActions,
            onOpenInFileManager = packTreeUri?.let { uri ->
                { openWorkspaceInFileManager(context, uri) }
            },
            onWorkspaceMutated = onRefreshAfterMutation,
            onActivityRecorded = onRecordActivity,
            onBack = onBack,
        )
    }
}

@Composable
internal fun ActivityRouteContent(
    context: Context,
    records: List<ActivityRecord>,
    initialRecordId: String?,
    currentTreeUri: Uri?,
    currentWorkspaceLabel: String,
    organizeCollections: List<ImageCollection>,
    libraryVolumes: List<ComicVolume>,
    activeSession: PixFoldSession,
    resolvedMetaUpdater: CbzMetaUpdater?,
    outputExistsProbe: OutputExistsProbe?,
    existingComicInfoProbe: ExistingComicInfoProbe? = null,
    probeDispatcher: CoroutineDispatcher,
    onMarkUndone: (recordId: String, opCount: Int) -> Unit,
    onAppendRetried: (target: ActivityRecord, finished: ExecutionReport) -> ActivityRecord,
    onRefreshAfterMutation: () -> Unit,
    onBack: () -> Unit,
) {
    val archiveProbeLoader = activeSession.archiveProbeLoader
    DestinationSurface {
        ActivityCenterScreen(
            records = records,
            initialRecordId = initialRecordId,
            onUndoRecord = { target, scope ->
                val undoRec = undoRecordOf(target.report, scope)
                if (undoRec == null) {
                    Msg(TextKey.UndoNothing)
                } else if (target.kind == ActivityKind.Rename &&
                    currentTreeUri != null &&
                    undoRec.ops.any { it.uri != null }
                ) {
                    val platformUndo = SafUndoActions(context)
                    val res = withContext(Dispatchers.IO) {
                        performUndoReal(undoRec, platformUndo)
                    }
                    if (res.applied) {
                        onMarkUndone(target.id, undoRec.opCount)
                    }
                    onRefreshAfterMutation()
                    res.message
                } else {
                    val res = performUndo(undoRec)
                    if (res.applied) {
                        onMarkUndone(target.id, undoRec.opCount)
                    }
                    res.message
                }
            },
            onRetryFailed = { target ->
                val recordTreeUri = target.workspaceTreeUri
                if (recordTreeUri != null && recordTreeUri != currentTreeUri?.toString()) {
                    return@ActivityCenterScreen null
                }
                val failedIds = failedEntriesOf(target).mapTo(HashSet()) { it.id }
                if (failedIds.isEmpty()) return@ActivityCenterScreen null
                val retriedReport: ExecutionReport? = when (target.kind) {
                    ActivityKind.Rename -> {
                        val orders = organizeCollections.associate { col ->
                            val rule = activeSession.organizeState.effectiveRule(col.id)
                            col.id to (
                                activeSession.organizeState.orders[col.id]
                                    ?: pageOrderOf(col.images, rule)
                                )
                        }
                        val plan = buildLibraryRenamePlan(
                            organizeCollections,
                            orders,
                            activeSession.namingState,
                        )
                        val retryOps = buildRetryRenameOps(
                            collections = organizeCollections,
                            failedEntries = failedEntriesOf(target),
                            fallbackOps = plan.ops,
                        )
                        if (retryOps.isEmpty()) {
                            null
                        } else if (currentTreeUri != null) {
                            val actions = SafRenameActions(context)
                            withContext(Dispatchers.IO) {
                                executeRenamePlanReal(retryOps, actions)
                            }.also { onRefreshAfterMutation() }
                        } else {
                            executeRenamePlan(retryOps)
                        }
                    }

                    ActivityKind.Package -> {
                        val retryVols = libraryVolumes
                            .filter { it.id in failedIds }
                            .map { it.copy(included = true) }
                        if (retryVols.isEmpty()) {
                            null
                        } else if (currentTreeUri != null) {
                            val probedRetryVols = withContext(probeDispatcher) {
                                markOutputExistsWithSaf(
                                    context = context,
                                    treeUri = currentTreeUri,
                                    rootDisplayName = currentWorkspaceLabel,
                                    volumes = retryVols,
                                    outputExistsProbe = outputExistsProbe,
                                )
                            }
                            val plans = buildPackagePlans(
                                probedRetryVols,
                                OutputConflictPolicy.Rename,
                                SourcePolicy.Keep,
                            )
                            val exec = SafPackExecutor(
                                context = context,
                                treeUri = currentTreeUri,
                                rootDisplayName = currentWorkspaceLabel,
                            )
                            when (val out = exec.execute(plans, CancellationToken(), onProgress = {})) {
                                is PackUiOutcome.Done -> {
                                    onRefreshAfterMutation()
                                    out.report
                                }
                                else -> null
                            }
                        } else {
                            val plans = buildPackagePlans(
                                retryVols,
                                OutputConflictPolicy.Rename,
                                SourcePolicy.Keep,
                            )
                            executePackagePlans(plans)
                        }
                    }

                    ActivityKind.UpdateMetadata -> {
                        val updater = resolvedMetaUpdater
                        val rawRetryVols = libraryVolumes.filter { it.id in failedIds }
                        val retryVols = if (
                            currentTreeUri != null && rawRetryVols.any { !it.comicInfoProbed }
                        ) {
                            withContext(probeDispatcher) {
                                probeAndReconcileVolumes(
                                    context = context,
                                    treeUri = currentTreeUri,
                                    rootDisplayName = currentWorkspaceLabel,
                                    volumes = rawRetryVols,
                                    outputExistsProbe = outputExistsProbe,
                                    existingComicInfoProbe = existingComicInfoProbe,
                                )
                            }
                        } else {
                            rawRetryVols
                        }
                        val sheet = buildBatchCbzUpdateSheet(
                            retryVols,
                            archiveProbeLoader.probedByCollectionId,
                        )
                        if (updater == null || sheet.entries.isEmpty()) {
                            null
                        } else {
                            val results = withContext(Dispatchers.IO) {
                                val collected = ArrayList<Triple<String, String, CbzMetaUpdateOutcome>>(sheet.entries.size)
                                for (entry in sheet.entries) {
                                    if (!coroutineContext.isActive) break
                                    val outcome = runCatching {
                                        updater.update(
                                            plan = entry.plan,
                                            volume = entry.volume,
                                            shouldStop = { !coroutineContext.isActive },
                                            onProgress = { _, _ -> },
                                        )
                                    }.getOrElse { err ->
                                        if (err is CancellationException) throw err
                                        CbzMetaUpdateOutcome.Failed(
                                            reason = UpdateFailure.ReadFailed,
                                            detail = err.message ?: err::class.simpleName,
                                        )
                                    }
                                    collected += Triple(entry.volume.id, entry.displayName, outcome)
                                }
                                collected
                            }
                            onRefreshAfterMutation()
                            if (results.isEmpty()) null else buildCbzUpdateReport(results)
                        }
                    }
                }
                retriedReport?.let { finished -> onAppendRetried(target, finished) }
            },
            onBack = onBack,
        )
    }
}

@Composable
internal fun ShareImportRouteContent(
    currentPlan: ShareImportPlan?,
    archiveProbeLoaderProbed: Map<String, com.cyanix.pixfold.domain.source.ProbedSource>,
    saveDestinationName: String?,
    activeSession: PixFoldSession,
    resolvedArchiveIndexProbe: ArchiveIndexProbe,
    onPickSaveDestination: () -> Unit,
    onOpenCollection: (String) -> Unit,
    onBackToHome: () -> Unit,
    onPopEmpty: () -> Unit,
) {
    DestinationSurface {
        if (currentPlan == null) {
            LaunchedEffect(Unit) { onPopEmpty() }
        } else {
            ShareLandingScreen(
                plan = currentPlan,
                probedByCollectionId = archiveProbeLoaderProbed,
                saveDestinationName = saveDestinationName,
                onPickSaveDestination = onPickSaveDestination,
                onOpenCollection = { colId ->
                    val col = when (currentPlan) {
                        is ShareImportPlan.MultiArchivePicker ->
                            currentPlan.collections.firstOrNull { it.id == colId }
                        is ShareImportPlan.DirectArchiveWorkbench ->
                            currentPlan.collection.takeIf { it.id == colId }
                        is ShareImportPlan.LooseImagesWorkbench ->
                            currentPlan.collection.takeIf { it.id == colId }
                        is ShareImportPlan.UnsupportedPayload -> null
                    }
                    if (col != null) {
                        activeSession.setEndpoint(col.id, DeliveryEndpoint.PackToCbz)
                        if (col.isArchive) {
                            activeSession.archiveProbeLoader.probeSingle(col, resolvedArchiveIndexProbe)
                        }
                    }
                    onOpenCollection(colId)
                },
                onBackToHome = onBackToHome,
            )
        }
    }
}

@Composable
internal fun CollectionWorkbenchRouteContent(
    context: Context,
    collectionId: String,
    collections: List<ImageCollection>,
    activeSharePlan: ShareImportPlan?,
    shareVolumesById: Map<String, ComicVolume>,
    onShareVolumesChange: (Map<String, ComicVolume>) -> Unit,
    shareExportTreeUri: Uri?,
    shareExportDisplayName: String?,
    readyWorkspaceHandle: WorkspaceHandle?,
    workspaceHandle: WorkspaceHandle?,
    packTreeUri: Uri?,
    libraryRootPath: String,
    baseVolumes: List<ComicVolume>,
    libraryVolumes: List<ComicVolume>,
    activeSession: PixFoldSession,
    resolvedArchiveIndexProbe: ArchiveIndexProbe,
    outputExistsProbe: OutputExistsProbe?,
    existingComicInfoProbe: ExistingComicInfoProbe?,
    probeDispatcher: CoroutineDispatcher,
    settings: PixFoldSettings,
    pendingWorkbenchTab: WorkbenchTab,
    templateStore: NamingTemplateStore,
    tagLibraryState: TagLibraryState = TagLibraryState(),
    onTagLibraryChange: (TagLibraryState) -> Unit = {},
    onPickShareSaveDir: () -> Unit,
    onRefreshAfterMutation: () -> Unit,
    onRecordActivity: (kind: ActivityKind, report: ExecutionReport, workspaceName: String, treeUri: String?) -> Unit,
    onBack: () -> Unit,
) {
    val volumeLoader = activeSession.volumeLoader
    val archiveProbeLoader = activeSession.archiveProbeLoader
    val shareCollections = remember(activeSharePlan) {
        when (val plan = activeSharePlan) {
            is ShareImportPlan.DirectArchiveWorkbench -> listOf(plan.collection)
            is ShareImportPlan.MultiArchivePicker -> plan.collections
            is ShareImportPlan.LooseImagesWorkbench -> listOf(plan.collection)
            is ShareImportPlan.UnsupportedPayload, null -> emptyList()
        }
    }
    val workspaceCollection = collections.firstOrNull { it.id == collectionId }
    val sharedCollection = shareCollections.firstOrNull { it.id == collectionId }
    val isSharedTarget = workspaceCollection == null && sharedCollection != null

    LaunchedEffect(
        readyWorkspaceHandle,
        baseVolumes,
        outputExistsProbe,
        existingComicInfoProbe,
        isSharedTarget,
    ) {
        if (isSharedTarget) return@LaunchedEffect
        val handle = readyWorkspaceHandle ?: return@LaunchedEffect
        val uri = handle.treeUri.toUri()
        val rootName = handle.displayName
        volumeLoader.requestProbe(
            workspaceKey = handle.treeUri,
            rootPath = libraryRootPath,
            baseVolumes = baseVolumes,
        ) { vols ->
            probeVolumesWithSaf(
                context = context,
                treeUri = uri,
                rootDisplayName = rootName,
                volumes = vols,
                outputExistsProbe = outputExistsProbe,
                existingComicInfoProbe = existingComicInfoProbe,
            )
        }
    }
    DisposableEffect(volumeLoader) {
        onDispose { volumeLoader.cancelProbe() }
    }
    val targetCollection = workspaceCollection ?: sharedCollection
    val targetVolume = if (isSharedTarget) {
        shareVolumesById[collectionId]
    } else {
        libraryVolumes.firstOrNull { it.id == collectionId }
    }
    LaunchedEffect(readyWorkspaceHandle?.treeUri, targetCollection, isSharedTarget, resolvedArchiveIndexProbe) {
        val col = targetCollection ?: return@LaunchedEffect
        if (!col.isArchive) return@LaunchedEffect
        if (isSharedTarget) {
            archiveProbeLoader.probeSingle(col, resolvedArchiveIndexProbe)
        } else {
            val handle = readyWorkspaceHandle ?: return@LaunchedEffect
            archiveProbeLoader.syncWorkspace(handle.treeUri)
            archiveProbeLoader.probeSingle(col, resolvedArchiveIndexProbe)
        }
    }
    val targetProbedSource = targetCollection?.let { archiveProbeLoader.probedByCollectionId[it.id] }
    val isProbingTargetArchive = targetCollection != null &&
        targetCollection.isArchive &&
        archiveProbeLoader.isProbing(targetCollection.id)
    val targetPackTreeUri = if (isSharedTarget) {
        shareExportTreeUri ?: packTreeUri
    } else {
        packTreeUri
    }
    val targetRootLabel = if (isSharedTarget) {
        shareExportDisplayName ?: workspaceHandle?.displayName.orEmpty()
    } else {
        workspaceHandle?.displayName.orEmpty()
    }
    var sharePackEpoch by remember(collectionId) { mutableIntStateOf(0) }
    val latestShareVolumes by rememberUpdatedState(shareVolumesById)
    val latestLibraryVolumes by rememberUpdatedState(libraryVolumes)
    LaunchedEffect(
        isSharedTarget,
        targetPackTreeUri,
        targetRootLabel,
        activeSharePlan,
        outputExistsProbe,
        existingComicInfoProbe,
        sharePackEpoch,
    ) {
        if (!isSharedTarget) return@LaunchedEffect
        val uri = targetPackTreeUri ?: return@LaunchedEffect
        val snapshot = latestShareVolumes.values.toList()
        if (snapshot.isEmpty()) return@LaunchedEffect
        val probed = withContext(probeDispatcher) {
            probeVolumesWithSaf(
                context = context,
                treeUri = uri,
                rootDisplayName = targetRootLabel,
                volumes = snapshot,
                outputExistsProbe = outputExistsProbe,
                existingComicInfoProbe = existingComicInfoProbe,
            )
        }
        if (!coroutineContext.isActive) return@LaunchedEffect
        val probedById = probed.associateBy { it.id }
        onShareVolumesChange(
            latestShareVolumes.mapValues { (id, current) ->
                val p = probedById[id] ?: return@mapValues current
                mergeExportDirProbe(current, p)
            },
        )
    }
    LaunchedEffect(
        targetVolume?.id,
        targetVolume?.cbzFileName,
        targetVolume?.outputDir,
        targetPackTreeUri,
        targetRootLabel,
        outputExistsProbe,
    ) {
        val vol = targetVolume ?: return@LaunchedEffect
        val uri = targetPackTreeUri ?: return@LaunchedEffect
        if (vol.existingOutputNames != null && outputExistsProbe == null) return@LaunchedEffect
        val probed = withContext(probeDispatcher) {
            markOutputExistsWithSaf(
                context = context,
                treeUri = uri,
                rootDisplayName = targetRootLabel,
                volumes = listOf(vol),
                outputExistsProbe = outputExistsProbe,
            ).singleOrNull()
        } ?: return@LaunchedEffect
        if (!coroutineContext.isActive) return@LaunchedEffect
        if (isSharedTarget) {
            val current = latestShareVolumes[vol.id] ?: return@LaunchedEffect
            if (current.cbzFileName != vol.cbzFileName || current.outputDir != vol.outputDir) return@LaunchedEffect
            if (current.outputExists == probed.outputExists && current.existingOutputNames == probed.existingOutputNames) return@LaunchedEffect
            onShareVolumesChange(
                latestShareVolumes + (vol.id to current.copy(
                    outputExists = probed.outputExists,
                    existingOutputNames = probed.existingOutputNames,
                )),
            )
        } else {
            val current = latestLibraryVolumes.firstOrNull { it.id == vol.id } ?: return@LaunchedEffect
            if (current.cbzFileName != vol.cbzFileName || current.outputDir != vol.outputDir) return@LaunchedEffect
            if (current.outputExists == probed.outputExists && current.existingOutputNames == probed.existingOutputNames) return@LaunchedEffect
            volumeLoader.applyUserEdit(
                latestLibraryVolumes.map {
                    if (it.id == vol.id) {
                        it.copy(
                            outputExists = probed.outputExists,
                            existingOutputNames = probed.existingOutputNames,
                        )
                    } else {
                        it
                    }
                },
            )
        }
    }
    val renameActions = remember(isSharedTarget, packTreeUri) {
        if (isSharedTarget) null else packTreeUri?.let { SafRenameActions(context) }
    }
    val undoActions = remember(isSharedTarget, packTreeUri) {
        if (isSharedTarget) null else packTreeUri?.let { SafUndoActions(context) }
    }
    val workbenchPackExecutor = remember(targetPackTreeUri, targetRootLabel) {
        targetPackTreeUri?.let { uri ->
            SafPackExecutor(
                context = context,
                treeUri = uri,
                rootDisplayName = targetRootLabel,
            )
        }
    }
    val workbenchForegroundLauncher = remember(targetPackTreeUri, targetRootLabel, collectionId) {
        targetPackTreeUri?.let { uri ->
            com.cyanix.pixfold.ui.library.ForegroundPackLauncher(
                treeUri = uri.toString(),
                rootDisplayName = targetRootLabel,
                workspaceName = targetRootLabel,
                ownerTag = "workbench:$collectionId",
                enqueue = { req -> PackTaskService.enqueue(context, req) },
            )
        }
    }
    DestinationSurface {
        CollectionWorkbenchScreen(
            collection = targetCollection,
            volume = targetVolume,
            rootPath = if (isSharedTarget) targetRootLabel else libraryRootPath,
            organizeState = activeSession.organizeState,
            onOrganizeStateChange = { activeSession.organizeState = it },
            namingState = activeSession.namingState,
            onNamingStateChange = { activeSession.namingState = it },
            endpoint = targetCollection?.let { activeSession.endpointFor(it) }
                ?: DeliveryEndpoint.OrganizeToFolder,
            onEndpointChange = { next ->
                if (targetCollection != null) {
                    activeSession.setEndpoint(targetCollection.id, next)
                }
            },
            onVolumeChange = { updated ->
                if (isSharedTarget) {
                    onShareVolumesChange(shareVolumesById + (updated.id to updated))
                } else {
                    volumeLoader.applyUserEdit(
                        libraryVolumes.map { if (it.id == updated.id) updated else it },
                    )
                }
            },
            onBack = onBack,
            initialTab = pendingWorkbenchTab,
            initialSortMode = activeSession.activeSortMode,
            onSortModeChange = { activeSession.activeSortMode = it },
            portraitDefaultColumns = settings.portraitDefaultColumns,
            landscapeDefaultColumns = settings.landscapeDefaultColumns,
            previewImageSource = activeSession.previewImageSource,
            renameActions = renameActions,
            undoActions = undoActions,
            packExecutor = workbenchPackExecutor,
            foregroundPackLauncher = workbenchForegroundLauncher,
            probedSource = targetProbedSource,
            isProbingArchive = isProbingTargetArchive,
            onResetCollection = {
                if (targetCollection != null) {
                    activeSession.clearEndpoint(targetCollection.id)
                    activeSession.clearBookEditDraft(targetCollection.id)
                    activeSession.organizeState = resetSingleCollectionOrganize(
                        activeSession.organizeState,
                        targetCollection,
                    )
                    val imageIds = targetCollection.images.mapTo(HashSet()) { it.id }
                    activeSession.namingState = activeSession.namingState.copy(
                        overrides = activeSession.namingState.overrides - imageIds,
                    )
                    baseVolumes.firstOrNull { it.id == targetCollection.id }?.let { base ->
                        volumeLoader.applyUserEdit(
                            libraryVolumes.map { if (it.id == base.id) base else it },
                        )
                    }
                }
            },
            tagLibraryState = tagLibraryState,
            onTagLibraryChange = onTagLibraryChange,
            onOpenInFileManager = targetPackTreeUri?.let { uri ->
                { openWorkspaceInFileManager(context, uri) }
            },
            onWorkspaceMutated = {
                if (!isSharedTarget) onRefreshAfterMutation()
            },
            onActivityRecorded = { kind, report ->
                if (isSharedTarget && kind == ActivityKind.Package) {
                    sharePackEpoch++
                }
                onRecordActivity(
                    kind,
                    report,
                    if (isSharedTarget) targetRootLabel else workspaceHandle?.displayName.orEmpty(),
                    targetPackTreeUri?.toString(),
                )
            },
            namingTemplateStore = templateStore,
            persistedBookEditDraft = targetCollection?.let { activeSession.bookEditDraftFor(it.id) },
            onPersistBookEditDraft = { next ->
                if (targetCollection != null) {
                    activeSession.setBookEditDraft(targetCollection.id, next)
                }
            },
            shareSource = if (isSharedTarget) activeSharePlan?.source else null,
            saveDestinationName = if (isSharedTarget) targetRootLabel.ifBlank { null } else null,
            onPickSaveDestination = if (isSharedTarget) onPickShareSaveDir else null,
        )
    }
}

@Composable
internal fun ActivityCompletionSnackbar(
    snackRec: ActivityRecord,
    context: Context,
    packTreeUri: Uri?,
    appScope: CoroutineScope,
    onDismiss: () -> Unit,
    onOpenActivityDetail: (String) -> Unit,
    onMarkUndone: (recordId: String, opCount: Int) -> Unit,
    onRefreshAfterMutation: () -> Unit,
) {
    val density = LocalDensity.current
    val bottomBarHeightPx = LocalBottomBarInsetRegistry.current.bottomInsetPx
    val bottomBarHeight = with(density) { bottomBarHeightPx.toDp() }
    val bottomPadding = if (bottomBarHeight > 0.dp) bottomBarHeight + 12.dp else 16.dp
    Box(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(pixFoldSafeDrawingInsets())
            .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = bottomPadding),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.inverseSurface,
            contentColor = MaterialTheme.colorScheme.inverseOnSurface,
            shadowElevation = 4.dp,
            modifier = Modifier
                .fillMaxWidth()
                .testTag(TAG_ACTIVITY_SNACKBAR),
        ) {
            AdaptiveSnackbarLayout(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                message = {
                    val kindLabel = activityKindLabel(snackRec.kind)
                    val messageText = when {
                        snackRec.isCancelledRun -> stringResource(
                            R.string.activity_snackbar_cancelled,
                            kindLabel,
                            snackRec.succeededCount,
                            snackRec.cancelledCount,
                        )
                        snackRec.failedCount > 0 -> stringResource(
                            R.string.activity_snackbar_done,
                            kindLabel,
                            snackRec.succeededCount,
                            snackRec.failedCount,
                        )
                        snackRec.succeededCount == 0 && snackRec.skippedCount > 0 -> stringResource(
                            R.string.activity_snackbar_done_skipped,
                            kindLabel,
                            snackRec.skippedCount,
                        )
                        else -> stringResource(
                            R.string.activity_snackbar_done_clean,
                            kindLabel,
                            snackRec.succeededCount,
                        )
                    }
                    Text(
                        text = messageText,
                        style = MaterialTheme.typography.bodyMedium.withTnum(),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag(TAG_ACTIVITY_SNACKBAR_MESSAGE),
                    )
                },
                actions = {
                    Row(
                        modifier = Modifier.testTag(TAG_ACTIVITY_SNACKBAR_ACTIONS),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextButton(
                            onClick = {
                                onDismiss()
                                onOpenActivityDetail(snackRec.id)
                            },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.activity_snackbar_view),
                                color = MaterialTheme.colorScheme.inversePrimary,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                        if (snackRec.canUndo) {
                            TextButton(
                                onClick = {
                                    onDismiss()
                                    if (snackRec.report.needsUndoWarning) {
                                        onOpenActivityDetail(snackRec.id)
                                    } else {
                                        val undoRec = undoRecordOf(snackRec.report, UndoScope.ThisRun)
                                        if (undoRec != null) {
                                            if (snackRec.kind == ActivityKind.Rename &&
                                                packTreeUri != null &&
                                                undoRec.ops.any { it.uri != null }
                                            ) {
                                                appScope.launch {
                                                    val res = withContext(Dispatchers.IO) {
                                                        performUndoReal(undoRec, SafUndoActions(context))
                                                    }
                                                    if (res.applied) {
                                                        onMarkUndone(snackRec.id, undoRec.opCount)
                                                    }
                                                    onRefreshAfterMutation()
                                                }
                                            } else {
                                                // 非真实文件级撤销：跳转活动详情由用户显式核对，不静默标成已撤销。
                                                onOpenActivityDetail(snackRec.id)
                                            }
                                        }
                                    }
                                },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.activity_snackbar_undo),
                                    color = MaterialTheme.colorScheme.errorContainer,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                    }
                },
            )
        }
    }
}
