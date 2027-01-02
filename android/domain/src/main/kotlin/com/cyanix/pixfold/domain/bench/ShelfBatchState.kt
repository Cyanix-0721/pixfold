package com.cyanix.pixfold.domain.bench

import com.cyanix.pixfold.domain.comic.ComicInfo
import com.cyanix.pixfold.domain.comic.batchApply
import com.cyanix.pixfold.domain.comic.formatTagsXmlValue
import com.cyanix.pixfold.domain.comic.langIso
import com.cyanix.pixfold.domain.comic.mergeAppendedTags
import com.cyanix.pixfold.domain.comic.normalizeTags
import com.cyanix.pixfold.domain.comic.sameTagSet
import com.cyanix.pixfold.domain.model.ComicVolume
import com.cyanix.pixfold.domain.model.ImageCollection
import com.cyanix.pixfold.domain.model.LangChoice
import com.cyanix.pixfold.domain.model.MetaField
import com.cyanix.pixfold.domain.model.MetaValue
import com.cyanix.pixfold.domain.pack.CbzMetaUpdatePlan
import com.cyanix.pixfold.domain.source.ProbedSource

/**
 * 切换书架单张图集卡的选中态。
 */
fun toggleShelfSelection(selected: Set<String>, collectionId: String): Set<String> =
    if (collectionId in selected) selected - collectionId else selected + collectionId

/**
 * 判断某个系列组/散图组是否已全部选中（空组返回 `false`）。
 */
fun isSeriesFullySelected(selected: Set<String>, group: ShelfSeriesGroup): Boolean =
    group.cards.isNotEmpty() && group.cards.all { it.collectionId in selected }

/**
 * 切换整个系列组/散图组的选中态：已全选时取消本组，否则全选本组。
 */
fun toggleSeriesSelection(selected: Set<String>, group: ShelfSeriesGroup): Set<String> {
    if (group.cards.isEmpty()) return selected
    val groupIds = group.cards.mapTo(HashSet()) { it.collectionId }
    return if (isSeriesFullySelected(selected, group)) {
        selected - groupIds
    } else {
        selected + groupIds
    }
}

/**
 * 按当前书架可见卡片对账选中集合，剔除已不存在或已退回待整理的项。
 */
fun reconcileShelfSelection(selected: Set<String>, groups: List<ShelfSeriesGroup>): Set<String> {
    if (selected.isEmpty()) return selected
    val visibleIds = groups.asSequence()
        .flatMap { it.cards.asSequence() }
        .mapTo(HashSet()) { it.collectionId }
    val reconciled = selected.intersect(visibleIds)
    return if (reconciled.size == selected.size) selected else reconciled
}

/**
 * 把包含任意已选 [collectionId] 的已确认候选恢复为待整理状态。
 */
fun restoreSelectedCollectionsToTriage(
    state: WorkspaceBenchState,
    selectedCollectionIds: Set<String>,
): WorkspaceBenchState {
    if (selectedCollectionIds.isEmpty()) return state
    var changed = false
    val updated = state.candidates.map { candidate ->
        if (candidate.disposition == CandidateDisposition.Confirmed &&
            candidate.collectionIds.any { it in selectedCollectionIds }
        ) {
            changed = true
            candidate.copy(disposition = CandidateDisposition.Unconfirmed)
        } else {
            candidate
        }
    }
    return if (changed) state.copy(candidates = updated) else state
}

/**
 * 书架多选后的批量操作可用能力摘要（按书架展示顺序列出卷 ID）。
 */
data class ShelfBatchCapabilities(
    val selectedCount: Int,
    val selectedVolumeIds: List<String>,
    val updatableCbzVolumeIds: List<String>,
) {
    val canBatchEdit: Boolean get() = selectedVolumeIds.isNotEmpty()
    val canBatchPack: Boolean get() = selectedVolumeIds.isNotEmpty()
    val canBatchUpdateMeta: Boolean get() = updatableCbzVolumeIds.isNotEmpty()
}

/**
 * 汇总当前选中集合可执行的批量操作与对应卷顺序。
 */
