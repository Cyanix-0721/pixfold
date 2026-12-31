package com.cyanix.pixfold.domain.bench

import com.cyanix.pixfold.domain.model.ComicVolume
import com.cyanix.pixfold.domain.model.SourceItem
import com.cyanix.pixfold.domain.sort.PageOrderState
import com.cyanix.pixfold.domain.sort.naturalCompare

/** 页面改书状态角标（S7，规格 §4.4）：仅两种角标 —— 新增 / 替换。 */
enum class PageBadgeKind {
    None,
    Added,
    Replaced,
}

/** 高清图替换匹配方式（S7，规格 §4.4）：仅两种 —— 按页序 / 按文件名尾号。 */
enum class ReplaceMatchMode {
    ByPageOrder,
    ByTrailingNumber,
}

/** 添加页面插入位置（S7，规格 §4.4）。 */
enum class AddPagePlacement {
    AfterSelection,
    AtEnd,
    ByNaturalName,
}

/** 改书草稿中的一页。 */
data class BookPageEntry(
    val item: SourceItem,
    val badge: PageBadgeKind = PageBadgeKind.None,
    val replacedOriginal: SourceItem? = null,
)

/** 替换预览中的一对（`oldItem` → `newItem`；`newItem == null` 表示未匹配，保持原页）。 */
data class ReplacePair(
    val targetIndex: Int,
    val targetPageId: String,
    val oldItem: SourceItem,
    val newItem: SourceItem?,
)

/** 单本改书草稿状态。 */
data class BookEditDraft(
    val basePages: List<SourceItem>,
    val workingPages: List<BookPageEntry>,
    val deletedCount: Int = 0,
) {
    val addedCount: Int get() = workingPages.count { it.badge == PageBadgeKind.Added }
    val replacedCount: Int get() = workingPages.count { it.badge == PageBadgeKind.Replaced }
    val hasChanges: Boolean get() = addedCount > 0 || replacedCount > 0 || deletedCount > 0
    val editedOnlyPages: List<BookPageEntry>
        get() = workingPages.filter { it.badge != PageBadgeKind.None }
}

private val TRAILING_NUMBER_RE = Regex("(\\d+)\\D*$")

/** 初始化改书草稿。 */
fun initialBookEditDraft(pages: List<SourceItem>): BookEditDraft = BookEditDraft(
    basePages = pages,
    workingPages = pages.map { BookPageEntry(item = it) },
    deletedCount = 0,
)

/** 提取文件名主干末尾连续数字（无数字则返回 `null`）。 */
fun trailingNumberOf(baseName: String): Int? =
    TRAILING_NUMBER_RE.find(baseName)?.groupValues?.getOrNull(1)?.toIntOrNull()

/**
 * 为选中目标页生成替换配对：
 * - [ReplaceMatchMode.ByPageOrder]：按顺序一一配对；
 * - [ReplaceMatchMode.ByTrailingNumber]：按文件名主干尾号匹配，无尾号或重复尾号不强行配错。
 */
fun buildReplacePairs(
    targets: List<IndexedValue<SourceItem>>,
    replacements: List<SourceItem>,
    mode: ReplaceMatchMode,
): List<ReplacePair> {
    if (targets.isEmpty()) return emptyList()
    return when (mode) {
        ReplaceMatchMode.ByPageOrder -> targets.mapIndexed { idx, indexed ->
            ReplacePair(
                targetIndex = indexed.index,
                targetPageId = indexed.value.id,
                oldItem = indexed.value,
                newItem = replacements.getOrNull(idx),
            )
        }

        ReplaceMatchMode.ByTrailingNumber -> {
            val byNumber = mutableMapOf<Int, SourceItem>()
            replacements.forEach { rep ->
                val num = trailingNumberOf(rep.baseName) ?: return@forEach
                byNumber.putIfAbsent(num, rep)
            }
            targets.map { indexed ->
                val num = trailingNumberOf(indexed.value.baseName)
                ReplacePair(
                    targetIndex = indexed.index,
                    targetPageId = indexed.value.id,
                    oldItem = indexed.value,
                    newItem = num?.let { byNumber[it] },
                )
            }
        }
    }
}

/** 在替换预览中手动纠正某一目标页的替换候选（传 `null` 表示保留原页）。 */
fun overrideReplacePair(
    pairs: List<ReplacePair>,
    targetPageId: String,
    newItem: SourceItem?,
): List<ReplacePair> = pairs.map { pair ->
    if (pair.targetPageId == targetPageId) pair.copy(newItem = newItem) else pair
}

