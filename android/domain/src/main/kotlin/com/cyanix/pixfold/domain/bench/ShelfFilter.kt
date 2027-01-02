package com.cyanix.pixfold.domain.bench

import com.cyanix.pixfold.domain.model.ComicVolume
import com.cyanix.pixfold.domain.model.ImageCollection
import com.cyanix.pixfold.domain.sort.naturalCompare
import java.util.Locale

/**
 * 书架来源与整理状态筛选（单选）。
 */
enum class ShelfSourceStatusFilter {
    All,
    FoldersOnly,
    CbzOnly,
    NeedsConfirmation,
    Untagged,
}

/**
 * 书架「放大镜」折叠检索与多维整理筛选状态（不可变值对象）。
 */
data class ShelfFilterState(
    val query: String = "",
    val statusFilter: ShelfSourceStatusFilter = ShelfSourceStatusFilter.All,
    val selectedGroupKey: String? = null,
    val requiredTags: Set<String> = emptySet(),
) {
    val isActive: Boolean
        get() = query.isNotBlank() ||
            statusFilter != ShelfSourceStatusFilter.All ||
            selectedGroupKey != null ||
            requiredTags.isNotEmpty()
}

private fun filterKey(value: String): String = value.trim().lowercase(Locale.ROOT)

/**
 * 当工作区重新扫描或系列集合变化时对账筛选状态：
 * 若 [ShelfFilterState.selectedGroupKey] 指向的系列组已消失，自动归位为 `null`。
 */
fun reconcileShelfFilter(
    filter: ShelfFilterState,
    unfilteredGroups: List<ShelfSeriesGroup>,
): ShelfFilterState {
    val groupKey = filter.selectedGroupKey ?: return filter
    return if (unfilteredGroups.any { it.key == groupKey }) {
        filter
    } else {
        filter.copy(selectedGroupKey = null)
    }
}

/**
 * 汇总可用于书架筛选胶囊的候选标签列表：
 * 1. 当前书架可见卷出现频次降序（同频按自然序排序）；
 * 2. 常用标签库 `savedTags`（收藏优先、最近使用/创建倒序）；
 * 3. 未入库 `recentTags`。
 * 按 `trim().lowercase(Locale.ROOT)` 去重并保留首个展示名。
 */
fun availableShelfFilterTags(
    unfilteredGroups: List<ShelfSeriesGroup>,
    volumeByCollectionId: Map<String, ComicVolume>,
    tagLibraryState: TagLibraryState,
): List<String> {
    val counts = LinkedHashMap<String, Int>()
    val displayByKey = LinkedHashMap<String, String>()

    for (group in unfilteredGroups) {
        for (card in group.cards) {
            val vol = volumeByCollectionId[card.collectionId] ?: continue
            val seenInVolume = HashSet<String>()
            for (rawTag in vol.tags) {
                val trimmed = rawTag.trim()
                if (trimmed.isEmpty()) continue
                val key = filterKey(trimmed)
                displayByKey.putIfAbsent(key, trimmed)
                if (seenInVolume.add(key)) {
                    counts[key] = (counts[key] ?: 0) + 1
                }
            }
        }
    }

    val orderedKeys = LinkedHashSet<String>()
    val result = ArrayList<String>()

    val sortedShelfKeys = counts.keys.sortedWith(
        compareByDescending<String> { counts[it] ?: 0 }
            .thenComparator { a, b -> naturalCompare(displayByKey[a].orEmpty(), displayByKey[b].orEmpty()) },
    )
    for (key in sortedShelfKeys) {
        if (orderedKeys.add(key)) {
            result += displayByKey.getValue(key)
        }
    }

    val sortedSaved = tagLibraryState.savedTags.sortedWith(
        compareByDescending<SavedTag> { it.isFavorite }
            .thenByDescending { it.lastUsedAtEpochMs }
            .thenByDescending { it.createdAtEpochMs },
    )
    for (saved in sortedSaved) {
        val trimmed = saved.name.trim()
        if (trimmed.isEmpty()) continue
        val key = filterKey(trimmed)
        if (orderedKeys.add(key)) {
            result += trimmed
        }
    }

    for (recent in tagLibraryState.recentTags) {
        val trimmed = recent.trim()
        if (trimmed.isEmpty()) continue
        val key = filterKey(trimmed)
        if (orderedKeys.add(key)) {
            result += trimmed
        }
    }

    return result
}

