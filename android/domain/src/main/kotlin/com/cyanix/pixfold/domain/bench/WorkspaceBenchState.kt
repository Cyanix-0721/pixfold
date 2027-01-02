package com.cyanix.pixfold.domain.bench

import com.cyanix.pixfold.domain.comic.parseVolumeNumber
import com.cyanix.pixfold.domain.model.ComicVolume
import com.cyanix.pixfold.domain.model.ImageCollection
import com.cyanix.pixfold.domain.model.SourceItem
import com.cyanix.pixfold.domain.source.ProbedSource
import com.cyanix.pixfold.domain.source.nestedDirWarnings

private const val LOOSE_GROUP_KEY = "loose"
private const val LOOSE_GROUP_DEFAULT_NAME = "散图"

/**
 * 构建工作区处理台的初始状态。
 * 有内容时默认进入 [BenchSection.Triage] 并展开全部顶层目录。
 */
fun buildInitialBenchState(
    workspaceKey: String?,
    collections: List<ImageCollection>,
    groupingMode: TriageGroupingMode = TriageGroupingMode.ByDirectory,
): WorkspaceBenchState {
    if (collections.isEmpty()) {
        return WorkspaceBenchState(
            workspaceKey = workspaceKey,
            section = BenchSection.Triage,
            groupingMode = groupingMode,
            candidates = emptyList(),
            expandedFolders = emptySet(),
            recentCollectionId = null,
            nestedWarningCount = 0,
        )
    }
    val candidates = buildTriageCandidates(collections, groupingMode)
    return WorkspaceBenchState(
        workspaceKey = workspaceKey,
        section = BenchSection.Triage,
        groupingMode = groupingMode,
        candidates = candidates,
        expandedFolders = topLevelFoldersOf(candidates),
        recentCollectionId = null,
        nestedWarningCount = nestedDirWarnings(collections).size,
    )
}

/**
 * 当工作区重新扫描或切换工作区时对账：
 * - [workspaceKey] 不同时重置为初始状态；
 * - 相同时保留已有已确认/已忽略/手工覆盖项、展开态、分段、分组模式与最近打开记录，
 *   剔除已消失的集合，并为新出现的集合生成未确认候选。
 */
fun reconcileBenchState(
    previous: WorkspaceBenchState,
    workspaceKey: String?,
    collections: List<ImageCollection>,
): WorkspaceBenchState {
    if (previous.workspaceKey != workspaceKey) {
        return buildInitialBenchState(workspaceKey, collections)
    }
    val collectionById = collections.associateBy { it.id }
    val validIds = collectionById.keys
    val kept = previous.candidates.mapNotNull { candidate ->
        if (candidate.disposition == CandidateDisposition.Unconfirmed && !candidate.isManualOverride) {
            return@mapNotNull null
        }
        val remainingIds = candidate.collectionIds.filter { it in validIds }
        if (remainingIds.isEmpty()) return@mapNotNull null
        val members = remainingIds.mapNotNull { collectionById[it] }
        candidate.copy(
            collectionIds = remainingIds,
            volumeCount = remainingIds.size,
            imageCount = members.sumOf { it.images.size },
            coverItem = if (members.all { it.isArchive }) {
                null
            } else {
                members.firstOrNull { it.images.isNotEmpty() }?.images?.firstOrNull()
            },
        )
    }
    val usedIds = kept.mapTo(HashSet()) { it.id }
    val coveredCollectionIds = kept.flatMapTo(HashSet()) { it.collectionIds }
    val remainingCollections = collections.filter { it.id !in coveredCollectionIds }
    val rebuilt = buildTriageCandidates(remainingCollections, previous.groupingMode).map { candidate ->
        val uniqueId = ensureUniqueId(candidate.id, usedIds)
        if (uniqueId == candidate.id) candidate else candidate.copy(id = uniqueId)
    }
    return previous.copy(
        candidates = kept + rebuilt,
        recentCollectionId = previous.recentCollectionId?.takeIf { it in validIds },
        nestedWarningCount = nestedDirWarnings(collections).size,
    )
}

