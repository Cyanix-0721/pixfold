package com.cyanix.pixfold.domain.pack

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.PushbackInputStream
import java.util.zip.CRC32
import java.util.zip.DataFormatException
import java.util.zip.Inflater
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * 把一卷已有 CBZ 里的 `ComicInfo.xml` 换掉，其余条目原样复制。
 *
 * ## 为什么是「整包重写」而不是「就地改一个条目」
 *
 * ZIP 的中央目录记录了每个条目的**偏移、大小、CRC**。替换一个条目会改变其后所有条目的
 * 偏移，因此「只改一个条目」在 ZIP 格式里不存在 —— 要么整包重写，要么尾部追加同名条目
 * （ZIP 对重名的行为未定义，阅读器取哪个不确定）。规格 §2.1 有完整对比表。
 *
 * 代价是明确的：4.73 GiB 的包只改一行元数据，也要读写 4.73 GiB。这是格式决定的，
 * 不是实现偷懒。
 *
 * ## 三条兼容性契约（与 [CbzWriter] 同源）
 *
 *  1. `ComicInfo.xml` **恒为第 0 条** —— 阅读器常只读第一条取元数据
 *     （`CbzReaderCompatTest.kt:103` 钉着这条）；
 *  2. 所有条目 **STORED**（`CbzReaderCompatTest.kt:150`）—— 图片本身已压缩，
 *     再 deflate 既慢又无收益；
 *  3. 页条目名**原样保留**，不重新编号（裁决 D3）。转写器根本不解析文件名，
 *     所以这条是结构性保证，不是"记得别改"；绝对路径与 `..` 路径分量与
 *     Android `ZipPathValidator` 一致拒绝。
 *
 * ## 流的所有权
 *
 * **不关闭** [input]，**不关闭** [out]（与 [CbzWriter] 一致：输出流归调用方）。
 * 注意 `ZipInputStream.close()` 会连带关闭底层流，所以这里刻意不 `use` 它。
 *
 * ## 内存
 *
 * 单条目峰值 = 该条目大小（不超过 [INLINE_LIMIT_BYTES]）或一个磁盘临时文件。
 * 不会缓冲整包 —— 4.73 GiB 的包转写时堆占用是个位数 MB。
 */
/**
 * 输入根本不是 ZIP 包。
 *
 * ## 为什么需要这个类型
 *
 * `ZipInputStream.nextEntry` 对非 ZIP 输入**不抛异常**，只是返回 `null`。
 * 2026-10-27 真机撞到的缺陷：一个 17 字节的纯文本文件被当成"空包"转写，
 * 产出只剩 `ComicInfo.xml` 一个条目，界面上却报「元数据已更新」——
 * 用户原来的内容静默消失。
 *
 * 所以 [CbzMetaRewriter.rewrite] 在**写任何字节之前**先看头部魔数，
 * 不是 ZIP 就抛本异常，让平台层转成 [com.cyanix.pixfold.domain.pack.UpdateFailure.NotAZip]。
 */
class NotAZipException(message: String) : Exception(message)

/**
 * 用户在条目边界按了取消。
 *
 * 用独立异常类型是为了不把它和真正的 IO 异常混成一条分支 —— 平台层对这两者的处置
 * 完全不同（取消只需删临时包，IO 失败要按 `UpdateFailure` 给建议）。
 */
class CancelledSignal(message: String = "用户取消") : Exception(message)
// 有 `(String)` 构造：JNI 的 ThrowNew 只认这个签名（`NoSuchMethodError: ... <init>(String) not found` 踩过）。

object CbzMetaRewriter {

    /** 小于这个大小的条目留在内存里，超过就落 [SpillStore] 的槽位。 */
    internal const val INLINE_LIMIT_BYTES: Long = 8L * 1024 * 1024

    private const val BUFFER_BYTES = 64 * 1024

