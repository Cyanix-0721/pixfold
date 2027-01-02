package com.cyanix.pixfold

import android.app.Application
import android.content.Context
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.net.toUri
import androidx.lifecycle.AndroidViewModel
import coil3.ImageLoader
import coil3.request.CachePolicy
import com.cyanix.pixfold.data.coil.CoilThumbnailSource
import com.cyanix.pixfold.data.coil.ImageLoaderCoilImageFetcher
import com.cyanix.pixfold.data.saf.AndroidSafSource
import com.cyanix.pixfold.data.saf.SafArchiveIndexProbe
import com.cyanix.pixfold.data.saf.SafArchiveReader
import com.cyanix.pixfold.data.task.ForegroundTaskKind
import com.cyanix.pixfold.data.task.PackTaskBus
import com.cyanix.pixfold.data.task.PackTaskSettled
import com.cyanix.pixfold.data.task.PackTaskState
import com.cyanix.pixfold.data.task.TaskNotificationTarget
import com.cyanix.pixfold.data.task.UpdateMetadataTaskRequest
import com.cyanix.pixfold.domain.bench.ActivityKind
import com.cyanix.pixfold.domain.bench.BatchCbzVolumeDiff
import com.cyanix.pixfold.domain.bench.BookEditDraft
import com.cyanix.pixfold.domain.bench.DeliveryEndpoint
import com.cyanix.pixfold.domain.bench.WorkspaceBenchState
import com.cyanix.pixfold.domain.bench.buildCbzUpdateReport
import com.cyanix.pixfold.domain.bench.buildInitialBenchState
import com.cyanix.pixfold.domain.bench.defaultDeliveryEndpointFor
import com.cyanix.pixfold.domain.bench.reconcileBenchState
import com.cyanix.pixfold.domain.comic.withComicInfoValues
import com.cyanix.pixfold.domain.model.ComicVolume
import com.cyanix.pixfold.domain.model.ImageCollection
import com.cyanix.pixfold.domain.model.NamingState
import com.cyanix.pixfold.domain.naming.namingSchemeSeedOf
import com.cyanix.pixfold.domain.organize.OrganizeState
import com.cyanix.pixfold.domain.organize.organizeStateOf
import com.cyanix.pixfold.domain.organize.reconcileNamingState
import com.cyanix.pixfold.domain.organize.reconcileOrganizeState
import com.cyanix.pixfold.domain.pack.CbzMetaUpdateOutcome
import com.cyanix.pixfold.domain.pack.CbzMetaUpdater
import com.cyanix.pixfold.domain.pack.UpdateFailure
import com.cyanix.pixfold.domain.plan.ExecutionReport
import com.cyanix.pixfold.domain.source.ArchiveIndexProbe
import com.cyanix.pixfold.domain.source.WorkspaceSource
import com.cyanix.pixfold.domain.task.CancellationToken
import com.cyanix.pixfold.ui.bench.ArchiveProbeLoader
import com.cyanix.pixfold.ui.library.LibraryVolumeLoader
import com.cyanix.pixfold.ui.organize.ViewMode
import com.cyanix.pixfold.ui.task.withCancellationToken
import com.cyanix.pixfold.ui.workspace.CachingThumbnailSource
import com.cyanix.pixfold.ui.workspace.PreviewImageCacheSource
import com.cyanix.pixfold.ui.workspace.WorkspaceController
import com.cyanix.pixfold.ui.workspace.WorkspaceState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 书架多选批量更新 CBZ 元数据的会话级控制器。
 *
 * 托管在 [PixFoldSession] 上，确保 Activity 因旋转/分屏/动态取色重建时：
 * - 在途更新协程不被 Compose `rememberCoroutineScope()` 取消；
 * - 进度、取消态、单卷结果与完成标记原样保留。
 */