fun summarizeShelfBatchCapabilities(
    selectedIds: Set<String>,
    shelfGroups: List<ShelfSeriesGroup>,
    collectionsById: Map<String, ImageCollection>,
    volumeByCollectionId: Map<String, ComicVolume>,
): ShelfBatchCapabilities {
    if (selectedIds.isEmpty()) {
        return ShelfBatchCapabilities(
            selectedCount = 0,
            selectedVolumeIds = emptyList(),
            updatableCbzVolumeIds = emptyList(),
        )
    }
    val orderedIds = ArrayList<String>()
    val seen = HashSet<String>()
    for (group in shelfGroups) {
        for (card in group.cards) {
            if (card.collectionId in selectedIds && seen.add(card.collectionId)) {
                orderedIds += card.collectionId
            }
        }
    }
    val selectedVolumeIds = orderedIds.filter { volumeByCollectionId.containsKey(it) }
    val updatableCbzVolumeIds = selectedVolumeIds.filter { id ->
        val col = collectionsById[id]
        val vol = volumeByCollectionId[id] ?: return@filter false
        col?.isPackedCbz == true || vol.outputExists
    }
    return ShelfBatchCapabilities(
        selectedCount = orderedIds.size,
        selectedVolumeIds = selectedVolumeIds,
        updatableCbzVolumeIds = updatableCbzVolumeIds,
    )
}

/** 批量设置中标签的写入模式：默认末尾去重追加，可选整段覆盖（含留空清空）。 */
enum class BatchMetaTagsMode {
    Append,
    Replace,
}

/**
 * 书架批量设置草稿：`null` / 空白文本表示本次不修改该字段；
 * 标签在 [BatchMetaTagsMode.Append] 且空列表时不修改，[BatchMetaTagsMode.Replace] 允许空列表清空。
 */
data class BatchMetaDraft(
    val series: String? = null,
    val writer: String? = null,
    val language: LangChoice? = null,
    val outputDir: String? = null,
    val tags: List<String> = emptyList(),
    val tagsMode: BatchMetaTagsMode = BatchMetaTagsMode.Append,
    val forceOverrideExceptions: Boolean = false,
) {
    val hasActiveTagsOp: Boolean
        get() = tags.isNotEmpty() || tagsMode == BatchMetaTagsMode.Replace

    val hasAnyActiveField: Boolean
        get() = !series.isNullOrBlank() ||
            !writer.isNullOrBlank() ||
            language != null ||
            !outputDir.isNullOrBlank() ||
            hasActiveTagsOp
}

/**
 * 批量设置修订单中的单行字段变更。
 */
data class BatchMetaRowDiff(
    val volumeId: String,
    val field: MetaField,
    val beforeText: String,
    val afterText: String,
    val skippedByException: Boolean,
)

/**
 * 批量设置修订单中的单卷汇总。
 */
data class BatchMetaVolumeRevision(
    val volumeId: String,
    val volumeTitle: String,
    val seriesName: String,
    val rows: List<BatchMetaRowDiff>,
    val skippedExceptionCount: Int,
)

/**
 * 书架批量设置修订单（供预览确认后整批回写）。
 */
data class BatchMetaRevisionSheet(
    val targetVolumeCount: Int,
    val affectedVolumeCount: Int,
    val skippedExceptionVolumeCount: Int,
    val changedRowCount: Int,
    val conflictCount: Int,
    val volumeRevisions: List<BatchMetaVolumeRevision>,
    val updatedVolumes: List<ComicVolume>,
)

/**
 * 基于既有 [batchApply] 计算批量设置修订单。
 *
 * `batchApply` 只作用于 `included == true` 的卷，因此此处先对选中卷临时置 `included = true`，
 * 应用完成后还原各卷原有 `included` 状态，避免书架多选中的未勾选卷被静默跳过。
 */
