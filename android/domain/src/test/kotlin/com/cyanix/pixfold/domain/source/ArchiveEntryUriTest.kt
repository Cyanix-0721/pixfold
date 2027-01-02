package com.cyanix.pixfold.domain.source

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ArchiveEntryUriTest {

    @Test
    fun `往返编解码支持中文日文空格及保留字符`() {
        val cases = listOf(
            ArchiveEntryRef(
                archiveUri = "content://com.android.externalstorage.documents/tree/primary%3A漫%20画/document/primary%3Atest%2F子産み島2%263.cbz",
                entryPath = "卷一 [DL版]/001 扉頁 #1?a=b&c=100%+x.jpg",
            ),
            ArchiveEntryRef(
                archiveUri = "content://tree/doc/folder with spaces/a#b?c=1&d=2%25.zip",
                entryPath = "サブフォルダ\\ページ 01 (high res).png",
            ),
            ArchiveEntryRef(
                archiveUri = "file:///tmp/中文目录/テスト.cbz",
                entryPath = "a/b/c/d+e=f&g~h-i_j.k.webp",
            ),
            ArchiveEntryRef(
                archiveUri = "content://doc/simple.zip",
                entryPath = "001.jpg",
            ),
        )

        for (expected in cases) {
            val encoded = ArchiveEntryUri.encode(expected.archiveUri, expected.entryPath)
            assertTrue(ArchiveEntryUri.isArchiveEntryUri(encoded), "encoded should match scheme: $encoded")
            assertTrue(encoded.startsWith("${ArchiveEntryUri.SCHEME}://"), "unexpected prefix: $encoded")
            // 空格必须编成 %20 而非 +
            assertFalse(' ' in encoded, "raw space leaked in $encoded")
            assertFalse('#' in encoded, "raw fragment leaked in $encoded")
            val parsed = ArchiveEntryUri.parse(encoded)
            assertNotNull(parsed, "parse failed for $encoded")
            assertEquals(expected, parsed)
        }
    }

    @Test
    fun `便捷重载与双参数 encode 结果一致`() {
        val ref = ArchiveEntryRef("content://doc/a.zip", "dir/01.jpg")
        assertEquals(ArchiveEntryUri.encode(ref.archiveUri, ref.entryPath), ArchiveEntryUri.encode(ref))
    }

    @Test
    fun `isArchiveEntryUri 识别协议前缀且大小写不敏感`() {
        assertTrue(ArchiveEntryUri.isArchiveEntryUri("pixfold-archive://entry?archive=a&path=b"))
        assertTrue(ArchiveEntryUri.isArchiveEntryUri("PIXFOLD-ARCHIVE://entry?archive=a&path=b"))
        assertFalse(ArchiveEntryUri.isArchiveEntryUri("content://doc/a.jpg"))
        assertFalse(ArchiveEntryUri.isArchiveEntryUri("file:///a.zip"))
        assertFalse(ArchiveEntryUri.isArchiveEntryUri(""))
        assertFalse(ArchiveEntryUri.isArchiveEntryUri(null))
    }

    @Test
    fun `非法 scheme 缺失参数 空值 或损坏百分号编码均返回 null`() {
        val invalid = listOf(
            null,
            "",
            "content://entry?archive=a&path=b",
            "pixfold-archive:foo",
            "pixfold-archive://other?archive=a&path=b",
            "pixfold-archive://entry?",
            "pixfold-archive://entry?archive=a",
            "pixfold-archive://entry?path=b",
            "pixfold-archive://entry?archive=&path=b",
            "pixfold-archive://entry?archive=a&path=",
            "pixfold-archive://entry?archive=a&archive=c&path=b",
            "pixfold-archive://entry?archive=a&path=b&extra=1",
            "pixfold-archive://entry?archive=a&path=b#frag",
            "pixfold-archive://entry?archive=%ZZ&path=b",
            "pixfold-archive://entry?archive=a&path=%2",
            "pixfold-archive://entry?archive=a&path=%C3%28",
            "pixfold-archive://entry?archive=中文&path=b",
            "pixfold-archive://entry?brokenpair",
        )
        for (raw in invalid) {
            assertNull(ArchiveEntryUri.parse(raw), "expected null for: $raw")
        }
    }

    @Test
    fun `小写十六进制百分号编码也能正常解码`() {
        val raw = "pixfold-archive://entry?archive=content%3a%2f%2fdoc%2fa.zip&path=%e5%8d%b7%201%2f01.jpg"
        assertEquals(
            ArchiveEntryRef(archiveUri = "content://doc/a.zip", entryPath = "卷 1/01.jpg"),
            ArchiveEntryUri.parse(raw),
        )
    }
}