    /**
     * 把 [input] 里的 CBZ 转写成 [out]，只把 `ComicInfo.xml` 换成 [comicInfoXml]。
     *
     * @param timeMillis  条目时间戳。**必须显式给定**：取系统时钟会让同一输入产出不同字节
     *                    （与 `CbzWriter.write` 同一条理由）。**旧条目的 mtime 不保留** ——
     *                    保留它会让"同一份输入 + 同一个新 XML"产出两种字节，回读比对做不了。
     * @param spillStore  大条目与大小未知条目的落盘方式（平台层传基于 `cacheDir` 的实现）。
     *                    传 `null` 表示"我确认不会有需要落盘的条目"：遇到大小未知（DEFLATED）
     *                    或超过 [INLINE_LIMIT_BYTES] 的条目会抛 `IllegalStateException`，
     *                    **而不是退化成爆内存**（D2b 踩过 `OutOfMemoryError` 被杀进程）。
     *
     *                    **2026-12-16 起是 [SpillStore] 端口而非 `java.io.File`**：
     *                    那是 `domain/` 里最后一处文件系统依赖，迁 Rust 时它必须消失
     *                    （见 `docs/notes/rust-core-migration.md`）。
     * @param onEntryWritten 每写完一条回调 `(已写条目数, 总条目数)`。总条目数传 `0` =
     *                    **未知**（`ZipInputStream` 读到末尾才知道有几条），调用方据此显示不确定态进度。
     * @return 写出的条目总数（含新的 ComicInfo.xml）
     * @throws NotAZipException [input] 的头部魔数不是 ZIP。**抛出时 [out] 一个字节都没写。**
     * @throws IllegalStateException 见 [spillStore]；或某条目读到一半失败
     */
    fun rewrite(
        input: InputStream,
        out: OutputStream,
        comicInfoXml: String,
        timeMillis: Long,
        spillStore: SpillStore?,
        onEntryWritten: (done: Int, total: Int) -> Unit = { _, _ -> },
        shouldStop: () -> Boolean = { false },
    ): Int {
        require(timeMillis > 0) { "timeMillis 必须为正：$timeMillis" }

        // 探测必须在建 ZipOutputStream 之前：一旦开始写，非 ZIP 输入就会
        // 静默产出一个只含 ComicInfo 的包（真机缺陷，见 NotAZipException）。
        val source = BufferedInputStream(input, BUFFER_BYTES)
        val head = ByteArray(ZIP_EOCD_MIN_BYTES)
        source.mark(ZIP_EOCD_MIN_BYTES)
        // BufferedInputStream.read 不保证一次填满：底层流分片返回且 available() == 0
        // 时可能只读到 1 字节。循环读到 22 字节或 EOF；读取量不超过 mark 上限，
        // 因此 reset() 仍有效。空 ZIP 至少要有 22 字节的 EOCD 固定头。
        var headLen = 0
        while (headLen < ZIP_EOCD_MIN_BYTES) {
            val n = source.read(head, headLen, ZIP_EOCD_MIN_BYTES - headLen)
            if (n <= 0) break
            headLen += n
        }
        source.reset()
        if (!looksLikeZip(head, headLen)) {
            throw NotAZipException(
                "文件头不是 ZIP：" + hexOf(head, minOf(headLen, ZIP_LOCAL_MAGIC_BYTES)),
            )
        }
        if (shouldStop()) throw CancelledSignal()

        val zip = ZipOutputStream(BufferedOutputStream(out, BUFFER_BYTES))
        zip.setLevel(0)

        var written = 0
        val xmlBytes = comicInfoXml.toByteArray(Charsets.UTF_8)
        zip.putNextEntry(stored(CbzWriter.COMIC_INFO_ENTRY, xmlBytes, timeMillis))
        zip.write(xmlBytes)
        zip.closeEntry()
        written++
        onEntryWritten(written, 0)

        // 单个 64 KiB 缓冲提到条目循环外复用，消除逐条目分配。
        val buffer = ByteArray(BUFFER_BYTES)

        // ZipInputStream.close() 会关掉底层 input —— 所有权在调用方，故不用 use。
        val zin = StrictZipInputStream(source)
        while (true) {
            // 只在条目边界停：入口与每轮循环顶部检查，跳过目录 / 旧 ComicInfo 的路径也覆盖。
            if (shouldStop()) throw CancelledSignal()
            val entry = zin.nextEntryStrict() ?: break
            if (entry.isDirectory) {
                zin.closeEntry()
                continue
            }
            if (isComicInfoEntry(entry.name)) {
                // 旧的元数据条目整条丢弃：产出包里只能有一个 ComicInfo，
                // 否则阅读器取哪个不确定（ZIP 对重名无定义行为）。
                zin.closeEntry()
                continue
            }
            copyEntry(zin, entry, zip, timeMillis, spillStore, buffer)
            written++
            onEntryWritten(written, 0)
        }

        // finish() + flush() 而非 close()：写出中央目录并刷空缓冲流，不关闭调用方的流。
        zip.finish()
        zip.flush()
        return written
    }

