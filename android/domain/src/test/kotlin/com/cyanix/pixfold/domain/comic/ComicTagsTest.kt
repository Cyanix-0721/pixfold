package com.cyanix.pixfold.domain.comic

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ComicTagsTest {

    @Test
    fun `parseTagsInput 按中英文逗号与换行拆分并去重保首例`() {
        val parsed = parseTagsInput(" 全彩, 短篇，  Color\ncolor\r\n  日常 ,  ")
        assertEquals(listOf("全彩", "短篇", "Color", "日常"), parsed)
    }

    @Test
    fun `normalizeTags 与 formatTagsXmlValue 规范化格式`() {
        val normalized = normalizeTags(listOf("  Full Color ", "", "full color", "汉化"))
        assertEquals(listOf("Full Color", "汉化"), normalized)
        assertEquals("Full Color, 汉化", formatTagsXmlValue(normalized))
    }

    @Test
    fun `mergeAppendedTags 在末尾去重追加`() {
        val merged = mergeAppendedTags(
            existing = listOf("全彩", "Short"),
            toAdd = listOf("short", "汉化", "全彩"),
        )
        assertEquals(listOf("全彩", "Short", "汉化"), merged)
    }

    @Test
    fun `parseTagsInput 对空串与纯空白返回空列表`() {
        assertEquals(emptyList(), parseTagsInput(""))
        assertEquals(emptyList(), parseTagsInput("   \r\n  "))
    }

    @Test
    fun `sameTagSet 忽略大小写但感知顺序`() {
        assertTrue(sameTagSet(listOf("Full", "短篇"), listOf("full", " 短篇 ")))
        assertFalse(sameTagSet(listOf("Full", "短篇"), listOf("短篇", "Full")))
        assertFalse(sameTagSet(listOf("Full"), listOf("Full", "短篇")))
    }
}
