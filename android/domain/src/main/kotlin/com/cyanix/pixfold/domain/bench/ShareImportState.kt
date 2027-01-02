package com.cyanix.pixfold.domain.bench

import com.cyanix.pixfold.domain.model.ImageCollection
import com.cyanix.pixfold.domain.model.SourceItem
import com.cyanix.pixfold.domain.source.SUPPORTED_IMAGE_EXTENSIONS
import com.cyanix.pixfold.domain.source.isSupportedImageMime

/** 外部分享单条目的粗粒度类型（S8，规格 §4.7）。 */
enum class SharedItemKind {
    Cbz,
    Zip,
    Image,
    Unsupported,
}

/** 经平台层暂存至缓存并读取元信息后的分享条目（零 Android 依赖）。 */
data class SharedIncomingItem(
    val uri: String,
    val displayName: String,
    val mimeType: String?,
    val sizeBytes: Long,
)

/** 分享来源说明，用于在工作台与落地页顶部展示只读副本提示。 */
data class ShareSourceInfo(
    val sourceAppLabel: String?,
    val ignoredCount: Int = 0,
    val isTemporaryCopy: Boolean = true,
)

/** 分享载荷的路由计划。 */
sealed interface ShareImportPlan {
    val source: ShareSourceInfo

    /** 单本 CBZ / ZIP：跳过首页，直接进入图集工作台。 */
    data class DirectArchiveWorkbench(
        val collection: ImageCollection,
        override val source: ShareSourceInfo,
    ) : ShareImportPlan

    /** 多本 CBZ / ZIP：先落「收到 N 本」列表页。 */
    data class MultiArchivePicker(
        val collections: List<ImageCollection>,
        override val source: ShareSourceInfo,
    ) : ShareImportPlan

    /** 一张或多张图片：归成单个散图集合直达工作台。 */
    data class LooseImagesWorkbench(
        val collection: ImageCollection,
        override val source: ShareSourceInfo,
    ) : ShareImportPlan

    /** 全部不支持或无可读取文件。 */
    data class UnsupportedPayload(
        val rejectedCount: Int,
        override val source: ShareSourceInfo,
    ) : ShareImportPlan
}

private val CBZ_MIME_TYPES: Set<String> = setOf(
    "application/vnd.comicbook+zip",
    "application/x-cbz",
)

private val ZIP_MIME_TYPES: Set<String> = setOf(
    "application/zip",
    "application/x-zip-compressed",
)

/**
 * 判定单条分享文件的类型。
 *
 * **优先按扩展名判定**：QQ / 微信 / 部分文件管理器分享 `.cbz` 时经常把 MIME 标成
 * `application/zip` 甚至 `* / *`，仅看 MIME 会误判或拒绝。
 */
fun classifySharedItem(displayName: String, mimeType: String?): SharedItemKind {
    val ext = extensionOf(displayName)
    when {
        ext == "cbz" -> return SharedItemKind.Cbz
        ext == "zip" -> return SharedItemKind.Zip
        ext in SUPPORTED_IMAGE_EXTENSIONS -> return SharedItemKind.Image
    }
    val normalizedMime = mimeType?.lowercase()?.substringBefore(';')?.trim().orEmpty()
    return when {
        normalizedMime in CBZ_MIME_TYPES -> SharedItemKind.Cbz
        normalizedMime in ZIP_MIME_TYPES -> SharedItemKind.Zip
        isSupportedImageMime(normalizedMime) -> SharedItemKind.Image
        else -> SharedItemKind.Unsupported
    }
}

/**
 * 根据暂存后的分享条目生成确定性路由计划。
 *
 * - 若含归档（`.cbz` / `.zip`）：优先走归档路径，1 本直达工作台、多本落「收到 N 本」列表，
 *   混入的不支持文件与零散图片计入 [ShareSourceInfo.ignoredCount]。
 * - 否则若含图片：合并为单个「散图」集合直达工作台，不支持文件计入 `ignoredCount`。
 * - 否则返回 [ShareImportPlan.UnsupportedPayload]。
 */