fun switchSection(state: WorkspaceBenchState, section: BenchSection): WorkspaceBenchState =
    state.copy(section = section)

/**
 * 切换候选分组模式：仅重分未确认且非手工覆盖的候选，保留已确认/已忽略及手工项。
 */
fun switchGroupingMode(
    state: WorkspaceBenchState,
    collections: List<ImageCollection>,
    groupingMode: TriageGroupingMode,
): WorkspaceBenchState {
    if (state.groupingMode == groupingMode) return state
    val kept = state.candidates.filter {
        it.disposition != CandidateDisposition.Unconfirmed || it.isManualOverride
    }
    val usedIds = kept.mapTo(HashSet()) { it.id }
    val keptCollectionIds = kept.flatMapTo(HashSet()) { it.collectionIds }
    val regroupTargets = collections.filter { it.id !in keptCollectionIds }
    val rebuilt = buildTriageCandidates(regroupTargets, groupingMode).map { candidate ->
        val uniqueId = ensureUniqueId(candidate.id, usedIds)
        if (uniqueId == candidate.id) candidate else candidate.copy(id = uniqueId)
    }
    return state.copy(
        groupingMode = groupingMode,
        candidates = kept + rebuilt,
    )
}

fun toggleFolderExpanded(state: WorkspaceBenchState, folderPath: String): WorkspaceBenchState {
    val next = if (folderPath in state.expandedFolders) {
        state.expandedFolders - folderPath
    } else {
        state.expandedFolders + folderPath
    }
    return state.copy(expandedFolders = next)
}

/**
 * 确认单条候选；若全部非忽略项均已确认，自动切至 [BenchSection.Shelf]。
 */
fun confirmCandidate(state: WorkspaceBenchState, candidateId: String): WorkspaceBenchState {
    if (state.candidates.none { it.id == candidateId }) return state
    val updated = state.candidates.map { candidate ->
        if (candidate.id == candidateId) {
            candidate.copy(disposition = CandidateDisposition.Confirmed)
        } else {
            candidate
        }
    }
    return maybeAutoSwitchToShelf(state.copy(candidates = updated))
}

/**
 * 批量确认所有高置信的未确认候选；若无剩余未确认项则自动切至 [BenchSection.Shelf]。
 */
fun confirmAllHighConfidence(state: WorkspaceBenchState): WorkspaceBenchState {
    val updated = state.candidates.map { candidate ->
        if (candidate.disposition == CandidateDisposition.Unconfirmed && candidate.isHighConfidence) {
            candidate.copy(disposition = CandidateDisposition.Confirmed)
        } else {
            candidate
        }
    }
    return maybeAutoSwitchToShelf(state.copy(candidates = updated))
}

fun ignoreCandidate(state: WorkspaceBenchState, candidateId: String): WorkspaceBenchState {
    if (state.candidates.none { it.id == candidateId }) return state
    return state.copy(
        candidates = state.candidates.map { candidate ->
            if (candidate.id == candidateId) {
                candidate.copy(disposition = CandidateDisposition.Ignored)
            } else {
                candidate
            }
        },
    )
}

fun restoreCandidate(state: WorkspaceBenchState, candidateId: String): WorkspaceBenchState {
    if (state.candidates.none { it.id == candidateId }) return state
    return state.copy(
        candidates = state.candidates.map { candidate ->
            if (candidate.id == candidateId) {
                candidate.copy(disposition = CandidateDisposition.Unconfirmed)
            } else {
                candidate
            }
        },
    )
}

fun changeCandidateKind(
    state: WorkspaceBenchState,
    candidateId: String,
    newKind: CandidateKind,
): WorkspaceBenchState {
    if (state.candidates.none { it.id == candidateId }) return state
    return state.copy(
        candidates = state.candidates.map { candidate ->
            if (candidate.id == candidateId) {
                candidate.copy(
                    kind = newKind,
                    isHighConfidence = newKind != CandidateKind.Pending,
                    isManualOverride = true,
                )
            } else {
                candidate
            }
        },
    )
}

