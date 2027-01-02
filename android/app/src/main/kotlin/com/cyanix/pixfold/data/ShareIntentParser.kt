package com.cyanix.pixfold.data

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Immutable
import com.cyanix.pixfold.data.saf.readZipCentralDirectory
import com.cyanix.pixfold.domain.bench.SharedIncomingItem
import com.cyanix.pixfold.domain.bench.SharedItemKind
import com.cyanix.pixfold.domain.bench.classifySharedItem
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.RandomAccessFile
import java.util.UUID
import java.util.concurrent.CancellationException

private const val TAG = "ShareIntentParser"
private const val SHARED_IMPORTS_DIR = "shared_imports"
private const val DEFAULT_MAX_AGE_MILLIS = 24L * 60 * 60 * 1000L
private const val COPY_BUFFER_BYTES = 256 * 1024
private const val PROGRESS_EMIT_MIN_BYTES = 2L * 1024L * 1024L
private const val PROGRESS_EMIT_MIN_NANOS = 60_000_000L

/** 分享文件拷贝至临时缓存期间的实时进度快照。 */
@Immutable
data class ShareStagingProgress(
    val sourceAppLabel: String?,
    val currentFileIndex: Int,
    val totalFiles: Int,
    val currentFileName: String,
    val copiedBytes: Long,
    val totalBytes: Long,
) {
    /** 已知总大小时返回 `[0f, 1f]` 进度比例；任一文件大小未知时返回 `null`（不确定态）。 */
    val fraction: Float?
        get() = if (totalBytes > 0L) {
            (copiedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
        } else {
            null
        }
}

/** 从系统分享 Intent 解析出的原始只读请求。 */
data class RawShareRequest(
    val uris: List<Uri>,
    val mimeType: String?,
    val sourceAppLabel: String?,
)

/**
 * 解析 `ACTION_SEND` / `ACTION_SEND_MULTIPLE` 分享请求。
 *
 * 严格使用 SDK 33+ 类型安全重载（本项目 minSdk = 36，禁用已废弃的 1 参 `getParcelableExtra`），
 * 并兼容仅写入 `clipData` 的分享来源。
 */
fun extractShareRequest(
    intent: Intent?,
    referrerPackage: String? = null,
    packageLabelOf: (String) -> String? = { null },
): RawShareRequest? {
    if (intent == null) return null
    val action = intent.action
    if (action != Intent.ACTION_SEND && action != Intent.ACTION_SEND_MULTIPLE) return null

    val collected = LinkedHashSet<Uri>()
    when (action) {
        Intent.ACTION_SEND -> {
            intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)?.let { collected += it }
        }
        Intent.ACTION_SEND_MULTIPLE -> {
            intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
                ?.forEach { if (it != null) collected += it }
        }
    }
    intent.clipData?.let { clip ->
        for (i in 0 until clip.itemCount) {
            clip.getItemAt(i)?.uri?.let { collected += it }
        }
    }
    if (collected.isEmpty()) return null

    val sourceLabel = referrerPackage
        ?.takeIf { it.isNotBlank() }
        ?.let { pkg -> runCatching { packageLabelOf(pkg) }.getOrNull() }
        ?.trim()
        ?.takeIf { it.isNotEmpty() }

    return RawShareRequest(
        uris = collected.toList(),
        mimeType = intent.type,
        sourceAppLabel = sourceLabel,
    )
}

/** 消费后清空 Intent 上的分享动作与流参数，避免旋转或重建时重复导入。 */
fun clearShareIntentExtras(intent: Intent) {
    intent.action = null
    intent.removeExtra(Intent.EXTRA_STREAM)
    intent.clipData = null
}

/** 安全解析发起分享的调用方包名（`android-app://` 或 `http(s)` referrer）。 */
fun resolveReferrerPackage(activity: ComponentActivity): String? {
    val referrer = activity.referrer ?: return null
    return if (referrer.scheme == "android-app") {
        referrer.host?.takeIf { it.isNotBlank() }
    } else {
        null
    }
}

/** 按包名解析可读应用名称；查不到时返回 `null`，绝不抛出。 */
fun resolveAppLabel(context: Context, packageName: String): String? = try {
    val pm = context.packageManager
    val appInfo = pm.getApplicationInfo(packageName, PackageManager.ApplicationInfoFlags.of(0L))
    pm.getApplicationLabel(appInfo).toString().takeIf { it.isNotBlank() }
} catch (_: Exception) {
    null
}

