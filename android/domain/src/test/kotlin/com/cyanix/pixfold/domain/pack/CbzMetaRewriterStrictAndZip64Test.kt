package com.cyanix.pixfold.domain.pack

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipFile
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * [CbzMetaRewriter] 与 [StrictZipInputStream] 的严格结构校验、Zip64、强制 Zip64 数据描述符、
 * 取消边界与 spill 落盘契约测试（纯 JVM，与 Rust `pixfold-core` 转写边界同源）。
 */
class CbzMetaRewriterStrictAndZip64Test {

    private val time = 1_700_000_000_000L
    private val xml = "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n<ComicInfo />\n"

    private var tempDir: File? = null

    private fun dir(): File =
        tempDir ?: File.createTempFile("cbzmeta-strict-", "").let {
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

    private fun crc32Of(data: ByteArray): Long = CRC32().apply { update(data) }.value

    private fun deflateRaw(payload: ByteArray): ByteArray {
        val deflater = Deflater(Deflater.DEFAULT_COMPRESSION, true)
        deflater.setInput(payload)
        deflater.finish()
        val out = ByteArrayOutputStream()
        val buf = ByteArray(1024)
        try {
            while (!deflater.finished()) {
                val n = deflater.deflate(buf)
                if (n > 0) out.write(buf, 0, n)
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
        for (shift in 0..24 step 8) {
            out.write(((value ushr shift) and 0xFF).toInt())
        }
    }

    private fun writeU64(out: ByteArrayOutputStream, value: Long) {
        for (shift in 0..56 step 8) {
            out.write(((value ushr shift) and 0xFF).toInt())
        }
    }

    private fun putU16(bytes: ByteArray, off: Int, value: Int) {
        bytes[off] = (value and 0xFF).toByte()
        bytes[off + 1] = ((value ushr 8) and 0xFF).toByte()
    }

    private fun putU32(bytes: ByteArray, off: Int, value: Long) {
        for (i in 0..3) bytes[off + i] = ((value ushr (i * 8)) and 0xFF).toByte()
    }

    private fun putU64(bytes: ByteArray, off: Int, value: Long) {
        for (i in 0..7) bytes[off + i] = ((value ushr (i * 8)) and 0xFF).toByte()
    }

    private data class CentralSpec(
        val name: ByteArray,
        val crc: Long,
        val compressedSize: Long,
        val uncompressedSize: Long,
        val localOffset: Long,
        val diskStart: Int = 0,
        val flags: Int = 0x0800,
        val method: Int = ZipEntry.STORED,
        val extra: ByteArray = ByteArray(0),
        val comment: ByteArray = ByteArray(0),
    )

    private fun rawLocalHeader(
        name: ByteArray,
        payload: ByteArray,
        version: Int = 20,
        flags: Int = 0x0800,
        method: Int = ZipEntry.STORED,
        crc: Long = crc32Of(payload),
        compressedSize: Long = payload.size.toLong(),
        uncompressedSize: Long = payload.size.toLong(),
        extra: ByteArray = ByteArray(0),
    ): ByteArray {
        val out = ByteArrayOutputStream()
        writeU32(out, 0x0403_4b50L)
        writeU16(out, version)
        writeU16(out, flags)
        writeU16(out, method)
        writeU32(out, 0)
        writeU32(out, crc)
        writeU32(out, compressedSize)
        writeU32(out, uncompressedSize)
        writeU16(out, name.size)
        writeU16(out, extra.size)
        out.write(name)
        out.write(extra)
        out.write(payload)
        return out.toByteArray()
    }

    private fun rawCentralEntry(spec: CentralSpec): ByteArray {
        val out = ByteArrayOutputStream()
        writeU32(out, 0x0201_4b50L)
        writeU16(out, 20)
        writeU16(out, 20)
        writeU16(out, spec.flags)
        writeU16(out, spec.method)
        writeU32(out, 0)
        writeU32(out, spec.crc)
        writeU32(out, spec.compressedSize)
        writeU32(out, spec.uncompressedSize)
        writeU16(out, spec.name.size)
        writeU16(out, spec.extra.size)
        writeU16(out, spec.comment.size)
        writeU16(out, spec.diskStart)
        writeU16(out, 0)
        writeU32(out, 0)
        writeU32(out, spec.localOffset)
        out.write(spec.name)
        out.write(spec.extra)
        out.write(spec.comment)
        return out.toByteArray()
    }

    private fun rawEocd(
        count: Int,
        cdSize: Long,
        cdOffset: Long,
        disk: Int = 0,
        cdStartDisk: Int = 0,
        entriesOnDisk: Int = count,
        comment: ByteArray = ByteArray(0),
    ): ByteArray {
        val out = ByteArrayOutputStream()
        writeU32(out, 0x0605_4b50L)
        writeU16(out, disk)
        writeU16(out, cdStartDisk)
        writeU16(out, entriesOnDisk)
        writeU16(out, count)
        writeU32(out, cdSize)
        writeU32(out, cdOffset)
        writeU16(out, comment.size)
        out.write(comment)
        return out.toByteArray()
    }

    private fun buildZip64Tail(
        specs: List<CentralSpec>,
        cdOffset: Long,
        zip64RecordExtra: ByteArray = ByteArray(0),
        eocdUseSentinels: Boolean = true,
        eocdComment: ByteArray = ByteArray(0),
    ): ByteArray {
        val cd = ByteArrayOutputStream()
        specs.forEach { cd.write(rawCentralEntry(it)) }
        val cdBytes = cd.toByteArray()
        val zip64Offset = cdOffset + cdBytes.size

        val out = ByteArrayOutputStream()
        out.write(cdBytes)
        // Zip64 EOCD
        writeU32(out, 0x0606_4b50L)
        writeU64(out, 44L + zip64RecordExtra.size)
        writeU16(out, 45)
        writeU16(out, 45)
        writeU32(out, 0)
        writeU32(out, 0)
        writeU64(out, specs.size.toLong())
        writeU64(out, specs.size.toLong())
        writeU64(out, cdBytes.size.toLong())
        writeU64(out, cdOffset)
        out.write(zip64RecordExtra)
        // Zip64 Locator
        writeU32(out, 0x0706_4b50L)
        writeU32(out, 0)
        writeU64(out, zip64Offset)
        writeU32(out, 1)
        // EOCD
        out.write(
            rawEocd(
                count = if (eocdUseSentinels) 0xFFFF else specs.size,
                cdSize = if (eocdUseSentinels) 0xFFFF_FFFFL else cdBytes.size.toLong(),
                cdOffset = if (eocdUseSentinels) 0xFFFF_FFFFL else cdOffset,
                comment = eocdComment,
            ),
        )
        return out.toByteArray()
    }

    private fun buildDeflatedWithDescriptor(
        name: String,
        payload: ByteArray,
        version: Int,
        signed: Boolean,
        zip64Descriptor: Boolean,
        extra: ByteArray = ByteArray(0),
        corruptCrc: Boolean = false,
        corruptCompressedSize: Boolean = false,
        corruptUncompressedSize: Boolean = false,
    ): Pair<ByteArray, CentralSpec> {
        val compressed = deflateRaw(payload)
        val realCrc = crc32Of(payload)
        val descCrc = if (corruptCrc) realCrc xor 0xFFL else realCrc
        val descCsize = compressed.size.toLong() + if (corruptCompressedSize) 1L else 0L
        val descUsize = payload.size.toLong() + if (corruptUncompressedSize) 1L else 0L

        val local = ByteArrayOutputStream()
        local.write(
            rawLocalHeader(
                name = name.toByteArray(Charsets.UTF_8),
                payload = compressed,
                version = version,
                flags = 0x0808,
                method = ZipEntry.DEFLATED,
                crc = 0,
                compressedSize = 0,
                uncompressedSize = 0,
                extra = extra,
            ),
        )
        if (signed) writeU32(local, 0x0807_4b50L)
        writeU32(local, descCrc)
        if (zip64Descriptor) {
            writeU64(local, descCsize)
            writeU64(local, descUsize)
        } else {
            writeU32(local, descCsize)
            writeU32(local, descUsize)
        }
        val spec = CentralSpec(
            name = name.toByteArray(Charsets.UTF_8),
            crc = realCrc,
            compressedSize = compressed.size.toLong(),
            uncompressedSize = payload.size.toLong(),
            localOffset = 0L,
            flags = 0x0808,
            method = ZipEntry.DEFLATED,
        )
        return local.toByteArray() to spec
    }

    private fun buildSingleStoredZip(
        name: String = "001.jpg",
        payload: ByteArray = "hello".toByteArray(),
        extra: ByteArray = ByteArray(0),
        cdExtra: ByteArray = ByteArray(0),
        cdComment: ByteArray = ByteArray(0),
        eocdComment: ByteArray = ByteArray(0),
        useZip64Tail: Boolean = false,
    ): ByteArray {
        val local = rawLocalHeader(name.toByteArray(), payload, extra = extra)
        val spec = CentralSpec(
            name = name.toByteArray(),
            crc = crc32Of(payload),
            compressedSize = payload.size.toLong(),
            uncompressedSize = payload.size.toLong(),
            localOffset = 0,
            extra = cdExtra,
            comment = cdComment,
        )
        return if (useZip64Tail) {
            local + buildZip64Tail(listOf(spec), local.size.toLong(), eocdComment = eocdComment)
        } else {
            val cd = rawCentralEntry(spec)
            local + cd + rawEocd(1, cd.size.toLong(), local.size.toLong(), comment = eocdComment)
        }
    }

    private fun memorySpill(): SpillStore = SpillStore {
        object : SpillSlot {
            private val buf = ByteArrayOutputStream()
            private var reader: ByteArrayInputStream? = null
            override fun write(bytes: ByteArray) = buf.write(bytes)
            override fun finishWrite() {
                reader = ByteArrayInputStream(buf.toByteArray())
            }
            override fun read(buffer: ByteArray): Int = reader!!.read(buffer).coerceAtLeast(0)
            override fun discard() = buf.reset()
        }
    }

    private fun readZipEntries(bytes: ByteArray): Map<String, Pair<ZipEntry, ByteArray>> {
        val file = File(dir(), "out-${System.nanoTime()}.cbz").apply { writeBytes(bytes) }
        return ZipFile(file).use { zf ->
            zf.entries().toList().associate { e ->
                e.name to (e to zf.getInputStream(e).use { it.readBytes() })
            }
        }
    }

    // ==================== 1. 基础边界：时间戳、22B 空 EOCD、分片流、输出元数据 ====================

    @Test
    fun `rejects non positive timestamp before reading`() {
        assertFailsWith<IllegalArgumentException> {
            CbzMetaRewriter.rewrite(ByteArrayInputStream(ByteArray(0)), ByteArrayOutputStream(), xml, 0L, null)
        }
        assertFailsWith<IllegalArgumentException> {
            CbzMetaRewriter.rewrite(ByteArrayInputStream(ByteArray(0)), ByteArrayOutputStream(), xml, -5L, null)
        }
    }

    @Test
    fun `accepts 22 byte empty EOCD via 1-byte chunked stream and rejects 21 byte or spanned magic`() {
        val validEmpty = rawEocd(0, 0, 0)
        assertEquals(22, validEmpty.size)
        // 每次只吐 1 字节的流，钉死 head 填满循环
        val trickle = object : InputStream() {
            private var pos = 0
            override fun read(): Int = if (pos < validEmpty.size) validEmpty[pos++].toInt() and 0xFF else -1
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (pos >= validEmpty.size) return -1
                b[off] = validEmpty[pos++]
                return 1
            }
        }
        val out = ByteArrayOutputStream()
        assertEquals(1, CbzMetaRewriter.rewrite(trickle, out, xml, time, null))
        val entries = readZipEntries(out.toByteArray())
        assertEquals(setOf("ComicInfo.xml"), entries.keys)
        assertEquals(time, entries.getValue("ComicInfo.xml").first.time)

        // 21 字节截断 EOCD 与 4 字节 EOCD 均应拒绝且写 0 字节
        for (len in listOf(4, 21)) {
            val truncatedOut = ByteArrayOutputStream()
            assertFailsWith<NotAZipException> {
                CbzMetaRewriter.rewrite(validEmpty.copyOf(len).inputStream(), truncatedOut, xml, time, null)
            }
            assertEquals(0, truncatedOut.size())
        }

        // 跨卷分片魔数 PK\x07\x08 必须拒绝
        val spanned = byteArrayOf(0x50, 0x4B, 0x07, 0x08) + ByteArray(24)
        assertFailsWith<NotAZipException> {
            CbzMetaRewriter.rewrite(spanned.inputStream(), ByteArrayOutputStream(), xml, time, null)
        }
    }

    @Test
    fun `output entries carry exact time size compressedSize and crc for both stored and deflated inputs`() {
        val storedPayload = "STORED-DATA".toByteArray()
        val deflatedPayload = "DEFLATED-DATA-".repeat(20).toByteArray()
        val local1 = rawLocalHeader("001.jpg".toByteArray(), storedPayload)
        val compressed2 = deflateRaw(deflatedPayload)
        val local2 = rawLocalHeader(
            name = "002.jpg".toByteArray(),
            payload = compressed2,
            method = ZipEntry.DEFLATED,
            crc = crc32Of(deflatedPayload),
            compressedSize = compressed2.size.toLong(),
            uncompressedSize = deflatedPayload.size.toLong(),
        )
        val spec1 = CentralSpec("001.jpg".toByteArray(), crc32Of(storedPayload), storedPayload.size.toLong(), storedPayload.size.toLong(), 0)
        val spec2 = CentralSpec("002.jpg".toByteArray(), crc32Of(deflatedPayload), compressed2.size.toLong(), deflatedPayload.size.toLong(), local1.size.toLong(), method = ZipEntry.DEFLATED)
        val cd = rawCentralEntry(spec1) + rawCentralEntry(spec2)
        val input = local1 + local2 + cd + rawEocd(2, cd.size.toLong(), (local1.size + local2.size).toLong())

        val out = ByteArrayOutputStream()
        assertEquals(3, CbzMetaRewriter.rewrite(input.inputStream(), out, xml, time, memorySpill()))
        val entries = readZipEntries(out.toByteArray())

        for ((name, expectedBytes) in listOf(
            "ComicInfo.xml" to xml.toByteArray(),
            "001.jpg" to storedPayload,
            "002.jpg" to deflatedPayload,
        )) {
            val (entry, data) = entries.getValue(name)
            assertEquals(ZipEntry.STORED, entry.method)
            assertEquals(time, entry.time, "$name 必须写入显式时间戳")
            assertEquals(expectedBytes.size.toLong(), entry.size)
            assertEquals(expectedBytes.size.toLong(), entry.compressedSize)
            assertEquals(crc32Of(expectedBytes), entry.crc)
            assertContentEquals(expectedBytes, data)
        }
    }

    // ==================== 2. 取消与 spill 边界（多块写入、create 返回 null、失败清理） ====================

    @Test
    fun `cancellation stops before ComicInfo and at subsequent entry boundaries`() {
        val input = buildSingleStoredZip("001.jpg", "A".toByteArray())
        val out0 = ByteArrayOutputStream()
        assertFailsWith<CancelledSignal> {
            CbzMetaRewriter.rewrite(input.inputStream(), out0, xml, time, null, shouldStop = { true })
        }
        assertEquals(0, out0.size(), "入口取消不得写任何字节")

        var calls = 0
        val writtenProgress = mutableListOf<Int>()
        assertFailsWith<CancelledSignal> {
            CbzMetaRewriter.rewrite(
                input.inputStream(),
                ByteArrayOutputStream(),
                xml,
                time,
                null,
                onEntryWritten = { done, _ -> writtenProgress += done },
                shouldStop = { calls++ == 1 },
            )
        }
        assertEquals(listOf(1), writtenProgress)
    }

    @Test
    fun `deflated entry larger than inline limit spills across multiple chunks and discards on failure`() {
        // 超过 INLINE_LIMIT_BYTES + 200 KiB，确保触发 spill 创建 + 多次后续 slot.write 调用
        val bigSize = (CbzMetaRewriter.INLINE_LIMIT_BYTES + 200 * 1024L).toInt()
        val payload = ByteArray(bigSize) { ((it / 512) % 7).toByte() }
        val compressed = deflateRaw(payload)
        val local = rawLocalHeader(
            name = "big.jpg".toByteArray(),
            payload = compressed,
            method = ZipEntry.DEFLATED,
            crc = crc32Of(payload),
            compressedSize = compressed.size.toLong(),
            uncompressedSize = payload.size.toLong(),
        )
        val spec = CentralSpec(
            name = "big.jpg".toByteArray(),
            crc = crc32Of(payload),
            compressedSize = compressed.size.toLong(),
            uncompressedSize = payload.size.toLong(),
            localOffset = 0,
            method = ZipEntry.DEFLATED,
        )
        val cd = rawCentralEntry(spec)
        val archive = local + cd + rawEocd(1, cd.size.toLong(), local.size.toLong())

        // 1. spillStore = null 时超限必须拒
        assertFailsWith<IllegalStateException> {
            CbzMetaRewriter.rewrite(archive.inputStream(), ByteArrayOutputStream(), xml, time, null)
        }

        // 2. spillStore.create() 返回 null 时必须拒
        assertFailsWith<IllegalStateException> {
            CbzMetaRewriter.rewrite(archive.inputStream(), ByteArrayOutputStream(), xml, time, SpillStore { null })
        }

        // 3. 正常多块写入并记录 writeCalls > 2 且结束时调用 discard()
        var writeCalls = 0
        var discarded = false
        val trackingSpill = SpillStore {
            object : SpillSlot {
                private val buf = ByteArrayOutputStream()
                private var reader: ByteArrayInputStream? = null
                override fun write(bytes: ByteArray) {
                    writeCalls++
                    buf.write(bytes)
                }
                override fun finishWrite() {
                    reader = ByteArrayInputStream(buf.toByteArray())
                }
                override fun read(buffer: ByteArray): Int = reader!!.read(buffer).coerceAtLeast(0)
                override fun discard() {
                    discarded = true
                    buf.reset()
                }
            }
        }
        val out = ByteArrayOutputStream()
        assertEquals(2, CbzMetaRewriter.rewrite(archive.inputStream(), out, xml, time, trackingSpill))
        assertTrue(writeCalls >= 4, "应先倒出 mem 再连续写多块到 spill，实际 $writeCalls 次")
        assertTrue(discarded, "完成后必须调用 discard 清理槽位")
        val entries = readZipEntries(out.toByteArray())
        assertContentEquals(payload, entries.getValue("big.jpg").second)
    }

    // ==================== 3. 强制 Zip64 数据描述符（含 0 字节回归！） ====================

    @Test
    fun `regression zero byte deflated entry with Zip64 and narrow descriptors succeeds in all combinations`() {
        val nextPayload = "after-empty-entry".toByteArray()
        for (signed in listOf(false, true)) {
            for (zip64Desc in listOf(false, true)) {
                val (emptyLocal, emptySpec) = buildDeflatedWithDescriptor(
                    name = "000-empty.jpg",
                    payload = ByteArray(0),
                    version = 45,
                    signed = signed,
                    zip64Descriptor = zip64Desc,
                )
                val nextLocal = rawLocalHeader("001-next.jpg".toByteArray(), nextPayload)
                val nextSpec = CentralSpec(
                    name = "001-next.jpg".toByteArray(),
                    crc = crc32Of(nextPayload),
                    compressedSize = nextPayload.size.toLong(),
                    uncompressedSize = nextPayload.size.toLong(),
                    localOffset = emptyLocal.size.toLong(),
                )
                // 场景 A：0 字节条目后紧接另一个本地条目
                val bodyA = emptyLocal + nextLocal
                val zipA = bodyA + buildZip64Tail(listOf(emptySpec, nextSpec), bodyA.size.toLong())
                val outA = ByteArrayOutputStream()
                assertEquals(
                    3,
                    CbzMetaRewriter.rewrite(zipA.inputStream(), outA, xml, time, memorySpill()),
                    "empty-before-local signed=$signed zip64Desc=$zip64Desc",
                )
                val entriesA = readZipEntries(outA.toByteArray())
                assertEquals(listOf("ComicInfo.xml", "000-empty.jpg", "001-next.jpg"), entriesA.keys.toList())
                assertContentEquals(ByteArray(0), entriesA.getValue("000-empty.jpg").second)
                assertContentEquals(nextPayload, entriesA.getValue("001-next.jpg").second)

                // 场景 B：0 字节条目为末尾条目，紧接中央目录
                val zipB = emptyLocal + buildZip64Tail(listOf(emptySpec), emptyLocal.size.toLong())
                val outB = ByteArrayOutputStream()
                assertEquals(
                    2,
                    CbzMetaRewriter.rewrite(zipB.inputStream(), outB, xml, time, memorySpill()),
                    "empty-before-central signed=$signed zip64Desc=$zip64Desc",
                )
                val entriesB = readZipEntries(outB.toByteArray())
                assertEquals(listOf("ComicInfo.xml", "000-empty.jpg"), entriesB.keys.toList())
            }
        }
    }

    @Test
    fun `forced Zip64 data descriptor reads non-empty entries, skips dropped ComicInfo, and rejects corruption`() {
        val payload = "ZIP64-DESC-CONTENT-".repeat(100).toByteArray()
        for (signed in listOf(false, true)) {
            for (zip64Desc in listOf(false, true)) {
                val (ciLocal, ciSpec) = buildDeflatedWithDescriptor(
                    name = "ComicInfo.xml",
                    payload = "<old/>".toByteArray(),
                    version = 45,
                    signed = signed,
                    zip64Descriptor = zip64Desc,
                )
                val (pageLocal, pageSpec0) = buildDeflatedWithDescriptor(
                    name = "001.jpg",
                    payload = payload,
                    version = 45,
                    signed = signed,
                    zip64Descriptor = zip64Desc,
                )
                val pageSpec = pageSpec0.copy(localOffset = ciLocal.size.toLong())
                val body = ciLocal + pageLocal
                val archive = body + buildZip64Tail(listOf(ciSpec, pageSpec), body.size.toLong())

                val out = ByteArrayOutputStream()
                assertEquals(2, CbzMetaRewriter.rewrite(archive.inputStream(), out, xml, time, memorySpill()))
                val entries = readZipEntries(out.toByteArray())
                assertContentEquals(payload, entries.getValue("001.jpg").second)
            }
        }

        // 坏 CRC / 坏压缩大小 / 坏未压缩大小 / 截断描述符均应抛异常
        for (case in listOf(
            Triple(true, false, false),
            Triple(false, true, false),
            Triple(false, false, true),
        )) {
            val (local, spec) = buildDeflatedWithDescriptor(
                name = "001.jpg",
                payload = payload,
                version = 45,
                signed = true,
                zip64Descriptor = true,
                corruptCrc = case.first,
                corruptCompressedSize = case.second,
                corruptUncompressedSize = case.third,
            )
            val bad = local + buildZip64Tail(listOf(spec), local.size.toLong())
            assertFailsWith<ZipException> {
                CbzMetaRewriter.rewrite(bad.inputStream(), ByteArrayOutputStream(), xml, time, memorySpill())
            }
        }

        // 截断 Zip64 描述符与损坏 DEFLATE 流均应报错
        val (localFull, _) = buildDeflatedWithDescriptor("001.jpg", payload, 45, signed = true, zip64Descriptor = true)
        assertFailsWith<IOException> {
            CbzMetaRewriter.rewrite(localFull.copyOf(localFull.size - 5).inputStream(), ByteArrayOutputStream(), xml, time, memorySpill())
        }
        val corruptDeflateLocal = rawLocalHeader(
            name = "001.jpg".toByteArray(),
            payload = byteArrayOf(0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte()),
            version = 45,
            flags = 0x0808,
            method = ZipEntry.DEFLATED,
            crc = 0,
            compressedSize = 0,
            uncompressedSize = 0,
        )
        assertFailsWith<ZipException> {
            CbzMetaRewriter.rewrite(corruptDeflateLocal.inputStream(), ByteArrayOutputStream(), xml, time, memorySpill())
        }
    }

    @Test
    fun `StrictZipInputStream forced Zip64 read enforces bounds zero-len and eof`() {
        val (local, spec) = buildDeflatedWithDescriptor("001.jpg", "abc".toByteArray(), 45, signed = true, zip64Descriptor = true)
        val archive = local + buildZip64Tail(listOf(spec), local.size.toLong())
        val zin = StrictZipInputStream(archive.inputStream())
        assertEquals("001.jpg", zin.nextEntryStrict()?.name)
        val buf = ByteArray(4)
        assertFailsWith<IndexOutOfBoundsException> { zin.read(buf, -1, 1) }
        assertFailsWith<IndexOutOfBoundsException> { zin.read(buf, 0, -1) }
        assertFailsWith<IndexOutOfBoundsException> { zin.read(buf, 3, 2) }
        assertEquals(0, zin.read(buf, 0, 0))
        val got = ByteArrayOutputStream()
        while (true) {
            val n = zin.read(buf, 0, buf.size)
            if (n < 0) break
            got.write(buf, 0, n)
        }
        assertEquals("abc", got.toString(Charsets.UTF_8.name()))
        assertEquals(-1, zin.read(buf, 0, buf.size), "EOF 后重复读应仍返回 -1")
        assertEquals(null, zin.nextEntryStrict())
    }

    // ==================== 4. Zip64 本地 extra、中央目录 extra、Zip64 EOCD & locator ====================

    @Test
    fun `validates Zip64 EOCD with extensible data, non-sentinel EOCD, archive comment, and CD comment`() {
        val payload = "zip64-tail-ok".toByteArray()
        val local = rawLocalHeader("001.jpg".toByteArray(), payload)
        val spec = CentralSpec(
            name = "001.jpg".toByteArray(),
            crc = crc32Of(payload),
            compressedSize = payload.size.toLong(),
            uncompressedSize = payload.size.toLong(),
            localOffset = 0,
            comment = "entry-comment".toByteArray(),
        )
        // 带 Zip64 扩展数据段 + 非哨兵 EOCD 匹配值 + EOCD 注释
        val archive = local + buildZip64Tail(
            specs = listOf(spec),
            cdOffset = local.size.toLong(),
            zip64RecordExtra = "extensible-sector".toByteArray(),
            eocdUseSentinels = false,
            eocdComment = "archive-comment".toByteArray(),
        )
        val out = ByteArrayOutputStream()
        assertEquals(2, CbzMetaRewriter.rewrite(archive.inputStream(), out, xml, time, null))
        assertContentEquals(payload, readZipEntries(out.toByteArray()).getValue("001.jpg").second)
    }

    @Test
    fun `parses Zip64 extra fields in local header and central directory and rejects truncated Zip64 extras`() {
        val payload = "xyz".toByteArray()
        // 带前置其它 extra(0x5455) + Zip64 extra(0x0001) 的中央目录项（全四个哨兵）
        val otherExtra = byteArrayOf(0x55, 0x54, 5, 0, 1, 0, 0, 0, 0)
        fun zip64CentralExtra(usize: Long?, csize: Long?, offset: Long?, disk: Long?): ByteArray {
            val data = ByteArrayOutputStream()
            if (usize != null) writeU64(data, usize)
            if (csize != null) writeU64(data, csize)
            if (offset != null) writeU64(data, offset)
            if (disk != null) writeU32(data, disk)
            val raw = data.toByteArray()
            val out = ByteArrayOutputStream()
            out.write(otherExtra)
            writeU16(out, 0x0001)
            writeU16(out, raw.size)
            out.write(raw)
            return out.toByteArray()
        }

        val local = rawLocalHeader("001.jpg".toByteArray(), payload)
        val fullCdSpec = CentralSpec(
            name = "001.jpg".toByteArray(),
            crc = crc32Of(payload),
            compressedSize = 0xFFFF_FFFFL,
            uncompressedSize = 0xFFFF_FFFFL,
            localOffset = 0xFFFF_FFFFL,
            diskStart = 0xFFFF,
            extra = zip64CentralExtra(3L, 3L, 0L, 0L),
        )
        val validZip64Cd = local + buildZip64Tail(listOf(fullCdSpec), local.size.toLong())
        val out = ByteArrayOutputStream()
        assertEquals(2, CbzMetaRewriter.rewrite(validZip64Cd.inputStream(), out, xml, time, null))
        assertContentEquals(payload, readZipEntries(out.toByteArray()).getValue("001.jpg").second)

        // 中央目录 Zip64 extra 缺少对应字段或 diskStart != 0 时必须拒绝
        val badSpecs = listOf(
            fullCdSpec.copy(extra = ByteArray(0)), // 缺 0x0001
            fullCdSpec.copy(extra = zip64CentralExtra(null, null, null, null)), // 缺 usize
            fullCdSpec.copy(extra = zip64CentralExtra(3L, null, null, null)), // 缺 csize
            fullCdSpec.copy(extra = zip64CentralExtra(3L, 3L, null, null)), // 缺 offset
            fullCdSpec.copy(extra = zip64CentralExtra(3L, 3L, 0L, null)), // 缺 diskStart
            fullCdSpec.copy(extra = zip64CentralExtra(3L, 3L, 0L, 2L)), // diskStart = 2 != 0
            // 畸形 extra 长度越界
            fullCdSpec.copy(extra = byteArrayOf(0x01, 0x00, 0x20, 0x00, 1, 2)),
        )
        for (spec in badSpecs) {
            val bad = local + buildZip64Tail(listOf(spec), local.size.toLong())
            assertFailsWith<IOException> {
                CbzMetaRewriter.rewrite(bad.inputStream(), ByteArrayOutputStream(), xml, time, null)
            }
        }

        // 本地头 Zip64 extra：含前置 extra、单 compressed 哨兵(8B / 16B)、单 uncompressed 哨兵、双哨兵与截断拒绝
        fun localExtra(vararg values: Long): ByteArray {
            val data = ByteArrayOutputStream()
            values.forEach { writeU64(data, it) }
            val raw = data.toByteArray()
            val out = ByteArrayOutputStream()
            out.write(otherExtra)
            writeU16(out, 0x0001)
            writeU16(out, raw.size)
            out.write(raw)
            return out.toByteArray()
        }
        val goodSpec = CentralSpec("001.jpg".toByteArray(), crc32Of(payload), 3L, 3L, 0L)
        val validLocalCases = listOf(
            Triple(0xFFFF_FFFFL, 0xFFFF_FFFFL, localExtra(3L, 3L)),
            Triple(3L, 0xFFFF_FFFFL, localExtra(3L, 3L)),
            Triple(0xFFFF_FFFFL, 3L, localExtra(3L)),
            Triple(0xFFFF_FFFFL, 3L, localExtra(3L, 3L)),
        )
        for ((csize, usize, extra) in validLocalCases) {
            val loc = rawLocalHeader(
                "001.jpg".toByteArray(),
                payload,
                version = 45,
                compressedSize = csize,
                uncompressedSize = usize,
                extra = extra,
            )
            val archive = loc + buildZip64Tail(listOf(goodSpec), loc.size.toLong())
            val result = ByteArrayOutputStream()
            assertEquals(2, CbzMetaRewriter.rewrite(archive.inputStream(), result, xml, time, null))
            assertContentEquals(payload, readZipEntries(result.toByteArray()).getValue("001.jpg").second)
        }

        // 本地头 Zip64 哨兵但缺少或截断 Zip64 extra 必须报错
        val badLocalCases = listOf(
            Triple(0xFFFF_FFFFL, 0xFFFF_FFFFL, ByteArray(0)),
            Triple(0xFFFF_FFFFL, 0xFFFF_FFFFL, localExtra(3L)),
            Triple(3L, 0xFFFF_FFFFL, byteArrayOf(0x01, 0x00, 4, 0, 1, 2, 3, 4)),
            Triple(0xFFFF_FFFFL, 3L, byteArrayOf(0x01, 0x00, 4, 0, 1, 2, 3, 4)),
        )
        for ((csize, usize, extra) in badLocalCases) {
            val loc = rawLocalHeader(
                "001.jpg".toByteArray(),
                payload,
                version = 45,
                compressedSize = csize,
                uncompressedSize = usize,
                extra = extra,
            )
            val archive = loc + buildZip64Tail(listOf(goodSpec), loc.size.toLong())
            assertFailsWith<Exception> {
                CbzMetaRewriter.rewrite(archive.inputStream(), ByteArrayOutputStream(), xml, time, null)
            }
        }
    }

    // ==================== 5. 严格尾部 / 中央目录 / EOCD / Zip64 EOCD 拒绝矩阵 ====================

    @Test
    fun `rejects every malformed central directory, EOCD, Zip64 EOCD, locator, and trailing garbage case`() {
        val payload = "A".toByteArray()
        val local = rawLocalHeader("001.jpg".toByteArray(), payload)
        val goodSpec = CentralSpec("001.jpg".toByteArray(), crc32Of(payload), 1, 1, 0)
        val goodCd = rawCentralEntry(goodSpec)
        val validZip = local + goodCd + rawEocd(1, goodCd.size.toLong(), local.size.toLong())
        val validZip64 = local + buildZip64Tail(listOf(goodSpec), local.size.toLong(), eocdUseSentinels = false)

        val malformed = mutableListOf<Pair<String, ByteArray>>()
        // 条目后直接 EOF / 截断签名 / 截断本地头 / 未知尾部签名
        malformed += "eof-after-entry" to local
        malformed += "short-2b-sig" to (local + byteArrayOf(0x50, 0x4B))
        malformed += "truncated-local-header" to (local + byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0, 0))
        malformed += "unknown-tail-sig" to (local + byteArrayOf(0x11, 0x22, 0x33, 0x44))
        // 尾随垃圾字节
        malformed += "trailing-garbage" to (validZip + byteArrayOf(0x7F))
        // EOCD 注释截断
        malformed += "truncated-eocd-comment" to (local + goodCd + rawEocd(1, goodCd.size.toLong(), local.size.toLong(), comment = "abcd".toByteArray()).dropLast(2).toByteArray())
        // EOCD 字段异常：disk != 0 / cdStartDisk != 0 / entriesOnDisk != total / count mismatch / cdSize / cdOffset
        malformed += "eocd-disk" to (local + goodCd + rawEocd(1, goodCd.size.toLong(), local.size.toLong(), disk = 1))
        malformed += "eocd-cd-disk" to (local + goodCd + rawEocd(1, goodCd.size.toLong(), local.size.toLong(), cdStartDisk = 1))
        malformed += "eocd-entries-on-disk" to (local + goodCd + rawEocd(1, goodCd.size.toLong(), local.size.toLong(), entriesOnDisk = 2))
        malformed += "eocd-total-mismatch" to (local + goodCd + rawEocd(2, goodCd.size.toLong(), local.size.toLong()))
        malformed += "eocd-cd-size-mismatch" to (local + goodCd + rawEocd(1, goodCd.size.toLong() + 1, local.size.toLong()))
        malformed += "eocd-cd-offset-mismatch" to (local + goodCd + rawEocd(1, goodCd.size.toLong(), local.size.toLong() + 1))
        // 中央目录对账失败：缺少 CD / 多余 CD / 重复引用本地偏移 / 错名 / 错 CRC / 错大小 / 非零分卷 / 错偏移
        malformed += "missing-central" to (local + rawEocd(0, 0, local.size.toLong()))
        val dupCd = goodCd + goodCd
        malformed += "duplicate-central-ref" to (local + dupCd + rawEocd(2, dupCd.size.toLong(), local.size.toLong()))
        val wrongNameCd = rawCentralEntry(goodSpec.copy(name = "999.jpg".toByteArray()))
        malformed += "wrong-cd-name" to (local + wrongNameCd + rawEocd(1, wrongNameCd.size.toLong(), local.size.toLong()))
        val wrongCrcCd = rawCentralEntry(goodSpec.copy(crc = goodSpec.crc xor 1L))
        malformed += "wrong-cd-crc" to (local + wrongCrcCd + rawEocd(1, wrongCrcCd.size.toLong(), local.size.toLong()))
        val wrongSizeCd = rawCentralEntry(goodSpec.copy(uncompressedSize = 2L))
        malformed += "wrong-cd-size" to (local + wrongSizeCd + rawEocd(1, wrongSizeCd.size.toLong(), local.size.toLong()))
        val wrongOffsetCd = rawCentralEntry(goodSpec.copy(localOffset = 1L))
        malformed += "wrong-cd-offset" to (local + wrongOffsetCd + rawEocd(1, wrongOffsetCd.size.toLong(), local.size.toLong()))
        val nonzeroDiskCd = rawCentralEntry(goodSpec.copy(diskStart = 1))
        malformed += "nonzero-cd-disk" to (local + nonzeroDiskCd + rawEocd(1, nonzeroDiskCd.size.toLong(), local.size.toLong()))

        // Zip64 EOCD & Locator 破坏
        val z64Start = validZip64.size - 22 - 20 - 56
        val locStart = validZip64.size - 22 - 20
        val eocdStart = validZip64.size - 22
        malformed += "z64-short-record" to validZip64.copyOf().also { putU64(it, z64Start + 4, 43L) }
        malformed += "z64-bad-locator-sig" to validZip64.copyOf().also { putU32(it, locStart, 0x1111_2222L) }
        malformed += "z64-locator-disk" to validZip64.copyOf().also { putU32(it, locStart + 4, 1L) }
        malformed += "z64-locator-total-disks" to validZip64.copyOf().also { putU32(it, locStart + 16, 2L) }
        malformed += "z64-locator-bad-offset" to validZip64.copyOf().also { putU64(it, locStart + 8, 0L) }
        malformed += "z64-bad-eocd-sig" to validZip64.copyOf().also { putU32(it, eocdStart, 0x1111_2222L) }
        malformed += "z64-disk-nonzero" to validZip64.copyOf().also { putU32(it, z64Start + 16, 1L) }
        malformed += "z64-cd-disk-nonzero" to validZip64.copyOf().also { putU32(it, z64Start + 20, 1L) }
        malformed += "z64-entries-on-disk" to validZip64.copyOf().also { putU64(it, z64Start + 24, 9L) }
        malformed += "z64-eocd-total-mismatch" to validZip64.copyOf().also { putU16(it, eocdStart + 10, 2); putU16(it, eocdStart + 8, 2) }
        malformed += "z64-eocd-cd-size-mismatch" to validZip64.copyOf().also { putU32(it, eocdStart + 12, 999L) }
        malformed += "z64-eocd-cd-offset-mismatch" to validZip64.copyOf().also { putU32(it, eocdStart + 16, 999L) }
        malformed += "z64-cd-offset-wrong" to validZip64.copyOf().also { putU64(it, z64Start + 48, 0L); putU32(it, eocdStart + 16, 0xFFFF_FFFFL) }
        malformed += "z64-cd-size-wrong" to validZip64.copyOf().also { putU64(it, z64Start + 40, 0L); putU32(it, eocdStart + 12, 0xFFFF_FFFFL) }

        for ((label, bytes) in malformed) {
            assertFailsWith<IOException>("畸形用例 $label 必须抛 IOException") {
                CbzMetaRewriter.rewrite(bytes.inputStream(), ByteArrayOutputStream(), xml, time, memorySpill())
            }
        }
    }

    @Test
    fun `accepts legacy 24-byte Zip64 central extra with offset-only sentinel and rejects size mismatch`() {
        val payload = "legacy-zip64-entry".toByteArray()
        val local = rawLocalHeader("001.jpg".toByteArray(), payload)

        fun legacyCentralExtra(usize: Long, csize: Long, offset: Long): ByteArray {
            val data = ByteArrayOutputStream()
            writeU64(data, usize)
            writeU64(data, csize)
            writeU64(data, offset)
            val raw = data.toByteArray()
            val out = ByteArrayOutputStream()
            writeU16(out, 0x0001)
            writeU16(out, raw.size)
            out.write(raw)
            return out.toByteArray()
        }

        val validSpec = CentralSpec(
            name = "001.jpg".toByteArray(),
            crc = crc32Of(payload),
            compressedSize = payload.size.toLong(),
            uncompressedSize = payload.size.toLong(),
            localOffset = 0xFFFF_FFFFL,
            diskStart = 0,
            extra = legacyCentralExtra(payload.size.toLong(), payload.size.toLong(), 0L),
        )
        val valid = local + buildZip64Tail(listOf(validSpec), local.size.toLong())
        val out = ByteArrayOutputStream()
        assertEquals(2, CbzMetaRewriter.rewrite(valid.inputStream(), out, xml, time, null))
        assertContentEquals(payload, readZipEntries(out.toByteArray()).getValue("001.jpg").second)

        val badSpec = validSpec.copy(
            extra = legacyCentralExtra(payload.size.toLong() + 1L, payload.size.toLong(), 0L),
        )
        val bad = local + buildZip64Tail(listOf(badSpec), local.size.toLong())
        assertFailsWith<IOException> {
            CbzMetaRewriter.rewrite(bad.inputStream(), ByteArrayOutputStream(), xml, time, null)
        }
    }
}
