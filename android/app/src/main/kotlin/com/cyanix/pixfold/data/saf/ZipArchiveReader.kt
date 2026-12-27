package com.cyanix.pixfold.data.saf

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.Log
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.util.zip.DataFormatException
import java.util.zip.Inflater
import java.util.zip.ZipInputStream

/** ZIP 条目存储方式：不压缩。 */
const val ZIP_METHOD_STORED: Int = 0

/** ZIP 条目存储方式：DEFLATE 压缩。 */
const val ZIP_METHOD_DEFLATED: Int = 8

/** 单条归档内容读取上限（默认 32 MiB，防压缩炸弹与 OOM）。 */
const val DEFAULT_MAX_ENTRY_BYTES: Int = 32 * 1024 * 1024

private const val TAG = "SafArchiveReader"
private const val COMIC_INFO_ENTRY_NAME = "ComicInfo.xml"
private const val MACOSX_DIR_NAME = "__MACOSX"

private const val SIG_LOCAL_FILE_HEADER = 0x04034b50
private const val SIG_CENTRAL_DIR_HEADER = 0x02014b50
private const val SIG_EOCD = 0x06054b50
private const val SIG_ZIP64_EOCD_LOCATOR = 0x07064b50
private const val SIG_ZIP64_EOCD = 0x06064b50

private const val ZIP_FLAG_ENCRYPTED = 0x0001
private const val ZIP64_EXTRA_HEADER_ID = 0x0001

private const val EOCD_FIXED_SIZE = 22
private const val ZIP64_LOCATOR_SIZE = 20
private const val ZIP64_EOCD_MIN_SIZE = 56
private const val CENTRAL_DIR_HEADER_FIXED_SIZE = 46
private const val LOCAL_FILE_HEADER_FIXED_SIZE = 30
private const val MAX_EOCD_SEARCH_BYTES = 65557L + 76L
private const val MAX_CENTRAL_DIR_BYTES = 64L * 1024 * 1024
internal const val MAX_ZIP_ENTRY_COUNT = 200_000
internal const val MAX_FALLBACK_SCAN_BYTES = 512L * 1024 * 1024

private const val STREAM_BUFFER_BYTES = 16 * 1024
private const val INDEX_CACHE_CAPACITY = 64
private const val MAX_ZERO_INFLATE_SPINS = 64

/**
 * ZIP/CBZ 中央目录中的单个条目描述符。
 *
 * [localHeaderOffset] 为 `-1L` 表示该索引来自不可 seek 的流式回退（`ZipInputStream`），
 * 无法直接按偏移随机定位解压。
 */
data class ZipEntryDescriptor(
    val name: String,
    val compressionMethod: Int,
    val compressedSize: Long,
    val uncompressedSize: Long,
    val localHeaderOffset: Long,
    val isDirectory: Boolean = name.endsWith('/'),
    val crc32: Long = 0L,
    val generalPurposeBitFlag: Int = 0,
)

/**
 * ZIP/CBZ 归档目录索引快照。
 *
 * [entries] 保留归档内的原始条目（含目录与 `__MACOSX/` 元数据条目），
 * 便于领域层统一过滤；[hasComicInfo] 忽略 `__MACOSX/` 下的同名干扰文件。
 */
data class ZipArchiveIndex(
    val entries: List<ZipEntryDescriptor>,
    val hasComicInfo: Boolean = entries.any { !it.isDirectory && isComicInfoEntryName(it.name) },
    val fileSize: Long = 0L,
    val isZip64: Boolean = false,
) {
    /** 归档内首个有效的 `ComicInfo.xml` 条目（大小写不敏感，忽略 `__MACOSX/`）。 */
    val comicInfoEntry: ZipEntryDescriptor?
        get() = entries.firstOrNull { !it.isDirectory && isComicInfoEntryName(it.name) }

    /** 按精确条目名查找目录项。 */
    fun findEntry(entryName: String): ZipEntryDescriptor? =
        entries.firstOrNull { it.name == entryName }
}

/**
 * 从可 seek 的 [FileChannel] 读取 ZIP/CBZ 中央目录索引（纯 JVM，无 Android 依赖）。
 *
 * 支持标准 EOCD 与 Zip64 EOCD（含中央目录条目中的 `0x0001` Zip64 扩展字段）。
 * 遇到非 ZIP、截断、多卷分片、异常偏移或超过守卫上限时安全返回 `null`。
 */
