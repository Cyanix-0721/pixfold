package com.cyanix.pixfold.ui.bench

import androidx.activity.compose.BackHandler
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
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cyanix.pixfold.R
import com.cyanix.pixfold.ui.components.LocalPixFoldAnimatedVisibilityScope
import com.cyanix.pixfold.domain.bench.DeliveryEndpoint
import com.cyanix.pixfold.domain.bench.FolderDeliverySummary
import com.cyanix.pixfold.domain.bench.WorkbenchTab
import com.cyanix.pixfold.domain.bench.summarizeCbzDelivery
import com.cyanix.pixfold.domain.bench.summarizeFolderDelivery
import com.cyanix.pixfold.domain.comic.parseVolumeNumber
import com.cyanix.pixfold.domain.library.LibraryState
import com.cyanix.pixfold.domain.model.ComicVolume
import com.cyanix.pixfold.domain.model.ImageCollection
import com.cyanix.pixfold.domain.model.NamingState
import com.cyanix.pixfold.domain.model.effectiveScheme
import com.cyanix.pixfold.domain.naming.buildProposals
import com.cyanix.pixfold.domain.naming.setOverride
import com.cyanix.pixfold.domain.organize.OrganizeState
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
import com.cyanix.pixfold.ui.organize.NamingPage
import com.cyanix.pixfold.ui.organize.RenamePlanPage
import com.cyanix.pixfold.ui.organize.SortAndPreviewPage
import com.cyanix.pixfold.ui.organize.ViewMode
import com.cyanix.pixfold.ui.plan.ExecutionReportPage
import com.cyanix.pixfold.ui.preview.ImagePreview
import com.cyanix.pixfold.ui.preview.PreviewRename
import com.cyanix.pixfold.ui.task.withCancellationToken
import com.cyanix.pixfold.ui.workspace.ThumbnailSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

