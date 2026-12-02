package com.cyanix.pixfold.ui.library

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle

/**
 * 为 `ComicInfo.xml` 预览文本附加 M3 语义语法高亮样式。
 *
 * 严格保持原始字符逐位不变（`result.text == xml`），确保所有针对 `TAG_XML_PREVIEW`
 * 文本内容的校验与导出语义不受任何影响：
 * - `<?...?>` XML 声明与 `<!--...-->` 注释：`onSurfaceVariant`
 * - `<` / `>` / `</` / `/>` 与标签名：`primary` + `FontWeight.SemiBold`
 * - 属性名：`tertiary`
 * - 带引号的属性值（`"..."` / `'...'`）：`secondary`
 * - 元素正文：`onSurface`
 */
internal fun highlightComicInfoXml(xml: String, scheme: ColorScheme): AnnotatedString {
    if (xml.isEmpty()) return AnnotatedString("")

    val declStyle = SpanStyle(color = scheme.onSurfaceVariant)
    val tagStyle = SpanStyle(color = scheme.primary, fontWeight = FontWeight.SemiBold)
    val attrNameStyle = SpanStyle(color = scheme.tertiary)
    val attrValueStyle = SpanStyle(color = scheme.secondary)
    val textStyle = SpanStyle(color = scheme.onSurface)

    return buildAnnotatedString {
        var i = 0
        val n = xml.length
        while (i < n) {
            when {
                xml.startsWith("<?", i) -> {
                    val close = xml.indexOf("?>", i + 2)
                    val end = if (close >= 0) close + 2 else n
                    withStyle(declStyle) { append(xml, i, end) }
                    i = end
                }

                xml.startsWith("<!--", i) -> {
                    val close = xml.indexOf("-->", i + 4)
                    val end = if (close >= 0) close + 3 else n
                    withStyle(declStyle) { append(xml, i, end) }
                    i = end
                }

                xml[i] == '<' -> {
                    val start = i
                    i += if (i + 1 < n && xml[i + 1] == '/') 2 else 1
                    while (i < n && !xml[i].isWhitespace() && xml[i] != '>' && xml[i] != '/') {
                        i++
                    }
                    // 若标签名紧接 `>`（无属性），与开始符一起着色，减少冗余 span。
                    if (i < n && xml[i] == '>') {
                        i++
                        withStyle(tagStyle) { append(xml, start, i) }
                        continue
                    }
                    withStyle(tagStyle) { append(xml, start, i) }

                    while (i < n) {
                        val ch = xml[i]
                        when {
                            ch.isWhitespace() -> {
                                val wsStart = i
                                while (i < n && xml[i].isWhitespace()) i++
                                append(xml, wsStart, i)
                            }

                            xml.startsWith("/>", i) -> {
                                withStyle(tagStyle) { append(xml, i, i + 2) }
                                i += 2
                                break
                            }

                            ch == '>' -> {
                                withStyle(tagStyle) { append('>') }
                                i++
                                break
                            }

                            ch == '"' || ch == '\'' -> {
                                val quote = ch
                                val valStart = i
                                val close = xml.indexOf(quote, i + 1)
                                val end = if (close >= 0) close + 1 else n
                                withStyle(attrValueStyle) { append(xml, valStart, end) }
                                i = end
                            }

                            ch == '=' -> {
                                withStyle(declStyle) { append('=') }
                                i++
                            }

                            else -> {
                                val nameStart = i
                                while (
                                    i < n &&
                                    !xml[i].isWhitespace() &&
                                    xml[i] != '=' &&
                                    xml[i] != '>' &&
                                    xml[i] != '/' &&
                                    xml[i] != '"' &&
                                    xml[i] != '\''
                                ) {
                                    i++
                                }
                                if (i == nameStart) {
                                    append(xml[i])
                                    i++
                                } else {
                                    withStyle(attrNameStyle) { append(xml, nameStart, i) }
                                }
                            }
                        }
                    }
                }

                else -> {
                    val nextTag = xml.indexOf('<', i)
                    val end = if (nextTag >= 0) nextTag else n
                    withStyle(textStyle) { append(xml, i, end) }
                    i = end
                }
            }
        }
    }
}
