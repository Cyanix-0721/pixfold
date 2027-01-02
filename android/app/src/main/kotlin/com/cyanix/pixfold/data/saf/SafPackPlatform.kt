package com.cyanix.pixfold.data.saf

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.os.StatFs
import android.provider.DocumentsContract
import android.util.Log
import androidx.core.net.toUri
import com.cyanix.pixfold.domain.comic.ComicInfoData
import com.cyanix.pixfold.domain.comic.ExistingComicInfoProbe
import com.cyanix.pixfold.domain.comic.OutputDirectoryFilesProbe
import com.cyanix.pixfold.domain.comic.OutputExistsProbe
import com.cyanix.pixfold.domain.comic.normalizeCbzFileName
import com.cyanix.pixfold.domain.comic.PackedPageCountProbe
import com.cyanix.pixfold.domain.comic.PageBytes
import com.cyanix.pixfold.domain.comic.applyExistingComicInfo
import com.cyanix.pixfold.domain.comic.applyPackedPageCounts
import com.cyanix.pixfold.domain.comic.comicInfoOfEntry
import com.cyanix.pixfold.domain.comic.markOutputExists
import com.cyanix.pixfold.domain.model.ComicVolume
import com.cyanix.pixfold.domain.pack.CbzOutputSink
import com.cyanix.pixfold.domain.plan.VolumePackPlan
import com.cyanix.pixfold.domain.source.ArchiveEntryUri
import java.io.BufferedInputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.nio.channels.FileChannel
import java.util.zip.ZipInputStream

/**
 * 打包输出的 SAF 实现 —— **这是让「打包」真正写盘的那一层**。
 *
 * 在此之前 `CbzOutputSink` 只有领域层的 `fun interface` 声明、没有任何实现,
 * 所以打包点下去走的是 `executePackagePlans` 的确定性模拟:报告里一条条"成功",
 * 磁盘上一个字节都没有。
 *
 * ## 三个必须守住的契约(来自 `CbzOutputSink` 的 KDoc)
 *
 * 1. `openFor` 返回 `null` 表示**正常业务分支**打不开(目录被删、无权限)。
 *    调用方据此记 `Failed` 并**不会**调用 [discardFor] —— 所以本类在拿不到父目录 URI
 *    等"还没开始写"的情况下返回 null,而不是自己抛异常。
 * 2. [discardFor] 只会在「流已打开、但写入失败」时被调用,它在失败路径上:
 *    **必须幂等、必须不抛**。再炸一次会盖掉原始错误,用户看到的就是一句无关的异常。
 * 3. 已存在的同名文件:领域层用 `outputExists` 判断覆盖语义,本类**只管写入**;
 *    但 `createDocument` 在目标已存在时会自动改名(变成 `xxx (1).cbz`),这与
 *    `OutputConflictPolicy.Overwrite` 的语义冲突 ⇒ 覆盖场景走「先查到已有 document 再
 *    `openInputStream` 同款 URI 打开输出」,见 [openFor]。
 *
 * ## 为什么输出目录要单独解析
 *
 * `VolumePackPlan.outputPath` 是给人看/给测试比的字符串路径(`E:\漫画库\...`),
 * **不是** SAF URI。真实写入必须用 `DocumentsContract` 的 document URI,而
 * `createDocument` 的 parent **必须是 document URI** —— 传 tree URI 在国产 ROM 上会
 * 抛 `IllegalArgumentException: Invalid URI`(归档分支 spike 踩过,见 §12.5)。
 */
