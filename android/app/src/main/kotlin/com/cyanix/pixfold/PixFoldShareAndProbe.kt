package com.cyanix.pixfold

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import com.cyanix.pixfold.data.RawShareRequest
import com.cyanix.pixfold.data.saf.SafVolumeProbeSession
import com.cyanix.pixfold.data.saf.outputDirRelOf
import com.cyanix.pixfold.data.stageSharedRequestToCache
import com.cyanix.pixfold.domain.bench.DeliveryEndpoint
import com.cyanix.pixfold.domain.bench.ShareImportPlan
import com.cyanix.pixfold.domain.bench.WorkbenchTab
import com.cyanix.pixfold.domain.bench.buildShareImportPlan
import com.cyanix.pixfold.domain.comic.ExistingComicInfoProbe
import com.cyanix.pixfold.domain.comic.OutputExistsProbe
import com.cyanix.pixfold.domain.comic.applyExistingComicInfo
import com.cyanix.pixfold.domain.comic.comicVolumesFrom
import com.cyanix.pixfold.domain.comic.markOutputExists
import com.cyanix.pixfold.domain.model.ComicVolume
import com.cyanix.pixfold.domain.source.ArchiveIndexProbe
import com.cyanix.pixfold.nav.CollectionWorkbenchRoute
import com.cyanix.pixfold.nav.ShareImportRoute
import com.cyanix.pixfold.ui.bench.ArchiveProbeLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.util.UUID
import kotlin.coroutines.coroutineContext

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
 * S8 分享入口副作用：暂存 URI、构造分享路由计划、清理旧 `share:*` 路由并直达目标页。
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
    LaunchedEffect(incomingShare, incomingSharePlan) {
        val resolvedPlan: ShareImportPlan = when {
            incomingSharePlan != null -> incomingSharePlan
            incomingShare != null -> {
                val batchId = UUID.randomUUID().toString()
                val staged = withContext(Dispatchers.IO) {
                    stageSharedRequestToCache(
                        context = context,
                        request = incomingShare,
                        batchId = batchId,
                        isCancelled = { !coroutineContext.isActive },
                    )
                }
                if (!coroutineContext.isActive) return@LaunchedEffect
                buildShareImportPlan(
                    items = staged,
                    sourceAppLabel = incomingShare.sourceAppLabel,
                    batchId = batchId,
                    looseCollectionName = currentShareLooseName,
                )
            }
            else -> return@LaunchedEffect
        }
        onActiveSharePlanChange(resolvedPlan)
        val shareCollections = when (resolvedPlan) {
            is ShareImportPlan.DirectArchiveWorkbench -> listOf(resolvedPlan.collection)
            is ShareImportPlan.MultiArchivePicker -> resolvedPlan.collections
            is ShareImportPlan.LooseImagesWorkbench -> listOf(resolvedPlan.collection)
            is ShareImportPlan.UnsupportedPayload -> emptyList()
        }
        val rootLabel = currentShareExportDisplayName.orEmpty()
        onShareVolumesChange(
            if (shareCollections.isEmpty()) {
                emptyMap()
            } else {
                comicVolumesFrom(
                    collections = shareCollections,
                    rootDisplayName = rootLabel,
                    outputExists = OutputExistsProbe { false },
                ).associateBy { it.id }
            },
        )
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
            onIncomingShareHandled()
        }
    }
}
