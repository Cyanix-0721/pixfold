package com.cyanix.pixfold.domain.pack

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.Inflater
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import java.util.concurrent.atomic.AtomicReference
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * 工作流 C 的转写契约。
 *
 * ## 为什么断言一律走 `ZipFile`
 *
 * `ZipInputStream` 只能看见本地头，看不见中央目录。而 CBZ 阅读器（以及本项目
 * `CbzReaderCompatTest`）看的是中央目录：条目顺序、method、size、crc 全在那里。
 * 用 `ZipInputStream` 断言"能读回来"会漏掉一类真实缺陷 —— 本地头说 STORED
 * 但中央目录记成 DEFLATED，`ZipInputStream` 照样读得出，阅读器却打不开。
 *
 * ## 为什么时间戳固定
 *
 * 与 [CbzWriterTest] 同一条理由：字节里含时间，取系统时钟会让同一输入产出不同字节。
 */
class CbzMetaRewriterTest {

    private val time = 1_700_000_000_000L
    private val xml = "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<ComicInfo />\n"

    private var tempDir: File? = null

    private fun spill(): File =
        tempDir ?: File.createTempFile("cbzmeta-test-", "").let {
            it.delete()
            it.mkdirs()
            tempDir = it
            it
        }

    @AfterTest
    fun cleanup() {
        tempDir?.deleteRecursively()
        tempDir = null
    }

    /** 造一个 ZIP。`deflated` 里的条目名用最高压缩率写。 */
    private fun zipped(
        vararg entries: Pair<String, ByteArray>,
        deflated: Set<String> = emptySet(),
    ): ByteArray {
        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { zip ->
            for ((name, data) in entries) {
                if (name in deflated) {
                    zip.setLevel(9)
                    val e = ZipEntry(name).apply { time = this@CbzMetaRewriterTest.time }
                    zip.putNextEntry(e)
                    zip.write(data)
                    zip.closeEntry()
                } else {
                    zip.setLevel(0)
                    val checksum = CRC32().apply { update(data) }.value
                    val e = ZipEntry(name).apply {
                        time = this@CbzMetaRewriterTest.time
                        method = ZipEntry.STORED
                        size = data.size.toLong()
                        compressedSize = data.size.toLong()
                        crc = checksum
                    }
                    zip.putNextEntry(e)
                    zip.write(data)
                    zip.closeEntry()
                }
            }
        }
        return bos.toByteArray()
    }

    private fun bytes(s: String) = s.toByteArray(Charsets.UTF_8)

    private fun fileOf(bytes: ByteArray): File {
        val f = File(spill(), "archive-" + System.nanoTime() + ".zip")
        f.writeBytes(bytes)
        return f
    }

    private fun rewrite(
        input: ByteArray,
        xml: String = this.xml,
        spillStore: SpillStore? = null,
        onEntryWritten: (Int, Int) -> Unit = { _, _ -> },
    ): ByteArray {
        val out = ByteArrayOutputStream()
        CbzMetaRewriter.rewrite(input.inputStream(), out, xml, time, spillStore, onEntryWritten)
        return out.toByteArray()
    }

    private fun names(bytes: ByteArray): List<String> =
        ZipFile(fileOf(bytes)).use { zip -> zip.entries().toList().map { it.name } }

    // T1
    @Test
    fun `an empty archive still yields exactly one ComicInfo`() {
        val empty = zipped()
        assertEquals(listOf("ComicInfo.xml"), names(rewrite(empty)))
    }

    // T2
    @Test
    fun `an old ComicInfo in the middle lands first and the rest keep order`() {
        val src = zipped(
            "001.jpg" to bytes("A"),
            "002.jpg" to bytes("B"),
            "ComicInfo.xml" to bytes("<old/>"),
            "003.jpg" to bytes("C"),
        )
        assertEquals(
            listOf("ComicInfo.xml", "001.jpg", "002.jpg", "003.jpg"),
            names(rewrite(src)),
        )
    }

    // T3
    @Test
    fun `two ComicInfo variants collapse into one`() {
        val src = zipped(
            "ComicInfo.xml" to bytes("<a/>"),
            "001.jpg" to bytes("A"),
            "comicinfo.xml" to bytes("<b/>"),
        )
        val out = names(rewrite(src))
        assertEquals(1, out.count { it.equals("ComicInfo.xml", ignoreCase = true) })
        assertEquals(listOf("ComicInfo.xml", "001.jpg"), out)
    }

