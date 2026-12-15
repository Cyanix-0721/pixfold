package com.cyanix.pixfold.domain.pack

import java.io.InputStream
import java.io.OutputStream

/**
 * 「把字节写成 CBZ」与「把 CBZ 的元数据换掉」这两件事的**可替换实现**。
 *
 * ## 为什么需要这一层
 *
 * 用户裁决（2026-12-15）：只迁 IO + zip 到 Rust，纯逻辑仍用 Kotlin/JVM（迭代快）。
 * 于是「怎么摆字节」要能被替换，而「摆成什么样」（条目顺序、ComicInfo 恒第一、
 * 全有或全无）留在 Kotlin —— 后者是领域规则，换语言也不该变。
 *
 * 这个接口就是那条分界线：它只收「XML 文本 + 页的身份与名字 + 字节来源 + 输出流」，
 * **不判断**缺页该不该写、页序对不对、时间戳合不合法 —— 那些在 [writeCbz] 与
 * [CbzWritePlan] 里已经判过了。
 *
 * ## 为什么默认实现是 Kotlin 而不是 Rust
 *
 * `domain/` 是纯 Kotlin JVM 模块，它那 7000 行单测跑在 JVM 上。若默认实现是 native，
 * 这些测试就要加载 `.so` —— 一个 ABI 没打进去，整个模块的测试会一起红，而且红的原因
 * 与「逻辑对不对」无关。
 *
 * 所以：**默认 Kotlin，生产注入 Rust**。注入点在 app 层，两边跑同一套契约测试。
 *
 * ## 线程与所有权
 *
 * 所有方法都是**阻塞 IO**，调用方负责放到 `Dispatchers.IO`。
 * **实现不关闭**传入的流（所有权归调用方）—— 与 [CbzWriter] / [CbzMetaRewriter] 的既有契约一致。
 */
interface CbzCodec {

    /**
     * 流式写出一卷。
     *
     * @return 写出的图片条目数（不含 ComicInfo.xml）
     * @throws IllegalArgumentException 时间戳非正
     * @throws IllegalStateException 某一页在写入阶段读不到
     */
    fun writeStreaming(
        comicInfoXml: String,
        pages: List<CbzPageEntry>,
        source: PageByteSource,
        out: OutputStream,
        timeMillis: Long,
        onPageWritten: (Int, Int) -> Unit,
    ): Int

    /**
     * 把 [input] 里的 CBZ 转写成 [out]，只把 `ComicInfo.xml` 换成 [comicInfoXml]。
     *
     * @param spillStore 大条目的落盘方式；`null` = 确认不会有需要落盘的条目
     * @param shouldStop **只在条目边界**询问
     * @return 写出的条目总数（含新的 ComicInfo.xml）
     * @throws NotAZipException 输入不是 ZIP。**抛出时 [out] 一个字节都没写。**
     */
    fun rewrite(
        input: InputStream,
        out: OutputStream,
        comicInfoXml: String,
        timeMillis: Long,
        spillStore: SpillStore?,
        onEntryWritten: (done: Int, total: Int) -> Unit,
        shouldStop: () -> Boolean,
    ): Int
}

/**
 * 大条目的落盘方式。
 *
 * 替掉 `CbzMetaRewriter` 原来那个 `java.io.File spillDir` —— 那是 `domain/` 里**唯一**一处
 * 文件系统依赖。领域层只说「给我一个能写、能回读、能删的槽位」，具体是 `cacheDir` 下的
 * 临时文件还是别的东西，由平台层决定。
 */
fun interface SpillStore {
    /** 返回 `null` 表示这次不提供落盘能力。 */
    fun create(): SpillSlot?
}

/** 一个可写、可回读、可删除的临时槽位。生命周期固定为「写 → [finishWrite] → 读 → [discard]」。 */
interface SpillSlot {
    fun write(bytes: ByteArray)
    fun finishWrite()
    /** 返回 `0` 表示读完。 */
    fun read(buffer: ByteArray): Int
    /** 删除底层资源。**必须幂等且不抛异常** —— 它在失败路径上被调用。 */
    fun discard()
}

/**
 * 当前生效的编解码实现。
 *
 * ## 为什么是全局可替换的 var 而不是构造注入
 *
 * 调用链是 `PackRunner` → `writeCbz` → codec，中间隔着好几个纯函数；把 codec 一路
 * 传下去会改动 6 个以上函数的签名，而它们**没有一个**关心实现是谁。
 *
 * 这里用一个显式的、带注释的全局点，代价是「谁改了它」不好追 —— 所以：
 *
 * - 只允许在进程启动时设一次（`install` 在 app 的 `Application.onCreate` 里调）；
 * - [resetToDefault] 给测试用，`@AfterTest` 里恢复，避免测试间互相污染。
 */
object CbzCodecRegistry {

    @Volatile
    private var current: CbzCodec? = null

    /** 当前实现。未注入时是 [KotlinCbzCodec]。 */
    val codec: CbzCodec
        get() = current ?: KotlinCbzCodec

    /** 替换实现。生产环境在 app 启动时调一次。 */
    fun install(codec: CbzCodec) {
        current = codec
    }

    /** 恢复默认（Kotlin）实现。测试用。 */
    fun resetToDefault() {
        current = null
    }
}

/**
 * 默认实现：直接用 Kotlin 的 [CbzWriter] / [CbzMetaRewriter]。
 *
 * 行为与迁移前**完全一致** —— 它只是把两个 object 包成接口形状，不含任何新逻辑。
 * 这一点很重要：如果这里顺手「优化」了什么，Rust 版与它就不可比了。
 */
object KotlinCbzCodec : CbzCodec {

    override fun writeStreaming(
        comicInfoXml: String,
        pages: List<CbzPageEntry>,
        source: PageByteSource,
        out: OutputStream,
        timeMillis: Long,
        onPageWritten: (Int, Int) -> Unit,
    ): Int {
        CbzWriter.writeStreaming(
            comicInfoXml = comicInfoXml,
            pages = pages,
            source = source,
            out = out,
            timeMillis = timeMillis,
            onPageWritten = onPageWritten,
        )
        return pages.size
    }

    override fun rewrite(
        input: InputStream,
        out: OutputStream,
        comicInfoXml: String,
        timeMillis: Long,
        spillStore: SpillStore?,
        onEntryWritten: (done: Int, total: Int) -> Unit,
        shouldStop: () -> Boolean,
    ): Int = CbzMetaRewriter.rewrite(
        input = input,
        out = out,
        comicInfoXml = comicInfoXml,
        timeMillis = timeMillis,
        spillStore = spillStore,
        onEntryWritten = onEntryWritten,
        shouldStop = shouldStop,
    )
}