class SafCbzOutputSink(
    context: Context,
    private val treeUri: Uri,
    /** 卷 id → 输出目录相对路径(如 `系列A`),用于在该目录下创建文件。 */
    private val dirOfVolume: (VolumePackPlan) -> String,
) : CbzOutputSink {

    private val appContext = context.applicationContext
    private val resolver: ContentResolver = appContext.contentResolver

    override fun openFor(plan: VolumePackPlan): OutputStream? {
        // 每次新卷开始前先清空上一卷留下的目标引用：否则若本卷在 createDocument 阶段抛异常，
        // catch 里的 cleanupLastOpened() 会误删上一卷已经成功写出的 CBZ！
        pendingStageFile?.let { val _ = runCatching { it.delete() } }
        pendingStageFile = null
        pendingOverwriteTarget = null
        lastOpenedUri = null
        lastOpenedPlanOutput = null

        val dirRel = dirOfVolume(plan)
        val parentUri = parentDocumentUri(dirRel) ?: run {
            Log.w(TAG, "找不到输出目录: $dirRel")
            return null
        }
        val displayName = plan.outputDisplay

        // 覆盖语义:仅当计划明确授权覆盖时才原地重写,否则拒绝静默截断既有文件。
        val existing = findChild(parentUri, displayName)
        if (existing != null) {
            if (!plan.overwritesExisting) {
                Log.w(TAG, "目标文件已存在且计划未授权覆盖，拒绝静默覆盖: $displayName")
                return null
            }
            if (planReadsArchive(plan)) {
                return try {
                    val stageDir = File(appContext.cacheDir, REPACK_STAGE_DIR).apply { mkdirs() }
                    val stageFile = File.createTempFile(REPACK_STAGE_PREFIX, ".cbz", stageDir)
                    pendingStageFile = stageFile
                    pendingOverwriteTarget = existing
                    lastOpenedPlanOutput = plan.outputPath
                    FileOutputStream(stageFile)
                } catch (e: Exception) {
                    Log.w(TAG, "创建归档重打包暂存文件失败: $displayName", e)
                    cleanupPendingStage()
                    null
                }
            }
            return try {
                resolver.openOutputStream(existing, "wt")
                    ?.also {
                        lastOpenedUri = existing
                        lastOpenedPlanOutput = plan.outputPath
                    }
                    ?: run {
                        Log.w(TAG, "覆盖写入返回 null: $displayName")
                        null
                    }
            } catch (e: Exception) {
                Log.w(TAG, "覆盖写入失败: $displayName", e)
                null
            }
        }

        return try {
            val created = DocumentsContract.createDocument(
                resolver,
                parentUri,
                MIME_CBZ,
                displayName,
            )
            if (created == null) {
                Log.w(TAG, "createDocument 返回 null: $displayName")
                return null
            }
            lastOpenedUri = created
            lastOpenedPlanOutput = plan.outputPath
            resolver.openOutputStream(created, "w")
                ?: run {
                    // createDocument 已建出 0 字节文件但 openOutputStream 返回 null：
                    // 调用方在 openFor 返回 null 时不会调 discardFor，必须就地删掉空文档防孤儿文件。
                    Log.w(TAG, "新建文件后 openOutputStream 返回 null，清理空文档: $displayName")
                    cleanupLastOpened()
                    null
                }
        } catch (e: Exception) {
            // 打不开 = 正常业务分支,清理可能被创建出来的空文档,然后把 null 交给调用方
            Log.w(TAG, "创建输出文件失败: $displayName", e)
            cleanupLastOpened()
            null
        }
    }

    override fun commitFor(plan: VolumePackPlan): Boolean {
        val stageFile = pendingStageFile ?: return true
        val targetUri = pendingOverwriteTarget ?: return false
        if (lastOpenedPlanOutput != plan.outputPath) return false
        return try {
            val out = resolver.openOutputStream(targetUri, "wt")
            if (out == null) {
                Log.w(TAG, "提交暂存覆盖失败（openOutputStream 返回 null）: ${plan.outputDisplay}")
                false
            } else {
                out.use { dst ->
                    FileInputStream(stageFile).use { src ->
                        val buffer = ByteArray(REPACK_COMMIT_BUFFER_BYTES)
                        while (true) {
                            val read = src.read(buffer)
                            if (read <= 0) break
                            dst.write(buffer, 0, read)
                        }
                    }
                }
                true
            }
        } catch (e: Exception) {
            Log.w(TAG, "提交暂存覆盖失败: ${plan.outputDisplay}", e)
            false
        } finally {
            cleanupPendingStage()
        }
    }

    override fun discardFor(plan: VolumePackPlan) {
        // 契约:幂等、不抛。调用方已经在处理写入失败的原始异常,
        // 这里再抛会把根因盖掉。仅当最近打开的目标确实属于本计划时才删除，绝不误删别的卷。
        if (lastOpenedPlanOutput != plan.outputPath) return
        if (pendingStageFile != null) {
            // 原地重打包失败只删临时暂存文件，绝不删原归档文件。
            cleanupPendingStage()
            return
        }
        cleanupLastOpened()
    }

    // ---- 内部 ----

    /** 最近一次 `openFor` 打开的目标(用于失败清理)。 */
    private var lastOpenedUri: Uri? = null

    /** 原地覆盖读源归档时使用的临时暂存文件（写完后再流式回写 [pendingOverwriteTarget]）。 */
    private var pendingStageFile: File? = null

    /** 与 [pendingStageFile] 对应的原归档目标 URI。 */
    private var pendingOverwriteTarget: Uri? = null

    /** 与 [lastOpenedUri] / [pendingStageFile] 对应的计划输出路径，防止误删先前已成功的卷。 */
    private var lastOpenedPlanOutput: String? = null

    private fun planReadsArchive(plan: VolumePackPlan): Boolean =
        plan.volume.pageOrder.order.any { ArchiveEntryUri.isArchiveEntryUri(it.uri) }

    private fun cleanupPendingStage() {
        val stage = pendingStageFile
        pendingStageFile = null
        pendingOverwriteTarget = null
        lastOpenedPlanOutput = null
        if (stage != null) {
            val _ = runCatching { stage.delete() }
        }
    }

    private fun cleanupLastOpened() {
        val uri = lastOpenedUri ?: return
        lastOpenedUri = null
        lastOpenedPlanOutput = null
        try {
            DocumentsContract.deleteDocument(resolver, uri)
        } catch (e: Exception) {
            // 删不掉(可能介质已移除 / 已被用户删)不算错误 —— discardFor 只需要尽力。
            Log.w(TAG, "清理半成品失败: $uri", e)
        }
    }

    /**
     * 把「相对工作区根的目录路径」解析成 document URI。
     *
     * 注意 `createDocument` 只接受**文档** URI,不接受 tree URI。
     */
    private fun parentDocumentUri(dirRel: String): Uri? =
        safParentDocumentUri(resolver, treeUri, dirRel)

    /** 在 parent 下找同名子项;优先按 display name 精确匹配。 */
    private fun findChild(parentUri: Uri, displayName: String): Uri? =
        safFindChild(resolver, treeUri, parentUri, displayName)

    private companion object {
        const val TAG = "SafCbzOutputSink"

        const val REPACK_STAGE_DIR = "repack_stage"
        const val REPACK_STAGE_PREFIX = "pixfold_repack_"
        const val REPACK_COMMIT_BUFFER_BYTES = 256 * 1024

        /** CBZ 的 MIME。部分 provider 不认 zip 专用类型,退回通用二进制更稳。 */
        const val MIME_CBZ = "application/vnd.comicbook+zip"
    }
}