fun readZipCentralDirectory(channel: FileChannel, fileSize: Long): ZipArchiveIndex? {
    if (fileSize < EOCD_FIXED_SIZE.toLong()) return null

    val tailLen = minOf(fileSize, MAX_EOCD_SEARCH_BYTES).toInt()
    val tail = ByteArray(tailLen)
    if (!readFullyExact(channel, fileSize - tailLen.toLong(), tail)) return null

    val eocd = findEocdOffset(tail, tailLen) ?: return null
    var diskNumber = le16(tail, eocd + 4).toLong()
    var cdStartDisk = le16(tail, eocd + 6).toLong()
    var diskEntries = le16(tail, eocd + 8).toLong()
    var totalEntries = le16(tail, eocd + 10).toLong()
    var cdSize = le32u(tail, eocd + 12)
    var cdOffset = le32u(tail, eocd + 16)

    val needsZip64 = diskNumber == 0xFFFFL ||
        cdStartDisk == 0xFFFFL ||
        diskEntries == 0xFFFFL ||
        totalEntries == 0xFFFFL ||
        cdSize == 0xFFFFFFFFL ||
        cdOffset == 0xFFFFFFFFL

    if (needsZip64) {
        val locatorOffset = eocd - ZIP64_LOCATOR_SIZE
        if (locatorOffset < 0 || le32(tail, locatorOffset) != SIG_ZIP64_EOCD_LOCATOR) return null
        val z64Disk = le32u(tail, locatorOffset + 4)
        val z64Offset = le64(tail, locatorOffset + 8)
        val totalDisks = le32u(tail, locatorOffset + 16)
        if (z64Disk != 0L || totalDisks > 1L) return null
        if (z64Offset < 0L || z64Offset > fileSize - ZIP64_EOCD_MIN_SIZE.toLong()) return null

        val z64 = ByteArray(ZIP64_EOCD_MIN_SIZE)
        if (!readFullyExact(channel, z64Offset, z64)) return null
        if (le32(z64, 0) != SIG_ZIP64_EOCD) return null
        val recordSize = le64(z64, 4)
        if (recordSize < 44L) return null

        diskNumber = le32u(z64, 16)
        cdStartDisk = le32u(z64, 20)
        diskEntries = le64(z64, 24)
        totalEntries = le64(z64, 32)
        cdSize = le64(z64, 40)
        cdOffset = le64(z64, 48)
    }

    if (diskNumber != 0L || cdStartDisk != 0L) return null
    if (diskEntries != totalEntries) return null
    if (totalEntries < 0L || totalEntries > MAX_ZIP_ENTRY_COUNT.toLong()) return null
    if (cdSize < 0L || cdSize > MAX_CENTRAL_DIR_BYTES) return null
    if (cdOffset < 0L || cdOffset > fileSize || cdSize > fileSize - cdOffset) return null
    // 每条中央目录记录至少占 46 字节；先做下界校验，防止伪造超大 totalEntries 触发无意义大数组预分配。
    if (totalEntries > cdSize / CENTRAL_DIR_HEADER_FIXED_SIZE.toLong()) return null

    if (cdSize == 0L) {
        return if (totalEntries == 0L) {
            ZipArchiveIndex(entries = emptyList(), hasComicInfo = false, fileSize = fileSize, isZip64 = needsZip64)
        } else {
            null
        }
    }

    val cd = ByteArray(cdSize.toInt())
    if (!readFullyExact(channel, cdOffset, cd)) return null

    val entries = ArrayList<ZipEntryDescriptor>(totalEntries.toInt())
    var offset = 0
    while (offset < cd.size) {
        if (entries.size >= MAX_ZIP_ENTRY_COUNT) return null
        if (offset + CENTRAL_DIR_HEADER_FIXED_SIZE > cd.size) return null
        if (le32(cd, offset) != SIG_CENTRAL_DIR_HEADER) return null

        val flags = le16(cd, offset + 8)
        val method = le16(cd, offset + 10)
        val crc32 = le32u(cd, offset + 16)
        var compressedSize = le32u(cd, offset + 20)
        var uncompressedSize = le32u(cd, offset + 24)
        val nameLen = le16(cd, offset + 28)
        val extraLen = le16(cd, offset + 30)
        val commentLen = le16(cd, offset + 32)
        val diskStart = le16(cd, offset + 34)
        var localHeaderOffset = le32u(cd, offset + 42)

        val nameStart = offset + CENTRAL_DIR_HEADER_FIXED_SIZE
        val extraStart = nameStart.toLong() + nameLen.toLong()
        val extraEnd = extraStart + extraLen.toLong()
        val recordEnd = extraEnd + commentLen.toLong()
        if (recordEnd > cd.size.toLong()) return null

        val entryNeedsZip64 = uncompressedSize == 0xFFFFFFFFL ||
            compressedSize == 0xFFFFFFFFL ||
            localHeaderOffset == 0xFFFFFFFFL ||
            diskStart == 0xFFFF
        if (entryNeedsZip64) {
            val resolved = resolveZip64EntryFields(
                cd = cd,
                extraStart = extraStart.toInt(),
                extraEnd = extraEnd.toInt(),
                compressedSize = compressedSize,
                uncompressedSize = uncompressedSize,
                localHeaderOffset = localHeaderOffset,
                diskStart = diskStart,
            ) ?: return null
            compressedSize = resolved.compressedSize
            uncompressedSize = resolved.uncompressedSize
            localHeaderOffset = resolved.localHeaderOffset
        } else if (diskStart != 0) {
            return null
        }

        if (compressedSize < 0L || uncompressedSize < 0L) return null
        if (localHeaderOffset < 0L || localHeaderOffset > fileSize) return null

        val name = String(cd, nameStart, nameLen, Charsets.UTF_8)
        entries += ZipEntryDescriptor(
            name = name,
            compressionMethod = method,
            compressedSize = compressedSize,
            uncompressedSize = uncompressedSize,
            localHeaderOffset = localHeaderOffset,
            isDirectory = name.endsWith('/'),
            crc32 = crc32,
            generalPurposeBitFlag = flags,
        )
        offset = recordEnd.toInt()
    }

    if (entries.size.toLong() != totalEntries) return null
    return ZipArchiveIndex(entries = entries, fileSize = fileSize, isZip64 = needsZip64)
}

