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
            val _ = runCatching { spill?.discard() }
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
private const val ZIP64_EXTRA_ID = 0x0001
private const val MAX_U16 = 0xFFFF
private const val MAX_U32 = 0xFFFF_FFFFL

private fun u16At(bytes: ByteArray, offset: Int): Int {
    return (bytes[offset].toInt() and 0xFF) or
        ((bytes[offset + 1].toInt() and 0xFF) shl 8)
}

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
    if (isUnsafeZipEntryPath(name)) {
        throw ZipException("Invalid zip entry path: $name")
    }
    if ((flags and ENCRYPTED_FLAGS) != 0) {
        throw IOException("条目 $name 已加密（flags=0x%04x），不支持转写".format(flags))
    }
    if (method == ZipEntry.STORED && (flags and FLAG_DATA_DESCRIPTOR) != 0) {
        throw IOException("STORED 条目 $name 带数据描述符，无法确定安全的数据边界")
    }
}

private data class LocalHeaderInfo(
    val flags: Int,
    val crc: Long,
    val compressedSize: Long,
    val uncompressedSize: Long,
    val nameBytes: ByteArray,
    val usesZip64Descriptor: Boolean,
)

private data class LocalEntryRecord(
    val offset: Long,
    val nameBytes: ByteArray,
    val crc: Long,
    val compressedSize: Long,
    val uncompressedSize: Long,
)

private data class CentralEntryFields(
    val crc: Long,
    val compressedSize: Long,
    val uncompressedSize: Long,
    val localOffset: Long,
    val diskStart: Long,
)

private data class EocdFields(
    val disk: Int,
    val cdStartDisk: Int,
    val entriesOnDisk: Int,
    val totalEntries: Int,
    val cdSize: Long,
    val cdOffset: Long,
)

