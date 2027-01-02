package com.cyanix.pixfold.domain.pack

/**
 * 判断 ZIP 条目名是否包含可被解压器解释成越界路径的形态。
 *
 * 与 Rust 核心 `validate_entry_path` 保持同一规则：反斜杠也按分隔符处理，
 * 拒绝绝对路径、盘符/冒号、`.`/`..` 分量与重复分隔符。单个末尾 `/` 允许，
 * 供输入里的目录条目使用；写入器会另行拒绝目录形状的页名。
 */
internal fun isUnsafeZipEntryPath(name: String): Boolean {
    if (name.isEmpty()) return false
    if (name[0] == '/' || name[0] == '\\' || ':' in name) return true

    var segmentStart = 0
    for (index in name.indices) {
        val current = name[index]
        if (current != '/' && current != '\\') continue
        if (segmentStart == index || isDotSegment(name, segmentStart, index)) return true
        if (index == name.lastIndex) {
            return current == '\\'
        }
        segmentStart = index + 1
    }
    return segmentStart == name.length ||
        isDotSegment(name, segmentStart, name.length)
}

private fun isDotSegment(name: String, start: Int, end: Int): Boolean {
    val length = end - start
    return (length == 1 && name[start] == '.') ||
        (length == 2 && name[start] == '.' && name[start + 1] == '.')
}