/**
 * 「该卷的输出文件是否已存在」的 SAF 实现。
 *
 * `VolumePackPlan.overwritesExisting` 的正确性完全依赖这个判断:
 * 漏判 ⇒ 界面不警告覆盖,撤销时按「新建」删掉用户原有文件(缺陷 R3)。
 */
class SafOutputExistsProbe(
    context: Context,
    private val treeUri: Uri,
    private val dirOfVolume: (ComicVolume) -> String,
) : OutputExistsProbe {

    private val resolver: ContentResolver = context.applicationContext.contentResolver

    override fun exists(volume: ComicVolume): Boolean {
        val parentUri = safParentDocumentUri(resolver, treeUri, dirOfVolume(volume)) ?: return false
        return safFindChild(resolver, treeUri, parentUri, normalizeCbzFileName(volume.cbzFileName)) != null
    }
}

/**
 * 按 documentUri 读页字节 —— `PageBytes` 的 SAF 实现。
 *
 * 打包内核要求「先探测所有页能否取到」,取不到就整卷不下手(不留 0 字节 CBZ)。
 * 探测走的就是这个函数,所以它必须**快且不抛**(抛异常路径拿不到字节,和返回
 * null 的效果一样,但会把异常类型暴露给使用者)。
 *
 * ## 为什么 `bytesOf` 不再是打包路径
 *
 * 本类同时提供 [openStream]，打包内核会优先用它（见 `streamingPageByteSource`）。
 * `bytesOf` 只在**没有流能力**的调用方（如小图预览、测试夹具）用得上。
 *
 * 真机实证：4 卷 × 4 张 100MB 页在 256MB 堆上，`bytesOf` 里那行
 * `resolver.openInputStream(uri)?.use { it.readBytes() }` 直接抛
 * `OutOfMemoryError: Failed to allocate a 104857616 byte allocation`，进程被杀，
 * 且输出目录留下 0 字节 CBZ。`readBytes()` 的语义就是「整块读进一个 ByteArray」，
 * 页有多大就申请多大，这在手机堆上没有任何余量。
 */
class SafPageBytes(context: Context) : PageBytes {

    private val resolver: ContentResolver = context.applicationContext.contentResolver
    private val archiveReader by lazy { SafArchiveReader(context.applicationContext) }

    override fun bytesOf(documentUri: String): ByteArray? = try {
        if (ArchiveEntryUri.isArchiveEntryUri(documentUri)) {
            val ref = ArchiveEntryUri.parse(documentUri) ?: return null
            archiveReader.readEntryBytes(ref.archiveUri.toUri(), ref.entryPath)
        } else {
            val parsed = documentUri.toUri()
            if (parsed.scheme == ContentResolver.SCHEME_FILE) {
                parsed.path?.let { File(it).readBytes() }
            } else {
                resolver.openInputStream(parsed)?.use { it.readBytes() }
            }
        }
    } catch (e: Exception) {
        Log.w(TAG, "读取页字节失败: $documentUri", e)
        null
    } catch (e: OutOfMemoryError) {
        // OOM 是 Error 不是 Exception，不会被上面的 catch 接住 —— 而它恰恰是这个
        // 方法最可能撞上的错误（大图）。转成 null 让调用方走「读不到」分支，
        // 而不是把整个进程拖死。
        Log.w(TAG, "读取页字节时内存不足: $documentUri", e)
        null
    }

