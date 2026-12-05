package com.cyanix.pixfold.ui.organize

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.cyanix.pixfold.R
import com.cyanix.pixfold.domain.model.ImageCollection
import com.cyanix.pixfold.domain.source.groupCollections
import com.cyanix.pixfold.ui.components.ChipRowTags
import com.cyanix.pixfold.ui.components.TwoLevelChipRows
import com.cyanix.pixfold.ui.components.TwoLevelGroup
import com.cyanix.pixfold.ui.components.WaterfallChipSection

/** 1 级芯片(series 或单本)的 testTag 生成器 —— 只用于 series,单本沿用 [collectionTag]。 */
fun groupTag(key: String) = "collection-group-$key"

/** 1 级芯片「全部 N 项」入口的 testTag。 */
const val TAG_COLLECTION_GROUP_ALL = "collection-group-all"

/** 2 级芯片(选中 series 下的各单本)整行的 testTag —— 只在浮层打开时存在。 */
const val TAG_COLLECTION_BOOK_ROW = "collection-book-row"

/** 2 级芯片「全部 N 项」入口的 testTag。 */
const val TAG_COLLECTION_BOOK_ALL = "collection-book-all"

/** 集合瀑布流底部的可下拉/上拉收起小横条 testTag。 */
const val TAG_COLLECTION_WATERFALL_HANDLE = "collection-waterfall-handle"

/** 集合瀑布流展开态拉手居中横条的 testTag。 */
const val TAG_COLLECTION_WATERFALL_PILL = "collection-waterfall-pill"

/** 集合瀑布流收起态时展示「当前选中集合」的单行摘要标签 testTag。 */
const val TAG_COLLECTION_COLLAPSED_LABEL = "collection-collapsed-label"

/**
 * 集合切换芯片行 —— **两级**(用户 2026-10-19 裁决,原话「芯片分2级别,series或单本作为
 * 1级,series作为2级,如果选择series,收缩series芯片组到一行,下面添加显示2级芯片组选择
 * series下的单本」)。
 *
 * 2026-10-19 起**状态逻辑已抽到 `ui/components/TwoLevelChipRows`**(用户随后要求把同一交互
 * 推广到工作流 A 步骤 2 与工作流 B 元数据步骤 ⇒ 三处共用一份;否则下次改交互只会改到一半,
 * 而这类漂移表现为「某页能切、另一页切不动」,最难归因)。本文件只剩「把图片集合映射成
 * 1 级条目 + 注入集合页的 tag 与文案」这层适配,**对外 tag 体系与文案全部不变**,
 * 既有 18 个按 `collectionTag(...)` 点芯片的测试无需改动。
 *
 * ## 为什么是两级
 *
 * 真实素材的层级是「系列 / 单本 / 页」(市面素材常见形态:一个系列目录下若干本)。
 * 「每个**直接含图片的目录** = 一个集合」之后,一个工作区里可能既有独立单本、又有系列,
 * 平铺成一行时系列名与书名混在一起,用户分不清哪些是同一系列的几本。
 *
 * ## 两条既有语义仍然成立
 *
 * 1. **单本 1 级芯片沿用 [collectionTag]**(不是新 tag):既有测试按它点芯片,语义没变。
 * 2. 切集合必须回到顶部 —— 由调用方在 `onSelect` 里处理(`scrollSignal++`),
 *    本组件只管「选中了哪个 id」。
 */
@Composable
fun CollectionChipRows(
    collections: List<ImageCollection>,
    activeId: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    waterfallExpanded: Boolean? = null,
    onWaterfallExpandedChange: ((Boolean) -> Unit)? = null,
) {
    val groups = remember(collections) {
        groupCollections(collections).map { group ->
            TwoLevelGroup(
                key = group.key,
                name = group.name,
                isSeries = group.isSeries,
                members = group.collections,
            )
        }
    }
    if (groups.sumOf { it.members.size } <= 1) return

    val activeCollection = collections.firstOrNull { it.id == activeId } ?: collections.firstOrNull()
    val activeDisplayName = activeCollection?.let { c ->
        if (c.seriesName.isNotEmpty()) "${c.seriesName} / ${c.name}" else c.name
    }.orEmpty()
    val activeChipText = activeCollection?.let { c ->
        stringResource(R.string.a_collection_chip, activeDisplayName, c.images.size)
    }.orEmpty()
    val collapsedSummary = stringResource(R.string.a_chips_collapsed_current, activeChipText)

    WaterfallChipSection(
        stateKey = "collections",
        collapsedSummary = collapsedSummary,
        expanded = waterfallExpanded,
        onExpandedChange = onWaterfallExpandedChange,
        modifier = modifier,
    ) {
        TwoLevelChipRows(
                    groups = groups,
                    activeItemId = activeId,
                    idOf = { it.id },
                    onSelect = onSelect,
                    // 2026-12-05 用户裁决：集合瀑布流不再需要「全部 N 项」/「收起」——
                    // 已有下方拖动条可整块收起。故不收口（Int.MAX_VALUE），顶部空间铺满。
                    topCollapseLines = Int.MAX_VALUE,
                    // 外层 Surface 已垫底 ⇒ 内层不再叠一层底色（用户：叠在拖动条背景上不好看）。
                    topSurface = false,
                    topTags = ChipRowTags(
                        selectorTag = TAG_COLLECTION_ROW,
                        chipTag = ::groupTag,
                        allEntryTag = TAG_COLLECTION_GROUP_ALL,
                    ),
                    childTags = ChipRowTags(
                        selectorTag = TAG_COLLECTION_BOOK_ROW,
                        chipTag = ::collectionTag,
                        allEntryTag = TAG_COLLECTION_BOOK_ALL,
                    ),
                    singleTopChipTag = ::collectionTag,
                    topChipDescription = { group ->
                        if (group.isSeries) {
                            stringResource(R.string.a_series_cd, group.name)
                        } else {
                            stringResource(R.string.a_collection_cd, group.name)
                        }
                    },
                    topChipLabel = { group ->
                        stringResource(
                            R.string.a_collection_chip,
                            group.name,
                            group.members.sumOf { it.images.size },
                        )
                    },
                    topAllEntryText = { n -> pluralsAllEntry(n) },
                    childChipDescription = { collection -> stringResource(R.string.a_collection_cd, collection.name) },
                    childChipLabel = { collection ->
                        stringResource(
                            R.string.a_collection_chip,
                            collection.name,
                            collection.images.size,
                        )
                    },
                    childAllEntryText = { n -> pluralsAllEntry(n) },
                    modifier = Modifier,
                )
    }
}

/**
 * 「全部 N 项」的文案 —— 集合芯片不论量词是系列还是单本,都统一叫「项」。
 *
 * ⚠️ 必须是 `@Composable`:`pluralStringResource` 只能在组合里调。写成普通函数会让
 * `allEntryText: @Composable (Int) -> String` 的 lambda 无法直接引用。
 */
@Composable
private fun pluralsAllEntry(n: Int): String =
    pluralStringResource(R.plurals.collection_all, n, n)
