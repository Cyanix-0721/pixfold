package com.cyanix.pixfold.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.cyanix.pixfold.R
import com.cyanix.pixfold.domain.model.ComicVolume

/**
 * 卷切换芯片行 —— 工作流 B 步骤 2 元数据页 / 步骤 3 打包预览页共用。
 *
 * 2026-10-19 起**本体已抽到 [SingleSelectChipRow]**:集合芯片与卷芯片是同一类交互
 * (从 N 个具名条目选 1 个,带溢出处理),两处各写一遍必然漂移 —— 三次真机缺陷
 * (横向滚动挤出视口 / 滚出视口 / 规模回归吃满视口)都出自同一处逻辑。
 * 本文件现在只剩「把卷映射成通用条目」这层薄适配:**对外签名、tag 体系、文案全部不变**,
 * 调用方(MetadataPage / PackPreviewPage)与既有测试无需改动。
 *
 * @param volumes 全部卷(顺序即展示顺序)。
 * @param activeId 当前卷 id —— 必须留在常驻行内,否则用户看不出自己在看哪一卷。
 * @param onSelect 选中某卷。
 * @param selectorTag 常驻行的 testTag(各页不同,避免跨页冲突)。
 * @param chipTag 常驻行芯片的 testTag 生成器。
 * @param allEntryTag 「全部 N 卷」入口的 testTag。
 * @param chipDescription 芯片的无障碍文案(传卷 id)。
 * @param chipLabel 芯片标签 —— 各页文案不同(步骤 3 还要标出「未勾选」卷)。
 */
@Composable
fun VolumeChipRow(
    volumes: List<ComicVolume>,
    activeId: String,
    onSelect: (String) -> Unit,
    selectorTag: String,
    chipTag: (String) -> String,
    allEntryTag: String,
    chipDescription: @Composable (String) -> String,
    modifier: Modifier = Modifier,
    chipLabel: @Composable (ComicVolume) -> String,
    chipSuffix: @Composable (ComicVolume) -> String = { "" },
    /**
     * 瀑布流展开态（2026-12-06 用户反馈「打包页收起状态没和整理页同步」）。
     * `null` = 本组件自己记住；由上层 `LibrarySteps` 持有时，元数据页与打包页共享同一份。
     */
    waterfallExpanded: Boolean? = null,
    onWaterfallExpandedChange: ((Boolean) -> Unit)? = null,
) {
    // 2026-12-06 用户裁决「打包页顶栏集合也要有拖动条」：卷芯片也包进共享
    // WaterfallChipSection，和集合页一致（不收口 + 可整块收起）。
    val active = volumes.firstOrNull { it.id == activeId } ?: volumes.firstOrNull()
    val summary = if (active != null) {
        stringResource(
            R.string.a_chips_collapsed_current,
            stringResource(R.string.a_collection_chip, chipLabel(active), active.pages.size),
        )
    } else {
        ""
    }
    WaterfallChipSection(
        stateKey = selectorTag,
        collapsedSummary = summary,
        expanded = waterfallExpanded,
        onExpandedChange = onWaterfallExpandedChange,
        modifier = modifier,
    ) {
        SingleSelectChipRow(
            items = volumes,
            activeId = activeId,
            idOf = { it.id },
            onSelect = onSelect,
            selectorTag = selectorTag,
            chipTag = chipTag,
            allEntryTag = allEntryTag,
            // 卷芯片的无障碍文案按 id 生成(调用方传入的是 (String) -> String),
            // 通用底层要的是按条目生成,故在这里把卷映射回 id。
            chipDescription = { volume -> chipDescription(volume.id) },
            allEntryText = { n -> pluralStringResource(R.plurals.volume_all, n, n) },
            // 2026-12-05 用户裁决：三处统一「不再收口 + 每行等宽填满」，卷芯片也开启。
            collapseLines = Int.MAX_VALUE,
            fillRows = true,
            // 外层 WaterfallChipSection 已是唯一底托，不再叠一层。
            surface = false,
            chipLabel = chipLabel,
            chipSuffix = chipSuffix,
        )
    }
}