/** `cacheDir/shared_imports/` 暂存目录的统计结果。 */
data class SharedImportsCacheStats(
    val fileCount: Int,
    val totalBytes: Long,
) {
    val isEmpty: Boolean get() = fileCount == 0 && totalBytes == 0L
}

/** 统计 `cacheDir/shared_imports/` 下所有普通文件的数量与字节总和。 */
fun measureSharedImportsCache(cacheDir: File): SharedImportsCacheStats {
    val root = File(cacheDir, SHARED_IMPORTS_DIR)
    if (!root.exists() || !root.isDirectory) return SharedImportsCacheStats(0, 0L)
    var count = 0
    var bytes = 0L
    root.walkTopDown()
        .filter { it.isFile }
        .forEach { file ->
            count += 1
            bytes += file.length().coerceAtLeast(0L)
        }
    return SharedImportsCacheStats(fileCount = count, totalBytes = bytes)
}

/** 手动清空 `cacheDir/shared_imports/` 下所有临时分享副本，返回实际释放的文件数与字节数。 */
fun clearAllSharedImports(cacheDir: File): SharedImportsCacheStats {
    val before = measureSharedImportsCache(cacheDir)
    val root = File(cacheDir, SHARED_IMPORTS_DIR)
    if (root.exists() && root.isDirectory) {
        val children = root.listFiles() ?: emptyArray()
        for (child in children) {
            val _ = runCatching { child.deleteRecursively() }
        }
    }
    val after = measureSharedImportsCache(cacheDir)
    return SharedImportsCacheStats(
        fileCount = (before.fileCount - after.fileCount).coerceAtLeast(0),
        totalBytes = (before.totalBytes - after.totalBytes).coerceAtLeast(0L),
    )
}

/** 尽力清理超过 [maxAgeMillis] 的临时分享副本目录。 */
fun cleanupStaleSharedImports(
    cacheDir: File,
    nowEpochMillis: Long = System.currentTimeMillis(),
    maxAgeMillis: Long = DEFAULT_MAX_AGE_MILLIS,
) {
    val root = File(cacheDir, SHARED_IMPORTS_DIR)
    if (!root.exists() || !root.isDirectory) return
    val children = root.listFiles() ?: return
    for (child in children) {
        if (nowEpochMillis - child.lastModified() > maxAgeMillis) {
            val _ = runCatching { child.deleteRecursively() }
        }
    }
}

/**
 * 将分享得到的临时只读 URI 拷贝至应用缓存目录 `cacheDir/shared_imports/<batchId>/`。
 *
 * 这样在重组、切页与后台探针期间不再依赖系统一次性的 `FLAG_GRANT_READ_URI_PERMISSION`，
 * 同时返回 `file://` URI 供 `SafArchiveReader` / `SafPageBytes` / `Coil` 直接只读访问。
 */