fun buildShareImportPlan(
    items: List<SharedIncomingItem>,
    sourceAppLabel: String? = null,
    batchId: String = "share",
    looseCollectionName: String = "分享散图",
): ShareImportPlan {
    val archives = ArrayList<Pair<SharedItemKind, SharedIncomingItem>>()
    val images = ArrayList<SharedIncomingItem>()
    var unsupportedCount = 0

    for (item in items) {
        when (val kind = classifySharedItem(item.displayName, item.mimeType)) {
            SharedItemKind.Cbz, SharedItemKind.Zip -> archives += kind to item
            SharedItemKind.Image -> images += item
            SharedItemKind.Unsupported -> unsupportedCount++
        }
    }

    val cleanSourceLabel = sourceAppLabel?.trim()?.takeIf { it.isNotEmpty() }

    if (archives.isNotEmpty()) {
        val collections = archives.mapIndexed { index, (kind, item) ->
            val colId = "share:$batchId:arc-$index"
            val defaultExt = if (kind == SharedItemKind.Cbz) "cbz" else "zip"
            val baseName = baseNameOf(item.displayName).ifBlank { "shared_${index + 1}" }
            val ext = extensionOf(item.displayName).ifBlank { defaultExt }
            val archiveSourceItem = SourceItem(
                id = "$colId:file",
                collectionId = colId,
                dir = "",
                baseName = baseName,
                ext = ext,
                sizeBytes = item.sizeBytes.coerceAtLeast(0L),
                modifiedEpochMillis = 0L,
                createdEpochMillis = null,
                seed = item.uri.hashCode(),
                uri = item.uri,
            )
            ImageCollection(
                id = colId,
                name = baseName,
                rootDirName = baseName,
                images = emptyList(),
                packedCbz = if (kind == SharedItemKind.Cbz) archiveSourceItem else null,
                sourceZip = if (kind == SharedItemKind.Zip) archiveSourceItem else null,
            )
        }
        val source = ShareSourceInfo(
            sourceAppLabel = cleanSourceLabel,
            ignoredCount = unsupportedCount + images.size,
            isTemporaryCopy = true,
        )
        return if (collections.size == 1) {
            ShareImportPlan.DirectArchiveWorkbench(collections.single(), source)
        } else {
            ShareImportPlan.MultiArchivePicker(collections, source)
        }
    }

    if (images.isNotEmpty()) {
        val colId = "share:$batchId:loose"
        val collectionName = looseCollectionName.ifBlank { "分享散图" }
        val pageItems = images.mapIndexed { index, item ->
            val baseName = baseNameOf(item.displayName).ifBlank { "page_${index + 1}" }
            val ext = extensionOf(item.displayName).ifBlank { imageExtFromMime(item.mimeType) }
            SourceItem(
                id = "$colId:img-$index",
                collectionId = colId,
                dir = "",
                baseName = baseName,
                ext = ext,
                sizeBytes = item.sizeBytes.coerceAtLeast(0L),
                modifiedEpochMillis = 0L,
                createdEpochMillis = null,
                seed = item.uri.hashCode() + index,
                uri = item.uri,
            )
        }
        return ShareImportPlan.LooseImagesWorkbench(
            collection = ImageCollection(
                id = colId,
                name = collectionName,
                rootDirName = collectionName,
                images = pageItems,
            ),
            source = ShareSourceInfo(
                sourceAppLabel = cleanSourceLabel,
                ignoredCount = unsupportedCount,
                isTemporaryCopy = true,
            ),
        )
    }

    return ShareImportPlan.UnsupportedPayload(
        rejectedCount = items.size,
        source = ShareSourceInfo(
            sourceAppLabel = cleanSourceLabel,
            ignoredCount = items.size,
            isTemporaryCopy = true,
        ),
    )
}

private fun extensionOf(displayName: String): String {
    val fileName = displayName.substringAfterLast('/').substringAfterLast('\\')
    val dot = fileName.lastIndexOf('.')
    if (dot <= 0 || dot == fileName.lastIndex) return ""
    return fileName.substring(dot + 1).lowercase()
}

private fun baseNameOf(displayName: String): String {
    val fileName = displayName.substringAfterLast('/').substringAfterLast('\\')
    val dot = fileName.lastIndexOf('.')
    return if (dot > 0) fileName.substring(0, dot) else fileName
}

private fun imageExtFromMime(mimeType: String?): String {
    val subtype = mimeType?.lowercase()?.substringBefore(';')?.trim()
        ?.takeIf { it.startsWith("image/") }
        ?.removePrefix("image/")
        .orEmpty()
    return when (subtype) {
        "jpeg", "pjpeg", "" -> "jpg"
        "x-ms-bmp", "bmp" -> "bmp"
        "x-tiff", "tiff", "tif" -> "tiff"
        "x-jxl", "jxl" -> "jxl"
        "avif", "heic", "heif" -> subtype
        else -> subtype
    }
}
