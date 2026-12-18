package com.cyanix.pixfold.nativebridge

import com.cyanix.pixfold.domain.pack.SpillSlot
import com.cyanix.pixfold.domain.pack.SpillStore
import java.io.File
import java.io.RandomAccessFile
import java.util.concurrent.atomic.AtomicLong

/**
 * 基于本地文件的 [PixFoldNative.SpillStore] 实现。
 *
 * ## 这个类存在的全部理由
 *
 * 迁移前，`domain/pack/CbzMetaRewriter.kt` 直接收 `java.io.File spillDir` 并调
 * `File.createTempFile` —— 那是整个 `domain/` 里**唯一**一处文件系统依赖。
 * 把它挪到这里，`domain/` 就真的只剩「给定的字节怎么摆」这一件事了。
 *
 * ## 为什么用 `RandomAccessFile` 而不是两个流
 *
 * 槽位的生命周期是「写 → finishWrite → 从头读 → discard」。用同一个 `RandomAccessFile`
 * 来回 seek 比「关掉写流再开读流」少一次 open/close，也少一个「关的时候抛异常」的分支。
 *
 * ## 清理责任
 *
 * [discard] 会被 Rust 侧在**成功与失败两条路径**上都调用。这里额外加了一道保险：
 * 进程退出时 JVM 不会替我们删临时文件，所以 [create] 会把文件登记到 [created] 里，
 * 每个实例可用 [cleanupAll] 收尾；app 启动时则用 [cleanupStale] 直接扫描目录，
 * 清掉上个进程被终止时留下的文件。
 *
 * @param directory 临时文件目录。生产传 `context.cacheDir`。
 */
class FileSpillStore internal constructor(
    private val directory: File,
    private val deleteFile: (File) -> Boolean,
) : SpillStore {

    constructor(directory: File) : this(directory, { file -> file.delete() })

    private val created = mutableListOf<File>()

    override fun create(): SpillSlot? = runCatching {
        if (!directory.exists() && !directory.mkdirs()) {
            return@runCatching null
        }
        val file = File.createTempFile(PREFIX, SUFFIX, directory)
        synchronized(created) { created += file }
        FileSpillSlot(file, deleteFile = deleteFile, onDiscard = { removed ->
            if (removed) {
                synchronized(created) { created.remove(file) }
            }
        }) as SpillSlot
    }.getOrNull()

    /**
     * 删掉所有登记过的槽位文件。
     *
     * 只处理本实例登记过的文件，不扫描目录，避免误删同目录其他实例仍在使用的
     * 槽位。历史进程被杀留下的文件由应用启动时的 [cleanupStale] 清理。
     */
    fun cleanupAll() {
        val snapshot = synchronized(created) { created.toList() }
        val remaining = snapshot.filterNot { file ->
            runCatching { deleteFile(file) }.getOrDefault(false) || !file.exists()
        }
        synchronized(created) {
            created.removeAll(snapshot.toSet())
            created.addAll(remaining)
        }
    }

    companion object {
        /** 前缀与 Kotlin 版 `CbzMetaRewriter` 的 `cbzmeta-` 保持一致，便于排查时对照。 */
        const val PREFIX = "cbzmeta-"
        const val SUFFIX = ".bin"

        /**
         * 按前缀清理缓存目录中的历史残留。
         *
         * `FileSpillStore` 每次转写都可能新建实例，因此不能只依赖实例内的 `created` 列表；
         * 应用启动时直接扫描目录，才能清掉上个进程被杀时留下的文件。
         */
        fun cleanupStale(directory: File): Int {
            if (!directory.isDirectory) return 0
            return directory.listFiles()
                ?.count { file ->
                    file.isFile &&
                        file.name.startsWith(PREFIX) &&
                        file.name.endsWith(SUFFIX) &&
                        file.delete()
                } ?: 0
        }
    }
}

/**
 * 单个槽位。
 *
 * 状态机：`OPEN → (finishWrite) → READABLE → (discard) → GONE`。
 * 违反状态机的调用会抛 [IllegalStateException] —— 这类错误几乎总是桥接层的 bug，
 * 静默容忍只会让问题跑到更远的地方。
 */
private class FileSpillSlot(
    private val file: File,
    private val deleteFile: (File) -> Boolean,
    private val onDiscard: (Boolean) -> Unit,
) : SpillSlot {

    private val raf = RandomAccessFile(file, "rw")
    private var writable = true
    private var discarded = false
    private var written = 0L

    override fun write(bytes: ByteArray) {
        check(!discarded) { "槽位已丢弃" }
        check(writable) { "槽位在 finishWrite 之后又被写入" }
        raf.write(bytes)
        written += bytes.size
    }

    override fun finishWrite() {
        check(!discarded) { "槽位已丢弃" }
        writable = false
        raf.seek(0)
    }

    override fun read(buffer: ByteArray): Int {
        check(!discarded) { "槽位已丢弃" }
        check(!writable) { "槽位还没 finishWrite 就被读" }
        return raf.read(buffer).coerceAtLeast(0)
    }

    override fun discard() {
        if (discarded) return
        discarded = true
        runCatching { raf.close() }
        val removed = runCatching { deleteFile(file) }.getOrDefault(false) || !file.exists()
        onDiscard(removed)
    }
}

/**
 * 当前时刻的本地时区偏移（秒）。
 *
 * ## 为什么必须显式算出来传过去
 *
 * ZIP 的 DOS 时间字段**没有时区**。JDK 的 `ZipEntry.setTime` 按本地时区换算，
 * Rust 侧拿到的是「毫秒时间戳 + 偏移」两个数。若这里传 0，同一台机器上 Kotlin 版
 * 与 Rust 版的产物会差 8 小时（东八区），逐字节比对立刻红，而用户看不出为什么。
 */
fun utcOffsetSecondsAt(millis: Long): Int {
    val offsetMillis = java.util.TimeZone.getDefault().getOffset(millis)
    return (offsetMillis / 1000).toInt()
}

/** 统计用：Rust 路径被真正走了多少次（诊断/日志用，不参与业务判断）。 */
object NativeUsageCounter {
    private val writes = AtomicLong()
    private val rewrites = AtomicLong()

    fun recordWrite() = writes.incrementAndGet()
    fun recordRewrite() = rewrites.incrementAndGet()
    fun snapshot(): String = "writes=${writes.get()} rewrites=${rewrites.get()}"
}