    /**
     * 打开页的输入流，**不预读**。
     *
     * 返回的流由调用方负责关闭（打包内核用 `use` 包住）。这里刻意不做任何缓冲：
     * 调用方会按 64 KiB 分块读两遍（算 CRC / 写出），峰值内存与页大小无关。
     */
    fun openStream(documentUri: String): InputStream? = try {
        if (ArchiveEntryUri.isArchiveEntryUri(documentUri)) {
            val ref = ArchiveEntryUri.parse(documentUri) ?: return null
            val bytes = archiveReader.readEntryBytes(ref.archiveUri.toUri(), ref.entryPath) ?: return null
            ByteArrayInputStream(bytes)
        } else {
            val parsed = documentUri.toUri()
            if (parsed.scheme == ContentResolver.SCHEME_FILE) {
                parsed.path?.let { FileInputStream(File(it)) }
            } else {
                resolver.openInputStream(parsed)
            }
        }
    } catch (e: Exception) {
        Log.w(TAG, "打开页流失败: $documentUri", e)
        null
    } catch (e: OutOfMemoryError) {
        // 归档内嵌大图解压分配字节数组时可能触发 OOM，与 bytesOf 保持同等降级守卫。
        Log.w(TAG, "打开页流时内存不足: $documentUri", e)
        null
    }

    private companion object {
        const val TAG = "SafPageBytes"
    }
}

/**
 * 可用空间查询 —— 存储空间预检的平台输入。
 *
 * 为什么用 `StatFs` 而不是 SAF 的 `DocumentsContract` 能力:Android 的
 * `DocumentsProvider` **没有**暴露「剩余空间」的标准列(第三方 provider 更不可能有),
 * 而 SAF 树最终落在某个真实卷上。取方法:
 *
 * 1. 主存储(`/storage/emulated/0` 等)⇒ 直接 `StatFs(Environment.getDataDirectory())`,
 *    这是最可靠的口径;
 * 2. 外置 SD / U 盘 ⇒ 从 tree URI 的 authority 与 documentId 反推路径往往不可行,
 *    此时返回 `null`,让调用方**不做空间判定**而不是误判成"空间充足"。
 *
 * **返回 null 的语义是「不知道」,不是「0」**:`PackPreflight` 拿到
 * `availableBytes` 必须是真实数字,所以在 null 时要由调用方决定降级方式
 * (本项目的选择 = 跳过空间阻断,仅给「估算下界」警告,见打包页的实现)。
 */
class FilesystemSpaceSource(context: Context) {

    private val appContext = context.applicationContext

    /** 该 tree URI 所在卷的可用字节数;无法判定返回 null。 */
    fun availableBytesOf(treeUri: Uri): Long? {
        // 目前只对「主存储」给出确定答案:externalstorage provider 的 tree 根
        // 前缀 primary: 就是主存储。其他 authority(第三方网盘/SAF 桥)无从得知。
        val authority = treeUri.authority ?: return null
        if (authority != EXTERNAL_STORAGE_AUTHORITY) return null
        val docId = try {
            DocumentsContract.getTreeDocumentId(treeUri)
        } catch (e: Exception) {
            return null
        }
        // 只认 primary:;SD 卡是 1234-5678: 这类卷 id,路径不可靠,返回 null
        if (!docId.startsWith(PRIMARY_PREFIX)) return null
        return availableInternalBytes()
    }

    /** 内部存储(含主存储)可用字节。 */
    fun availableInternalBytes(): Long? = try {
        val stat = StatFs(appContext.filesDir.absolutePath)
        stat.availableBytes
    } catch (e: Exception) {
        Log.w(TAG, "StatFs 失败", e)
        null
    }

    private companion object {
        const val TAG = "FilesystemSpaceSource"
        const val EXTERNAL_STORAGE_AUTHORITY = "com.android.externalstorage.documents"
        const val PRIMARY_PREFIX = "primary:"
    }
}

/**
 * 读「该卷已有 CBZ 里的 `ComicInfo.xml`」—— [ExistingComicInfoProbe] 的 SAF 实现。
 *
 * 存在的意义:用户可能已经打包过一次、手工改过元数据,再次打包时界面应当以**文件里的
 * 值**为当前值(用户 2026-10-20 裁决),而不是每次都从目录名重推。
 *
 * ## 契约
 *
 * - 没有同名 CBZ ⇒ `null`(调用方保持建议值);
 * - CBZ 在但里面没有 `ComicInfo.xml` ⇒ `ComicInfoData()` 空对象(调用方清空当前值);
 * - 包坏了 / 读不出来 / 条目在但解析失败 ⇒ `null`(调用方**什么都不改**，保持建议值)。
 *
 * 最后一条是 2026-10-27 真机缺陷的修复点：原先「解析失败」被兜底成空对象，于是每个
 * 有元数据的包都被当成空包，用户点一次更新就把文件里的 XML 写成全空标签。
 *
 * ## 为什么只读 `ComicInfo.xml` 一个条目
 *
 * 一个 2 GB 的 CBZ 有几百个条目,完整遍历会把主线程拖死。`ZipInputStream` 是顺序读的,
 * 但我们**自己写出的**包把 ComicInfo 放在物理首位,所以正常情况下第一个条目就是它;
 * 万一不是(第三方工具重排过),最多扫到第一个图片条目为止 —— 见 [MAX_ENTRIES_SCANNED]。
 */