fun stageSharedRequestToCache(
    context: Context,
    request: RawShareRequest,
    batchId: String = UUID.randomUUID().toString(),
    isCancelled: () -> Boolean = { false },
    onProgress: (ShareStagingProgress) -> Unit = {},
    cleanOnLaunch: Boolean = true,
    limitMb: Int? = null,
    skipRepackStage: Boolean = false,
): List<SharedIncomingItem> {
    if (isCancelled()) return emptyList()
    val appContext = context.applicationContext ?: context
    val resolver = appContext.contentResolver
    applyDiskCachePolicy(
        cacheDir = appContext.cacheDir,
        cleanOnLaunch = cleanOnLaunch,
        limitMb = limitMb,
        isAppLaunch = false,
        protectedShareBatchIds = setOf(batchId),
        skipRepackStage = skipRepackStage,
    )

    val batchDir = File(appContext.cacheDir, "$SHARED_IMPORTS_DIR/$batchId")
    if (!batchDir.exists() && !batchDir.mkdirs()) {
        Log.w(TAG, "无法创建分享暂存目录: ${batchDir.absolutePath}")
        return emptyList()
    }

    val totalFiles = request.uris.size
    val preQueries: List<OpenableMeta?> = request.uris.map { uri ->
        if (uri.scheme == ContentResolver.SCHEME_FILE) {
            val rawFile = uri.path?.let(::File)
            if (rawFile == null || isAppPrivateFile(appContext, rawFile)) null
            else queryOpenableMeta(appContext, resolver, uri)
        } else {
            queryOpenableMeta(appContext, resolver, uri)
        }
    }
    val safeNames: List<String> = request.uris.mapIndexed { index, uri ->
        val rawName = preQueries[index]?.displayName
            ?: uri.lastPathSegment?.substringAfterLast('/')
            ?: "shared_${index + 1}"
        sanitizeFileName(rawName, index)
    }
    val totalBytes = if (preQueries.isNotEmpty() && preQueries.all { it != null && it.sizeBytes > 0L }) {
        preQueries.sumOf { requireNotNull(it).sizeBytes }
    } else {
        0L
    }

    if (totalFiles > 0) {
        onProgress(
            ShareStagingProgress(
                sourceAppLabel = request.sourceAppLabel,
                currentFileIndex = 1,
                totalFiles = totalFiles,
                currentFileName = safeNames[0],
                copiedBytes = 0L,
                totalBytes = totalBytes,
            ),
        )
    }

    val result = ArrayList<SharedIncomingItem>(totalFiles)
    var completedBytesBeforeCurrent = 0L
    try {
        request.uris.forEachIndexed { index, uri ->
            if (isCancelled()) {
                val _ = runCatching { batchDir.deleteRecursively() }
                return emptyList()
            }
            val meta = preQueries[index]
            val safeName = safeNames[index]
            if (index > 0) {
                onProgress(
                    ShareStagingProgress(
                        sourceAppLabel = request.sourceAppLabel,
                        currentFileIndex = index + 1,
                        totalFiles = totalFiles,
                        currentFileName = safeName,
                        copiedBytes = completedBytesBeforeCurrent,
                        totalBytes = totalBytes,
                    ),
                )
            }
            var lastEmittedBytes = 0L
            var lastEmittedNanos = System.nanoTime()
            val staged = if (meta == null) {
                null
            } else {
                stageSingleUri(
                    appContext = appContext,
                    resolver = resolver,
                    uri = uri,
                    fallbackMime = request.mimeType,
                    queriedMeta = meta,
                    safeName = safeName,
                    batchDir = batchDir,
                    isCancelled = isCancelled,
                    onBytesCopied = { fileCopiedBytes ->
                        val now = System.nanoTime()
                        if (fileCopiedBytes - lastEmittedBytes >= PROGRESS_EMIT_MIN_BYTES ||
                            now - lastEmittedNanos >= PROGRESS_EMIT_MIN_NANOS
                        ) {
                            lastEmittedBytes = fileCopiedBytes
                            lastEmittedNanos = now
                            onProgress(
                                ShareStagingProgress(
                                    sourceAppLabel = request.sourceAppLabel,
                                    currentFileIndex = index + 1,
                                    totalFiles = totalFiles,
                                    currentFileName = safeName,
                                    copiedBytes = completedBytesBeforeCurrent + fileCopiedBytes,
                                    totalBytes = totalBytes,
                                ),
                            )
                        }
                    },
                )
            }
            if (isCancelled()) {
                val _ = runCatching { batchDir.deleteRecursively() }
                return emptyList()
            }
            if (staged != null) {
                result += staged
                completedBytesBeforeCurrent += staged.sizeBytes.coerceAtLeast(0L)
                onProgress(
                    ShareStagingProgress(
                        sourceAppLabel = request.sourceAppLabel,
                        currentFileIndex = index + 1,
                        totalFiles = totalFiles,
                        currentFileName = safeName,
                        copiedBytes = completedBytesBeforeCurrent,
                        totalBytes = totalBytes,
                    ),
                )
            }
        }
    } catch (e: CancellationException) {
        val _ = runCatching { batchDir.deleteRecursively() }
        throw e
    }
    applyDiskCachePolicy(
        cacheDir = appContext.cacheDir,
        cleanOnLaunch = cleanOnLaunch,
        limitMb = limitMb,
        isAppLaunch = false,
        protectedShareBatchIds = setOf(batchId),
        skipRepackStage = skipRepackStage,
    )
    return result
}

internal fun isAppPrivateFile(context: Context, file: File): Boolean {
    val target = runCatching { file.canonicalFile }.getOrElse { file.absoluteFile }
    val roots = buildList {
        context.filesDir?.let(::add)
        context.cacheDir?.let(::add)
        context.noBackupFilesDir?.let(::add)
        context.codeCacheDir?.let(::add)
        context.applicationInfo?.dataDir?.takeIf { it.isNotBlank() }?.let { add(File(it)) }
    }
    return roots.any { rawRoot ->
        val root = runCatching { rawRoot.canonicalFile }.getOrElse { rawRoot.absoluteFile }
        target == root || target.path.startsWith(root.path + File.separator)
    }
}

