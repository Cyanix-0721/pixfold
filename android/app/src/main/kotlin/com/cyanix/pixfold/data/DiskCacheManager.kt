package com.cyanix.pixfold.data

import com.cyanix.pixfold.domain.settings.DiskCacheEntry
import com.cyanix.pixfold.domain.settings.DiskCacheEntryKind
import com.cyanix.pixfold.domain.settings.selectDiskCacheEntriesToDelete
import java.io.File

private const val DIR_SHARED_IMPORTS = "shared_imports"
private const val DIR_REPACK_STAGE = "repack_stage"
private const val PREFIX_SHARE = "share:"
private const val PREFIX_REPACK = "repack:"

/**
 * 统计磁盘临时缓存目录（`cacheDir/shared_imports/` 与 `cacheDir/repack_stage/`）的文件数与总字节。
 */
fun measureDiskCache(cacheDir: File): SharedImportsCacheStats {
    val roots = listOf(
        File(cacheDir, DIR_SHARED_IMPORTS),
        File(cacheDir, DIR_REPACK_STAGE),
    )
    var count = 0
    var bytes = 0L
    for (root in roots) {
        if (!root.exists() || !root.isDirectory) continue
        root.walkTopDown()
            .filter { it.isFile }
            .forEach { file ->
                count += 1
                bytes += file.length().coerceAtLeast(0L)
            }
    }
    return SharedImportsCacheStats(fileCount = count, totalBytes = bytes)
}

/**
 * 手动清空磁盘临时缓存（遵守受保护分享批次与在途重打包暂存保护），返回实际释放的文件数与字节数。
 */
fun clearDiskCache(
    cacheDir: File,
    protectedShareBatchIds: Set<String> = emptySet(),
    skipRepackStage: Boolean = false,
): SharedImportsCacheStats {
    val before = measureDiskCache(cacheDir)
    val scanned = scanDiskCacheEntries(cacheDir)
    val protectedIds = protectedShareBatchIds.map { "$PREFIX_SHARE$it" }.toSet()
    val skipIds = if (skipRepackStage) {
        scanned.filter { it.entry.kind == DiskCacheEntryKind.RepackStage }.map { it.entry.id }.toSet()
    } else {
        emptySet()
    }
    val locked = protectedIds + skipIds
    for (item in scanned) {
        if (item.entry.id !in locked) {
            val _ = runCatching { item.file.deleteRecursively() }
        }
    }
    val after = measureDiskCache(cacheDir)
    return SharedImportsCacheStats(
        fileCount = (before.fileCount - after.fileCount).coerceAtLeast(0),
        totalBytes = (before.totalBytes - after.totalBytes).coerceAtLeast(0L),
    )
}

/**
 * 按领域层 [selectDiskCacheEntriesToDelete] 执行一次磁盘缓存策略清理，返回实际释放的文件数与字节数。
 */
fun applyDiskCachePolicy(
    cacheDir: File,
    cleanOnLaunch: Boolean,
    limitMb: Int?,
    isAppLaunch: Boolean = false,
    protectedShareBatchIds: Set<String> = emptySet(),
    skipRepackStage: Boolean = false,
): SharedImportsCacheStats {
    val before = measureDiskCache(cacheDir)
    val scanned = scanDiskCacheEntries(cacheDir)
    if (scanned.isEmpty()) return SharedImportsCacheStats(0, 0L)

    val protectedIds = protectedShareBatchIds.map { "$PREFIX_SHARE$it" }.toSet()
    val skipIds = if (skipRepackStage) {
        scanned.filter { it.entry.kind == DiskCacheEntryKind.RepackStage }.map { it.entry.id }.toSet()
    } else {
        emptySet()
    }
    val toDelete = selectDiskCacheEntriesToDelete(
        entries = scanned.map { it.entry },
        cleanOnLaunch = cleanOnLaunch,
        limitMb = limitMb,
        isAppLaunch = isAppLaunch,
        protectedIds = protectedIds,
        skipIds = skipIds,
    ).toSet()

    if (toDelete.isEmpty()) return SharedImportsCacheStats(0, 0L)
    for (item in scanned) {
        if (item.entry.id in toDelete) {
            val _ = runCatching { item.file.deleteRecursively() }
        }
    }
    val after = measureDiskCache(cacheDir)
    return SharedImportsCacheStats(
        fileCount = (before.fileCount - after.fileCount).coerceAtLeast(0),
        totalBytes = (before.totalBytes - after.totalBytes).coerceAtLeast(0L),
    )
}

private data class ScannedCacheFile(
    val entry: DiskCacheEntry,
    val file: File,
)

private fun scanDiskCacheEntries(cacheDir: File): List<ScannedCacheFile> {
    val result = ArrayList<ScannedCacheFile>()
    collectChildren(
        root = File(cacheDir, DIR_SHARED_IMPORTS),
        idPrefix = PREFIX_SHARE,
        kind = DiskCacheEntryKind.ShareBatch,
        out = result,
    )
    collectChildren(
        root = File(cacheDir, DIR_REPACK_STAGE),
        idPrefix = PREFIX_REPACK,
        kind = DiskCacheEntryKind.RepackStage,
        out = result,
    )
    return result
}

private fun collectChildren(
    root: File,
    idPrefix: String,
    kind: DiskCacheEntryKind,
    out: MutableList<ScannedCacheFile>,
) {
    if (!root.exists() || !root.isDirectory) return
    val children = root.listFiles() ?: return
    for (child in children) {
        var totalSize = 0L
        var latestModified = child.lastModified()
        if (child.isFile) {
            totalSize = child.length().coerceAtLeast(0L)
        } else if (child.isDirectory) {
            child.walkTopDown().forEach { node ->
                if (node.isFile) totalSize += node.length().coerceAtLeast(0L)
                val ts = node.lastModified()
                if (ts > latestModified) latestModified = ts
            }
        }
        out += ScannedCacheFile(
            entry = DiskCacheEntry(
                id = "$idPrefix${child.name}",
                sizeBytes = totalSize,
                lastModifiedMillis = latestModified,
                kind = kind,
            ),
            file = child,
        )
    }
}
