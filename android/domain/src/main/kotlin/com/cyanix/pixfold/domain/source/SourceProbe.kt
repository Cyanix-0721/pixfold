package com.cyanix.pixfold.domain.source

import com.cyanix.pixfold.domain.model.ImageCollection
import com.cyanix.pixfold.domain.model.SourceItem
import com.cyanix.pixfold.domain.pack.isComicInfoEntry
import com.cyanix.pixfold.domain.sort.naturalCompare

private val ARCHIVE_IMAGE_EXTENSIONS: Set<String> = setOf(
    "jpg", "jpeg", "png", "webp", "gif", "bmp", "avif", "jxl", "tif", "tiff", "heic", "heif",
)

/**
 * 归档（ZIP / CBZ）中央目录中的单条记录（纯 Kotlin 值对象，零 Android 依赖）。
 */
data class ArchiveEntryInfo(
    val entryPath: String,
    val uncompressedSizeBytes: Long,
    val isDirectory: Boolean = entryPath.endsWith('/') || entryPath.endsWith('\\'),
    val modifiedEpochMillis: Long = 0L,
)

/**
 * 归档中央目录索引结果。
 *
 * @param entries 归档内的全部条目（含目录、图片、`ComicInfo.xml` 等）。
 * @param hasComicInfo 是否存在 `ComicInfo.xml`（大小写不敏感、忽略子目录前缀）。
 */
data class ArchiveIndexResult(
    val entries: List<ArchiveEntryInfo>,
    val hasComicInfo: Boolean = entries.any { !it.isDirectory && isComicInfoEntry(it.entryPath) },
)

/**
 * 读取归档中央目录索引的平台端口。
 *
 * 与 `PackedPageCountProbe`、`WorkspaceSource` 遵循同一阻塞契约：
 * `domain/` 不引协程依赖，调用方自行切到 IO 线程。
 * 返回 `null` 表示读取失败或文件不是合法 ZIP/CBZ。
 */
fun interface ArchiveIndexProbe {
    fun indexOf(archiveUri: String): ArchiveIndexResult?
}

/** 统一探测识别的来源壳类型。 */
enum class ProbedSourceKind {
    Folder,
    Zip,
    Cbz,
}

/** 统一探测识别的集合语义角色。 */
enum class ProbedRole {
    LooseImages,
    Series,
    Collection,
}

/**
 * 单个 [ImageCollection] 经过统一探测后的不可变投影。
 *
 * - 文件夹：`entries = collection.images`，`hasComicInfo = null`。
 * - 归档成功：`entries` 为过滤并自然排序后的只读 [SourceItem]，`pageCount = entries.size`。
 * - 归档失败：`probeFailed = true`，`entries = emptyList()`，`pageCount = null`（不与空归档混淆）。
 */
data class ProbedSource(
    val collectionId: String,
    val sourceKind: ProbedSourceKind,
    val role: ProbedRole,
    val entries: List<SourceItem>,
    val coverItem: SourceItem?,
    val pageCount: Int?,
    val hasComicInfo: Boolean?,
    val probeFailed: Boolean = false,
) {
    /** 归档已成功探测且明确缺少 `ComicInfo.xml`。 */
    val isMissingComicInfo: Boolean
        get() = (sourceKind == ProbedSourceKind.Zip || sourceKind == ProbedSourceKind.Cbz) &&
            !probeFailed &&
            hasComicInfo == false
}

/**
 * 判断归档条目是否为有效图片页。
 *
 * 过滤规则：目录、`__MACOSX/` 目录（含嵌套路径）、以 `.` 开头的隐藏文件或隐藏目录（跳过 `.` 当前目录段），
 * 并按常见图片扩展名（大小写不敏感）判定。
 */
fun isArchiveImageEntry(entryPath: String, isDirectory: Boolean = false): Boolean {
    if (isDirectory || entryPath.isEmpty()) return false
    if (entryPath.endsWith('/') || entryPath.endsWith('\\')) return false
    val normalized = entryPath.replace('\\', '/')
    val segments = normalized.split('/')
    for (segment in segments) {
        if (segment.isEmpty()) continue
        if (segment.equals("__MACOSX", ignoreCase = true)) return false
        if (segment.startsWith('.') && segment != ".") return false
    }
    val fileName = segments.last()
    val dotIndex = fileName.lastIndexOf('.')
    if (dotIndex <= 0 || dotIndex == fileName.lastIndex) return false
    return fileName.substring(dotIndex + 1).lowercase() in ARCHIVE_IMAGE_EXTENSIONS
}