class SafExistingComicInfoProbe(
    context: Context,
    private val treeUri: Uri,
    private val dirOfVolume: (ComicVolume) -> String,
) : ExistingComicInfoProbe {

    private val resolver: ContentResolver = context.applicationContext.contentResolver

    override fun read(volume: ComicVolume): ComicInfoData? {
        val parentUri = safParentDocumentUri(resolver, treeUri, dirOfVolume(volume)) ?: return null
        val cbzUri = safFindChild(resolver, treeUri, parentUri, volume.existingCbzFileName) ?: return null
        return readComicInfoFromSafUri(resolver, cbzUri)
    }
}

/** SAF 目录下单个子项的轻量快照（供 [SafVolumeProbeSession] 按父目录缓存列举结果）。 */
internal data class SafChildEntry(
    val documentId: String,
    val displayName: String,
    val isDirectory: Boolean,
)

/**
 * 批量卷探测会话：按父目录缓存一次 SAF 子项列举，单趟合并「输出是否存在」与「已有 CBZ URI 查找」。
 *
 * ## 为什么按会话缓存目录列举（P0 #1）
 *
 * 同一系列目录下有 N 卷时，分别调用 [SafOutputExistsProbe] 与 [SafExistingComicInfoProbe]
 * 会触发 **2N** 次完整目录下钻 + **2N** 次 `resolver.query(childrenUri)`。
 * 本类在单次探测会话内缓存 `parentDocId -> (dirs, files)` 与 `dirRel -> parentDocId`：
 * - 同目录 N 卷合计只执行 **1** 次 SAF 子项查询（根下 N 卷 = 1 次，系列下 N 卷 = 根 1 次 + 系列 1 次）；
 * - 存在性判定与 ComicInfo 读取共享同一份 `displayName -> docUri` 映射，不存在的卷不打开流；
 * - 缺失或不可读目录也会被缓存（使用 `containsKey` 而非 `getOrPut`），避免重复下钻失败路径。
 *
 * **生命周期**：仅限单次扫描/进入库页的一趟探测，切勿跨刷新长期复用，否则用户外部增删 CBZ 后看不到变化。
 */