@Stable
class BatchCbzUpdateSessionController(
    private val scope: CoroutineScope,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    var running: Boolean by mutableStateOf(false)
        private set
    var cancelling: Boolean by mutableStateOf(false)
        private set
    var currentIndex: Int by mutableIntStateOf(0)
        private set
    var currentTotal: Int by mutableIntStateOf(0)
        private set
    var currentName: String by mutableStateOf("")
        private set
    var outcomes: Map<String, CbzMetaUpdateOutcome> by mutableStateOf(emptyMap())
        private set
    var finishedOnce: Boolean by mutableStateOf(false)
        private set
    var busyError: Boolean by mutableStateOf(false)
        private set
    var errorMessage: String? by mutableStateOf(null)
        private set

    private var activeToken: CancellationToken? = null
    private var activeJob: Job? = null
    private var foregroundBacked: Boolean = false
    private val emittedUpdatedIds = HashSet<String>()
    private var latestOnVolumeUpdated: (ComicVolume) -> Unit = {}
    private var latestOnWorkspaceMutated: () -> Unit = {}
    private var latestOnActivityRecorded: (ActivityKind, ExecutionReport) -> Unit = { _, _ -> }

    /** 更新回调引用（Activity 重建后指向最新宿主，避免回调打到旧实例）。 */
    fun updateCallbacks(
        onVolumeUpdated: (ComicVolume) -> Unit,
        onWorkspaceMutated: () -> Unit,
        onActivityRecorded: (ActivityKind, ExecutionReport) -> Unit,
    ) {
        latestOnVolumeUpdated = onVolumeUpdated
        latestOnWorkspaceMutated = onWorkspaceMutated
        latestOnActivityRecorded = onActivityRecorded
    }

    /** 启动批量更新；若已有任务在途或目标列表为空则忽略。 */
    fun start(
        targets: List<BatchCbzVolumeDiff>,
        metaUpdater: CbzMetaUpdater?,
        onVolumeUpdated: (ComicVolume) -> Unit,
        onWorkspaceMutated: () -> Unit,
        onActivityRecorded: (ActivityKind, ExecutionReport) -> Unit,
        workspaceTreeUri: String? = null,
        workspaceRootName: String = "",
        foregroundMetaEnqueuer: ((UpdateMetadataTaskRequest) -> Boolean)? = null,
    ) {
        if (running || targets.isEmpty()) return
        updateCallbacks(onVolumeUpdated, onWorkspaceMutated, onActivityRecorded)
        busyError = false
        errorMessage = null

        if (foregroundMetaEnqueuer != null && workspaceTreeUri != null) {
            val request = UpdateMetadataTaskRequest(
                treeUri = workspaceTreeUri,
                rootDisplayName = workspaceRootName,
                targets = targets,
                workspaceName = workspaceRootName,
                ownerTag = FOREGROUND_OWNER_TAG,
                returnTarget = TaskNotificationTarget.ResumeCurrentScreen,
            )
            val accepted = runCatching { foregroundMetaEnqueuer(request) }.getOrElse { err ->
                errorMessage = err.message ?: err::class.simpleName
                return
            }
            if (!accepted) {
                busyError = true
                return
            }
            startObservingForeground(targets)
            return
        }

        val updater = metaUpdater ?: return
        foregroundBacked = false
        emittedUpdatedIds.clear()
        val token = CancellationToken()
        activeToken = token
        cancelling = false
        running = true
        currentIndex = 0
        currentTotal = targets.size
        currentName = targets.first().displayName
        val nextOutcomes = outcomes.toMutableMap()
        targets.forEach { nextOutcomes.remove(it.volume.id) }
        outcomes = nextOutcomes

        activeJob = scope.launch {
            var anyUpdated = false
            try {
                for ((idx, entry) in targets.withIndex()) {
                    if (token.isCancelled) {
                        val cancelledMap = outcomes.toMutableMap()
                        cancelledMap[entry.volume.id] = CbzMetaUpdateOutcome.Failed(UpdateFailure.Cancelled)
                        outcomes = cancelledMap
                        continue
                    }
                    currentIndex = idx + 1
                    currentName = entry.displayName
                    val result = withCancellationToken(token) {
                        withContext(ioDispatcher) {
                            runCatching {
                                updater.update(
                                    plan = entry.plan,
                                    volume = entry.volume,
                                    shouldStop = { token.isCancelled },
                                    onProgress = { _, _ -> },
                                )
                            }.getOrElse { err ->
                                if (err is CancellationException) throw err
                                CbzMetaUpdateOutcome.Failed(
                                    reason = UpdateFailure.ReadFailed,
                                    detail = err.message ?: err::class.simpleName,
                                )
                            }
                        }
                    }
                    val updatedMap = outcomes.toMutableMap()
                    updatedMap[entry.volume.id] = result
                    outcomes = updatedMap
                    if (result is CbzMetaUpdateOutcome.Updated) {
                        anyUpdated = true
                        latestOnVolumeUpdated(withComicInfoValues(entry.volume, entry.plan.comicInfoXml))
                    }
                }
            } finally {
                running = false
                cancelling = false
                activeToken = null
                activeJob = null
                if (outcomes.isNotEmpty()) {
                    finishedOnce = true
                    val reportEntries = targets.mapNotNull { e ->
                        val outcome = outcomes[e.volume.id] ?: return@mapNotNull null
                        Triple(e.volume.id, e.displayName, outcome)
                    }
                    if (reportEntries.isNotEmpty()) {
                        latestOnActivityRecorded(ActivityKind.UpdateMetadata, buildCbzUpdateReport(reportEntries))
                    }
                }
                if (anyUpdated) latestOnWorkspaceMutated()
            }
        }
    }

    private fun startObservingForeground(targets: List<BatchCbzVolumeDiff>) {
        val targetById = targets.associateBy { it.volume.id }
        foregroundBacked = true
        emittedUpdatedIds.clear()
        running = true
        cancelling = false
        finishedOnce = false
        currentIndex = 0
        currentTotal = targets.size
        currentName = targets.first().displayName
        val baseOutcomes = outcomes.toMutableMap()
        targets.forEach { baseOutcomes.remove(it.volume.id) }
        outcomes = baseOutcomes

        activeJob = scope.launch {
            var anyUpdated = false
            PackTaskBus.state.collect { busState ->
                when (busState) {
                    is PackTaskState.Running -> {
                        if (busState.ownerTag != FOREGROUND_OWNER_TAG ||
                            busState.kind != ForegroundTaskKind.UpdateMetadata
                        ) {
                            return@collect
                        }
                        cancelling = busState.cancelling
                        currentIndex = busState.progress.processed
                        currentTotal = busState.progress.total
                        busState.currentItemName?.let { currentName = it }
                        if (busState.metaOutcomes.isNotEmpty()) {
                            val merged = outcomes.toMutableMap()
                            merged.putAll(busState.metaOutcomes)
                            outcomes = merged
                            busState.metaOutcomes.forEach { (id, outcome) ->
                                if (outcome is CbzMetaUpdateOutcome.Updated && emittedUpdatedIds.add(id)) {
                                    anyUpdated = true
                                    targetById[id]?.let { entry ->
                                        latestOnVolumeUpdated(
                                            withComicInfoValues(entry.volume, entry.plan.comicInfoXml),
                                        )
                                    }
                                }
                            }
                        }
                    }
                    is PackTaskState.Settled -> {
                        if (busState.ownerTag != FOREGROUND_OWNER_TAG) return@collect
                        val settled = PackTaskBus.consumeResultFor(FOREGROUND_OWNER_TAG) ?: return@collect
                        when (settled) {
                            is PackTaskSettled.MetaUpdateDone -> {
                                val merged = outcomes.toMutableMap()
                                merged.putAll(settled.outcomes)
                                outcomes = merged
                                settled.outcomes.forEach { (id, outcome) ->
                                    if (outcome is CbzMetaUpdateOutcome.Updated && emittedUpdatedIds.add(id)) {
                                        anyUpdated = true
                                        targetById[id]?.let { entry ->
                                            latestOnVolumeUpdated(
                                                withComicInfoValues(entry.volume, entry.plan.comicInfoXml),
                                            )
                                        }
                                    }
                                }
                                finishedOnce = true
                                val reportEntries = targets.mapNotNull { e ->
                                    val outcome = outcomes[e.volume.id] ?: return@mapNotNull null
                                    Triple(e.volume.id, e.displayName, outcome)
                                }
                                if (reportEntries.isNotEmpty()) {
                                    latestOnActivityRecorded(
                                        ActivityKind.UpdateMetadata,
                                        buildCbzUpdateReport(reportEntries),
                                    )
                                }
                                if (anyUpdated) latestOnWorkspaceMutated()
                            }
                            is PackTaskSettled.Error -> errorMessage = settled.message
                            is PackTaskSettled.Rejected -> errorMessage = settled.message
                            is PackTaskSettled.Done, is PackTaskSettled.Cancelled -> Unit
                        }
                        running = false
                        cancelling = false
                        foregroundBacked = false
                        activeJob = null
                        throw CancellationException("foreground observation completed")
                    }
                    PackTaskState.Idle -> Unit
                }
            }
        }
    }

    /** 请求取消当前在途更新。 */
    fun cancel() {
        if (!running) return
        cancelling = true
        if (foregroundBacked) {
            PackTaskBus.requestCancel()
        } else {
            activeToken?.cancel()
        }
    }

    /** 在非运行态清空本轮进度与结果（供关闭面板时复位）。 */
    fun reset() {
        if (running) return
        cancelling = false
        currentIndex = 0
        currentTotal = 0
        currentName = ""
        outcomes = emptyMap()
        finishedOnce = false
        busyError = false
        errorMessage = null
        emittedUpdatedIds.clear()
    }

    /** 会话销毁时取消在途任务并释放回调引用。 */
    fun close() {
        if (!foregroundBacked) {
            activeToken?.cancel()
        }
        activeJob?.cancel()
        activeToken = null
        activeJob = null
        foregroundBacked = false
        running = false
        cancelling = false
        latestOnVolumeUpdated = {}
        latestOnWorkspaceMutated = {}
        latestOnActivityRecorded = { _, _ -> }
    }

    companion object {
        internal const val FOREGROUND_OWNER_TAG = "batch_meta_update"
    }
}