fun buildBatchMetaRevisionSheet(
    selectedVolumes: List<ComicVolume>,
    draft: BatchMetaDraft,
): BatchMetaRevisionSheet {
    if (selectedVolumes.isEmpty() || !draft.hasAnyActiveField) {
        return BatchMetaRevisionSheet(
            targetVolumeCount = selectedVolumes.size,
            affectedVolumeCount = 0,
            skippedExceptionVolumeCount = 0,
            changedRowCount = 0,
            conflictCount = 0,
            volumeRevisions = emptyList(),
            updatedVolumes = selectedVolumes,
        )
    }

    val activeOps = buildList<Pair<MetaField, MetaValue>> {
        draft.series?.takeIf { it.isNotBlank() }?.let { add(MetaField.Series to MetaValue.Text(it)) }
        draft.writer?.takeIf { it.isNotBlank() }?.let { add(MetaField.Writer to MetaValue.Text(it)) }
        draft.language?.let { add(MetaField.Language to MetaValue.Language(it)) }
        draft.outputDir?.takeIf { it.isNotBlank() }?.let { add(MetaField.OutputDir to MetaValue.Text(it)) }
    }

    val originalIncluded = selectedVolumes.associate { it.id to it.included }
    var working = selectedVolumes.map { it.copy(included = true) }
    val rowDiffsByVolume = HashMap<String, MutableList<BatchMetaRowDiff>>()

    for ((field, value) in activeOps) {
        val beforeById = working.associateBy { it.id }
        val result = batchApply(
            volumes = working,
            field = field,
            value = value,
            force = draft.forceOverrideExceptions,
        )
        working = result.volumes
        for (after in working) {
            val before = beforeById[after.id] ?: continue
            val skipped = !draft.forceOverrideExceptions && field in before.overridden
            val beforeText = formatMetaFieldValue(before, field)
            val afterText = formatMetaFieldValue(after, field)
            if (skipped || beforeText != afterText) {
                rowDiffsByVolume.getOrPut(after.id) { ArrayList() }.add(
                    BatchMetaRowDiff(
                        volumeId = after.id,
                        field = field,
                        beforeText = beforeText,
                        afterText = afterText,
                        skippedByException = skipped,
                    ),
                )
            }
        }
    }

    if (draft.hasActiveTagsOp) {
        working = working.map { vol ->
            if (!vol.included) return@map vol
            val skipped = !draft.forceOverrideExceptions && MetaField.Tags in vol.overridden
            val beforeText = formatTagsXmlValue(vol.tags)
            if (skipped) {
                rowDiffsByVolume.getOrPut(vol.id) { ArrayList() }.add(
                    BatchMetaRowDiff(
                        volumeId = vol.id,
                        field = MetaField.Tags,
                        beforeText = beforeText,
                        afterText = beforeText,
                        skippedByException = true,
                    ),
                )
                return@map vol
            }
            val nextTags = when (draft.tagsMode) {
                BatchMetaTagsMode.Append -> mergeAppendedTags(vol.tags, draft.tags)
                BatchMetaTagsMode.Replace -> normalizeTags(draft.tags)
            }
            val afterText = formatTagsXmlValue(nextTags)
            val updated = vol.copy(tags = nextTags, overridden = vol.overridden - MetaField.Tags)
            if (beforeText != afterText) {
                rowDiffsByVolume.getOrPut(vol.id) { ArrayList() }.add(
                    BatchMetaRowDiff(
                        volumeId = vol.id,
                        field = MetaField.Tags,
                        beforeText = beforeText,
                        afterText = afterText,
                        skippedByException = false,
                    ),
                )
            }
            updated
        }
    }

    val restoredVolumes = working.map { vol ->
        val wasIncluded = originalIncluded[vol.id] ?: vol.included
        if (vol.included == wasIncluded) vol else vol.copy(included = wasIncluded)
    }

    val volumeRevisions = ArrayList<BatchMetaVolumeRevision>()
    var affectedVolumeCount = 0
    var skippedExceptionVolumeCount = 0
    var changedRowCount = 0

    for (vol in restoredVolumes) {
        val rows = rowDiffsByVolume[vol.id].orEmpty()
        if (rows.isEmpty()) continue
        val skippedCount = rows.count { it.skippedByException }
        val effectiveChanges = rows.count { !it.skippedByException && it.beforeText != it.afterText }
        if (effectiveChanges > 0) affectedVolumeCount++
        if (skippedCount > 0) skippedExceptionVolumeCount++
        changedRowCount += effectiveChanges
        volumeRevisions += BatchMetaVolumeRevision(
            volumeId = vol.id,
            volumeTitle = vol.title.ifEmpty { vol.cbzFileName.ifEmpty { vol.id } },
            seriesName = vol.series.ifEmpty { vol.seriesDir },
            rows = rows,
            skippedExceptionCount = skippedCount,
        )
    }

    // 统计输出路径重名冲突：同一规范化路径出现 N 次记 (N - 1) 个冲突。
    val outputPathCounts = restoredVolumes.groupingBy { vol ->
        val dir = vol.outputDir.trimEnd('/')
        if (dir.isEmpty()) vol.cbzFileName else "$dir/${vol.cbzFileName}"
    }.eachCount()
    val conflictCount = outputPathCounts.values.sumOf { (it - 1).coerceAtLeast(0) }

    return BatchMetaRevisionSheet(
        targetVolumeCount = selectedVolumes.size,
        affectedVolumeCount = affectedVolumeCount,
        skippedExceptionVolumeCount = skippedExceptionVolumeCount,
        changedRowCount = changedRowCount,
        conflictCount = conflictCount,
        volumeRevisions = volumeRevisions,
        updatedVolumes = restoredVolumes,
    )
}