class SafVolumeProbeSession internal constructor(
    private val rootDocId: () -> String?,
    private val listChildren: (parentDocId: String) -> List<SafChildEntry>?,
    private val buildDocumentUri: (docId: String) -> Uri,
    private val readComicInfoFromUri: (Uri) -> ComicInfoData?,
    private val dirOfVolume: (ComicVolume) -> String,
    /** 读「已打包 CBZ 的图片张数」（2026-12-16）；默认 null = 不探。 */
    private val readPageCountFromUri: (Uri) -> Int? = { null },
) : OutputExistsProbe, OutputDirectoryFilesProbe, ExistingComicInfoProbe, PackedPageCountProbe {

    constructor(
        context: Context,
        treeUri: Uri,
        dirOfVolume: (ComicVolume) -> String,
    ) : this(
        rootDocId = {
            runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
        },
        listChildren = { parentDocId ->
            safListChildren(context.applicationContext.contentResolver, treeUri, parentDocId)
        },
        buildDocumentUri = { docId ->
            DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
        },
        readComicInfoFromUri = { cbzUri ->
            readComicInfoFromSafUri(context.applicationContext.contentResolver, cbzUri)
        },
        dirOfVolume = dirOfVolume,
        readPageCountFromUri = { cbzUri ->
            readPackedPageCountFromSafUri(context.applicationContext.contentResolver, cbzUri)
        },
    )

    private data class DirSnapshot(
        val dirs: Map<String, String>,
        val files: Map<String, Uri>,
    )

    private val childrenCache = HashMap<String, DirSnapshot?>()
    private val dirIdCache = HashMap<String, String?>()

    /** 在缓存的目录快照中按指定文件名查找 URI（不存在或同名是目录则返回 null）。 */
    private fun findFileByName(volume: ComicVolume, fileName: String): Uri? {
        val dirDocId = resolveDirDocId(dirOfVolume(volume)) ?: return null
        val files = childrenOf(dirDocId)?.files ?: return null
        return files[fileName]
            ?: files.entries.firstOrNull { it.key.equals(fileName, ignoreCase = true) }?.value
    }

    /** 在缓存的目录快照中查找该卷的已有源 CBZ URI（#r8-7：忽略用户改过的输出名）。 */
    internal fun findExistingCbzUri(volume: ComicVolume): Uri? =
        findFileByName(volume, volume.existingCbzFileName)

    override fun existingFileNames(volume: ComicVolume): Set<String>? {
        val dirDocId = resolveDirDocId(dirOfVolume(volume)) ?: return emptySet()
        return childrenOf(dirDocId)?.files?.keys?.toSet()
    }

    /** 打包输出冲突探测：按规范化后的输出名判定（#r10-2）。 */
    override fun exists(volume: ComicVolume): Boolean =
        findFileByName(volume, normalizeCbzFileName(volume.cbzFileName)) != null

    override fun read(volume: ComicVolume): ComicInfoData? {
        val cbzUri = findExistingCbzUri(volume) ?: return null
        return readComicInfoFromUri(cbzUri)
    }

    /** 已打包 CBZ 的图片张数（读中央目录，不解压）；读不到返回 null。 */
    override fun pageCountOf(volume: ComicVolume): Int? {
        val cbzUri = findExistingCbzUri(volume) ?: return null
        return readPageCountFromUri(cbzUri)
    }

    /** 单趟批量探测：先标 `outputExists`，再复命中目录缓存读取已有 CBZ 里的 `ComicInfo.xml`，最后补已打包卷的页数。 */
    fun probe(volumes: List<ComicVolume>): List<ComicVolume> =
        applyPackedPageCounts(
            applyExistingComicInfo(
                volumes = markOutputExists(volumes, this),
                probe = this,
            ),
            this,
        )

    private fun childrenOf(parentDocId: String): DirSnapshot? {
        if (childrenCache.containsKey(parentDocId)) return childrenCache[parentDocId]
        val snapshot = listChildren(parentDocId)?.let { raw ->
            val dirs = HashMap<String, String>()
            val files = HashMap<String, Uri>()
            for (entry in raw) {
                if (entry.isDirectory) {
                    dirs.putIfAbsent(entry.displayName, entry.documentId)
                } else {
                    files.putIfAbsent(entry.displayName, buildDocumentUri(entry.documentId))
                }
            }
            DirSnapshot(dirs = dirs, files = files)
        }
        childrenCache[parentDocId] = snapshot
        return snapshot
    }

    private fun resolveDirDocId(dirRel: String): String? {
        if (dirIdCache.containsKey(dirRel)) return dirIdCache[dirRel]
        val resolved = resolveDirDocIdUncached(dirRel)
        dirIdCache[dirRel] = resolved
        return resolved
    }

    private fun resolveDirDocIdUncached(dirRel: String): String? {
        val root = rootDocId() ?: return null
        if (dirRel.isEmpty()) return root
        var currentDocId = root
        for (segment in dirRel.split('/')) {
            if (segment.isEmpty()) continue
            val snapshot = childrenOf(currentDocId) ?: return null
            currentDocId = snapshot.dirs[segment] ?: return null
        }
        return currentDocId
    }
}

/** 从已有 CBZ 的 document URI 读取并解析 `ComicInfo.xml`（供单卷与批量探测共用）。 */
internal fun readComicInfoFromSafUri(resolver: ContentResolver, cbzUri: Uri): ComicInfoData? = try {
    resolver.openInputStream(cbzUri)?.use { raw ->
        readComicInfoFromInputStream(raw)
    }
} catch (e: Exception) {
    Log.w(COMIC_INFO_TAG, "读取已有 CBZ 失败,按没有处理: $cbzUri", e)
    null
} catch (e: OutOfMemoryError) {
    Log.w(COMIC_INFO_TAG, "读取已有 CBZ 元数据时内存不足: $cbzUri", e)
    null
}

/** 从本地暂存 CBZ 文件读取并解析 `ComicInfo.xml`（供 S8 分享临时副本复用）。 */
internal fun readComicInfoFromFile(file: File): ComicInfoData? = try {
    if (!file.isFile) {
        null
    } else {
        FileInputStream(file).use { raw ->
            readComicInfoFromInputStream(raw)
        }
    }
} catch (e: Exception) {
    Log.w(COMIC_INFO_TAG, "读取本地 CBZ 失败,按没有处理: ${file.absolutePath}", e)
    null
} catch (e: OutOfMemoryError) {
    Log.w(COMIC_INFO_TAG, "读取本地 CBZ 元数据时内存不足: ${file.absolutePath}", e)
    null
}