/**
 * 按 [entry] 的 local header 偏移从可 seek [FileChannel] 读取并解压单个条目字节（纯 JVM）。
 *
 * 仅支持 [ZIP_METHOD_STORED] 与 [ZIP_METHOD_DEFLATED]，拒绝加密条目与目录条目；
 * 在解压过程中实时执行 [maxBytes] 上限守卫，防止伪造头部大小的压缩炸弹导致 OOM。
 */
fun readZipEntryBytes(
    channel: FileChannel,
    fileSize: Long,
    entry: ZipEntryDescriptor,
    maxBytes: Int = DEFAULT_MAX_ENTRY_BYTES,
): ByteArray? {
    if (maxBytes < 0 || fileSize <= 0L || entry.isDirectory) return null
    if ((entry.generalPurposeBitFlag and ZIP_FLAG_ENCRYPTED) != 0) return null
    if (entry.compressionMethod != ZIP_METHOD_STORED && entry.compressionMethod != ZIP_METHOD_DEFLATED) {
        return null
    }
    if (entry.compressedSize < 0L || entry.uncompressedSize < 0L) return null
    if (entry.uncompressedSize > maxBytes.toLong()) return null
    if (entry.localHeaderOffset < 0L || entry.localHeaderOffset > fileSize - LOCAL_FILE_HEADER_FIXED_SIZE.toLong()) {
        return null
    }

    val lfh = ByteArray(LOCAL_FILE_HEADER_FIXED_SIZE)
    if (!readFullyExact(channel, entry.localHeaderOffset, lfh)) return null
    if (le32(lfh, 0) != SIG_LOCAL_FILE_HEADER) return null
    val localFlags = le16(lfh, 6)
    if ((localFlags and ZIP_FLAG_ENCRYPTED) != 0) return null
    val localMethod = le16(lfh, 8)
    if (localMethod != entry.compressionMethod) return null

    val localNameLen = le16(lfh, 26).toLong()
    val localExtraLen = le16(lfh, 28).toLong()
    val dataOffset = entry.localHeaderOffset + LOCAL_FILE_HEADER_FIXED_SIZE.toLong() + localNameLen + localExtraLen
    if (dataOffset < entry.localHeaderOffset || dataOffset > fileSize) return null
    if (entry.compressedSize > fileSize - dataOffset) return null

    return when (entry.compressionMethod) {
        ZIP_METHOD_STORED -> readStoredPayload(channel, dataOffset, entry, maxBytes)
        ZIP_METHOD_DEFLATED -> readDeflatedPayload(channel, dataOffset, entry, maxBytes)
        else -> null
    }
}

