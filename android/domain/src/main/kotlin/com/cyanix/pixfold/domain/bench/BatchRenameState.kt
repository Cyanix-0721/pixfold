package com.cyanix.pixfold.domain.bench

import com.cyanix.pixfold.domain.model.ImageCollection
import com.cyanix.pixfold.domain.model.NameProposal
import com.cyanix.pixfold.domain.model.NamingScheme
import com.cyanix.pixfold.domain.model.NamingState
import com.cyanix.pixfold.domain.model.SortRule
import com.cyanix.pixfold.domain.model.defaultRule
import com.cyanix.pixfold.domain.model.effectiveScheme
import com.cyanix.pixfold.domain.naming.buildProposals
import com.cyanix.pixfold.domain.naming.buildRenamePlan
import com.cyanix.pixfold.domain.organize.OrganizeState
import com.cyanix.pixfold.domain.sort.pageOrderOf

/**
 * 批量改名规则台当前作用域。
 */
sealed interface RenameScope {
    data class SingleCollection(val collectionId: String) : RenameScope
    data class MultiCollections(val collectionIds: List<String>) : RenameScope
}

/**
 * 批量改名规则台实时预览表中的单行。
 */
data class BatchRenameRow(
    val collectionId: String,
    val collectionTitle: String,
    val proposal: NameProposal,
)

/**
 * 批量改名规则台实时汇总与可执行门禁。
 */
data class BatchRenameDeskSummary(
    val targetCollections: List<ImageCollection>,
    val rows: List<BatchRenameRow>,
    val totalCount: Int,
    val changedCount: Int,
    val conflictCount: Int,
    val warningOnlyCount: Int,
    val skippedCount: Int,
    val hasActiveRule: Boolean,
    val canPreviewChanges: Boolean,
)

/**
 * 评估批量改名规则台实时预览结果（自动排除归档集合，复用领域纯函数 [pageOrderOf] / [effectiveScheme] / [buildProposals] / [buildRenamePlan]）。
 */
fun evaluateBatchRenameDesk(
    allFolderCollections: List<ImageCollection>,
    scope: RenameScope,
    organizeState: OrganizeState,
    namingState: NamingState,
): BatchRenameDeskSummary {
    val folderOnly = allFolderCollections.filterNot { it.isArchive }
    val targetCollections = when (scope) {
        is RenameScope.SingleCollection -> folderOnly.filter { it.id == scope.collectionId }
        is RenameScope.MultiCollections -> {
            val wanted = scope.collectionIds.toSet()
            if (wanted.isEmpty()) folderOnly else folderOnly.filter { it.id in wanted }
        }
    }

    val rows = ArrayList<BatchRenameRow>()
    var changedCount = 0
    var conflictCount = 0
    var warningOnlyCount = 0
    var skippedCount = 0

    for (collection in targetCollections) {
        val order = organizeState.orders[collection.id]
            ?: pageOrderOf(collection.images, organizeState.effectiveRule(collection.id))
        val effective = effectiveScheme(namingState, collection)
        val proposals = buildProposals(order.order, effective, overrides = namingState.overrides)
        val plan = buildRenamePlan(proposals)

        val title = collection.derived.title.ifEmpty { collection.name }
        for (proposal in proposals) {
            rows += BatchRenameRow(
                collectionId = collection.id,
                collectionTitle = title,
                proposal = proposal,
            )
            if (proposal.finalName != proposal.image.fileName) changedCount++
            if (proposal.hasConflict) {
                conflictCount++
            } else if (proposal.hasWarningOnly) {
                warningOnlyCount++
            }
        }
        skippedCount += plan.count { it.isSkipped }
    }

    val hasActiveRule = namingState.scheme.components.any { it.enabled }
    val totalCount = rows.size
    return BatchRenameDeskSummary(
        targetCollections = targetCollections,
        rows = rows,
        totalCount = totalCount,
        changedCount = changedCount,
        conflictCount = conflictCount,
        warningOnlyCount = warningOnlyCount,
        skippedCount = skippedCount,
        hasActiveRule = hasActiveRule,
        canPreviewChanges = hasActiveRule && totalCount > 0,
    )
}

/**
 * 判断当前命名规则或排序规则是否偏离默认初值（忽略未显式覆盖的 `rootDirName`），用于控制 `[重置规则]` 按钮可用态。
 */
fun isRenameRuleModified(
    namingState: NamingState,
    sortRule: SortRule,
): Boolean {
    if (sortRule != defaultRule()) return true
    if (namingState.hasRootDirNameOverride) return true
    val defaultScheme = NamingScheme(rootDirName = "")
    return sanitizeTemplateScheme(namingState.scheme) != defaultScheme
}