/**
 * 把归档中央目录条目投影为只读 [SourceItem] 列表：
 * 过滤非图片条目 → 去重 → 按路径 [naturalCompare] 排序 → 以 [ArchiveEntryUri.encode] 写入 `id` 与 `uri`。
 */
fun archiveEntriesToSourceItems(
    collectionId: String,
    archiveUri: String,
    entries: List<ArchiveEntryInfo>,
): List<SourceItem> = entries
    .asSequence()
    .filter { isArchiveImageEntry(it.entryPath, it.isDirectory) }
    .distinctBy { it.entryPath }
    .sortedWith { a, b -> naturalCompare(a.entryPath.replace('\\', '/'), b.entryPath.replace('\\', '/')) }
    .map { entry ->
        val normalized = entry.entryPath.replace('\\', '/')
        val dir = normalized.substringBeforeLast('/', "")
        val fileName = normalized.substringAfterLast('/')
        val dotIndex = fileName.lastIndexOf('.')
        val baseName = if (dotIndex > 0) fileName.substring(0, dotIndex) else fileName
        val ext = if (dotIndex > 0) fileName.substring(dotIndex + 1) else ""
        val entryUri = ArchiveEntryUri.encode(archiveUri = archiveUri, entryPath = entry.entryPath)
        SourceItem(
            id = entryUri,
            collectionId = collectionId,
            dir = dir,
            baseName = baseName,
            ext = ext,
            sizeBytes = entry.uncompressedSizeBytes.coerceAtLeast(0L),
            modifiedEpochMillis = entry.modifiedEpochMillis,
            createdEpochMillis = null,
            seed = entryUri.hashCode(),
            uri = entryUri,
        )
    }
    .toList()

/**
 * 统一探测单个集合（Folder / `.zip` / `.cbz` → LooseImages / Series / Collection）。
 */
fun probeCollection(
    collection: ImageCollection,
    probe: ArchiveIndexProbe,
): ProbedSource {
    val sourceKind = sourceKindOf(collection)
    val role = roleOf(collection, sourceKind)
    if (sourceKind == ProbedSourceKind.Folder) {
        return ProbedSource(
            collectionId = collection.id,
            sourceKind = ProbedSourceKind.Folder,
            role = role,
            entries = collection.images,
            coverItem = collection.images.firstOrNull(),
            pageCount = collection.images.size,
            hasComicInfo = null,
            probeFailed = false,
        )
    }
    val archiveUri = collection.archiveItem?.uri?.takeIf { it.isNotBlank() }
        ?: return failedArchiveProbe(collection.id, sourceKind, role)
    val index = probe.indexOf(archiveUri)
        ?: return failedArchiveProbe(collection.id, sourceKind, role)
    val items = archiveEntriesToSourceItems(
        collectionId = collection.id,
        archiveUri = archiveUri,
        entries = index.entries,
    )
    return ProbedSource(
        collectionId = collection.id,
        sourceKind = sourceKind,
        role = role,
        entries = items,
        coverItem = items.firstOrNull(),
        pageCount = items.size,
        hasComicInfo = index.hasComicInfo,
        probeFailed = false,
    )
}

/** 批量探测工作区集合列表，返回按 `collectionId` 索引的映射（保留入参顺序）。 */
fun probeWorkspaceCollections(
    collections: List<ImageCollection>,
    probe: ArchiveIndexProbe,
): Map<String, ProbedSource> {
    val result = LinkedHashMap<String, ProbedSource>(collections.size)
    for (collection in collections) {
        result[collection.id] = probeCollection(collection, probe)
    }
    return result
}

private fun failedArchiveProbe(
    collectionId: String,
    sourceKind: ProbedSourceKind,
    role: ProbedRole,
): ProbedSource = ProbedSource(
    collectionId = collectionId,
    sourceKind = sourceKind,
    role = role,
    entries = emptyList(),
    coverItem = null,
    pageCount = null,
    hasComicInfo = null,
    probeFailed = true,
)

private fun sourceKindOf(collection: ImageCollection): ProbedSourceKind = when {
    collection.isPackedCbz -> ProbedSourceKind.Cbz
    collection.isZipArchive -> ProbedSourceKind.Zip
    else -> ProbedSourceKind.Folder
}

private fun roleOf(collection: ImageCollection, sourceKind: ProbedSourceKind): ProbedRole = when {
    collection.seriesKey.isNotEmpty() -> ProbedRole.Series
    sourceKind != ProbedSourceKind.Folder -> ProbedRole.Collection
    else -> ProbedRole.LooseImages
}