/**
 * 解析 [channel] 中央目录并读取 [entryName] 对应的条目字节（纯 JVM）。
 */
fun readZipEntryBytesByName(
    channel: FileChannel,
    fileSize: Long,
    entryName: String,
    maxBytes: Int = DEFAULT_MAX_ENTRY_BYTES,
): ByteArray? {
    val index = readZipCentralDirectory(channel, fileSize) ?: return null
    val entry = index.findEntry(entryName) ?: return null
    return readZipEntryBytes(channel, fileSize, entry, maxBytes)
}

/**
 * 不可 seek 输入流的有界索引构建回退（纯 JVM，供 [SafArchiveReader] 与单测复用）。
 *
 * 注意：`ZipInputStream` 无法区分「0 条目空 ZIP」与「非 ZIP 字节」，故未读到任何条目时返回 `null`。
 */
internal fun readIndexFromZipInputStream(
    input: InputStream,
    maxEntries: Int = MAX_ZIP_ENTRY_COUNT,
    maxTotalUncompressedBytes: Long = MAX_FALLBACK_SCAN_BYTES,
): ZipArchiveIndex? = try {
    ZipInputStream(BufferedInputStream(input)).use { zis ->
        val entries = ArrayList<ZipEntryDescriptor>()
        val scratch = ByteArray(STREAM_BUFFER_BYTES)
        var totalDrained = 0L
        while (entries.size < maxEntries) {
            val entry = zis.nextEntry ?: break
            val drained = drainBounded(zis, scratch, maxTotalUncompressedBytes - totalDrained)
                ?: return null
            totalDrained += drained
            val size = if (entry.size >= 0L) entry.size else drained
            entries += ZipEntryDescriptor(
                name = entry.name,
                compressionMethod = entry.method,
                compressedSize = entry.compressedSize.coerceAtLeast(0L),
                uncompressedSize = size,
                localHeaderOffset = -1L,
                isDirectory = entry.isDirectory || entry.name.endsWith('/'),
                crc32 = entry.crc.coerceAtLeast(0L),
            )
            zis.closeEntry()
        }
        if (entries.size == maxEntries && zis.nextEntry != null) return@use null
        if (entries.isEmpty()) null else ZipArchiveIndex(entries = entries)
    }
} catch (_: Exception) {
    null
}

/**
 * 不可 seek 输入流的有界单条字节读取回退（纯 JVM，供 [SafArchiveReader] 与单测复用）。
 */
internal fun readZipEntryBytesFromStream(
    input: InputStream,
    entryName: String,
    maxBytes: Int = DEFAULT_MAX_ENTRY_BYTES,
    maxSkippedBytes: Long = MAX_FALLBACK_SCAN_BYTES,
): ByteArray? {
    if (maxBytes < 0) return null
    return try {
        ZipInputStream(BufferedInputStream(input)).use { zis ->
            val scratch = ByteArray(STREAM_BUFFER_BYTES)
            var skippedTotal = 0L
            var entry = zis.nextEntry
            while (entry != null) {
                if (entry.name == entryName) {
                    if (entry.isDirectory || entry.name.endsWith('/')) return@use null
                    if (entry.size > maxBytes.toLong()) return@use null
                    return@use readBoundedBytes(zis, maxBytes, scratch)
                }
                val drained = drainBounded(zis, scratch, maxSkippedBytes - skippedTotal)
                    ?: return@use null
                skippedTotal += drained
                zis.closeEntry()
                entry = zis.nextEntry
            }
            null
        }
    } catch (_: Exception) {
        null
    }
}

