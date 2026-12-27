package com.cyanix.pixfold.data.saf

import androidx.core.net.toUri
import com.cyanix.pixfold.domain.source.ArchiveEntryInfo
import com.cyanix.pixfold.domain.source.ArchiveIndexProbe
import com.cyanix.pixfold.domain.source.ArchiveIndexResult

/**
 * [ArchiveIndexProbe] 的 SAF 实现：委派 [SafArchiveReader.indexOf] 并映射为纯领域索引模型。
 *
 * 保持阻塞语义（由调用方切到 IO 调度器执行），不把 `android.net.Uri` 或 ZIP 细节泄露到 `domain/`。
 */
class SafArchiveIndexProbe(
    private val reader: SafArchiveReader,
) : ArchiveIndexProbe {

    override fun indexOf(archiveUri: String): ArchiveIndexResult? {
        if (archiveUri.isBlank()) return null
        val index = reader.indexOf(archiveUri.toUri()) ?: return null
        return index.toArchiveIndexResult()
    }
}

internal fun ZipArchiveIndex.toArchiveIndexResult(): ArchiveIndexResult =
    ArchiveIndexResult(
        entries = entries.map { entry ->
            ArchiveEntryInfo(
                entryPath = entry.name,
                uncompressedSizeBytes = entry.uncompressedSize.coerceAtLeast(0L),
                isDirectory = entry.isDirectory,
                modifiedEpochMillis = 0L,
            )
        },
        hasComicInfo = hasComicInfo,
    )
