package com.cyanix.pixfold.nativebridge

import com.cyanix.pixfold.domain.pack.CbzCodec
import com.cyanix.pixfold.domain.pack.CbzCodecRegistry
import com.cyanix.pixfold.domain.pack.CbzPageEntry
import com.cyanix.pixfold.domain.pack.PageByteSource
import com.cyanix.pixfold.domain.pack.SpillStore
import java.io.InputStream
import java.io.OutputStream

/**
 * [CbzCodec] 的 Rust 实现：把调用转给 [PixFoldNative]。
 *
 * ## 这个类只做三件事
 *
 * 1. 把 Kotlin 的 `List<CbzPageEntry>` 拆成 JNI 要的两个 `Array<String>`；
 * 2. 把 Kotlin 的函数类型包成 JNI 可回调的 `fun interface`；
 * 3. 把「该时刻的本地时区偏移」显式算出来传下去。
 *
 * **不判断任何业务规则**（条目顺序、缺页、时间戳合法性都在 domain 侧判过）。
 * 这里一旦写 if，两份实现就会开始漂移。
 *
 * ## 时区偏移为什么必须在这里算
 *
 * ZIP 的 DOS 时间字段没有时区，JDK 的 `ZipEntry.setTime` 按本地时区换算。
 * Rust 侧收的是「毫秒时间戳 + 偏移秒数」。若不传偏移（当 UTC 处理），同一台机器上
 * Kotlin 版与 Rust 版的产物会差 8 小时（东八区），逐字节比对立刻红。
 */
object NativeCbzCodec : CbzCodec {

    override fun writeStreaming(
        comicInfoXml: String,
        pages: List<CbzPageEntry>,
        source: PageByteSource,
        out: OutputStream,
        timeMillis: Long,
        onPageWritten: (Int, Int) -> Unit,
    ): Int {
        val itemIds = Array(pages.size) { pages[it].itemId }
        val fileNames = Array(pages.size) { pages[it].fileName }
        val jniSource = PixFoldNative.PageSource { itemId -> source.openFor(itemId) }
        val jniProgress = PixFoldNative.PageProgress { done, total -> onPageWritten(done, total) }
        val written = PixFoldNative.writeCbz(
            out = out,
            comicInfoXml = comicInfoXml,
            itemIds = itemIds,
            fileNames = fileNames,
            source = jniSource,
            timeMillis = timeMillis,
            utcOffsetSeconds = utcOffsetSecondsAt(timeMillis),
            progress = jniProgress,
        )
        check(written >= 0) { "Rust writeCbz 失败（已抛异常）" }
        return written
    }

    override fun rewrite(
        input: InputStream,
        out: OutputStream,
        comicInfoXml: String,
        timeMillis: Long,
        spillStore: SpillStore?,
        onEntryWritten: (done: Int, total: Int) -> Unit,
        shouldStop: () -> Boolean,
    ): Int {
        val written = PixFoldNative.rewriteCbz(
            input = input,
            out = out,
            comicInfoXml = comicInfoXml,
            timeMillis = timeMillis,
            utcOffsetSeconds = utcOffsetSecondsAt(timeMillis),
            inlineLimit = CBZ_INLINE_LIMIT_BYTES,
            spillStore = spillStore,
            onEntryWritten = PixFoldNative.EntryProgress { done, total -> onEntryWritten(done, total) },
            shouldStop = PixFoldNative.StopSignal { shouldStop() },
        )
        check(written >= 0) { "Rust rewriteCbz 失败（已抛异常）" }
        return written
    }

    /**
     * 装上 Rust 实现；`.so` 不在（或当前 ABI 没有产物）时返回 `false` 并保持 Kotlin 实现。
     *
     * 在 `PixFoldApplication.onCreate` 里调一次。
     */
    fun installIfAvailable(): Boolean {
        if (!PixFoldNative.isAvailable) return false
        CbzCodecRegistry.install(this)
        return true
    }
}

/** 单条目内联上限，与 `CbzMetaRewriter.INLINE_LIMIT_BYTES` 同值。 */
const val CBZ_INLINE_LIMIT_BYTES: Long = 8L * 1024 * 1024