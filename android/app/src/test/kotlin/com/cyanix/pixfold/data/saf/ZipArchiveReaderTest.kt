package com.cyanix.pixfold.data.saf

import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import java.nio.file.StandardOpenOption
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ZipArchiveReaderTest {

    private data class Spec(
        val name: String,
        val bytes: ByteArray = ByteArray(0),
        val method: Int = ZipEntry.DEFLATED,
    )

    private fun createTempZip(specs: List<Spec>, comment: String = ""): File {
        val file = File.createTempFile("zip-archive-reader-test", ".zip")
        ZipOutputStream(file.outputStream()).use { zos ->
            if (comment.isNotEmpty()) zos.setComment(comment)
            for (spec in specs) {
                val entry = ZipEntry(spec.name)
                entry.method = spec.method
                if (spec.method == ZipEntry.STORED) {
                    val crc = CRC32().apply { update(spec.bytes) }
                    entry.size = spec.bytes.size.toLong()
                    entry.compressedSize = spec.bytes.size.toLong()
                    entry.crc = crc.value
                }
                zos.putNextEntry(entry)
                if (!spec.name.endsWith("/") && spec.bytes.isNotEmpty()) {
                    zos.write(spec.bytes)
                }
                zos.closeEntry()
            }
        }
        return file
    }

    private fun <T> withChannel(file: File, block: (FileChannel, Long) -> T): T =
        FileChannel.open(file.toPath(), StandardOpenOption.READ).use { channel ->
            block(channel, file.length())
        }

    private fun buildSyntheticZip64(entryName: String, payload: ByteArray): ByteArray {
        val nameBytes = entryName.toByteArray(Charsets.UTF_8)
        val crc = CRC32().apply { update(payload) }.value.toInt()
        val out = ByteArrayOutputStream()

        fun writeLe16(v: Int) {
            out.write(v and 0xFF)
            out.write((v ushr 8) and 0xFF)
        }

        fun writeLe32(v: Int) {
            val buf = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(v).array()
            out.write(buf)
        }

        fun writeLe64(v: Long) {
            val buf = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putLong(v).array()
            out.write(buf)
        }

        // Local file header (offset 0)
        writeLe32(0x04034b50)
        writeLe16(45) // version needed
        writeLe16(0x0800) // UTF-8 flag
        writeLe16(ZIP_METHOD_STORED)
        writeLe16(0) // mod time
        writeLe16(0) // mod date
        writeLe32(crc)
        writeLe32(payload.size)
        writeLe32(payload.size)
        writeLe16(nameBytes.size)
        writeLe16(0) // extra len
        out.write(nameBytes)
        out.write(payload)

        val cdOffset = out.size().toLong()
        // Zip64 extra field with uncompressedSize, compressedSize, and localHeaderOffset
        val extra = ByteBuffer.allocate(4 + 24).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(0x0001)
            putShort(24)
            putLong(payload.size.toLong())
            putLong(payload.size.toLong())
            putLong(0L)
        }.array()

        // Central directory header
        writeLe32(0x02014b50)
        writeLe16(45) // version made by
        writeLe16(45) // version needed
        writeLe16(0x0800) // UTF-8 flag
        writeLe16(ZIP_METHOD_STORED)
        writeLe16(0) // mod time
        writeLe16(0) // mod date
        writeLe32(crc)
        writeLe32(-1) // 0xFFFFFFFF -> read from Zip64 extra
        writeLe32(-1) // 0xFFFFFFFF -> read from Zip64 extra
        writeLe16(nameBytes.size)
        writeLe16(extra.size)
        writeLe16(0) // comment len
        writeLe16(0) // disk start
        writeLe16(0) // internal attrs
        writeLe32(0) // external attrs
        writeLe32(-1) // 0xFFFFFFFF -> read from Zip64 extra
        out.write(nameBytes)
        out.write(extra)

        val cdSize = out.size().toLong() - cdOffset
        val z64EocdOffset = out.size().toLong()

        // Zip64 EOCD record (56 bytes)
        writeLe32(0x06064b50)
        writeLe64(44L)
        writeLe16(45)
        writeLe16(45)
        writeLe32(0) // disk number
        writeLe32(0) // cd start disk
        writeLe64(1L) // entries on disk
        writeLe64(1L) // total entries
        writeLe64(cdSize)
        writeLe64(cdOffset)

        // Zip64 EOCD locator (20 bytes)
        writeLe32(0x07064b50)
        writeLe32(0)
        writeLe64(z64EocdOffset)
        writeLe32(1)

        // Classic EOCD record (22 bytes) pointing to Zip64 sentinels
        writeLe32(0x06054b50)
        writeLe16(0)
        writeLe16(0)
        writeLe16(0xFFFF)
        writeLe16(0xFFFF)
        writeLe32(-1)
        writeLe32(-1)
        writeLe16(0)

        return out.toByteArray()
    }

    @Test
    fun `reads stored deflated nested ComicInfo macosx and cjk entries accurately`() {
        val storedBytes = ByteArray(2048) { idx -> ((idx * 37) and 0xFF).toByte() }
        val deflatedBytes = "Repeated comic page bytes! ".repeat(200).toByteArray(Charsets.UTF_8)
        val xmlBytes = "<ComicInfo><Title>Test</Title></ComicInfo>".toByteArray(Charsets.UTF_8)
        val cjkName = "第一卷/ようこそ_001.jpg"
        val cjkBytes = ByteArray(512) { idx -> ((255 - idx) and 0xFF).toByte() }
        val macMetaBytes = byteArrayOf(0x00, 0x05, 0x16, 0x07)

        val file = createTempZip(
            listOf(
                Spec("chapters/"),
                Spec("chapters/001_stored.bin", storedBytes, ZipEntry.STORED),
                Spec("chapters/002_deflated.txt", deflatedBytes, ZipEntry.DEFLATED),
                Spec("ComicInfo.xml", xmlBytes, ZipEntry.DEFLATED),
                Spec("__MACOSX/._001_stored.bin", macMetaBytes, ZipEntry.DEFLATED),
                Spec(cjkName, cjkBytes, ZipEntry.DEFLATED),
            ),
        )
        try {
            withChannel(file) { ch, size ->
                val index = readZipCentralDirectory(ch, size)
                assertNotNull(index)
                assertEquals(6, index.entries.size)
                assertTrue(index.hasComicInfo)
                assertFalse(index.isZip64)
                assertEquals("ComicInfo.xml", index.comicInfoEntry?.name)

                val dirEntry = assertNotNull(index.findEntry("chapters/"))
                assertTrue(dirEntry.isDirectory)
                assertNull(readZipEntryBytes(ch, size, dirEntry))

                val storedEntry = assertNotNull(index.findEntry("chapters/001_stored.bin"))
                assertEquals(ZIP_METHOD_STORED, storedEntry.compressionMethod)
                assertContentEquals(storedBytes, readZipEntryBytes(ch, size, storedEntry))

                val deflatedEntry = assertNotNull(index.findEntry("chapters/002_deflated.txt"))
                assertEquals(ZIP_METHOD_DEFLATED, deflatedEntry.compressionMethod)
                assertContentEquals(deflatedBytes, readZipEntryBytes(ch, size, deflatedEntry))

                assertContentEquals(xmlBytes, readZipEntryBytesByName(ch, size, "ComicInfo.xml"))
                assertContentEquals(cjkBytes, readZipEntryBytesByName(ch, size, cjkName))
                assertContentEquals(macMetaBytes, readZipEntryBytesByName(ch, size, "__MACOSX/._001_stored.bin"))
                assertNull(readZipEntryBytesByName(ch, size, "missing.jpg"))
            }
        } finally {
            file.delete()
        }
    }

    @Test
    fun `ignores macosx ComicInfo when checking hasComicInfo`() {
        val file = createTempZip(
            listOf(
                Spec("__MACOSX/ComicInfo.xml", "<ComicInfo/>".toByteArray(), ZipEntry.DEFLATED),
                Spec("001.jpg", byteArrayOf(1, 2, 3, 4), ZipEntry.STORED),
            ),
        )
        try {
            withChannel(file) { ch, size ->
                val index = assertNotNull(readZipCentralDirectory(ch, size))
                assertFalse(index.hasComicInfo)
                assertNull(index.comicInfoEntry)
            }
        } finally {
            file.delete()
        }
    }

    @Test
    fun `returns null for non zip truncated data and enforces maxBytes guard`() {
        val notZip = File.createTempFile("not-zip", ".bin")
        val payload = "A".repeat(4096).toByteArray(Charsets.UTF_8)
        val zip = createTempZip(
            listOf(
                Spec("big_deflated.txt", payload, ZipEntry.DEFLATED),
                Spec("big_stored.bin", payload, ZipEntry.STORED),
            ),
        )
        val truncated = File.createTempFile("truncated", ".zip")
        try {
            notZip.writeText("plain text, definitely not a zip archive")
            withChannel(notZip) { ch, size ->
                assertNull(readZipCentralDirectory(ch, size))
                assertNull(readZipEntryBytesByName(ch, size, "big_deflated.txt"))
            }

            val raw = zip.readBytes()
            truncated.writeBytes(raw.copyOf(raw.size / 2))
            withChannel(truncated) { ch, size ->
                assertNull(readZipCentralDirectory(ch, size))
            }

            withChannel(zip) { ch, size ->
                assertNull(readZipEntryBytesByName(ch, size, "big_deflated.txt", maxBytes = 1024))
                assertNull(readZipEntryBytesByName(ch, size, "big_stored.bin", maxBytes = 1024))
                assertContentEquals(
                    payload,
                    readZipEntryBytesByName(ch, size, "big_deflated.txt", maxBytes = payload.size),
                )
            }
        } finally {
            notZip.delete()
            zip.delete()
            truncated.delete()
        }
    }

    @Test
    fun `handles empty entry zip comment with fake eocd signature and empty archive`() {
        val emptyZip = File.createTempFile("empty-archive", ".zip")
        val commentWithFakeSig = "prefixPK\u0005\u0006suffix"
        val file = createTempZip(
            listOf(
                Spec("empty.bin", ByteArray(0), ZipEntry.STORED),
                Spec("empty_deflated.bin", ByteArray(0), ZipEntry.DEFLATED),
            ),
            comment = commentWithFakeSig,
        )
        try {
            ZipOutputStream(emptyZip.outputStream()).use { /* 0 entries */ }
            withChannel(emptyZip) { ch, size ->
                val index = assertNotNull(readZipCentralDirectory(ch, size))
                assertEquals(0, index.entries.size)
                assertFalse(index.hasComicInfo)
            }

            withChannel(file) { ch, size ->
                val index = assertNotNull(readZipCentralDirectory(ch, size))
                assertEquals(2, index.entries.size)
                assertContentEquals(ByteArray(0), readZipEntryBytesByName(ch, size, "empty.bin", maxBytes = 0))
                assertContentEquals(ByteArray(0), readZipEntryBytesByName(ch, size, "empty_deflated.bin", maxBytes = 0))
            }
        } finally {
            emptyZip.delete()
            file.delete()
        }
    }

    @Test
    fun `parses zip64 eocd and extra field sizes and offsets`() {
        val payload = "zip64-payload-bytes-0123456789".toByteArray(Charsets.UTF_8)
        val file = File.createTempFile("synthetic-zip64", ".cbz")
        try {
            file.writeBytes(buildSyntheticZip64("巻1/001.jpg", payload))
            withChannel(file) { ch, size ->
                val index = assertNotNull(readZipCentralDirectory(ch, size))
                assertTrue(index.isZip64)
                assertEquals(1, index.entries.size)
                val entry = assertNotNull(index.findEntry("巻1/001.jpg"))
                assertEquals(payload.size.toLong(), entry.compressedSize)
                assertEquals(payload.size.toLong(), entry.uncompressedSize)
                assertEquals(0L, entry.localHeaderOffset)
                assertContentEquals(payload, readZipEntryBytes(ch, size, entry))
            }
        } finally {
            file.delete()
        }
    }

    @Test
    fun `stream fallback enforces maxBytes and rejects non zip`() {
        val payload = "stream-fallback-".repeat(128).toByteArray(Charsets.UTF_8)
        val file = createTempZip(
            listOf(
                Spec("first.bin", payload, ZipEntry.DEFLATED),
                Spec("ComicInfo.xml", "<ComicInfo/>".toByteArray(Charsets.UTF_8), ZipEntry.DEFLATED),
                Spec("二/page.bin", payload, ZipEntry.STORED),
            ),
        )
        try {
            file.inputStream().use { input ->
                val index = assertNotNull(readIndexFromZipInputStream(input))
                assertEquals(3, index.entries.size)
                assertTrue(index.hasComicInfo)
                assertTrue(index.entries.all { it.localHeaderOffset == -1L })
            }

            file.inputStream().use { input ->
                assertContentEquals(payload, readZipEntryBytesFromStream(input, "二/page.bin"))
            }

            file.inputStream().use { input ->
                assertNull(readZipEntryBytesFromStream(input, "first.bin", maxBytes = 64))
            }

            file.inputStream().use { input ->
                assertNull(readIndexFromZipInputStream(input, maxTotalUncompressedBytes = 100L))
            }

            "not a zip stream".byteInputStream().use { input ->
                assertNull(readIndexFromZipInputStream(input))
            }

            file.inputStream().use { input ->
                assertNull(readIndexFromZipInputStream(input, maxEntries = 2))
            }
        } finally {
            file.delete()
        }
    }

    @Test
    fun `rejects encrypted unsupported method and lying uncompressedSize exceeding maxBytes`() {
        val payload = "B".repeat(4096).toByteArray(Charsets.UTF_8)
        val zip = createTempZip(listOf(Spec("bomb.txt", payload, ZipEntry.DEFLATED)))
        try {
            withChannel(zip) { ch, size ->
                val index = assertNotNull(readZipCentralDirectory(ch, size))
                val real = assertNotNull(index.findEntry("bomb.txt"))

                // 伪造较小的 uncompressedSize，验证解压过程实时执行 maxBytes 守卫。
                val lyingSize = real.copy(uncompressedSize = 16L)
                assertNull(readZipEntryBytes(ch, size, lyingSize, maxBytes = 1024))

                // 伪造加密位与不支持的压缩方式。
                assertNull(readZipEntryBytes(ch, size, real.copy(generalPurposeBitFlag = 0x0001)))
                assertNull(readZipEntryBytes(ch, size, real.copy(compressionMethod = 9)))
            }
        } finally {
            zip.delete()
        }
    }

    @Test
    fun `rejects malformed EOCD claiming more entries than cdSize can hold`() {
        val file = File.createTempFile("fake-entry-count", ".cbz")
        try {
            // 仅 68 字节：46 字节伪造中央目录 + 22 字节 EOCD，却声称有 50000 条记录（不可能放得下）。
            val buf = ByteBuffer.allocate(68).order(ByteOrder.LITTLE_ENDIAN)
            buf.position(46)
            buf.putInt(0x06054b50) // EOCD sig
            buf.putShort(0) // diskNumber
            buf.putShort(0) // cdStartDisk
            buf.putShort(50_000.toShort()) // diskEntries
            buf.putShort(50_000.toShort()) // totalEntries
            buf.putInt(46) // cdSize
            buf.putInt(0) // cdOffset
            buf.putShort(0) // commentLen
            file.writeBytes(buf.array())

            withChannel(file) { ch, size ->
                assertNull(
                    readZipCentralDirectory(ch, size),
                    "totalEntries 超过 cdSize/46 的恶意 EOCD 必须在分配列表前被拒绝",
                )
            }
        } finally {
            file.delete()
        }
    }

    private class SparseVirtualFileChannel(
        private val virtualSize: Long,
        private val segments: Map<Long, ByteArray>,
    ) : FileChannel() {
        private var pos: Long = 0L

        override fun read(dst: ByteBuffer, position: Long): Int {
            if (position < 0L || position >= virtualSize) return -1
            val maxRead = minOf(dst.remaining().toLong(), virtualSize - position).toInt()
            if (maxRead <= 0) return 0
            val tmp = ByteArray(maxRead) // zeros for holes
            val end = position + maxRead.toLong()
            for ((segStart, segBytes) in segments) {
                val segEnd = segStart + segBytes.size.toLong()
                val overlapStart = maxOf(position, segStart)
                val overlapEnd = minOf(end, segEnd)
                if (overlapStart < overlapEnd) {
                    val srcOff = (overlapStart - segStart).toInt()
                    val dstOff = (overlapStart - position).toInt()
                    val len = (overlapEnd - overlapStart).toInt()
                    System.arraycopy(segBytes, srcOff, tmp, dstOff, len)
                }
            }
            dst.put(tmp)
            return maxRead
        }

        override fun read(dst: ByteBuffer): Int = read(dst, pos).also { if (it > 0) pos += it }
        override fun read(dsts: Array<out ByteBuffer>, offset: Int, length: Int): Long = throw UnsupportedOperationException()
        override fun write(src: ByteBuffer): Int = throw UnsupportedOperationException()
        override fun write(srcs: Array<out ByteBuffer>, offset: Int, length: Int): Long = throw UnsupportedOperationException()
        override fun write(src: ByteBuffer, position: Long): Int = throw UnsupportedOperationException()
        override fun position(): Long = pos
        override fun position(newPosition: Long): FileChannel = apply { pos = newPosition }
        override fun size(): Long = virtualSize
        override fun truncate(size: Long): FileChannel = throw UnsupportedOperationException()
        override fun force(metaData: Boolean) {}
        override fun transferTo(position: Long, count: Long, target: java.nio.channels.WritableByteChannel): Long = throw UnsupportedOperationException()
        override fun transferFrom(src: java.nio.channels.ReadableByteChannel, position: Long, count: Long): Long = throw UnsupportedOperationException()
        override fun map(mode: MapMode, position: Long, size: Long): java.nio.MappedByteBuffer = throw UnsupportedOperationException()
        override fun lock(position: Long, size: Long, shared: Boolean): java.nio.channels.FileLock = throw UnsupportedOperationException()
        override fun tryLock(position: Long, size: Long, shared: Boolean): java.nio.channels.FileLock = throw UnsupportedOperationException()
        override fun implCloseChannel() {}
    }

    private fun buildOver4GiBSparseArchive(
        entryName: String,
        payload: ByteArray,
        entryOffset: Long,
        virtualSize: Long,
        centralExtra: ByteArray,
    ): SparseVirtualFileChannel {
        val nameBytes = entryName.toByteArray(Charsets.UTF_8)
        val crc = CRC32().apply { update(payload) }.value.toInt()

        val lfh = ByteArrayOutputStream()
        fun ByteArrayOutputStream.le16(v: Int) {
            write(v and 0xFF); write((v ushr 8) and 0xFF)
        }
        fun ByteArrayOutputStream.le32(v: Int) {
            write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(v).array())
        }
        fun ByteArrayOutputStream.le64(v: Long) {
            write(ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putLong(v).array())
        }

        lfh.le32(0x04034b50)
        lfh.le16(10)
        lfh.le16(0x0800)
        lfh.le16(ZIP_METHOD_STORED)
        lfh.le16(0)
        lfh.le16(0)
        lfh.le32(crc)
        lfh.le32(payload.size)
        lfh.le32(payload.size)
        lfh.le16(nameBytes.size)
        lfh.le16(0)
        lfh.write(nameBytes)
        lfh.write(payload)

        val cd = ByteArrayOutputStream()
        cd.le32(0x02014b50)
        cd.le16(45)
        cd.le16(45)
        cd.le16(0x0800)
        cd.le16(ZIP_METHOD_STORED)
        cd.le16(0)
        cd.le16(0)
        cd.le32(crc)
        cd.le32(payload.size) // non-sentinel 32-bit compressed size
        cd.le32(payload.size) // non-sentinel 32-bit uncompressed size
        cd.le16(nameBytes.size)
        cd.le16(centralExtra.size)
        cd.le16(0)
        cd.le16(0)
        cd.le16(0)
        cd.le32(0)
        cd.le32(-1) // 0xFFFFFFFF -> localHeaderOffset in Zip64 extra
        cd.write(nameBytes)
        cd.write(centralExtra)
        val cdBytes = cd.toByteArray()

        val tailSize = 56 + 20 + 22
        val cdOffset = virtualSize - tailSize.toLong() - cdBytes.size.toLong()
        val z64Offset = virtualSize - tailSize.toLong()

        val tail = ByteArrayOutputStream()
        // Zip64 EOCD
        tail.le32(0x06064b50)
        tail.le64(44L)
        tail.le16(45)
        tail.le16(45)
        tail.le32(0)
        tail.le32(0)
        tail.le64(1L)
        tail.le64(1L)
        tail.le64(cdBytes.size.toLong())
        tail.le64(cdOffset)
        // Zip64 locator
        tail.le32(0x07064b50)
        tail.le32(0)
        tail.le64(z64Offset)
        tail.le32(1)
        // Classic EOCD
        tail.le32(0x06054b50)
        tail.le16(0)
        tail.le16(0)
        tail.le16(1)
        tail.le16(1)
        tail.le32(cdBytes.size)
        tail.le32(-1)
        tail.le16(0)

        return SparseVirtualFileChannel(
            virtualSize = virtualSize,
            segments = mapOf(
                entryOffset to lfh.toByteArray(),
                cdOffset to cdBytes,
                z64Offset to tail.toByteArray(),
            ),
        )
    }

    @Test
    fun `reads entry past 4 GiB with legacy 24-byte and compact 8-byte Zip64 central extra and rejects mismatch`() {
        val virtualSize = 5_078_975_334L
        val entryOffset = 0x1_0000_0100L
        val payload = "PAST-4GIB-PAGE-BYTES".toByteArray(Charsets.UTF_8)

        val legacy24 = ByteBuffer.allocate(4 + 24).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(0x0001)
            putShort(24)
            putLong(payload.size.toLong())
            putLong(payload.size.toLong())
            putLong(entryOffset)
        }.array()
        buildOver4GiBSparseArchive("1375.jpg", payload, entryOffset, virtualSize, legacy24).use { ch ->
            val index = assertNotNull(readZipCentralDirectory(ch, virtualSize))
            val entry = assertNotNull(index.findEntry("1375.jpg"))
            assertEquals(entryOffset, entry.localHeaderOffset)
            assertContentEquals(payload, readZipEntryBytes(ch, virtualSize, entry))
        }

        val compact8 = ByteBuffer.allocate(4 + 8).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(0x0001)
            putShort(8)
            putLong(entryOffset)
        }.array()
        buildOver4GiBSparseArchive("1375.jpg", payload, entryOffset, virtualSize, compact8).use { ch ->
            val index = assertNotNull(readZipCentralDirectory(ch, virtualSize))
            val entry = assertNotNull(index.findEntry("1375.jpg"))
            assertEquals(entryOffset, entry.localHeaderOffset)
            assertContentEquals(payload, readZipEntryBytes(ch, virtualSize, entry))
        }

        val mismatched24 = ByteBuffer.allocate(4 + 24).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(0x0001)
            putShort(24)
            putLong(payload.size.toLong() + 1L) // disagrees with 32-bit size!
            putLong(payload.size.toLong())
            putLong(entryOffset)
        }.array()
        buildOver4GiBSparseArchive("1375.jpg", payload, entryOffset, virtualSize, mismatched24).use { ch ->
            assertNull(readZipCentralDirectory(ch, virtualSize))
        }
    }
}