    private fun copyEntry(
        zin: ZipInputStream,
        source: ZipEntry,
        zip: ZipOutputStream,
        timeMillis: Long,
        spillStore: SpillStore?,
        buffer: ByteArray,
    ) {
        // 直通流式透传（复核约束 #5）：必须显式同时守卫 STORED 且本地头给出非负 size 与 crc。
        // 满足时直接 zin -> zip 流式拷贝，不分配 ByteArrayOutputStream 也不创建 spill 文件；
        // JDK ZipOutputStream.closeEntry() 仍会校验实际写入的字节数与 CRC32。
        if (source.method == ZipEntry.STORED && source.size >= 0L && source.crc >= 0L) {
            val entry = stored(source.name, source.size, source.crc, timeMillis)
            zip.putNextEntry(entry)
            while (true) {
                val n = zin.read(buffer)
                if (n < 0) break
                zip.write(buffer, 0, n)
            }
            zin.closeEntry()
            zip.closeEntry()
            return
        }

        // 大小未知（DEFLATED 的 ZipInputStream 给 -1）时，落盘是唯一安全选择 ——
        // 不能先把未知大小的东西读进内存再判断，那正是 OOM 的触发方式。
        if (source.size < 0 && spillStore == null) {
            throw IllegalStateException(
                "条目大小未知（DEFLATED）但没有给 spillStore，拒绝读进内存：" + source.name,
            )
        }

        val crc = CRC32()
        var size = 0L
        val initialCapacity = when {
            source.size in 1L..INLINE_LIMIT_BYTES -> source.size.toInt()
            else -> BUFFER_BYTES
        }
        val mem = ByteArrayOutputStream(initialCapacity)
        var spill: SpillSlot? = null
        try {
            while (true) {
                val n = zin.read(buffer)
                if (n < 0) break
                crc.update(buffer, 0, n)
                size += n
                val slot = spill
                if (slot == null) {
                    if (size > INLINE_LIMIT_BYTES) {
                        if (spillStore == null) {
                            throw IllegalStateException(
                                "条目超过 " + INLINE_LIMIT_BYTES + " 字节且没有给 spillStore：" + source.name,
                            )
                        }
                        val s = spillStore.create()
                            ?: throw IllegalStateException("spillStore.create() 返回了 null：" + source.name)
                        spill = s
                        // 把已经攒下的部分倒过去，再接着写这一块。
                        s.write(mem.toByteArray())
                        mem.reset()
                        s.write(buffer.copyOfRange(0, n))
                    } else {
                        mem.write(buffer, 0, n)
                    }
                } else {
                    slot.write(buffer.copyOfRange(0, n))
                }
            }
            zin.closeEntry()

            val entry = stored(source.name, size, crc.value, timeMillis)
            zip.putNextEntry(entry)
            val slot = spill
            if (slot != null) {
                slot.finishWrite()
                while (true) {
                    val n = slot.read(buffer)
                    if (n <= 0) break
                    zip.write(buffer, 0, n)
                }
            } else {
                mem.writeTo(zip)
            }
            zip.closeEntry()
        } finally {
            // 失败路径也必须清掉临时资源 —— 清理者不能把原始错误盖掉，故忽略其结果。
            runCatching { spill?.discard() }
        }
    }

    /**
     * 头部是不是 ZIP。
     *
     * 认两种魔数：`PK\003\004`（有本地文件头，正常包）与 `PK\005\006`（空包，只有中央目录）。
     * 空包也要认 —— 用户可能有一个刚建好还没放图的 CBZ，那种包更新元数据是合法的。
     * 但空包的 EOCD 固定头至少 22 字节；只有 4 字节签名或 21 字节以内的截断输入
     * 不是合法空包，必须拒绝。
     *
     * **不认** `PK\007\008`（跨卷分片标记）：那说明这只是一个多卷包的一片，
     * 单独转写它产出的是残缺包。
     */
    private fun looksLikeZip(head: ByteArray, len: Int): Boolean {
        if (len < ZIP_LOCAL_MAGIC_BYTES) return false
        if (head[0] != 'P'.code.toByte() || head[1] != 'K'.code.toByte()) return false
        val third = head[2].toInt() and 0xFF
        val fourth = head[3].toInt() and 0xFF
        return when {
            third == 0x03 && fourth == 0x04 -> true
            third == 0x05 && fourth == 0x06 -> len >= ZIP_EOCD_MIN_BYTES
            else -> false
        }
    }

