package com.cyanix.pixfold.domain.comic

import java.util.Locale

private val TAG_SPLIT_REGEX = Regex("[,，\\r\\n]+")

/**
 * 规范化标签列表：逐项去首尾空白、过滤空白项，并按 `lowercase(Locale.ROOT)`
 * 大小写不敏感去重，保留首次出现的大小写与原始顺序。
 */
fun normalizeTags(tags: List<String>): List<String> {
    val seen = HashSet<String>()
    val out = ArrayList<String>(tags.size)
    for (raw in tags) {
        val cleaned = raw.trim()
        if (cleaned.isEmpty()) continue
        val key = cleaned.lowercase(Locale.ROOT)
        if (seen.add(key)) {
            out += cleaned
        }
    }
    return out
}

/**
 * 将用户输入的标签字符串按英文逗号、中文逗号或换行拆分并规范化。
 */
fun parseTagsInput(raw: String): List<String> {
    if (raw.isBlank()) return emptyList()
    return normalizeTags(raw.split(TAG_SPLIT_REGEX))
}

/**
 * 将标签列表序列化为 `ComicInfo.xml` `<Tags>` 文本值（英文逗号 + 单空格分隔）。
 */
fun formatTagsXmlValue(tags: List<String>): String =
    normalizeTags(tags).joinToString(", ")

/**
 * 批量追加语义：保留 [existing] 顺序并在末尾去重追加 [toAdd]。
 */
fun mergeAppendedTags(existing: List<String>, toAdd: List<String>): List<String> =
    normalizeTags(existing + toAdd)

/**
 * 判断两份标签列表是否等效：规范化后忽略大小写、保留顺序语义。
 */
fun sameTagSet(a: List<String>, b: List<String>): Boolean {
    val left = normalizeTags(a).map { it.lowercase(Locale.ROOT) }
    val right = normalizeTags(b).map { it.lowercase(Locale.ROOT) }
    return left == right
}