/**
 * 对书架分组执行多维纯筛选（关键词 + 来源/状态单选 + 系列 + 标签 AND 交集）。
 * 保留原组序与组内卡序，整组无命中时剔除该组。
 */
fun filterShelfGroups(
    unfilteredGroups: List<ShelfSeriesGroup>,
    filter: ShelfFilterState,
    collectionsById: Map<String, ImageCollection>,
    volumeByCollectionId: Map<String, ComicVolume>,
): List<ShelfSeriesGroup> {
    if (!filter.isActive) return unfilteredGroups

    val normalizedQuery = filter.query.trim().lowercase(Locale.ROOT)
    val requiredTagKeys = filter.requiredTags
        .map { filterKey(it) }
        .filter { it.isNotEmpty() }
        .toSet()

    val result = ArrayList<ShelfSeriesGroup>(unfilteredGroups.size)
    for (group in unfilteredGroups) {
        if (filter.selectedGroupKey != null && group.key != filter.selectedGroupKey) {
            continue
        }
        val matchedCards = group.cards.filter { card ->
            val collection = collectionsById[card.collectionId]
            val volume = volumeByCollectionId[card.collectionId]
            matchesStatus(card, volume, filter.statusFilter) &&
                matchesQuery(card, collection, volume, normalizedQuery) &&
                matchesRequiredTags(volume, requiredTagKeys)
        }
        if (matchedCards.isNotEmpty()) {
            result += group.copy(cards = matchedCards)
        }
    }
    return result
}

private fun matchesStatus(
    card: ShelfCollectionCard,
    volume: ComicVolume?,
    statusFilter: ShelfSourceStatusFilter,
): Boolean = when (statusFilter) {
    ShelfSourceStatusFilter.All -> true
    ShelfSourceStatusFilter.FoldersOnly -> card.sourceKind == CollectionSourceKind.Folder
    ShelfSourceStatusFilter.CbzOnly -> card.sourceKind == CollectionSourceKind.Cbz
    // 已打包 CBZ 的 card.status 优先为 PackedCbz，须同时检查 volume.pendingIssues 防止漏网
    ShelfSourceStatusFilter.NeedsConfirmation ->
        card.status is ShelfStatusKind.MissingComicInfo ||
            card.status is ShelfStatusKind.MissingVolumeNumber ||
            card.status is ShelfStatusKind.PendingIssues ||
            (volume != null && volume.pendingIssues.isNotEmpty())
    ShelfSourceStatusFilter.Untagged -> volume == null || volume.tags.isEmpty()
}

private fun matchesQuery(
    card: ShelfCollectionCard,
    collection: ImageCollection?,
    volume: ComicVolume?,
    normalizedQuery: String,
): Boolean {
    if (normalizedQuery.isEmpty()) return true
    val candidates = buildList {
        add(card.title)
        if (collection != null) {
            add(collection.name)
            add(collection.rootDirName)
            add(collection.seriesName)
        }
        if (volume != null) {
            add(volume.dirPath)
            add(volume.title)
            add(volume.series)
            add(volume.writer)
            add(volume.cbzFileName)
            addAll(volume.tags)
        }
    }
    return candidates.any { it.lowercase(Locale.ROOT).contains(normalizedQuery) }
}

private fun matchesRequiredTags(
    volume: ComicVolume?,
    requiredTagKeys: Set<String>,
): Boolean {
    if (requiredTagKeys.isEmpty()) return true
    val volumeTagKeys = volume?.tags
        ?.map { filterKey(it) }
        ?.filter { it.isNotEmpty() }
        ?.toSet()
        ?: emptySet()
    return requiredTagKeys.all { it in volumeTagKeys }
}