/** 从 CBZ 输入流读取并有界解析 `ComicInfo.xml`（三态语义见 [comicInfoOfEntry]；非 ZIP 头返回 `null`）。 */
internal fun readComicInfoFromInputStream(raw: InputStream): ComicInfoData? {
    val buffered = BufferedInputStream(raw)
    return buffered.use { input ->
        if (!hasZipSignature(input)) return@use null
        ZipInputStream(input).use { zip ->
            var scanned = 0
            var xml: String? = null
            var oversized = false
            while (scanned < MAX_COMIC_INFO_ENTRIES_SCANNED) {
                val entry = zip.nextEntry ?: break
                scanned++
                val normalized = entry.name.replace('\\', '/')
                if (entry.isDirectory || normalized.endsWith('/')) continue
                if (isMacOsArchiveMetadataPath(normalized)) continue
                val name = normalized.substringAfterLast('/')
                if (name.equals(COMIC_INFO_ENTRY_NAME, ignoreCase = true)) {
                    val bytes = readBoundedZipEntryBytes(zip, MAX_COMIC_INFO_BYTES)
                    if (bytes == null) {
                        oversized = true
                    } else {
                        xml = bytes.toString(Charsets.UTF_8)
                    }
                    break
                }
            }
            // 超上限的畸形 ComicInfo.xml 视作不可读（返回 null 保留建议值），不 OOM 也不误清空元数据。
            if (oversized) null else comicInfoOfEntry(xml)
        }
    }
}

private fun hasZipSignature(input: BufferedInputStream): Boolean {
    input.mark(4)
    val sig = ByteArray(4)
    var offset = 0
    while (offset < sig.size) {
        val n = input.read(sig, offset, sig.size - offset)
        if (n < 0) break
        offset += n
    }
    input.reset()
    if (offset < 4) return false
    if (sig[0] != 0x50.toByte() || sig[1] != 0x4B.toByte()) return false
    val b2 = sig[2].toInt() and 0xFF
    val b3 = sig[3].toInt() and 0xFF
    return (b2 == 0x03 && b3 == 0x04) ||
        (b2 == 0x05 && b3 == 0x06) ||
        (b2 == 0x07 && b3 == 0x08)
}

private fun isMacOsArchiveMetadataPath(normalizedPath: String): Boolean =
    normalizedPath.equals("__MACOSX", ignoreCase = true) ||
        normalizedPath.startsWith("__MACOSX/", ignoreCase = true) ||
        normalizedPath.contains("/__MACOSX/", ignoreCase = true)

private fun readBoundedZipEntryBytes(input: InputStream, maxBytes: Int): ByteArray? {
    val out = ByteArrayOutputStream()
    val buf = ByteArray(8 * 1024)
    var total = 0L
    while (true) {
        val n = input.read(buf)
        if (n < 0) return out.toByteArray()
        if (n == 0) continue
        total += n.toLong()
        if (total > maxBytes.toLong()) return null
        out.write(buf, 0, n)
    }
}

/**
 * 读「已打包 CBZ 的图片张数」—— [PackedPageCountProbe] 的 SAF 实现（2026-12-16）。
 *
 * 只读 zip 的**中央目录**：seek 到文件尾找 EOCD → 按 cdOffset 读中央目录。
 * 不解压整包 —— 4.7 GiB 的包也是毫秒级。
 *
 * 计数口径：中央目录里「不是目录（名字不以 / 结尾）且不是 ComicInfo.xml」的条目数。
 * 读不到 / 不是 zip ⇒ null（调用方保持「未探到」）。
 */
internal fun readPackedPageCountFromSafUri(resolver: ContentResolver, cbzUri: Uri): Int? = try {
    resolver.openFileDescriptor(cbzUri, "r")?.use { pfd ->
        FileInputStream(pfd.fileDescriptor).channel.use { ch ->
            val size = if (pfd.statSize > 0L) pfd.statSize else runCatching { ch.size() }.getOrDefault(-1L)
            if (size <= 0L) null else countCbzImageEntries(ch, size)
        }
    }
} catch (e: Exception) {
    Log.w(COMIC_INFO_TAG, "读 CBZ 中央目录失败，按未知处理: $cbzUri", e)
    null
}

/** 中央目录里数「图片条目」数（= 张数）。委派给边界校验完备的 [readZipCentralDirectory]。 */
internal fun countCbzImageEntries(ch: FileChannel, fileSize: Long): Int? {
    val index = readZipCentralDirectory(ch, fileSize) ?: return null
    return index.entries.count { entry ->
        !entry.isDirectory &&
            !entry.name.substringAfterLast('/').equals(COMIC_INFO_ENTRY_NAME, ignoreCase = true)
    }
}
private const val COMIC_INFO_TAG = "SafExistingComicInfo"
private const val COMIC_INFO_ENTRY_NAME = "ComicInfo.xml"

/** 最多扫这么多个条目找 ComicInfo —— 防第三方包把它埋在最末。 */
private const val MAX_COMIC_INFO_ENTRIES_SCANNED = 16

/** `ComicInfo.xml` 读取上限（2 MiB，正常 XML 仅数 KB，防压缩炸弹 OOM）。 */
private const val MAX_COMIC_INFO_BYTES = 2 * 1024 * 1024

