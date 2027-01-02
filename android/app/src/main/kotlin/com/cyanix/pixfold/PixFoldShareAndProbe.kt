package com.cyanix.pixfold

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import com.cyanix.pixfold.data.RawShareRequest
import com.cyanix.pixfold.data.ShareStagingProgress
import com.cyanix.pixfold.data.saf.SafVolumeProbeSession
import com.cyanix.pixfold.data.saf.outputDirRelOf
import com.cyanix.pixfold.data.saf.readComicInfoFromFile
import com.cyanix.pixfold.data.stageSharedRequestToCache
import com.cyanix.pixfold.data.task.PackTaskBus
import com.cyanix.pixfold.domain.bench.DeliveryEndpoint
import com.cyanix.pixfold.domain.bench.ShareImportPlan
import com.cyanix.pixfold.domain.bench.SharedIncomingItem
import com.cyanix.pixfold.domain.bench.WorkbenchTab
import com.cyanix.pixfold.domain.bench.buildShareImportPlan
import com.cyanix.pixfold.domain.comic.ExistingComicInfoProbe
import com.cyanix.pixfold.domain.comic.OutputExistsProbe
import com.cyanix.pixfold.domain.comic.applyExistingComicInfo
import com.cyanix.pixfold.domain.comic.comicVolumesFrom
import com.cyanix.pixfold.domain.comic.markOutputExists
import com.cyanix.pixfold.domain.library.libraryStateOf
import com.cyanix.pixfold.domain.library.reconcileLibrary
import com.cyanix.pixfold.domain.model.ComicVolume
import com.cyanix.pixfold.domain.source.ArchiveIndexProbe
import com.cyanix.pixfold.nav.CollectionWorkbenchRoute
import com.cyanix.pixfold.nav.ShareImportRoute
import com.cyanix.pixfold.ui.bench.ArchiveProbeLoader
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URI
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.coroutineContext

/** 防闪延迟：极小分享文件在该时间内完成则不弹出加载对话框。 */
internal const val DEFAULT_SHARE_DIALOG_DELAY_MILLIS: Long = 150L

/**
 * 托管在 [PixFoldSession] 上的 S8 外部分享暂存控制器。
 *
 * 确保复制大文件期间发生旋转/分屏/动态取色重建时，后台 IO 协程不被取消、进度与完成计划原样保留（#r6-2）。
 */