private fun stageSingleUri(
    appContext: Context,
    resolver: ContentResolver,
    uri: Uri,
    fallbackMime: String?,
    queriedMeta: OpenableMeta,
    safeName: String,
    batchDir: File,
    isCancelled: () -> Boolean,
    onBytesCopied: (Long) -> Unit,
): SharedIncomingItem? = try {
    if (uri.scheme == ContentResolver.SCHEME_FILE) {
        val rawFile = uri.path?.let(::File) ?: return null
        if (isAppPrivateFile(appContext, rawFile)) {
            Log.w(TAG, "拒绝读取应用私有目录 file:// URI: $uri")
            return null
        }
    }
    val resolvedMime = resolver.getType(uri)?.takeIf { it.isNotBlank() } ?: fallbackMime
    val dest = uniqueDestination(batchDir, safeName)

    val copiedBytes = try {
        openStreamForUri(appContext, resolver, uri)?.use { input ->
            FileOutputStream(dest).use { output ->
                val buf = ByteArray(COPY_BUFFER_BYTES)
                var total = 0L
                while (true) {
                    if (isCancelled()) {
                        val _ = runCatching { dest.delete() }
                        return null
                    }
                    val n = input.read(buf)
                    if (n < 0) break
                    output.write(buf, 0, n)
                    total += n
                    onBytesCopied(total)
                }
                total
            }
        } ?: return null
    } catch (e: CancellationException) {
        val _ = runCatching { dest.delete() }
        throw e
    } catch (t: Throwable) {
        val _ = runCatching { dest.delete() }
        throw t
    }

    val effectiveMime = if (classifySharedItem(safeName, resolvedMime) == SharedItemKind.Unsupported) {
        sniffFallbackMime(dest) ?: resolvedMime
    } else {
        resolvedMime
    }

    SharedIncomingItem(
        uri = Uri.fromFile(dest).toString(),
        displayName = safeName,
        mimeType = effectiveMime,
        sizeBytes = if (copiedBytes > 0L) copiedBytes else queriedMeta.sizeBytes,
    )
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    Log.w(TAG, "暂存分享文件失败，已跳过: $uri", e)
    null
}

private data class OpenableMeta(val displayName: String?, val sizeBytes: Long)

private fun queryOpenableMeta(appContext: Context, resolver: ContentResolver, uri: Uri): OpenableMeta {
    if (uri.scheme == ContentResolver.SCHEME_FILE) {
        val file = uri.path?.let(::File) ?: return OpenableMeta(null, 0L)
        if (isAppPrivateFile(appContext, file)) return OpenableMeta(null, 0L)
        return OpenableMeta(displayName = file.name, sizeBytes = file.length().coerceAtLeast(0L))
    }
    return try {
        resolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
            null,
            null,
            null,
        )?.use { cursor ->
            if (!cursor.moveToFirst()) return OpenableMeta(null, 0L)
            val name = cursor.getString(0)?.takeIf { it.isNotBlank() }
            val size = if (!cursor.isNull(1)) cursor.getLong(1).coerceAtLeast(0L) else 0L
            OpenableMeta(displayName = name, sizeBytes = size)
        } ?: OpenableMeta(null, 0L)
    } catch (_: Exception) {
        OpenableMeta(null, 0L)
    }
}

/**
 * 当分享文件缺少有效扩展名且 MIME 过于宽泛时，按文件头魔数兜底识别归档或常见图片类型。
 */
