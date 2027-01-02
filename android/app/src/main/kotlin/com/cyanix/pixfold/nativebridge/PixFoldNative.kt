package com.cyanix.pixfold.nativebridge

import com.cyanix.pixfold.domain.pack.SpillStore
import java.io.InputStream
import java.io.OutputStream

/**
 * Rust 核心（`rust/pixfold-core`）的 JNI 入口。
 *
 * ## 为什么在 `app` 而不是 `domain`
 *
 * `domain/` 是纯 Kotlin JVM 模块，`AdapterBoundaryTest` 每次闸门都守着它的边界
 * （零 Android 依赖、零第三方依赖）。JNI 是平台能力，按 HANDBOOK §9 的归属澄清属于
 * 「平台层」，所以放在这里。
 *
 * ## 为什么这个对象只做转发
 *
 * 领域契约（条目顺序、ComicInfo 恒第一、全有或全无）在 Kotlin 侧仍然成立，
 * 这里**不复制**任何业务判断 —— 它只把「字节从哪来、写到哪去」交给 Rust。
 * 一旦这里出现 `if (pageCount > 0)` 之类的东西，两边的规则就会开始漂移。
 *
 * ## 加载失败是显式的
 *
 * [isAvailable] 在类初始化时探测一次。调用方据此决定走 Rust 还是回退到 Kotlin 实现
 * （[com.cyanix.pixfold.domain.pack.CbzWriter]）—— 而不是让一次 `UnsatisfiedLinkError`
 * 在用户点「开始打包」时炸出来。
 */
object PixFoldNative {

    /** 库名，对应 `libpixfold_core.so` / `pixfold_core.dll`。 */
    private const val LIBRARY_NAME = "pixfold_core"

    /**
     * Rust 核心是否可用。
     *
     * `false` 表示 `.so` 没打进 APK，或当前 ABI 没有对应的产物。生产环境不应出现，
     * 但**必须能表达** —— 否则回退路径永远测不到，真出问题时也没有可走的路。
     */
    val isAvailable: Boolean = runCatching {
        System.loadLibrary(LIBRARY_NAME)
        true
    }.getOrElse { false }

    /**
     * 流式写出一卷 CBZ。
     *
     * @param out        输出流。**本函数不关闭它**（所有权归调用方，与 `CbzWriter` 一致）
     * @param comicInfoXml 已生成的 XML，将成为第 0 个条目
     * @param itemIds    页的取字节身份，顺序即最终页序
     * @param fileNames  归档内文件名，与 [itemIds] 一一对应
     * @param source     按 item id 开流；`null` 表示这一页取不到
     * @param timeMillis 条目时间戳，必须为正
     * @param utcOffsetSeconds 该时刻的本地时区偏移（秒）。**必须显式传**：ZIP 的 DOS
     *        时间字段没有时区，Rust 侧按它换算；传 0 会让产物与 Kotlin 版差 8 小时
     * @param progress   每写完一页回调 `(已完成, 总页数)`
     * @return 写出的图片条目数（不含 ComicInfo.xml）
     * @throws IllegalArgumentException 时间戳非正 / 条目名为空 / 条目名以 `/` 结尾
     * @throws IllegalStateException    某一页在写入阶段读不到
     * @throws java.io.IOException     页面流读取或关闭失败
     */
    external fun writeCbz(
        out: OutputStream,
        comicInfoXml: String,
        itemIds: Array<String>,
        fileNames: Array<String>,
        source: PageSource,
        timeMillis: Long,
        utcOffsetSeconds: Int,
        progress: PageProgress,
    ): Int

    /** 按 item id 开流。返回 `null` 表示取不到（正常业务分支，不是异常）。 */
    fun interface PageSource {
        fun openFor(itemId: String): InputStream?
    }

    /** 页级进度回调。 */
    fun interface PageProgress {
        fun onPageWritten(done: Int, total: Int)
    }

    /**
     * 把已有 CBZ 里的 `ComicInfo.xml` 换掉。
     *
     * @param input  原包输入流。**不关闭**（与 Kotlin `CbzMetaRewriter` 的契约一致）
     * @param out    临时包输出流。**不关闭**
     * @param spillStore 大条目的落盘方式；`null` = 「确认不会有需要落盘的条目」，
     *        遇到 DEFLATED 或超限条目会报错而不是爆内存
     * @param inlineLimit 单个条目内存内联上限（字节），不能为负
     * @param shouldStop **只在条目边界**询问
     * @return 写出的条目总数（含新的 ComicInfo.xml）
     * @throws NotAZipException 输入不是 ZIP。**抛出时 [out] 一个字节都没写。**
     * @throws IllegalArgumentException [inlineLimit] 为负
     * @throws java.util.zip.ZipException 不支持的压缩方式等 ZIP 结构错误
     */
    external fun rewriteCbz(
        input: InputStream,
        out: OutputStream,
        comicInfoXml: String,
        timeMillis: Long,
        utcOffsetSeconds: Int,
        inlineLimit: Long,
        spillStore: SpillStore?,
        onEntryWritten: EntryProgress,
        shouldStop: StopSignal,
    ): Int

    /** 条目级进度回调。`total == 0` 表示**未知**（顺序读要读到末尾才知道几条）。 */
    fun interface EntryProgress {
        fun onEntryWritten(done: Int, total: Int)
    }

    /** 取消信号。只在条目边界被调用。 */
    fun interface StopSignal {
        fun shouldStop(): Boolean
    }

}
