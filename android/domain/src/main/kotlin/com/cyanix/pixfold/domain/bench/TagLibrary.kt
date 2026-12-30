package com.cyanix.pixfold.domain.bench

import com.cyanix.pixfold.domain.comic.normalizeTags
import com.cyanix.pixfold.domain.comic.parseTagsInput
import java.util.Locale

const val TAG_LIBRARY_MAX_SAVED = 200
const val TAG_LIBRARY_MAX_RECENT = 12
const val TAG_QUICK_PICK_DEFAULT = 8

/**
 * 常用标签库中的单个已存标签（跨工作区共享）。
 */
data class SavedTag(
    val name: String,
    val isFavorite: Boolean = false,
    val lastUsedAtEpochMs: Long = 0L,
    val createdAtEpochMs: Long = 0L,
)

/**
 * 常用标签库状态：已存常用标签 + 未入库的最近临时标签。
 */
data class TagLibraryState(
    val savedTags: List<SavedTag> = emptyList(),
    val recentTags: List<String> = emptyList(),
)

/**
 * 常用标签库持久化端口（跨工作区共享）。
 *
 * 注意：平台持久化接口，不得列入 `compose_stability.conf`。
 */
interface TagLibraryStore {
    fun load(): TagLibraryState
    fun save(state: TagLibraryState)
}

/**
 * 内存标签库存储（供单测与默认回退使用）。
 */
class InMemoryTagLibraryStore(
    initial: TagLibraryState = TagLibraryState(),
) : TagLibraryStore {
    private var state: TagLibraryState = initial

    override fun load(): TagLibraryState = state

    override fun save(state: TagLibraryState) {
        this.state = state
    }
}

private fun tagKey(name: String): String = name.trim().lowercase(Locale.ROOT)

/**
 * 向常用标签库添加标签（支持逗号/换行拆分）。
 *
 * 已存在标签（大小写不敏感）保留原名、收藏态与创建时间，仅刷新 `lastUsedAtEpochMs`；
 * 超出 [TAG_LIBRARY_MAX_SAVED] 时优先淘汰最久未用的非收藏标签；并从 `recentTags` 移除已入库项。
 */
fun addSavedTags(
    state: TagLibraryState,
    rawOrNames: String,
    nowEpochMs: Long = System.currentTimeMillis(),
): TagLibraryState = addSavedTags(state, parseTagsInput(rawOrNames), nowEpochMs)

fun addSavedTags(
    state: TagLibraryState,
    names: List<String>,
    nowEpochMs: Long = System.currentTimeMillis(),
): TagLibraryState {
    val parsed = normalizeTags(names)
    if (parsed.isEmpty()) return state

    val saved = state.savedTags.toMutableList()
    val indexByKey = HashMap<String, Int>(saved.size)
    saved.forEachIndexed { idx, tag -> indexByKey[tagKey(tag.name)] = idx }

    for (name in parsed) {
        val key = tagKey(name)
        val existingIdx = indexByKey[key]
        if (existingIdx != null) {
            saved[existingIdx] = saved[existingIdx].copy(lastUsedAtEpochMs = nowEpochMs)
        } else {
            indexByKey[key] = saved.size
            saved += SavedTag(
                name = name,
                isFavorite = false,
                lastUsedAtEpochMs = nowEpochMs,
                createdAtEpochMs = nowEpochMs,
            )
        }
    }

    while (saved.size > TAG_LIBRARY_MAX_SAVED) {
        val evictIdx = saved.indices
            .minWithOrNull(
                compareBy<Int> { if (saved[it].isFavorite) 1 else 0 }
                    .thenBy { saved[it].lastUsedAtEpochMs }
                    .thenBy { saved[it].createdAtEpochMs },
            ) ?: break
        saved.removeAt(evictIdx)
    }

    val savedKeys = saved.mapTo(HashSet()) { tagKey(it.name) }
    val remainingRecent = state.recentTags.filterNot { tagKey(it) in savedKeys }
    return state.copy(savedTags = saved, recentTags = remainingRecent)
}

