package com.cyanix.pixfold.domain.settings

import com.cyanix.pixfold.domain.bench.NamingTemplate
import com.cyanix.pixfold.domain.bench.SavedTag
import com.cyanix.pixfold.domain.bench.TAG_LIBRARY_MAX_RECENT
import com.cyanix.pixfold.domain.bench.TAG_LIBRARY_MAX_SAVED
import com.cyanix.pixfold.domain.bench.TagLibraryState
import com.cyanix.pixfold.domain.bench.sanitizeTemplateScheme
import java.util.Locale

const val CONFIG_BACKUP_SCHEMA_VERSION = 1

/**
 * 配置备份恢复模式。
 */
enum class BackupRestoreMode {
    /** 默认：应用备份设置；模板与标签按名称合并，收藏态取 OR。 */
    MergeKeep,
    /** 完全覆盖：应用备份设置；用备份替换全部自定义模板与常用标签库。 */
    OverwriteAll,
}

/**
 * 恢复默认设置弹窗的可选清理项（默认均不勾选）。
 */
data class ConfigResetOptions(
    val clearCustomTemplates: Boolean = false,
    val clearTagLibrary: Boolean = false,
)

/**
 * 可导出的跨设备配置备份包（纯领域模型，不含设备绑定的 SAF URI 与活动撤销历史）。
 */
data class PixFoldBackupBundle(
    val schemaVersion: Int = CONFIG_BACKUP_SCHEMA_VERSION,
    val exportedAtEpochMs: Long,
    val appVersionName: String = "",
    val settings: PixFoldSettings,
    val userTemplates: List<NamingTemplate>,
    val tagLibrary: TagLibraryState,
)

/**
 * 导入预览弹窗展示的脱敏摘要计数。
 */
data class BackupPreviewSummary(
    val exportedAtEpochMs: Long,
    val appVersionName: String,
    val templateCount: Int,
    val savedTagCount: Int,
    val recentTagCount: Int,
)

/**
 * 备份恢复计算结果，供上层一次性写回三个持久化 Store。
 */
data class BackupRestoreResult(
    val settings: PixFoldSettings,
    val userTemplates: List<NamingTemplate>,
    val tagLibrary: TagLibraryState,
)

private fun keyOf(name: String): String = name.trim().lowercase(Locale.ROOT)

private fun sanitizeUserTemplates(templates: List<NamingTemplate>): List<NamingTemplate> {
    val result = ArrayList<NamingTemplate>(templates.size)
    val seenNames = HashSet<String>()
    val usedIds = HashSet<String>()
    for (tpl in templates) {
        if (tpl.isBuiltIn) continue
        val trimmedName = tpl.name.trim()
        if (trimmedName.isEmpty()) continue
        val nameKey = keyOf(trimmedName)
        if (!seenNames.add(nameKey)) continue
        val cleanId = uniqueTemplateId(tpl.id.trim().ifEmpty { "tpl:$nameKey" }, usedIds)
        result += tpl.copy(
            id = cleanId,
            name = trimmedName,
            scheme = sanitizeTemplateScheme(tpl.scheme),
            isBuiltIn = false,
        )
    }
    return result
}

private fun sanitizeTagLibrary(state: TagLibraryState): TagLibraryState {
    val saved = ArrayList<SavedTag>(state.savedTags.size)
    val indexByKey = HashMap<String, Int>()
    for (tag in state.savedTags) {
        val trimmed = tag.name.trim()
        if (trimmed.isEmpty()) continue
        val key = keyOf(trimmed)
        val existingIdx = indexByKey[key]
        if (existingIdx != null) {
            val prev = saved[existingIdx]
            saved[existingIdx] = prev.copy(
                isFavorite = prev.isFavorite || tag.isFavorite,
                createdAtEpochMs = minPositive(prev.createdAtEpochMs, tag.createdAtEpochMs),
                lastUsedAtEpochMs = maxOf(prev.lastUsedAtEpochMs, tag.lastUsedAtEpochMs),
            )
        } else {
            indexByKey[key] = saved.size
            saved += tag.copy(name = trimmed)
        }
    }
    val cappedSaved = evictSavedTagsToCap(saved)
    val savedKeys = cappedSaved.mapTo(HashSet()) { keyOf(it.name) }
    val recent = ArrayList<String>(TAG_LIBRARY_MAX_RECENT)
    val seenRecent = HashSet<String>()
    for (raw in state.recentTags) {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) continue
        val key = keyOf(trimmed)
        if (key !in savedKeys && seenRecent.add(key)) {
            recent += trimmed
        }
        if (recent.size >= TAG_LIBRARY_MAX_RECENT) break
    }
    return TagLibraryState(savedTags = cappedSaved, recentTags = recent)
}

/**
 * 计算导入前预览弹窗所需的规范化摘要计数。
 */
fun summarizeBackupBundle(bundle: PixFoldBackupBundle): BackupPreviewSummary {
    val cleanTemplates = sanitizeUserTemplates(bundle.userTemplates)
    val cleanTags = sanitizeTagLibrary(bundle.tagLibrary)
    return BackupPreviewSummary(
        exportedAtEpochMs = bundle.exportedAtEpochMs,
        appVersionName = bundle.appVersionName,
        templateCount = cleanTemplates.size,
        savedTagCount = cleanTags.savedTags.size,
        recentTagCount = cleanTags.recentTags.size,
    )
}

/**
 * 将备份包按 [mode] 合并或覆盖到当前内存状态上，并返回规范化后的最终结果。
 */