    /** 报错时把前几个字节打成十六进制，用户报障时能直接看出"这不是包"。 */
    private fun hexOf(head: ByteArray, len: Int): String =
        (0 until len).joinToString(" ") { "%02X".format(head[it]) }

    /** STORED 条目必须自带 size / compressedSize / crc，否则 ZipOutputStream 会抛。 */
    private fun stored(name: String, bytes: ByteArray, timeMillis: Long): ZipEntry {
        val entry = ZipEntry(name)
        entry.method = ZipEntry.STORED
        entry.size = bytes.size.toLong()
        entry.compressedSize = bytes.size.toLong()
        entry.crc = CRC32().apply { update(bytes) }.value
        entry.time = timeMillis
        return entry
    }

    /** 同上，但 size / crc 由流式读取时算好。 */
    private fun stored(name: String, size: Long, crc: Long, timeMillis: Long): ZipEntry {
        val entry = ZipEntry(name)
        entry.method = ZipEntry.STORED
        entry.size = size
        entry.compressedSize = size
        entry.crc = crc
        entry.time = timeMillis
        return entry
    }
}

private const val ZIP_LOCAL_MAGIC_BYTES = 4
private const val ZIP_EOCD_MIN_BYTES = 22
private const val ZIP_LOCAL_HEADER_BYTES = 30
private const val ZIP_CENTRAL_DIRECTORY_HEADER_BYTES = 46
private const val SIG_LOCAL_FILE_HEADER = 0x0403_4b50L
private const val SIG_CENTRAL_DIRECTORY = 0x0201_4b50L
private const val SIG_END_OF_CENTRAL_DIRECTORY = 0x0605_4b50L
private const val SIG_ZIP64_END_OF_CENTRAL_DIRECTORY = 0x0606_4b50L
private const val SIG_ZIP64_END_OF_CENTRAL_DIRECTORY_LOCATOR = 0x0706_4b50L
private const val ZIP64_EOCD_MIN_BYTES = 44L
private const val FLAG_DATA_DESCRIPTOR = 0x0008
private const val ENCRYPTED_FLAGS = 0x0001 or 0x0040 or 0x2000

private fun u32At(bytes: ByteArray, offset: Int): Long {
    return (bytes[offset].toLong() and 0xFF) or
        ((bytes[offset + 1].toLong() and 0xFF) shl 8) or
        ((bytes[offset + 2].toLong() and 0xFF) shl 16) or
        ((bytes[offset + 3].toLong() and 0xFF) shl 24)
}

private fun u64At(bytes: ByteArray, offset: Int): Long {
    var value = 0L
    for (index in 7 downTo 0) {
        value = (value shl 8) or (bytes[offset + index].toLong() and 0xFF)
    }
    return value
}

/**
 * 校验一条输入条目的本地头标志与名字。
 *
 * 这些检查必须显式做，不能只依赖宿主 JDK 的 `ZipInputStream`：
 * Android 36 的 `readLOC()` 已接受 STORED + bit 3 的数据描述符，此时
 * `entry.size` / `entry.crc` 保持 `-1`，继续读取会把条目当成空内容；
 * Android 的 `ZipPathValidator` 也会按 targetSdk 校验路径，而桌面 JVM 没有。
 */
internal fun validateEntryHeader(flags: Int, method: Int, name: String) {
    require(name.isNotEmpty()) { "条目名不能为空" }
    if (name.startsWith("/") || name.split('/').any { it == ".." }) {
        throw ZipException("Invalid zip entry path: $name")
    }
    if ((flags and ENCRYPTED_FLAGS) != 0) {
        throw IOException("条目 $name 已加密（flags=0x%04x），不支持转写".format(flags))
    }
    if (method == ZipEntry.STORED && (flags and FLAG_DATA_DESCRIPTOR) != 0) {
        throw IOException("STORED 条目 $name 带数据描述符，无法确定安全的数据边界")
    }
}

