package com.cyanix.pixfold.domain.source

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ImageFormatsTest {

    @Test
    fun `12 种支持的图片后缀均按大小写不敏感匹配`() {
        val expected = setOf(
            "jpg", "jpeg", "png", "webp", "gif", "bmp",
            "avif", "jxl", "tif", "tiff", "heic", "heif",
        )
        assertEquals(expected, SUPPORTED_IMAGE_EXTENSIONS)
        for (ext in expected) {
            assertTrue(isSupportedImageExtension("page.$ext"), "应支持 .$ext")
            assertTrue(isSupportedImageExtension("dir/PAGE.${ext.uppercase()}"), "应支持 .${ext.uppercase()}")
        }
    }

    @Test
    fun `拒绝隐藏文件 无后缀 末尾点 与非位图后缀`() {
        assertFalse(isSupportedImageExtension(".jpg"))
        assertFalse(isSupportedImageExtension("dir/.png"))
        assertFalse(isSupportedImageExtension("cover"))
        assertFalse(isSupportedImageExtension("cover."))
        assertFalse(isSupportedImageExtension("icon.svg"))
        assertFalse(isSupportedImageExtension("doc.pdf"))
        assertFalse(isSupportedImageExtension(""))
    }

    @Test
    fun `MIME 判定排除 SVG 与非图片类型`() {
        assertTrue(isSupportedImageMime("image/jpeg"))
        assertTrue(isSupportedImageMime("IMAGE/WEBP; charset=utf-8"))
        assertTrue(isSupportedImageMime("image/avif"))
        assertFalse(isSupportedImageMime("image/svg+xml"))
        assertFalse(isSupportedImageMime("image/svg+xml; charset=utf-8"))
        assertFalse(isSupportedImageMime("application/octet-stream"))
        assertFalse(isSupportedImageMime("text/plain"))
        assertFalse(isSupportedImageMime(null))
    }

    @Test
    fun `通用或空白 MIME 判定仅放行未知二进制类型`() {
        assertTrue(isGenericOrBlankMime(null))
        assertTrue(isGenericOrBlankMime(""))
        assertTrue(isGenericOrBlankMime("   "))
        assertTrue(isGenericOrBlankMime("*/*"))
        assertTrue(isGenericOrBlankMime("application/octet-stream"))
        assertTrue(isGenericOrBlankMime("application/octet-stream; charset=binary"))
        assertTrue(isGenericOrBlankMime("APPLICATION/BINARY"))
        assertFalse(isGenericOrBlankMime("text/plain"))
        assertFalse(isGenericOrBlankMime("video/mp4"))
        assertFalse(isGenericOrBlankMime("image/svg+xml"))
    }
}
