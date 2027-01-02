package com.cyanix.pixfold.domain.source

/**
 * 全链路唯一的位图图片扩展名白名单（小写、不含点）。
 *
 * 归档探测、外部分享分类与 SAF 通用 MIME 兜底均引用本集合，避免多处漂移。
 */
val SUPPORTED_IMAGE_EXTENSIONS: Set<String> = setOf(
    "jpg", "jpeg", "png", "webp", "gif", "bmp",
    "avif", "jxl", "tif", "tiff", "heic", "heif",
)

private val GENERIC_BINARY_MIMES: Set<String> = setOf(
    "*/*",
    "application/octet-stream",
    "application/binary",
)

private fun normalizeMime(mimeType: String?): String =
    mimeType?.lowercase()?.substringBefore(';')?.trim().orEmpty()

/**
 * 判断文件名是否具有受支持的图片扩展名（大小写不敏感）。
 *
 * 拒绝隐藏文件（如 `.jpg`）、无扩展名及末尾空点（如 `cover.`）。
 */
fun isSupportedImageExtension(fileName: String): Boolean {
    val leaf = fileName.substringAfterLast('/').substringAfterLast('\\')
    val dotIndex = leaf.lastIndexOf('.')
    if (dotIndex <= 0 || dotIndex == leaf.lastIndex) return false
    return leaf.substring(dotIndex + 1).lowercase() in SUPPORTED_IMAGE_EXTENSIONS
}

/**
 * 判断 MIME 是否为受支持的位图图片类型（显式排除 `image/svg+xml`）。
 */
fun isSupportedImageMime(mimeType: String?): Boolean {
    val normalized = normalizeMime(mimeType)
    return normalized.startsWith("image/") && normalized != "image/svg+xml"
}

/**
 * 判断 MIME 是否为空白或无具体语义的通用二进制类型，供 SAF 扫描决定是否启用扩展名兜底。
 */
fun isGenericOrBlankMime(mimeType: String?): Boolean {
    val normalized = normalizeMime(mimeType)
    return normalized.isEmpty() || normalized in GENERIC_BINARY_MIMES
}
