package com.cyanix.pixfold.domain.bench

import com.cyanix.pixfold.domain.model.ImageCollection
import com.cyanix.pixfold.domain.naming.derivedNamesOf
import com.cyanix.pixfold.domain.sort.naturalCompare
import com.cyanix.pixfold.domain.source.ProbedSource
import com.cyanix.pixfold.domain.source.nestedDirWarnings

private val PREFIX_SEPARATOR_RE = Regex("""[_\-\s]""")
private const val MIN_PREFIX_LENGTH = 2
private const val MAX_NORMAL_SERIES_SLASHES = 1

/**
 * 按指定分组模式把集合列表收敛成「待整理」候选假设列表。
 *
 * - 只改识别与显示，绝不修改文件系统，也不猜测作者。
 * - 默认保留入参顺序（集合顺序权威在 `collectionsFrom`）。
 */
fun buildTriageCandidates(
    collections: List<ImageCollection>,
    groupingMode: TriageGroupingMode,
): List<TriageCandidate> {
    if (collections.isEmpty()) return emptyList()
    return when (groupingMode) {
        TriageGroupingMode.ByDirectory -> buildByDirectory(collections)
        TriageGroupingMode.ByFilenamePrefix -> buildByFilenamePrefix(collections)
    }
}

private fun buildByDirectory(collections: List<ImageCollection>): List<TriageCandidate> {
    // 同一非空 seriesKey 的未打包目录合为一条候选；保持首次出现位置。
    val slots = ArrayList<Any>(collections.size)
    val seriesBuckets = LinkedHashMap<String, MutableList<ImageCollection>>()

    for (collection in collections) {
        if (!collection.isArchive && collection.seriesKey.isNotEmpty()) {
            val bucket = seriesBuckets[collection.seriesKey]
            if (bucket == null) {
                val newBucket = mutableListOf(collection)
                seriesBuckets[collection.seriesKey] = newBucket
                slots += collection.seriesKey
            } else {
                bucket += collection
            }
        } else {
            slots += collection
        }
    }

    return slots.map { slot ->
        when (slot) {
            is String -> {
                val members = seriesBuckets.getValue(slot)
                val first = members.first()
                val imageCount = members.sumOf { it.images.size }
                val isOverNested = slot.count { it == '/' } > MAX_NORMAL_SERIES_SLASHES
                val kind = if (imageCount == 0 || isOverNested) {
                    CandidateKind.Pending
                } else {
                    CandidateKind.Series
                }
                TriageCandidate(
                    id = "dir:series:$slot",
                    displayName = first.seriesName.ifEmpty { slot.substringAfterLast('/') },
                    parentPath = slot.substringBeforeLast('/', ""),
                    kind = kind,
                    collectionIds = members.map { it.id },
                    imageCount = imageCount,
                    volumeCount = members.size,
                    isHighConfidence = kind != CandidateKind.Pending,
                    coverItem = members.firstOrNull { it.images.isNotEmpty() }?.images?.firstOrNull(),
                )
            }
            is ImageCollection -> when {
                slot.isPackedCbz -> TriageCandidate(
                    id = "dir:cbz:${slot.id}",
                    displayName = slot.name,
                    parentPath = slot.seriesKey,
                    kind = CandidateKind.PackedCbz,
                    collectionIds = listOf(slot.id),
                    imageCount = 0,
                    volumeCount = 1,
                    isHighConfidence = true,
                    coverItem = null,
                )
                slot.isZipArchive -> TriageCandidate(
                    id = "dir:zip:${slot.id}",
                    displayName = slot.name,
                    parentPath = slot.seriesKey,
                    kind = CandidateKind.ZipArchive,
                    collectionIds = listOf(slot.id),
                    imageCount = 0,
                    volumeCount = 1,
                    isHighConfidence = true,
                    coverItem = null,
                )
                else -> {
                    val imageCount = slot.images.size
                    val kind = if (imageCount == 0) CandidateKind.Pending else CandidateKind.LooseImages
                    TriageCandidate(
                        id = "dir:col:${slot.id}",
                        displayName = slot.name,
                        parentPath = slot.seriesKey,
                        kind = kind,
                        collectionIds = listOf(slot.id),
                        imageCount = imageCount,
                        volumeCount = 1,
                        isHighConfidence = kind != CandidateKind.Pending,
                        coverItem = slot.images.firstOrNull(),
                    )
                }
            }
            else -> error("Unexpected slot type: $slot")
        }
    }
}

