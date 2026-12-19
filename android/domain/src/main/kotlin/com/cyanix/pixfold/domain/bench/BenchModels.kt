package com.cyanix.pixfold.domain.bench

import com.cyanix.pixfold.domain.model.SourceItem

/**
 * 工作区处理台的顶层分段：先「待整理」，确认后再进入「书架」。
 */
enum class BenchSection {
    Triage,
    Shelf,
}

/**
 * 「待整理」区的两种浏览视图：目录树 / 封面。
 */
enum class TriageViewMode {
    Tree,
    Cover,
}

/**
 * 「待整理」区的候选分组假设方式；切换时仅改识别与显示，绝不改文件系统。
 */
enum class TriageGroupingMode {
    ByDirectory,
    ByFilenamePrefix,
}

/**
 * 候选条目的类型建议（建议 ≠ 事实，用户可人工改判）。
 */
enum class CandidateKind {
    Series,
    LooseImages,
    PackedCbz,
    Pending,
}

/**
 * 候选条目的处理状态。只有 [Confirmed] 的条目会投影进书架。
 */
enum class CandidateDisposition {
    Unconfirmed,
    Confirmed,
    Ignored,
}

/**
 * 书架卡片的来源壳类型。
 */
enum class CollectionSourceKind {
    Folder,
    Cbz,
}

/**
 * 书架卡片的静默状态词（最多展示一个，禁止彩色胶囊堆叠）。
 */
sealed interface ShelfStatusKind {
    data object Ready : ShelfStatusKind
    data class PendingIssues(val count: Int) : ShelfStatusKind
    data object MissingVolumeNumber : ShelfStatusKind
    data object PackedCbz : ShelfStatusKind
}

/**
 * 「待整理」区的一条可改候选假设。
 */
data class TriageCandidate(
    val id: String,
    val displayName: String,
    val parentPath: String,
    val kind: CandidateKind,
    val collectionIds: List<String>,
    val imageCount: Int,
    val volumeCount: Int,
    val isHighConfidence: Boolean,
    val disposition: CandidateDisposition = CandidateDisposition.Unconfirmed,
    val coverItem: SourceItem? = null,
    val isManualOverride: Boolean = false,
)

/**
 * 扁平化后的「待整理」目录树节点，供单 `LazyColumn` 直接渲染。
 */
sealed interface TriageTreeNode {
    data class FolderHeader(
        val path: String,
        val name: String,
        val depth: Int,
        val imageCount: Int,
        val subDirCount: Int,
        val candidateCount: Int,
        val isExpanded: Boolean,
    ) : TriageTreeNode

    data class CandidateRow(
        val candidate: TriageCandidate,
        val depth: Int,
    ) : TriageTreeNode
}

/**
 * 工作区处理台顶部摘要数字。
 */
data class BenchSummary(
    val totalDirCount: Int,
    val totalImageCount: Int,
    val nestedWarningCount: Int,
    val packedCbzCount: Int,
    val topLevelFolderCount: Int,
    val unconfirmedCount: Int,
    val confirmedCollectionCount: Int,
)

/**
 * 书架网格中的单张图集卡投影。
 */
data class ShelfCollectionCard(
    val collectionId: String,
    val title: String,
    val sourceKind: CollectionSourceKind,
    val imageCount: Int,
    val volumeMark: String?,
    val status: ShelfStatusKind,
    val coverItem: SourceItem?,
)

/**
 * 书架上的系列组（或底部统一的散图组）。
 */
data class ShelfSeriesGroup(
    val key: String,
    val name: String,
    val isLooseGroup: Boolean,
    val cards: List<ShelfCollectionCard>,
)

/**
 * 工作区处理台的不可变领域状态。
 */
data class WorkspaceBenchState(
    val workspaceKey: String?,
    val section: BenchSection,
    val viewMode: TriageViewMode,
    val groupingMode: TriageGroupingMode,
    val candidates: List<TriageCandidate>,
    val expandedFolders: Set<String>,
    val recentCollectionId: String? = null,
    val nestedWarningCount: Int = 0,
)