/**
 * 多卷 CBZ 更新修订单中的单字段差异（对比建议值与当前值）。
 */
data class BatchCbzFieldChange(
    val field: MetaField,
    val beforeText: String,
    val afterText: String,
)

/**
 * 多卷 CBZ 更新修订单中的单卷条目与待写计划。
 */
data class BatchCbzVolumeDiff(
    val volume: ComicVolume,
    val displayName: String,
    val missingComicInfo: Boolean,
    val fieldChanges: List<BatchCbzFieldChange>,
    val plan: CbzMetaUpdatePlan,
)

/**
 * 多卷 CBZ 元数据更新修订单汇总。
 */
data class BatchCbzUpdateSheet(
    val volumeCount: Int,
    val changedVolumeCount: Int,
    val changedFieldRowCount: Int,
    val entries: List<BatchCbzVolumeDiff>,
)

/**
 * 为多选的已有 CBZ 卷构建元数据更新修订单与 [CbzMetaUpdatePlan]。
 */
fun buildBatchCbzUpdateSheet(
    selectedVolumes: List<ComicVolume>,
    probedById: Map<String, ProbedSource> = emptyMap(),
): BatchCbzUpdateSheet {
    var changedVolumeCount = 0
    var changedFieldRowCount = 0
    val entries = selectedVolumes.map { volume ->
        val changes = buildList {
            compareTextField(MetaField.Title, volume.titleSug.value, volume.title)?.let(this::add)
            compareTextField(MetaField.Series, volume.seriesSug.value, volume.series)?.let(this::add)
            compareTextField(MetaField.Writer, volume.writerSug.value, volume.writer)?.let(this::add)
            val suggestedVol = volume.volumeSug.value?.toString().orEmpty()
            val currentVol = volume.volume?.toString().orEmpty()
            if (suggestedVol != currentVol) {
                add(BatchCbzFieldChange(MetaField.Volume, suggestedVol, currentVol))
            }
            val suggestedLang = volume.langSug.value?.trim().orEmpty()
            val currentLang = langIso(volume.language).orEmpty()
            if (!suggestedLang.equals(currentLang, ignoreCase = true)) {
                add(BatchCbzFieldChange(MetaField.Language, suggestedLang, currentLang))
            }
            val suggestedTags = volume.tagsSug.value.orEmpty()
            if (!sameTagSet(suggestedTags, volume.tags)) {
                add(
                    BatchCbzFieldChange(
                        MetaField.Tags,
                        formatTagsXmlValue(suggestedTags),
                        formatTagsXmlValue(volume.tags),
                    ),
                )
            }
        }
        if (changes.isNotEmpty()) {
            changedVolumeCount++
            changedFieldRowCount += changes.size
        }
        val targetName = volume.existingCbzFileName.ifEmpty { "${volume.id}.cbz" }
        val entryCount = probedById[volume.id]?.entries?.size?.takeIf { it > 0 }
            ?: volume.pageCount.coerceAtLeast(0)
        val plan = CbzMetaUpdatePlan(
            volumeId = volume.id,
            comicInfoXml = ComicInfo.build(volume),
            targetDisplayName = targetName,
            entryCount = entryCount,
        )
        BatchCbzVolumeDiff(
            volume = volume,
            displayName = volume.title.ifEmpty { targetName },
            missingComicInfo = probedById[volume.id]?.isMissingComicInfo == true,
            fieldChanges = changes,
            plan = plan,
        )
    }
    return BatchCbzUpdateSheet(
        volumeCount = entries.size,
        changedVolumeCount = changedVolumeCount,
        changedFieldRowCount = changedFieldRowCount,
        entries = entries,
    )
}

private fun compareTextField(
    field: MetaField,
    before: String?,
    after: String,
): BatchCbzFieldChange? {
    val normalizedBefore = before.orEmpty()
    return if (normalizedBefore != after) {
        BatchCbzFieldChange(field = field, beforeText = normalizedBefore, afterText = after)
    } else {
        null
    }
}

private fun formatMetaFieldValue(volume: ComicVolume, field: MetaField): String = when (field) {
    MetaField.Title -> volume.title
    MetaField.Series -> volume.series
    MetaField.Writer -> volume.writer
    MetaField.Volume -> volume.volume?.toString().orEmpty()
    MetaField.Language -> langIso(volume.language).orEmpty()
    MetaField.Tags -> formatTagsXmlValue(volume.tags)
    MetaField.CbzName -> volume.cbzFileName
    MetaField.OutputDir -> volume.outputDir
}
