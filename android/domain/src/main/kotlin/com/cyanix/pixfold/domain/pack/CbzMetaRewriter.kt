package com.cyanix.pixfold.domain.pack

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.PushbackInputStream
import java.util.zip.CRC32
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
private const val SIG_LOCAL_FILE_HEADER = 0x0403_4b50
private const val SIG_CENTRAL_DIRECTORY = 0x0201_4b50
private const val SIG_END_OF_CENTRAL_DIRECTORY = 0x0605_4b50
private const val FLAG_DATA_DESCRIPTOR = 0x0008
private const val ENCRYPTED_FLAGS = 0x0001 or 0x0040 or 0x2000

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
private class StrictZipInputStream(input: InputStream) : ZipInputStream(input) {
    private val headerReads = HeaderReadRecorder()

    init {
        val inner = `in` as PushbackInputStream
        `in` = RecordingPushbackInputStream(inner, headerReads)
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
            headerReads.verifyEnd(`in`)
        } else {
            validateEntryHeader(headerReads.localHeaderFlags(), entry.method, entry.name)
        }
        return entry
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
    private var recording = false

    fun begin() {
        prefixLen = 0
        recording = true
    }

    fun end() {
        recording = false
    }

    fun recordByte(value: Int) {
        if (!recording || value < 0) return
        if (prefixLen < prefix.size) prefix[prefixLen++] = value.toByte()
    }

    fun recordBytes(b: ByteArray, off: Int, count: Int) {
        if (!recording || count <= 0) return
        val copy = minOf(count, prefix.size - prefixLen)
        if (copy > 0) {
            System.arraycopy(b, off, prefix, prefixLen, copy)
            prefixLen += copy
        }
    }

    fun localHeaderFlags(): Int {
        if (prefixLen < ZIP_LOCAL_HEADER_BYTES) {
            throw IOException("ZIP 本地文件头截断：只读到 $prefixLen 字节")
        }
        return (prefix[6].toInt() and 0xFF) or ((prefix[7].toInt() and 0xFF) shl 8)
    }

    fun verifyEnd(input: InputStream) {
        if (prefixLen == 0) return
        if (prefixLen < 4) {
            throw IOException("ZIP 条目头截断：只读到 $prefixLen 字节")
        }
        val signature =
            (prefix[0].toInt() and 0xFF) or
                ((prefix[1].toInt() and 0xFF) shl 8) or
                ((prefix[2].toInt() and 0xFF) shl 16) or
                ((prefix[3].toInt() and 0xFF) shl 24)
        when (signature) {
            SIG_CENTRAL_DIRECTORY -> {
                if (prefixLen < ZIP_LOCAL_HEADER_BYTES) {
                    throw IOException("ZIP 中央目录头截断：只读到 $prefixLen 字节")
                }
                readRequiredBytes(
                    input,
                    ZIP_CENTRAL_DIRECTORY_HEADER_BYTES - prefixLen,
                    "ZIP 中央目录头截断：固定头不足 $ZIP_CENTRAL_DIRECTORY_HEADER_BYTES 字节",
                )
                return
            }
            SIG_END_OF_CENTRAL_DIRECTORY -> {
                if (prefixLen < ZIP_EOCD_MIN_BYTES) {
                    throw IOException("ZIP EOCD 截断：只读到 $prefixLen 字节")
                }
                return
            }
            SIG_LOCAL_FILE_HEADER -> throw IOException(
                "ZIP 本地文件头截断：只读到 $prefixLen 字节",
            )
            else -> throw IOException(
                "未知的 ZIP 条目签名：0x${signature.toUInt().toString(16).padStart(8, '0')}",
            )
        }
    }

    private fun readRequiredBytes(input: InputStream, count: Int, message: String) {
        var remaining = count
        val buffer = ByteArray(count)
        while (remaining > 0) {
            val read = input.read(buffer, 0, remaining)
            if (read < 0) throw IOException(message)
            remaining -= read
        }
    }
}