private fun buildByFilenamePrefix(collections: List<ImageCollection>): List<TriageCandidate> {
    val slots = ArrayList<Any>(collections.size)
    val prefixBuckets = LinkedHashMap<String, PrefixBucket>()

    for (collection in collections) {
        if (collection.isArchive || collection.images.isEmpty()) {
            slots += collection
            continue
        }
        val prefix = extractPrefixFor(collection)
        if (prefix == null) {
            slots += collection
            continue
        }
        val key = prefix.lowercase()
        val bucket = prefixBuckets[key]
        if (bucket == null) {
            prefixBuckets[key] = PrefixBucket(displayPrefix = prefix, members = mutableListOf(collection))
            slots += key
        } else {
            bucket.members += collection
        }
    }

    return slots.map { slot ->
        when (slot) {
            is String -> {
                val bucket = prefixBuckets.getValue(slot)
                val members = bucket.members
                if (members.size >= 2) {
                    val parentPath = members.map { it.seriesKey }.distinct().singleOrNull() ?: ""
                    TriageCandidate(
                        id = "pfx:series:$slot",
                        displayName = bucket.displayPrefix,
                        parentPath = parentPath,
                        kind = CandidateKind.Series,
                        collectionIds = members.map { it.id },
                        imageCount = members.sumOf { it.images.size },
                        volumeCount = members.size,
                        isHighConfidence = true,
                        coverItem = members.firstOrNull { it.images.isNotEmpty() }?.images?.firstOrNull(),
                    )
                } else {
                    val single = members.single()
                    TriageCandidate(
                        id = "pfx:col:${single.id}",
                        displayName = single.name,
                        parentPath = single.seriesKey,
                        kind = CandidateKind.LooseImages,
                        collectionIds = listOf(single.id),
                        imageCount = single.images.size,
                        volumeCount = 1,
                        isHighConfidence = true,
                        coverItem = single.images.firstOrNull(),
                    )
                }
            }
            is ImageCollection -> when {
                slot.isPackedCbz -> TriageCandidate(
                    id = "pfx:cbz:${slot.id}",
                    displayName = slot.name,
                    parentPath = slot.seriesKey,
                    kind = CandidateKind.PackedCbz,
                    collectionIds = listOf(slot.id),
                    imageCount = 0,
                    volumeCount = 1,
                    isHighConfidence = true,
                    coverItem = null,
                )
                slot.isZipArchive -> TriageCandidate(
                    id = "pfx:zip:${slot.id}",
                    displayName = slot.name,
                    parentPath = slot.seriesKey,
                    kind = CandidateKind.ZipArchive,
                    collectionIds = listOf(slot.id),
                    imageCount = 0,
                    volumeCount = 1,
                    isHighConfidence = true,
                    coverItem = null,
                )
                slot.images.isEmpty() -> TriageCandidate(
                    id = "pfx:pending:${slot.id}",
                    displayName = slot.name,
                    parentPath = slot.seriesKey,
                    kind = CandidateKind.Pending,
                    collectionIds = listOf(slot.id),
                    imageCount = 0,
                    volumeCount = 1,
                    isHighConfidence = false,
                    coverItem = null,
                )
                else -> TriageCandidate(
                    id = "pfx:col:${slot.id}",
                    displayName = slot.name,
                    parentPath = slot.seriesKey,
                    kind = CandidateKind.LooseImages,
                    collectionIds = listOf(slot.id),
                    imageCount = slot.images.size,
                    volumeCount = 1,
                    isHighConfidence = true,
                    coverItem = slot.images.firstOrNull(),
                )
            }
            else -> error("Unexpected slot type: $slot")
        }
    }
}

private class PrefixBucket(
    val displayPrefix: String,
    val members: MutableList<ImageCollection>,
)

/**
 * 优先从清洗后的目录标题提取前缀；标题无分隔符时再退回到集合内图片的共同前缀。
 */
private fun extractPrefixFor(collection: ImageCollection): String? {
    val cleanedTitle = derivedNamesOf(collection.name).title.trim()
    extractPrefixToken(cleanedTitle)?.let { return it }
    // 标题没有分隔符时才尝试共同图片文件名前缀；若标题有分隔符但前缀过短（如 "x_01"），不强行兜底。
    if (PREFIX_SEPARATOR_RE.containsMatchIn(cleanedTitle)) return null
    val imagePrefixes = collection.images.map { extractPrefixToken(it.baseName.trim()) ?: return null }
    val first = imagePrefixes.firstOrNull() ?: return null
    val normalized = first.lowercase()
    return if (imagePrefixes.all { it.lowercase() == normalized }) first else null
}

private fun extractPrefixToken(text: String): String? {
    val match = PREFIX_SEPARATOR_RE.find(text) ?: return null
    val head = text.substring(0, match.range.first).trim()
    return head.takeIf { it.length >= MIN_PREFIX_LENGTH }
}

/**
 * 过滤掉已忽略的候选条目。
 */
fun filterActiveCandidates(candidates: List<TriageCandidate>): List<TriageCandidate> =
    candidates.filter { it.disposition != CandidateDisposition.Ignored }

/**
 * 按 [TriageCandidate.parentPath] 构造缩进目录树（扁平列表），供 `LazyColumn` 渲染。
 */