@Stable
class ShareImportSessionController(
    private val scope: CoroutineScope,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val dialogDelayMillis: Long = DEFAULT_SHARE_DIALOG_DELAY_MILLIS,
    private val stager: ((
        context: Context,
        request: RawShareRequest,
        batchId: String,
        isCancelled: () -> Boolean,
        onProgress: (ShareStagingProgress) -> Unit,
    ) -> List<SharedIncomingItem>)? = null,
) {
    var staging: Boolean by mutableStateOf(false)
        private set
    var showDialog: Boolean by mutableStateOf(false)
        private set
    var cancelling: Boolean by mutableStateOf(false)
        private set
    var progress: ShareStagingProgress? by mutableStateOf(null)
        private set
    var completedPlan: ShareImportPlan? by mutableStateOf(null)
        private set
    /**
     * 当前正在暂存或最近一次提交的分享批次 ID。
     * 在 `submit()` 启动协程**之前**同步写入，确保冷启动 `OnLaunch` 清理不会误删当次分享。
     */
    @Volatile
    var activeBatchId: String? = null
        private set

    private var generation: Long = 0L
    private var activeJob: Job? = null
    private var delayJob: Job? = null
    private var activeCancelled: AtomicBoolean? = null

    /** 提交新的分享请求；若已有旧任务在途，立即取消并递增代际防止旧任务收尾污染新状态。 */
    fun submit(
        context: Context,
        request: RawShareRequest,
        looseCollectionName: String,
        cleanOnLaunch: Boolean = true,
        limitMb: Int? = null,
    ) {
        val appContext = context.applicationContext ?: context
        activeCancelled?.set(true)
        delayJob?.cancel()
        activeJob?.cancel()

        val myGen = ++generation
        val batchId = UUID.randomUUID().toString()
        activeBatchId = batchId
        val cancelled = AtomicBoolean(false)
        activeCancelled = cancelled

        staging = true
        cancelling = false
        showDialog = dialogDelayMillis <= 0L
        progress = ShareStagingProgress(
            sourceAppLabel = request.sourceAppLabel,
            currentFileIndex = 1,
            totalFiles = request.uris.size.coerceAtLeast(1),
            currentFileName = "",
            copiedBytes = 0L,
            totalBytes = 0L,
        )
        completedPlan = null

        if (dialogDelayMillis > 0L) {
            delayJob = scope.launch {
                delay(dialogDelayMillis)
                if (generation == myGen && staging && !cancelled.get()) {
                    showDialog = true
                }
            }
        }

        val customStager = stager
        activeJob = scope.launch {
            try {
                val staged = withContext(ioDispatcher) {
                    val onProg: (ShareStagingProgress) -> Unit = { snap ->
                        scope.launch {
                            if (generation == myGen && !cancelled.get()) {
                                progress = snap
                            }
                        }
                    }
                    if (customStager != null) {
                        customStager(
                            appContext,
                            request,
                            batchId,
                            { cancelled.get() || !coroutineContext.isActive },
                            onProg,
                        )
                    } else {
                        stageSharedRequestToCache(
                            context = appContext,
                            request = request,
                            batchId = batchId,
                            isCancelled = { cancelled.get() || !coroutineContext.isActive },
                            onProgress = onProg,
                            cleanOnLaunch = cleanOnLaunch,
                            limitMb = limitMb,
                            skipRepackStage = PackTaskBus.isRunning(),
                        )
                    }
                }
                if (generation != myGen || cancelled.get() || !isActive) return@launch
                completedPlan = buildShareImportPlan(
                    items = staged,
                    sourceAppLabel = request.sourceAppLabel,
                    batchId = batchId,
                    looseCollectionName = looseCollectionName,
                )
            } finally {
                if (generation == myGen) {
                    delayJob?.cancel()
                    staging = false
                    showDialog = false
                    cancelling = false
                    progress = null
                }
            }
        }
    }

    /** 请求取消当前分享暂存任务，触发删除未完成文件及目录。 */
    fun cancel() {
        if (!staging) return
        cancelling = true
        activeCancelled?.set(true)
        delayJob?.cancel()
        activeJob?.cancel()
    }

    /** 消费已导航完成的计划，避免配置变更重建时重复导航。 */
    fun consumeCompletedPlan(plan: ShareImportPlan) {
        if (completedPlan === plan || completedPlan == plan) {
            completedPlan = null
        }
    }

    /** 释放协程资源并清空状态（幂等）。 */
    fun close() {
        generation += 1L
        activeCancelled?.set(true)
        delayJob?.cancel()
        activeJob?.cancel()
        staging = false
        showDialog = false
        cancelling = false
        progress = null
        completedPlan = null
        activeBatchId = null
    }
}

/**
 * 复用 SAF 单次批量目录快照探测卷的 `outputExists` 与已有 `ComicInfo.xml`。
 *
 * 测试注入双探针时懒构造 session 不会触碰 SAF。
 */
internal fun probeVolumesWithSaf(
    context: Context,
    treeUri: Uri,
    rootDisplayName: String,
    volumes: List<ComicVolume>,
    outputExistsProbe: OutputExistsProbe?,
    existingComicInfoProbe: ExistingComicInfoProbe?,
): List<ComicVolume> {
    val session by lazy {
        SafVolumeProbeSession(
            context = context,
            treeUri = treeUri,
            dirOfVolume = { vol -> outputDirRelOf(vol.outputDir, rootDisplayName) },
        )
    }
    return if (outputExistsProbe == null && existingComicInfoProbe == null) {
        session.probe(volumes)
    } else {
        val exists = outputExistsProbe ?: session
        val info = existingComicInfoProbe ?: session
        applyExistingComicInfo(
            volumes = markOutputExists(volumes, exists),
            probe = info,
        )
    }
}

/**
 * 按需探测并将探测结果与传入的当前内存卷状态做增量对账，
 * 避免原始 [probeVolumesWithSaf] 覆盖用户尚未写盘的编辑字段（如 `series` / `tags`）。
 */
