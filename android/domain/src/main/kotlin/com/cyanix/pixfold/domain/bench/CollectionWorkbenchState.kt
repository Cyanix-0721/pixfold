package com.cyanix.pixfold.domain.bench

import com.cyanix.pixfold.domain.comic.normalizeCbzFileName
import com.cyanix.pixfold.domain.comic.unchangedFromSuggestion
import com.cyanix.pixfold.domain.comic.useSuggestion
import com.cyanix.pixfold.domain.model.ComicVolume
import com.cyanix.pixfold.domain.model.ImageCollection
import com.cyanix.pixfold.domain.model.MetaField
import com.cyanix.pixfold.domain.model.NamingState
import com.cyanix.pixfold.domain.naming.OpStatus
import com.cyanix.pixfold.domain.plan.buildLibraryRenamePlan
import com.cyanix.pixfold.domain.sort.PageOrderState
import com.cyanix.pixfold.domain.source.ProbedSource

/**
 * 图集工作台三段页签。
 */
enum class WorkbenchTab {
    Pages,
    Info,
    Delivery,
}

/**
 * 图集的两种交付终点：整理到文件夹（原地改名）或打包成 CBZ。
 */
enum class DeliveryEndpoint {
    OrganizeToFolder,
    PackToCbz,
}

/**
 * 信息页元数据分组：身份、编号与语言、输出配置。
 */
enum class MetadataFieldGroup {
    Identity,
    Numbering,
    Output,
}

/** 身份元数据字段（写入 ComicInfo.xml）。 */
val IDENTITY_META_FIELDS: List<MetaField> = listOf(
    MetaField.Title,
    MetaField.Series,
    MetaField.Writer,
)

/** 编号与语言元数据字段（写入 ComicInfo.xml）。 */
val NUMBERING_META_FIELDS: List<MetaField> = listOf(
    MetaField.Volume,
    MetaField.Language,
)

/** 标签元数据字段（写入 ComicInfo.xml，独立成卡渲染）。 */
val TAGS_META_FIELDS: List<MetaField> = listOf(
    MetaField.Tags,
)

/** 输出路径与文件名元数据字段（不写入 ComicInfo.xml）。 */
val OUTPUT_META_FIELDS: List<MetaField> = listOf(
    MetaField.CbzName,
    MetaField.OutputDir,
)

/** 写入 ComicInfo.xml 的全部元数据字段。 */
val COMIC_INFO_META_FIELDS: List<MetaField> =
    IDENTITY_META_FIELDS + NUMBERING_META_FIELDS + TAGS_META_FIELDS

/**
 * 根据集合来源与系列归属给出默认交付终点（建议 ≠ 事实，用户可随时切换）。
 */
fun defaultDeliveryEndpointFor(collection: ImageCollection): DeliveryEndpoint =
    if (collection.isPackedCbz || collection.isZipArchive || collection.seriesKey.isNotEmpty()) {
        DeliveryEndpoint.PackToCbz
    } else {
        DeliveryEndpoint.OrganizeToFolder
    }

/**
 * 遍历全部 [MetaField] 恢复建议值，并清空逐项例外标记 `overridden`。
 */
fun acceptAllSuggestions(volume: ComicVolume): ComicVolume =
    MetaField.entries
        .fold(volume) { acc, field -> useSuggestion(acc, field) }
        .copy(overridden = emptySet())

/**
 * 是否存在任一字段当前值偏离建议值。
 */
fun hasAnyDeviatedSuggestion(volume: ComicVolume): Boolean =
    MetaField.entries.any { !unchangedFromSuggestion(volume, it) }

/**
 * 是否存在任一目录结构推导建议值（标题 / 系列 / 作者）。
 */
fun hasAnyDirSuggestion(volume: ComicVolume): Boolean =
    volume.dirTitleSug.hasValue || volume.dirSeriesSug.hasValue || volume.dirWriterSug.hasValue

/**
 * 统计写入 ComicInfo.xml 的字段中偏离建议值的数量。
 */
fun changedComicInfoFieldCount(volume: ComicVolume): Int =
    COMIC_INFO_META_FIELDS.count { !unchangedFromSuggestion(volume, it) }

/**
 * 判断集合是否允许走“整理到文件夹”交付终点（归档源不支持原地改名）。
 */
fun canDeliverToFolder(collection: ImageCollection): Boolean = !collection.isArchive

/**
 * “整理到文件夹”交付摘要。
 */
data class FolderDeliverySummary(
    val targetWorkspaceName: String,
    val totalCount: Int,
    val renameCount: Int,
    val conflictOrSkipCount: Int,
    val unchangedCount: Int,
    val isArchiveUnsupported: Boolean,
)

/**
 * 汇总单集合“整理到文件夹”的改名计划统计，保证
 * `renameCount + unchangedCount + conflictOrSkipCount == totalCount`。
 */
fun summarizeFolderDelivery(
    collection: ImageCollection,
    order: PageOrderState,
    namingState: NamingState,
    rootPath: String,
): FolderDeliverySummary {
    if (collection.isArchive) {
        return FolderDeliverySummary(
            targetWorkspaceName = rootPath,
            totalCount = 0,
            renameCount = 0,
            conflictOrSkipCount = 0,
            unchangedCount = 0,
            isArchiveUnsupported = true,
        )
    }
    val plan = buildLibraryRenamePlan(
        collections = listOf(collection),
        orders = mapOf(collection.id to order),
        namingState = namingState,
    )
    var renameCount = 0
    var conflictOrSkipCount = 0
    var unchangedCount = 0
    for (op in plan.ops) {
        when (op.status) {
            OpStatus.Skipped -> conflictOrSkipCount++
            OpStatus.Unchanged -> unchangedCount++
            OpStatus.Ok -> renameCount++
        }
    }
    return FolderDeliverySummary(
        targetWorkspaceName = rootPath,
        totalCount = plan.ops.size,
        renameCount = renameCount,
        conflictOrSkipCount = conflictOrSkipCount,
        unchangedCount = unchangedCount,
        isArchiveUnsupported = false,
    )
}

/**
 * “打包成 CBZ”交付摘要。
 */
data class CbzDeliverySummary(
    val outputPath: String,
    val pageCount: Int,
    val changedMetaFieldCount: Int,
    val pendingIssueCount: Int,
    val hasOutputConflict: Boolean,
    val isArchiveSource: Boolean,
)

/**
 * 汇总单集合“打包成 CBZ”的输出路径、页数、元数据变更与风险标记。
 */
fun summarizeCbzDelivery(
    collection: ImageCollection,
    volume: ComicVolume,
    probedSource: ProbedSource? = null,
    hasBookEdits: Boolean = false,
): CbzDeliverySummary {
    val dir = volume.outputDir.trimEnd('/')
    val cbzName = normalizeCbzFileName(volume.cbzFileName)
    val outputPath = if (dir.isEmpty()) cbzName else "$dir/$cbzName"
    val effectivePageCount = if (hasBookEdits) {
        volume.pageOrder.order.size
    } else {
        probedSource?.pageCount ?: volume.pageCount
    }
    return CbzDeliverySummary(
        outputPath = outputPath,
        pageCount = effectivePageCount,
        changedMetaFieldCount = changedComicInfoFieldCount(volume),
        pendingIssueCount = volume.pendingIssues.size,
        hasOutputConflict = volume.outputExists,
        isArchiveSource = collection.isArchive,
    )
}
