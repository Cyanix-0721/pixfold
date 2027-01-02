package com.cyanix.pixfold.domain.settings

/**
 * 磁盘临时缓存条目类型。
 */
enum class DiskCacheEntryKind {
    ShareBatch,
    RepackStage,
}

/**
 * 单个可管理的磁盘临时缓存条目（如一个分享暂存批次目录或一个残留重打包暂存文件）。
 */
data class DiskCacheEntry(
    val id: String,
    val sizeBytes: Long,
    val lastModifiedMillis: Long,
    val kind: DiskCacheEntryKind,
)

/**
 * 根据「打开时自动清理」开关与大小上限计算应删除的缓存条目 ID 列表。
 *
 * 规则：
 * 1. [protectedIds] 与 [skipIds] 永不删除；
 * 2. [isAppLaunch] 且 [cleanOnLaunch] 为 `true` 时删除全部可删条目；
 * 3. 若 [limitMb] 为正整数，计算剩余**全部**条目总字节（含受保护与跳过项，反映真实占用），
 *    超限后按 [DiskCacheEntry.lastModifiedMillis] 升序（同时间戳按 [DiskCacheEntry.id] 升序）
 *    逐个淘汰可删条目，直至总字节 `<= limitMb * 1 MiB` 或无可删项。
 */
fun selectDiskCacheEntriesToDelete(
    entries: List<DiskCacheEntry>,
    cleanOnLaunch: Boolean,
    limitMb: Int?,
    isAppLaunch: Boolean,
    protectedIds: Set<String> = emptySet(),
    skipIds: Set<String> = emptySet(),
): List<String> {
    if (entries.isEmpty()) return emptyList()
    val locked = protectedIds + skipIds
    val toDelete = LinkedHashSet<String>()

    if (isAppLaunch && cleanOnLaunch) {
        entries.forEach { entry ->
            if (entry.id !in locked) toDelete += entry.id
        }
    }

    if (limitMb != null && limitMb > 0) {
        val limitBytes = limitMb.toLong() * 1024L * 1024L
        val remaining = entries.filter { it.id !in toDelete }
        var totalBytes = remaining.sumOf { it.sizeBytes.coerceAtLeast(0L) }
        if (totalBytes > limitBytes) {
            val candidates = remaining
                .filter { it.id !in locked }
                .sortedWith(compareBy<DiskCacheEntry> { it.lastModifiedMillis }.thenBy { it.id })
            for (candidate in candidates) {
                if (totalBytes <= limitBytes) break
                toDelete += candidate.id
                totalBytes -= candidate.sizeBytes.coerceAtLeast(0L)
            }
        }
    }

    return toDelete.toList()
}