/**
 * SAF 环境下的 ZIP/CBZ 只读探测与单条字节读取封装。
 *
 * - 内置线程安全 64 项 LRU 索引缓存（仅缓存非空索引，避免瞬态失败污染缓存）。
 * - 优先通过可 seek `FileChannel` 读取中央目录与按偏移解压；
 *   当 FD 不可打开、不可 seek 或大小未知时回退至有界 `ZipInputStream`。
 */
class SafArchiveReader(context: Context) {

    private val resolver: ContentResolver = context.applicationContext.contentResolver
    private val cacheLock = Any()
    private val indexCache = object : LinkedHashMap<String, ZipArchiveIndex>(
        INDEX_CACHE_CAPACITY,
        0.75f,
        true,
    ) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ZipArchiveIndex>?): Boolean =
            size > INDEX_CACHE_CAPACITY
    }

    /** 清空所有已缓存的归档目录索引。 */
    fun clearCache() {
        synchronized(cacheLock) {
            indexCache.clear()
        }
    }

    /** 驱逐指定 SAF 文档 [uri] 的归档目录索引缓存。 */
    fun invalidate(uri: Uri) {
        val cacheKey = uri.toString()
        synchronized(cacheLock) {
            indexCache.remove(cacheKey)
        }
    }

    /** 获取指定 SAF 文档 [uri] 的归档目录索引；非 ZIP 或读取失败时返回 `null`。 */
    fun indexOf(uri: Uri): ZipArchiveIndex? {
        val cacheKey = uri.toString()
        synchronized(cacheLock) {
            indexCache[cacheKey]?.let { return it }
        }

        val resolved = when (val seekResult = readIndexViaSeekableFd(uri)) {
            is SeekableIndexResult.Resolved -> seekResult.index
            SeekableIndexResult.Unavailable -> readIndexViaStream(uri)
        }

        if (resolved != null) {
            synchronized(cacheLock) {
                indexCache[cacheKey] = resolved
            }
        }
        return resolved
    }

    /** 读取指定 SAF 文档 [uri] 中 [entryPath] 条目的字节内容；失败或超过 [maxBytes] 返回 `null`。 */
    fun readEntryBytes(
        uri: Uri,
        entryPath: String,
        maxBytes: Int = DEFAULT_MAX_ENTRY_BYTES,
    ): ByteArray? {
        if (maxBytes < 0) return null
        val index = indexOf(uri) ?: return null
        val entry = index.findEntry(entryPath) ?: return null
        if (entry.isDirectory || entry.uncompressedSize > maxBytes.toLong()) return null

        if (entry.localHeaderOffset >= 0L) {
            when (val seekResult = readEntryViaSeekableFd(uri, entry, maxBytes)) {
                is SeekableBytesResult.Resolved -> {
                    if (seekResult.bytes != null) return seekResult.bytes
                    // 归档可能已被原地重写导致缓存偏移失效：驱逐一次缓存并按最新索引重试。
                    invalidate(uri)
                    val freshIndex = indexOf(uri) ?: return null
                    val freshEntry = freshIndex.findEntry(entryPath) ?: return null
                    if (freshEntry.isDirectory || freshEntry.uncompressedSize > maxBytes.toLong()) return null
                    return if (freshEntry.localHeaderOffset >= 0L) {
                        when (val retryResult = readEntryViaSeekableFd(uri, freshEntry, maxBytes)) {
                            is SeekableBytesResult.Resolved -> retryResult.bytes
                            SeekableBytesResult.Unavailable -> readEntryViaStream(uri, entryPath, maxBytes)
                        }
                    } else {
                        readEntryViaStream(uri, entryPath, maxBytes)
                    }
                }
                SeekableBytesResult.Unavailable -> return readEntryViaStream(uri, entryPath, maxBytes)
            }
        }
        return readEntryViaStream(uri, entryPath, maxBytes)
    }

    private fun readIndexViaSeekableFd(uri: Uri): SeekableIndexResult = try {
        val pfd = openReadPfd(uri) ?: return SeekableIndexResult.Unavailable
        pfd.use { descriptor ->
            FileInputStream(descriptor.fileDescriptor).channel.use { channel ->
                val size = resolveChannelSize(descriptor.statSize, channel)
                if (size <= 0L) {
                    SeekableIndexResult.Unavailable
                } else {
                    SeekableIndexResult.Resolved(readZipCentralDirectory(channel, size))
                }
            }
        }
    } catch (e: IOException) {
        Log.w(TAG, "FD 不可 seek 或读取中央目录 IO 失败，回退流式扫描: $uri", e)
        SeekableIndexResult.Unavailable
    } catch (e: Exception) {
        Log.w(TAG, "打开归档 FD 失败，回退流式扫描: $uri", e)
        SeekableIndexResult.Unavailable
    }

    private fun readEntryViaSeekableFd(
        uri: Uri,
        entry: ZipEntryDescriptor,
        maxBytes: Int,
    ): SeekableBytesResult = try {
        val pfd = openReadPfd(uri) ?: return SeekableBytesResult.Unavailable
        pfd.use { descriptor ->
            FileInputStream(descriptor.fileDescriptor).channel.use { channel ->
                val size = resolveChannelSize(descriptor.statSize, channel)
                if (size <= 0L) {
                    SeekableBytesResult.Unavailable
                } else {
                    SeekableBytesResult.Resolved(readZipEntryBytes(channel, size, entry, maxBytes))
                }
            }
        }
    } catch (e: IOException) {
        Log.w(TAG, "FD 读取归档条目 IO 失败，回退流式读取: $uri (${entry.name})", e)
        SeekableBytesResult.Unavailable
    } catch (e: Exception) {
        Log.w(TAG, "打开归档 FD 失败，回退流式读取: $uri", e)
        SeekableBytesResult.Unavailable
    }

    private fun readIndexViaStream(uri: Uri): ZipArchiveIndex? = try {
        openReadStream(uri)?.use { stream ->
            readIndexFromZipInputStream(stream)
        }
    } catch (e: Exception) {
        Log.w(TAG, "流式读取归档目录失败: $uri", e)
        null
    }

    private fun readEntryViaStream(uri: Uri, entryPath: String, maxBytes: Int): ByteArray? = try {
        openReadStream(uri)?.use { stream ->
            readZipEntryBytesFromStream(stream, entryPath, maxBytes)
        }
    } catch (e: Exception) {
        Log.w(TAG, "流式读取归档条目失败: $uri ($entryPath)", e)
        null
    }

    private fun openReadPfd(uri: Uri): ParcelFileDescriptor? =
        if (uri.scheme == ContentResolver.SCHEME_FILE) {
            uri.path?.let { ParcelFileDescriptor.open(File(it), ParcelFileDescriptor.MODE_READ_ONLY) }
        } else {
            resolver.openFileDescriptor(uri, "r")
        }

    private fun openReadStream(uri: Uri): InputStream? =
        if (uri.scheme == ContentResolver.SCHEME_FILE) {
            uri.path?.let { FileInputStream(File(it)) }
        } else {
            resolver.openInputStream(uri)
        }

    private fun resolveChannelSize(statSize: Long, channel: FileChannel): Long =
        if (statSize > 0L) {
            statSize
        } else {
            try {
                channel.size()
            } catch (_: IOException) {
                -1L
            }
        }

    private sealed interface SeekableIndexResult {
        data class Resolved(val index: ZipArchiveIndex?) : SeekableIndexResult
        data object Unavailable : SeekableIndexResult
    }

    private sealed interface SeekableBytesResult {
        data class Resolved(val bytes: ByteArray?) : SeekableBytesResult
        data object Unavailable : SeekableBytesResult
    }
}