/**
 * JDK 的 `ZipInputStream.readLOC()` 在本地文件头不足 30 字节时会吞掉 `EOFException`
 * 并返回 `null`，导致截断的条目被当成正常结尾。这里在 JDK 内部的 pushback 流外
 * 再包一层记录器，区分「合法结束」与「条目头截断 / 未知签名」。
 */
internal class StrictZipInputStream(
    input: InputStream,
    inflaterOverride: Inflater? = null,
) : ZipInputStream(input) {
    private val headerReads = HeaderReadRecorder()
    private var localEntries = 0L
    private var currentEntry: ZipEntry? = null
    private var currentEntryExpectsZip64Descriptor = false
    private var currentEntryFinished = false
    private val currentEntryCrc = CRC32()
    private var currentEntryBytesRead = 0L

    init {
        val inner = `in` as PushbackInputStream
        `in` = RecordingPushbackInputStream(inner, headerReads)
        if (inflaterOverride != null) {
            inf = inflaterOverride
        }
    }

    fun nextEntryStrict(): ZipEntry? {
        // 先排空上一条目，避免条目数据读取混入本地头记录。
        closeEntry()
        headerReads.begin()
        val entry = try {
            nextEntry
        } finally {
            headerReads.end()
        }
        if (entry == null) {
            headerReads.verifyEnd(`in`, localEntries)
        } else {
            currentEntry = entry
            currentEntryExpectsZip64Descriptor = headerReads.usesZip64Descriptor()
            currentEntryFinished = false
            currentEntryCrc.reset()
            currentEntryBytesRead = 0
            localEntries++
            validateEntryHeader(headerReads.localHeaderFlags(), entry.method, entry.name)
        }
        return entry
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (currentEntry != null && currentEntryExpectsZip64Descriptor) {
            return readForcedZip64Entry(b, off, len)
        }
        return super.read(b, off, len)
    }

    override fun closeEntry() {
        if (currentEntry == null) return
        try {
            if (currentEntryExpectsZip64Descriptor) {
                val scratch = ByteArray(4096)
                while (read(scratch, 0, scratch.size) != -1) {
                }
            } else {
                super.closeEntry()
            }
        } finally {
            currentEntry = null
            currentEntryExpectsZip64Descriptor = false
            currentEntryFinished = false
            currentEntryCrc.reset()
            currentEntryBytesRead = 0
        }
    }

    private fun readForcedZip64Entry(b: ByteArray, off: Int, len: Int): Int {
        if (off < 0 || len < 0 || off > b.size - len) {
            throw IndexOutOfBoundsException()
        }
        if (len == 0) return 0
        if (currentEntryFinished) return -1
        while (true) {
            if (inf.finished()) {
                finishForcedZip64Descriptor()
                currentEntryFinished = true
                return -1
            }
            if (inf.needsDictionary()) {
                throw ZipException("DEFLATE 流需要预置字典，无法解压")
            }
            if (inf.needsInput()) {
                fill()
            }
            val read = try {
                inf.inflate(b, off, len)
            } catch (error: DataFormatException) {
                throw ZipException(error.message ?: "Invalid ZLIB data format")
            }
            if (read > 0) {
                currentEntryCrc.update(b, off, read)
                currentEntryBytesRead += read
                return read
            }
            if (inf.finished()) {
                finishForcedZip64Descriptor()
                currentEntryFinished = true
                return -1
            }
            if (inf.needsDictionary()) {
                throw ZipException("DEFLATE 流需要预置字典，无法解压")
            }
            if (!inf.needsInput()) {
                throw ZipException("DEFLATE 流没有取得进展")
            }
        }
    }

    private fun finishForcedZip64Descriptor() {
        val remaining = inf.remaining
        if (remaining > 0) {
            (`in` as PushbackInputStream).unread(buf, this.len - remaining, remaining)
        }
        val input = `in` as InputStream
        val first = readU32Strict(input, "ZIP Zip64 数据描述符截断")
        val signed = first == 0x0807_4b50L
        val crc = if (signed) {
            readU32Strict(input, "ZIP Zip64 数据描述符截断")
        } else {
            first
        }
        val firstSizeWord = readU32Strict(input, "ZIP Zip64 数据描述符截断")
        val secondSizeWord = readU32Strict(input, "ZIP Zip64 数据描述符截断")
        if (forcedDescriptorMatches(crc, firstSizeWord, secondSizeWord)) {
            return
        }
        val uncompressedLow = readU32Strict(input, "ZIP Zip64 数据描述符截断")
        val uncompressedHigh = readU32Strict(input, "ZIP Zip64 数据描述符截断")
        val compressedSize = firstSizeWord or (secondSizeWord shl 32)
        val uncompressedSize = uncompressedLow or (uncompressedHigh shl 32)
        if (forcedDescriptorMatches(crc, compressedSize, uncompressedSize)) {
            return
        }
        if (crc != currentEntryCrc.value) {
            throw ZipException(
                "invalid entry CRC (expected 0x${crc.toString(16)} but got 0x${currentEntryCrc.value.toString(16)})",
            )
        }
        if (compressedSize != inf.bytesRead) {
            throw ZipException(
                "invalid entry compressed size (expected $compressedSize but got ${inf.bytesRead} bytes)",
            )
        }
        if (uncompressedSize != inf.bytesWritten || currentEntryBytesRead != inf.bytesWritten) {
            throw ZipException(
                "invalid entry size (expected $uncompressedSize but got ${inf.bytesWritten} bytes)",
            )
        }
    }

    private fun forcedDescriptorMatches(
        crc: Long,
        compressedSize: Long,
        uncompressedSize: Long,
    ): Boolean =
        crc == currentEntryCrc.value &&
            compressedSize == inf.bytesRead &&
            uncompressedSize == inf.bytesWritten &&
            currentEntryBytesRead == inf.bytesWritten

    private fun readU32Strict(input: InputStream, message: String): Long {
        val bytes = ByteArray(4)
        readFullyStrict(input, bytes, message)
        return u32At(bytes, 0)
    }

    private fun readU64Strict(input: InputStream, message: String): Long {
        val bytes = ByteArray(8)
        readFullyStrict(input, bytes, message)
        return u64At(bytes, 0)
    }

    private fun readFullyStrict(input: InputStream, target: ByteArray, message: String) {
        var offset = 0
        while (offset < target.size) {
            val read = input.read(target, offset, target.size - offset)
            if (read < 0) {
                throw IOException(message)
            }
            offset += read
        }
    }
}