const val TAG_WORKBENCH_ROOT = "workbench-root"
const val TAG_WORKBENCH_BACK = "workbench-back"
const val TAG_WORKBENCH_MORE = "workbench-more"
const val TAG_WORKBENCH_TAB_PAGES = "workbench-tab-pages"
const val TAG_WORKBENCH_TAB_INFO = "workbench-tab-info"
const val TAG_WORKBENCH_TAB_DELIVERY = "workbench-tab-delivery"
const val TAG_WORKBENCH_ENDPOINT_FOLDER = "workbench-endpoint-folder"
const val TAG_WORKBENCH_ENDPOINT_CBZ = "workbench-endpoint-cbz"
const val TAG_WORKBENCH_FOLDER_RULES = "workbench-folder-rules"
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
    /** 仅用于单测/预览直达文件夹整理终态。 */
    initialRenameReport: ExecutionReport? = null,
    contentInsets: WindowInsets = WindowInsets.safeDrawing,
) {
    var activeTab by remember(collection?.id, initialTab) { mutableStateOf(initialTab) }
    var previewIndex by remember(collection?.id) { mutableStateOf<Int?>(null) }
    var menuExpanded by remember { mutableStateOf(false) }
    var resetEpoch by remember(collection?.id) { mutableIntStateOf(0) }

    // 整理到文件夹的本地执行态
    var folderPlanMode by remember(collection?.id) { mutableStateOf(false) }
    var renameCleanEmptyDirs by remember(collection?.id) { mutableStateOf(false) }
    var renameConfirmFlow by remember(collection?.id) { mutableStateOf(ConfirmFlowState()) }
    var renameReport by remember(collection?.id) { mutableStateOf<ExecutionReport?>(initialRenameReport) }
    var renameUndoMessage by remember(collection?.id) { mutableStateOf<Msg?>(null) }
    var openFileManagerFailed by remember(collection?.id, renameReport) { mutableStateOf(false) }
    var renameExecuting by remember(collection?.id) { mutableStateOf(false) }
    var renameUndoing by remember(collection?.id) { mutableStateOf(false) }
    var renameProgress by remember(collection?.id) { mutableStateOf<TaskProgress?>(null) }
    var renameCancelToken by remember(collection?.id) { mutableStateOf<CancellationToken?>(null) }

    // 打包成 CBZ 的本地执行态
    var packConflictPolicy by remember(collection?.id) { mutableStateOf(OutputConflictPolicy.Rename) }
    var packSourcePolicy by remember(collection?.id) { mutableStateOf(SourcePolicy.Keep) }
    var packCleanEmptyDirs by remember(collection?.id) { mutableStateOf(false) }
    var packConfirmFlow by remember(collection?.id) { mutableStateOf(ConfirmFlowState()) }
    var packReport by remember(collection?.id) { mutableStateOf<ExecutionReport?>(null) }
    var packUndoMessage by remember(collection?.id) { mutableStateOf<Msg?>(null) }
    var packExecuting by remember(collection?.id) { mutableStateOf(false) }
    var packCancelling by remember(collection?.id) { mutableStateOf(false) }
    var packProgress by remember(collection?.id) { mutableStateOf<TaskProgress?>(null) }
    var packError by remember(collection?.id) { mutableStateOf<String?>(null) }
    var packCancelToken by remember(collection?.id) { mutableStateOf<CancellationToken?>(null) }
    var packPreflight by remember(collection?.id) { mutableStateOf<PackUiPreflight?>(null) }

    val scope = rememberCoroutineScope()
    val resources = LocalResources.current
    val currentPackExecutor by rememberUpdatedState(packExecutor)

    // 大图预览打开时拦截返回键，优先关预览而不退工作台。
    BackHandler(enabled = previewIndex != null) {
        previewIndex = null
    }

    val scopedLibraryState = remember(rootPath, volume) {
        if (volume != null) {
            LibraryState(
                rootPath = rootPath,
                volumes = listOf(volume),
                activeVolumeId = volume.id,
            )
        } else {
            LibraryState(rootPath = rootPath, volumes = emptyList(), activeVolumeId = "")
        }
    }

    // 切入交付 + 打包成 CBZ 时按需跑只读预检
    LaunchedEffect(activeTab, endpoint, volume, packConflictPolicy, packSourcePolicy) {
        if (activeTab != WorkbenchTab.Delivery || endpoint != DeliveryEndpoint.PackToCbz) {
            return@LaunchedEffect
        }
        val executor = currentPackExecutor ?: return@LaunchedEffect
        val targetVolume = volume ?: return@LaunchedEffect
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
        val volumeNumber = volume?.volume ?: parseVolumeNumber(collection.name)
        val volumeMark = volumeNumber?.toString()?.padStart(2, '0')
        val folderSummary = remember(collection, pageOrderState, namingState, rootPath) {
            summarizeFolderDelivery(collection, pageOrderState, namingState, rootPath)
        }
        val cbzSummary = remember(collection, volume, probedSource) {
            volume?.let { summarizeCbzDelivery(collection, it, probedSource) }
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
                            if (collection.isArchive) {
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
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth(),
                            ) {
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

                                when (endpoint) {
                                    DeliveryEndpoint.OrganizeToFolder -> {
                                        val currentRenameReport = renameReport
                                        if (collection.isArchive) {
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
                                            QuietSection(
                                                modifier = Modifier
                                                    .padding(horizontal = 16.dp, vertical = 4.dp)
                                                    .testTag(TAG_WORKBENCH_FOLDER_RESULT_BANNER),
                                                contentPadding = PaddingValues(14.dp),
                                            ) {
                                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                                    Text(
                                                        text = stringResource(
                                                            R.string.workbench_folder_result_title,
                                                            currentRenameReport.succeededCount,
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
                                                            onClick = {
                                                                val opened = onOpenInFileManager?.invoke() ?: false
                                                                openFileManagerFailed = !opened
                                                            },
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
                                                        TextButton(
                                                            onClick = { activeTab = WorkbenchTab.Pages },
                                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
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
                                            ExecutionReportPage(
                                                report = currentRenameReport,
                                                undoMessage = renameUndoMessage,
                                                undoing = renameUndoing,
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
                                            QuietSection(
                                                modifier = Modifier
                                                    .padding(horizontal = 16.dp, vertical = 4.dp)
                                                    .testTag(TAG_WORKBENCH_FOLDER_SUMMARY),
                                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                                            ) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                ) {
                                                    Column(
                                                        modifier = Modifier.weight(1f),
                                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                                    ) {
                                                        Text(
                                                            text = stringResource(R.string.workbench_inplace_output_title),
                                                            style = MaterialTheme.typography.titleSmallEmphasized,
                                                            color = MaterialTheme.colorScheme.onSurface,
                                                        )
                                                        Text(
                                                            text = stringResource(R.string.workbench_inplace_output_body),
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        )
                                                        val statsText = if (
                                                            folderSummary.renameCount == 0 &&
                                                            folderSummary.conflictOrSkipCount == 0
                                                        ) {
                                                            stringResource(R.string.workbench_folder_summary_no_changes)
                                                        } else {
                                                            stringResource(
                                                                R.string.workbench_folder_summary_counts,
                                                                folderSummary.renameCount,
                                                                folderSummary.conflictOrSkipCount,
                                                            )
                                                        }
                                                        Text(
                                                            text = statsText,
                                                            style = MaterialTheme.typography.bodySmall.withTnum(),
                                                            color = if (folderSummary.conflictOrSkipCount > 0) {
                                                                MaterialTheme.colorScheme.error
                                                            } else {
                                                                MaterialTheme.colorScheme.primary
                                                            },
                                                        )
                                                    }
                                                    TextButton(
                                                        onClick = { folderPlanMode = !folderPlanMode },
                                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                                        modifier = Modifier.heightIn(min = 48.dp),
                                                    ) {
                                                        Text(
                                                            text = stringResource(
                                                                if (folderPlanMode) {
                                                                    R.string.workbench_folder_back_to_rules
                                                                } else {
                                                                    R.string.workbench_folder_generate_preview
                                                                },
                                                            ),
                                                            maxLines = 1,
                                                            softWrap = false,
                                                        )
                                                    }
                                                }
                                            }
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 16.dp, vertical = 2.dp),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            ) {
                                                TextButton(
                                                    onClick = { folderPlanMode = false },
                                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                                    modifier = Modifier
                                                        .heightIn(min = 48.dp)
                                                        .testTag(TAG_WORKBENCH_FOLDER_RULES),
                                                ) {
                                                    Text(
                                                        text = stringResource(R.string.workbench_folder_mode_rules),
                                                        color = if (!folderPlanMode) {
                                                            MaterialTheme.colorScheme.primary
                                                        } else {
                                                            MaterialTheme.colorScheme.onSurfaceVariant
                                                        },
                                                        maxLines = 1,
                                                        softWrap = false,
                                                    )
                                                }
                                                TextButton(
                                                    onClick = { folderPlanMode = true },
                                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                                    modifier = Modifier
                                                        .heightIn(min = 48.dp)
                                                        .testTag(TAG_WORKBENCH_FOLDER_PLAN),
                                                ) {
                                                    Text(
                                                        text = stringResource(R.string.workbench_folder_mode_plan),
                                                        color = if (folderPlanMode) {
                                                            MaterialTheme.colorScheme.primary
                                                        } else {
                                                            MaterialTheme.colorScheme.onSurfaceVariant
                                                        },
                                                        maxLines = 1,
                                                        softWrap = false,
                                                    )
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
                                                                    onWorkspaceMutated()
                                                                }
                                                            } else {
                                                                renameReport = executeRenamePlan(plan.ops)
                                                            }
                                                        }
                                                    },
                                                    onCancelConfirm = { renameConfirmFlow = renameConfirmFlow.cancel() },
                                                    onExecute = {},
                                                    contentInsets = WindowInsets(0),
                                                    onBack = { folderPlanMode = false },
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
                                            if (volume != null && cbzSummary != null) {
                                                QuietSection(
                                                    modifier = Modifier
                                                        .padding(horizontal = 16.dp, vertical = 4.dp)
                                                        .testTag(TAG_WORKBENCH_CBZ_SUMMARY),
                                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                                                ) {
                                                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                        Text(
                                                            text = stringResource(
                                                                R.string.workbench_cbz_summary_target,
                                                                cbzSummary.outputPath,
                                                            ),
                                                            style = MaterialTheme.typography.titleSmallEmphasized,
                                                            color = MaterialTheme.colorScheme.onSurface,
                                                            maxLines = 2,
                                                            overflow = TextOverflow.Ellipsis,
                                                        )
                                                        val pagePart = pluralStringResource(
                                                            R.plurals.shelf_image_count,
                                                            cbzSummary.pageCount,
                                                            cbzSummary.pageCount,
                                                        )
                                                        val metaPart = if (cbzSummary.changedMetaFieldCount > 0) {
                                                            pluralStringResource(
                                                                R.plurals.workbench_cbz_summary_meta_changes,
                                                                cbzSummary.changedMetaFieldCount,
                                                                cbzSummary.changedMetaFieldCount,
                                                            )
                                                        } else {
                                                            stringResource(R.string.workbench_cbz_summary_meta_default)
                                                        }
                                                        Text(
                                                            text = "$pagePart · $metaPart",
                                                            style = MaterialTheme.typography.bodySmall.withTnum(),
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        )
                                                        if (cbzSummary.hasOutputConflict) {
                                                            Text(
                                                                text = stringResource(R.string.workbench_cbz_summary_conflict),
                                                                style = MaterialTheme.typography.bodySmall,
                                                                color = MaterialTheme.colorScheme.error,
                                                            )
                                                        }
                                                        if (cbzSummary.pendingIssueCount > 0) {
                                                            Row(
                                                                modifier = Modifier.fillMaxWidth(),
                                                                verticalAlignment = Alignment.CenterVertically,
                                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                            ) {
                                                                Text(
                                                                    text = pluralStringResource(
                                                                        R.plurals.workbench_cbz_summary_pending,
                                                                        cbzSummary.pendingIssueCount,
                                                                        cbzSummary.pendingIssueCount,
                                                                    ),
                                                                    style = MaterialTheme.typography.bodySmall.withTnum(),
                                                                    color = MaterialTheme.colorScheme.tertiary,
                                                                    modifier = Modifier.weight(1f),
                                                                )
                                                                TextButton(
                                                                    onClick = { activeTab = WorkbenchTab.Info },
                                                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                                                    modifier = Modifier
                                                                        .heightIn(min = 48.dp)
                                                                        .testTag(TAG_WORKBENCH_CBZ_GO_INFO),
                                                                ) {
                                                                    Text(
                                                                        text = stringResource(R.string.workbench_cbz_go_info),
                                                                        maxLines = 1,
                                                                        softWrap = false,
                                                                    )
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                            }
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
                                                    val targetVol = volume ?: return@PackPreviewPage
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
                                                        val targetVol = volume ?: return@PackPreviewPage
                                                        val plans = buildPackagePlans(
                                                            listOf(targetVol),
                                                            packConflictPolicy,
                                                            packSourcePolicy,
                                                        )
                                                        val executor = packExecutor
                                                        if (executor == null) {
                                                            packReport = executePackagePlans(plans)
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