private data class ResolvedZip64Entry(
    val compressedSize: Long,
    val uncompressedSize: Long,
    val localHeaderOffset: Long,
)

private fun findEocdOffset(tail: ByteArray, tailLen: Int): Int? {
    for (i in tailLen - EOCD_FIXED_SIZE downTo 0) {
        if (le32(tail, i) == SIG_EOCD) {
            val commentLen = le16(tail, i + 20)
            if (i + EOCD_FIXED_SIZE + commentLen == tailLen) return i
        }
    }
    return null
}

private fun resolveZip64EntryFields(
    cd: ByteArray,
    extraStart: Int,
    extraEnd: Int,
    compressedSize: Long,
    uncompressedSize: Long,
    localHeaderOffset: Long,
    diskStart: Int,
): ResolvedZip64Entry? {
    var resolvedCompressed = compressedSize
    var resolvedUncompressed = uncompressedSize
    var resolvedOffset = localHeaderOffset
    var pos = extraStart

    while (pos + 4 <= extraEnd) {
        val headerId = le16(cd, pos)
        val dataSize = le16(cd, pos + 2)
        val dataStart = pos + 4
        val dataEnd = dataStart + dataSize
        if (dataEnd > extraEnd) return null
        if (headerId == ZIP64_EXTRA_HEADER_ID) {
            val needU = uncompressedSize == 0xFFFFFFFFL
            val needC = compressedSize == 0xFFFFFFFFL
            val needO = localHeaderOffset == 0xFFFFFFFFL
            val needD = diskStart == 0xFFFF
            val strictLen = (if (needU) 8 else 0) +
                (if (needC) 8 else 0) +
                (if (needO) 8 else 0) +
                (if (needD) 4 else 0)

            // 兼容旧版 PixFold（cbfd5e1 之前）与部分第三方写入器：即使仅 offset 溢出，
            // 仍写满 [uncompressed(8), compressed(8), offset(8)(, disk(4))]。
            // 只有与非哨兵 32 位字段完全一致时才采纳，否则拒绝，绝不把 size 当 offset。
            if (dataSize > strictLen) {
                if ((!needU || !needC) && needO && (dataSize == 24 || dataSize == 28)) {
                    val candU = le64(cd, dataStart)
                    val candC = le64(cd, dataStart + 8)
                    val candO = le64(cd, dataStart + 16)
                    if ((!needU && candU != uncompressedSize) || (!needC && candC != compressedSize)) {
                        return null
                    }
                    if (needD) {
                        if (dataSize != 28 || le32u(cd, dataStart + 24) != 0L) return null
                    } else if (dataSize == 28 && le32u(cd, dataStart + 24) != diskStart.toLong()) {
                        return null
                    }
                    return ResolvedZip64Entry(
                        compressedSize = candC,
                        uncompressedSize = candU,
                        localHeaderOffset = candO,
                    )
                }
                if (!needU && needC && !needO && !needD && dataSize == 16) {
                    val candU = le64(cd, dataStart)
                    if (candU != uncompressedSize) return null
                    val candC = le64(cd, dataStart + 8)
                    return ResolvedZip64Entry(
                        compressedSize = candC,
                        uncompressedSize = uncompressedSize,
                        localHeaderOffset = localHeaderOffset,
                    )
                }
            }

            var cursor = dataStart
            if (needU) {
                if (cursor + 8 > dataEnd) return null
                resolvedUncompressed = le64(cd, cursor)
                cursor += 8
            }
            if (needC) {
                if (cursor + 8 > dataEnd) return null
                resolvedCompressed = le64(cd, cursor)
                cursor += 8
            }
            if (needO) {
                if (cursor + 8 > dataEnd) return null
                resolvedOffset = le64(cd, cursor)
                cursor += 8
            }
            if (needD) {
                if (cursor + 4 > dataEnd) return null
                if (le32u(cd, cursor) != 0L) return null
            }
            return ResolvedZip64Entry(
                compressedSize = resolvedCompressed,
                uncompressedSize = resolvedUncompressed,
                localHeaderOffset = resolvedOffset,
            )
        }
        pos = dataEnd
    }
    return null
}