/**
 * 保持 `PushbackInputStream` 类型（`ZipInputStream.readEnd()` 会强转它），
 * 同时把读过本地头的字节交给记录器。
 */
private class RecordingPushbackInputStream(
    input: InputStream,
    private val recorder: HeaderReadRecorder,
) : PushbackInputStream(input, 512) {
    override fun read(): Int {
        val value = super.read()
        recorder.recordByte(value)
        return value
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        val count = super.read(b, off, len)
        recorder.recordBytes(b, off, count)
        return count
    }
}

private class HeaderReadRecorder {
    private val prefix = ByteArray(ZIP_LOCAL_HEADER_BYTES)
    private var prefixLen = 0
    private val localHeader = ByteArrayOutputStream()
    private var recording = false

    fun begin() {
        prefixLen = 0
        localHeader.reset()
        recording = true
    }

    fun end() {
        recording = false
    }

    fun recordByte(value: Int) {
        if (!recording || value < 0) return
        if (prefixLen < prefix.size) prefix[prefixLen++] = value.toByte()
        localHeader.write(value)
    }

    fun recordBytes(b: ByteArray, off: Int, count: Int) {
        if (!recording || count <= 0) return
        val copy = minOf(count, prefix.size - prefixLen)
        if (copy > 0) {
            System.arraycopy(b, off, prefix, prefixLen, copy)
            prefixLen += copy
        }
        localHeader.write(b, off, count)
    }

    fun localHeaderFlags(): Int {
        if (prefixLen < ZIP_LOCAL_HEADER_BYTES) {
            throw IOException("ZIP 本地文件头截断：只读到 $prefixLen 字节")
        }
        return (prefix[6].toInt() and 0xFF) or ((prefix[7].toInt() and 0xFF) shl 8)
    }

