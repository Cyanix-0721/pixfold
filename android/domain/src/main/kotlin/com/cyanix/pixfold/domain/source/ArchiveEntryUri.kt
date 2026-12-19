package com.cyanix.pixfold.domain.source

/**
 * 归档（ZIP / CBZ）内部条目的只读引用（纯 Kotlin 值对象，零 Android 依赖）。
 */
data class ArchiveEntryRef(
    val archiveUri: String,
    val entryPath: String,
)

/**
 * 归档内部条目虚拟 URI 编解码（纯 Kotlin UTF-8 RFC3986 百分号编解码，不依赖 `android.net.Uri`）。
 *
 * 格式：`pixfold-archive://entry?archive=<RFC3986>&path=<RFC3986>`
 *
 * 仅保留 RFC3986 unreserved 字符（`A-Z a-z 0-9 - . _ ~`），空格编为 `%20`（不用 `+`），
 * 保证中文、日文、空格、`#`、`?`、`%`、`&`、`=`、`+`、`/`、`\` 均可无损往返。
 */
object ArchiveEntryUri {
    const val SCHEME: String = "pixfold-archive"
    private const val AUTHORITY_AND_QUERY: String = "//entry?"
    private const val PREFIX: String = "$SCHEME:$AUTHORITY_AND_QUERY"
    private const val PARAM_ARCHIVE: String = "archive"
    private const val PARAM_PATH: String = "path"
    private const val HEX_DIGITS: String = "0123456789ABCDEF"

    /** 按 `pixfold-archive:` 前缀判定（忽略大小写）。 */
    fun isArchiveEntryUri(uri: String?): Boolean =
        uri != null && uri.startsWith("$SCHEME:", ignoreCase = true)

    /** 构造归档条目 URI。 */
    fun encode(archiveUri: String, entryPath: String): String =
        "${PREFIX}${PARAM_ARCHIVE}=${percentEncodeUtf8(archiveUri)}&${PARAM_PATH}=${percentEncodeUtf8(entryPath)}"

    /** 便捷重载。 */
    fun encode(ref: ArchiveEntryRef): String = encode(ref.archiveUri, ref.entryPath)

    /**
     * 解析归档条目 URI；scheme 不符、结构非法、缺参数、重复参数、未知参数、空值或编码损坏时返回 `null`。
     */
    fun parse(uri: String?): ArchiveEntryRef? {
        if (uri == null || !isArchiveEntryUri(uri)) return null
        val afterScheme = uri.substring(SCHEME.length + 1)
        if (!afterScheme.startsWith(AUTHORITY_AND_QUERY, ignoreCase = true)) return null
        val query = afterScheme.substring(AUTHORITY_AND_QUERY.length)
        if (query.isEmpty() || '#' in query) return null

        var archive: String? = null
        var path: String? = null
        for (pair in query.split('&')) {
            val eqIndex = pair.indexOf('=')
            if (eqIndex <= 0) return null
            val key = pair.substring(0, eqIndex)
            val rawValue = pair.substring(eqIndex + 1)
            val decoded = percentDecodeUtf8(rawValue) ?: return null
            when (key) {
                PARAM_ARCHIVE -> {
                    if (archive != null) return null
                    archive = decoded
                }
                PARAM_PATH -> {
                    if (path != null) return null
                    path = decoded
                }
                else -> return null
            }
        }
        if (archive.isNullOrEmpty() || path.isNullOrEmpty()) return null
        return ArchiveEntryRef(archiveUri = archive, entryPath = path)
    }

    private fun percentEncodeUtf8(value: String): String {
        val bytes = value.encodeToByteArray()
        val sb = StringBuilder(bytes.size * 2)
        for (b in bytes) {
            val unsigned = b.toInt() and 0xFF
            if (isUnreserved(unsigned)) {
                sb.append(unsigned.toChar())
            } else {
                sb.append('%')
                sb.append(HEX_DIGITS[unsigned ushr 4])
                sb.append(HEX_DIGITS[unsigned and 0x0F])
            }
        }
        return sb.toString()
    }

    private fun percentDecodeUtf8(encoded: String): String? {
        val out = ByteArray(encoded.length)
        var outLen = 0
        var i = 0
        while (i < encoded.length) {
            val ch = encoded[i]
            when {
                ch == '%' -> {
                    if (i + 2 >= encoded.length) return null
                    val hi = hexValue(encoded[i + 1])
                    val lo = hexValue(encoded[i + 2])
                    if (hi < 0 || lo < 0) return null
                    out[outLen++] = ((hi shl 4) or lo).toByte()
                    i += 3
                }
                ch.code <= 0x7F -> {
                    out[outLen++] = ch.code.toByte()
                    i += 1
                }
                else -> return null
            }
        }
        return try {
            out.decodeToString(startIndex = 0, endIndex = outLen, throwOnInvalidSequence = true)
        } catch (_: CharacterCodingException) {
            null
        }
    }

    private fun isUnreserved(byte: Int): Boolean =
        byte in 'A'.code..'Z'.code ||
            byte in 'a'.code..'z'.code ||
            byte in '0'.code..'9'.code ||
            byte == '-'.code ||
            byte == '.'.code ||
            byte == '_'.code ||
            byte == '~'.code

    private fun hexValue(ch: Char): Int = when (ch) {
        in '0'..'9' -> ch - '0'
        in 'A'..'F' -> ch - 'A' + 10
        in 'a'..'f' -> ch - 'a' + 10
        else -> -1
    }
}
