package com.cyanix.pixfold.data

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import androidx.activity.ComponentActivity
import com.cyanix.pixfold.domain.bench.SharedIncomingItem
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.util.UUID

private const val TAG = "ShareIntentParser"
private const val SHARED_IMPORTS_DIR = "shared_imports"
private const val DEFAULT_MAX_AGE_MILLIS = 24L * 60 * 60 * 1000L
private const val COPY_BUFFER_BYTES = 32 * 1024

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
            runCatching { child.deleteRecursively() }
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
): List<SharedIncomingItem> {
    val appContext = context.applicationContext ?: context
    val resolver = appContext.contentResolver
    cleanupStaleSharedImports(appContext.cacheDir)

    val batchDir = File(appContext.cacheDir, "$SHARED_IMPORTS_DIR/$batchId")
    if (!batchDir.exists() && !batchDir.mkdirs()) {
        Log.w(TAG, "无法创建分享暂存目录: ${batchDir.absolutePath}")
        return emptyList()
    }

    val result = ArrayList<SharedIncomingItem>(request.uris.size)
    request.uris.forEachIndexed { index, uri ->
        val staged = stageSingleUri(resolver, uri, request.mimeType, batchDir, index)
        if (staged != null) {
            result += staged
        }
    }
    return result
}

private fun stageSingleUri(
    resolver: ContentResolver,
    uri: Uri,
    fallbackMime: String?,
    batchDir: File,
    index: Int,
): SharedIncomingItem? = try {
    val queriedMeta = queryOpenableMeta(resolver, uri)
    val resolvedMime = resolver.getType(uri)?.takeIf { it.isNotBlank() } ?: fallbackMime
    val rawName = queriedMeta.displayName
        ?: uri.lastPathSegment?.substringAfterLast('/')
        ?: "shared_${index + 1}"
    val safeName = sanitizeFileName(rawName, index)
    val dest = uniqueDestination(batchDir, index, safeName)

    val copiedBytes = openStreamForUri(resolver, uri)?.use { input ->
        FileOutputStream(dest).use { output ->
            val buf = ByteArray(COPY_BUFFER_BYTES)
            var total = 0L
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                output.write(buf, 0, n)
                total += n
            }
            total
        }
    } ?: return null

    SharedIncomingItem(
        uri = Uri.fromFile(dest).toString(),
        displayName = safeName,
        mimeType = resolvedMime,
        sizeBytes = if (copiedBytes > 0L) copiedBytes else queriedMeta.sizeBytes,
    )
} catch (e: Exception) {
    Log.w(TAG, "暂存分享文件失败，已跳过: $uri", e)
    null
}

private data class OpenableMeta(val displayName: String?, val sizeBytes: Long)

private fun queryOpenableMeta(resolver: ContentResolver, uri: Uri): OpenableMeta {
    if (uri.scheme == ContentResolver.SCHEME_FILE) {
        val file = uri.path?.let(::File)
        return OpenableMeta(displayName = file?.name, sizeBytes = file?.length()?.coerceAtLeast(0L) ?: 0L)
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

private fun openStreamForUri(resolver: ContentResolver, uri: Uri): InputStream? =
    if (uri.scheme == ContentResolver.SCHEME_FILE) {
        uri.path?.let { FileInputStream(File(it)) }
    } else {
        resolver.openInputStream(uri)
    }

private fun sanitizeFileName(raw: String, index: Int): String {
    val leaf = raw.substringAfterLast('/').substringAfterLast('\\')
    val cleaned = leaf.replace(Regex("[\\u0000-\\u001F:*?\"<>|]"), "_").trim()
    return cleaned.ifBlank { "shared_${index + 1}" }
}

private fun uniqueDestination(batchDir: File, index: Int, safeName: String): File {
    val candidate = File(batchDir, safeName)
    if (!candidate.exists()) return candidate
    val dot = safeName.lastIndexOf('.')
    val base = if (dot > 0) safeName.substring(0, dot) else safeName
    val ext = if (dot > 0) safeName.substring(dot) else ""
    return File(batchDir, "${base}_$index$ext")
}