private data class Zip64EocdFields(
    val disk: Long,
    val cdStartDisk: Long,
    val entriesOnDisk: Long,
    val totalEntries: Long,
    val cdSize: Long,
    val cdOffset: Long,
)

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
    private val recordingInput: RecordingPushbackInputStream
    private val localRecords = mutableListOf<LocalEntryRecord>()
    private var currentEntry: ZipEntry? = null
    private var currentLocalHeader: LocalHeaderInfo? = null
    private var currentEntryOffset = 0L
    private var currentEntryExpectsZip64Descriptor = false
    private var currentEntryFinished = false
    private val currentEntryCrc = CRC32()
    private var currentEntryBytesRead = 0L
    private var currentEntryCompressedBytes = 0L

    init {
        val inner = `in` as PushbackInputStream
        recordingInput = RecordingPushbackInputStream(inner, headerReads)
        `in` = recordingInput
        if (inflaterOverride != null) {
            inf = inflaterOverride
        }
    }

    fun nextEntryStrict(): ZipEntry? {
        // 先排空上一条目，避免条目数据读取混入本地头记录。
        closeEntry()
        val entryOffset = recordingInput.position
        headerReads.begin()
        val entry = try {
            nextEntry
        } finally {
            headerReads.end()
        }
        if (entry == null) {
            headerReads.verifyEnd(`in`, localRecords, entryOffset)
        } else {
            val header = headerReads.parseLocalHeader()
            validateEntryHeader(header.flags, entry.method, entry.name)
            currentEntry = entry
            currentLocalHeader = header
            currentEntryOffset = entryOffset
            currentEntryExpectsZip64Descriptor = header.usesZip64Descriptor
            currentEntryFinished = false
            currentEntryCrc.reset()
            currentEntryBytesRead = 0
            currentEntryCompressedBytes = 0
        }
        return entry
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        val read = if (currentEntry != null && currentEntryExpectsZip64Descriptor) {
            readForcedZip64Entry(b, off, len)
        } else {
            super.read(b, off, len)
        }
        if (read > 0) {
            currentEntryCrc.update(b, off, read)
            currentEntryBytesRead += read
        }
        return read
    }

    override fun closeEntry() {
        val entry = currentEntry ?: return
        val header = currentLocalHeader ?: return
        try {
            if (currentEntryExpectsZip64Descriptor) {
                val scratch = ByteArray(4096)
                while (read(scratch, 0, scratch.size) != -1) {
                }
                currentEntryCompressedBytes = compressedByteCount(entry)
                appendLocalRecord(header)
            } else if ((header.flags and FLAG_DATA_DESCRIPTOR) != 0) {
                val scratch = ByteArray(4096)
                while (read(scratch, 0, scratch.size) != -1) {
                }
                currentEntryCompressedBytes = compressedByteCount(entry)
                super.closeEntry()
                appendLocalRecord(header)
            } else {
                super.closeEntry()
                appendLocalRecord(header)
            }
        } finally {
            currentEntry = null
            currentLocalHeader = null
            currentEntryExpectsZip64Descriptor = false
            currentEntryFinished = false
            currentEntryCrc.reset()
            currentEntryBytesRead = 0
            currentEntryCompressedBytes = 0
        }
    }

    private fun compressedByteCount(entry: ZipEntry): Long =
        if (entry.method == ZipEntry.DEFLATED) inf.bytesRead else currentEntryBytesRead

    private fun appendLocalRecord(header: LocalHeaderInfo) {
        val hasDescriptor = (header.flags and FLAG_DATA_DESCRIPTOR) != 0
        localRecords += if (hasDescriptor) {
            LocalEntryRecord(
                offset = currentEntryOffset,
                nameBytes = header.nameBytes,
                crc = currentEntryCrc.value,
                compressedSize = currentEntryCompressedBytes,
                uncompressedSize = currentEntryBytesRead,
            )
        } else {
            LocalEntryRecord(
                offset = currentEntryOffset,
                nameBytes = header.nameBytes,
                crc = header.crc,
                compressedSize = header.compressedSize,
                uncompressedSize = header.uncompressedSize,
            )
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
        val pushback = `in` as PushbackInputStream
        val first = readU32Strict(pushback, "ZIP Zip64 数据描述符截断")
        val signed = first == 0x0807_4b50L
        val crc = if (signed) {
            readU32Strict(pushback, "ZIP Zip64 数据描述符截断")
        } else {
            first
        }
        val firstSizeWord = readU32Strict(pushback, "ZIP Zip64 数据描述符截断")
        val secondSizeWord = readU32Strict(pushback, "ZIP Zip64 数据描述符截断")
        if (
            inf.bytesRead < MAX_U32 &&
            inf.bytesWritten < MAX_U32 &&
            forcedDescriptorMatches(crc, firstSizeWord, secondSizeWord)
        ) {
            // 当未压缩大小为 0 时，64 位 Zip64 描述符中 csize64 的高 32 位也是 0，
            // 会与 32 位窄描述符的 (csize32, usize32=0) 碰撞；合法窄描述符后必为
            // 下一个 ZIP 记录签名（PK..），绝不会是 0x00000000（64 位 usize64 的低 4 字节）。
            if (inf.bytesWritten != 0L || peekU32OrNull(pushback) != 0L) {
                return
            }
        }
        val uncompressedLow = readU32Strict(pushback, "ZIP Zip64 数据描述符截断")
        val uncompressedHigh = readU32Strict(pushback, "ZIP Zip64 数据描述符截断")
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

    private fun peekU32OrNull(input: PushbackInputStream): Long? {
        val peek = ByteArray(4)
        var filled = 0
        while (filled < 4) {
            val read = input.read(peek, filled, 4 - filled)
            if (read < 0) break
            filled += read
        }
        if (filled > 0) {
            input.unread(peek, 0, filled)
        }
        return if (filled == 4) u32At(peek, 0) else null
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
    var position: Long = 0L
        private set

    override fun read(): Int {
        val value = super.read()
        if (value >= 0) position++
        recorder.recordByte(value)
        return value
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        val count = super.read(b, off, len)
        if (count > 0) position += count
        recorder.recordBytes(b, off, count)
        return count
    }

    override fun unread(b: Int) {
        super.unread(b)
        position--
    }

    override fun unread(b: ByteArray) {
        super.unread(b, 0, b.size)
        position -= b.size
    }

    override fun unread(b: ByteArray, off: Int, len: Int) {
        super.unread(b, off, len)
        position -= len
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

    fun parseLocalHeader(): LocalHeaderInfo {
        val bytes = localHeader.toByteArray()
        if (bytes.size < ZIP_LOCAL_HEADER_BYTES) {
            throw IOException("ZIP 本地文件头截断：只读到 ${bytes.size} 字节")
        }
        val version = u16At(bytes, 4)
        val flags = u16At(bytes, 6)
        val method = u16At(bytes, 8)
        val crc = u32At(bytes, 14)
        val compressedSize32 = u32At(bytes, 18)
        val uncompressedSize32 = u32At(bytes, 22)
        val nameLen = u16At(bytes, 26)
        val extraLen = u16At(bytes, 28)
        val extraStart = ZIP_LOCAL_HEADER_BYTES + nameLen
        val extraEnd = extraStart + extraLen
        if (extraEnd > bytes.size) {
            throw IOException("ZIP 本地文件头 extra 截断")
        }
        val nameBytes = bytes.copyOfRange(ZIP_LOCAL_HEADER_BYTES, extraStart)
        val extra = bytes.copyOfRange(extraStart, extraEnd)
        val hasDescriptor = (flags and FLAG_DATA_DESCRIPTOR) != 0
        val hasZip64Extra = findExtraField(extra, ZIP64_EXTRA_ID) != null
        val usesZip64Descriptor = hasDescriptor &&
            method == ZipEntry.DEFLATED &&
            (
                version >= 45 ||
                    hasZip64Extra ||
                    compressedSize32 == MAX_U32 ||
                    uncompressedSize32 == MAX_U32
                )
        val (compressedSize, uncompressedSize) = if (
            !hasDescriptor && (compressedSize32 == MAX_U32 || uncompressedSize32 == MAX_U32)
        ) {
            val sizes = readLocalZip64Sizes(extra, compressedSize32, uncompressedSize32)
                ?: throw IOException(
                    "条目 ${String(nameBytes, Charsets.UTF_8)} 使用了 Zip64 扩展大小，但本地 extra 缺少有效的 Zip64 字段",
                )
            sizes.second to sizes.first
        } else {
            compressedSize32 to uncompressedSize32
        }
        return LocalHeaderInfo(
            flags = flags,
            crc = crc,
            compressedSize = compressedSize,
            uncompressedSize = uncompressedSize,
            nameBytes = nameBytes,
            usesZip64Descriptor = usesZip64Descriptor,
        )
    }

    fun verifyEnd(
        input: InputStream,
        localRecords: List<LocalEntryRecord>,
        tailStart: Long,
    ) {
        if (prefixLen == 0) {
            throw IOException("ZIP 在条目后直接结束，缺少中央目录与 EOCD")
        }
        if (prefixLen < 4) {
            throw IOException("ZIP 条目头截断：只读到 $prefixLen 字节")
        }
        val reader = TailReader(prefix, prefixLen, input, tailStart)
        val firstSignatureOffset = reader.currentPosition()
        val firstSignature = reader.readU32("ZIP 条目头截断")
        if (firstSignature == SIG_LOCAL_FILE_HEADER) {
            throw IOException("ZIP 本地文件头截断：只读到 $prefixLen 字节")
        }
        validateTail(reader, firstSignature, firstSignatureOffset, localRecords)
    }

    private fun validateTail(
        reader: TailReader,
        firstSignature: Long,
        firstSignatureOffset: Long,
        localRecords: List<LocalEntryRecord>,
    ) {
        val matched = BooleanArray(localRecords.size)
        val recordByOffset = HashMap<Long, Int>(localRecords.size)
        for ((index, record) in localRecords.withIndex()) {
            if (recordByOffset.put(record.offset, index) != null) {
                throw IOException("ZIP 本地条目偏移重复：${record.offset}")
            }
        }

        var centralEntries = 0L
        var centralStart = if (firstSignature == SIG_CENTRAL_DIRECTORY) firstSignatureOffset else null
        var signature = firstSignature
        var signatureOffset = firstSignatureOffset
        while (true) {
            when (signature) {
                SIG_CENTRAL_DIRECTORY -> {
                    if (centralStart == null) centralStart = signatureOffset
                    val rest = reader.readBytes(
                        ZIP_CENTRAL_DIRECTORY_HEADER_BYTES - 4,
                        "ZIP 中央目录项截断",
                    )
                    val nameLen = u16At(rest, 24)
                    val extraLen = u16At(rest, 26)
                    val commentLen = u16At(rest, 28)
                    val nameBytes = reader.readBytes(nameLen, "ZIP 中央目录条目名截断")
                    val extra = reader.readBytes(extraLen, "ZIP 中央目录 extra 截断")
                    reader.skipExact(commentLen.toLong(), "ZIP 中央目录 comment 截断")
                    val fields = parseCentralEntryFields(rest, extra)
                    validateCentralEntry(
                        localRecords,
                        matched,
                        recordByOffset,
                        nameBytes,
                        fields,
                    )
                    centralEntries++
                    signatureOffset = reader.currentPosition()
                    signature = reader.readU32("ZIP 中央目录结束记录或 EOCD 截断")
                }

                SIG_ZIP64_END_OF_CENTRAL_DIRECTORY -> {
                    val centralEnd = signatureOffset
                    val zip64Offset = signatureOffset
                    val zip64 = readZip64Eocd(reader)
                    val locatorSignature = reader.readU32("ZIP Zip64 EOCD locator 截断")
                    if (locatorSignature != SIG_ZIP64_END_OF_CENTRAL_DIRECTORY_LOCATOR) {
                        throw IOException(
                            "ZIP Zip64 EOCD 后缺少 locator：0x${locatorSignature.toString(16).padStart(8, '0')}",
                        )
                    }
                    val locator = reader.readBytes(16, "ZIP Zip64 EOCD locator 截断")
                    val locatorDisk = u32At(locator, 0)
                    val locatorRecordOffset = u64At(locator, 4)
                    val totalDisks = u32At(locator, 12)
                    if (locatorDisk != 0L || totalDisks != 1L) {
                        throw IOException(
                            "ZIP Zip64 locator 指示多卷 ZIP（disk=$locatorDisk, total_disks=$totalDisks），不支持转写",
                        )
                    }
                    if (locatorRecordOffset != zip64Offset) {
                        throw IOException(
                            "ZIP Zip64 locator 记录的 EOCD 偏移（$locatorRecordOffset）与实际位置（$zip64Offset）不一致",
                        )
                    }
                    val eocdSignature = reader.readU32("ZIP EOCD 截断")
                    if (eocdSignature != SIG_END_OF_CENTRAL_DIRECTORY) {
                        throw IOException(
                            "ZIP Zip64 locator 后缺少 EOCD：0x${eocdSignature.toString(16).padStart(8, '0')}",
                        )
                    }
                    val eocd = readEocd(reader)
                    val cdStart = centralStart ?: centralEnd
                    validateEocdAndZip64(eocd, zip64, cdStart, centralEnd)
                    validateArchiveCounts(
                        localRecords.size.toLong(),
                        centralEntries,
                        zip64.totalEntries,
                    )
                    validateAllCentralMatched(matched)
                    return
                }

                SIG_END_OF_CENTRAL_DIRECTORY -> {
                    val centralEnd = signatureOffset
                    val eocd = readEocd(reader)
                    val cdStart = centralStart ?: centralEnd
                    validateEocd(eocd, cdStart, centralEnd)
                    validateArchiveCounts(
                        localRecords.size.toLong(),
                        centralEntries,
                        eocd.totalEntries.toLong(),
                    )
                    validateAllCentralMatched(matched)
                    return
                }

                else -> throw IOException(
                    "ZIP 中央目录后遇到未知的结束签名：0x${signature.toString(16).padStart(8, '0')}",
                )
            }
        }
    }

    private fun readZip64Eocd(reader: TailReader): Zip64EocdFields {
        val recordSize = reader.readU64("ZIP Zip64 EOCD 截断")
        if (recordSize < ZIP64_EOCD_MIN_BYTES) {
            throw IOException(
                "ZIP Zip64 EOCD 记录过短：声明 $recordSize 字节，至少需要 $ZIP64_EOCD_MIN_BYTES 字节",
            )
        }
        val core = reader.readBytes(ZIP64_EOCD_MIN_BYTES.toInt(), "ZIP Zip64 EOCD 截断")
        val fields = Zip64EocdFields(
            disk = u32At(core, 4),
            cdStartDisk = u32At(core, 8),
            entriesOnDisk = u64At(core, 12),
            totalEntries = u64At(core, 20),
            cdSize = u64At(core, 28),
            cdOffset = u64At(core, 36),
        )
        reader.skipExact(recordSize - ZIP64_EOCD_MIN_BYTES, "ZIP Zip64 EOCD 扩展字段截断")
        return fields
    }

    private fun readEocd(reader: TailReader): EocdFields {
        val rest = reader.readBytes(ZIP_EOCD_MIN_BYTES - 4, "ZIP EOCD 截断")
        val fields = EocdFields(
            disk = u16At(rest, 0),
            cdStartDisk = u16At(rest, 2),
            entriesOnDisk = u16At(rest, 4),
            totalEntries = u16At(rest, 6),
            cdSize = u32At(rest, 8),
            cdOffset = u32At(rest, 12),
        )
        val commentLen = u16At(rest, 16)
        reader.skipExact(commentLen.toLong(), "ZIP EOCD comment 截断")
        reader.ensureEof("ZIP EOCD 后存在多余字节，拒绝尾随垃圾或拼接的 ZIP")
        return fields
    }

    private fun validateEocd(eocd: EocdFields, cdStart: Long, cdEnd: Long) {
        validateDiskFields(
            "EOCD",
            eocd.disk.toLong(),
            eocd.cdStartDisk.toLong(),
            eocd.entriesOnDisk.toLong(),
            eocd.totalEntries.toLong(),
        )
        validateCentralBounds("EOCD", cdStart, cdEnd, eocd.cdOffset, eocd.cdSize)
    }

    private fun validateEocdAndZip64(
        eocd: EocdFields,
        zip64: Zip64EocdFields,
        cdStart: Long,
        cdEnd: Long,
    ) {
        validateDiskFields(
            "EOCD",
            eocd.disk.toLong(),
            eocd.cdStartDisk.toLong(),
            eocd.entriesOnDisk.toLong(),
            eocd.totalEntries.toLong(),
        )
        validateDiskFields(
            "Zip64 EOCD",
            zip64.disk,
            zip64.cdStartDisk,
            zip64.entriesOnDisk,
            zip64.totalEntries,
        )
        if (eocd.totalEntries != MAX_U16 && eocd.totalEntries.toLong() != zip64.totalEntries) {
            throw IOException(
                "ZIP EOCD 条目数（${eocd.totalEntries}）与 Zip64 EOCD 条目数（${zip64.totalEntries}）不一致",
            )
        }
        if (eocd.cdSize != MAX_U32 && eocd.cdSize != zip64.cdSize) {
            throw IOException(
                "ZIP EOCD 中央目录大小（${eocd.cdSize}）与 Zip64 EOCD（${zip64.cdSize}）不一致",
            )
        }
        if (eocd.cdOffset != MAX_U32 && eocd.cdOffset != zip64.cdOffset) {
            throw IOException(
                "ZIP EOCD 中央目录偏移（${eocd.cdOffset}）与 Zip64 EOCD（${zip64.cdOffset}）不一致",
            )
        }
        validateCentralBounds("Zip64 EOCD", cdStart, cdEnd, zip64.cdOffset, zip64.cdSize)
    }

    private fun validateDiskFields(
        label: String,
        disk: Long,
        cdStartDisk: Long,
        entriesOnDisk: Long,
        totalEntries: Long,
    ) {
        if (disk != 0L || cdStartDisk != 0L) {
            throw IOException(
                "ZIP $label 指示多卷 ZIP（disk=$disk, cd_start_disk=$cdStartDisk），不支持转写",
            )
        }
        if (entriesOnDisk != totalEntries) {
            throw IOException(
                "ZIP $label 本卷条目数（$entriesOnDisk）与总条目数（$totalEntries）不一致",
            )
        }
    }

    private fun validateCentralBounds(
        label: String,
        cdStart: Long,
        cdEnd: Long,
        declaredOffset: Long,
        declaredSize: Long,
    ) {
        val actualSize = cdEnd - cdStart
        if (actualSize < 0) {
            throw IOException("ZIP $label 记录的位置早于中央目录起点")
        }
        if (declaredOffset != cdStart) {
            throw IOException(
                "ZIP $label 声明的中央目录偏移（$declaredOffset）与实际位置（$cdStart）不一致",
            )
        }
        if (declaredSize != actualSize) {
            throw IOException(
                "ZIP $label 声明的中央目录大小（$declaredSize）与实际大小（$actualSize）不一致",
            )
        }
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

    private fun validateAllCentralMatched(matched: BooleanArray) {
        if (matched.any { !it }) {
            throw IOException("ZIP 中央目录未覆盖全部本地条目")
        }
    }

    private fun validateCentralEntry(
        localRecords: List<LocalEntryRecord>,
        matched: BooleanArray,
        recordByOffset: Map<Long, Int>,
        nameBytes: ByteArray,
        fields: CentralEntryFields,
    ) {
        val centralName = String(nameBytes, Charsets.UTF_8)
        if (fields.diskStart != 0L) {
            throw IOException(
                "ZIP 中央目录条目 $centralName 的分卷号非零（${fields.diskStart}）",
            )
        }
        val index = recordByOffset[fields.localOffset]
            ?: throw IOException(
                "ZIP 中央目录条目 $centralName 的本地头偏移（${fields.localOffset}）找不到对应本地条目",
            )
        if (matched[index]) {
            throw IOException("ZIP 中央目录重复引用了本地头偏移 ${fields.localOffset}")
        }
        val local = localRecords[index]
        if (!nameBytes.contentEquals(local.nameBytes)) {
            throw IOException(
                "ZIP 中央目录条目名（$centralName）与本地头（${String(local.nameBytes, Charsets.UTF_8)}）不一致",
            )
        }
        if (
            fields.crc != local.crc ||
            fields.compressedSize != local.compressedSize ||
            fields.uncompressedSize != local.uncompressedSize
        ) {
            throw IOException(
                "ZIP 中央目录条目 ${String(local.nameBytes, Charsets.UTF_8)} 的 CRC 或大小与本地头不一致",
            )
        }
        matched[index] = true
    }
}

private fun parseCentralEntryFields(rest: ByteArray, extra: ByteArray): CentralEntryFields {
    val crc = u32At(rest, 12)
    val compressedSize32 = u32At(rest, 16)
    val uncompressedSize32 = u32At(rest, 20)
    val diskStart16 = u16At(rest, 30)
    val localOffset32 = u32At(rest, 38)

    var compressedSize = compressedSize32
    var uncompressedSize = uncompressedSize32
    var localOffset = localOffset32
    var diskStart = diskStart16.toLong()

    val needU = uncompressedSize32 == MAX_U32
    val needC = compressedSize32 == MAX_U32
    val needO = localOffset32 == MAX_U32
    val needD = diskStart16 == MAX_U16

    if (needU || needC || needO || needD) {
        val data = findExtraField(extra, ZIP64_EXTRA_ID)
            ?: throw IOException("ZIP 中央目录项使用了 Zip64 字段，但 extra 缺少有效的 0x0001 字段")
        val strictLen = (if (needU) 8 else 0) +
            (if (needC) 8 else 0) +
            (if (needO) 8 else 0) +
            (if (needD) 4 else 0)

        var handledLegacy = false
        if (data.size > strictLen) {
            if ((!needU || !needC) && needO && (data.size == 24 || data.size == 28)) {
                val candU = u64At(data, 0)
                val candC = u64At(data, 8)
                val candO = u64At(data, 16)
                if ((!needU && candU != uncompressedSize32) || (!needC && candC != compressedSize32)) {
                    throw IOException("ZIP 中央目录项 Zip64 extra 与 32 位大小字段不一致")
                }
                val candD = when {
                    needD -> {
                        if (data.size != 28) {
                            throw IOException("ZIP 中央目录项 Zip64 extra 缺少分卷号")
                        }
                        u32At(data, 24)
                    }
                    data.size == 28 -> {
                        val d = u32At(data, 24)
                        if (d != diskStart16.toLong()) {
                            throw IOException("ZIP 中央目录项 Zip64 extra 与 16 位分卷号不一致")
                        }
                        d
                    }
                    else -> diskStart16.toLong()
                }
                uncompressedSize = candU
                compressedSize = candC
                localOffset = candO
                diskStart = candD
                handledLegacy = true
            } else if (!needU && needC && !needO && !needD && data.size == 16) {
                val candU = u64At(data, 0)
                if (candU != uncompressedSize32) {
                    throw IOException("ZIP 中央目录项 Zip64 extra 与 32 位未压缩大小不一致")
                }
                compressedSize = u64At(data, 8)
                handledLegacy = true
            }
        }

        if (!handledLegacy) {
            var pos = 0
            if (needU) {
                if (pos + 8 > data.size) {
                    throw IOException("ZIP 中央目录项 Zip64 extra 缺少未压缩大小")
                }
                uncompressedSize = u64At(data, pos)
                pos += 8
            }
            if (needC) {
                if (pos + 8 > data.size) {
                    throw IOException("ZIP 中央目录项 Zip64 extra 缺少压缩大小")
                }
                compressedSize = u64At(data, pos)
                pos += 8
            }
            if (needO) {
                if (pos + 8 > data.size) {
                    throw IOException("ZIP 中央目录项 Zip64 extra 缺少本地头偏移")
                }
                localOffset = u64At(data, pos)
                pos += 8
            }
            if (needD) {
                if (pos + 4 > data.size) {
                    throw IOException("ZIP 中央目录项 Zip64 extra 缺少分卷号")
                }
                diskStart = u32At(data, pos)
            }
        }
    }

    return CentralEntryFields(
        crc = crc,
        compressedSize = compressedSize,
        uncompressedSize = uncompressedSize,
        localOffset = localOffset,
        diskStart = diskStart,
    )
}

private fun findExtraField(extra: ByteArray, wanted: Int): ByteArray? {
    var offset = 0
    while (offset + 4 <= extra.size) {
        val id = u16At(extra, offset)
        val len = u16At(extra, offset + 2)
        val start = offset + 4
        val end = start + len
        if (end > extra.size) return null
        if (id == wanted) return extra.copyOfRange(start, end)
        offset = end
    }
    return null
}

private fun readLocalZip64Sizes(
    extra: ByteArray,
    compressedSize: Long,
    uncompressedSize: Long,
): Pair<Long, Long>? {
    val needUncompressed = uncompressedSize == MAX_U32
    val needCompressed = compressedSize == MAX_U32
    if (!needUncompressed && !needCompressed) {
        return uncompressedSize to compressedSize
    }
    val data = findExtraField(extra, ZIP64_EXTRA_ID) ?: return null
    val uncompressed = if (needUncompressed) {
        if (data.size < 8) return null
        u64At(data, 0)
    } else {
        uncompressedSize
    }
    val compressed = if (needCompressed) {
        when {
            needUncompressed -> {
                if (data.size < 16) return null
                u64At(data, 8)
            }

            data.size == 8 -> u64At(data, 0)
            data.size >= 16 -> u64At(data, 8)
            else -> return null
        }
    } else {
        compressedSize
    }
    return uncompressed to compressed
}

private class TailReader(
    private val prefix: ByteArray,
    private val prefixLen: Int,
    private val input: InputStream,
    startOffset: Long,
) {
    private var pos = 0
    private var absolutePosition = startOffset

    fun currentPosition(): Long = absolutePosition

    fun readU32(message: String): Long {
        val bytes = readBytes(4, message)
        return u32At(bytes, 0)
    }

    fun readU64(message: String): Long {
        val bytes = readBytes(8, message)
        return u64At(bytes, 0)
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
            absolutePosition += read
            filled += read
        }
    }
}