/**
 * 跨配置变更存活的应用级会话容器（P1 #7）。
 *
 * 托管需要跨越屏幕旋转 / 分屏 / 动态取色切换的长生命周期对象与未保存工作流状态：
 * - [workspaceController]：SAF 目录授权状态机、扫描协程与 `ContentObserver`；
 * - [coilImageLoader] / [thumbnailSource] / [previewImageSource]：解码器与内存 LRU 缓存；
 * - [volumeLoader]：工作流 B 异步卷探测与手工元数据编辑；
 * - [safArchiveReader] / [archiveIndexProbe] / [archiveProbeLoader]：S2 归档目录索引缓存与异步探测；
 * - [organizeState] / [namingState] / [activeCollectionId] / [activeLibraryVolumeId]：工作流未保存编辑态。
 *
 * 生产路径由 [PixFoldSessionViewModel] 持有并在 `onCleared()` 中调 [close]；
 * 既有 Compose UI 测试直接调 `PixFoldApp(...)` 时走本地 `remember` + `DisposableEffect.onDispose { close() }`，
 * 保持 100% 用例隔离且不泄漏 `ImageLoader` / `ContentObserver`。
 */
class PixFoldSession(
    val workspaceSource: WorkspaceSource,
    val coilImageLoader: ImageLoader,
    val thumbnailSource: CachingThumbnailSource,
    val previewImageSource: PreviewImageCacheSource,
    val workspaceController: WorkspaceController,
    val volumeLoader: LibraryVolumeLoader,
    val safArchiveReader: SafArchiveReader,
    val archiveIndexProbe: ArchiveIndexProbe,
    val archiveProbeLoader: ArchiveProbeLoader,
    val batchCbzUpdateController: BatchCbzUpdateSessionController,
    val shareImportController: ShareImportSessionController,
    private val ownedScope: CoroutineScope? = null,
    private val onShutdownImageLoader: () -> Unit = { coilImageLoader.shutdown() },
) {
    var activeCollectionId: String by mutableStateOf("")
    /** 排序页视图模式（网格/列表）；预览往返时由上层恢复（2026-12-05 真机缺陷修复）。 */
    var activeSortMode: ViewMode by mutableStateOf(ViewMode.Grid)
    var organizeState: OrganizeState by mutableStateOf(organizeStateOf(emptyList()))
    var namingState: NamingState by mutableStateOf(NamingState(namingSchemeSeedOf(emptyList())))
    var activeLibraryVolumeId: String? by mutableStateOf(null)
    /** S1 工作区处理台状态：返回首页时保留确认/忽略与展开态，仅切换工作区时重置。 */
    var benchState: WorkspaceBenchState by mutableStateOf(
        buildInitialBenchState(workspaceKey = null, collections = emptyList()),
    )
    /** S1 图集工作台各集合的交付终点覆盖；仅切换工作区时重置。 */
    var workbenchEndpoints: Map<String, DeliveryEndpoint> by mutableStateOf(emptyMap())
    /** S7 图集工作台未保存的改书草稿（按 collectionId 索引）；跨配置变更存活，避免塞入 1MB Bundle。 */
    var bookEditDrafts: Map<String, BookEditDraft> by mutableStateOf(emptyMap())

    var isClosed: Boolean = false
        private set

    private var workspaceBootstrapped: Boolean = false
    private var observedWorkspaceKeyInitialized: Boolean = false
    private var observedWorkspaceKey: String? = null
    private var organizeInitialized: Boolean = false
    private var organizeWorkspaceKey: String? = null
    private var lastReconciledCollections: List<ImageCollection> = emptyList()
    private var benchInitialized: Boolean = false
    private var benchWorkspaceKey: String? = null
    private var lastBenchCollections: List<ImageCollection> = emptyList()

    /**
     * 仅在会话首次启动时执行冷启动恢复（`prime` 或 `restore`）。
     *
     * 配置变更重建 Activity 时本会话实例存活，跳过重复启动以免把已经 `Ready` 的工作区打回 `Idle`/`Loading`。
     */
    fun ensureWorkspaceStarted(lazy: Boolean) {
        if (workspaceBootstrapped) return
        workspaceBootstrapped = true
        if (lazy) {
            workspaceController.prime()
        } else {
            workspaceController.restore()
        }
    }

    /**
     * 仅在工作区句柄**真正切换**时清空缩略图与预览缓存。
     *
     * 旋转屏幕或同工作区刷新时句柄未变，保留已解码的 LRU 缓存避免整屏重解码闪烁。
     */
    fun onWorkspaceHandleObserved(workspaceKey: String?) {
        if (!observedWorkspaceKeyInitialized) {
            observedWorkspaceKeyInitialized = true
            observedWorkspaceKey = workspaceKey
            archiveProbeLoader.syncWorkspace(workspaceKey)
            return
        }
        if (observedWorkspaceKey != workspaceKey) {
            observedWorkspaceKey = workspaceKey
            archiveProbeLoader.cancelAll()
            archiveProbeLoader.syncWorkspace(workspaceKey)
            safArchiveReader.clearCache()
            thumbnailSource.clearCache()
            previewImageSource.clearCache()
        }
    }

    /**
     * 组合期同步工作流 A 的共享状态：
     * - 首次同步或切换工作区：重新播种；
     * - 同工作区实时刷新（集合变更）：增量对账保留人工排序与改名覆盖；
     * - 配置变更重建且数据未变：完全空操作，原样保留未保存编辑。
     */
    fun syncOrganizeCollections(
        workspaceKey: String?,
        collections: List<ImageCollection>,
    ) {
        if (!organizeInitialized || organizeWorkspaceKey != workspaceKey) {
            organizeInitialized = true
            organizeWorkspaceKey = workspaceKey
            lastReconciledCollections = collections
            activeCollectionId = collections.firstOrNull()?.id.orEmpty()
            organizeState = organizeStateOf(collections)
            namingState = NamingState(namingSchemeSeedOf(collections))
            return
        }
        if (lastReconciledCollections != collections) {
            lastReconciledCollections = collections
            organizeState = reconcileOrganizeState(organizeState, collections)
            namingState = reconcileNamingState(namingState, collections)
        }
    }

    /**
     * 组合期同步工作区处理台状态：
     * - 仅切换工作区（或回到 [WorkspaceState.None]）时重置确认/忽略、展开态与交付终点；
     * - 同工作区 [WorkspaceState.Ready] 集合变更时调用 [reconcileBenchState] 保留人工决定；
     * - [WorkspaceState.Loading] / [WorkspaceState.Denied] / [WorkspaceState.Failed] 不拿空表覆盖已有状态。
     */
    fun syncBenchState(
        workspaceState: WorkspaceState,
        collections: List<ImageCollection>,
    ) {
        when (workspaceState) {
            WorkspaceState.None -> {
                if (!benchInitialized || benchWorkspaceKey != null || lastBenchCollections.isNotEmpty()) {
                    benchInitialized = true
                    benchWorkspaceKey = null
                    lastBenchCollections = emptyList()
                    benchState = buildInitialBenchState(workspaceKey = null, collections = emptyList())
                    workbenchEndpoints = emptyMap()
                    clearWorkspaceBookEditDrafts()
                }
            }
            is WorkspaceState.Idle -> {
                val key = workspaceState.handle.treeUri
                if (!benchInitialized || benchWorkspaceKey != key) {
                    benchInitialized = true
                    benchWorkspaceKey = key
                    lastBenchCollections = emptyList()
                    benchState = buildInitialBenchState(workspaceKey = key, collections = emptyList())
                    workbenchEndpoints = emptyMap()
                    clearWorkspaceBookEditDrafts()
                }
            }
            is WorkspaceState.Ready -> {
                val key = workspaceState.handle.treeUri
                if (!benchInitialized || benchWorkspaceKey != key) {
                    benchInitialized = true
                    benchWorkspaceKey = key
                    lastBenchCollections = collections
                    benchState = buildInitialBenchState(workspaceKey = key, collections = collections)
                    workbenchEndpoints = emptyMap()
                    clearWorkspaceBookEditDrafts()
                } else if (lastBenchCollections != collections) {
                    lastBenchCollections = collections
                    benchState = reconcileBenchState(benchState, key, collections)
                    val validIds = collections.mapTo(HashSet()) { it.id }
                    val pruned = workbenchEndpoints.filterKeys { it in validIds }
                    if (pruned.size != workbenchEndpoints.size) {
                        workbenchEndpoints = pruned
                    }
                    val prunedDrafts = bookEditDrafts.filterKeys {
                        it.startsWith(SHARE_COLLECTION_PREFIX) || it in validIds
                    }
                    if (prunedDrafts.size != bookEditDrafts.size) {
                        bookEditDrafts = prunedDrafts
                    }
                }
            }
            WorkspaceState.Loading, is WorkspaceState.Denied, is WorkspaceState.Failed -> Unit
        }
    }

    /** 读取指定图集未保存的 S7 改书草稿。 */
    fun bookEditDraftFor(collectionId: String): BookEditDraft? = bookEditDrafts[collectionId]

    /** 保存或清除指定图集的 S7 改书草稿；无改动草稿自动移出映射表。 */
    fun setBookEditDraft(collectionId: String, draft: BookEditDraft?) {
        if (draft == null || !draft.hasChanges) {
            clearBookEditDraft(collectionId)
        } else {
            bookEditDrafts = bookEditDrafts + (collectionId to draft)
        }
    }

    /** 清除指定图集的 S7 改书草稿。 */
    fun clearBookEditDraft(collectionId: String) {
        if (collectionId in bookEditDrafts) {
            bookEditDrafts = bookEditDrafts - collectionId
        }
    }

    /** 清除全部外部分享会话（`share:` 前缀）的 S7 改书草稿。 */
    fun clearShareBookEditDrafts() {
        val kept = bookEditDrafts.filterKeys { !it.startsWith(SHARE_COLLECTION_PREFIX) }
        if (kept.size != bookEditDrafts.size) {
            bookEditDrafts = kept
        }
    }

    private fun clearWorkspaceBookEditDrafts() {
        val kept = bookEditDrafts.filterKeys { it.startsWith(SHARE_COLLECTION_PREFIX) }
        if (kept.size != bookEditDrafts.size) {
            bookEditDrafts = kept
        }
    }

    /** 读取指定图集当前生效的交付终点（用户覆盖优先，否则按领域建议默认）。 */
    fun endpointFor(collection: ImageCollection): DeliveryEndpoint =
        workbenchEndpoints[collection.id] ?: defaultDeliveryEndpointFor(collection)

    /** 更新指定图集的交付终点。 */
    fun setEndpoint(collectionId: String, endpoint: DeliveryEndpoint) {
        workbenchEndpoints = workbenchEndpoints + (collectionId to endpoint)
    }

    /** 清除指定图集的交付终点覆盖（回到默认建议）。 */
    fun clearEndpoint(collectionId: String) {
        if (collectionId in workbenchEndpoints) {
            workbenchEndpoints = workbenchEndpoints - collectionId
        }
    }

    /**
     * 返回首页时重置两条工作流的未保存编辑态（2026-10-14 用户裁决）。
     */
    fun resetWorkflowSessions(
        workspaceKey: String?,
        rootPath: String,
        collections: List<ImageCollection>,
        baseVolumes: List<ComicVolume>,
    ) {
        organizeInitialized = true
        organizeWorkspaceKey = workspaceKey
        lastReconciledCollections = collections
        organizeState = organizeStateOf(collections)
        namingState = NamingState(namingSchemeSeedOf(collections))
        activeCollectionId = collections.firstOrNull()?.id.orEmpty()
        activeSortMode = ViewMode.Grid
        activeLibraryVolumeId = null
        bookEditDrafts = emptyMap()
        volumeLoader.resetToBase(
            workspaceKey = workspaceKey,
            rootPath = rootPath,
            baseVolumes = baseVolumes,
        )
    }

    /** 释放全部平台与协程资源（幂等）。 */
    fun close() {
        if (isClosed) return
        isClosed = true
        workspaceController.close()
        volumeLoader.cancelProbe()
        archiveProbeLoader.cancelAll()
        batchCbzUpdateController.close()
        shareImportController.close()
        safArchiveReader.clearCache()
        thumbnailSource.clearCache()
        previewImageSource.clearCache()
        onShutdownImageLoader()
        ownedScope?.cancel()
    }

    private companion object {
        const val SHARE_COLLECTION_PREFIX = "share:"
    }
}