/**
 * 把含 ≥2 个 [TriageCandidate.collectionIds] 的候选拆成每本一个独立未确认候选，
 * 并标记 [TriageCandidate.isManualOverride] = `true`。
 */
fun splitCandidate(
    state: WorkspaceBenchState,
    candidateId: String,
    collections: List<ImageCollection>,
): WorkspaceBenchState {
    val index = state.candidates.indexOfFirst { it.id == candidateId }
    if (index < 0) return state
    val target = state.candidates[index]
    if (target.collectionIds.size < 2) return state

    val collectionById = collections.associateBy { it.id }
    val usedIds = state.candidates.filter { it.id != candidateId }.mapTo(HashSet()) { it.id }
    val splitItems = target.collectionIds.map { colId ->
        val collection = collectionById[colId]
        val kind = when {
            collection == null -> CandidateKind.Pending
            collection.isPackedCbz -> CandidateKind.PackedCbz
            collection.isZipArchive -> CandidateKind.ZipArchive
            collection.images.isEmpty() -> CandidateKind.Pending
            else -> CandidateKind.LooseImages
        }
        val id = ensureUniqueId("manual:split:$colId", usedIds)
        TriageCandidate(
            id = id,
            displayName = collection?.name ?: colId.substringAfterLast('/').ifEmpty { colId },
            parentPath = collection?.seriesKey ?: target.parentPath,
            kind = kind,
            collectionIds = listOf(colId),
            imageCount = collection?.images?.size ?: 0,
            volumeCount = 1,
            isHighConfidence = kind != CandidateKind.Pending,
            disposition = CandidateDisposition.Unconfirmed,
            coverItem = if (collection == null || collection.isArchive) null else collection.images.firstOrNull(),
            isManualOverride = true,
        )
    }

    val nextCandidates = buildList {
        addAll(state.candidates.subList(0, index))
        addAll(splitItems)
        addAll(state.candidates.subList(index + 1, state.candidates.size))
    }
    return state.copy(candidates = nextCandidates)
}

/**
 * 合并 2 个及以上候选为 1 个未确认候选，并标记 [TriageCandidate.isManualOverride] = `true`。
 */
fun mergeCandidates(
    state: WorkspaceBenchState,
    candidateIds: Set<String>,
    displayName: String? = null,
): WorkspaceBenchState {
    val targets = state.candidates.filter { it.id in candidateIds }
    if (targets.size < 2) return state

    val firstIndex = state.candidates.indexOfFirst { it.id in candidateIds }
    val usedIds = state.candidates.filter { it.id !in candidateIds }.mapTo(HashSet()) { it.id }
    val mergedCollectionIds = targets.flatMap { it.collectionIds }.distinct()
    val mergedKind = when {
        targets.all { it.kind == CandidateKind.PackedCbz } -> CandidateKind.PackedCbz
        targets.all { it.kind == CandidateKind.ZipArchive } -> CandidateKind.ZipArchive
        else -> CandidateKind.Series
    }
    val mergedId = ensureUniqueId(
        baseId = "manual:merge:${mergedCollectionIds.sorted().joinToString("|")}",
        usedIds = usedIds,
    )
    val mergedCandidate = TriageCandidate(
        id = mergedId,
        displayName = displayName?.takeIf { it.isNotBlank() } ?: targets.first().displayName,
        parentPath = targets.map { it.parentPath }.distinct().singleOrNull() ?: "",
        kind = mergedKind,
        collectionIds = mergedCollectionIds,
        imageCount = targets.sumOf { it.imageCount },
        volumeCount = mergedCollectionIds.size,
        isHighConfidence = mergedKind != CandidateKind.Pending,
        disposition = CandidateDisposition.Unconfirmed,
        coverItem = if (mergedKind == CandidateKind.PackedCbz || mergedKind == CandidateKind.ZipArchive) {
            null
        } else {
            targets.firstNotNullOfOrNull { it.coverItem }
        },
        isManualOverride = true,
    )

    val nextCandidates = ArrayList<TriageCandidate>(state.candidates.size - targets.size + 1)
    for ((idx, candidate) in state.candidates.withIndex()) {
        if (idx == firstIndex) {
            nextCandidates += mergedCandidate
        } else if (candidate.id !in candidateIds) {
            nextCandidates += candidate
        }
    }
    return state.copy(candidates = nextCandidates)
}

