package com.cyanix.pixfold.nativebridge

import com.cyanix.pixfold.domain.pack.CbzPageEntry
import com.cyanix.pixfold.domain.pack.CancelledSignal
import com.cyanix.pixfold.domain.pack.KotlinCbzCodec
import com.cyanix.pixfold.domain.pack.NotAZipException
import com.cyanix.pixfold.domain.pack.SpillSlot
import com.cyanix.pixfold.domain.pack.SpillStore
import com.cyanix.pixfold.domain.pack.streamingPageByteSource
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.zip.Deflater
import java.util.zip.DeflaterOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * **契约测试**：同一组断言，对 [KotlinCbzCodec] 与 [NativeCbzCodec] 各跑一遍。
 *
 * ## 为什么必须有这一层
 *
 * 迁移的验收判据是「现有 Kotlin 测试原样通过」。但那些测试默认跑的是 Kotlin 实现
 * （`CbzCodecRegistry` 未注入时回退到 `KotlinCbzCodec`）—— 它们证明的是「Kotlin 实现没被改坏」，
 * **不是**「Rust 实现和 Kotlin 实现等价」。
 *
 * 这里把两份实现放在同一组输入上：输出**逐字节**比较，异常类型也比。
 * 逐字节比较之所以能成立：Rust 侧按 JDK 的 ZipOutputStream 布局复刻（见 `tests/golden.rs`）。
 *
 * ## 为什么跑在 app 模块而不是 domain
 *
 * `NativeCbzCodec` 在 app 模块（它依赖 JNI，属于平台层）。domain 是纯 JVM 模块，
 * `AdapterBoundaryTest` 守着它不能引 Android/平台的东西。
 *
 * 这个测试不依赖 Robolectric：它只用 JDK 的 zip 类与两个实现。
 */