/** 确保 `item.id` 在 [usedIds] 中唯一；若冲突则追加 `#2`、`#3`……后缀并保留全部原始 URI/文件名属性。 */
private fun ensureUniqueItemId(usedIds: MutableSet<String>, item: SourceItem): SourceItem {
    if (usedIds.add(item.id)) return item
    var suffix = 2
    while (true) {
        val candidate = "${item.id}#$suffix"
        if (usedIds.add(candidate)) {
            return item.copy(id = candidate)
        }
        suffix += 1
    }
}

/** 应用确认后的替换配对；未匹配项保持原样。 */
fun applyReplacePairs(
    draft: BookEditDraft,
    pairs: List<ReplacePair>,
): BookEditDraft {
    val pairById = pairs.associateBy { it.targetPageId }
    val usedIds = draft.workingPages.mapNotNullTo(mutableSetOf()) { entry ->
        if (pairById[entry.item.id]?.newItem != null) null else entry.item.id
    }
    val nextPages = draft.workingPages.map { entry ->
        val pair = pairById[entry.item.id]
        val replacement = pair?.newItem
        if (replacement != null) {
            val uniqueReplacement = ensureUniqueItemId(usedIds, replacement)
            entry.copy(
                item = uniqueReplacement,
                badge = PageBadgeKind.Replaced,
                replacedOriginal = entry.replacedOriginal ?: entry.item,
            )
        } else {
            entry
        }
    }
    return draft.copy(workingPages = nextPages)
}

/** 添加新页面到草稿并标记 [PageBadgeKind.Added]。 */
fun applyAddPages(
    draft: BookEditDraft,
    newItems: List<SourceItem>,
    placement: AddPagePlacement,
    anchorPageId: String? = null,
): BookEditDraft {
    if (newItems.isEmpty()) return draft
    val usedIds = draft.workingPages.mapTo(mutableSetOf()) { it.item.id }
    val addedEntries = newItems.map { raw ->
        BookPageEntry(item = ensureUniqueItemId(usedIds, raw), badge = PageBadgeKind.Added)
    }
    val nextPages = when (placement) {
        AddPagePlacement.AtEnd -> draft.workingPages + addedEntries

        AddPagePlacement.AfterSelection -> {
            val anchorIndex = anchorPageId?.let { id ->
                draft.workingPages.indexOfFirst { it.item.id == id }
            } ?: -1
            if (anchorIndex < 0) {
                draft.workingPages + addedEntries
            } else {
                val head = draft.workingPages.subList(0, anchorIndex + 1)
                val tail = draft.workingPages.subList(anchorIndex + 1, draft.workingPages.size)
                head + addedEntries + tail
            }
        }

        AddPagePlacement.ByNaturalName -> {
            (draft.workingPages + addedEntries).sortedWith { a, b ->
                naturalCompare(a.item.fileName, b.item.fileName)
            }
        }
    }
    return draft.copy(workingPages = nextPages)
}

/** 删除选中页；仅非 [PageBadgeKind.Added] 的原页计入 [BookEditDraft.deletedCount]。 */
fun applyDeletePages(
    draft: BookEditDraft,
    targetPageIds: Set<String>,
): BookEditDraft {
    if (targetPageIds.isEmpty()) return draft
    var newlyDeletedOriginal = 0
    val kept = buildList {
        draft.workingPages.forEach { entry ->
            if (entry.item.id in targetPageIds) {
                if (entry.badge != PageBadgeKind.Added) newlyDeletedOriginal++
            } else {
                add(entry)
            }
        }
    }
    return draft.copy(
        workingPages = kept,
        deletedCount = draft.deletedCount + newlyDeletedOriginal,
    )
}

/** 将改书草稿的页序列与 `pageOrder` 同步回写至目标 [ComicVolume] 供重打包计划使用。 */
fun applyBookEditToVolume(
    volume: ComicVolume,
    draft: BookEditDraft,
): ComicVolume {
    val updatedPages = draft.workingPages.map { it.item }
    return volume.copy(
        pages = updatedPages,
        pageOrder = PageOrderState(
            images = updatedPages,
            rule = volume.pageOrder.rule,
            order = updatedPages,
        ),
        included = true,
        packedPageCount = null,
        sourcePageCount = null,
    )
}