/** 一次性列举 [parentDocId] 下的所有直接子项；失败返回 null 不抛。 */
internal fun safListChildren(
    resolver: ContentResolver,
    treeUri: Uri,
    parentDocId: String,
): List<SafChildEntry>? {
    val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
    val projection = arrayOf(
        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        DocumentsContract.Document.COLUMN_MIME_TYPE,
    )
    return try {
        resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
            val entries = ArrayList<SafChildEntry>()
            while (cursor.moveToNext()) {
                val docId = cursor.getString(0) ?: continue
                val name = cursor.getString(1) ?: continue
                val mime = cursor.getString(2) ?: ""
                entries += SafChildEntry(
                    documentId = docId,
                    displayName = name,
                    isDirectory = mime == DocumentsContract.Document.MIME_TYPE_DIR,
                )
            }
            entries
        }
    } catch (e: Exception) {
        Log.w(SAF_TAG, "列举子项失败", e)
        null
    }
}

// ---------------------------------------------------------------------------
// SAF 树查询的公共实现
// ---------------------------------------------------------------------------

/**
 * 把「相对工作区根的目录路径」解析成 **document URI**。
 *
 * ## 为什么抽成文件级函数
 *
 * 同一个逻辑原本在 `SafCbzOutputSink` 与 `SafOutputExistsProbe` 各有一份（逐字重复），
 * 工作流 C 的 `SafMetaUpdater` 还需要第三份。三份重复的 SAF 下钻代码里只要有一份写错
 * （比如漏了 `wantDirectory = true`），表现都是「某个系列的包找不到」——
 * 这类缺陷在真机上极难定位，因为它只在**有子目录**的工作区里出现。
 *
 * 抽出来后每个调用点只剩一行，并且同一条下钻规则只有一处实现。
 *
 * @param dirRel 相对工作区根的目录路径，空串 = 根目录本身
 * @return 该目录的 document URI；路径不存在 / 非目录 / 查询抛异常 ⇒ null
 */
internal fun safParentDocumentUri(resolver: ContentResolver, treeUri: Uri, dirRel: String): Uri? {
    val rootDocId = try {
        DocumentsContract.getTreeDocumentId(treeUri)
    } catch (e: Exception) {
        Log.w(SAF_TAG, "tree URI 无法取根 document id", e)
        return null
    }
    if (dirRel.isEmpty()) {
        return DocumentsContract.buildDocumentUriUsingTree(treeUri, rootDocId)
    }
    // 逐级下钻：每级用 buildChildDocumentsUriUsingTree 查子目录的 documentId
    var currentDocId = rootDocId
    for (segment in dirRel.split('/')) {
        if (segment.isEmpty()) continue
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, currentDocId)
        currentDocId = safQueryChildDocId(resolver, childrenUri, segment, wantDirectory = true) ?: return null
    }
    return DocumentsContract.buildDocumentUriUsingTree(treeUri, currentDocId)
}

/** 在 [parentUri] 下找同名子项，返回它的 document URI。找不到 ⇒ null。 */
internal fun safFindChild(
    resolver: ContentResolver,
    treeUri: Uri,
    parentUri: Uri,
    displayName: String,
): Uri? {
    val parentDocId = try {
        DocumentsContract.getDocumentId(parentUri)
    } catch (e: Exception) {
        return null
    }
    val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
    return safQueryChildUri(resolver, treeUri, childrenUri, displayName, wantDirectory = false)
}

/** 在 children 列表里按名字 + 是否目录筛出子项的 documentId。 */
internal fun safQueryChildDocId(
    resolver: ContentResolver,
    childrenUri: Uri,
    displayName: String,
    wantDirectory: Boolean,
): String? = safQueryChildren(resolver, childrenUri) { docId, name, mime ->
    if (name != displayName) return@safQueryChildren null
    val isDir = mime == DocumentsContract.Document.MIME_TYPE_DIR
    if (isDir != wantDirectory) return@safQueryChildren null
    docId
}

/** 同上，但直接拼成 document URI。 */
internal fun safQueryChildUri(
    resolver: ContentResolver,
    treeUri: Uri,
    childrenUri: Uri,
    displayName: String,
    wantDirectory: Boolean,
): Uri? {
    val docId = safQueryChildDocId(resolver, childrenUri, displayName, wantDirectory) ?: return null
    return DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
}

/** SAF 子项列表的唯一遍历实现。**查询失败一律返回 null，不抛**（扫描路径不得因一处坏树中断）。 */
private inline fun <T> safQueryChildren(
    resolver: ContentResolver,
    childrenUri: Uri,
    onRow: (docId: String, displayName: String, mimeType: String) -> T?,
): T? {
    val projection = arrayOf(
        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        DocumentsContract.Document.COLUMN_MIME_TYPE,
    )
    return try {
        resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
            while (cursor.moveToNext()) {
                val docId = cursor.getString(0) ?: continue
                val name = cursor.getString(1) ?: continue
                val mime = cursor.getString(2) ?: ""
                onRow(docId, name, mime)?.let { return it }
            }
            null
        }
    } catch (e: Exception) {
        Log.w(SAF_TAG, "查询子项失败", e)
        null
    }
}

private const val SAF_TAG = "SafTree"