/**
 * 从常用标签库移除指定标签（大小写不敏感）。
 *
 * 仅操作库内状态，绝不影响任何已打标签的卷或草稿；同时清理 `recentTags` 中的同名项。
 */
fun removeSavedTag(state: TagLibraryState, tagName: String): TagLibraryState {
    val targetKey = tagKey(tagName)
    if (targetKey.isEmpty()) return state
    return state.copy(
        savedTags = state.savedTags.filterNot { tagKey(it.name) == targetKey },
        recentTags = state.recentTags.filterNot { tagKey(it) == targetKey },
    )
}

/**
 * 切换库内指定标签的收藏态。
 */
fun toggleFavoriteTag(state: TagLibraryState, tagName: String): TagLibraryState {
    val targetKey = tagKey(tagName)
    if (targetKey.isEmpty()) return state
    return state.copy(
        savedTags = state.savedTags.map { tag ->
            if (tagKey(tag.name) == targetKey) tag.copy(isFavorite = !tag.isFavorite) else tag
        },
    )
}

/**
 * 从「最近使用（未入库）」移除指定标签。
 */
fun removeRecentTag(state: TagLibraryState, tagName: String): TagLibraryState {
    val targetKey = tagKey(tagName)
    if (targetKey.isEmpty()) return state
    return state.copy(
        recentTags = state.recentTags.filterNot { tagKey(it) == targetKey },
    )
}

/**
 * 记录一次标签使用：已入库项刷新 `lastUsedAtEpochMs`；未入库临时标签前置插入 `recentTags`（上限 12）。
 */
fun recordTagUsage(
    state: TagLibraryState,
    tags: List<String>,
    nowEpochMs: Long = System.currentTimeMillis(),
): TagLibraryState {
    val used = normalizeTags(tags)
    if (used.isEmpty()) return state

    val usedKeys = used.mapTo(HashSet()) { tagKey(it) }
    val savedKeys = state.savedTags.mapTo(HashSet()) { tagKey(it.name) }
    val updatedSaved = state.savedTags.map { tag ->
        if (tagKey(tag.name) in usedKeys) tag.copy(lastUsedAtEpochMs = nowEpochMs) else tag
    }

    val unstoredUsed = used.filterNot { tagKey(it) in savedKeys }
    val recent = ArrayList<String>(TAG_LIBRARY_MAX_RECENT)
    val seenRecent = HashSet<String>()
    for (name in unstoredUsed.asReversed()) {
        val key = tagKey(name)
        if (seenRecent.add(key)) recent += name
    }
    for (name in state.recentTags) {
        val key = tagKey(name)
        if (key !in savedKeys && seenRecent.add(key)) recent += name
    }
    return state.copy(
        savedTags = updatedSaved,
        recentTags = recent.take(TAG_LIBRARY_MAX_RECENT),
    )
}

/**
 * 返回快捷常用推荐标签：收藏（最近使用倒序）→ 非收藏库内常用（最近使用/创建倒序）→ 未入库最近使用。
 */
fun quickPickTags(
    state: TagLibraryState,
    excludeTags: List<String> = emptyList(),
    maxCount: Int = TAG_QUICK_PICK_DEFAULT,
): List<String> {
    if (maxCount <= 0) return emptyList()
    val excluded = excludeTags.mapTo(HashSet()) { tagKey(it) }
    val ordered = ArrayList<String>(maxCount)
    val seen = HashSet<String>(excluded)

    val sortedSaved = state.savedTags.sortedWith(
        compareByDescending<SavedTag> { it.isFavorite }
            .thenByDescending { it.lastUsedAtEpochMs }
            .thenByDescending { it.createdAtEpochMs },
    )
    for (tag in sortedSaved) {
        if (ordered.size >= maxCount) return ordered
        val key = tagKey(tag.name)
        if (seen.add(key)) ordered += tag.name
    }
    for (recent in state.recentTags) {
        if (ordered.size >= maxCount) return ordered
        val key = tagKey(recent)
        if (seen.add(key)) ordered += recent
    }
    return ordered
}