internal fun probeAndReconcileVolumes(
    context: Context,
    treeUri: Uri,
    rootDisplayName: String,
    volumes: List<ComicVolume>,
    outputExistsProbe: OutputExistsProbe?,
    existingComicInfoProbe: ExistingComicInfoProbe?,
): List<ComicVolume> {
    val probed = probeVolumesWithSaf(
        context = context,
        treeUri = treeUri,
        rootDisplayName = rootDisplayName,
        volumes = volumes,
        outputExistsProbe = outputExistsProbe,
        existingComicInfoProbe = existingComicInfoProbe,
    )
    return reconcileLibrary(libraryStateOf(rootDisplayName, volumes), probed).volumes
}

/**
 * 仅探测目标输出 CBZ 是否已存在，供活动中心重试打包前防止静默覆盖。
 */
internal fun markOutputExistsWithSaf(
    context: Context,
    treeUri: Uri,
    rootDisplayName: String,
    volumes: List<ComicVolume>,
    outputExistsProbe: OutputExistsProbe?,
): List<ComicVolume> {
    val session by lazy {
        SafVolumeProbeSession(
            context = context,
            treeUri = treeUri,
            dirOfVolume = { vol -> outputDirRelOf(vol.outputDir, rootDisplayName) },
        )
    }
    val exists = outputExistsProbe ?: session
    return markOutputExists(volumes, exists)
}

/**
 * S8 分享导入的本地暂存 `file://` `.cbz` 探测：直接读取暂存副本自身的 `ComicInfo.xml`，
 * 避免重打包/另存导出时丢掉原包的 `<Tags>`、`<PageCount>` 与第三方未知标签。
 */
internal fun probeSharedArchiveComicInfo(
    volumes: List<ComicVolume>,
    archiveUriById: Map<String, String>,
): List<ComicVolume> {
    if (volumes.isEmpty()) return volumes
    return applyExistingComicInfo(
        volumes = volumes,
        probe = ExistingComicInfoProbe { volume ->
            if (volume.sourceCbzFileName == null) return@ExistingComicInfoProbe null
            val rawUri = archiveUriById[volume.id] ?: return@ExistingComicInfoProbe null
            if (!rawUri.startsWith("file:")) return@ExistingComicInfoProbe null
            runCatching { File(URI(rawUri)) }.getOrNull()?.let(::readComicInfoFromFile)
        },
    )
}

/**
 * 合并 S8 SAF 导出目录探测结果：只更新导出目标侧存在性/页数快照，
 * 严禁覆盖源 CBZ 自身的 `tagsSug`、`tags`、`extraComicInfoElements`、`sourcePageCount`、`comicInfoProbed`。
 */
internal fun mergeExportDirProbe(current: ComicVolume, probed: ComicVolume): ComicVolume =
    current.copy(
        outputExists = probed.outputExists,
        existingOutputNames = probed.existingOutputNames,
        packedPageCount = probed.packedPageCount ?: current.packedPageCount,
    )

/**
 * S8 分享入口副作用：将测试注入的 [incomingShare] 交由会话控制器暂存，并在计划就绪后清理旧 `share:*` 路由直达目标页。
 */