fun applyBackupRestore(
    currentSettings: PixFoldSettings,
    currentTemplates: List<NamingTemplate>,
    currentTagLibrary: TagLibraryState,
    bundle: PixFoldBackupBundle,
    mode: BackupRestoreMode,
): BackupRestoreResult {
    // 两种模式均应用备份设置（保持字段容错）
    val nextSettings = bundle.settings
    val nextTemplates = when (mode) {
        BackupRestoreMode.OverwriteAll -> sanitizeUserTemplates(bundle.userTemplates)
        BackupRestoreMode.MergeKeep -> mergeUserTemplates(currentTemplates, bundle.userTemplates)
    }
    val nextTags = when (mode) {
        BackupRestoreMode.OverwriteAll -> sanitizeTagLibrary(bundle.tagLibrary)
        BackupRestoreMode.MergeKeep -> mergeTagLibraries(currentTagLibrary, bundle.tagLibrary)
    }
    return BackupRestoreResult(
        settings = nextSettings,
        userTemplates = nextTemplates,
        tagLibrary = nextTags,
    )
}

private fun mergeUserTemplates(
    local: List<NamingTemplate>,
    imported: List<NamingTemplate>,
): List<NamingTemplate> {
    val merged = sanitizeUserTemplates(local).toMutableList()
    val indexByName = HashMap<String, Int>(merged.size)
    val usedIds = HashSet<String>(merged.size)
    merged.forEachIndexed { idx, tpl ->
        indexByName[keyOf(tpl.name)] = idx
        usedIds.add(tpl.id)
    }
    for (raw in imported) {
        if (raw.isBuiltIn) continue
        val trimmedName = raw.name.trim()
        if (trimmedName.isEmpty()) continue
        val nameKey = keyOf(trimmedName)
        val cleanScheme = sanitizeTemplateScheme(raw.scheme)
        val existingIdx = indexByName[nameKey]
        if (existingIdx != null) {
            val prev = merged[existingIdx]
            val useImportedRule = raw.lastUsedAtEpochMs > prev.lastUsedAtEpochMs
            merged[existingIdx] = prev.copy(
                scheme = if (useImportedRule) cleanScheme else prev.scheme,
                isFavorite = prev.isFavorite || raw.isFavorite,
                createdAtEpochMs = minPositive(prev.createdAtEpochMs, raw.createdAtEpochMs),
                lastUsedAtEpochMs = maxOf(prev.lastUsedAtEpochMs, raw.lastUsedAtEpochMs),
                isBuiltIn = false,
            )
        } else {
            val cleanId = uniqueTemplateId(raw.id.trim().ifEmpty { "tpl:$nameKey" }, usedIds)
            indexByName[nameKey] = merged.size
            merged += raw.copy(
                id = cleanId,
                name = trimmedName,
                scheme = cleanScheme,
                isBuiltIn = false,
            )
        }
    }
    return merged
}

private fun mergeTagLibraries(
    local: TagLibraryState,
    imported: TagLibraryState,
): TagLibraryState {
    val saved = sanitizeTagLibrary(local).savedTags.toMutableList()
    val indexByKey = HashMap<String, Int>(saved.size)
    saved.forEachIndexed { idx, tag -> indexByKey[keyOf(tag.name)] = idx }

    for (raw in imported.savedTags) {
        val trimmed = raw.name.trim()
        if (trimmed.isEmpty()) continue
        val key = keyOf(trimmed)
        val existingIdx = indexByKey[key]
        if (existingIdx != null) {
            val prev = saved[existingIdx]
            saved[existingIdx] = prev.copy(
                isFavorite = prev.isFavorite || raw.isFavorite,
                createdAtEpochMs = minPositive(prev.createdAtEpochMs, raw.createdAtEpochMs),
                lastUsedAtEpochMs = maxOf(prev.lastUsedAtEpochMs, raw.lastUsedAtEpochMs),
            )
        } else {
            indexByKey[key] = saved.size
            saved += raw.copy(name = trimmed)
        }
    }

    val cappedSaved = evictSavedTagsToCap(saved)
    val savedKeys = cappedSaved.mapTo(HashSet()) { keyOf(it.name) }
    val recent = ArrayList<String>(TAG_LIBRARY_MAX_RECENT)
    val seenRecent = HashSet<String>()
    // 导入侧最近项优先，再补本地最近项，排除已入库标签
    for (raw in imported.recentTags + local.recentTags) {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) continue
        val key = keyOf(trimmed)
        if (key !in savedKeys && seenRecent.add(key)) {
            recent += trimmed
        }
        if (recent.size >= TAG_LIBRARY_MAX_RECENT) break
    }
    return TagLibraryState(savedTags = cappedSaved, recentTags = recent)
}

private fun evictSavedTagsToCap(items: List<SavedTag>): List<SavedTag> {
    if (items.size <= TAG_LIBRARY_MAX_SAVED) return items
    val list = items.toMutableList()
    while (list.size > TAG_LIBRARY_MAX_SAVED) {
        val evictIdx = list.indices.minWithOrNull(
            compareBy<Int> { if (list[it].isFavorite) 1 else 0 }
                .thenBy { list[it].lastUsedAtEpochMs }
                .thenBy { list[it].createdAtEpochMs },
        ) ?: break
        list.removeAt(evictIdx)
    }
    return list
}

private fun uniqueTemplateId(baseId: String, usedIds: MutableSet<String>): String {
    if (usedIds.add(baseId)) return baseId
    var suffix = 2
    while (!usedIds.add("$baseId#$suffix")) {
        suffix++
    }
    return "$baseId#$suffix"
}

private fun minPositive(a: Long, b: Long): Long = when {
    a > 0L && b > 0L -> minOf(a, b)
    a > 0L -> a
    b > 0L -> b
    else -> 0L
}
