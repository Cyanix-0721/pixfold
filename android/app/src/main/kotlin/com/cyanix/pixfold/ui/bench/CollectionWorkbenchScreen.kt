package com.cyanix.pixfold.ui.bench

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cyanix.pixfold.R
import com.cyanix.pixfold.data.task.ForegroundTaskKind
import com.cyanix.pixfold.data.task.PackTaskBus
import com.cyanix.pixfold.data.task.PackTaskRequest
import com.cyanix.pixfold.data.task.PackTaskSettled
import com.cyanix.pixfold.data.task.PackTaskState
import com.cyanix.pixfold.data.task.TaskNotificationTarget
import com.cyanix.pixfold.domain.bench.ActivityKind
import com.cyanix.pixfold.domain.bench.BookEditDraft
import com.cyanix.pixfold.domain.bench.DeliveryEndpoint
import com.cyanix.pixfold.domain.bench.InMemoryNamingTemplateStore
import com.cyanix.pixfold.domain.bench.TagLibraryState
import com.cyanix.pixfold.domain.bench.NamingTemplateStore
import com.cyanix.pixfold.domain.bench.ShareSourceInfo
import com.cyanix.pixfold.domain.bench.WorkbenchTab
import com.cyanix.pixfold.domain.bench.applyAddPages
import com.cyanix.pixfold.domain.bench.applyBookEditToVolume
import com.cyanix.pixfold.domain.bench.applyNamingTemplate
import com.cyanix.pixfold.domain.bench.applyReplacePairs
import com.cyanix.pixfold.domain.bench.createUserNamingTemplate
import com.cyanix.pixfold.domain.bench.deleteUserTemplate
import com.cyanix.pixfold.domain.bench.initialBookEditDraft
import com.cyanix.pixfold.domain.bench.markTemplateUsed
import com.cyanix.pixfold.domain.bench.summarizeCbzDelivery
import com.cyanix.pixfold.domain.bench.summarizeFolderDelivery
import com.cyanix.pixfold.domain.bench.toggleTemplateFavorite
import com.cyanix.pixfold.domain.comic.parseVolumeNumber
import com.cyanix.pixfold.domain.library.LibraryState
import com.cyanix.pixfold.domain.model.ComicVolume
import com.cyanix.pixfold.domain.model.ImageCollection
import com.cyanix.pixfold.domain.model.NamingState
import com.cyanix.pixfold.domain.model.SourceItem
import com.cyanix.pixfold.domain.model.defaultRule
import com.cyanix.pixfold.domain.model.effectiveScheme
import com.cyanix.pixfold.domain.naming.buildProposals
import com.cyanix.pixfold.domain.naming.setOverride
import com.cyanix.pixfold.domain.organize.OrganizeState
import com.cyanix.pixfold.domain.organize.applyRuleToCollection
import com.cyanix.pixfold.domain.organize.organizeStateOf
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
import com.cyanix.pixfold.domain.plan.effectiveDangerActions
import com.cyanix.pixfold.domain.plan.executePackagePlans
import com.cyanix.pixfold.domain.plan.generalSummaryLines
import com.cyanix.pixfold.domain.plan.organizeDangerActions
import com.cyanix.pixfold.domain.plan.performUndo
import com.cyanix.pixfold.domain.plan.performUndoReal
import com.cyanix.pixfold.domain.plan.renameSummaryLines
import com.cyanix.pixfold.domain.plan.startConfirmFlow
import com.cyanix.pixfold.domain.plan.undoRecordOf
import com.cyanix.pixfold.domain.sort.PageOrderState
import com.cyanix.pixfold.domain.sort.pageOrderOf
import com.cyanix.pixfold.domain.source.ProbedSource
import com.cyanix.pixfold.domain.task.CancellationToken
import com.cyanix.pixfold.domain.task.TaskProgress
import com.cyanix.pixfold.domain.text.Msg
import com.cyanix.pixfold.ui.components.BottomUpSheet
import com.cyanix.pixfold.ui.components.LocalPixFoldAnimatedVisibilityScope
import com.cyanix.pixfold.ui.components.PixFoldPaneNavItem
import com.cyanix.pixfold.ui.components.PixFoldResponsiveContainer
import com.cyanix.pixfold.ui.components.PixFoldTwoPaneScaffold
import com.cyanix.pixfold.ui.library.ForegroundPackLauncher
import com.cyanix.pixfold.ui.library.PackExecutorPort
import com.cyanix.pixfold.ui.library.PackLiveProgress
import com.cyanix.pixfold.ui.library.PackUiOutcome
import com.cyanix.pixfold.ui.library.PackUiPreflight
import com.cyanix.pixfold.ui.library.executePackWithLiveProgress
import com.cyanix.pixfold.ui.organize.SortRuleEditor
import com.cyanix.pixfold.ui.organize.ViewMode
import com.cyanix.pixfold.ui.plan.UndoScopeDialog
import com.cyanix.pixfold.ui.preview.ImagePreview
import com.cyanix.pixfold.ui.preview.PreviewRename
import com.cyanix.pixfold.ui.workspace.ThumbnailSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import com.cyanix.pixfold.ui.theme.pixFoldSafeDrawingInsets

const val TAG_WORKBENCH_ROOT = "workbench-root"
const val TAG_WORKBENCH_BACK = "workbench-back"
const val TAG_WORKBENCH_MORE = "workbench-more"
const val TAG_WORKBENCH_TAB_PAGES = "workbench-tab-pages"
const val TAG_WORKBENCH_TAB_INFO = "workbench-tab-info"
const val TAG_WORKBENCH_TAB_DELIVERY = "workbench-tab-delivery"
const val TAG_WORKBENCH_ENDPOINT_FOLDER = "workbench-endpoint-folder"
const val TAG_WORKBENCH_ENDPOINT_CBZ = "workbench-endpoint-cbz"
const val TAG_WORKBENCH_FOLDER_PLAN = "workbench-folder-plan"
const val TAG_WORKBENCH_SWITCH_TO_CBZ = "workbench-switch-to-cbz"
const val TAG_WORKBENCH_ARCHIVE_LOADING = "workbench-archive-loading"
const val TAG_WORKBENCH_ARCHIVE_EMPTY = "workbench-archive-empty"
const val TAG_WORKBENCH_ARCHIVE_READONLY_HINT = "workbench-archive-readonly-hint"
const val TAG_WORKBENCH_MISSING_COMICINFO_BANNER = "workbench-missing-comicinfo-banner"
const val TAG_WORKBENCH_GO_FILL_METADATA = "workbench-go-fill-metadata"
const val TAG_WORKBENCH_ARCHIVE_NO_INPLACE = "workbench-archive-no-inplace"
const val TAG_WORKBENCH_ARCHIVE_SWITCH_TO_CBZ = "workbench-archive-switch-to-cbz"
const val TAG_WORKBENCH_SHARE_NO_INPLACE = "workbench-share-no-inplace"
const val TAG_WORKBENCH_FOLDER_SUMMARY = "workbench-folder-summary"
const val TAG_WORKBENCH_FOLDER_RESULT_BANNER = "workbench-folder-result-banner"
const val TAG_WORKBENCH_OPEN_FILE_MANAGER = "workbench-open-file-manager"
const val TAG_WORKBENCH_OPEN_FILE_MANAGER_ERROR = "workbench-open-file-manager-error"
const val TAG_WORKBENCH_BACK_TO_PAGES = "workbench-back-to-pages"
const val TAG_WORKBENCH_CBZ_SUMMARY = "workbench-cbz-summary"
const val TAG_WORKBENCH_CBZ_GO_INFO = "workbench-cbz-go-info"

/** [WorkbenchTab] 的配置变更保存器（按 ordinal 存取，不依赖 Java 序列化，R8 安全）。 */
internal val WorkbenchTabSaver: Saver<WorkbenchTab, Int> = Saver(
    save = { it.ordinal },
    restore = { WorkbenchTab.entries.getOrElse(it) { WorkbenchTab.Pages } },
)

/** [BookEditPickAction] 的配置变更保存器（按 ordinal 存取，不依赖 Java 序列化，R8 安全）。 */
internal val BookEditPickActionSaver: Saver<BookEditPickAction?, Int> = Saver(
    save = { it?.ordinal ?: -1 },
    restore = { BookEditPickAction.entries.getOrNull(it) },
)

private val BookEditStringSetSaver: Saver<Set<String>, ArrayList<String>> = Saver(
    save = { ArrayList(it) },
    restore = { it.toSet() },
)