internal fun sniffFallbackMime(file: File): String? = runCatching {
    if (!file.isFile) return null
    val header = ByteArray(32)
    val len = FileInputStream(file).use { input ->
        var offset = 0
        while (offset < header.size) {
            val read = input.read(header, offset, header.size - offset)
            if (read <= 0) break
            offset += read
        }
        offset
    }
    when {
        len >= 4 && header[0] == 0x50.toByte() && header[1] == 0x4B.toByte() &&
            ((header[2] == 0x03.toByte() && header[3] == 0x04.toByte()) ||
                (header[2] == 0x05.toByte() && header[3] == 0x06.toByte())) -> {
            val index = RandomAccessFile(file, "r").use { raf ->
                readZipCentralDirectory(raf.channel, raf.length())
            } ?: return null
            if (index.hasComicInfo) "application/vnd.comicbook+zip" else "application/zip"
        }
        len >= 8 &&
            header[0] == 0x89.toByte() && header[1] == 0x50.toByte() &&
            header[2] == 0x4E.toByte() && header[3] == 0x47.toByte() &&
            header[4] == 0x0D.toByte() && header[5] == 0x0A.toByte() &&
            header[6] == 0x1A.toByte() && header[7] == 0x0A.toByte() -> "image/png"
        len >= 3 &&
            header[0] == 0xFF.toByte() && header[1] == 0xD8.toByte() &&
            header[2] == 0xFF.toByte() -> "image/jpeg"
        len >= 6 &&
            header[0] == 'G'.code.toByte() && header[1] == 'I'.code.toByte() &&
            header[2] == 'F'.code.toByte() && header[3] == '8'.code.toByte() &&
            (header[4] == '7'.code.toByte() || header[4] == '9'.code.toByte()) &&
            header[5] == 'a'.code.toByte() -> "image/gif"
        len >= 12 &&
            header[0] == 'R'.code.toByte() && header[1] == 'I'.code.toByte() &&
            header[2] == 'F'.code.toByte() && header[3] == 'F'.code.toByte() &&
            header[8] == 'W'.code.toByte() && header[9] == 'E'.code.toByte() &&
            header[10] == 'B'.code.toByte() && header[11] == 'P'.code.toByte() -> "image/webp"
        len >= 2 && header[0] == 'B'.code.toByte() && header[1] == 'M'.code.toByte() -> "image/bmp"
        len >= 4 && (
            (header[0] == 0x49.toByte() && header[1] == 0x49.toByte() &&
                header[2] == 0x2A.toByte() && header[3] == 0x00.toByte()) ||
                (header[0] == 0x4D.toByte() && header[1] == 0x4D.toByte() &&
                    header[2] == 0x00.toByte() && header[3] == 0x2A.toByte())
            ) -> "image/tiff"
        len >= 2 && header[0] == 0xFF.toByte() && header[1] == 0x0A.toByte() -> "image/jxl"
        len >= 12 &&
            header[0] == 0x00.toByte() && header[1] == 0x00.toByte() &&
            header[2] == 0x00.toByte() && header[3] == 0x0C.toByte() &&
            header[4] == 0x4A.toByte() && header[5] == 0x58.toByte() &&
            header[6] == 0x4C.toByte() && header[7] == 0x20.toByte() &&
            header[8] == 0x0D.toByte() && header[9] == 0x0A.toByte() &&
            header[10] == 0x87.toByte() && header[11] == 0x0A.toByte() -> "image/jxl"
        len >= 12 &&
            header[4] == 'f'.code.toByte() && header[5] == 't'.code.toByte() &&
            header[6] == 'y'.code.toByte() && header[7] == 'p'.code.toByte() -> sniffIsoBmffBrandMime(header, len)
        else -> null
    }
}.getOrNull()

private fun sniffIsoBmffBrandMime(header: ByteArray, len: Int): String? {
    val brands = HashSet<String>()
    brands += String(header, 8, 4, Charsets.US_ASCII).lowercase()
    var pos = 16
    while (pos + 4 <= len) {
        brands += String(header, pos, 4, Charsets.US_ASCII).lowercase()
        pos += 4
    }
    return when {
        "avif" in brands || "avis" in brands -> "image/avif"
        "heic" in brands || "heix" in brands || "hevc" in brands || "hevx" in brands -> "image/heic"
        "heif" in brands || "heim" in brands || "heis" in brands || "mif1" in brands || "msf1" in brands -> "image/heif"
        else -> null
    }
}

private fun openStreamForUri(appContext: Context, resolver: ContentResolver, uri: Uri): InputStream? =
    if (uri.scheme == ContentResolver.SCHEME_FILE) {
        val file = uri.path?.let(::File) ?: return null
        if (isAppPrivateFile(appContext, file)) {
            Log.w(TAG, "拒绝打开应用私有目录 file:// URI: $uri")
            null
        } else {
            FileInputStream(file)
        }
    } else {
        resolver.openInputStream(uri)
    }

private fun sanitizeFileName(raw: String, index: Int): String {
    val leaf = raw.substringAfterLast('/').substringAfterLast('\\')
    val cleaned = leaf.replace(Regex("[\\u0000-\\u001F:*?\"<>|]"), "_").trim()
    return if (cleaned.isBlank() || cleaned == "." || cleaned == "..") "shared_${index + 1}" else cleaned
}

private fun uniqueDestination(batchDir: File, safeName: String): File {
    val initial = File(batchDir, safeName)
    if (!initial.exists()) return initial
    val dot = safeName.lastIndexOf('.')
    val base = if (dot > 0) safeName.substring(0, dot) else safeName
    val ext = if (dot > 0) safeName.substring(dot) else ""
    var suffix = 2
    while (true) {
        val candidate = File(batchDir, "${base}_$suffix$ext")
        if (!candidate.exists()) return candidate
        suffix++
    }
}