    // T4
    @Test
    fun `the written XML is exactly the bytes we handed in`() {
        val out = rewrite(zipped("001.jpg" to bytes("A")), xml = "<ComicInfo><Title>新</Title></ComicInfo>")
        ZipFile(fileOf(out)).use { zip ->
            val text = zip.getInputStream(zip.getEntry("ComicInfo.xml")!!).readBytes().toString(Charsets.UTF_8)
            assertEquals("<ComicInfo><Title>新</Title></ComicInfo>", text)
        }
    }

    // T5
    @Test
    fun `every output entry is stored`() {
        val src = zipped("001.jpg" to bytes("A"), "002.jpg" to bytes("BB"))
        ZipFile(fileOf(rewrite(src))).use { zip ->
            zip.entries().toList().forEach { assertEquals(ZipEntry.STORED, it.method, "条目必须是 STORED：" + it.name) }
        }
    }

    // T6
    @Test
    fun `crc and size in the central directory match the real bytes`() {
        val payload = bytes("PAYLOAD-" + "x".repeat(100))
        val src = zipped("001.jpg" to payload)
        ZipFile(fileOf(rewrite(src))).use { zip ->
            val e = zip.getEntry("001.jpg")!!
            val real = zip.getInputStream(e).readBytes()
            assertContentEquals(payload, real)
            assertEquals(payload.size.toLong(), e.size)
            assertEquals(CRC32().apply { update(payload) }.value, e.crc)
        }
    }

    // T7
    @Test
    fun `deflated input entries become stored with identical bytes`() {
        val payload = bytes("DEFLATED-PAYLOAD")
        val src = zipped("001.jpg" to payload, deflated = setOf("001.jpg"))
        ZipFile(fileOf(rewrite(src, spillStore = TempFileSpillStore(spill())))).use { zip ->
            val e = zip.getEntry("001.jpg")!!
            assertEquals(ZipEntry.STORED, e.method)
            assertContentEquals(payload, zip.getInputStream(e).readBytes())
        }
    }

    // T8
    @Test
    fun `deflated input without a spill dir is rejected`() {
        val src = zipped("001.jpg" to bytes("P"), deflated = setOf("001.jpg"))
        assertFailsWith<IllegalStateException> { rewrite(src, spillStore = null) }
    }

    // T8b
    @Test
    fun `a file that is not a zip is rejected instead of being silently emptied`() {
        // 真机撞到的缺陷（2026-10-27）：ZipInputStream 对非 ZIP 输入不抛异常，
        // 只是 nextEntry 返回 null ⇒ 旧实现会产出「只含 ComicInfo 的包」并报成功，
        // 用户原来那份内容静默消失。
        val out = ByteArrayOutputStream()
        assertFailsWith<NotAZipException> {
            CbzMetaRewriter.rewrite(
                input = "not a zip at all".toByteArray(Charsets.UTF_8).inputStream(),
                out = out,
                comicInfoXml = xml,
                timeMillis = time,
                spillStore = null,
            )
        }
        assertEquals(0, out.size(), "拒绝时必须一个字节都不写，否则临时包里会留下半成品")
    }

    // T8c
    @Test
    fun `an empty file is rejected as not a zip`() {
        val out = ByteArrayOutputStream()
        assertFailsWith<NotAZipException> {
            CbzMetaRewriter.rewrite(ByteArrayInputStream(ByteArray(0)), out, xml, time, null)
        }
        assertEquals(0, out.size())
    }

    // T8d
    @Test
    fun `a file with a zip-like but broken header is rejected too`() {
        // 自解压包（exe 前缀）ZipInputStream 本来就读不出来 —— 与其静默清空，
        // 不如明确拒绝。这里用 PK 开头但三四字节不对的假头。
        val fake = byteArrayOf(0x50, 0x4B, 0x09, 0x09) + ByteArray(32)
        assertFailsWith<NotAZipException> {
            CbzMetaRewriter.rewrite(fake.inputStream(), ByteArrayOutputStream(), xml, time, null)
        }
    }

    // T9
    @Test
    fun `page entry names are preserved verbatim, never renumbered`() {
        val src = zipped("007.jpg" to bytes("A"), "cover.png" to bytes("C"))
        assertEquals(listOf("ComicInfo.xml", "007.jpg", "cover.png"), names(rewrite(src)))
    }