fun markRecentCollection(state: WorkspaceBenchState, collectionId: String?): WorkspaceBenchState =
    state.copy(recentCollectionId = collectionId)

/**
 * 把已确认的候选投影为书架系列组与散图组。
 */
fun buildShelfGroups(
    state: WorkspaceBenchState,
    collections: List<ImageCollection>,
    volumeByCollectionId: Map<String, ComicVolume> = emptyMap(),
    coverOverrideByCollectionId: Map<String, SourceItem?> = emptyMap(),
    probedByCollectionId: Map<String, ProbedSource> = emptyMap(),
): List<ShelfSeriesGroup> {
    val collectionById = collections.associateBy { it.id }
    val collectionOrder = collections.withIndex().associate { (index, collection) -> collection.id to index }
    val seriesGroups = ArrayList<MutableShelfSeriesGroup>()
    val seriesGroupIndexByKey = HashMap<String, Int>()
    val pendingSeriesArchives = ArrayList<Pair<ImageCollection, ShelfCollectionCard>>()
    val looseCards = ArrayList<ShelfCollectionCard>()
    val seenCollectionIds = HashSet<String>()

    for (candidate in state.candidates) {
        if (candidate.disposition != CandidateDisposition.Confirmed) continue
        val memberPairs = candidate.collectionIds.mapNotNull { colId ->
            if (!seenCollectionIds.add(colId)) return@mapNotNull null
            val collection = collectionById[colId] ?: return@mapNotNull null
            val card = toShelfCard(
                collection = collection,
                candidateKind = candidate.kind,
                volume = volumeByCollectionId[colId],
                hasCoverOverride = coverOverrideByCollectionId.containsKey(colId),
                coverOverride = coverOverrideByCollectionId[colId],
                probed = probedByCollectionId[colId],
            )
            collection to card
        }
        if (memberPairs.isEmpty()) continue
        if (candidate.kind == CandidateKind.Series) {
            val groupIndex = seriesGroups.size
            seriesGroups += MutableShelfSeriesGroup(
                key = "series:${candidate.id}",
                name = candidate.displayName,
                cards = memberPairs.map { it.second }.toMutableList(),
            )
            memberPairs.map { it.first.seriesKey }
                .filter { it.isNotEmpty() }
                .distinct()
                .forEach { seriesKey -> seriesGroupIndexByKey.putIfAbsent(seriesKey, groupIndex) }
        } else {
            for ((collection, card) in memberPairs) {
                if (collection.isArchive && collection.seriesKey.isNotEmpty()) {
                    pendingSeriesArchives += collection to card
                } else {
                    looseCards += card
                }
            }
        }
    }

    if (pendingSeriesArchives.isNotEmpty()) {
        val archiveBuckets = LinkedHashMap<String, MutableList<Pair<ImageCollection, ShelfCollectionCard>>>()
        for (pair in pendingSeriesArchives) {
            archiveBuckets.getOrPut(pair.first.seriesKey) { mutableListOf() } += pair
        }
        var addedArchiveToLoose = false
        for ((seriesKey, entries) in archiveBuckets) {
            val existingIndex = seriesGroupIndexByKey[seriesKey]
            if (existingIndex != null) {
                val target = seriesGroups[existingIndex]
                target.cards += entries.map { it.second }
                target.cards.sortBy { collectionOrder[it.collectionId] ?: Int.MAX_VALUE }
            } else if (entries.size >= 2) {
                val firstCollection = entries.first().first
                seriesGroups += MutableShelfSeriesGroup(
                    key = "series:$seriesKey",
                    name = firstCollection.seriesName.ifEmpty { seriesKey.substringAfterLast('/') },
                    cards = entries.map { it.second }
                        .sortedBy { collectionOrder[it.collectionId] ?: Int.MAX_VALUE }
                        .toMutableList(),
                )
            } else {
                looseCards += entries.single().second
                addedArchiveToLoose = true
            }
        }
        if (addedArchiveToLoose) {
            looseCards.sortBy { collectionOrder[it.collectionId] ?: Int.MAX_VALUE }
        }
    }

    val result = ArrayList<ShelfSeriesGroup>(seriesGroups.size + if (looseCards.isNotEmpty()) 1 else 0)
    for (group in seriesGroups) {
        result += ShelfSeriesGroup(
            key = group.key,
            name = group.name,
            isLooseGroup = false,
            cards = group.cards.toList(),
        )
    }
    if (looseCards.isNotEmpty()) {
        result += ShelfSeriesGroup(
            key = LOOSE_GROUP_KEY,
            name = LOOSE_GROUP_DEFAULT_NAME,
            isLooseGroup = true,
            cards = looseCards,
        )
    }
    return result
}

