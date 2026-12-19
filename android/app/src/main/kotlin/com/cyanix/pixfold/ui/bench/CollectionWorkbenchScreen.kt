package com.cyanix.pixfold.ui.bench

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cyanix.pixfold.R
import com.cyanix.pixfold.ui.components.BottomUpSheet
import com.cyanix.pixfold.ui.components.LocalPixFoldAnimatedVisibilityScope
import com.cyanix.pixfold.ui.organize.SortRuleEditor
import com.cyanix.pixfold.domain.bench.CbzDeliverySummary
import com.cyanix.pixfold.domain.bench.ActivityKind
import com.cyanix.pixfold.domain.bench.BookEditDraft
import com.cyanix.pixfold.domain.bench.DeliveryEndpoint
import com.cyanix.pixfold.domain.bench.FolderDeliverySummary
import com.cyanix.pixfold.domain.bench.InMemoryNamingTemplateStore
import com.cyanix.pixfold.domain.bench.NamingTemplate
import com.cyanix.pixfold.domain.bench.NamingTemplateStore
import com.cyanix.pixfold.domain.bench.ShareSourceInfo
import com.cyanix.pixfold.domain.bench.WorkbenchTab
import com.cyanix.pixfold.domain.bench.applyAddPages
import com.cyanix.pixfold.domain.bench.applyBookEditToVolume
import com.cyanix.pixfold.domain.bench.applyDeletePages
import com.cyanix.pixfold.domain.bench.applyNamingTemplate
import com.cyanix.pixfold.domain.bench.applyReplacePairs
import com.cyanix.pixfold.domain.bench.createUserNamingTemplate
import com.cyanix.pixfold.domain.bench.deleteUserTemplate
import com.cyanix.pixfold.domain.bench.initialBookEditDraft
import com.cyanix.pixfold.domain.bench.isRenameRuleModified
import com.cyanix.pixfold.domain.bench.markTemplateUsed
import com.cyanix.pixfold.domain.bench.resetNamingRule
import com.cyanix.pixfold.domain.bench.summarizeCbzDelivery
import com.cyanix.pixfold.domain.bench.summarizeFolderDelivery
import com.cyanix.pixfold.domain.bench.toggleTemplateFavorite
import com.cyanix.pixfold.domain.comic.parseVolumeNumber
import com.cyanix.pixfold.domain.library.LibraryState
import com.cyanix.pixfold.domain.model.ComicVolume
import com.cyanix.pixfold.domain.model.ImageCollection
import com.cyanix.pixfold.domain.model.LangChoice
import com.cyanix.pixfold.domain.model.NamingState
import com.cyanix.pixfold.domain.model.SourceItem
import com.cyanix.pixfold.domain.model.defaultRule
import com.cyanix.pixfold.domain.model.effectiveScheme
import com.cyanix.pixfold.domain.naming.buildProposals
import com.cyanix.pixfold.domain.naming.setOverride
import com.cyanix.pixfold.domain.organize.OrganizeState
import com.cyanix.pixfold.domain.organize.applyRuleToCollection
import com.cyanix.pixfold.domain.organize.organizeStateOf
import com.cyanix.pixfold.domain.pack.PackBlocker
import com.cyanix.pixfold.domain.plan.ConfirmFlowState
import com.cyanix.pixfold.domain.plan.ExecutionReport
import com.cyanix.pixfold.domain.plan.OutputConflictPolicy
import com.cyanix.pixfold.domain.plan.RenameActions
import com.cyanix.pixfold.domain.plan.SourcePolicy
import com.cyanix.pixfold.domain.plan.UndoActions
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
import com.cyanix.pixfold.domain.sort.pageOrderOf
import com.cyanix.pixfold.domain.source.ProbedSource
import com.cyanix.pixfold.domain.task.CancellationToken
import com.cyanix.pixfold.domain.task.TaskProgress
import com.cyanix.pixfold.domain.text.Msg
import com.cyanix.pixfold.ui.library.MetadataPage
import com.cyanix.pixfold.ui.library.PackExecutorPort
import com.cyanix.pixfold.ui.library.PackPreviewPage
import com.cyanix.pixfold.ui.library.PackUiOutcome
import com.cyanix.pixfold.ui.library.PackUiPreflight
import com.cyanix.pixfold.ui.library.TAG_PACK_EXCLUDED
import com.cyanix.pixfold.ui.library.TAG_PACK_PENDING
import com.cyanix.pixfold.ui.organize.NamingPage
import com.cyanix.pixfold.ui.organize.RenamePlanPage
import com.cyanix.pixfold.ui.organize.SortAndPreviewPage
import com.cyanix.pixfold.ui.organize.ViewMode
import com.cyanix.pixfold.ui.plan.ExecutionReportPage
import com.cyanix.pixfold.ui.preview.ImagePreview
import com.cyanix.pixfold.ui.preview.PreviewRename
import com.cyanix.pixfold.ui.task.withCancellationToken
import com.cyanix.pixfold.ui.text.WarnLine
import com.cyanix.pixfold.ui.text.textOf
import com.cyanix.pixfold.ui.text.warnIcon
import com.cyanix.pixfold.ui.theme.pixFoldSurfaceBorder
import com.cyanix.pixfold.ui.workspace.ThumbnailSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.UUID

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
const val TAG_WORKBENCH_FOLDER_SUMMARY = "workbench-folder-summary"
const val TAG_WORKBENCH_FOLDER_RESULT_BANNER = "workbench-folder-result-banner"
const val TAG_WORKBENCH_OPEN_FILE_MANAGER = "workbench-open-file-manager"
const val TAG_WORKBENCH_OPEN_FILE_MANAGER_ERROR = "workbench-open-file-manager-error"
const val TAG_WORKBENCH_BACK_TO_PAGES = "workbench-back-to-pages"
const val TAG_WORKBENCH_CBZ_SUMMARY = "workbench-cbz-summary"
const val TAG_WORKBENCH_CBZ_GO_INFO = "workbench-cbz-go-info"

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
    probedSource: ProbedSource? = null,
    isProbingArchive: Boolean = false,
    onResetCollection: () -> Unit = {},
    onOpenInFileManager: (() -> Boolean)? = null,
    onWorkspaceMutated: () -> Unit = {},
    onActivityRecorded: (ActivityKind, ExecutionReport) -> Unit = { _, _ -> },
    namingTemplateStore: NamingTemplateStore? = null,
    /** S7 改书注入缝：仅用于单测/预览直达编辑态或提供外部图片列表。 */
    initialBookEditMode: Boolean = false,
    initialBookEditDraft: BookEditDraft? = null,
    onPickExternalImages: ((onPicked: (List<SourceItem>) -> Unit) -> Unit)? = null,
    /** 仅用于单测/预览直达文件夹整理终态。 */
    initialRenameReport: ExecutionReport? = null,
    /** S8 分享入口只读副本提示与另存目录选择缝（默认 null，不改变常规工作区行为）。 */
    shareSource: ShareSourceInfo? = null,
    saveDestinationName: String? = null,
    onPickSaveDestination: (() -> Unit)? = null,
    contentInsets: WindowInsets = WindowInsets.safeDrawing,
) {
    val colId = collection?.id
    var activeTab by remember(colId, initialTab) { mutableStateOf(initialTab) }
    var previewIndex by remember(colId) { mutableStateOf<Int?>(null) }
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
    var folderPlanMode by remember(colId) { mutableStateOf(false) }
    var folderSummaryExpanded by remember(colId) { mutableStateOf(false) }
    var renameCleanEmptyDirs by remember(colId) { mutableStateOf(false) }
    var renameConfirmFlow by remember(colId) { mutableStateOf(ConfirmFlowState()) }
    var renameReport by remember(colId) { mutableStateOf<ExecutionReport?>(initialRenameReport) }
    var renameUndoMessage by remember(colId) { mutableStateOf<Msg?>(null) }
    var openFileManagerFailed by remember(colId, renameReport) { mutableStateOf(false) }
    var renameExecuting by remember(colId) { mutableStateOf(false) }
    var renameUndoing by remember(colId) { mutableStateOf(false) }
    var renameProgress by remember(colId) { mutableStateOf<TaskProgress?>(null) }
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
    var packProgress by remember(colId) { mutableStateOf<TaskProgress?>(null) }
    var packError by remember(colId) { mutableStateOf<String?>(null) }
    var packCancelToken by remember(colId) { mutableStateOf<CancellationToken?>(null) }
    var packPreflight by remember(colId) { mutableStateOf<PackUiPreflight?>(null) }

    val scope = rememberCoroutineScope()
    val resources = LocalResources.current
    val context = LocalContext.current
    val currentPackExecutor by rememberUpdatedState(packExecutor)

    // S7 改书草稿与弹层状态（抽出纯函数避免超长 Composable 内 FIR safe-call DFA 爆炸）
    val baseBookPages = remember(collection, probedSource) {
        baseBookPagesOf(collection, probedSource)
    }
    var bookEditMode by remember(colId, initialBookEditMode) { mutableStateOf(initialBookEditMode) }
    var bookEditDraft by remember(colId, baseBookPages, initialBookEditDraft) {
        mutableStateOf(initialBookEditDraft ?: initialBookEditDraft(baseBookPages))
    }
    var bookEditSelectedIds by remember(colId) { mutableStateOf<Set<String>>(emptySet()) }
    var pendingAddItems by remember(colId) { mutableStateOf<List<SourceItem>?>(null) }
    var pendingReplaceItems by remember(colId) { mutableStateOf<List<SourceItem>?>(null) }
    var pendingPickCallback by remember { mutableStateOf<((List<SourceItem>) -> Unit)?>(null) }
    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        val cb = pendingPickCallback
        pendingPickCallback = null
        if (cb != null && uris.isNotEmpty() && colId != null) {
            val picked = uris.mapIndexed { idx, uri ->
                resolvePickedImageItem(context, colId, uri, idx)
            }
            cb(picked)
        }
    }
    fun pickImagesForEdit(onPicked: (List<SourceItem>) -> Unit) {
        if (onPickExternalImages != null) {
            onPickExternalImages(onPicked)
        } else {
            pendingPickCallback = onPicked
            imagePicker.launch(arrayOf("image/*"))
        }
    }
    val effectiveVolume = remember(volume, bookEditDraft) {
        volume?.let { if (bookEditDraft.hasChanges) applyBookEditToVolume(it, bookEditDraft) else it }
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
        val cbzSummary = remember(collection, effectiveVolume, probedSource) {
            effectiveVolume?.let { summarizeCbzDelivery(collection, it, probedSource) }
        }
        val summaryLine = buildWorkbenchSummary(
            collection = collection,
            volume = volume,
            volumeMark = volumeMark,
            probedSource = probedSource,
            endpoint = endpoint,
            folderSummary = folderSummary,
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
                                text = truncateMiddle(collection.name, maxChars = 12),
                                style = MaterialTheme.typography.titleLargeEmphasized,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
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
                                        bookEditDraft = initialBookEditDraft(baseBookPages)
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
                            if (bookEditMode && (!collection.isArchive || probedSource != null)) {
                                BookEditPagesPanel(
                                    draft = bookEditDraft,
                                    selectedIds = bookEditSelectedIds,
                                    onSelectedIdsChange = { bookEditSelectedIds = it },
                                    onRequestAdd = {
                                        pickImagesForEdit { picked ->
                                            if (picked.isNotEmpty()) pendingAddItems = picked
                                        }
                                    },
                                    onRequestReplace = {
                                        if (bookEditSelectedIds.isNotEmpty()) {
                                            pickImagesForEdit { picked ->
                                                if (picked.isNotEmpty()) pendingReplaceItems = picked
                                            }
                                        }
                                    },
                                    onDeleteSelected = {
                                        bookEditDraft = applyDeletePages(bookEditDraft, bookEditSelectedIds)
                                        bookEditSelectedIds = emptySet()
                                    },
                                    onResetEdits = {
                                        bookEditDraft = initialBookEditDraft(baseBookPages)
                                        bookEditSelectedIds = emptySet()
                                    },
                                    onExitEdit = { bookEditMode = false },
                                    onGoToDelivery = {
                                        bookEditMode = false
                                        onEndpointChange(DeliveryEndpoint.PackToCbz)
                                        activeTab = WorkbenchTab.Delivery
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth(),
                                )
                            } else if (collection.isArchive) {
                                when {
                                    isProbingArchive && probedSource == null -> {
                                        Column(
                                            modifier = Modifier
                                                .weight(1f)
                                                .fillMaxWidth()
                                                .padding(horizontal = 16.dp, vertical = 16.dp)
                                                .testTag(TAG_WORKBENCH_ARCHIVE_LOADING),
                                        ) {
                                            QuietSection {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                                ) {
                                                    LoadingIndicator(modifier = Modifier.size(20.dp))
                                                    Text(
                                                        text = stringResource(R.string.workbench_archive_loading),
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    probedSource != null && archiveReadOnlyCollection != null && archiveOrganizeState != null -> {
                                        Column(
                                            modifier = Modifier
                                                .weight(1f)
                                                .fillMaxWidth(),
                                        ) {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 16.dp, vertical = 6.dp),
                                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                            ) {
                                                Text(
                                                    text = stringResource(R.string.workbench_archive_readonly_hint),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .testTag(TAG_WORKBENCH_ARCHIVE_READONLY_HINT),
                                                )
                                                TextButton(
                                                    onClick = { bookEditMode = true },
                                                    modifier = Modifier
                                                        .heightIn(min = 48.dp)
                                                        .testTag(TAG_BOOK_EDIT_TOGGLE),
                                                ) {
                                                    Text(stringResource(R.string.book_edit_enter))
                                                }
                                                if (probedSource.isMissingComicInfo) {
                                                    QuietSection(
                                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                                        modifier = Modifier.testTag(TAG_WORKBENCH_MISSING_COMICINFO_BANNER),
                                                    ) {
                                                        Row(
                                                            modifier = Modifier.fillMaxWidth(),
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                        ) {
                                                            Text(
                                                                text = stringResource(R.string.workbench_missing_comicinfo_banner),
                                                                style = MaterialTheme.typography.bodySmall,
                                                                color = MaterialTheme.colorScheme.onSurface,
                                                                modifier = Modifier.weight(1f),
                                                            )
                                                            TextButton(
                                                                onClick = { activeTab = WorkbenchTab.Info },
                                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                                                modifier = Modifier.testTag(TAG_WORKBENCH_GO_FILL_METADATA),
                                                            ) {
                                                                Text(
                                                                    text = stringResource(R.string.workbench_go_fill_metadata),
                                                                    style = MaterialTheme.typography.labelLargeEmphasized,
                                                                    maxLines = 1,
                                                                    softWrap = false,
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                            SortAndPreviewPage(
                                                collections = listOf(archiveReadOnlyCollection),
                                                initialMode = initialSortMode,
                                                contentInsets = WindowInsets(0),
                                                onOpenPreview = { index -> previewIndex = index },
                                                initialCollectionId = archiveReadOnlyCollection.id,
                                                externalState = archiveOrganizeState,
                                                onStateChange = {},
                                                portraitDefaultColumns = 4,
                                                landscapeDefaultColumns = landscapeDefaultColumns,
                                                onModeChange = onSortModeChange,
                                                sharedScope = sharedScope,
                                                readOnly = true,
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .fillMaxWidth(),
                                            )
                                        }
                                    }

                                    else -> {
                                        Column(
                                            modifier = Modifier
                                                .weight(1f)
                                                .fillMaxWidth()
                                                .padding(horizontal = 16.dp, vertical = 16.dp)
                                                .testTag(TAG_WORKBENCH_ARCHIVE_EMPTY),
                                        ) {
                                            QuietSection {
                                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                                    Text(
                                                        text = stringResource(R.string.workbench_archive_empty_title),
                                                        style = MaterialTheme.typography.titleMediumEmphasized,
                                                        color = MaterialTheme.colorScheme.onSurface,
                                                    )
                                                    Text(
                                                        text = stringResource(R.string.workbench_archive_empty_body),
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    )
                                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                        TextButton(onClick = { activeTab = WorkbenchTab.Info }) {
                                                            Text(stringResource(R.string.workbench_tab_info))
                                                        }
                                                        TextButton(onClick = { activeTab = WorkbenchTab.Delivery }) {
                                                            Text(stringResource(R.string.workbench_tab_delivery))
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            } else {
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth(),
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        TextButton(
                                            onClick = { bookEditMode = true },
                                            modifier = Modifier
                                                .heightIn(min = 48.dp)
                                                .testTag(TAG_BOOK_EDIT_TOGGLE),
                                        ) {
                                            Text(stringResource(R.string.book_edit_enter))
                                        }
                                        if (bookEditDraft.hasChanges) {
                                            Spacer(Modifier.weight(1f))
                                            Text(
                                                text = stringResource(
                                                    R.string.book_edit_delivery_diff,
                                                    bookEditDraft.workingPages.size,
                                                    bookEditDraft.addedCount,
                                                    bookEditDraft.replacedCount,
                                                    bookEditDraft.deletedCount,
                                                ),
                                                style = MaterialTheme.typography.labelSmall.withTnum(),
                                                color = MaterialTheme.colorScheme.primary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                    key(resetEpoch) {
                                        SortAndPreviewPage(
                                            collections = listOf(collection),
                                            initialMode = initialSortMode,
                                            contentInsets = WindowInsets(0),
                                            onOpenPreview = { index -> previewIndex = index },
                                            initialCollectionId = collection.id,
                                            externalState = organizeState,
                                            onStateChange = { updated ->
                                                val merged = organizeState.copy(
                                                    orders = organizeState.orders + (collection.id to (updated.orders[collection.id] ?: pageOrderState)),
                                                    batchRule = updated.batchRule,
                                                    customRuleCollections = if (collection.id in updated.customRuleCollections) {
                                                        organizeState.customRuleCollections + collection.id
                                                    } else {
                                                        organizeState.customRuleCollections - collection.id
                                                    },
                                                )
                                                onOrganizeStateChange(merged)
                                            },
                                            portraitDefaultColumns = portraitDefaultColumns,
                                            landscapeDefaultColumns = landscapeDefaultColumns,
                                            onModeChange = onSortModeChange,
                                            sharedScope = sharedScope,
                                            modifier = Modifier
                                                .weight(1f)
                                                .fillMaxWidth(),
                                        )
                                    }
                                }
                            }
                        }

                        WorkbenchTab.Info -> {
                            if (endpoint == DeliveryEndpoint.PackToCbz) {
                                MetadataPage(
                                    libraryState = scopedLibraryState,
                                    onLibraryChange = { next ->
                                        next.volumes.firstOrNull()?.let(onVolumeChange)
                                    },
                                    contentInsets = WindowInsets(0),
                                    showVolumeSelector = false,
                                    showBatchSection = false,
                                    groupedLayout = true,
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth(),
                                )
                            } else {
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 16.dp),
                                ) {
                                    QuietSection {
                                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                            Text(
                                                text = stringResource(R.string.workbench_no_metadata_title),
                                                style = MaterialTheme.typography.titleMediumEmphasized,
                                                color = MaterialTheme.colorScheme.onSurface,
                                            )
                                            Text(
                                                text = stringResource(R.string.workbench_no_metadata_body),
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                            Spacer(Modifier.height(4.dp))
                                            Button(
                                                onClick = { onEndpointChange(DeliveryEndpoint.PackToCbz) },
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .heightIn(min = 48.dp)
                                                    .testTag(TAG_WORKBENCH_SWITCH_TO_CBZ),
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
                            }
                        }

                        WorkbenchTab.Delivery -> {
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
                                        val currentRenameReport = renameReport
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
                                        } else if (currentRenameReport != null) {
                                            ExecutionReportPage(
                                                report = currentRenameReport,
                                                undoMessage = renameUndoMessage,
                                                undoing = renameUndoing,
                                                contentInsets = WindowInsets(0),
                                                topHeaderContent = {
                                                    Column(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                                    ) {
                                                        endpointSwitch()
                                                        FolderResultBanner(
                                                            succeededCount = currentRenameReport.succeededCount,
                                                            rootPath = rootPath,
                                                            openFileManagerFailed = openFileManagerFailed,
                                                            onOpenInFileManager = {
                                                                val opened = onOpenInFileManager?.invoke() ?: false
                                                                openFileManagerFailed = !opened
                                                            },
                                                            onBackToPages = { activeTab = WorkbenchTab.Pages },
                                                        )
                                                    }
                                                },
                                                onUndoScope = { undoScope ->
                                                    val record = undoRecordOf(currentRenameReport, undoScope)
                                                    val platformUndo = undoActions
                                                    if (platformUndo != null) {
                                                        val undoToken = CancellationToken()
                                                        renameUndoing = true
                                                        scope.launch {
                                                            try {
                                                                val applied = withCancellationToken(undoToken) {
                                                                    withContext(Dispatchers.IO) {
                                                                        performUndoReal(record, platformUndo, token = undoToken)
                                                                    }
                                                                }
                                                                renameUndoMessage = applied.message
                                                                onWorkspaceMutated()
                                                            } finally {
                                                                renameUndoing = false
                                                            }
                                                        }
                                                    } else {
                                                        renameUndoMessage = performUndo(record).message
                                                    }
                                                },
                                                onDone = {
                                                    renameReport = null
                                                    renameUndoMessage = null
                                                    openFileManagerFailed = false
                                                    folderPlanMode = false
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
                                                        onToggle = { folderSummaryExpanded = !folderSummaryExpanded },
                                                    )
                                                    if (!folderPlanMode) {
                                                        CompactRenameRuleToolbar(
                                                            sortRule = folderSortRule,
                                                            resetEnabled = folderRuleModified,
                                                            onOpenSort = { folderSortSheetOpen = true },
                                                            onOpenTemplates = { folderTemplateSheetOpen = true },
                                                            onReset = {
                                                                onNamingStateChange(resetNamingRule(namingState, listOf(collection)))
                                                                onOrganizeStateChange(
                                                                    applyRuleToCollection(organizeState, collection.id, defaultRule()),
                                                                )
                                                                resetEpoch++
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
                                                        onNext = { folderPlanMode = true },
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
                                                    onCleanEmptyDirsChange = { renameCleanEmptyDirs = it },
                                                    flow = renameConfirmFlow,
                                                    onStartConfirm = {
                                                        val plan = buildLibraryRenamePlan(
                                                            listOf(collection),
                                                            scopedOrders,
                                                            namingState,
                                                        )
                                                        val dangers = organizeDangerActions(renameCleanEmptyDirs)
                                                        renameConfirmFlow = startConfirmFlow(
                                                            buildConfirmSequence(
                                                                dangers,
                                                                renameSummaryLines(plan, dangers),
                                                            ),
                                                        )
                                                    },
                                                    onConfirmStep = {
                                                        val (next, done) = renameConfirmFlow.confirmCurrent()
                                                        renameConfirmFlow = next
                                                        if (done) {
                                                            val plan = buildLibraryRenamePlan(
                                                                listOf(collection),
                                                                scopedOrders,
                                                                namingState,
                                                            )
                                                            val platformActions = renameActions
                                                            if (platformActions != null) {
                                                                val token = CancellationToken()
                                                                renameCancelToken = token
                                                                renameExecuting = true
                                                                renameProgress = TaskProgress(total = plan.ops.size)
                                                                scope.launch {
                                                                    val finished = try {
                                                                        withCancellationToken(token) {
                                                                            withContext(Dispatchers.IO) {
                                                                                executeRenamePlanReal(
                                                                                    plan.ops,
                                                                                    platformActions,
                                                                                    token = token,
                                                                                    onProgress = { p -> renameProgress = p },
                                                                                )
                                                                            }
                                                                        }
                                                                    } finally {
                                                                        renameExecuting = false
                                                                        renameCancelToken = null
                                                                    }
                                                                    renameReport = finished
                                                                    renameProgress = null
                                                                    onActivityRecorded(ActivityKind.Rename, finished)
                                                                    onWorkspaceMutated()
                                                                }
                                                            } else {
                                                                val finished = executeRenamePlan(plan.ops)
                                                                renameReport = finished
                                                                onActivityRecorded(ActivityKind.Rename, finished)
                                                            }
                                                        }
                                                    },
                                                    onCancelConfirm = { renameConfirmFlow = renameConfirmFlow.cancel() },
                                                    onExecute = {},
                                                    contentInsets = WindowInsets(0),
                                                    onBack = { folderPlanMode = false },
                                                    backLabel = stringResource(R.string.workbench_folder_back_to_rules),
                                                    topHeaderContent = folderTopHeader,
                                                    executing = renameExecuting,
                                                    progress = renameProgress,
                                                    onCancelExecution = { renameCancelToken?.cancel() },
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .fillMaxWidth(),
                                                )
                                            }
                                        }
                                    }

                                    DeliveryEndpoint.PackToCbz -> {
                                        val currentPackReport = packReport
                                        if (currentPackReport != null) {
                                            ExecutionReportPage(
                                                report = currentPackReport,
                                                undoMessage = packUndoMessage,
                                                contentInsets = WindowInsets(0),
                                                topHeaderContent = endpointSwitch,
                                                onUndoScope = { undoScope ->
                                                    packUndoMessage = performUndo(
                                                        undoRecordOf(currentPackReport, undoScope),
                                                    ).message
                                                },
                                                onDone = {
                                                    packReport = null
                                                    packUndoMessage = null
                                                },
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .fillMaxWidth(),
                                            )
                                        } else {
                                            PackPreviewPage(
                                                libraryState = scopedLibraryState,
                                                onLibraryChange = { next ->
                                                    next.volumes.firstOrNull()?.let(onVolumeChange)
                                                },
                                                contentInsets = WindowInsets(0),
                                                conflictPolicy = packConflictPolicy,
                                                sourcePolicy = packSourcePolicy,
                                                cleanEmptyDirs = packCleanEmptyDirs,
                                                onConflictPolicyChange = { packConflictPolicy = it },
                                                onSourcePolicyChange = { packSourcePolicy = it },
                                                onCleanEmptyDirsChange = { packCleanEmptyDirs = it },
                                                confirmFlow = packConfirmFlow,
                                                onStartConfirm = {
                                                    val targetVol = effectiveVolume ?: return@PackPreviewPage
                                                    val plans = buildPackagePlans(
                                                        listOf(targetVol),
                                                        packConflictPolicy,
                                                        packSourcePolicy,
                                                    )
                                                    val dangers = effectiveDangerActions(plans, packCleanEmptyDirs)
                                                    packConfirmFlow = startConfirmFlow(
                                                        buildConfirmSequence(
                                                            dangers,
                                                            generalSummaryLines(plans, dangers),
                                                        ),
                                                    )
                                                },
                                                onConfirmStep = {
                                                    val (next, done) = packConfirmFlow.confirmCurrent()
                                                    packConfirmFlow = next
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
                                                            packReport = finished
                                                            onActivityRecorded(ActivityKind.Package, finished)
                                                        } else {
                                                            val token = CancellationToken()
                                                            packCancelToken = token
                                                            packExecuting = true
                                                            packCancelling = false
                                                            packProgress = null
                                                            packError = null
                                                            scope.launch {
                                                                val outcome = try {
                                                                    withCancellationToken(token) {
                                                                        executor.execute(
                                                                            plans = plans,
                                                                            token = token,
                                                                            onProgress = { p -> packProgress = p },
                                                                        )
                                                                    }
                                                                } finally {
                                                                    packExecuting = false
                                                                    packCancelling = false
                                                                    packCancelToken = null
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
                                                },
                                                onCancelConfirm = { packConfirmFlow = packConfirmFlow.cancel() },
                                                onExecute = {},
                                                showPlanSection = true,
                                                onBack = null,
                                                executing = packExecuting,
                                                progress = packProgress,
                                                onCancelExecution = {
                                                    packCancelling = true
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
                                                                onGoToInfo = { activeTab = WorkbenchTab.Info },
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
                    }
                    }
                }
            }
        }
        }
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
                bookEditDraft = applyAddPages(bookEditDraft, addItems, placement, anchorPageId = anchorId)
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
                bookEditDraft = applyReplacePairs(bookEditDraft, pairs)
                pendingReplaceItems = null
                bookEditSelectedIds = emptySet()
            },
            onDismiss = { pendingReplaceItems = null },
        )
    }
}

@Composable
private fun FolderDeliverySummaryCard(
    summary: FolderDeliverySummary,
    expanded: Boolean,
    onToggle: () -> Unit,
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
            .padding(horizontal = 12.dp, vertical = 4.dp)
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
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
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
) {
    QuietSection(
        modifier = Modifier
            .padding(horizontal = 12.dp, vertical = 4.dp)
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
            .padding(horizontal = 12.dp, vertical = 4.dp)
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
                    border = pixFoldSurfaceBorder(),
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
                    border = pixFoldSurfaceBorder(),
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
private fun buildWorkbenchSummary(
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

private fun resolvePickedImageItem(
    context: android.content.Context,
    collectionId: String,
    uri: Uri,
    index: Int,
): SourceItem {
    var displayName: String? = null
    var sizeBytes = 0L
    runCatching {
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
        id = "picked:${uri}:$index",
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