    // T10
    @Test
    fun `directory entries are dropped from the rewritten archive`() {
        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { zip ->
            zip.setLevel(0)
            zip.putNextEntry(
                ZipEntry("pages/").apply {
                    time = this@CbzMetaRewriterTest.time
                    method = ZipEntry.STORED
                    size = 0
                    compressedSize = 0
                    crc = 0
                },
            )
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("pages/001.jpg").apply {
                time = this@CbzMetaRewriterTest.time
                method = ZipEntry.STORED
                val data = bytes("A")
                size = 1
                compressedSize = 1
                crc = CRC32().apply { update(data) }.value
            })
            zip.write(bytes("A"))
            zip.closeEntry()
        }
        assertEquals(listOf("ComicInfo.xml", "pages/001.jpg"), names(rewrite(bos.toByteArray())))
    }

    // T11
    @Test
    fun `progress advances once per written entry`() {
        val seen = mutableListOf<Int>()
        rewrite(
            zipped("001.jpg" to bytes("A"), "002.jpg" to bytes("B")),
            onEntryWritten = { done, _ -> seen += done },
        )
        assertEquals(listOf(1, 2, 3), seen)
    }

    // T12
    @Test
    fun `neither the input nor the output stream is closed`() {
        val src = TrackingInput(zipped("001.jpg" to bytes("A")).inputStream())
        val out = TrackingOutput()
        val count = CbzMetaRewriter.rewrite(src, out, xml, time, null)
        assertEquals(2, count)
        assertTrue(!src.closed, "输入流归调用方，重写器不得关闭它")
        assertTrue(!out.closed, "输出流归调用方，重写器不得关闭它")
    }

    // T13: P1 #5 STORED 直通透传（超过 INLINE_LIMIT_BYTES 也不落盘、不依赖 spillStore）
    @Test
    fun `large stored entry with known size and crc streams directly without spill`() {
        val largeSize = (CbzMetaRewriter.INLINE_LIMIT_BYTES + 4096L).toInt()
        val payload = ByteArray(largeSize) { (it % 251).toByte() }
        val src = zipped(
            "001.jpg" to payload,
            "ComicInfo.xml" to bytes("<old/>"),
        )

        // spillStore = null：若没有走 STORED 直通流式透传，超过 8 MiB 会直接抛 IllegalStateException。
        val outFile = File(spill(), "direct-stored.cbz")
        val written = outFile.outputStream().use { fos ->
            CbzMetaRewriter.rewrite(
                input = src.inputStream(),
                out = fos,
                comicInfoXml = xml,
                timeMillis = time,
                spillStore = null,
            )
        }

        assertEquals(2, written)
        ZipFile(outFile).use { zip ->
            val entries = zip.entries().toList()
            assertEquals(listOf("ComicInfo.xml", "001.jpg"), entries.map { it.name })
            entries.forEach { assertEquals(ZipEntry.STORED, it.method) }
            val pageEntry = zip.getEntry("001.jpg")!!
            assertEquals(largeSize.toLong(), pageEntry.size)
            assertEquals(CRC32().apply { update(payload) }.value, pageEntry.crc)
            assertContentEquals(payload, zip.getInputStream(pageEntry).use { it.readBytes() })
        }
    }

    // T14: P1 #5 大体积 DEFLATED 条目仍走 spill 落盘并写成有效 STORED CBZ，且清理临时文件
    @Test
    fun `large deflated entry still spills to disk and rewrites as stored with ComicInfo first`() {
        val largeSize = (CbzMetaRewriter.INLINE_LIMIT_BYTES + 4096L).toInt()
        // 高度可压缩内容，输入 ZIP 极小但解压后 > 8 MiB，触发 spill 路径。
        val payload = ByteArray(largeSize) { ((it / 256) % 13).toByte() }
        val src = zipped(
            "001.jpg" to payload,
            "ComicInfo.xml" to bytes("<old/>"),
            deflated = setOf("001.jpg"),
        )

        val spillOnly = File(spill(), "spill-sub").apply { mkdirs() }
        val outFile = File(spill(), "deflated-spilled.cbz")
        val written = outFile.outputStream().use { fos ->
            CbzMetaRewriter.rewrite(
                input = src.inputStream(),
                out = fos,
                comicInfoXml = xml,
                timeMillis = time,
                spillStore = TempFileSpillStore(spillOnly),
            )
        }

        assertEquals(2, written)
        assertEquals(emptyList(), spillOnly.listFiles()?.toList().orEmpty(), "临时落盘文件必须清理干净")
        ZipFile(outFile).use { zip ->
            val entries = zip.entries().toList()
            assertEquals(listOf("ComicInfo.xml", "001.jpg"), entries.map { it.name })
            entries.forEach { assertEquals(ZipEntry.STORED, it.method) }
            val pageEntry = zip.getEntry("001.jpg")!!
            assertEquals(largeSize.toLong(), pageEntry.size)
            assertEquals(CRC32().apply { update(payload) }.value, pageEntry.crc)
            assertContentEquals(payload, zip.getInputStream(pageEntry).use { it.readBytes() })
        }
    }

    @Test
    fun `entry header validation rejects stored entries with data descriptors`() {
        val ex = assertFailsWith<IOException> {
            validateEntryHeader(flags = 0x0008, method = ZipEntry.STORED, name = "001.jpg")
        }
        assertTrue(
            "数据描述符" in ex.message.orEmpty(),
            "应点明 STORED 数据描述符，实际：${ex.message}",
        )
    }

    @Test
    fun `entry header validation allows deflated entries with data descriptors`() {
        validateEntryHeader(flags = 0x0008, method = ZipEntry.DEFLATED, name = "001.jpg")
    }

    @Test
    fun `entry header validation rejects encrypted flags`() {
        for (flags in listOf(0x0001, 0x0040, 0x2000)) {
            assertFailsWith<IOException> {
                validateEntryHeader(flags = flags, method = ZipEntry.STORED, name = "001.jpg")
            }
        }
    }

    @Test
    fun `entry header validation rejects unsafe paths and keeps lookalikes`() {
        for (name in listOf(
            "/abs.jpg",
            "../x.jpg",
            "a/../b.jpg",
            "a/..",
            "..\\x.jpg",
            "C:\\x.jpg",
            "C:x.jpg",
            "a\\..\\b.jpg",
            "a/./b.jpg",
            "a//b.jpg",
            "./a.jpg",
            "a/.",
            "a\\",
            "\\\\server\\share\\x.jpg",
        )) {
            val ex = assertFailsWith<ZipException> {
                validateEntryHeader(flags = 0, method = ZipEntry.STORED, name = name)
            }
            assertTrue("Invalid zip entry path" in ex.message.orEmpty())
        }
        for (name in listOf("foo..bar.jpg", "a/..b.jpg", "a/.../b.jpg")) {
            validateEntryHeader(flags = 0, method = ZipEntry.STORED, name = name)
        }
    }

    @Test
    fun `a deflated entry that requires a preset dictionary fails instead of looping`() {
        val input = rawForcedDeflatedLocalHeader()
        val dictionary = ByteArray(4096) { ((it * 31 + it / 7) % 251).toByte() }
        val inflater = Inflater(false)
        val zin = StrictZipInputStream(ByteArrayInputStream(input), inflater)
        val entry = zin.nextEntryStrict()
        assertEquals("001.jpg", entry?.name)
        inflater.setInput(deflateZlibWithDictionary(dictionary.copyOf(), dictionary))
        val failure = AtomicReference<Throwable?>()
        val worker = Thread(
            {
                try {
                    zin.read(ByteArray(16))
                } catch (error: Throwable) {
                    failure.set(error)
                }
            },
            "needs-dictionary-rewrite",
        ).apply { isDaemon = true }
        worker.start()
        worker.join(3_000)
        assertTrue(!worker.isAlive, "needsDictionary 时应快速报错，不能死循环")
        val thrown = failure.get()
        assertTrue(
            thrown is ZipException,
            "应报 ZipException，实际：$thrown",
        )
        inflater.end()
    }

    private fun rawForcedDeflatedLocalHeader(): ByteArray {
        val name = "001.jpg".toByteArray(Charsets.UTF_8)
        val out = ByteArrayOutputStream()
        writeU32(out, 0x0403_4b50L)
        writeU16(out, 45)
        writeU16(out, 0x0008)
        writeU16(out, ZipEntry.DEFLATED)
        writeU32(out, 0)
        writeU32(out, 0)
        writeU32(out, 0)
        writeU32(out, 0)
        writeU16(out, name.size)
        writeU16(out, 0)
        out.write(name)
        return out.toByteArray()
    }

    private fun deflateZlibWithDictionary(payload: ByteArray, dictionary: ByteArray): ByteArray {
        val deflater = Deflater(Deflater.DEFAULT_COMPRESSION, false)
        deflater.setDictionary(dictionary)
        deflater.setInput(payload)
        deflater.finish()
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(1024)
        try {
            while (!deflater.finished()) {
                val n = deflater.deflate(buffer)
                if (n > 0) out.write(buffer, 0, n)
            }
        } finally {
            deflater.end()
        }
        return out.toByteArray()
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

    private class TrackingInput(private val inner: InputStream) : InputStream() {
        var closed = false
        override fun read(): Int = inner.read()
        override fun read(b: ByteArray, off: Int, len: Int): Int = inner.read(b, off, len)
        override fun close() { closed = true }
    }

    private class TrackingOutput : OutputStream() {
        var closed = false
        val bytes = ByteArrayOutputStream()
        override fun write(b: Int) = bytes.write(b)
        override fun write(b: ByteArray, off: Int, len: Int) = bytes.write(b, off, len)
        override fun close() { closed = true }
    }
}