    fun usesZip64Descriptor(): Boolean {
        val bytes = localHeader.toByteArray()
        if (bytes.size < ZIP_LOCAL_HEADER_BYTES) {
            throw IOException("ZIP 本地文件头截断：只读到 ${bytes.size} 字节")
        }
        val version = u16At(bytes, 4)
        val flags = u16At(bytes, 6)
        val method = u16At(bytes, 8)
        val compressedSize = u32At(bytes, 18)
        val uncompressedSize = u32At(bytes, 22)
        val nameLen = u16At(bytes, 26)
        val extraLen = u16At(bytes, 28)
        val extraStart = ZIP_LOCAL_HEADER_BYTES + nameLen
        val extraEnd = extraStart + extraLen
        if (extraEnd > bytes.size) {
            throw IOException("ZIP 本地文件头 extra 截断")
        }
        var offset = extraStart
        var hasZip64Extra = false
        while (offset + 4 <= extraEnd) {
            val id = u16At(bytes, offset)
            val len = u16At(bytes, offset + 2)
            val end = offset + 4 + len
            if (end > extraEnd) break
            if (id == 0x0001) {
                hasZip64Extra = true
                break
            }
            offset = end
        }
        return (flags and FLAG_DATA_DESCRIPTOR) != 0 &&
            method == ZipEntry.DEFLATED &&
            (version >= 45 || hasZip64Extra || compressedSize == 0xFFFF_FFFFL || uncompressedSize == 0xFFFF_FFFFL)
    }

    fun verifyEnd(input: InputStream, localEntries: Long) {
        if (prefixLen == 0) {
            throw IOException("ZIP 在条目后直接结束，缺少中央目录与 EOCD")
        }
        if (prefixLen < 4) {
            throw IOException("ZIP 条目头截断：只读到 $prefixLen 字节")
        }
        val reader = TailReader(prefix, prefixLen, input)
        val signature = reader.readU32("ZIP 条目头截断")
        when (signature) {
            SIG_CENTRAL_DIRECTORY -> {
                readCentralDirectory(reader, localEntries)
            }
            SIG_END_OF_CENTRAL_DIRECTORY -> {
                val totalEntries = readEocd(reader)
                validateArchiveCounts(localEntries, 0, totalEntries.toLong())
            }
            SIG_ZIP64_END_OF_CENTRAL_DIRECTORY -> {
                readZip64Tail(reader, localEntries, 0)
            }
            SIG_LOCAL_FILE_HEADER -> throw IOException(
                "ZIP 本地文件头截断：只读到 $prefixLen 字节",
            )
            else -> throw IOException(
                "未知的 ZIP 条目签名：0x${signature.toUInt().toString(16).padStart(8, '0')}",
            )
        }
    }

    private fun readCentralDirectory(reader: TailReader, localEntries: Long) {
        var centralEntries = 0L
        var signature = SIG_CENTRAL_DIRECTORY
        while (true) {
            when (signature) {
                SIG_CENTRAL_DIRECTORY -> {
                    val rest = reader.readBytes(
                        ZIP_CENTRAL_DIRECTORY_HEADER_BYTES - 4,
                        "ZIP 中央目录项截断",
                    )
                    val nameLen = u16At(rest, 24)
                    val extraLen = u16At(rest, 26)
                    val commentLen = u16At(rest, 28)
                    reader.skipExact(
                        nameLen.toLong() + extraLen.toLong() + commentLen.toLong(),
                        "ZIP 中央目录项可变字段截断",
                    )
                    centralEntries++
                    signature = reader.readU32("ZIP 中央目录结束记录或 EOCD 截断")
                }
                SIG_ZIP64_END_OF_CENTRAL_DIRECTORY -> {
                    readZip64Tail(reader, localEntries, centralEntries)
                    return
                }
                SIG_END_OF_CENTRAL_DIRECTORY -> {
                    val totalEntries = readEocd(reader)
                    validateArchiveCounts(localEntries, centralEntries, totalEntries.toLong())
                    return
                }
                else -> throw IOException(
                    "ZIP 中央目录后遇到未知的结束签名：0x${signature.toString(16).padStart(8, '0')}",
                )
            }
        }
    }

    private fun readZip64Tail(
        reader: TailReader,
        localEntries: Long,
        centralEntries: Long,
    ) {
        val zip64TotalEntries = readZip64Eocd(reader)
        val locatorSignature = reader.readU32("ZIP Zip64 EOCD locator 截断")
        if (locatorSignature != SIG_ZIP64_END_OF_CENTRAL_DIRECTORY_LOCATOR) {
            throw IOException(
                "ZIP Zip64 EOCD 后缺少 locator：0x${locatorSignature.toString(16).padStart(8, '0')}",
            )
        }
        reader.skipExact(16, "ZIP Zip64 EOCD locator 截断")
        val eocdSignature = reader.readU32("ZIP EOCD 截断")
        if (eocdSignature != SIG_END_OF_CENTRAL_DIRECTORY) {
            throw IOException(
                "ZIP Zip64 locator 后缺少 EOCD：0x${eocdSignature.toString(16).padStart(8, '0')}",
            )
        }
        val eocdTotalEntries = readEocd(reader)
        if (eocdTotalEntries != 0xFFFF && eocdTotalEntries.toLong() != zip64TotalEntries) {
            throw IOException(
                "ZIP EOCD 条目数（$eocdTotalEntries）与 Zip64 EOCD 条目数（$zip64TotalEntries）不一致",
            )
        }
        validateArchiveCounts(localEntries, centralEntries, zip64TotalEntries)
    }