private fun readStoredPayload(
    channel: FileChannel,
    dataOffset: Long,
    entry: ZipEntryDescriptor,
    maxBytes: Int,
): ByteArray? {
    if (entry.compressedSize != entry.uncompressedSize) return null
    if (entry.compressedSize > maxBytes.toLong()) return null
    val size = entry.compressedSize.toInt()
    val out = ByteArray(size)
    if (size > 0 && !readFullyExact(channel, dataOffset, out)) return null
    return out
}

private fun readDeflatedPayload(
    channel: FileChannel,
    dataOffset: Long,
    entry: ZipEntryDescriptor,
    maxBytes: Int,
): ByteArray? {
    val inflater = Inflater(true)
    return try {
        val inBuf = ByteArray(STREAM_BUFFER_BYTES)
        val outBuf = ByteArray(STREAM_BUFFER_BYTES)
        val initialCapacity = minOf(entry.uncompressedSize, 64L * 1024L).toInt().coerceAtLeast(0)
        val output = ByteArrayOutputStream(initialCapacity)

        var pos = dataOffset
        var remaining = entry.compressedSize
        var totalOut = 0L
        var dummyFed = false
        var zeroSpins = 0

        while (!inflater.finished()) {
            if (inflater.needsInput()) {
                if (remaining > 0L) {
                    val toRead = minOf(remaining, inBuf.size.toLong()).toInt()
                    if (!readFullyExact(channel, pos, inBuf, toRead)) return null
                    pos += toRead.toLong()
                    remaining -= toRead.toLong()
                    inflater.setInput(inBuf, 0, toRead)
                } else if (!dummyFed) {
                    dummyFed = true
                    inflater.setInput(ZERO_DUMMY_BYTE, 0, 1)
                } else {
                    return null
                }
            }

            val produced = inflater.inflate(outBuf)
            if (produced > 0) {
                zeroSpins = 0
                val nextTotal = totalOut + produced.toLong()
                if (nextTotal > maxBytes.toLong()) return null
                output.write(outBuf, 0, produced)
                totalOut = nextTotal
            } else if (inflater.finished()) {
                break
            } else if (inflater.needsDictionary()) {
                return null
            } else if (inflater.needsInput() && dummyFed) {
                return null
            } else {
                zeroSpins++
                if (zeroSpins > MAX_ZERO_INFLATE_SPINS) return null
            }
        }

        if (entry.uncompressedSize != totalOut) return null
        output.toByteArray()
    } catch (_: DataFormatException) {
        null
    } catch (_: IOException) {
        null
    } finally {
        inflater.end()
    }
}