// Robolectric：**必须**与其它 Robolectric 测试共用一个沙箱 classloader。
// 踩过：普通 JUnit 测试在 Gradle worker 的 classloader 里，而 `.dll` 已被 Robolectric
// 的沙箱加载过 ⇒ `System.loadLibrary` 报「already loaded in another classloader」
// ⇒ `PixFoldNative.isAvailable` 为 false ⇒ 全部用例挂。
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CbzCodecContractTest {

    /** 每个用例都拿这两个实现跑同一份输入。 */
    private val implementations: List<Pair<String, com.cyanix.pixfold.domain.pack.CbzCodec>> = listOf(
        "kotlin" to KotlinCbzCodec,
        "rust" to NativeCbzCodec,
    )

    // ---------------- 前置：Rust 库确实加载上了 ----------------

    @Test
    fun `the native library is loaded on this jvm host`() {
        assertTrue(
            PixFoldNative.isAvailable,
            "JVM 单测宿主上应当能加载 host 版 pixfold_core.dll（java.library.path 由 Gradle 设）",
        )
    }

    // ---------------- writeStreaming ----------------

    private fun writeVia(
        codec: com.cyanix.pixfold.domain.pack.CbzCodec,
        xml: String,
        pages: List<CbzPageEntry>,
        payload: Map<String, ByteArray>,
        time: Long = 1_700_000_000_000L,
        onPage: (Int, Int) -> Unit = { _, _ -> },
    ): ByteArray {
        val out = ByteArrayOutputStream()
        val source = streamingPageByteSource { id -> payload[id]?.inputStream() }
        codec.writeStreaming(xml, pages, source, out, time, onPage)
        return out.toByteArray()
    }

    @Test
    fun `writeStreaming output is byte identical between kotlin and rust`() {
        val xml = "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<ComicInfo />\n"
        val pages = listOf(CbzPageEntry("p1", "001.jpg"), CbzPageEntry("p2", "002.jpg"))
        val payload = mapOf("p1" to "A".toByteArray(), "p2" to "BB".toByteArray())

        val outputs = implementations.map { (name, codec) ->
            name to writeVia(codec, xml, pages, payload)
        }
        assertContentEquals(
            outputs[0].second,
            outputs[1].second,
            "Kotlin 与 Rust 的 writeStreaming 输出必须逐字节相同（差在哪条就说明哪条没对齐）",
        )
    }

    @Test
    fun `writeStreaming handles non ascii page names the same way`() {
        val xml = "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<Title>进击的巨人</Title>\n"
        val pages = listOf(CbzPageEntry("p1", "封面.jpg"))
        val payload = mapOf("p1" to "x".toByteArray())
        val outputs = implementations.map { (_, codec) -> writeVia(codec, xml, pages, payload) }
        assertContentEquals(outputs[0], outputs[1])
    }

    @Test
    fun `writeStreaming preserves supplementary unicode across the JNI boundary`() {
        val supplementary = "\uD83D\uDE00\uD840\uDC00"
        val xml = "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<Title>$supplementary</Title>\n"
        val pages = listOf(
            CbzPageEntry(
                itemId = "p-$supplementary",
                fileName = "001-$supplementary.jpg",
            ),
        )
        val payload = mapOf(pages.single().itemId to "A".toByteArray())
        val outputs = implementations.map { (_, codec) -> writeVia(codec, xml, pages, payload) }
        assertContentEquals(
            outputs[0],
            outputs[1],
            "Kotlin 与 Rust 必须逐字节保留 XML、itemId 与文件名里的补充平面字符",
        )
    }

    @Test
    fun `writeStreaming matches JDK DOS time wrap after 2107`() {
        val pages = listOf(CbzPageEntry("p1", "001.jpg"))
        val payload = mapOf("p1" to "A".toByteArray())
        val timeIn2108 = 4_370_544_000_000L
        val outputs = implementations.map { (_, codec) ->
            writeVia(codec, "<ComicInfo />", pages, payload, time = timeIn2108)
        }
        assertContentEquals(
            outputs[0],
            outputs[1],
            "2108 年时间必须与 JDK 的 7 位年份截断一致，不能钳到 2107",
        )
    }

    @Test
    fun `writeStreaming matches JDK extended timestamp before 1980`() {
        val pages = listOf(CbzPageEntry("p1", "001.jpg"))
        val payload = mapOf("p1" to "A".toByteArray())
        val outputs = implementations.map { (_, codec) ->
            writeVia(codec, "<ComicInfo />", pages, payload, time = 86_400_000L)
        }
        assertContentEquals(
            outputs[0],
            outputs[1],
            "1980 年前的 EXTT 扩展时间字段必须与 JDK 逐字节一致",
        )
    }

    @Test
    fun `writeStreaming rejects a page name over 16 bits before writing anything`() {
        val pages = listOf(CbzPageEntry("p1", "a".repeat(65536)))
        for ((name, codec) in implementations) {
            var opened = 0
            val out = ByteArrayOutputStream()
            val source = streamingPageByteSource {
                opened += 1
                ByteArray(0).inputStream()
            }
            assertFailsWith<IllegalArgumentException>("$name 应拒绝超长条目名") {
                codec.writeStreaming(
                    "<ComicInfo />",
                    pages,
                    source,
                    out,
                    1_700_000_000_000L,
                    { _, _ -> },
                )
            }
            assertEquals(0, out.size(), "$name 拒绝超长名称时不得写任何字节")
            assertEquals(0, opened, "$name 拒绝超长名称时不得打开页流")
        }
    }

    @Test
    fun `writeStreaming rejects empty and directory shaped page names in both implementations`() {
        for (pageName in listOf("", "pages/")) {
            val pages = listOf(CbzPageEntry("p1", pageName))
            for ((name, codec) in implementations) {
                var opened = 0
                val out = ByteArrayOutputStream()
                val source = streamingPageByteSource {
                    opened += 1
                    ByteArray(0).inputStream()
                }
                val ex = assertFailsWith<IllegalArgumentException>(
                    "$name 应拒绝非法条目名 '$pageName'",
                ) {
                    codec.writeStreaming(
                        "<ComicInfo />",
                        pages,
                        source,
                        out,
                        1_700_000_000_000L,
                        { _, _ -> },
                    )
                }
                assertTrue(
                    "条目名" in ex.message.orEmpty(),
                    "$name 的报错应点明条目名，实际 ${ex.message}",
                )
                assertEquals(0, out.size(), "$name 拒绝非法名称时不得写任何字节")
                assertEquals(0, opened, "$name 拒绝非法名称时不得打开页流")
            }
        }
    }

    @Test
    fun `writeStreaming uses Zip64 EOCD at exactly 65535 entries in both implementations`() {
        val pages = List(65534) { CbzPageEntry("p$it", "$it.jpg") }
        val source = streamingPageByteSource { ByteArray(0).inputStream() }
        val outputs = implementations.map { (_, codec) ->
            val out = ByteArrayOutputStream()
            codec.writeStreaming(
                "<ComicInfo />",
                pages,
                source,
                out,
                1_700_000_000_000L,
                { _, _ -> },
            )
            out.toByteArray()
        }
        assertContentEquals(
            outputs[0],
            outputs[1],
            "恰好 65535 条目时 Kotlin 与 Rust 都必须写 Zip64 EOCD",
        )
    }

    @Test
    fun `writeStreaming rejects duplicate names with the same exception type`() {
        val cases = listOf(
            listOf(CbzPageEntry("p1", "ComicInfo.xml")) to "ComicInfo.xml",
            listOf(CbzPageEntry("p1", "001.jpg"), CbzPageEntry("p2", "001.jpg")) to "001.jpg",
        )
        val payload = mapOf("p1" to "A".toByteArray(), "p2" to "B".toByteArray())
        for ((pages, duplicateName) in cases) {
            for ((name, codec) in implementations) {
                var opened = 0
                val out = ByteArrayOutputStream()
                val source = streamingPageByteSource {
                    opened += 1
                    payload[it]?.inputStream() ?: ByteArrayInputStream(ByteArray(0))
                }
                val ex = assertFailsWith<ZipException>("$name 应拒绝重名条目 $duplicateName") {
                    codec.writeStreaming(
                        "<ComicInfo />",
                        pages,
                        source,
                        out,
                        1_700_000_000_000L,
                        { _, _ -> },
                    )
                }
                assertTrue(
                    "duplicate entry: $duplicateName" in ex.message.orEmpty(),
                    "$name 的重名报错应点明条目，实际 ${ex.message}",
                )
                assertEquals(0, out.size(), "$name 重名时不得先写任何字节")
                assertEquals(0, opened, "$name 重名时不得打开页流")
            }
        }
    }

    @Test
    fun `writeStreaming rejects unsafe page paths before writing anything in both implementations`() {
        for (unsafeName in listOf(
            "/absolute.jpg",
            "../escape.jpg",
            "pages/../../escape.jpg",
            "..\\escape.jpg",
            "C:\\escape.jpg",
            "C:escape.jpg",
            "pages\\..\\escape.jpg",
            "a/./b.jpg",
            "a//b.jpg",
            "./a.jpg",
            "a/.",
            "a\\",
            "\\\\server\\share\\escape.jpg",
        )) {
            val pages = listOf(CbzPageEntry("p1", "001.jpg"), CbzPageEntry("p2", unsafeName))
            for ((name, codec) in implementations) {
                var opened = 0
                val out = ByteArrayOutputStream()
                val source = streamingPageByteSource {
                    opened += 1
                    ByteArrayInputStream("A".toByteArray())
                }
                val ex = assertFailsWith<ZipException>(
                    "$name 应拒绝不安全条目路径 '$unsafeName'",
                ) {
                    codec.writeStreaming(
                        "<ComicInfo />",
                        pages,
                        source,
                        out,
                        1_700_000_000_000L,
                        { _, _ -> },
                    )
                }
                assertTrue(
                    "Invalid zip entry path" in ex.message.orEmpty(),
                    "$name 的不安全路径报错应点明原因，实际 ${ex.message}",
                )
                assertEquals(0, out.size(), "$name 不安全路径不得先写任何字节")
                assertEquals(0, opened, "$name 不安全路径不得先打开页流")
            }
        }
    }

    @Test
    fun `writeStreaming reports page progress identically`() {
        val pages = listOf(CbzPageEntry("p1", "001.jpg"), CbzPageEntry("p2", "002.jpg"))
        val payload = mapOf("p1" to "A".toByteArray(), "p2" to "BB".toByteArray())
        val seen = mutableListOf<List<Pair<Int, Int>>>()
        for ((_, codec) in implementations) {
            val list = mutableListOf<Pair<Int, Int>>()
            writeVia(codec, "<ComicInfo />", pages, payload) { done, total -> list += done to total }
            seen += list
        }
        assertEquals(seen[0], seen[1])
        assertEquals(listOf(1 to 2, 2 to 2), seen[0])
    }

    @Test
    fun `writeStreaming closes every page stream it opens`() {
        val pages = listOf(CbzPageEntry("p1", "001.jpg"))
        for ((name, codec) in implementations) {
            var opened = 0
            var closed = 0
            val source = streamingPageByteSource {
                opened += 1
                object : ByteArrayInputStream("A".toByteArray()) {
                    override fun close() {
                        closed += 1
                        super.close()
                    }
                }
            }
            codec.writeStreaming(
                "<ComicInfo />",
                pages,
                source,
                ByteArrayOutputStream(),
                1_700_000_000_000L,
                { _, _ -> },
            )
            assertTrue(opened > 0, "$name 必须真的打开过页流")
            assertEquals(opened, closed, "$name 打开的页流必须全部关闭")
        }
    }

    @Test
    fun `writeStreaming closes page streams and preserves a read exception`() {
        val pages = listOf(CbzPageEntry("p1", "001.jpg"))
        for ((name, codec) in implementations) {
            val original = IllegalStateException("read failed")
            var closed = 0
            val source = streamingPageByteSource {
                object : ByteArrayInputStream("A".toByteArray()) {
                    override fun read(b: ByteArray, off: Int, len: Int): Int = throw original

                    override fun close() {
                        closed += 1
                        super.close()
                    }
                }
            }
            val thrown = assertFailsWith<IllegalStateException>("$name 应保留原始异常") {
                codec.writeStreaming(
                    "<ComicInfo />",
                    pages,
                    source,
                    ByteArrayOutputStream(),
                    1_700_000_000_000L,
                    { _, _ -> },
                )
            }
            assertTrue(thrown === original, "$name 不应替换页流读取异常")
            assertEquals(1, closed, "$name 读失败时也必须关闭页流")
        }
    }

    @Test
    fun `writeStreaming preserves a page stream close exception`() {
        val pages = listOf(CbzPageEntry("p1", "001.jpg"))
        for ((name, codec) in implementations) {
            val original = IOException("close failed")
            val source = streamingPageByteSource {
                object : ByteArrayInputStream("A".toByteArray()) {
                    override fun close() {
                        throw original
                    }
                }
            }
            val thrown = assertFailsWith<IOException>("$name 应传播页流关闭失败") {
                codec.writeStreaming(
                    "<ComicInfo />",
                    pages,
                    source,
                    ByteArrayOutputStream(),
                    1_700_000_000_000L,
                    { _, _ -> },
                )
            }
            assertTrue(thrown === original, "$name 应保留原始 close 异常")
        }
    }

    @Test
    fun `writeStreaming preserves a page progress callback exception`() {
        val pages = listOf(CbzPageEntry("p1", "001.jpg"))
        val payload = mapOf("p1" to "A".toByteArray())
        for ((name, codec) in implementations) {
            val original = IllegalStateException("progress failed")
            val thrown = assertFailsWith<IllegalStateException>("$name 应保留原始异常") {
                writeVia(codec, "<ComicInfo />", pages, payload) { _, _ -> throw original }
            }
            assertTrue(thrown === original, "$name 不应替换回调抛出的异常")
        }
    }

    @Test
    fun `native writeStreaming rejects an InputStream read that exceeds the buffer`() {
        val pages = listOf(CbzPageEntry("p1", "001.jpg"))
        val source = streamingPageByteSource {
            object : InputStream() {
                override fun read(): Int = 'A'.code
                override fun read(b: ByteArray, off: Int, len: Int): Int = len + 1
            }
        }
        val ex = assertFailsWith<IOException>("回调返回超出缓冲区的字节数时必须报 IOException") {
            NativeCbzCodec.writeStreaming(
                "<ComicInfo />",
                pages,
                source,
                ByteArrayOutputStream(),
                1_700_000_000_000L,
                { _, _ -> },
            )
        }
        assertTrue("超过" in ex.message.orEmpty(), "应点明读取长度越界，实际：${ex.message}")
    }

    @Test
    fun `native writeCbz throws IllegalArgumentException for a null item id`() {
        @Suppress("UNCHECKED_CAST")
        val itemIds = arrayOfNulls<String>(1) as Array<String>
        val ex = assertFailsWith<IllegalArgumentException>("null itemId 必须显式抛 Java 异常") {
            PixFoldNative.writeCbz(
                out = ByteArrayOutputStream(),
                comicInfoXml = "<ComicInfo />",
                itemIds = itemIds,
                fileNames = arrayOf("001.jpg"),
                source = PixFoldNative.PageSource { null },
                timeMillis = 1_700_000_000_000L,
                utcOffsetSeconds = 28_800,
                progress = PixFoldNative.PageProgress { _, _ -> },
            )
        }
        assertTrue("itemIds[0]" in ex.message.orEmpty(), "应点明出错的数组下标，实际：${ex.message}")
    }

    @Test
    fun `writeStreaming rejects a non positive timestamp with the same exception type`() {
        val pages = listOf(CbzPageEntry("p1", "001.jpg"))
        val payload = mapOf("p1" to "A".toByteArray())
        for ((name, codec) in implementations) {
            assertFailsWith<IllegalArgumentException>("$name 应抛 IllegalArgumentException") {
                writeVia(codec, "<ComicInfo />", pages, payload, time = 0)
            }
        }
    }

    @Test
    fun `writeStreaming reports a missing page with the same exception type`() {
        val pages = listOf(CbzPageEntry("p1", "001.jpg"), CbzPageEntry("p2", "002.jpg"))
        val payload = mapOf("p1" to "A".toByteArray()) // p2 缺
        for ((name, codec) in implementations) {
            assertFailsWith<IllegalStateException>("$name 应抛 IllegalStateException") {
                writeVia(codec, "<ComicInfo />", pages, payload)
            }
        }
    }

    // ---------------- rewrite ----------------

    private fun zipOf(vararg entries: Pair<String, ByteArray>, deflated: Set<String> = emptySet()): ByteArray {
        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { zip ->
            for ((name, data) in entries) {
                if (name in deflated) {
                    zip.setLevel(9)
                    zip.putNextEntry(ZipEntry(name))
                    zip.write(data)
                    zip.closeEntry()
                } else {
                    zip.setLevel(0)
                    val e = ZipEntry(name)
                    e.method = ZipEntry.STORED
                    e.size = data.size.toLong()
                    e.compressedSize = data.size.toLong()
                    e.crc = java.util.zip.CRC32().apply { update(data) }.value
                    zip.putNextEntry(e)
                    zip.write(data)
                    zip.closeEntry()
                }
            }
        }
        return bos.toByteArray()
    }

    private fun writeU16(out: ByteArrayOutputStream, value: Int) {
        out.write(value and 0xFF)
        out.write((value ushr 8) and 0xFF)
    }

    private fun writeU32(out: ByteArrayOutputStream, value: Long) {
        out.write((value and 0xFF).toInt())
        out.write(((value ushr 8) and 0xFF).toInt())
        out.write(((value ushr 16) and 0xFF).toInt())
        out.write(((value ushr 24) and 0xFF).toInt())
    }

    private fun validEocd(): ByteArray {
        return eocd(0, 0, 0)
    }

    private fun eocd(
        count: Int,
        cdSize: Int,
        cdOffset: Int,
        comment: ByteArray = ByteArray(0),
    ): ByteArray {
        val out = ByteArrayOutputStream()
        writeU32(out, 0x0605_4b50L)
        writeU16(out, 0)
        writeU16(out, 0)
        writeU16(out, count)
        writeU16(out, count)
        writeU32(out, cdSize.toLong())
        writeU32(out, cdOffset.toLong())
        writeU16(out, comment.size)
        out.write(comment)
        return out.toByteArray()
    }

    private fun centralEntry(
        name: ByteArray,
        extra: ByteArray = ByteArray(0),
        comment: ByteArray = ByteArray(0),
    ): ByteArray {
        val out = ByteArrayOutputStream()
        writeU32(out, 0x0201_4b50L)
        writeU16(out, 20)
        writeU16(out, 20)
        writeU16(out, 0)
        writeU16(out, 0)
        writeU32(out, 0)
        writeU32(out, 0)
        writeU32(out, 0)
        writeU32(out, 0)
        writeU16(out, name.size)
        writeU16(out, extra.size)
        writeU16(out, comment.size)
        writeU16(out, 0)
        writeU16(out, 0)
        writeU32(out, 0)
        writeU32(out, 0)
        out.write(name)
        out.write(extra)
        out.write(comment)
        return out.toByteArray()
    }

    private data class CentralRecord(
        val name: ByteArray,
        val crc: Long,
        val compressedSize: Long,
        val uncompressedSize: Long,
        val localOffset: Long,
        val diskStart: Int = 0,
        val extra: ByteArray = ByteArray(0),
        val comment: ByteArray = ByteArray(0),
    )

    private data class LocalArtifact(
        val name: String,
        val local: ByteArray,
        val crc: Long,
        val compressedSize: Long,
        val uncompressedSize: Long,
    )

    private fun storedRecord(
        name: String,
        payload: ByteArray,
        localOffset: Long = 0,
    ): CentralRecord {
        val crc = java.util.zip.CRC32().apply { update(payload) }.value
        return CentralRecord(
            name = name.toByteArray(Charsets.UTF_8),
            crc = crc,
            compressedSize = payload.size.toLong(),
            uncompressedSize = payload.size.toLong(),
            localOffset = localOffset,
        )
    }

    private fun centralEntry(record: CentralRecord): ByteArray {
        val out = ByteArrayOutputStream()
        writeU32(out, 0x0201_4b50L)
        writeU16(out, 20)
        writeU16(out, 20)
        writeU16(out, 0)
        writeU16(out, 0)
        writeU32(out, 0)
        writeU32(out, record.crc)
        writeU32(out, record.compressedSize)
        writeU32(out, record.uncompressedSize)
        writeU16(out, record.name.size)
        writeU16(out, record.extra.size)
        writeU16(out, record.comment.size)
        writeU16(out, record.diskStart)
        writeU16(out, 0)
        writeU32(out, 0)
        writeU32(out, record.localOffset)
        out.write(record.name)
        out.write(record.extra)
        out.write(record.comment)
        return out.toByteArray()
    }

    private fun archiveWithCentral(
        local: ByteArray,
        records: List<CentralRecord>,
        comment: ByteArray = ByteArray(0),
    ): ByteArray {
        val central = ByteArrayOutputStream()
        for (record in records) {
            central.write(centralEntry(record))
        }
        val centralBytes = central.toByteArray()
        return local + centralBytes + eocd(records.size, centralBytes.size, local.size, comment)
    }

    private fun zip64TailWithRecords(
        records: List<CentralRecord>,
        cdOffset: Int,
    ): ByteArray {
        val central = ByteArrayOutputStream()
        for (record in records) {
            central.write(centralEntry(record))
        }
        val centralBytes = central.toByteArray()
        val out = ByteArrayOutputStream()
        out.write(centralBytes)
        val zip64Offset = cdOffset + centralBytes.size
        writeU32(out, 0x0606_4b50L)
        writeU64(out, 44)
        writeU16(out, 45)
        writeU16(out, 45)
        writeU32(out, 0)
        writeU32(out, 0)
        writeU64(out, records.size.toLong())
        writeU64(out, records.size.toLong())
        writeU64(out, centralBytes.size.toLong())
        writeU64(out, cdOffset.toLong())
        writeU32(out, 0x0706_4b50L)
        writeU32(out, 0)
        writeU64(out, zip64Offset.toLong())
        writeU32(out, 1)
        writeU32(out, 0x0605_4b50L)
        writeU16(out, 0)
        writeU16(out, 0)
        writeU16(out, 0xFFFF)
        writeU16(out, 0xFFFF)
        writeU32(out, 0xFFFF_FFFFL)
        writeU32(out, 0xFFFF_FFFFL)
        writeU16(out, 0)
        return out.toByteArray()
    }

    private fun putU16(bytes: ByteArray, offset: Int, value: Int) {
        bytes[offset] = (value and 0xFF).toByte()
        bytes[offset + 1] = ((value ushr 8) and 0xFF).toByte()
    }

    private fun putU32(bytes: ByteArray, offset: Int, value: Long) {
        for (index in 0..3) {
            bytes[offset + index] = ((value ushr (index * 8)) and 0xFF).toByte()
        }
    }

    private fun putU64(bytes: ByteArray, offset: Int, value: Long) {
        for (index in 0..7) {
            bytes[offset + index] = ((value ushr (index * 8)) and 0xFF).toByte()
        }
    }

    private fun archiveTail(
        records: List<CentralRecord>,
        cdOffset: Int,
        comment: ByteArray = ByteArray(0),
    ): ByteArray {
        val central = ByteArrayOutputStream()
        for (record in records) {
            central.write(centralEntry(record))
        }
        val centralBytes = central.toByteArray()
        return centralBytes + eocd(records.size, centralBytes.size, cdOffset, comment)
    }

    private fun zip64Tail(records: List<CentralRecord>, cdOffset: Int): ByteArray =
        zip64TailWithRecords(records, cdOffset)

    private fun dataDescriptor(crc: Long, size: Int): ByteArray {
        val out = ByteArrayOutputStream()
        writeU32(out, 0x0807_4b50L)
        writeU32(out, crc)
        writeU32(out, size.toLong())
        writeU32(out, size.toLong())
        return out.toByteArray()
    }

    private fun rawZipEntry(
        name: String,
        payload: ByteArray,
        flags: Int = 0,
        method: Int = 0,
        crc: Long = java.util.zip.CRC32().apply { update(payload) }.value,
        compressedSize: Int = payload.size,
        uncompressedSize: Int = payload.size,
        trailing: ByteArray? = null,
    ): ByteArray {
        val out = ByteArrayOutputStream()
        val nameBytes = name.toByteArray(Charsets.UTF_8)
        writeU32(out, 0x0403_4b50L)
        writeU16(out, 20)
        writeU16(out, flags)
        writeU16(out, method)
        writeU32(out, 0)
        writeU32(out, crc)
        writeU32(out, compressedSize.toLong())
        writeU32(out, uncompressedSize.toLong())
        writeU16(out, nameBytes.size)
        writeU16(out, 0)
        out.write(nameBytes)
        out.write(payload)
        val localSize = out.size()
        val record = CentralRecord(
            name = nameBytes,
            crc = crc,
            compressedSize = compressedSize.toLong(),
            uncompressedSize = uncompressedSize.toLong(),
            localOffset = 0,
        )
        out.write(trailing ?: archiveTail(listOf(record), localSize))
        return out.toByteArray()
    }

    private fun rawZipWithEntryName(name: ByteArray, payload: ByteArray): ByteArray {
        return rawZipWithEntrySizes(name, payload, payload.size, payload.size)
    }

    private fun rawZipWithEntrySizes(
        name: ByteArray,
        payload: ByteArray,
        compressedSize: Int,
        uncompressedSize: Int,
    ): ByteArray {
        val out = ByteArrayOutputStream()
        val crc = java.util.zip.CRC32().apply { update(payload) }.value
        writeU32(out, 0x0403_4b50L)
        writeU16(out, 20)
        writeU16(out, 0)
        writeU16(out, 0)
        writeU32(out, 0)
        writeU32(out, crc)
        writeU32(out, compressedSize.toLong())
        writeU32(out, uncompressedSize.toLong())
        writeU16(out, name.size)
        writeU16(out, 0)
        out.write(name)
        out.write(payload)
        val localSize = out.size()
        val record = CentralRecord(
            name = name,
            crc = crc,
            compressedSize = compressedSize.toLong(),
            uncompressedSize = uncompressedSize.toLong(),
            localOffset = 0,
        )
        out.write(archiveTail(listOf(record), localSize))
        return out.toByteArray()
    }

    private fun rawZip64StoredEntry(name: String, payload: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        val nameBytes = name.toByteArray(Charsets.UTF_8)
        val crc = java.util.zip.CRC32().apply { update(payload) }.value
        writeU32(out, 0x0403_4b50L)
        writeU16(out, 45)
        writeU16(out, 0)
        writeU16(out, 0)
        writeU32(out, 0)
        writeU32(out, crc)
        writeU32(out, 0xFFFF_FFFFL)
        writeU32(out, 0xFFFF_FFFFL)
        writeU16(out, nameBytes.size)
        writeU16(out, 20)
        out.write(nameBytes)
        writeU16(out, 0x0001)
        writeU16(out, 16)
        writeU32(out, payload.size.toLong())
        writeU32(out, 0)
        writeU32(out, payload.size.toLong())
        writeU32(out, 0)
        out.write(payload)
        val localSize = out.size()
        val record = CentralRecord(
            name = nameBytes,
            crc = crc,
            compressedSize = payload.size.toLong(),
            uncompressedSize = payload.size.toLong(),
            localOffset = 0,
        )
        out.write(archiveTail(listOf(record), localSize))
        return out.toByteArray()
    }

    private fun rawZip64DeflatedEntry(
        name: String,
        payload: ByteArray,
        signedDescriptor: Boolean,
    ): ByteArray {
        val compressed = ByteArrayOutputStream().also { target ->
            DeflaterOutputStream(
                target,
                Deflater(Deflater.DEFAULT_COMPRESSION, true),
            ).use { it.write(payload) }
        }.toByteArray()
        val nameBytes = name.toByteArray(Charsets.UTF_8)
        val out = ByteArrayOutputStream()
        writeU32(out, 0x0403_4b50L)
        writeU16(out, 45)
        writeU16(out, 0x0008)
        writeU16(out, ZipEntry.DEFLATED)
        writeU32(out, 0)
        writeU32(out, 0)
        writeU32(out, 0xFFFF_FFFFL)
        writeU32(out, 0xFFFF_FFFFL)
        writeU16(out, nameBytes.size)
        writeU16(out, 20)
        out.write(nameBytes)
        writeU16(out, 0x0001)
        writeU16(out, 16)
        writeU32(out, payload.size.toLong())
        writeU32(out, 0)
        writeU32(out, compressed.size.toLong())
        writeU32(out, 0)
        out.write(compressed)
        if (signedDescriptor) writeU32(out, 0x0807_4b50L)
        writeU32(out, java.util.zip.CRC32().apply { update(payload) }.value)
        writeU32(out, compressed.size.toLong())
        writeU32(out, 0)
        writeU32(out, payload.size.toLong())
        writeU32(out, 0)
        val localSize = out.size()
        val crc = java.util.zip.CRC32().apply { update(payload) }.value
        val record = CentralRecord(
            name = nameBytes,
            crc = crc,
            compressedSize = compressed.size.toLong(),
            uncompressedSize = payload.size.toLong(),
            localOffset = 0,
        )
        out.write(archiveTail(listOf(record), localSize))
        return out.toByteArray()
    }

    private data class DescriptorShape(
        val label: String,
        val version: Int,
        val zip64Extra: Boolean,
        val zip64Descriptor: Boolean,
    )

    private fun rawDeflatedDescriptorEntry(
        name: String,
        payload: ByteArray,
        version: Int,
        zip64Extra: Boolean,
        signedDescriptor: Boolean,
        zip64Descriptor: Boolean,
    ): LocalArtifact {
        val compressed = ByteArrayOutputStream().also { target ->
            DeflaterOutputStream(
                target,
                Deflater(Deflater.DEFAULT_COMPRESSION, true),
            ).use { it.write(payload) }
        }.toByteArray()
        val nameBytes = name.toByteArray(Charsets.UTF_8)
        val extra = if (zip64Extra) {
            ByteArrayOutputStream().also { target ->
                writeU16(target, 0x0001)
                writeU16(target, 16)
                writeU64(target, payload.size.toLong())
                writeU64(target, compressed.size.toLong())
            }.toByteArray()
        } else {
            ByteArray(0)
        }
        val out = ByteArrayOutputStream()
        writeU32(out, 0x0403_4b50L)
        writeU16(out, version)
        writeU16(out, 0x0008)
        writeU16(out, ZipEntry.DEFLATED)
        writeU32(out, 0)
        writeU32(out, 0)
        writeU32(out, 0)
        writeU32(out, 0)
        writeU16(out, nameBytes.size)
        writeU16(out, extra.size)
        out.write(nameBytes)
        out.write(extra)
        out.write(compressed)
        if (signedDescriptor) writeU32(out, 0x0807_4b50L)
        writeU32(out, java.util.zip.CRC32().apply { update(payload) }.value)
        if (zip64Descriptor) {
            writeU64(out, compressed.size.toLong())
            writeU64(out, payload.size.toLong())
        } else {
            writeU32(out, compressed.size.toLong())
            writeU32(out, payload.size.toLong())
        }
        return LocalArtifact(
            name = name,
            local = out.toByteArray(),
            crc = java.util.zip.CRC32().apply { update(payload) }.value,
            compressedSize = compressed.size.toLong(),
            uncompressedSize = payload.size.toLong(),
        )
    }

    private fun writeU64(out: ByteArrayOutputStream, value: Long) {
        writeU32(out, value and 0xFFFF_FFFFL)
        writeU32(out, (value ushr 32) and 0xFFFF_FFFFL)
    }

    private fun archiveOf(vararg entries: LocalArtifact): ByteArray {
        val out = ByteArrayOutputStream()
        val records = mutableListOf<CentralRecord>()
        for (entry in entries) {
            val localOffset = out.size().toLong()
            out.write(entry.local)
            records += CentralRecord(
                name = entry.name.toByteArray(Charsets.UTF_8),
                crc = entry.crc,
                compressedSize = entry.compressedSize,
                uncompressedSize = entry.uncompressedSize,
                localOffset = localOffset,
            )
        }
        val cdOffset = out.size()
        out.write(archiveTail(records, cdOffset))
        return out.toByteArray()
    }

    private fun entryNames(bytes: ByteArray): List<String> {
        val names = mutableListOf<String>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zin ->
            while (true) {
                val entry = zin.nextEntry ?: break
                names += entry.name
                zin.closeEntry()
            }
        }
        return names
    }

    private fun rawZipOf(
        vararg entries: Pair<String, ByteArray>,
        badCrc: Set<String> = emptySet(),
    ): ByteArray {
        val out = ByteArrayOutputStream()
        val records = mutableListOf<CentralRecord>()
        for ((name, payload) in entries) {
            val nameBytes = name.toByteArray(Charsets.UTF_8)
            val localOffset = out.size().toLong()
            val actualCrc = java.util.zip.CRC32().apply { update(payload) }.value
            val crc = if (name in badCrc) actualCrc xor 1L else actualCrc
            writeU32(out, 0x0403_4b50L)
            writeU16(out, 20)
            writeU16(out, 0)
            writeU16(out, 0)
            writeU32(out, 0)
            writeU32(out, crc)
            writeU32(out, payload.size.toLong())
            writeU32(out, payload.size.toLong())
            writeU16(out, nameBytes.size)
            writeU16(out, 0)
            out.write(nameBytes)
            out.write(payload)
            records += CentralRecord(
                name = nameBytes,
                crc = crc,
                compressedSize = payload.size.toLong(),
                uncompressedSize = payload.size.toLong(),
                localOffset = localOffset,
            )
        }
        val cdOffset = out.size()
        out.write(archiveTail(records, cdOffset))
        return out.toByteArray()
    }

    private fun rewriteVia(
        codec: com.cyanix.pixfold.domain.pack.CbzCodec,
        input: ByteArray,
        xml: String = "<ComicInfo />",
        time: Long = 1_700_000_000_000L,
        spill: SpillStore? = null,
    ): ByteArray {
        val out = ByteArrayOutputStream()
        codec.rewrite(ByteArrayInputStream(input), out, xml, time, spill, { _, _ -> }, { false })
        return out.toByteArray()
    }

    private fun ByteArray.containsSlice(slice: ByteArray): Boolean {
        if (slice.isEmpty()) return true
        if (slice.size > size) return false
        for (start in 0..(size - slice.size)) {
            var matches = true
            for (index in slice.indices) {
                if (this[start + index] != slice[index]) {
                    matches = false
                    break
                }
            }
            if (matches) return true
        }
        return false
    }

    @Test
    fun `rewrite output is byte identical between kotlin and rust`() {
        val src = zipOf(
            "001.jpg" to "A".toByteArray(),
            "ComicInfo.xml" to "<old/>".toByteArray(),
            "002.jpg" to "BB".toByteArray(),
        )
        val outputs = implementations.map { (_, codec) -> rewriteVia(codec, src) }
        assertContentEquals(outputs[0], outputs[1], "Kotlin 与 Rust 的 rewrite 输出必须逐字节相同")
    }

    @Test
    fun `rewrite preserves supplementary unicode in comic info xml and page names`() {
        val supplementary = "\uD83D\uDE00\uD840\uDC00"
        val xml = "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<Title>$supplementary</Title>\n"
        val src = zipOf("001-$supplementary.jpg" to "A".toByteArray())
        val outputs = implementations.map { (_, codec) -> rewriteVia(codec, src, xml = xml) }
        assertContentEquals(
            outputs[0],
            outputs[1],
            "rewrite 必须逐字节保留 ComicInfo.xml 与页名里的补充平面字符",
        )
    }

    @Test
    fun `rewrite of a non zip throws NotAZipException from both implementations`() {
        val garbage = "not a zip at all".toByteArray()
        for ((name, codec) in implementations) {
            assertFailsWith<NotAZipException>("$name 应抛 NotAZipException") {
                rewriteVia(codec, garbage)
            }
        }
    }

    @Test
    fun `rewrite rejects an empty zip end record shorter than 22 bytes from both implementations`() {
        val cases = listOf(
            "4 字节 EOCD" to byteArrayOf(0x50, 0x4B, 0x05, 0x06),
            "21 字节 EOCD" to (byteArrayOf(0x50, 0x4B, 0x05, 0x06) + ByteArray(17)),
        )
        for ((caseName, input) in cases) {
            for ((name, codec) in implementations) {
                val out = ByteArrayOutputStream()
                assertFailsWith<NotAZipException>("$name 应拒绝$caseName") {
                    codec.rewrite(
                        ByteArrayInputStream(input),
                        out,
                        "<ComicInfo />",
                        1_700_000_000_000L,
                        null,
                        { _, _ -> },
                        { false },
                    )
                }
                assertEquals(0, out.size(), "$name 拒绝$caseName 时不得写出任何字节")
            }
        }
    }

    @Test
    fun `rewrite accepts a valid 22 byte empty zip from both implementations`() {
        val outputs = implementations.map { (_, codec) -> rewriteVia(codec, validEocd()) }
        assertContentEquals(
            outputs[0],
            outputs[1],
            "22 字节的合法空 ZIP 在 Kotlin 与 Rust 侧都应可更新元数据",
        )
        val names = mutableListOf<String>()
        ZipInputStream(ByteArrayInputStream(outputs[0])).use { zin ->
            while (true) {
                val entry = zin.nextEntry ?: break
                names += entry.name
                zin.closeEntry()
            }
        }
        assertEquals(listOf("ComicInfo.xml"), names)
    }

    @Test
    fun `rewrite rejects truncated end records after entries from both implementations`() {
        val payload = "A".toByteArray()
        val nameBytes = "001.jpg".toByteArray()
        val central = centralEntry(nameBytes)
        val truncatedCentralName = central.copyOf(46)
        val truncatedCentralComment = central.copyOf(46 + nameBytes.size).also {
            it[32] = 4
            it[33] = 0
        }
        val truncatedEocdComment = eocd(0, 0, 0).also {
            it[20] = 4
            it[21] = 0
        } + byteArrayOf('o'.code.toByte(), 'k'.code.toByte())
        val local = rawZipEntry("001.jpg", payload, trailing = ByteArray(0))
        val withComment = local + archiveTail(
            listOf(storedRecord("001.jpg", payload)),
            local.size,
            "ok".toByteArray(),
        )
        val commentEocdOffset = withComment.size - 22 - 2
        val truncatedNonEmptyEocdComment = withComment.copyOfRange(0, commentEocdOffset + 22).also {
            it[commentEocdOffset + 20] = 4
            it[commentEocdOffset + 21] = 0
        }
        val cases = listOf(
            "完整条目后直接 EOF" to rawZipEntry(
                "001.jpg",
                payload,
                trailing = ByteArray(0),
            ),
            "4 字节 EOCD" to rawZipEntry(
                "001.jpg",
                payload,
                trailing = byteArrayOf(0x50, 0x4B, 0x05, 0x06),
            ),
            "4 字节中央目录头" to rawZipEntry(
                "001.jpg",
                payload,
                trailing = byteArrayOf(0x50, 0x4B, 0x01, 0x02),
            ),
            "30 字节中央目录头" to rawZipEntry(
                "001.jpg",
                payload,
                trailing = byteArrayOf(0x50, 0x4B, 0x01, 0x02) + ByteArray(26),
            ),
            "45 字节中央目录头" to rawZipEntry(
                "001.jpg",
                payload,
                trailing = byteArrayOf(0x50, 0x4B, 0x01, 0x02) + ByteArray(41),
            ),
            "中央目录固定头后缺少名字" to rawZipEntry(
                "001.jpg",
                payload,
                trailing = truncatedCentralName,
            ),
            "中央目录 comment 截断" to rawZipEntry(
                "001.jpg",
                payload,
                trailing = truncatedCentralComment,
            ),
            "EOCD comment 截断" to truncatedEocdComment,
            "非空包 EOCD comment 截断" to truncatedNonEmptyEocdComment,
        )
        for ((caseName, input) in cases) {
            for ((name, codec) in implementations) {
                assertFailsWith<IOException>("$name 应拒绝条目后的$caseName") {
                    rewriteVia(codec, input)
                }
            }
        }
    }

    @Test
    fun `rewrite rejects mismatched central directory entry counts from both implementations`() {
        val payload = "A".toByteArray()
        val nameBytes = "001.jpg".toByteArray()
        val local = rawZipEntry("001.jpg", payload, trailing = ByteArray(0))
        val central = centralEntry(nameBytes)

        val eocdMismatch = local + central + eocd(2, central.size, local.size)
        val twoLocal = local + rawZipEntry("002.jpg", "B".toByteArray(), trailing = ByteArray(0))
        val localMismatch = twoLocal + central + eocd(1, central.size, twoLocal.size)

        for ((caseName, input) in listOf(
            "EOCD 条目数不一致" to eocdMismatch,
            "本地条目数与中央目录不一致" to localMismatch,
        )) {
            for ((name, codec) in implementations) {
                assertFailsWith<IOException>("$name 应拒绝$caseName") {
                    rewriteVia(codec, input)
                }
            }
        }
    }

    @Test
    fun `rewrite rejects central directory metadata mismatches from both implementations`() {
        val payload = "A".toByteArray()
        val crc = java.util.zip.CRC32().apply { update(payload) }.value
        val name = "001.jpg".toByteArray()
        val local = rawZipEntry("001.jpg", payload, trailing = ByteArray(0))
        val validRecord = CentralRecord(
            name = name,
            crc = crc,
            compressedSize = 1,
            uncompressedSize = 1,
            localOffset = 0,
        )
        val valid = archiveWithCentral(local, listOf(validRecord))
        val outputs = implementations.map { (_, codec) -> rewriteVia(codec, valid) }
        assertContentEquals(outputs[0], outputs[1])

        val cases = listOf(
            "条目名不一致" to validRecord.copy(name = "002.jpg".toByteArray()),
            "CRC 不一致" to validRecord.copy(crc = crc xor 1L),
            "压缩大小不一致" to validRecord.copy(compressedSize = 2),
            "未压缩大小不一致" to validRecord.copy(uncompressedSize = 2),
            "本地头偏移不一致" to validRecord.copy(localOffset = 1),
            "分卷号非零" to validRecord.copy(diskStart = 1),
        )
        for ((caseName, record) in cases) {
            val input = archiveWithCentral(local, listOf(record))
            for ((label, codec) in implementations) {
                assertFailsWith<IOException>("$label 应拒绝中央目录$caseName") {
                    rewriteVia(codec, input)
                }
            }
        }
    }

    @Test
    fun `rewrite rejects central directory with more entries than local headers from both implementations`() {
        val payload = "A".toByteArray()
        val crc = java.util.zip.CRC32().apply { update(payload) }.value
        val name = "001.jpg".toByteArray()
        val local = rawZipEntry("001.jpg", payload, trailing = ByteArray(0))
        val record = CentralRecord(name, crc, 1, 1, 0)
        val duplicate = record.copy(name = "002.jpg".toByteArray(), localOffset = local.size.toLong())
        val input = archiveWithCentral(local, listOf(record, duplicate))
        for ((label, codec) in implementations) {
            assertFailsWith<IOException>("$label 应拒绝中央目录条目数大于本地头") {
                rewriteVia(codec, input)
            }
        }
    }

    @Test
    fun `rewrite rejects inconsistent EOCD disk and central directory bounds from both implementations`() {
        val payload = "A".toByteArray()
        val crc = java.util.zip.CRC32().apply { update(payload) }.value
        val name = "001.jpg".toByteArray()
        val local = rawZipEntry("001.jpg", payload, trailing = ByteArray(0))
        val record = CentralRecord(name, crc, 1, 1, 0)
        val base = archiveWithCentral(local, listOf(record))
        val eocd = base.size - 22
        val cdSize = centralEntry(record).size
        val cdOffset = local.size
        val cases: List<Pair<String, (ByteArray) -> Unit>> = listOf(
            "当前分卷号非零" to { bytes -> putU16(bytes, eocd + 4, 1) },
            "中央目录起始分卷跨卷" to { bytes -> putU16(bytes, eocd + 6, 1) },
            "本卷条目数与总条目数不一致" to { bytes -> putU16(bytes, eocd + 8, 2) },
            "中央目录大小不一致" to { bytes -> putU32(bytes, eocd + 12, cdSize + 1L) },
            "中央目录偏移不一致" to { bytes -> putU32(bytes, eocd + 16, cdOffset + 1L) },
        )
        for ((caseName, mutate) in cases) {
            val input = base.copyOf()
            mutate(input)
            for ((label, codec) in implementations) {
                assertFailsWith<IOException>("$label 应拒绝$caseName") {
                    rewriteVia(codec, input)
                }
            }
        }
    }

    @Test
    fun `rewrite rejects inconsistent Zip64 locator and end record fields from both implementations`() {
        val payload = "A".toByteArray()
        val crc = java.util.zip.CRC32().apply { update(payload) }.value
        val name = "001.jpg".toByteArray()
        val local = rawZipEntry("001.jpg", payload, trailing = ByteArray(0))
        val record = CentralRecord(name, crc, 1, 1, 0)
        val base = local + zip64TailWithRecords(listOf(record), local.size)
        val zip64Offset = base.size - (56 + 20 + 22)
        val locatorOffset = zip64Offset + 56
        val eocd = locatorOffset + 20
        val cdSize = centralEntry(record).size.toLong()
        val cdOffset = local.size.toLong()
        val cases: List<Pair<String, (ByteArray) -> Unit>> = listOf(
            "Zip64 EOCD 当前分卷号非零" to { b ->
                putU32(b, zip64Offset + 16, 1)
            },
            "Zip64 EOCD 中央目录起始分卷跨卷" to { b ->
                putU32(b, zip64Offset + 20, 1)
            },
            "Zip64 EOCD 本卷条目数与总条目数不一致" to { b ->
                putU64(b, zip64Offset + 24, 2)
            },
            "Zip64 EOCD 中央目录大小不一致" to { b ->
                putU64(b, zip64Offset + 40, cdSize + 1)
            },
            "Zip64 EOCD 中央目录偏移不一致" to { b ->
                putU64(b, zip64Offset + 48, cdOffset + 1)
            },
            "locator 所在分卷非零" to { b ->
                putU32(b, locatorOffset + 4, 1)
            },
            "locator 记录的 Zip64 EOCD 偏移不一致" to { b ->
                putU64(b, locatorOffset + 8, zip64Offset.toLong() + 1)
            },
            "locator 总卷数不为 1" to { b ->
                putU32(b, locatorOffset + 16, 2)
            },
            "EOCD 条目数与 Zip64 EOCD 不一致" to { b ->
                putU16(b, eocd + 10, 2)
            },
            "EOCD 中央目录大小与 Zip64 EOCD 不一致" to { b ->
                putU32(b, eocd + 12, 0)
            },
            "EOCD 中央目录偏移与 Zip64 EOCD 不一致" to { b ->
                putU32(b, eocd + 16, 0)
            },
        )
        for ((caseName, mutate) in cases) {
            val input = base.copyOf()
            mutate(input)
            for ((label, codec) in implementations) {
                assertFailsWith<IOException>("$label 应拒绝$caseName") {
                    rewriteVia(codec, input)
                }
            }
        }
    }

    @Test
    fun `rewrite accepts complete archive comments and zip64 end records from both implementations`() {
        val comment = "comment".toByteArray()
        val local = rawZipEntry("001.jpg", "A".toByteArray(), trailing = ByteArray(0))
        val record = storedRecord("001.jpg", "A".toByteArray())
        val commentInputs = listOf(
            eocd(0, 0, 0, comment),
            rawZipEntry(
                "001.jpg",
                "A".toByteArray(),
                trailing = archiveTail(listOf(record), local.size, comment),
            ),
        )
        for (input in commentInputs) {
            val outputs = implementations.map { (_, codec) -> rewriteVia(codec, input) }
            assertContentEquals(outputs[0], outputs[1])
        }

        val zip64Input = local + zip64Tail(listOf(record), local.size)
        val outputs = implementations.map { (_, codec) -> rewriteVia(codec, zip64Input) }
        assertContentEquals(outputs[0], outputs[1])
    }

    @Test
    fun `rewrite rejects trailing bytes after EOCD and concatenated archives from both implementations`() {
        val complete = zipOf("001.jpg" to "A".toByteArray())
        val other = zipOf("002.jpg" to "B".toByteArray())
        val local = rawZipEntry("001.jpg", "A".toByteArray(), trailing = ByteArray(0))
        val record = storedRecord("001.jpg", "A".toByteArray())
        val comment = rawZipEntry(
            "001.jpg",
            "A".toByteArray(),
            trailing = archiveTail(listOf(record), local.size, "comment".toByteArray()),
        )
        val cases = listOf(
            "尾随垃圾" to (complete + "GARBAGE!".toByteArray()),
            "两个完整包拼接" to (complete + other),
            "带 comment 的 EOCD 后尾随" to (comment + byteArrayOf(1)),
            "空包 EOCD 后尾随" to (validEocd() + byteArrayOf(1)),
        )
        for ((caseName, input) in cases) {
            for ((label, codec) in implementations) {
                assertFailsWith<IOException>("$label 应拒绝$caseName") {
                    rewriteVia(codec, input)
                }
            }
        }
    }

    @Test
    fun `rewrite accepts forced zip64 small entries with 8 byte descriptors from both implementations`() {
        val payload = "hello".toByteArray()
        for (signed in listOf(true, false)) {
            val input = rawZip64DeflatedEntry("001.jpg", payload, signed)
            val outputs = implementations.map { (_, codec) -> rewriteVia(codec, input, spill = MemorySpillStore()) }
            assertContentEquals(outputs[0], outputs[1], "signed=$signed 输出应逐字节一致")
            assertTrue(
                outputs[0].containsSlice(payload),
                "signed=$signed 输出应包含解压后的页内容",
            )
        }
    }

    @Test
    fun `rewrite drains a dropped forced zip64 comic info entry from both implementations`() {
        val payload = "<old/>".toByteArray()
        for (signed in listOf(false, true)) {
            val input = rawZip64DeflatedEntry("ComicInfo.xml", payload, signed)
            val outputs = implementations.map { (_, codec) ->
                rewriteVia(codec, input, spill = MemorySpillStore())
            }
            assertContentEquals(outputs[0], outputs[1], "signed=$signed 输出应逐字节一致")
            assertEquals(listOf("ComicInfo.xml"), entryNames(outputs[0]))
            assertTrue(
                !outputs[0].containsSlice(payload),
                "signed=$signed 旧 ComicInfo 内容不应残留",
            )
        }
    }

    @Test
    fun `rewrite spills forced zip64 entries beyond the inline limit from both implementations`() {
        val payload = ByteArray(8 * 1024 * 1024 + 1)
        val input = rawZip64DeflatedEntry("001.jpg", payload, signedDescriptor = true)
        val outputs = implementations.map { (name, codec) ->
            val spill = CountingSpillStore()
            val out = rewriteVia(codec, input, spill = spill)
            assertEquals(1, spill.created, "$name 超过 inline limit 时必须创建 spill 槽位")
            out
        }
        assertContentEquals(outputs[0], outputs[1], "大条目输出应逐字节一致")
        assertEquals(listOf("ComicInfo.xml", "001.jpg"), entryNames(outputs[0]))
        assertTrue(outputs[0].size > payload.size)
    }

    @Test
    fun `rewrite rejects a truncated forced zip64 descriptor from both implementations`() {
        val payload = "payload".toByteArray()
        for (signed in listOf(false, true)) {
            val original = rawDeflatedDescriptorEntry(
                name = "001.jpg",
                payload = payload,
                version = 45,
                zip64Extra = true,
                signedDescriptor = signed,
                zip64Descriptor = true,
            )
            val truncated = original.copy(
                local = original.local.copyOf(original.local.size - 2),
            )
            val input = archiveOf(truncated)
            for ((label, codec) in implementations) {
                assertFailsWith<IOException>(
                    "$label 应拒绝 signed=$signed 的截断强制 Zip64 描述符",
                ) {
                    rewriteVia(codec, input, spill = MemorySpillStore())
                }
            }
        }
    }

    @Test
    fun `rewrite accepts 32 and 64 bit data descriptors regardless of header hints from both implementations`() {
        val payload = "descriptor payload".toByteArray()
        val shapes = listOf(
            DescriptorShape("version 45 / no extra / 32-bit", 45, false, false),
            DescriptorShape("version 45 / zip64 extra / 32-bit", 45, true, false),
            DescriptorShape("version 45 / no extra / 64-bit", 45, false, true),
            DescriptorShape("version 20 / no extra / 32-bit", 20, false, false),
        )
        for (signed in listOf(false, true)) {
            for (shape in shapes) {
                val local = rawDeflatedDescriptorEntry(
                    name = "001.jpg",
                    payload = payload,
                    version = shape.version,
                    zip64Extra = shape.zip64Extra,
                    signedDescriptor = signed,
                    zip64Descriptor = shape.zip64Descriptor,
                )
                val input = archiveOf(local)
                val outputs = implementations.map { (_, codec) ->
                    rewriteVia(codec, input, spill = MemorySpillStore())
                }
                assertContentEquals(outputs[0], outputs[1], "signed=$signed ${shape.label}")
                assertEquals(listOf("ComicInfo.xml", "001.jpg"), entryNames(outputs[0]))
                assertTrue(outputs[0].containsSlice(payload), "signed=$signed ${shape.label} 应保留页内容")
            }
        }
    }

    @Test
    fun `rewrite rejects mismatched data descriptor fields in both widths from both implementations`() {
        val payload = "payload".toByteArray()
        for (signed in listOf(false, true)) {
            for (zip64Descriptor in listOf(false, true)) {
                val original = rawDeflatedDescriptorEntry(
                    name = "001.jpg",
                    payload = payload,
                    version = 45,
                    zip64Extra = false,
                    signedDescriptor = signed,
                    zip64Descriptor = zip64Descriptor,
                )
                val descriptorLen = when {
                    zip64Descriptor && signed -> 24
                    zip64Descriptor -> 20
                    signed -> 16
                    else -> 12
                }
                val crcOffset = original.local.size - descriptorLen + if (signed) 4 else 0
                for (corruptCrc in listOf(false, true)) {
                    val corrupted = original.local.copyOf()
                    val offset = if (corruptCrc) crcOffset else corrupted.lastIndex
                    corrupted[offset] = (corrupted[offset].toInt() xor 1).toByte()
                    val input = archiveOf(original.copy(local = corrupted))
                    for ((label, codec) in implementations) {
                        assertFailsWith<IOException>(
                            "$label 应拒绝 signed=$signed zip64=$zip64Descriptor corruptCrc=$corruptCrc",
                        ) {
                            rewriteVia(codec, input, spill = MemorySpillStore())
                        }
                    }
                }
            }
        }
    }

    @Test
    fun `data descriptor width probing does not swallow the next entry from both implementations`() {
        val firstPayload = "first payload".toByteArray()
        val secondPayload = "second payload".toByteArray()
        val shapes = listOf(
            DescriptorShape("v45-no-extra-32", 45, false, false),
            DescriptorShape("v45-extra-32", 45, true, false),
            DescriptorShape("v45-no-extra-64", 45, false, true),
        )
        for (signed in listOf(false, true)) {
            for (shape in shapes) {
                val firstLocal = rawDeflatedDescriptorEntry(
                    name = "001.jpg",
                    payload = firstPayload,
                    version = shape.version,
                    zip64Extra = shape.zip64Extra,
                    signedDescriptor = signed,
                    zip64Descriptor = shape.zip64Descriptor,
                )
                val secondLocal = rawZipEntry(
                    "002.jpg",
                    secondPayload,
                    trailing = ByteArray(0),
                )
                val second = LocalArtifact(
                    name = "002.jpg",
                    local = secondLocal,
                    crc = java.util.zip.CRC32().apply { update(secondPayload) }.value,
                    compressedSize = secondPayload.size.toLong(),
                    uncompressedSize = secondPayload.size.toLong(),
                )
                val input = archiveOf(firstLocal, second)
                val outputs = implementations.map { (_, codec) ->
                    rewriteVia(codec, input, spill = MemorySpillStore())
                }
                assertContentEquals(outputs[0], outputs[1], "signed=$signed ${shape.label}")
                assertEquals(
                    listOf("ComicInfo.xml", "001.jpg", "002.jpg"),
                    entryNames(outputs[0]),
                    "signed=$signed ${shape.label}",
                )
                assertTrue(outputs[0].containsSlice(firstPayload))
                assertTrue(outputs[0].containsSlice(secondPayload))
            }
        }
    }

    @Test
    fun `rewrite rejects unsafe entry paths from both implementations`() {
        val unsafeNames = listOf(
            "/absolute.jpg",
            "../escape.jpg",
            "pages/../escape.jpg",
            "../ComicInfo.xml",
            "..\\escape.jpg",
            "C:\\escape.jpg",
            "C:escape.jpg",
            "pages\\..\\escape.jpg",
            "a/./b.jpg",
            "a//b.jpg",
            "./a.jpg",
            "a/.",
            "a\\",
            "\\\\server\\share\\escape.jpg",
        )
        for (entryName in unsafeNames) {
            val src = rawZipEntry(entryName, "A".toByteArray())
            for ((label, codec) in implementations) {
                val ex = assertFailsWith<ZipException>("$label 应拒绝不安全路径 $entryName") {
                    rewriteVia(codec, src)
                }
                assertTrue(
                    "Invalid zip entry path" in ex.message.orEmpty(),
                    "$label 的报错应点明路径，实际：${ex.message}",
                )
            }
        }
    }

    @Test
    fun `rewrite accepts dot dot lookalike names from both implementations`() {
        val src = zipOf(
            "foo..bar.jpg" to "A".toByteArray(),
            "pages/..hidden.jpg" to "B".toByteArray(),
            "pages/.../001.jpg" to "C".toByteArray(),
        )
        val outputs = implementations.map { (_, codec) -> rewriteVia(codec, src) }
        assertContentEquals(
            outputs[0],
            outputs[1],
            "只有独立的 .. 路径分量应被拒绝，文件名里包含 .. 不能被误伤",
        )
    }

    @Test
    fun `rewrite rejects encrypted flags from both implementations`() {
        for (flags in listOf(0x0001, 0x0040, 0x2000)) {
            val src = rawZipEntry("001.jpg", "A".toByteArray(), flags = flags)
            for ((label, codec) in implementations) {
                assertFailsWith<IOException>("$label 应拒绝加密标志 0x${flags.toString(16)}") {
                    rewriteVia(codec, src)
                }
            }
        }
    }

    @Test
    fun `rewrite rejects a stored entry with a data descriptor from both implementations`() {
        val payload = "A".toByteArray()
        val crc = java.util.zip.CRC32().apply { update(payload) }.value
        val src = rawZipEntry(
            "001.jpg",
            payload,
            flags = 0x0008,
            method = ZipEntry.STORED,
            crc = 0,
            compressedSize = 0,
            uncompressedSize = 0,
            trailing = dataDescriptor(crc, payload.size) + validEocd(),
        )
        for ((label, codec) in implementations) {
            assertFailsWith<IOException>("$label 应拒绝 STORED + bit 3") {
                rewriteVia(codec, src)
            }
        }
    }

    @Test
    fun `rewrite rejects an unsupported compression method with ZipException from both implementations`() {
        val src = rawZipEntry("001.jpg", "A".toByteArray(), method = 99)
        for ((label, codec) in implementations) {
            assertFailsWith<ZipException>("$label 应拒绝不支持的压缩方式") {
                rewriteVia(codec, src)
            }
        }
    }

    @Test
    fun `rewrite rejects a negative inline limit at the jni boundary`() {
        val src = rawZipEntry("001.jpg", "A".toByteArray())
        val out = ByteArrayOutputStream()

        assertFailsWith<IllegalArgumentException> {
            PixFoldNative.rewriteCbz(
                input = ByteArrayInputStream(src),
                out = out,
                comicInfoXml = "<ComicInfo />",
                timeMillis = 1_700_000_000_000L,
                utcOffsetSeconds = 0,
                inlineLimit = -1L,
                spillStore = null,
                onEntryWritten = PixFoldNative.EntryProgress { _, _ -> },
                shouldStop = PixFoldNative.StopSignal { false },
            )
        }
        assertEquals(0, out.size(), "非法 inlineLimit 必须在写任何字节前拒绝")
    }

    @Test
    fun `rewrite rejects truncated local headers at any entry boundary from both implementations`() {
        val firstEntryOnly = rawZipWithEntrySizes(
            name = "001.jpg".toByteArray(),
            payload = "A".toByteArray(),
            compressedSize = 1,
            uncompressedSize = 1,
        ).copyOfRange(0, 30 + "001.jpg".length + 1)
        val cases = listOf(
            "首条目的 4 字节本地头" to byteArrayOf(0x50, 0x4b, 0x03, 0x04),
            "首条目的 20 字节本地头" to (byteArrayOf(0x50, 0x4b, 0x03, 0x04) + ByteArray(16)),
            "首条目的 29 字节本地头" to (byteArrayOf(0x50, 0x4b, 0x03, 0x04) + ByteArray(25)),
            "第二条目的截断本地头" to (firstEntryOnly + byteArrayOf(0x50, 0x4b, 0x03, 0x04) + ByteArray(6)),
        )
        for ((caseName, input) in cases) {
            for ((name, codec) in implementations) {
                assertFailsWith<IOException>("$name 应拒绝$caseName") {
                    rewriteVia(codec, input)
                }
            }
        }
    }

    @Test
    fun `rewrite accepts Zip64 local entry sizes from both implementations`() {
        val src = rawZip64StoredEntry("001.jpg", "ZIP64".toByteArray())
        val outputs = implementations.map { (_, codec) -> rewriteVia(codec, src) }
        assertContentEquals(
            outputs[0],
            outputs[1],
            "Rust 必须像 Kotlin/ZipInputStream 一样解析本地 Zip64 extra 后转写",
        )
    }

    @Test
    fun `rewrite uses uncompressed size for stored entries when header sizes disagree`() {
        val payload = "ABC".toByteArray()
        val src = rawZipWithEntrySizes(
            name = "001.jpg".toByteArray(),
            payload = payload,
            compressedSize = payload.size + 2,
            uncompressedSize = payload.size,
        )
        val outputs = implementations.map { (_, codec) -> rewriteVia(codec, src) }
        assertContentEquals(
            outputs[0],
            outputs[1],
            "STORED 条目应与 JDK ZipInputStream 一样按未压缩大小读取并校验 CRC",
        )
    }

    @Test
    fun `rewrite accepts a zip whose input stream returns one byte per read`() {
        val src = zipOf("001.jpg" to "A".toByteArray())
        val outputs = implementations.map { (_, codec) ->
            val out = ByteArrayOutputStream()
            codec.rewrite(
                OneByteAtATimeInputStream(src),
                out,
                "<ComicInfo />",
                1_700_000_000_000L,
                null,
                { _, _ -> },
                { false },
            )
            out.toByteArray()
        }
        assertContentEquals(
            outputs[0],
            outputs[1],
            "底层 InputStream 每次只返回 1 字节时，两边仍应识别 ZIP 并正常转写",
        )
    }

    @Test
    fun `native rewrite rejects a spill read that exceeds the buffer`() {
        val src = zipOf("001.jpg" to "HELLO".toByteArray(), deflated = setOf("001.jpg"))
        val spill = object : SpillStore {
            override fun create(): SpillSlot = object : SpillSlot {
                override fun write(bytes: ByteArray) {}
                override fun finishWrite() {}
                override fun read(buffer: ByteArray): Int = buffer.size + 1
                override fun discard() {}
            }
        }
        val ex = assertFailsWith<IOException>("SpillSlot.read 返回超出缓冲区的字节数时必须报 IOException") {
            PixFoldNative.rewriteCbz(
                input = ByteArrayInputStream(src),
                out = ByteArrayOutputStream(),
                comicInfoXml = "<ComicInfo />",
                timeMillis = 1_700_000_000_000L,
                utcOffsetSeconds = 28_800,
                inlineLimit = 1L,
                spillStore = spill,
                onEntryWritten = PixFoldNative.EntryProgress { _, _ -> },
                shouldStop = PixFoldNative.StopSignal { false },
            )
        }
        assertTrue("超过" in ex.message.orEmpty(), "应点明读取长度越界，实际：${ex.message}")
    }

    @Test
    fun `rewrite rejects duplicate page names with the same exception type`() {
        val src = rawZipOf(
            "001.jpg" to "A".toByteArray(),
            "001.jpg" to "B".toByteArray(),
        )
        for ((label, codec) in implementations) {
            val ex = assertFailsWith<ZipException>("$label 应拒绝重复条目名") {
                rewriteVia(codec, src)
            }
            assertTrue(
                "duplicate entry: 001.jpg" in ex.message.orEmpty(),
                "$label 的重名报错应点明条目，实际 ${ex.message}",
            )
        }
    }

    @Test
    fun `rewrite rejects a dropped stored entry with a bad crc from both implementations`() {
        val src = rawZipOf(
            "ComicInfo.xml" to "<old/>".toByteArray(),
            badCrc = setOf("ComicInfo.xml"),
        )
        for ((label, codec) in implementations) {
            assertFailsWith<IOException>("$label 应校验被丢弃条目的 CRC") {
                rewriteVia(codec, src)
            }
        }
    }

    @Test
    fun `rewrite rejects an invalid utf8 entry name from both implementations`() {
        val name = byteArrayOf(
            'c'.code.toByte(),
            'a'.code.toByte(),
            'f'.code.toByte(),
            0x82.toByte(),
            '.'.code.toByte(),
            'j'.code.toByte(),
            'p'.code.toByte(),
            'g'.code.toByte(),
        )
        val src = rawZipWithEntryName(name, "A".toByteArray())
        for ((label, codec) in implementations) {
            assertFailsWith<IllegalArgumentException>("$label 应拒绝非法 UTF-8 条目名") {
                rewriteVia(codec, src)
            }
        }
    }

    @Test
    fun `rewrite rejects an empty entry name from both implementations`() {
        val src = rawZipWithEntrySizes(
            name = ByteArray(0),
            payload = "A".toByteArray(),
            compressedSize = 1,
            uncompressedSize = 1,
        )
        for ((label, codec) in implementations) {
            assertFailsWith<IllegalArgumentException>("$label 应拒绝空条目名") {
                rewriteVia(codec, src)
            }
        }
    }

    @Test
    fun `rewrite checks cancellation before writing ComicInfo from both implementations`() {
        val src = zipOf("001.jpg" to "A".toByteArray())
        for ((name, codec) in implementations) {
            val progress = mutableListOf<Int>()
            val out = ByteArrayOutputStream()
            assertFailsWith<CancelledSignal>("$name 应立即取消") {
                codec.rewrite(
                    ByteArrayInputStream(src),
                    out,
                    "<ComicInfo />",
                    1_700_000_000_000L,
                    null,
                    { done, _ -> progress += done },
                    { true },
                )
            }
            assertTrue(progress.isEmpty(), "$name 首次取消前不得回调进度：$progress")
            assertEquals(0, out.size(), "$name 首次取消时不得写出任何字节")
        }
    }

    @Test
    fun `rewrite checks cancellation after skipping a directory entry from both implementations`() {
        val src = zipOf("pages/" to ByteArray(0))
        for ((name, codec) in implementations) {
            var calls = 0
            assertFailsWith<CancelledSignal>("$name 应在目录条目后的边界取消") {
                codec.rewrite(
                    ByteArrayInputStream(src),
                    ByteArrayOutputStream(),
                    "<ComicInfo />",
                    1_700_000_000_000L,
                    null,
                    { _, _ -> },
                    {
                        calls += 1
                        calls >= 3
                    },
                )
            }
            assertEquals(3, calls, "$name 应与 Rust 在每个条目边界检查取消")
        }
    }

    /** 测试用的内存 SpillStore。 */
    private class MemorySpillStore : SpillStore {
        override fun create(): SpillSlot = object : SpillSlot {
            private var data = ByteArrayOutputStream()
            private var readPos = 0
            private var buf = ByteArray(0)
            override fun write(bytes: ByteArray) { data.write(bytes) }
            override fun finishWrite() { buf = data.toByteArray(); readPos = 0 }
            override fun read(buffer: ByteArray): Int {
                val n = minOf(buffer.size, buf.size - readPos)
                if (n <= 0) return 0
                System.arraycopy(buf, readPos, buffer, 0, n)
                readPos += n
                return n
            }
            override fun discard() { data = ByteArrayOutputStream(); readPos = 0; buf = ByteArray(0) }
        }
    }

    private class CountingSpillStore : SpillStore {
        var created = 0
            private set
        private val delegate = MemorySpillStore()

        override fun create(): SpillSlot {
            created += 1
            return delegate.create()
        }
    }

    @Test
    fun `rewrite with a deflated entry produces byte identical output with a spill store`() {
        val src = zipOf("001.jpg" to "DEFLATED-PAYLOAD".toByteArray(), deflated = setOf("001.jpg"))
        val outputs = implementations.map { (_, codec) -> rewriteVia(codec, src, spill = MemorySpillStore()) }
        assertContentEquals(outputs[0], outputs[1])
    }

    @Test
    fun `rewrite discards a newly created spill slot when its first write fails from both implementations`() {
        val payload = ByteArray(8 * 1024 * 1024 + 1)
        val src = zipOf("001.jpg" to payload, deflated = setOf("001.jpg"))
        for ((name, codec) in implementations) {
            var discarded = 0
            val spill = object : SpillStore {
                override fun create(): SpillSlot = object : SpillSlot {
                    override fun write(bytes: ByteArray) {
                        throw IOException("spill write failed")
                    }

                    override fun finishWrite() {}
                    override fun read(buffer: ByteArray): Int = 0
                    override fun discard() {
                        discarded += 1
                    }
                }
            }
            val thrown = assertFailsWith<IOException>("$name 应传播首次 spill 写失败") {
                rewriteVia(codec, src, spill = spill)
            }
            assertTrue(
                "spill write failed" in thrown.message.orEmpty(),
                "$name 应保留原始异常，实际：${thrown.message}",
            )
            assertEquals(1, discarded, "$name 首次写失败后必须 discard 新槽位")
        }
    }

    @Test
    fun `rewrite reports progress identically`() {
        val src = zipOf("001.jpg" to "A".toByteArray(), "002.jpg" to "BB".toByteArray())
        val seen = mutableListOf<List<Int>>()
        for ((_, codec) in implementations) {
            val out = ByteArrayOutputStream()
            val list = mutableListOf<Int>()
            codec.rewrite(ByteArrayInputStream(src), out, "<ComicInfo />", 1_700_000_000_000L, null, { done, _ -> list += done }, { false })
            seen += list
        }
        assertEquals(seen[0], seen[1])
        assertEquals(listOf(1, 2, 3), seen[0])
    }

    @Test
    fun `rewrite preserves a stop predicate exception`() {
        val src = zipOf("001.jpg" to "A".toByteArray())
        for ((name, codec) in implementations) {
            val original = IllegalStateException("stop failed")
            val thrown = assertFailsWith<IllegalStateException>("$name 应保留原始异常") {
                codec.rewrite(
                    ByteArrayInputStream(src),
                    ByteArrayOutputStream(),
                    "<ComicInfo />",
                    1_700_000_000_000L,
                    null,
                    { _, _ -> },
                    { throw original },
                )
            }
            assertTrue(thrown === original, "$name 不应替换 shouldStop 抛出的异常")
        }
    }

    @Test
    fun `rewrite keeps a spill slot alive across GC`() {
        val payload = ByteArray(8 * 1024 * 1024 + 1) { (it % 17).toByte() }
        val src = zipOf("001.jpg" to payload, deflated = setOf("001.jpg"))
        val outputs = implementations.map { (_, codec) ->
            rewriteVia(codec, src, spill = GcSpillStore())
        }
        assertContentEquals(outputs[0], outputs[1])
    }

    private class GcSpillStore : SpillStore {
        override fun create(): SpillSlot = object : SpillSlot {
            private var data = ByteArrayOutputStream()
            private var bytes = ByteArray(0)
            private var readPos = 0

            override fun write(bytes: ByteArray) {
                System.gc()
                data.write(bytes)
            }

            override fun finishWrite() {
                System.gc()
                this.bytes = data.toByteArray()
                readPos = 0
            }

            override fun read(buffer: ByteArray): Int {
                System.gc()
                val n = minOf(buffer.size, bytes.size - readPos)
                if (n <= 0) return 0
                System.arraycopy(bytes, readPos, buffer, 0, n)
                readPos += n
                return n
            }

            override fun discard() {
                System.gc()
                data = ByteArrayOutputStream()
                bytes = ByteArray(0)
                readPos = 0
            }
        }
    }

    private class OneByteAtATimeInputStream(private val bytes: ByteArray) : InputStream() {
        private var pos = 0

        override fun read(): Int = if (pos < bytes.size) bytes[pos++].toInt() and 0xFF else -1

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (len == 0) return 0
            if (pos >= bytes.size) return -1
            b[off] = bytes[pos++]
            return 1
        }

        override fun available(): Int = 0
    }
}