fun buildTriageTree(
    candidates: List<TriageCandidate>,
    expandedFolders: Set<String>,
    showIgnored: Boolean = false,
    probedByCollectionId: Map<String, ProbedSource> = emptyMap(),
): List<TriageTreeNode> {
    val visible = if (showIgnored) candidates else filterActiveCandidates(candidates)
    if (visible.isEmpty()) return emptyList()

    val root = MutableFolderNode(path = "", name = "")
    for (candidate in visible) {
        val segments = candidate.parentPath.split('/').filter { it.isNotEmpty() }
        var current = root
        var currentPath = ""
        for (segment in segments) {
            currentPath = if (currentPath.isEmpty()) segment else "$currentPath/$segment"
            current = current.children.getOrPut(segment) {
                MutableFolderNode(path = currentPath, name = segment)
            }
        }
        current.directCandidates += candidate
    }

    val output = ArrayList<TriageTreeNode>()
    emitChildren(
        node = root,
        depth = 0,
        expandedFolders = expandedFolders,
        probedByCollectionId = probedByCollectionId,
        output = output,
    )
    return output
}

private fun emitChildren(
    node: MutableFolderNode,
    depth: Int,
    expandedFolders: Set<String>,
    probedByCollectionId: Map<String, ProbedSource>,
    output: MutableList<TriageTreeNode>,
) {
    val sortedChildren = node.children.values.sortedWith { a, b -> naturalCompare(a.name, b.name) }
    for (child in sortedChildren) {
        val isExpanded = child.path in expandedFolders
        output += TriageTreeNode.FolderHeader(
            path = child.path,
            name = child.name,
            depth = depth,
            imageCount = child.totalImageCount(probedByCollectionId),
            subDirCount = child.children.size,
            candidateCount = child.totalCandidateCount(),
            isExpanded = isExpanded,
        )
        if (isExpanded) {
            emitChildren(
                node = child,
                depth = depth + 1,
                expandedFolders = expandedFolders,
                probedByCollectionId = probedByCollectionId,
                output = output,
            )
        }
    }
    for (candidate in node.directCandidates) {
        output += TriageTreeNode.CandidateRow(candidate = candidate, depth = depth)
    }
}

private class MutableFolderNode(
    val path: String,
    val name: String,
) {
    val children = LinkedHashMap<String, MutableFolderNode>()
    val directCandidates = ArrayList<TriageCandidate>()

    fun totalImageCount(probedByCollectionId: Map<String, ProbedSource>): Int =
        directCandidates.sumOf { candidate ->
            if (
                (candidate.kind == CandidateKind.PackedCbz || candidate.kind == CandidateKind.ZipArchive) &&
                candidate.imageCount == 0
            ) {
                candidate.collectionIds.sumOf { probedByCollectionId[it]?.pageCount ?: 0 }
            } else {
                candidate.imageCount
            }
        } + children.values.sumOf { it.totalImageCount(probedByCollectionId) }

    fun totalCandidateCount(): Int =
        directCandidates.size + children.values.sumOf { it.totalCandidateCount() }
}

/**
 * 计算工作区处理台顶部摘要数字，复用 [nestedDirWarnings]。
 */
fun computeBenchSummary(
    collections: List<ImageCollection>,
    state: WorkspaceBenchState,
    probedByCollectionId: Map<String, ProbedSource> = emptyMap(),
): BenchSummary {
    val allDirs = HashSet<String>()
    val topLevelFolders = HashSet<String>()
    for (collection in collections) {
        if (collection.seriesKey.isNotEmpty()) {
            addAncestorPaths(collection.seriesKey, allDirs, topLevelFolders)
        }
        if (!collection.isArchive && collection.id.isNotEmpty()) {
            addAncestorPaths(collection.id, allDirs, topLevelFolders)
        }
    }
    return BenchSummary(
        totalDirCount = allDirs.size,
        totalImageCount = collections.sumOf { probedByCollectionId[it.id]?.pageCount ?: it.images.size },
        nestedWarningCount = nestedDirWarnings(collections).size,
        packedCbzCount = collections.count { it.isPackedCbz },
        topLevelFolderCount = topLevelFolders.size,
        unconfirmedCount = state.candidates.count { it.disposition == CandidateDisposition.Unconfirmed },
        confirmedCollectionCount = state.candidates
            .filter { it.disposition == CandidateDisposition.Confirmed }
            .flatMap { it.collectionIds }
            .toSet()
            .size,
        zipArchiveCount = collections.count { !it.isPackedCbz && it.isZipArchive },
    )
}

private fun addAncestorPaths(
    path: String,
    allDirs: MutableSet<String>,
    topLevelFolders: MutableSet<String>,
) {
    var current = ""
    for (segment in path.split('/')) {
        if (segment.isEmpty()) continue
        if (current.isEmpty()) {
            current = segment
            topLevelFolders += segment
        } else {
            current = "$current/$segment"
        }
        allDirs += current
    }
}