    private fun readZip64Eocd(reader: TailReader): Long {
        val recordSize = reader.readU64("ZIP Zip64 EOCD 截断")
        if (recordSize < ZIP64_EOCD_MIN_BYTES) {
            throw IOException(
                "ZIP Zip64 EOCD 记录过短：声明 $recordSize 字节，至少需要 $ZIP64_EOCD_MIN_BYTES 字节",
            )
        }
        val core = reader.readBytes(ZIP64_EOCD_MIN_BYTES.toInt(), "ZIP Zip64 EOCD 截断")
        val totalEntries = u64At(core, 20)
        reader.skipExact(recordSize - ZIP64_EOCD_MIN_BYTES, "ZIP Zip64 EOCD 扩展字段截断")
        return totalEntries
    }

    private fun readEocd(reader: TailReader): Int {
        val rest = reader.readBytes(ZIP_EOCD_MIN_BYTES - 4, "ZIP EOCD 截断")
        val totalEntries = u16At(rest, 6)
        val commentLen = u16At(rest, 16)
        reader.skipExact(commentLen.toLong(), "ZIP EOCD comment 截断")
        reader.ensureEof("ZIP EOCD 后存在多余字节")
        return totalEntries
    }

    private fun validateArchiveCounts(
        localEntries: Long,
        centralEntries: Long,
        totalEntries: Long,
    ) {
        if (centralEntries != localEntries) {
            throw IOException(
                "ZIP 中央目录条目数（$centralEntries）与本地条目数（$localEntries）不一致",
            )
        }
        if (totalEntries != centralEntries) {
            throw IOException(
                "ZIP EOCD 条目数（$totalEntries）与中央目录条目数（$centralEntries）不一致",
            )
        }
    }

    private fun u16At(bytes: ByteArray, offset: Int): Int {
        return (bytes[offset].toInt() and 0xFF) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 8)
    }

}

private class TailReader(
    private val prefix: ByteArray,
    private val prefixLen: Int,
    private val input: InputStream,
) {
    private var pos = 0

    fun readU32(message: String): Long {
        val bytes = readBytes(4, message)
        return (bytes[0].toLong() and 0xFF) or
            ((bytes[1].toLong() and 0xFF) shl 8) or
            ((bytes[2].toLong() and 0xFF) shl 16) or
            ((bytes[3].toLong() and 0xFF) shl 24)
    }

    fun readU64(message: String): Long {
        val bytes = readBytes(8, message)
        var value = 0L
        for (index in 7 downTo 0) {
            value = (value shl 8) or (bytes[index].toLong() and 0xFF)
        }
        return value
    }

    fun readBytes(count: Int, message: String): ByteArray {
        val out = ByteArray(count)
        readFully(out, 0, count, message)
        return out
    }

    fun skipExact(count: Long, message: String) {
        var remaining = count
        val buffer = ByteArray(4096)
        while (remaining > 0) {
            val want = minOf(remaining, buffer.size.toLong()).toInt()
            readFully(buffer, 0, want, message)
            remaining -= want
        }
    }

    fun ensureEof(message: String) {
        if (pos < prefixLen) throw IOException(message)
        if (input.read() != -1) throw IOException(message)
    }

    private fun readFully(buffer: ByteArray, offset: Int, count: Int, message: String) {
        var filled = 0
        while (filled < count) {
            val read = if (pos < prefixLen) {
                val copy = minOf(prefixLen - pos, count - filled)
                System.arraycopy(prefix, pos, buffer, offset + filled, copy)
                pos += copy
                copy
            } else {
                input.read(buffer, offset + filled, count - filled)
            }
            if (read < 0) throw IOException(message)
            filled += read
        }
    }
}