@Composable
internal fun ShareImportLaunchedEffect(
    context: Context,
    incomingShare: RawShareRequest?,
    incomingSharePlan: ShareImportPlan?,
    shareLooseName: String,
    shareExportDisplayName: String?,
    resolvedArchiveIndexProbe: ArchiveIndexProbe,
    activeSession: PixFoldSession,
    archiveProbeLoader: ArchiveProbeLoader,
    backStack: NavBackStack<NavKey>,
    onActiveSharePlanChange: (ShareImportPlan?) -> Unit,
    onShareVolumesChange: (Map<String, ComicVolume>) -> Unit,
    onPendingWorkbenchTabChange: (WorkbenchTab) -> Unit,
    onIncomingShareHandled: () -> Unit,
    onIncomingSharePlanHandled: () -> Unit,
) {
    val currentArchiveIndexProbe by rememberUpdatedState(resolvedArchiveIndexProbe)
    val currentShareLooseName by rememberUpdatedState(shareLooseName)
    val currentShareExportDisplayName by rememberUpdatedState(shareExportDisplayName)

    LaunchedEffect(incomingShare) {
        val req = incomingShare ?: return@LaunchedEffect
        activeSession.shareImportController.submit(
            context = context.applicationContext ?: context,
            request = req,
            looseCollectionName = currentShareLooseName,
        )
        onIncomingShareHandled()
    }

    val controllerCompletedPlan = activeSession.shareImportController.completedPlan
    LaunchedEffect(incomingSharePlan, controllerCompletedPlan) {
        val resolvedPlan: ShareImportPlan = incomingSharePlan
            ?: controllerCompletedPlan
            ?: return@LaunchedEffect
        onActiveSharePlanChange(resolvedPlan)
        val shareCollections = when (resolvedPlan) {
            is ShareImportPlan.DirectArchiveWorkbench -> listOf(resolvedPlan.collection)
            is ShareImportPlan.MultiArchivePicker -> resolvedPlan.collections
            is ShareImportPlan.LooseImagesWorkbench -> listOf(resolvedPlan.collection)
            is ShareImportPlan.UnsupportedPayload -> emptyList()
        }
        val rootLabel = currentShareExportDisplayName.orEmpty()
        val resolvedShareVolumes = if (shareCollections.isEmpty()) {
            emptyMap()
        } else {
            val baseShareVolumes = comicVolumesFrom(
                collections = shareCollections,
                rootDisplayName = rootLabel,
                outputExists = OutputExistsProbe { false },
            )
            val archiveUriById = shareCollections.mapNotNull { col ->
                col.packedCbz?.uri?.let { col.id to it }
            }.toMap()
            val probedShareVolumes = if (archiveUriById.values.any { it.startsWith("file:") }) {
                withContext(Dispatchers.IO) {
                    probeSharedArchiveComicInfo(baseShareVolumes, archiveUriById)
                }
            } else {
                baseShareVolumes
            }
            if (!coroutineContext.isActive) return@LaunchedEffect
            probedShareVolumes.associateBy { it.id }
        }
        onShareVolumesChange(resolvedShareVolumes)
        // 移除旧的分享临时路由，防止连续分享在返回栈堆积失效 share:* 页面。
        backStack.removeAll { entry ->
            entry == ShareImportRoute ||
                (entry is CollectionWorkbenchRoute && entry.collectionId.startsWith("share:"))
        }
        when (resolvedPlan) {
            is ShareImportPlan.DirectArchiveWorkbench -> {
                val col = resolvedPlan.collection
                activeSession.setEndpoint(col.id, DeliveryEndpoint.PackToCbz)
                onPendingWorkbenchTabChange(WorkbenchTab.Pages)
                archiveProbeLoader.probeSingle(col, currentArchiveIndexProbe)
                val route = CollectionWorkbenchRoute(col.id)
                if (backStack.lastOrNull() != route) {
                    backStack.add(route)
                }
            }
            is ShareImportPlan.LooseImagesWorkbench -> {
                val col = resolvedPlan.collection
                activeSession.setEndpoint(col.id, DeliveryEndpoint.PackToCbz)
                onPendingWorkbenchTabChange(WorkbenchTab.Pages)
                val route = CollectionWorkbenchRoute(col.id)
                if (backStack.lastOrNull() != route) {
                    backStack.add(route)
                }
            }
            is ShareImportPlan.MultiArchivePicker -> {
                resolvedPlan.collections.forEach { col ->
                    archiveProbeLoader.probeSingle(col, currentArchiveIndexProbe)
                }
                if (backStack.lastOrNull() != ShareImportRoute) {
                    backStack.add(ShareImportRoute)
                }
            }
            is ShareImportPlan.UnsupportedPayload -> {
                if (backStack.lastOrNull() != ShareImportRoute) {
                    backStack.add(ShareImportRoute)
                }
            }
        }
        if (incomingSharePlan != null) {
            onIncomingSharePlanHandled()
        } else {
            activeSession.shareImportController.consumeCompletedPlan(resolvedPlan)
        }
    }
}
