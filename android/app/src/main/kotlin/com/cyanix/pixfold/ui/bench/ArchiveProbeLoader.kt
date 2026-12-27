package com.cyanix.pixfold.ui.bench

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.cyanix.pixfold.domain.model.ImageCollection
import com.cyanix.pixfold.domain.source.ArchiveIndexProbe
import com.cyanix.pixfold.domain.source.ProbedSource
import com.cyanix.pixfold.domain.source.probeCollection
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val SHARE_COLLECTION_ID_PREFIX = "share:"

/**
 * 归档（ZIP / CBZ）中央目录探测的异步加载状态机（S2）。
 *
 * 与 `LibraryVolumeLoader` 同构：零 Android 依赖、注入 [scope] 与 [ioDispatcher] 可纯 JVM 单测，
 * 并通过 [generation] 代次守卫 + 条目令牌防止工作区切换、集合移除或乱序返回污染新状态。
 */
class ArchiveProbeLoader(
    private val scope: CoroutineScope,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    /** 当前工作区已完成探测的结果映射（key = `collection.id`）。 */
    var probedByCollectionId: Map<String, ProbedSource> by mutableStateOf(emptyMap())
        private set

    /** 当前正在探测（或在批量探测队列中等待）的归档集合 id。 */
    var probingIds: Set<String> by mutableStateOf(emptySet())
        private set

    /** 指定集合是否处于探测中。 */
    fun isProbing(collectionId: String): Boolean = collectionId in probingIds

    private data class ProbeToken(
        val generation: Long,
        val archiveKey: String,
        val requestId: Long,
        val batchToken: Long? = null,
    )

    private var initialized: Boolean = false
    private var currentWorkspaceKey: String? = null
    private var generation: Long = 0L
    private var nextRequestId: Long = 0L
    private var nextBatchToken: Long = 0L
    private var activeBatchToken: Long = 0L
    private var currentCollectionIds: Set<String> = emptySet()
    private var knownArchiveKeys: MutableMap<String, String> = HashMap()
    private var freshProbedKeys: MutableMap<String, String> = HashMap()
    private var inFlightTokens: MutableMap<String, ProbeToken> = HashMap()
    private var singleJobs: MutableMap<String, Job> = HashMap()
    private var batchJob: Job? = null

    /**
     * 同步当前工作区标识；工作区真正切换时取消全部在途探测并清空当前工作区探测缓存。
     */
    fun syncWorkspace(workspaceKey: String?) {
        if (initialized && currentWorkspaceKey == workspaceKey) return
        initialized = true
        currentWorkspaceKey = workspaceKey
        cancelAll()
        currentCollectionIds = emptySet()
        knownArchiveKeys.clear()
        if (probedByCollectionId.isNotEmpty()) {
            probedByCollectionId = emptyMap()
        }
    }

    /**
     * 批量异步探测工作区内的归档集合（非归档集合自动忽略）。
     *
     * 会先裁剪掉已离开 [collections] 或来源 URI 已变化的旧记录，并对已新鲜探测或在途的条目跳过重复 I/O。
     */
    fun probeArchives(
        collections: List<ImageCollection>,
        probe: ArchiveIndexProbe,
    ) {
        val nextIds = collections.mapTo(HashSet(collections.size)) { it.id }
        val nextArchiveKeys = LinkedHashMap<String, String>()
        for (collection in collections) {
            if (collection.isArchive) {
                nextArchiveKeys[collection.id] = archiveCacheKeyOf(collection)
            }
        }

        // 清理已移除或 URI 变更的集合状态与单本在途任务；忽略分享临时归档（share:*）。
        val staleIds = HashSet<String>()
        for (id in currentCollectionIds) {
            if (!id.startsWith(SHARE_COLLECTION_ID_PREFIX) && id !in nextIds) staleIds += id
        }
        for ((id, oldKey) in knownArchiveKeys) {
            if (id.startsWith(SHARE_COLLECTION_ID_PREFIX)) continue
            val newKey = nextArchiveKeys[id]
            if (newKey == null || newKey != oldKey) staleIds += id
        }
        if (staleIds.isNotEmpty()) {
            var nextProbed: MutableMap<String, ProbedSource>? = null
            var nextProbing: MutableSet<String>? = null
            for (id in staleIds) {
                singleJobs.remove(id)?.cancel()
                inFlightTokens.remove(id)
                freshProbedKeys.remove(id)
                knownArchiveKeys.remove(id)
                if (id in probedByCollectionId) {
                    val map = nextProbed ?: probedByCollectionId.toMutableMap().also { nextProbed = it }
                    map.remove(id)
                }
                if (id in probingIds) {
                    val set = nextProbing ?: probingIds.toMutableSet().also { nextProbing = it }
                    set.remove(id)
                }
            }
            nextProbed?.let { probedByCollectionId = it }
            nextProbing?.let { probingIds = it }
        }

        val preservedShareIds = currentCollectionIds.filterTo(HashSet()) {
            it.startsWith(SHARE_COLLECTION_ID_PREFIX)
        }
        currentCollectionIds = nextIds + preservedShareIds
        knownArchiveKeys.putAll(nextArchiveKeys)

        // 先取消旧批次并释放其拥有的令牌，再计算 pending，避免把旧批次已取消的在途条目漏掉。
        val previousBatch = batchJob
        batchJob = null
        activeBatchToken++
        previousBatch?.cancel()
        val batchOwnedInFlight = inFlightTokens.entries
            .filter { it.value.batchToken != null }
            .map { it.key }
        for (id in batchOwnedInFlight) {
            inFlightTokens.remove(id)
        }

        val pending = collections.filter { collection ->
            if (!collection.isArchive) return@filter false
            val key = nextArchiveKeys.getValue(collection.id)
            if (freshProbedKeys[collection.id] == key && collection.id in probedByCollectionId) {
                return@filter false
            }
            if (collection.id in inFlightTokens) return@filter false
            true
        }
        val pendingIds = pending.mapTo(HashSet(pending.size)) { it.id }
        val idleStaleProbing = probingIds.filter { id ->
            !id.startsWith(SHARE_COLLECTION_ID_PREFIX) && id !in inFlightTokens && id !in pendingIds
        }
        if (idleStaleProbing.isNotEmpty()) {
            probingIds = probingIds - idleStaleProbing.toSet()
        }
        if (pending.isEmpty()) return

        val requestGeneration = generation
        val thisBatchToken = ++nextBatchToken
        activeBatchToken = thisBatchToken
        val queuedIds = pendingIds
        val batchKeySnapshots = pending.associate { it.id to nextArchiveKeys.getValue(it.id) }
        if (queuedIds.any { it !in probingIds }) {
            probingIds = probingIds + queuedIds
        }

        batchJob = scope.launch {
            val activeBatchTokens = HashMap<String, ProbeToken>(pending.size)
            try {
                for (collection in pending) {
                    if (!isActive || generation != requestGeneration || activeBatchToken != thisBatchToken) break
                    val id = collection.id
                    val archiveKey = batchKeySnapshots.getValue(id)
                    if (id !in currentCollectionIds || knownArchiveKeys[id] != archiveKey) {
                        clearProbingIfIdle(id, requestGeneration)
                        continue
                    }
                    if (freshProbedKeys[id] == archiveKey && id in probedByCollectionId) {
                        clearProbingIfIdle(id, requestGeneration)
                        continue
                    }
                    if (id in inFlightTokens) {
                        continue
                    }
                    val token = ProbeToken(
                        generation = requestGeneration,
                        archiveKey = archiveKey,
                        requestId = ++nextRequestId,
                        batchToken = thisBatchToken,
                    )
                    inFlightTokens[id] = token
                    activeBatchTokens[id] = token
                    if (id !in probingIds) {
                        probingIds = probingIds + id
                    }
                    try {
                        val probed = withContext(ioDispatcher) {
                            probeCollection(collection, probe)
                        }
                        if (!isActive || generation != requestGeneration || activeBatchToken != thisBatchToken) break
                        if (id !in currentCollectionIds ||
                            knownArchiveKeys[id] != archiveKey ||
                            inFlightTokens[id] != token
                        ) {
                            continue
                        }
                        probedByCollectionId = probedByCollectionId + (id to probed)
                        freshProbedKeys[id] = archiveKey
                    } finally {
                        activeBatchTokens.remove(id)
                        finishToken(id, token)
                    }
                }
            } finally {
                // 若批次提前取消，释放本批次尚未开始执行且未被其他任务接管的 id。
                for ((id, token) in activeBatchTokens) {
                    finishToken(id, token)
                }
                if (generation == requestGeneration && activeBatchToken == thisBatchToken) {
                    val toRemove = queuedIds.filter { id ->
                        id in probingIds && id !in inFlightTokens
                    }
                    if (toRemove.isNotEmpty()) {
                        probingIds = probingIds - toRemove.toSet()
                    }
                }
            }
        }
    }

    /**
     * 按需为单个归档集合发起即时补探测（供进入 `CollectionWorkbenchRoute` 时调用，不等待批量队列）。
     *
     * 若已有相同来源 URI 的成功结果或已有在途任务，直接跳过不重复 I/O；
     * 若上次探测失败（`probeFailed == true`），重新进入工作台时允许补探一次。
     */
    fun probeSingle(
        collection: ImageCollection,
        probe: ArchiveIndexProbe,
    ) {
        if (!collection.isArchive) return
        val id = collection.id
        val archiveKey = archiveCacheKeyOf(collection)
        val previousKey = knownArchiveKeys[id]
        if (previousKey != null && previousKey != archiveKey) {
            singleJobs.remove(id)?.cancel()
            inFlightTokens.remove(id)
            freshProbedKeys.remove(id)
            if (id in probedByCollectionId) {
                probedByCollectionId = probedByCollectionId - id
            }
        }

        currentCollectionIds = currentCollectionIds + id
        knownArchiveKeys[id] = archiveKey

        val existing = probedByCollectionId[id]
        if (existing != null && !existing.probeFailed && freshProbedKeys[id] == archiveKey) {
            return
        }
        if (id in inFlightTokens) {
            return
        }

        val requestGeneration = generation
        val token = ProbeToken(
            generation = requestGeneration,
            archiveKey = archiveKey,
            requestId = ++nextRequestId,
        )
        inFlightTokens[id] = token
        probingIds = probingIds + id

        singleJobs[id] = scope.launch {
            try {
                val probed = withContext(ioDispatcher) {
                    probeCollection(collection, probe)
                }
                if (!isActive || generation != requestGeneration) return@launch
                if (id !in currentCollectionIds ||
                    knownArchiveKeys[id] != archiveKey ||
                    inFlightTokens[id] != token
                ) {
                    return@launch
                }
                probedByCollectionId = probedByCollectionId + (id to probed)
                freshProbedKeys[id] = archiveKey
            } finally {
                if (inFlightTokens[id] == token) {
                    singleJobs.remove(id)
                }
                finishToken(id, token)
            }
        }
    }

    /** 取消全部在途探测并推进代数；清空新鲜度标记，使后续调用可重新探测最新磁盘状态。 */
    fun cancelAll() {
        generation++
        activeBatchToken++
        batchJob?.cancel()
        batchJob = null
        val jobs = singleJobs.values.toList()
        singleJobs.clear()
        for (job in jobs) {
            job.cancel()
        }
        inFlightTokens.clear()
        freshProbedKeys.clear()
        if (probingIds.isNotEmpty()) {
            probingIds = emptySet()
        }
    }

    private fun finishToken(id: String, token: ProbeToken) {
        if (generation == token.generation && inFlightTokens[id] == token) {
            inFlightTokens.remove(id)
            if (id in probingIds) {
                probingIds = probingIds - id
            }
        }
    }

    private fun clearProbingIfIdle(id: String, requestGeneration: Long) {
        if (generation == requestGeneration && id !in inFlightTokens && id in probingIds) {
            probingIds = probingIds - id
        }
    }

    private fun archiveCacheKeyOf(collection: ImageCollection): String {
        val kind = if (collection.isPackedCbz) "cbz" else "zip"
        return "$kind:${collection.archiveItem?.uri.orEmpty()}"
    }
}