private class MutableShelfSeriesGroup(
    val key: String,
    val name: String,
    val cards: MutableList<ShelfCollectionCard>,
)

private fun toShelfCard(
    collection: ImageCollection,
    candidateKind: CandidateKind,
    volume: ComicVolume?,
    hasCoverOverride: Boolean,
    coverOverride: SourceItem?,
    probed: ProbedSource?,
): ShelfCollectionCard {
    val volumeNumber = volume?.volume ?: parseVolumeNumber(collection.name)
    val coverItem = when {
        hasCoverOverride -> coverOverride
        probed != null -> probed.coverItem
        else -> collection.images.firstOrNull()
    }
    val sourceKind = when {
        collection.isPackedCbz -> CollectionSourceKind.Cbz
        collection.isZipArchive -> CollectionSourceKind.Zip
        else -> CollectionSourceKind.Folder
    }
    val imageCount = when {
        probed?.pageCount != null -> probed.pageCount
        collection.isArchive -> volume?.packedPageCount ?: 0
        else -> collection.images.size
    }
    return ShelfCollectionCard(
        collectionId = collection.id,
        title = collection.name,
        sourceKind = sourceKind,
        imageCount = imageCount,
        volumeMark = volumeNumber?.toString()?.padStart(2, '0'),
        status = shelfStatusOf(collection, candidateKind, volume, probed),
        coverItem = coverItem,
    )
}

private fun shelfStatusOf(
    collection: ImageCollection,
    candidateKind: CandidateKind,
    volume: ComicVolume?,
    probed: ProbedSource?,
): ShelfStatusKind = when {
    collection.isArchive && probed?.isMissingComicInfo == true -> ShelfStatusKind.MissingComicInfo
    collection.isPackedCbz -> ShelfStatusKind.PackedCbz
    volume != null -> {
        val issues = volume.pendingIssues
        when {
            issues.isEmpty() -> ShelfStatusKind.Ready
            volume.volume == null && issues.size == 1 -> ShelfStatusKind.MissingVolumeNumber
            else -> ShelfStatusKind.PendingIssues(issues.size)
        }
    }
    candidateKind == CandidateKind.Series && parseVolumeNumber(collection.name) == null ->
        ShelfStatusKind.MissingVolumeNumber
    else -> ShelfStatusKind.Ready
}

private fun maybeAutoSwitchToShelf(state: WorkspaceBenchState): WorkspaceBenchState {
    val hasConfirmed = state.candidates.any { it.disposition == CandidateDisposition.Confirmed }
    val hasUnconfirmed = state.candidates.any { it.disposition == CandidateDisposition.Unconfirmed }
    return if (hasConfirmed && !hasUnconfirmed) {
        state.copy(section = BenchSection.Shelf)
    } else {
        state
    }
}

private fun topLevelFoldersOf(candidates: List<TriageCandidate>): Set<String> =
    candidates.mapNotNull { it.parentPath.substringBefore('/').takeIf(String::isNotEmpty) }.toSet()

private fun ensureUniqueId(baseId: String, usedIds: MutableSet<String>): String {
    if (usedIds.add(baseId)) return baseId
    var suffix = 2
    while (!usedIds.add("$baseId#$suffix")) {
        suffix++
    }
    return "$baseId#$suffix"
}