private fun drainBounded(input: InputStream, scratch: ByteArray, remainingBudget: Long): Long? {
    if (remainingBudget < 0L) return null
    var total = 0L
    while (true) {
        val n = input.read(scratch)
        if (n < 0) return total
        if (n == 0) continue
        total += n.toLong()
        if (total > remainingBudget) return null
    }
}

private fun readBoundedBytes(input: InputStream, maxBytes: Int, scratch: ByteArray): ByteArray? {
    val output = ByteArrayOutputStream()
    var total = 0L
    while (true) {
        val n = input.read(scratch)
        if (n < 0) return output.toByteArray()
        if (n == 0) continue
        total += n.toLong()
        if (total > maxBytes.toLong()) return null
        output.write(scratch, 0, n)
    }
}

private fun isComicInfoEntryName(name: String): Boolean {
    val normalized = name.replace('\\', '/')
    if (isMacOsMetadataPath(normalized)) return false
    return normalized.substringAfterLast('/').equals(COMIC_INFO_ENTRY_NAME, ignoreCase = true)
}

private fun isMacOsMetadataPath(normalizedPath: String): Boolean =
    normalizedPath.equals(MACOSX_DIR_NAME, ignoreCase = true) ||
        normalizedPath.startsWith("$MACOSX_DIR_NAME/", ignoreCase = true) ||
        normalizedPath.contains("/$MACOSX_DIR_NAME/", ignoreCase = true)

private fun readFullyExact(channel: FileChannel, pos: Long, dst: ByteArray, length: Int = dst.size): Boolean {
    if (pos < 0L || length < 0 || length > dst.size) return false
    var currentPos = pos
    var offset = 0
    while (offset < length) {
        val read = channel.read(ByteBuffer.wrap(dst, offset, length - offset), currentPos)
        if (read <= 0) return false
        offset += read
        currentPos += read.toLong()
    }
    return true
}

private fun le16(b: ByteArray, i: Int): Int =
    (b[i].toInt() and 0xFF) or ((b[i + 1].toInt() and 0xFF) shl 8)

private fun le32(b: ByteArray, i: Int): Int =
    (b[i].toInt() and 0xFF) or
        ((b[i + 1].toInt() and 0xFF) shl 8) or
        ((b[i + 2].toInt() and 0xFF) shl 16) or
        ((b[i + 3].toInt() and 0xFF) shl 24)

private fun le32u(b: ByteArray, i: Int): Long = le32(b, i).toLong() and 0xFFFFFFFFL

private fun le64(b: ByteArray, i: Int): Long {
    var v = 0L
    for (k in 0 until 8) {
        v = v or ((b[i + k].toLong() and 0xFF) shl (8 * k))
    }
    return v
}

private val ZERO_DUMMY_BYTE = byteArrayOf(0)