/**
 * 承载 [PixFoldSession] 跨越配置变更的轻量 `AndroidViewModel`（P1 #7）。
 *
 * 复用 `androidx.activity:activity` 已传递引入的 `androidx.lifecycle.AndroidViewModel` /
 * `ViewModelProvider`，不增加任何新 Gradle 依赖。
 */
class PixFoldSessionViewModel(
    application: Application,
) : AndroidViewModel(application) {

    internal var sessionFactory: (Context, CoroutineDispatcher) -> PixFoldSession =
        { ctx, dispatcher -> createDefaultPixFoldSession(context = ctx, probeDispatcher = dispatcher) }

    private var _session: PixFoldSession? = null

    val session: PixFoldSession
        get() = _session ?: sessionFactory(getApplication(), Dispatchers.IO).also {
            _session = it
        }

    override fun onCleared() {
        _session?.close()
        _session = null
    }
}

internal fun createPixFoldImageLoader(context: Context): ImageLoader =
    ImageLoader.Builder(context)
        .memoryCachePolicy(CachePolicy.DISABLED)
        .diskCachePolicy(CachePolicy.DISABLED)
        .build()

internal fun createDefaultPixFoldSession(
    context: Context,
    probeDispatcher: CoroutineDispatcher = Dispatchers.IO,
    workspaceSourceOverride: WorkspaceSource? = null,
    scope: CoroutineScope? = null,
    onShutdownImageLoader: (() -> Unit)? = null,
): PixFoldSession {
    val appContext = context.applicationContext ?: context
    val ownedScope = if (scope == null) CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate) else null
    val activeScope = scope ?: requireNotNull(ownedScope)
    val source = workspaceSourceOverride ?: AndroidSafSource(appContext)
    val loader = createPixFoldImageLoader(appContext)
    val safArchiveReader = SafArchiveReader(appContext)
    val archiveIndexProbe = SafArchiveIndexProbe(safArchiveReader)
    val coilThumb = CoilThumbnailSource(
        ImageLoaderCoilImageFetcher(
            context = appContext,
            imageLoader = loader,
            archiveEntryBytes = { uri, path ->
                safArchiveReader.readEntryBytes(uri.toUri(), path)
            },
        ),
    )
    val thumbnailSource = CachingThumbnailSource(coilThumb)
    val previewImageSource = PreviewImageCacheSource(coilThumb)
    val controller = WorkspaceController(
        source = source,
        scope = activeScope,
        nameResolver = { treeUri ->
            (source as? AndroidSafSource)?.displayNameOf(treeUri).orEmpty()
        },
    )
    val volumeLoader = LibraryVolumeLoader(
        scope = activeScope,
        ioDispatcher = probeDispatcher,
    )
    val archiveProbeLoader = ArchiveProbeLoader(
        scope = activeScope,
        ioDispatcher = probeDispatcher,
    )
    val batchCbzUpdateController = BatchCbzUpdateSessionController(
        scope = activeScope,
        ioDispatcher = probeDispatcher,
    )
    val shareImportController = ShareImportSessionController(
        scope = activeScope,
        ioDispatcher = probeDispatcher,
    )
    return PixFoldSession(
        workspaceSource = source,
        coilImageLoader = loader,
        thumbnailSource = thumbnailSource,
        previewImageSource = previewImageSource,
        workspaceController = controller,
        volumeLoader = volumeLoader,
        safArchiveReader = safArchiveReader,
        archiveIndexProbe = archiveIndexProbe,
        archiveProbeLoader = archiveProbeLoader,
        batchCbzUpdateController = batchCbzUpdateController,
        shareImportController = shareImportController,
        ownedScope = ownedScope,
        onShutdownImageLoader = onShutdownImageLoader ?: { loader.shutdown() },
    )
}