/**
 * 图集工作台（S1 三段壳）：紧凑封面头 + `页面 / 信息 / 交付` 分段。
 *
 * - 算法一行不动：直接内嵌既有 [SortAndPreviewPage]、[ImagePreview]、[MetadataPage]、
 *   [NamingPage]、[RenamePlanPage] 与 [PackPreviewPage]（均传 `contentInsets = WindowInsets(0)`）。
 * - 终点隔离：终点为 [DeliveryEndpoint.OrganizeToFolder] 时，「信息」与「交付」绝不渲染 ComicInfo 字段。
 */
@OptIn(ExperimentalSharedTransitionApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun CollectionWorkbenchScreen(
    collection: ImageCollection?,
    volume: ComicVolume?,
    rootPath: String,
    organizeState: OrganizeState,
    onOrganizeStateChange: (OrganizeState) -> Unit,
    namingState: NamingState,
    onNamingStateChange: (NamingState) -> Unit,
    endpoint: DeliveryEndpoint,
    onEndpointChange: (DeliveryEndpoint) -> Unit,
    onVolumeChange: (ComicVolume) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    initialTab: WorkbenchTab = WorkbenchTab.Pages,
    initialSortMode: ViewMode = ViewMode.Grid,
    onSortModeChange: (ViewMode) -> Unit = {},
    portraitDefaultColumns: Int? = null,
    landscapeDefaultColumns: Int? = null,
    previewImageSource: ThumbnailSource? = null,
    renameActions: RenameActions? = null,
    undoActions: UndoActions? = null,
    packExecutor: PackExecutorPort? = null,
    foregroundPackLauncher: ForegroundPackLauncher? = null,
    probedSource: ProbedSource? = null,
    isProbingArchive: Boolean = false,
    onResetCollection: () -> Unit = {},
    onOpenInFileManager: (() -> Boolean)? = null,
    onWorkspaceMutated: () -> Unit = {},
    onActivityRecorded: (ActivityKind, ExecutionReport) -> Unit = { _, _ -> },
    namingTemplateStore: NamingTemplateStore? = null,
    tagLibraryState: TagLibraryState = TagLibraryState(),
    onTagLibraryChange: (TagLibraryState) -> Unit = {},
    /** S7 改书注入缝：仅用于单测/预览直达编辑态或提供外部图片列表。 */
    initialBookEditMode: Boolean = false,
    initialBookEditDraft: BookEditDraft? = null,
    persistedBookEditDraft: BookEditDraft? = null,
    onPersistBookEditDraft: ((BookEditDraft?) -> Unit)? = null,
    onPickExternalImages: ((onPicked: (List<SourceItem>) -> Unit) -> Unit)? = null,
    /** 仅用于单测/预览直达文件夹整理终态。 */
    initialRenameReport: ExecutionReport? = null,
    /** S8 分享入口只读副本提示与另存目录选择缝（默认 null，不改变常规工作区行为）。 */
    shareSource: ShareSourceInfo? = null,
    saveDestinationName: String? = null,
    onPickSaveDestination: (() -> Unit)? = null,
    contentInsets: WindowInsets = pixFoldSafeDrawingInsets(),
) {
    val colId = collection?.id
    var activeTab by rememberSaveable(colId, initialTab, stateSaver = WorkbenchTabSaver) {
        mutableStateOf(initialTab)
    }
    var previewIndex by rememberSaveable(colId) { mutableStateOf<Int?>(null) }
    var menuExpanded by remember { mutableStateOf(false) }
    var resetEpoch by remember(colId) { mutableIntStateOf(0) }

    // S5 命名模板与排序弹层（工作台整理到文件夹内复用）
    val effectiveTemplateStore = remember(namingTemplateStore) {
        namingTemplateStore ?: InMemoryNamingTemplateStore()
    }
    var userTemplates by remember(effectiveTemplateStore) {
        mutableStateOf(effectiveTemplateStore.loadUserTemplates())
    }
    var folderSortSheetOpen by remember(colId) { mutableStateOf(false) }
    var folderTemplateSheetOpen by remember(colId) { mutableStateOf(false) }

    // 整理到文件夹的本地执行态
    var folderPlanMode by rememberSaveable(colId) { mutableStateOf(false) }
    var folderSummaryExpanded by rememberSaveable(colId) { mutableStateOf(false) }
    var folderConflictOnly by remember(colId) { mutableStateOf(false) }
    var folderSchemeSheetOpen by remember(colId) { mutableStateOf(false) }
    var folderRenameUndone by remember(colId, initialRenameReport) { mutableStateOf(false) }
    var folderUndoScopeDialogOpen by remember(colId) { mutableStateOf(false) }
    var packUndoScopeDialogOpen by remember(colId) { mutableStateOf(false) }
    var sortModeState by remember(colId, initialSortMode) { mutableStateOf(initialSortMode) }
    var sortColumnOverride by remember(colId) { mutableStateOf<Int?>(null) }
    var sortRuleSheetOpen by remember(colId) { mutableStateOf(false) }
    var bookEditChangedOnly by rememberSaveable(colId) { mutableStateOf(false) }
    var renameCleanEmptyDirs by remember(colId) { mutableStateOf(false) }
    var renameConfirmFlow by remember(colId) { mutableStateOf(ConfirmFlowState()) }
    var renameReport by remember(colId) { mutableStateOf<ExecutionReport?>(initialRenameReport) }
    var renameUndoMessage by remember(colId) { mutableStateOf<Msg?>(null) }
    var openFileManagerFailed by remember(colId, renameReport) { mutableStateOf(false) }
    var renameExecuting by remember(colId) { mutableStateOf(false) }
    var renameUndoing by remember(colId) { mutableStateOf(false) }
    val renameProgressState = remember(colId) { mutableStateOf<TaskProgress?>(null) }
    var renameCancelToken by remember(colId) { mutableStateOf<CancellationToken?>(null) }

    // 打包成 CBZ 的本地执行态
    var packConflictPolicy by remember(colId) { mutableStateOf(OutputConflictPolicy.Rename) }
    var packSourcePolicy by remember(colId) { mutableStateOf(SourcePolicy.Keep) }
    var packCleanEmptyDirs by remember(colId) { mutableStateOf(false) }
    var packConfirmFlow by remember(colId) { mutableStateOf(ConfirmFlowState()) }
    var packReport by remember(colId) { mutableStateOf<ExecutionReport?>(null) }
    var packUndoMessage by remember(colId) { mutableStateOf<Msg?>(null) }
    var packExecuting by remember(colId) { mutableStateOf(false) }
    var packCancelling by remember(colId) { mutableStateOf(false) }
    val packLiveProgressState = remember(colId) { mutableStateOf<PackLiveProgress?>(null) }
    var packError by remember(colId) { mutableStateOf<String?>(null) }
    var packCancelToken by remember(colId) { mutableStateOf<CancellationToken?>(null) }
    var packPreflight by remember(colId) { mutableStateOf<PackUiPreflight?>(null) }

    val scope = rememberCoroutineScope()
    val resources = LocalResources.current
    val context = LocalContext.current
    val currentPackExecutor by rememberUpdatedState(packExecutor)
    val currentForegroundLauncher by rememberUpdatedState(foregroundPackLauncher)
    val busState by PackTaskBus.state.collectAsState()
    val fgPackRunning = (busState as? PackTaskState.Running)?.takeIf {
        foregroundPackLauncher != null &&
            it.ownerTag == foregroundPackLauncher.ownerTag &&
            it.kind == ForegroundTaskKind.Pack
    }

    LaunchedEffect(busState, foregroundPackLauncher?.ownerTag) {
        val owner = foregroundPackLauncher?.ownerTag ?: return@LaunchedEffect
        val outcome = PackTaskBus.consumeResultFor(owner) ?: return@LaunchedEffect
        when (outcome) {
            is PackTaskSettled.Done -> {
                packReport = outcome.report
                onActivityRecorded(ActivityKind.Package, outcome.report)
                onWorkspaceMutated()
            }
            is PackTaskSettled.Cancelled -> {
                packReport = outcome.report
                onActivityRecorded(ActivityKind.Package, outcome.report)
                onWorkspaceMutated()
            }
            is PackTaskSettled.Rejected -> packError = outcome.message
            is PackTaskSettled.Error -> packError = outcome.message
            is PackTaskSettled.MetaUpdateDone -> Unit
        }
    }

    // S7 改书草稿与弹层状态（抽出纯函数避免超长 Composable 内 FIR safe-call DFA 爆炸）
    val baseBookPages = remember(collection, probedSource) {
        baseBookPagesOf(collection, probedSource)
    }
    var bookEditMode by rememberSaveable(colId, initialBookEditMode) {
        mutableStateOf(initialBookEditMode)
    }
    var localBookEditDraft by remember(colId, initialBookEditDraft) {
        mutableStateOf(
            initialBookEditDraft ?: persistedBookEditDraft ?: initialBookEditDraft(baseBookPages),
        )
    }
    val bookEditDraft = if (initialBookEditDraft == null && persistedBookEditDraft != null) {
        persistedBookEditDraft
    } else {
        localBookEditDraft
    }
    fun updateBookEditDraft(next: BookEditDraft) {
        localBookEditDraft = next
        onPersistBookEditDraft?.invoke(next)
    }
    LaunchedEffect(colId, baseBookPages, initialBookEditDraft) {
        if (initialBookEditDraft == null &&
            !bookEditDraft.hasChanges &&
            bookEditDraft.basePages != baseBookPages
        ) {
            localBookEditDraft = initialBookEditDraft(baseBookPages)
        }
    }
    var bookEditSelectedIds by rememberSaveable(colId, stateSaver = BookEditStringSetSaver) {
        mutableStateOf<Set<String>>(emptySet())
    }
    var pendingAddItems by remember(colId) { mutableStateOf<List<SourceItem>?>(null) }
    var pendingReplaceItems by remember(colId) { mutableStateOf<List<SourceItem>?>(null) }
    var pendingPickAction by rememberSaveable(colId, stateSaver = BookEditPickActionSaver) {
        mutableStateOf<BookEditPickAction?>(null)
    }
    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        val action = pendingPickAction
        pendingPickAction = null
        if (action != null && uris.isNotEmpty() && colId != null) {
            scope.launch {
                val picked = withContext(Dispatchers.IO) {
                    uris.mapIndexed { idx, uri ->
                        resolvePickedImageItem(context, colId, uri, idx)
                    }
                }
                if (picked.isNotEmpty()) {
                    when (action) {
                        BookEditPickAction.Add -> pendingAddItems = picked
                        BookEditPickAction.Replace -> pendingReplaceItems = picked
                    }
                }
            }
        }
    }
    fun pickImagesForEdit(action: BookEditPickAction, onPicked: (List<SourceItem>) -> Unit) {
        if (onPickExternalImages != null) {
            onPickExternalImages(onPicked)
        } else {
            pendingPickAction = action
            imagePicker.launch(arrayOf("image/*"))
        }
    }
    val emitVolumeEdit: (ComicVolume) -> Unit = { updated ->
        val base = volume
        if (base != null && (bookEditDraft.hasChanges || collection?.isArchive == true)) {
            onVolumeChange(
                updated.copy(
                    pages = base.pages,
                    pageOrder = base.pageOrder,
                    included = base.included,
                ),
            )
        } else {
            onVolumeChange(updated)
        }
    }
    val effectiveVolume = remember(volume, collection, baseBookPages, bookEditDraft, shareSource, organizeState) {
        volume?.let { base ->
            when {
                bookEditDraft.hasChanges -> applyBookEditToVolume(base, bookEditDraft)
                collection?.isArchive == true && baseBookPages.isNotEmpty() -> base.copy(
                    pages = baseBookPages,
                    pageOrder = PageOrderState(
                        images = baseBookPages,
                        rule = base.pageOrder.rule,
                        order = baseBookPages,
                    ),
                    included = true,
                )
                shareSource != null && collection != null && !collection.isArchive -> {
                    val looseOrder = organizeState.orders[collection.id]
                        ?: pageOrderOf(collection.images, organizeState.batchRule)
                    base.copy(
                        pages = looseOrder.order,
                        pageOrder = looseOrder,
                        included = looseOrder.order.isNotEmpty(),
                    )
                }
                else -> base.copy(included = base.pages.isNotEmpty())
            }
        }
    }

    // 大图预览打开时拦截返回键，优先关预览而不退工作台。
    BackHandler(enabled = previewIndex != null) {
        previewIndex = null
    }

    val scopedLibraryState = remember(rootPath, effectiveVolume) {
        if (effectiveVolume != null) {
            LibraryState(
                rootPath = rootPath,
                volumes = listOf(effectiveVolume),
                activeVolumeId = effectiveVolume.id,
            )
        } else {
            LibraryState(rootPath = rootPath, volumes = emptyList(), activeVolumeId = "")
        }
    }

    // 切入交付 + 打包成 CBZ 时按需跑只读预检
    LaunchedEffect(activeTab, endpoint, effectiveVolume, packConflictPolicy, packSourcePolicy) {
        if (activeTab != WorkbenchTab.Delivery || endpoint != DeliveryEndpoint.PackToCbz) {
            return@LaunchedEffect
        }
        val executor = currentPackExecutor ?: return@LaunchedEffect
        val targetVolume = effectiveVolume ?: return@LaunchedEffect
        packPreflight = null
        val plans = buildPackagePlans(listOf(targetVolume), packConflictPolicy, packSourcePolicy)
        packPreflight = runCatching { executor.preflight(plans) }.getOrElse { err ->
            PackUiPreflight.Unavailable(err.message ?: err::class.simpleName ?: "")
        }
    }

    val effectivePackExecuting = packExecuting || fgPackRunning != null
    val effectivePackCancelling = if (fgPackRunning != null) fgPackRunning.cancelling else packCancelling
    val effectivePackLiveProgressProvider: () -> PackLiveProgress? = {
        if (fgPackRunning != null) {
            PackLiveProgress(
                progress = fgPackRunning.progress,
                pageDone = fgPackRunning.pageDone,
                pageTotal = fgPackRunning.pageTotal,
                pagePhase = fgPackRunning.pagePhase,
                volumeLabel = fgPackRunning.currentItemName
                    ?: effectiveVolume?.dirPath?.ifEmpty { effectiveVolume.cbzFileName },
            )
        } else {
            packLiveProgressState.value
        }
    }

    val startPackExecution: (List<com.cyanix.pixfold.domain.plan.VolumePackPlan>) -> Unit = { plans ->
        val fgLauncher = currentForegroundLauncher
        val executor = currentPackExecutor
        if (fgLauncher != null) {
            packError = null
            val request = PackTaskRequest(
                treeUri = fgLauncher.treeUri,
                rootDisplayName = fgLauncher.rootDisplayName,
                plans = plans,
                workspaceName = fgLauncher.workspaceName,
                ownerTag = fgLauncher.ownerTag,
                returnTarget = TaskNotificationTarget.ResumeCurrentScreen,
            )
            val accepted = try {
                fgLauncher.enqueue(request)
            } catch (err: Exception) {
                packError = err.message ?: resources.getString(R.string.pack_error_unknown)
                null
            }
            if (accepted == false) {
                packError = resources.getString(R.string.pack_error_busy)
            }
        } else if (executor == null) {
            val finished = executePackagePlans(plans)
            packReport = finished
            onActivityRecorded(ActivityKind.Package, finished)
        } else {
            val token = CancellationToken()
            packCancelToken = token
            packExecuting = true
            packCancelling = false
            packLiveProgressState.value = null
            packError = null
            scope.launch {
                val outcome = try {
                    executePackWithLiveProgress(
                        executor = executor,
                        plans = plans,
                        token = token,
                        onLiveProgress = { p -> packLiveProgressState.value = p },
                    )
                } finally {
                    packExecuting = false
                    packCancelling = false
                    packCancelToken = null
                    packLiveProgressState.value = null
                }
                when (outcome) {
                    is PackUiOutcome.Done -> {
                        packReport = outcome.report
                        onActivityRecorded(ActivityKind.Package, outcome.report)
                        onWorkspaceMutated()
                    }
                    is PackUiOutcome.Rejected -> {
                        packError = workbenchRejectionText(resources, outcome)
                    }
                    is PackUiOutcome.Error -> packError = outcome.message
                }
            }
        }
    }

    val cancelPackExecution: () -> Unit = {
        if (fgPackRunning != null) {
            PackTaskBus.requestCancel()
        } else {
            packCancelling = true
            packCancelToken?.cancel()
        }
    }

    Surface(
        modifier = modifier
            .fillMaxSize()
            .testTag(TAG_WORKBENCH_ROOT),
        color = MaterialTheme.colorScheme.surface,
    ) {
        if (collection == null) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(contentInsets),
            ) {
                BookplateTopBar(
                    title = stringResource(R.string.workbench_missing_title),
                    onBack = onBack,
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                ) {
                    QuietSection {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                text = stringResource(R.string.workbench_missing_title),
                                style = MaterialTheme.typography.titleMediumEmphasized,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = stringResource(R.string.workbench_missing_body),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Button(
                                onClick = onBack,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp),
                            ) {
                                Text(stringResource(R.string.workbench_menu_back_to_shelf))
                            }
                        }
                    }
                }
            }
            return@Surface
        }

        val isArchive = collection.isArchive
        val archiveEntries = if (isArchive) probedSource?.entries.orEmpty() else emptyList()
        val archiveReadOnlyCollection = remember(collection, archiveEntries) {
            if (isArchive && archiveEntries.isNotEmpty()) {
                collection.copy(images = archiveEntries)
            } else {
                null
            }
        }
        val archiveOrganizeState = remember(archiveReadOnlyCollection) {
            archiveReadOnlyCollection?.let { organizeStateOf(listOf(it)) }
        }
        val pageOrderState = organizeState.orders[collection.id]
            ?: pageOrderOf(collection.images, organizeState.batchRule)
        val effectiveOrganizeState = remember(organizeState, collection.id, pageOrderState) {
            if (collection.id in organizeState.orders) {
                organizeState
            } else {
                organizeState.copy(orders = organizeState.orders + (collection.id to pageOrderState))
            }
        }
        val pageOrder = if (isArchive) {
            archiveReadOnlyCollection?.let { archiveOrganizeState?.orders?.get(it.id)?.order } ?: archiveEntries
        } else {
            pageOrderState.order
        }
        val volumeNumber = if (volume != null) volume.volume else parseVolumeNumber(collection.name)
        val volumeMark = volumeNumber?.toString()?.padStart(2, '0')
        val folderSummary = remember(collection, pageOrderState, namingState, rootPath) {
            summarizeFolderDelivery(collection, pageOrderState, namingState, rootPath)
        }
        val cbzSummary = remember(collection, effectiveVolume, probedSource, bookEditDraft.hasChanges) {
            effectiveVolume?.let {
                summarizeCbzDelivery(collection, it, probedSource, hasBookEdits = bookEditDraft.hasChanges)
            }
        }
        val summaryLine = buildWorkbenchSummary(
            collection = collection,
            volume = volume,
            volumeMark = volumeMark,
            probedSource = probedSource,
            endpoint = endpoint,
            folderSummary = folderSummary,
            editedPageCount = bookEditDraft.workingPages.size.takeIf { bookEditDraft.hasChanges },
            shareSource = shareSource,
        )
        val backCd = stringResource(R.string.workbench_back_cd)
        val moreCd = stringResource(R.string.workbench_more_cd)

        // SharedTransitionLayout 位于 contentInsets 之外，确保全屏大图背景直达屏幕边缘且无双倍 inset。
        SharedTransitionLayout(modifier = Modifier.fillMaxSize()) {
            val sharedScope = this
            AnimatedContent(
                targetState = previewIndex,
                transitionSpec = {
                    fadeIn(tween(durationMillis = 180)) togetherWith fadeOut(tween(durationMillis = 180))
                },
                label = "workbench-preview",
            ) { activePreview ->
                CompositionLocalProvider(LocalPixFoldAnimatedVisibilityScope provides this) {
                    if (activePreview != null) {
                        val proposals = remember(isArchive, pageOrder, namingState, collection) {
                            if (isArchive) {
                                emptyMap()
                            } else {
                                buildProposals(
                                    pageOrder,
                                    effectiveScheme(namingState, collection),
                                    overrides = namingState.overrides,
                                ).associateBy { it.image.id }
                            }
                        }
                        ImagePreview(
                            items = pageOrder,
                            initialIndex = activePreview,
                            onClose = { previewIndex = null },
                            imageSource = previewImageSource,
                            rename = if (isArchive) {
                                null
                            } else {
                                PreviewRename(
                                    overrides = namingState.overrides,
                                    finalNameOf = { item -> proposals[item.id]?.finalName ?: item.fileName },
                                    onRename = { item, name ->
                                        onNamingStateChange(setOverride(namingState, item.id, name))
                                    },
                                )
                            },
                            sharedTransitionScope = sharedScope,
                        )
                    } else {
                        val handleSortModeChange: (ViewMode) -> Unit = { next ->
                            sortModeState = next
                            onSortModeChange(next)
                        }
                        val runRenameUndo: (UndoScope) -> Unit = { undoScope ->
                            val currentReport = renameReport
                            if (currentReport != null) {
                                val record = undoRecordOf(currentReport, undoScope)
                                val platformUndo = undoActions
                                if (platformUndo != null) {
                                    val undoToken = CancellationToken()
                                    renameUndoing = true
                                    scope.launch {
                                        try {
                                            val applied = com.cyanix.pixfold.ui.task.withCancellationToken(undoToken) {
                                                withContext(Dispatchers.IO) {
                                                    performUndoReal(record, platformUndo, token = undoToken)
                                                }
                                            }
                                            if (applied.applied) folderRenameUndone = true
                                            renameUndoMessage = applied.message
                                            onWorkspaceMutated()
                                        } finally {
                                            renameUndoing = false
                                        }
                                    }
                                } else {
                                    val applied = performUndo(record)
                                    if (applied.applied) folderRenameUndone = true
                                    renameUndoMessage = applied.message
                                }
                            }
                        }
                        val startFolderRenameConfirm: () -> Unit = {
                            val scopedOrders = mapOf(
                                collection.id to (organizeState.orders[collection.id] ?: pageOrderState),
                            )
                            val plan = buildLibraryRenamePlan(listOf(collection), scopedOrders, namingState)
                            val dangers = organizeDangerActions(renameCleanEmptyDirs)
                            renameConfirmFlow = startConfirmFlow(
                                buildConfirmSequence(dangers, renameSummaryLines(plan, dangers)),
                            )
                        }
                        val startCbzPackConfirm: () -> Unit = {
                            val targetVol = effectiveVolume
                            if (targetVol != null) {
                                val plans = buildPackagePlans(listOf(targetVol), packConflictPolicy, packSourcePolicy)
                                val dangers = effectiveDangerActions(plans, packCleanEmptyDirs)
                                packConfirmFlow = startConfirmFlow(
                                    buildConfirmSequence(dangers, generalSummaryLines(plans, dangers)),
                                )
                            }
                        }
                        val onRequestAddPages = {
                            pickImagesForEdit(BookEditPickAction.Add) { picked ->
                                if (picked.isNotEmpty()) pendingAddItems = picked
                            }
                        }
                        val onRequestReplacePages = {
                            if (bookEditSelectedIds.isNotEmpty()) {
                                pickImagesForEdit(BookEditPickAction.Replace) { picked ->
                                    if (picked.isNotEmpty()) pendingReplaceItems = picked
                                }
                            }
                        }
                        val onGoToDeliveryPack = {
                            bookEditMode = false
                            onEndpointChange(DeliveryEndpoint.PackToCbz)
                            activeTab = WorkbenchTab.Delivery
                        }

                        val compactHeader: @Composable () -> Unit = {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 56.dp, max = 76.dp)
                                    .padding(start = 2.dp, end = 2.dp, top = 2.dp, bottom = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                IconButton(
                                    onClick = onBack,
                                    modifier = Modifier
                                        .testTag(TAG_WORKBENCH_BACK)
                                        .semantics { contentDescription = backCd },
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_arrow_back),
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                                BookplateCover(
                                    title = collection.name,
                                    coverWidth = 32.dp,
                                    coverItem = probedSource?.coverItem ?: collection.images.firstOrNull(),
                                    volumeMark = if (endpoint == DeliveryEndpoint.PackToCbz) volumeMark else null,
                                )
                                Spacer(Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = collection.name,
                                        style = MaterialTheme.typography.titleMediumEmphasized,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.MiddleEllipsis,
                                    )
                                    Text(
                                        text = summaryLine,
                                        style = MaterialTheme.typography.bodySmall.withTnum(),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Box {
                                    IconButton(
                                        onClick = { menuExpanded = true },
                                        modifier = Modifier
                                            .testTag(TAG_WORKBENCH_MORE)
                                            .semantics { contentDescription = moreCd },
                                    ) {
                                        OverflowMoreIcon(tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    DropdownMenu(
                                        expanded = menuExpanded,
                                        onDismissRequest = { menuExpanded = false },
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.workbench_menu_switch_to_folder)) },
                                            onClick = {
                                                menuExpanded = false
                                                onEndpointChange(DeliveryEndpoint.OrganizeToFolder)
                                            },
                                        )
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.workbench_menu_switch_to_cbz)) },
                                            onClick = {
                                                menuExpanded = false
                                                onEndpointChange(DeliveryEndpoint.PackToCbz)
                                            },
                                        )
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.common_reset_all_cd)) },
                                            onClick = {
                                                menuExpanded = false
                                                renameConfirmFlow = ConfirmFlowState()
                                                renameReport = null
                                                renameUndoMessage = null
                                                folderRenameUndone = false
                                                packConfirmFlow = ConfirmFlowState()
                                                packReport = null
                                                packUndoMessage = null
                                                packError = null
                                                bookEditMode = false
                                                bookEditChangedOnly = false
                                                updateBookEditDraft(initialBookEditDraft(baseBookPages))
                                                bookEditSelectedIds = emptySet()
                                                onResetCollection()
                                                resetEpoch++
                                            },
                                        )
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.workbench_menu_back_to_shelf)) },
                                            onClick = {
                                                menuExpanded = false
                                                onBack()
                                            },
                                        )
                                    }
                                }
                            }
                        }

                        PixFoldResponsiveContainer(contentInsets = contentInsets) { metrics ->
                            if (metrics.isTwoPane) {
                                val pagesTabLabel = stringResource(R.string.workbench_tab_pages)
                                val infoTabLabel = stringResource(R.string.workbench_tab_info)
                                val deliveryTabLabel = stringResource(R.string.workbench_tab_delivery)
                                val showTwoPaneFooter = (activeTab == WorkbenchTab.Pages &&
                                    bookEditMode && (!collection.isArchive || probedSource != null)) ||
                                    (activeTab == WorkbenchTab.Delivery &&
                                        !(endpoint == DeliveryEndpoint.OrganizeToFolder && (collection.isArchive || shareSource != null)))
                                PixFoldTwoPaneScaffold(
                                    contentInsets = contentInsets,
                                    header = { compactHeader() },
                                    leftBody = {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(
                                                    horizontal = 12.dp,
                                                    vertical = if (metrics.isCompactHeight) 4.dp else 6.dp,
                                                ),
                                            verticalArrangement = Arrangement.spacedBy(if (metrics.isCompactHeight) 6.dp else 12.dp),
                                        ) {
                                            if (shareSource != null) {
                                                ShareSourceBanner(
                                                    source = shareSource,
                                                    saveDestinationName = saveDestinationName,
                                                    onPickSaveDestination = onPickSaveDestination,
                                                )
                                            }
                                            val hideCompactTabsForBookEdit = metrics.isCompactHeight &&
                                                activeTab == WorkbenchTab.Pages &&
                                                bookEditMode &&
                                                (!collection.isArchive || probedSource != null)
                                            if (!hideCompactTabsForBookEdit) {
                                                if (metrics.isCompactHeight) {
                                                    BookplateSegmentedSwitch(
                                                        options = listOf(pagesTabLabel, infoTabLabel, deliveryTabLabel),
                                                        selectedIndex = activeTab.ordinal,
                                                        onSelect = { index -> activeTab = WorkbenchTab.entries[index] },
                                                        optionTags = listOf(
                                                            TAG_WORKBENCH_TAB_PAGES,
                                                            TAG_WORKBENCH_TAB_INFO,
                                                            TAG_WORKBENCH_TAB_DELIVERY,
                                                        ),
                                                    )
                                                } else {
                                                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                        PixFoldPaneNavItem(
                                                            label = pagesTabLabel,
                                                            selected = activeTab == WorkbenchTab.Pages,
                                                            onClick = { activeTab = WorkbenchTab.Pages },
                                                            iconRes = R.drawable.ic_grid_view,
                                                            testTag = TAG_WORKBENCH_TAB_PAGES,
                                                        )
                                                        PixFoldPaneNavItem(
                                                            label = infoTabLabel,
                                                            selected = activeTab == WorkbenchTab.Info,
                                                            onClick = { activeTab = WorkbenchTab.Info },
                                                            iconRes = R.drawable.ic_edit_note,
                                                            testTag = TAG_WORKBENCH_TAB_INFO,
                                                        )
                                                        PixFoldPaneNavItem(
                                                            label = deliveryTabLabel,
                                                            selected = activeTab == WorkbenchTab.Delivery,
                                                            onClick = { activeTab = WorkbenchTab.Delivery },
                                                            iconRes = R.drawable.ic_layers,
                                                            testTag = TAG_WORKBENCH_TAB_DELIVERY,
                                                        )
                                                    }
                                                }
                                                HairlineDivider()
                                            }
                                            when (activeTab) {
                                                WorkbenchTab.Pages -> WorkbenchPagesTwoPaneControls(
                                                    collection = collection,
                                                    probedSource = probedSource,
                                                    archiveReadOnlyCollection = archiveReadOnlyCollection,
                                                    archiveOrganizeState = archiveOrganizeState,
                                                    organizeState = effectiveOrganizeState,
                                                    onOrganizeStateChange = onOrganizeStateChange,
                                                    pageOrderState = pageOrderState,
                                                    bookEditMode = bookEditMode,
                                                    onBookEditModeChange = { bookEditMode = it },
                                                    bookEditDraft = bookEditDraft,
                                                    onBookEditDraftChange = ::updateBookEditDraft,
                                                    bookEditSelectedIds = bookEditSelectedIds,
                                                    onBookEditSelectedIdsChange = { bookEditSelectedIds = it },
                                                    bookEditChangedOnly = bookEditChangedOnly,
                                                    onBookEditChangedOnlyChange = { bookEditChangedOnly = it },
                                                    baseBookPages = baseBookPages,
                                                    rightPaneWidth = metrics.rightPaneWidth,
                                                    sortMode = sortModeState,
                                                    onSortModeChange = handleSortModeChange,
                                                    sortColumnOverride = sortColumnOverride,
                                                    onSortColumnOverrideChange = { sortColumnOverride = it },
                                                    onOpenSortRuleSheet = { sortRuleSheetOpen = true },
                                                    portraitDefaultColumns = portraitDefaultColumns,
                                                    landscapeDefaultColumns = landscapeDefaultColumns,
                                                    onRequestAddPages = onRequestAddPages,
                                                    onRequestReplacePages = onRequestReplacePages,
                                                    onOpenInfoTab = { activeTab = WorkbenchTab.Info },
                                                )

                                                WorkbenchTab.Info -> WorkbenchInfoTwoPaneLeftControls(
                                                    endpoint = endpoint,
                                                    scopedLibraryState = scopedLibraryState,
                                                    onEmitVolumeEdit = emitVolumeEdit,
                                                )

                                                WorkbenchTab.Delivery -> WorkbenchDeliveryTwoPaneLeftControls(
                                                    collection = collection,
                                                    rootPath = rootPath,
                                                    endpoint = endpoint,
                                                    onEndpointChange = onEndpointChange,
                                                    organizeState = effectiveOrganizeState,
                                                    onOrganizeStateChange = onOrganizeStateChange,
                                                    namingState = namingState,
                                                    onNamingStateChange = onNamingStateChange,
                                                    pageOrderState = pageOrderState,
                                                    effectiveVolume = effectiveVolume,
                                                    folderSummary = folderSummary,
                                                    cbzSummary = cbzSummary,
                                                    bookEditDraft = bookEditDraft,
                                                    onIncrementResetEpoch = { resetEpoch++ },
                                                    folderPlanMode = folderPlanMode,
                                                    folderSummaryExpanded = folderSummaryExpanded,
                                                    onFolderSummaryExpandedChange = { folderSummaryExpanded = it },
                                                    folderConflictOnly = folderConflictOnly,
                                                    onFolderConflictOnlyChange = { folderConflictOnly = it },
                                                    onOpenFolderSortSheet = { folderSortSheetOpen = true },
                                                    onOpenFolderTemplateSheet = { folderTemplateSheetOpen = true },
                                                    onOpenFolderSchemeSheet = { folderSchemeSheetOpen = true },
                                                    renameReport = renameReport,
                                                    renameUndoMessage = renameUndoMessage,
                                                    renameUndone = folderRenameUndone,
                                                    openFileManagerFailed = openFileManagerFailed,
                                                    onOpenFileManagerFailedChange = { openFileManagerFailed = it },
                                                    packReport = packReport,
                                                    packUndoMessage = packUndoMessage,
                                                    packError = packError,
                                                    packPreflight = packPreflight,
                                                    packExecutor = packExecutor,
                                                    shareSource = shareSource,
                                                    onPickSaveDestination = onPickSaveDestination,
                                                    onOpenInFileManager = onOpenInFileManager,
                                                    onBackToPages = { activeTab = WorkbenchTab.Pages },
                                                    onGoToInfo = { activeTab = WorkbenchTab.Info },
                                                )
                                            }
                                        }
                                    },
                                    leftFooter = if (showTwoPaneFooter) {
                                        {
                                            if (activeTab == WorkbenchTab.Pages && bookEditMode) {
                                                BookEditFooterBar(
                                                    draft = bookEditDraft,
                                                    onGoToDelivery = onGoToDeliveryPack,
                                                    compactHeight = metrics.isCompactHeight,
                                                )
                                            } else {
                                                WorkbenchDeliveryTwoPaneFooter(
                                                    collection = collection,
                                                    endpoint = endpoint,
                                                    folderPlanMode = folderPlanMode,
                                                    onEnterFolderPlan = { folderPlanMode = true },
                                                    onBackFromFolderPlan = { folderPlanMode = false },
                                                    renameExecuting = renameExecuting,
                                                    renameProgressProvider = { renameProgressState.value },
                                                    onCancelRenameExecution = { renameCancelToken?.cancel() },
                                                    onStartRenameConfirm = startFolderRenameConfirm,
                                                    renameReport = renameReport,
                                                    renameUndoing = renameUndoing,
                                                    renameUndone = folderRenameUndone,
                                                    onRequestRenameUndo = {
                                                        val currentReport = renameReport ?: return@WorkbenchDeliveryTwoPaneFooter
                                                        if (currentReport.needsUndoWarning) {
                                                            folderUndoScopeDialogOpen = true
                                                        } else {
                                                            runRenameUndo(UndoScope.ThisRun)
                                                        }
                                                    },
                                                    onDoneRenameReport = {
                                                        renameReport = null
                                                        renameUndoMessage = null
                                                        folderRenameUndone = false
                                                        openFileManagerFailed = false
                                                        folderPlanMode = false
                                                    },
                                                    packReport = packReport,
                                                    onRequestPackUndo = {
                                                        val currentReport = packReport ?: return@WorkbenchDeliveryTwoPaneFooter
                                                        if (currentReport.needsUndoWarning) {
                                                            packUndoScopeDialogOpen = true
                                                        } else {
                                                            packUndoMessage = performUndo(undoRecordOf(currentReport, UndoScope.ThisRun)).message
                                                        }
                                                    },
                                                    onDonePackReport = {
                                                        packReport = null
                                                        packUndoMessage = null
                                                    },
                                                    packExecuting = packExecuting,
                                                    onStartPackConfirm = startCbzPackConfirm,
                                                    shareSource = shareSource,
                                                )
                                            }
                                        }
                                    } else {
                                        null
                                    },
                                    rightContent = { rightPaneWidth, _ ->
                                        when (activeTab) {
                                            WorkbenchTab.Pages -> WorkbenchPagesTwoPaneRightContent(
                                                collection = collection,
                                                probedSource = probedSource,
                                                isProbingArchive = isProbingArchive,
                                                archiveReadOnlyCollection = archiveReadOnlyCollection,
                                                archiveOrganizeState = archiveOrganizeState,
                                                organizeState = effectiveOrganizeState,
                                                onOrganizeStateChange = onOrganizeStateChange,
                                                pageOrderState = pageOrderState,
                                                bookEditMode = bookEditMode,
                                                onBookEditModeChange = { bookEditMode = it },
                                                bookEditDraft = bookEditDraft,
                                                onBookEditDraftChange = ::updateBookEditDraft,
                                                bookEditSelectedIds = bookEditSelectedIds,
                                                onBookEditSelectedIdsChange = { bookEditSelectedIds = it },
                                                bookEditChangedOnly = bookEditChangedOnly,
                                                onBookEditChangedOnlyChange = { bookEditChangedOnly = it },
                                                baseBookPages = baseBookPages,
                                                resetEpoch = resetEpoch,
                                                rightPaneWidth = rightPaneWidth,
                                                sortMode = sortModeState,
                                                onSortModeChange = handleSortModeChange,
                                                sortColumnOverride = sortColumnOverride,
                                                onSortColumnOverrideChange = { sortColumnOverride = it },
                                                sortRuleSheetOpen = sortRuleSheetOpen,
                                                onSortRuleSheetOpenChange = { sortRuleSheetOpen = it },
                                                portraitDefaultColumns = portraitDefaultColumns,
                                                landscapeDefaultColumns = landscapeDefaultColumns,
                                                sharedScope = sharedScope,
                                                onRequestAddPages = onRequestAddPages,
                                                onRequestReplacePages = onRequestReplacePages,
                                                onOpenPreview = { index -> previewIndex = index },
                                                onOpenInfoTab = { activeTab = WorkbenchTab.Info },
                                                onOpenDeliveryTab = { activeTab = WorkbenchTab.Delivery },
                                                onGoToDeliveryPack = onGoToDeliveryPack,
                                            )

                                            WorkbenchTab.Info -> WorkbenchInfoTwoPaneRightContent(
                                                endpoint = endpoint,
                                                scopedLibraryState = scopedLibraryState,
                                                onEmitVolumeEdit = emitVolumeEdit,
                                                onSwitchToCbz = { onEndpointChange(DeliveryEndpoint.PackToCbz) },
                                                tagLibraryState = tagLibraryState,
                                                onTagLibraryChange = onTagLibraryChange,
                                            )

                                            WorkbenchTab.Delivery -> WorkbenchDeliveryTwoPaneRightContent(
                                                collection = collection,
                                                endpoint = endpoint,
                                                onEndpointChange = onEndpointChange,
                                                organizeState = effectiveOrganizeState,
                                                namingState = namingState,
                                                onNamingStateChange = onNamingStateChange,
                                                pageOrderState = pageOrderState,
                                                scopedLibraryState = scopedLibraryState,
                                                effectiveVolume = effectiveVolume,
                                                onEmitVolumeEdit = emitVolumeEdit,
                                                resetEpoch = resetEpoch,
                                                folderPlanMode = folderPlanMode,
                                                onFolderPlanModeChange = { folderPlanMode = it },
                                                folderConflictOnly = folderConflictOnly,
                                                onFolderConflictOnlyChange = { folderConflictOnly = it },
                                                folderSchemeSheetOpen = folderSchemeSheetOpen,
                                                onFolderSchemeSheetOpenChange = { folderSchemeSheetOpen = it },
                                                renameCleanEmptyDirs = renameCleanEmptyDirs,
                                                onRenameCleanEmptyDirsChange = { renameCleanEmptyDirs = it },
                                                renameConfirmFlow = renameConfirmFlow,
                                                onRenameConfirmFlowChange = { renameConfirmFlow = it },
                                                renameReport = renameReport,
                                                onRenameReportChange = {
                                                    renameReport = it
                                                    folderRenameUndone = false
                                                },
                                                renameUndoMessage = renameUndoMessage,
                                                renameUndoing = renameUndoing,
                                                renameExecuting = renameExecuting,
                                                onRenameExecutingChange = { renameExecuting = it },
                                                renameProgressProvider = { renameProgressState.value },
                                                onRenameProgressChange = { renameProgressState.value = it },
                                                renameCancelToken = renameCancelToken,
                                                onRenameCancelTokenChange = { renameCancelToken = it },
                                                packConflictPolicy = packConflictPolicy,
                                                onPackConflictPolicyChange = { packConflictPolicy = it },
                                                packSourcePolicy = packSourcePolicy,
                                                onPackSourcePolicyChange = { packSourcePolicy = it },
                                                packCleanEmptyDirs = packCleanEmptyDirs,
                                                onPackCleanEmptyDirsChange = { packCleanEmptyDirs = it },
                                                packConfirmFlow = packConfirmFlow,
                                                onPackConfirmFlowChange = { packConfirmFlow = it },
                                                packReport = packReport,
                                                onPackReportChange = { packReport = it },
                                                packUndoMessage = packUndoMessage,
                                                onPackUndoMessageChange = { packUndoMessage = it },
                                                packExecuting = effectivePackExecuting,
                                                onPackExecutingChange = { packExecuting = it },
                                                packCancelling = effectivePackCancelling,
                                                onPackCancellingChange = { packCancelling = it },
                                                packLiveProgressProvider = effectivePackLiveProgressProvider,
                                                onPackLiveProgressChange = { packLiveProgressState.value = it },
                                                packError = packError,
                                                onPackErrorChange = { packError = it },
                                                packCancelToken = packCancelToken,
                                                onPackCancelTokenChange = { packCancelToken = it },
                                                packPreflight = packPreflight,
                                                renameActions = renameActions,
                                                packExecutor = packExecutor,
                                                onStartPack = startPackExecution,
                                                onCancelPack = cancelPackExecution,
                                                shareSource = shareSource,
                                                onWorkspaceMutated = onWorkspaceMutated,
                                                onActivityRecorded = onActivityRecorded,
                                                onRequestRenameUndoScope = runRenameUndo,
                                                scope = scope,
                                                resources = resources,
                                            )
                                        }
                                    },
                                )
                            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(contentInsets),
                ) {
                    // 紧凑封面头（总高 ≤ 84dp）
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 68.dp, max = 84.dp)
                            .padding(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier
                                .testTag(TAG_WORKBENCH_BACK)
                                .semantics { contentDescription = backCd },
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_arrow_back),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        BookplateCover(
                            title = collection.name,
                            coverWidth = 36.dp,
                            coverItem = probedSource?.coverItem ?: collection.images.firstOrNull(),
                            volumeMark = if (endpoint == DeliveryEndpoint.PackToCbz) volumeMark else null,
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = collection.name,
                                style = MaterialTheme.typography.titleLargeEmphasized,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.MiddleEllipsis,
                            )
                            Text(
                                text = summaryLine,
                                style = MaterialTheme.typography.bodySmall.withTnum(),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Box {
                            IconButton(
                                onClick = { menuExpanded = true },
                                modifier = Modifier
                                    .testTag(TAG_WORKBENCH_MORE)
                                    .semantics { contentDescription = moreCd },
                            ) {
                                OverflowMoreIcon(tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            DropdownMenu(
                                expanded = menuExpanded,
                                onDismissRequest = { menuExpanded = false },
                            ) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.workbench_menu_switch_to_folder)) },
                                    onClick = {
                                        menuExpanded = false
                                        onEndpointChange(DeliveryEndpoint.OrganizeToFolder)
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.workbench_menu_switch_to_cbz)) },
                                    onClick = {
                                        menuExpanded = false
                                        onEndpointChange(DeliveryEndpoint.PackToCbz)
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.common_reset_all_cd)) },
                                    onClick = {
                                        menuExpanded = false
                                        renameConfirmFlow = ConfirmFlowState()
                                        renameReport = null
                                        renameUndoMessage = null
                                        packConfirmFlow = ConfirmFlowState()
                                        packReport = null
                                        packUndoMessage = null
                                        packError = null
                                        bookEditMode = false
                                        bookEditChangedOnly = false
                                        updateBookEditDraft(initialBookEditDraft(baseBookPages))
                                        bookEditSelectedIds = emptySet()
                                        onResetCollection()
                                        resetEpoch++
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.workbench_menu_back_to_shelf)) },
                                    onClick = {
                                        menuExpanded = false
                                        onBack()
                                    },
                                )
                            }
                        }
                    }

                    if (shareSource != null) {
                        ShareSourceBanner(
                            source = shareSource,
                            saveDestinationName = saveDestinationName,
                            onPickSaveDestination = onPickSaveDestination,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                        )
                    }

                    BookplateSegmentedSwitch(
                        options = listOf(
                            stringResource(R.string.workbench_tab_pages),
                            stringResource(R.string.workbench_tab_info),
                            stringResource(R.string.workbench_tab_delivery),
                        ),
                        selectedIndex = activeTab.ordinal,
                        onSelect = { index ->
                            activeTab = WorkbenchTab.entries[index]
                        },
                        optionTags = listOf(
                            TAG_WORKBENCH_TAB_PAGES,
                            TAG_WORKBENCH_TAB_INFO,
                            TAG_WORKBENCH_TAB_DELIVERY,
                        ),
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )

                    when (activeTab) {
                        WorkbenchTab.Pages -> {
                            WorkbenchPagesTabContent(
                                collection = collection,
                                probedSource = probedSource,
                                isProbingArchive = isProbingArchive,
                                archiveReadOnlyCollection = archiveReadOnlyCollection,
                                archiveOrganizeState = archiveOrganizeState,
                                organizeState = effectiveOrganizeState,
                                onOrganizeStateChange = onOrganizeStateChange,
                                pageOrderState = pageOrderState,
                                bookEditMode = bookEditMode,
                                onBookEditModeChange = { bookEditMode = it },
                                bookEditDraft = bookEditDraft,
                                onBookEditDraftChange = ::updateBookEditDraft,
                                bookEditSelectedIds = bookEditSelectedIds,
                                onBookEditSelectedIdsChange = { bookEditSelectedIds = it },
                                bookEditChangedOnly = bookEditChangedOnly,
                                onBookEditChangedOnlyChange = { bookEditChangedOnly = it },
                                baseBookPages = baseBookPages,
                                resetEpoch = resetEpoch,
                                initialSortMode = initialSortMode,
                                onSortModeChange = onSortModeChange,
                                portraitDefaultColumns = portraitDefaultColumns,
                                landscapeDefaultColumns = landscapeDefaultColumns,
                                sharedScope = sharedScope,
                                onRequestAddPages = {
                                    pickImagesForEdit(BookEditPickAction.Add) { picked ->
                                        if (picked.isNotEmpty()) pendingAddItems = picked
                                    }
                                },
                                onRequestReplacePages = {
                                    if (bookEditSelectedIds.isNotEmpty()) {
                                        pickImagesForEdit(BookEditPickAction.Replace) { picked ->
                                            if (picked.isNotEmpty()) pendingReplaceItems = picked
                                        }
                                    }
                                },
                                onOpenPreview = { index -> previewIndex = index },
                                onOpenInfoTab = { activeTab = WorkbenchTab.Info },
                                onOpenDeliveryTab = { activeTab = WorkbenchTab.Delivery },
                                onGoToDeliveryPack = {
                                    bookEditMode = false
                                    onEndpointChange(DeliveryEndpoint.PackToCbz)
                                    activeTab = WorkbenchTab.Delivery
                                },
                            )
                        }

                        WorkbenchTab.Info -> {
                            WorkbenchInfoTabContent(
                                endpoint = endpoint,
                                scopedLibraryState = scopedLibraryState,
                                onEmitVolumeEdit = emitVolumeEdit,
                                onSwitchToCbz = { onEndpointChange(DeliveryEndpoint.PackToCbz) },
                                tagLibraryState = tagLibraryState,
                                onTagLibraryChange = onTagLibraryChange,
                            )
                        }

                        WorkbenchTab.Delivery -> {
                            WorkbenchDeliveryTabContent(
                                collection = collection,
                                rootPath = rootPath,
                                endpoint = endpoint,
                                onEndpointChange = onEndpointChange,
                                organizeState = effectiveOrganizeState,
                                onOrganizeStateChange = onOrganizeStateChange,
                                namingState = namingState,
                                onNamingStateChange = onNamingStateChange,
                                pageOrderState = pageOrderState,
                                scopedLibraryState = scopedLibraryState,
                                effectiveVolume = effectiveVolume,
                                onEmitVolumeEdit = emitVolumeEdit,
                                folderSummary = folderSummary,
                                cbzSummary = cbzSummary,
                                bookEditDraft = bookEditDraft,
                                resetEpoch = resetEpoch,
                                onIncrementResetEpoch = { resetEpoch++ },
                                folderPlanMode = folderPlanMode,
                                onFolderPlanModeChange = { folderPlanMode = it },
                                folderSummaryExpanded = folderSummaryExpanded,
                                onFolderSummaryExpandedChange = { folderSummaryExpanded = it },
                                onOpenFolderSortSheet = { folderSortSheetOpen = true },
                                onOpenFolderTemplateSheet = { folderTemplateSheetOpen = true },
                                renameCleanEmptyDirs = renameCleanEmptyDirs,
                                onRenameCleanEmptyDirsChange = { renameCleanEmptyDirs = it },
                                renameConfirmFlow = renameConfirmFlow,
                                onRenameConfirmFlowChange = { renameConfirmFlow = it },
                                renameReport = renameReport,
                                onRenameReportChange = { renameReport = it },
                                renameUndoMessage = renameUndoMessage,
                                onRenameUndoMessageChange = { renameUndoMessage = it },
                                openFileManagerFailed = openFileManagerFailed,
                                onOpenFileManagerFailedChange = { openFileManagerFailed = it },
                                renameExecuting = renameExecuting,
                                onRenameExecutingChange = { renameExecuting = it },
                                renameUndoing = renameUndoing,
                                onRenameUndoingChange = { renameUndoing = it },
                                renameProgressProvider = { renameProgressState.value },
                                onRenameProgressChange = { renameProgressState.value = it },
                                renameCancelToken = renameCancelToken,
                                onRenameCancelTokenChange = { renameCancelToken = it },
                                packConflictPolicy = packConflictPolicy,
                                onPackConflictPolicyChange = { packConflictPolicy = it },
                                packSourcePolicy = packSourcePolicy,
                                onPackSourcePolicyChange = { packSourcePolicy = it },
                                packCleanEmptyDirs = packCleanEmptyDirs,
                                onPackCleanEmptyDirsChange = { packCleanEmptyDirs = it },
                                packConfirmFlow = packConfirmFlow,
                                onPackConfirmFlowChange = { packConfirmFlow = it },
                                packReport = packReport,
                                onPackReportChange = { packReport = it },
                                packUndoMessage = packUndoMessage,
                                onPackUndoMessageChange = { packUndoMessage = it },
                                packExecuting = effectivePackExecuting,
                                onPackExecutingChange = { packExecuting = it },
                                packCancelling = effectivePackCancelling,
                                onPackCancellingChange = { packCancelling = it },
                                packLiveProgressProvider = effectivePackLiveProgressProvider,
                                onPackLiveProgressChange = { packLiveProgressState.value = it },
                                packError = packError,
                                onPackErrorChange = { packError = it },
                                packCancelToken = packCancelToken,
                                onPackCancelTokenChange = { packCancelToken = it },
                                packPreflight = packPreflight,
                                renameActions = renameActions,
                                undoActions = undoActions,
                                packExecutor = packExecutor,
                                onStartPack = startPackExecution,
                                onCancelPack = cancelPackExecution,
                                shareSource = shareSource,
                                onPickSaveDestination = onPickSaveDestination,
                                onOpenInFileManager = onOpenInFileManager,
                                onWorkspaceMutated = onWorkspaceMutated,
                                onActivityRecorded = onActivityRecorded,
                                onBackToPages = { activeTab = WorkbenchTab.Pages },
                                onGoToInfo = { activeTab = WorkbenchTab.Info },
                                scope = scope,
                                resources = resources,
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
    }

    val currentRenameReportForUndo = renameReport
    if (folderUndoScopeDialogOpen && currentRenameReportForUndo != null) {
        UndoScopeDialog(
            overwrittenCount = currentRenameReportForUndo.overwrittenCount,
            onChoose = { undoScope ->
                folderUndoScopeDialogOpen = false
                val record = undoRecordOf(currentRenameReportForUndo, undoScope)
                val platformUndo = undoActions
                if (platformUndo != null) {
                    val undoToken = CancellationToken()
                    renameUndoing = true
                    scope.launch {
                        try {
                            val applied = com.cyanix.pixfold.ui.task.withCancellationToken(undoToken) {
                                withContext(Dispatchers.IO) {
                                    performUndoReal(record, platformUndo, token = undoToken)
                                }
                            }
                            if (applied.applied) folderRenameUndone = true
                            renameUndoMessage = applied.message
                            onWorkspaceMutated()
                        } finally {
                            renameUndoing = false
                        }
                    }
                } else {
                    val applied = performUndo(record)
                    if (applied.applied) folderRenameUndone = true
                    renameUndoMessage = applied.message
                }
            },
            onCancel = { folderUndoScopeDialogOpen = false },
        )
    }

    val currentPackReportForUndo = packReport
    if (packUndoScopeDialogOpen && currentPackReportForUndo != null) {
        UndoScopeDialog(
            overwrittenCount = currentPackReportForUndo.overwrittenCount,
            onChoose = { undoScope ->
                packUndoScopeDialogOpen = false
                packUndoMessage = performUndo(undoRecordOf(currentPackReportForUndo, undoScope)).message
            },
            onCancel = { packUndoScopeDialogOpen = false },
        )
    }

    if (folderSortSheetOpen && collection != null) {
        BottomUpSheet(onDismissRequest = { folderSortSheetOpen = false }) {
            SortRuleEditor(
                rule = organizeState.effectiveRule(collection.id),
                onRuleChange = { nextRule ->
                    onOrganizeStateChange(applyRuleToCollection(organizeState, collection.id, nextRule))
                },
            )
        }
    }

    if (folderTemplateSheetOpen && collection != null) {
        NamingTemplateSheet(
            currentState = namingState,
            userTemplates = userTemplates,
            onApplyTemplate = { tpl, _ ->
                onNamingStateChange(applyNamingTemplate(namingState, tpl))
                if (!tpl.isBuiltIn) {
                    val updated = markTemplateUsed(userTemplates, tpl.id, System.currentTimeMillis())
                    userTemplates = updated
                    effectiveTemplateStore.saveUserTemplates(updated)
                }
                resetEpoch++
                folderTemplateSheetOpen = false
            },
            onSaveCurrent = { rawName ->
                val created = createUserNamingTemplate(
                    id = "tpl:${UUID.randomUUID()}",
                    name = rawName,
                    scheme = namingState.scheme,
                    nowEpochMs = System.currentTimeMillis(),
                )
                val updated = listOf(created) + userTemplates
                userTemplates = updated
                effectiveTemplateStore.saveUserTemplates(updated)
            },
            onToggleFavorite = { tplId ->
                val updated = toggleTemplateFavorite(userTemplates, tplId)
                userTemplates = updated
                effectiveTemplateStore.saveUserTemplates(updated)
            },
            onDelete = { tplId ->
                val updated = deleteUserTemplate(userTemplates, tplId)
                userTemplates = updated
                effectiveTemplateStore.saveUserTemplates(updated)
            },
            onDismiss = { folderTemplateSheetOpen = false },
        )
    }

    val addItems = pendingAddItems
    if (addItems != null && collection != null) {
        val anchorId = bookEditSelectedIds.lastOrNull()
        AddPagesSheet(
            newItems = addItems,
            hasSelection = anchorId != null,
            onConfirm = { placement ->
                updateBookEditDraft(applyAddPages(bookEditDraft, addItems, placement, anchorPageId = anchorId))
                pendingAddItems = null
                bookEditSelectedIds = emptySet()
            },
            onDismiss = { pendingAddItems = null },
        )
    }

    val replaceItems = pendingReplaceItems
    if (replaceItems != null && collection != null) {
        val targets = bookEditDraft.workingPages
            .withIndex()
            .filter { it.value.item.id in bookEditSelectedIds }
            .map { IndexedValue(it.index, it.value.item) }
        ReplacePagesSheet(
            targets = targets,
            replacements = replaceItems,
            onConfirm = { pairs ->
                updateBookEditDraft(applyReplacePairs(bookEditDraft, pairs))
                pendingReplaceItems = null
                bookEditSelectedIds = emptySet()
            },
            onDismiss = { pendingReplaceItems = null },
        )
    }
}

/**
 * 保证局部 `organizeState` 在重置某集合后仍安全返回该集合对应的默认页序。
 */
internal fun resetSingleCollectionOrganize(
    state: OrganizeState,
    collection: ImageCollection,
): OrganizeState {
    val defaultOrder = pageOrderOf(collection.images, state.batchRule)
    return state.copy(
        orders = state.orders + (collection.id to defaultOrder),
        customRuleCollections = state.customRuleCollections - collection.id,
    )
}

private fun baseBookPagesOf(
    collection: ImageCollection?,
    probedSource: ProbedSource?,
): List<SourceItem> = when {
    collection == null -> emptyList()
    collection.isArchive -> probedSource?.entries.orEmpty()
    else -> collection.images
}

internal enum class BookEditPickAction { Add, Replace }

private fun resolvePickedImageItem(
    context: android.content.Context,
    collectionId: String,
    uri: Uri,
    index: Int,
): SourceItem {
    var displayName: String? = null
    var sizeBytes = 0L
    val _ = runCatching {
        context.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
            null,
            null,
            null,
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameCol = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeCol = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (nameCol >= 0) displayName = cursor.getString(nameCol)
                if (sizeCol >= 0 && !cursor.isNull(sizeCol)) sizeBytes = cursor.getLong(sizeCol)
            }
        }
    }
    val rawName = displayName?.takeIf { it.isNotBlank() } ?: "picked_${index + 1}.jpg"
    val dot = rawName.lastIndexOf('.')
    val base = if (dot > 0) rawName.substring(0, dot) else rawName
    val ext = if (dot > 0 && dot < rawName.lastIndex) rawName.substring(dot + 1) else "jpg"
    return SourceItem(
        id = "picked:${UUID.randomUUID()}:$index",
        collectionId = collectionId,
        dir = "",
        baseName = base,
        ext = ext,
        sizeBytes = sizeBytes,
        modifiedEpochMillis = System.currentTimeMillis(),
        createdEpochMillis = null,
        seed = rawName.hashCode() + index,
        uri = uri.toString(),
    )
}
