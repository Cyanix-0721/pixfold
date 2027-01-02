package com.cyanix.pixfold.domain.pack

import java.io.File
import java.io.RandomAccessFile

/**
 * 测试用的文件版 [SpillStore]。
 *
 * ## 为什么放在测试源集而不是 `main`
 *
 * `domain/src/main` 里**不许有文件系统依赖** —— 那是「迁 Rust 时最后那处 `java.io.File`
 * 必须消失」的直接要求（`AdapterBoundaryTest` 会扫 `main` 的非注释代码）。
 * 但测试需要真实的落盘行为（T13/T14 要验「超过 8 MiB 真的转到磁盘」），
 * 所以实现放这里。
 *
 * 生产实现是 `app/.../nativebridge/FileSpillStore.kt`（基于 `cacheDir`）。
 */
class TempFileSpillStore(private val directory: File) : SpillStore {

    init {
        directory.mkdirs()
    }

    override fun create(): SpillSlot = FileSlot(File.createTempFile("cbzmeta-", ".bin", directory))

    private class FileSlot(private val file: File) : SpillSlot {
        private val raf = RandomAccessFile(file, "rw")
        private var writable = true
        private var discarded = false

        override fun write(bytes: ByteArray) {
            check(!discarded) { "槽位已丢弃" }
            check(writable) { "槽位在 finishWrite 之后又被写入" }
            raf.write(bytes)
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
            val _ = runCatching { raf.close() }
            val _ = runCatching { file.delete() }
        }
    }
}
