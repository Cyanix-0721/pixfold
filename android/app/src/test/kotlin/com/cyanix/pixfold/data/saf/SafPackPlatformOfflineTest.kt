package com.cyanix.pixfold.data.saf

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.cyanix.pixfold.domain.comic.ComicInfo
import com.cyanix.pixfold.domain.comic.ComicInfoData
import com.cyanix.pixfold.domain.comic.comicVolumeOf
import com.cyanix.pixfold.domain.comic.pageByteSourceOf
import com.cyanix.pixfold.domain.comic.setMetaValue
import com.cyanix.pixfold.domain.model.ComicVolume
import com.cyanix.pixfold.domain.model.LangChoice
import com.cyanix.pixfold.domain.model.MetaField
import com.cyanix.pixfold.domain.model.MetaValue
import com.cyanix.pixfold.domain.model.SourceItem
import com.cyanix.pixfold.domain.model.Suggestion
import com.cyanix.pixfold.domain.pack.CbzWriter
import com.cyanix.pixfold.domain.pack.PackRunOutcome
import com.cyanix.pixfold.domain.pack.runPackPlans
import com.cyanix.pixfold.domain.plan.OutputConflictPolicy
import com.cyanix.pixfold.domain.plan.buildPackagePlans
import com.cyanix.pixfold.domain.source.ArchiveEntryUri
import com.cyanix.pixfold.domain.task.CancellationToken
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * [SafCbzOutputSink]、[SafOutputExistsProbe]、[SafPageBytes]、[SafExistingComicInfoProbe]
 * 与 [SafVolumeProbeSession] 基于 [FakeDocumentsProvider] 的端到端离线集成测试（M8 Phase 3）。
 *
 * 所有产出归档均使用真实 [java.util.zip.ZipFile]（走中央目录 EOCD）校验。
 */
@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [36],
    shadows = [FakeDocumentsProvider.ShadowDocumentsProvider::class],
)
class SafPackPlatformOfflineTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var context: Context
    private lateinit var provider: FakeDocumentsProvider

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        val rootDir = tempFolder.newFolder("library_root")
        provider = FakeDocumentsProvider.setup(
            rootDir = rootDir,
            rootDocId = "primary:library_root",
            rootDisplayName = "library_root",
        )
    }

    private fun jpegBytes(label: String): ByteArray {
        val payload = label.toByteArray(Charsets.UTF_8)
        return byteArrayOf(0xFF.toByte(), 0xD8.toByte()) +
            payload +
            byteArrayOf(0xFF.toByte(), 0xD9.toByte())
    }

    private fun buildVolume(
        id: String,
        seriesDir: String,
        cbzFileName: String,
        pages: List<SourceItem>,
        title: String = "第一卷",
        series: String = "测试系列",
        writer: String = "测试作者",
        volumeNumber: Int? = 1,
        language: LangChoice = LangChoice.Zh,
        outputExists: Boolean = false,
    ): ComicVolume = comicVolumeOf(
        id = id,
        dirPath = "$seriesDir/$id",
        pages = pages,
        titleSug = Suggestion(title, "目录"),
        seriesSug = Suggestion(series, "目录"),
        writerSug = Suggestion(writer, "目录"),
        volumeSug = Suggestion(volumeNumber, "目录"),
        langSug = Suggestion<String>(null, ""),
        outputDirSug = seriesDir,
        outputExists = outputExists,
        cbzBaseSug = Suggestion(cbzFileName.removeSuffix(".cbz"), "目录"),
        seriesDir = seriesDir,
    ).copy(
        title = title,
        series = series,
        writer = writer,
        volume = volumeNumber,
        language = language,
        cbzFileName = cbzFileName,
        outputDir = seriesDir,
        outputExists = outputExists,
    )

    private fun sourceItemOf(
        uri: String,
        baseName: String,
        ext: String = "jpg",
        sizeBytes: Long,
    ): SourceItem = SourceItem(
        id = uri,
        collectionId = "SeriesA/Vol01",
        dir = "",
        baseName = baseName,
        ext = ext,
        sizeBytes = sizeBytes,
        modifiedEpochMillis = FIXED_TIME,
        createdEpochMillis = null,
        seed = uri.hashCode(),
        uri = uri,
    )

    @Test
    fun `end to end pack creates new CBZ with mode w and valid ZipFile central directory`() {
        val page1Bytes = jpegBytes("page-1-body-content")
        val page2Bytes = jpegBytes("page-2-body-content-longer")
        provider.writeFile("SeriesA/Vol01/001.jpg", page1Bytes)
        provider.writeFile("SeriesA/Vol01/002.jpg", page2Bytes)

        val p1Uri = provider.documentUriFor("SeriesA/Vol01/001.jpg").toString()
        val p2Uri = provider.documentUriFor("SeriesA/Vol01/002.jpg").toString()
        val pages = listOf(
            sourceItemOf(uri = p1Uri, baseName = "001", sizeBytes = page1Bytes.size.toLong()),
            sourceItemOf(uri = p2Uri, baseName = "002", sizeBytes = page2Bytes.size.toLong()),
        )
        val volume = buildVolume(
            id = "Vol01",
            seriesDir = "SeriesA",
            cbzFileName = "Vol01.cbz",
            pages = pages,
        )

        val existsProbe = SafOutputExistsProbe(context, provider.treeUri) { it.outputDir }
        assertFalse(existsProbe.exists(volume), "打包前目标 CBZ 不应存在")

        val safPageBytes = SafPageBytes(context)
        assertContentEquals(page1Bytes, safPageBytes.bytesOf(p1Uri))

        val sink = SafCbzOutputSink(context, provider.treeUri) { plan -> plan.volume.outputDir }
        val plans = buildPackagePlans(listOf(volume), OutputConflictPolicy.Overwrite)
        val byteSource = pageByteSourceOf(mapOf(p1Uri to p1Uri, p2Uri to p2Uri), safPageBytes)

        val report = runPackPlans(
            plans = plans,
            bytes = byteSource,
            sink = sink,
            token = CancellationToken(),
            timeMillis = FIXED_TIME,
        )

        assertEquals(1, report.writtenCount)
        assertTrue(existsProbe.exists(volume), "打包后 SafOutputExistsProbe 应探测到新生成的 CBZ")
        assertEquals("w", provider.lastOpenModeForRelPath("SeriesA/Vol01.cbz"))

        val cbzFile = provider.fileAt("SeriesA/Vol01.cbz")
        assertTrue(cbzFile.exists() && cbzFile.length() > 0L)

        ZipFile(cbzFile).use { zip ->
            val entries = zip.entries().toList()
            assertEquals(listOf(CbzWriter.COMIC_INFO_ENTRY, "001.jpg", "002.jpg"), entries.map { it.name })
            for (entry in entries) {
                assertEquals(ZipEntry.STORED, entry.method, "${entry.name} 必须以 STORED 方式存储")
                val storedBytes = zip.getInputStream(entry).use { it.readBytes() }
                val crc = CRC32().apply { update(storedBytes) }.value
                assertEquals(crc, entry.crc)
                assertEquals(storedBytes.size.toLong(), entry.size)
            }
            val xml = zip.getInputStream(entries[0]).use { it.readBytes().toString(Charsets.UTF_8) }
            assertEquals(ComicInfo.build(volume), xml)
            assertContentEquals(page1Bytes, zip.getInputStream(entries[1]).use { it.readBytes() })
            assertContentEquals(page2Bytes, zip.getInputStream(entries[2]).use { it.readBytes() })
        }
    }

    @Test
    fun `overwrite mode uses wt truncation in place without creating duplicate (1) cbz or leaving trailing garbage`() {
        // 先写入一个体积较大（含 3 页大负载 + 旧 EOCD）的既有 Vol01.cbz
        val oldLargePayload = ByteArray(4096) { (it % 251).toByte() }
        val existingCbz = provider.fileAt("SeriesA/Vol01.cbz")
        existingCbz.parentFile?.mkdirs()
        writeRawStoredZip(
            target = existingCbz,
            entries = listOf(
                "ComicInfo.xml" to "<ComicInfo><Title>旧版大包</Title></ComicInfo>".toByteArray(Charsets.UTF_8),
                "001.jpg" to oldLargePayload,
                "002.jpg" to oldLargePayload,
                "003.jpg" to oldLargePayload,
            ),
        )
        val oldLength = existingCbz.length()
        assertTrue(oldLength > 12_000L, "既有旧包应显著大于即将覆盖写入的新包")

        // 用只有 1 张小图的卷原地覆盖 Vol01.cbz
        val newSmallPage = jpegBytes("tiny-new-page")
        provider.writeFile("SeriesA/Vol01/001.jpg", newSmallPage)
        val p1Uri = provider.documentUriFor("SeriesA/Vol01/001.jpg").toString()
        val volume = buildVolume(
            id = "Vol01",
            seriesDir = "SeriesA",
            cbzFileName = "Vol01.cbz",
            pages = listOf(
                sourceItemOf(uri = p1Uri, baseName = "001", sizeBytes = newSmallPage.size.toLong()),
            ),
            title = "新版小包",
            outputExists = true,
        )

        val sink = SafCbzOutputSink(context, provider.treeUri) { plan -> plan.volume.outputDir }
        val safPageBytes = SafPageBytes(context)
        val plans = buildPackagePlans(listOf(volume), OutputConflictPolicy.Overwrite)
        val report = runPackPlans(
            plans = plans,
            bytes = pageByteSourceOf(mapOf(p1Uri to p1Uri), safPageBytes),
            sink = sink,
            token = CancellationToken(),
            timeMillis = FIXED_TIME,
        )

        assertEquals(1, report.writtenCount)
        assertEquals("wt", provider.lastOpenModeForRelPath("SeriesA/Vol01.cbz"))
        assertFalse(
            provider.fileAt("SeriesA/Vol01 (1).cbz").exists(),
            "覆盖模式必须复用既有文档 URI，绝不能走 createDocument 产生 Vol01 (1).cbz",
        )

        val newLength = existingCbz.length()
        assertTrue(
            newLength < oldLength / 2,
            "wt 覆盖必须截断旧文件尾部字节（旧长=$oldLength，新长=$newLength）",
        )

        ZipFile(existingCbz).use { zip ->
            val names = zip.entries().toList().map { it.name }
            assertEquals(
                listOf(CbzWriter.COMIC_INFO_ENTRY, "001.jpg"),
                names,
                "若未截断（如退化为 w），ZipFile 从文件末尾读取旧 EOCD 会看到旧的 3 页中央目录或损坏偏移",
            )
            assertContentEquals(
                newSmallPage,
                zip.getInputStream(assertNotNull(zip.getEntry("001.jpg"))).use { it.readBytes() },
            )
        }
    }

    @Test
    fun `discardFor removes partial CBZ on mid-pack failure and is idempotent`() {
        val page1Bytes = jpegBytes("page-1-ok")
        val page2Bytes = jpegBytes("page-2-fails-on-second-open")
        provider.writeFile("SeriesA/Vol01/001.jpg", page1Bytes)
        provider.writeFile("SeriesA/Vol01/002.jpg", page2Bytes)

        // 第 1 次 open（writeOne 预探测阶段）放行，第 2 次 open（已创建输出流、正在写第 2 页）抛异常
        provider.failOpenAfter("SeriesA/Vol01/002.jpg", allowCount = 1)

        val p1Uri = provider.documentUriFor("SeriesA/Vol01/001.jpg").toString()
        val p2Uri = provider.documentUriFor("SeriesA/Vol01/002.jpg").toString()
        val volume = buildVolume(
            id = "Vol01",
            seriesDir = "SeriesA",
            cbzFileName = "Partial.cbz",
            pages = listOf(
                sourceItemOf(uri = p1Uri, baseName = "001", sizeBytes = page1Bytes.size.toLong()),
                sourceItemOf(uri = p2Uri, baseName = "002", sizeBytes = page2Bytes.size.toLong()),
            ),
        )

        val sink = SafCbzOutputSink(context, provider.treeUri) { plan -> plan.volume.outputDir }
        val safPageBytes = SafPageBytes(context)
        val plans = buildPackagePlans(listOf(volume), OutputConflictPolicy.Overwrite)
        val report = runPackPlans(
            plans = plans,
            bytes = pageByteSourceOf(mapOf(p1Uri to p1Uri, p2Uri to p2Uri), safPageBytes),
            sink = sink,
            token = CancellationToken(),
            timeMillis = FIXED_TIME,
        )

        assertEquals(0, report.writtenCount)
        // 2026-12-16：`writeOne` 探测过之后 `writeCbz` 跳过重复探测（prechecked）⇒ 这个
        // 「探测通过后又打不开」的窗口从 writeCbz 二次探测的 MissingPages 变成写入阶段
        // 抛异常 → Failed。半成品照样被 discardFor 删掉。
        assertIs<PackRunOutcome.Failed>(report.entries.single().outcome)
        assertFalse(
            provider.fileAt("SeriesA/Partial.cbz").exists(),
            "写入中途失败必须由 discardFor 删除半成品 CBZ，不得在用户目录留下残缺文件",
        )
        // 再次调用 discardFor 验证幂等且不抛
        sink.discardFor(plans.single())
    }

    @Test
    fun `SafExistingComicInfoProbe and SafVolumeProbeSession handle 4 states and query directory once for N volumes`() {
        provider.mkdirs("SeriesA")

        // 1. Vol01.cbz：合法 CBZ 含 ComicInfo.xml
        val vol01Xml = """
            <?xml version="1.0" encoding="utf-8"?>
            <ComicInfo>
              <Title>来自归档的卷一</Title>
              <Series>归档系列名</Series>
              <Number>1</Number>
              <Writer>归档作者</Writer>
              <LanguageISO>ja</LanguageISO>
            </ComicInfo>
        """.trimIndent()
        writeRawStoredZip(
            target = provider.fileAt("SeriesA/Vol01.cbz"),
            entries = listOf(
                "ComicInfo.xml" to vol01Xml.toByteArray(Charsets.UTF_8),
                "001.jpg" to jpegBytes("v1p1"),
            ),
        )

        // 2. Vol02.cbz：合法 ZIP 但不含 ComicInfo.xml ⇒ 应返回空 ComicInfoData()
        writeRawStoredZip(
            target = provider.fileAt("SeriesA/Vol02.cbz"),
            entries = listOf("001.jpg" to jpegBytes("v2p1")),
        )

        // 3. Vol03.cbz：损坏/非 ZIP 字节 ⇒ 应返回 null（或存在但不可读，保持建议值）
        provider.writeText("SeriesA/Vol03.cbz", "NOT_A_VALID_ZIP_HEADER_GARBAGE")

        // 4. Vol04.cbz：含非法 XML 的 ZIP ⇒ comicInfoOfEntry 返回 null（不清空用户建议值）
        writeRawStoredZip(
            target = provider.fileAt("SeriesA/Vol04.cbz"),
            entries = listOf("ComicInfo.xml" to "<ComicInfo><Broken".toByteArray(Charsets.UTF_8)),
        )

        // 5. Vol05.cbz：不存在 ⇒ 返回 null
        val volumes = (1..5).map { i ->
            buildVolume(
                id = "Vol0$i",
                seriesDir = "SeriesA",
                cbzFileName = "Vol0$i.cbz",
                pages = emptyList(),
                title = "建议标题-$i",
                series = "建议系列",
                writer = "建议作者",
                volumeNumber = i,
                language = LangChoice.Zh,
            )
        }

        val standaloneProbe = SafExistingComicInfoProbe(context, provider.treeUri) { it.outputDir }
        assertEquals(
            ComicInfoData(
                title = "来自归档的卷一",
                series = "归档系列名",
                number = 1,
                writer = "归档作者",
                language = LangChoice.Ja,
            ),
            standaloneProbe.read(volumes[0]),
        )
        assertEquals(ComicInfoData(), standaloneProbe.read(volumes[1]), "无 ComicInfo.xml 的合法包应返回空对象")
        assertNull(standaloneProbe.read(volumes[3]), "XML 损坏时必须返回 null 以保护建议值不被清空")
        assertNull(standaloneProbe.read(volumes[4]), "不存在的 CBZ 必须返回 null")

        // 重置计数器，检验真实 SafVolumeProbeSession(context, treeUri) 对同目录 5 卷只做 1 次 children 查询
        provider.resetCounters()
        val session = SafVolumeProbeSession(
            context = context,
            treeUri = provider.treeUri,
            dirOfVolume = { it.outputDir },
        )
        val probed = session.probe(volumes)

        assertEquals(
            1,
            provider.queryChildCountForRelPath(""),
            "同系列 5 卷批量探测时，工作区根目录只应 queryChildDocuments 1 次",
        )
        assertEquals(
            1,
            provider.queryChildCountForRelPath("SeriesA"),
            "同系列 5 卷批量探测时，SeriesA 目录只应 queryChildDocuments 1 次",
        )
        assertEquals(listOf(true, true, true, true, false), probed.map { it.outputExists })
        assertEquals("来自归档的卷一", probed[0].title)
        assertEquals(LangChoice.Ja, probed[0].language)
        assertEquals("", probed[1].title, "无 ComicInfo.xml 的包经 applyExistingComicInfo 应清空当前值")
        assertEquals("建议标题-4", probed[3].title, "XML 损坏的包应保留原建议值")
        assertEquals("建议标题-5", probed[4].title, "不存在的包应保留原建议值")
    }

    @Test
    fun `output sink refuses silent overwrite when overwritesExisting is false`() {
        val originalBytes = "keep-user-original".toByteArray(Charsets.UTF_8)
        provider.writeFile("SeriesA/Vol01.cbz", originalBytes)
        val p1 = jpegBytes("new-page")
        provider.writeFile("SeriesA/Vol01/001.jpg", p1)
        val p1Uri = provider.documentUriFor("SeriesA/Vol01/001.jpg").toString()
        val volume = buildVolume(
            id = "Vol01",
            seriesDir = "SeriesA",
            cbzFileName = "Vol01.cbz",
            pages = listOf(sourceItemOf(uri = p1Uri, baseName = "001", sizeBytes = p1.size.toLong())),
            outputExists = false,
        )
        val plan = buildPackagePlans(listOf(volume), OutputConflictPolicy.Rename).single()
        assertFalse(plan.overwritesExisting)

        val sink = SafCbzOutputSink(context, provider.treeUri) { it.volume.outputDir }
        assertNull(sink.openFor(plan), "overwritesExisting=false 时命中既有同名文件必须拒绝静默覆盖")
        sink.discardFor(plan)

        val untouched = provider.fileAt("SeriesA/Vol01.cbz")
        assertTrue(untouched.exists(), "discardFor 绝不能误删用户既有文件")
        assertContentEquals(originalBytes, untouched.readBytes())
    }

    @Test
    fun `saf archive reader invalidates cache and self heals after archive offset shift`() {
        val cbzFile = tempFolder.newFile("rewritten.cbz")
        val v1Bytes = "page-version-1".toByteArray(Charsets.UTF_8)
        val v2Bytes = "page-version-2-after-rewrite".toByteArray(Charsets.UTF_8)
        writeRawStoredZip(
            cbzFile,
            listOf(
                "ComicInfo.xml" to "<ComicInfo><Title>V1</Title></ComicInfo>".toByteArray(Charsets.UTF_8),
                "001.jpg" to v1Bytes,
            ),
        )
        val uri = Uri.fromFile(cbzFile)
        val reader = SafArchiveReader(context)
        assertContentEquals(v1Bytes, reader.readEntryBytes(uri, "001.jpg"))

        // 重写归档改变 localHeaderOffset（前置更长条目）
        writeRawStoredZip(
            cbzFile,
            listOf(
                "ComicInfo.xml" to ("<ComicInfo><Title>" + "X".repeat(256) + "</Title></ComicInfo>").toByteArray(Charsets.UTF_8),
                "001.jpg" to v2Bytes,
            ),
        )
        assertContentEquals(v2Bytes, reader.readEntryBytes(uri, "001.jpg"), "偏移失效后应自动驱逐缓存并重试读取最新内容")

        reader.invalidate(uri)
        val freshIndex = assertNotNull(reader.indexOf(uri))
        assertTrue(freshIndex.fileSize == cbzFile.length())
    }

    @Test
    fun `failed createDocument on second volume never deletes previously succeeded first volume CBZ`() {
        val p1 = jpegBytes("vol1-page-1")
        val p2 = jpegBytes("vol2-page-1")
        provider.writeFile("SeriesA/Vol01/001.jpg", p1)
        provider.writeFile("SeriesA/Vol02/001.jpg", p2)

        val p1Uri = provider.documentUriFor("SeriesA/Vol01/001.jpg").toString()
        val p2Uri = provider.documentUriFor("SeriesA/Vol02/001.jpg").toString()
        val vol1 = buildVolume(
            id = "Vol01",
            seriesDir = "SeriesA",
            cbzFileName = "Vol01.cbz",
            pages = listOf(sourceItemOf(uri = p1Uri, baseName = "001", sizeBytes = p1.size.toLong())),
        )
        val vol2 = buildVolume(
            id = "Vol02",
            seriesDir = "SeriesA",
            cbzFileName = "Vol02.cbz",
            pages = listOf(sourceItemOf(uri = p2Uri, baseName = "001", sizeBytes = p2.size.toLong())),
        )

        val sink = SafCbzOutputSink(context, provider.treeUri) { plan -> plan.volume.outputDir }
        val plans = buildPackagePlans(listOf(vol1, vol2), OutputConflictPolicy.Overwrite)

        // 第一卷正常打开并写完
        sink.openFor(plans[0])!!.use { out -> out.write("VALID_VOL1_DATA".toByteArray()) }
        assertTrue(provider.fileAt("SeriesA/Vol01.cbz").exists())

        // 第二卷 createDocument 抛异常：cleanupLastOpened 绝不能误删第一卷已成功的 Vol01.cbz
        provider.injectFault(FakeDocumentsProvider.Operation.CREATE) {
            IllegalStateException("simulated storage error on vol2")
        }
        assertNull(sink.openFor(plans[1]))
        sink.discardFor(plans[1])

        val vol1File = provider.fileAt("SeriesA/Vol01.cbz")
        assertTrue(vol1File.exists(), "第二卷创建失败绝不能删除第一卷已成功产出的 CBZ")
        assertContentEquals("VALID_VOL1_DATA".toByteArray(), vol1File.readBytes())
    }

    @Test
    fun `readComicInfoFromSafUri skips macosx metadata entry and rejects oversized xml without OOM`() {
        provider.mkdirs("SeriesA")
        val realXml = "<ComicInfo><Title>真正的标题</Title><LanguageISO>zh</LanguageISO></ComicInfo>"
        writeRawStoredZip(
            target = provider.fileAt("SeriesA/MacOs.cbz"),
            entries = listOf(
                "__MACOSX/ComicInfo.xml" to byteArrayOf(0x00, 0x05, 0x16, 0x07, 0xFF.toByte()),
                "ComicInfo.xml" to realXml.toByteArray(Charsets.UTF_8),
                "001.jpg" to jpegBytes("page1"),
            ),
        )
        val macVol = buildVolume(
            id = "MacOs",
            seriesDir = "SeriesA",
            cbzFileName = "MacOs.cbz",
            pages = emptyList(),
        )
        val probe = SafExistingComicInfoProbe(context, provider.treeUri) { it.outputDir }
        val parsed = assertNotNull(probe.read(macVol))
        assertEquals("真正的标题", parsed.title)
        assertEquals(LangChoice.Zh, parsed.language)

        // 超出 2 MiB 上限的畸形 ComicInfo.xml：必须安全返回 null（保留建议值），不得 OOM 或清空元数据
        val oversizedXml = "<ComicInfo><Title>" + "A".repeat(2 * 1024 * 1024 + 64) + "</Title></ComicInfo>"
        writeRawStoredZip(
            target = provider.fileAt("SeriesA/HugeXml.cbz"),
            entries = listOf("ComicInfo.xml" to oversizedXml.toByteArray(Charsets.UTF_8)),
        )
        val hugeVol = buildVolume(
            id = "HugeXml",
            seriesDir = "SeriesA",
            cbzFileName = "HugeXml.cbz",
            pages = emptyList(),
        )
        assertNull(probe.read(hugeVol), "超过 2 MiB 上限的 ComicInfo.xml 必须返回 null 保护建议值与内存")
    }

    @Test
    fun `staged overwrite of existing archive succeeds while reading from same archive and preserves original on failure`() {
        val originalPage1 = jpegBytes("orig-page-1")
        val originalPage2 = jpegBytes("orig-page-2-kept")
        provider.mkdirs("SeriesA")
        val archiveFile = provider.fileAt("SeriesA/SelfOverwrite.cbz")
        writeRawStoredZip(
            target = archiveFile,
            entries = listOf(
                "001.jpg" to originalPage1,
                "002.jpg" to originalPage2,
            ),
        )
        val archiveDocUri = provider.documentUriFor("SeriesA/SelfOverwrite.cbz")
        val entry2Uri = ArchiveEntryUri.encode(archiveDocUri.toString(), "002.jpg")
        val keptPage = sourceItemOf(
            uri = entry2Uri,
            baseName = "002",
            sizeBytes = originalPage2.size.toLong(),
        )
        val vol = buildVolume(
            id = "SelfOverwrite",
            seriesDir = "SeriesA",
            cbzFileName = "SelfOverwrite.cbz",
            pages = listOf(keptPage),
            outputExists = true,
        )
        val plan = buildPackagePlans(listOf(vol), OutputConflictPolicy.Overwrite).single()
        assertTrue(plan.overwritesExisting)

        val sink = SafCbzOutputSink(context, provider.treeUri) { it.volume.outputDir }
        val pageBytes = SafPageBytes(context)
        val stageDir = File(context.cacheDir, "repack_stage")

        // 1) 失败路径：写入一半后调用 discardFor，只删除暂存文件，绝不破坏或删除原 CBZ
        val originalSnapshot = archiveFile.readBytes()
        val failStream = assertNotNull(sink.openFor(plan))
        failStream.write("partial-corrupt".toByteArray())
        failStream.close()
        assertTrue(stageDir.listFiles()?.isNotEmpty() == true, "暂存覆盖期间应在 cacheDir/repack_stage 生成临时文件")
        sink.discardFor(plan)
        assertTrue(stageDir.listFiles().isNullOrEmpty(), "discardFor 必须清理临时暂存文件")
        assertTrue(archiveFile.exists(), "discardFor 绝不能删除原归档文件")
        assertContentEquals(originalSnapshot, archiveFile.readBytes(), "失败路径不得改写原归档内容")

        // 2) 成功路径：流式读取同一 CBZ 内 002.jpg 并在 commitFor 回写覆盖，写完清理临时文件
        val report = runPackPlans(
            plans = listOf(plan),
            bytes = pageByteSourceOf(mapOf(keptPage.id to entry2Uri), pageBytes),
            sink = sink,
            token = CancellationToken(),
            timeMillis = FIXED_TIME,
        )
        assertIs<PackRunOutcome.Written>(report.entries.single().outcome)
        assertEquals(1, (report.entries.single().outcome as PackRunOutcome.Written).pageCount)
        assertTrue(stageDir.listFiles().isNullOrEmpty(), "commitFor 完成后必须清理临时暂存文件")
        ZipFile(archiveFile).use { zip ->
            val names = zip.entries().toList().map { it.name }
            assertTrue("ComicInfo.xml" in names)
            assertTrue(names.any { it.endsWith("002.jpg") || it.endsWith("001.jpg") })
            assertEquals(2, names.size, "删除一页后归档应仅剩 ComicInfo.xml 与 1 张图片")
            val imageEntry = zip.entries().toList().first { !it.name.equals("ComicInfo.xml", ignoreCase = true) }
            assertContentEquals(originalPage2, zip.getInputStream(imageEntry).readBytes())
        }
    }

    @Test
    fun `rename_policy_skips_occupied_numbered_slots_and_writes_next_available_cbz`() {
        provider.mkdirs("SeriesA")
        val origBytes = jpegBytes("orig-0")
        val oneBytes = jpegBytes("orig-1")
        provider.writeFile("SeriesA/Vol_01.cbz", origBytes)
        provider.writeFile("SeriesA/Vol_01 (1).cbz", oneBytes)

        val pageBytesData = jpegBytes("page-content")
        provider.writeFile("SeriesA/src/001.jpg", pageBytesData)
        val pageUri = provider.documentUriFor("SeriesA/src/001.jpg").toString()
        val page = sourceItemOf(uri = pageUri, baseName = "001", sizeBytes = pageBytesData.size.toLong())
        val vol = buildVolume(
            id = "Vol_01",
            seriesDir = "SeriesA",
            cbzFileName = "Vol_01.cbz",
            pages = listOf(page),
        )

        val session = SafVolumeProbeSession(context, provider.treeUri) { it.outputDir }
        val probed = session.probe(listOf(vol)).single()
        assertTrue(probed.outputExists)

        val plan = buildPackagePlans(listOf(probed), OutputConflictPolicy.Rename).single()
        assertEquals("Vol_01 (2).cbz", plan.outputDisplay)

        val sink = SafCbzOutputSink(context, provider.treeUri) { it.volume.outputDir }
        val report = runPackPlans(
            plans = listOf(plan),
            bytes = pageByteSourceOf(mapOf(page.id to pageUri), SafPageBytes(context)),
            sink = sink,
            token = CancellationToken(),
            timeMillis = FIXED_TIME,
        )
        assertIs<PackRunOutcome.Written>(report.entries.single().outcome)
        assertTrue(provider.fileAt("SeriesA/Vol_01 (2).cbz").exists())
        assertContentEquals(origBytes, provider.fileAt("SeriesA/Vol_01.cbz").readBytes())
        assertContentEquals(oneBytes, provider.fileAt("SeriesA/Vol_01 (1).cbz").readBytes())
    }

    @Test
    fun `editing_cbz_name_after_saf_probe_clears_output_exists_and_uses_exact_name`() {
        provider.mkdirs("SeriesA")
        provider.writeFile("SeriesA/Vol_01.cbz", jpegBytes("existing"))
        val page = sourceItemOf(uri = "content://x/001.jpg", baseName = "001", sizeBytes = 10L)
        val vol = buildVolume(
            id = "Vol_01",
            seriesDir = "SeriesA",
            cbzFileName = "Vol_01.cbz",
            pages = listOf(page),
        )

        val probed = SafVolumeProbeSession(context, provider.treeUri) { it.outputDir }
            .probe(listOf(vol))
            .single()
        assertTrue(probed.outputExists)

        val renamed = setMetaValue(probed, MetaField.CbzName, MetaValue.Text("998877.cbz"))
        assertFalse(renamed.outputExists, "改为唯一文件名后 outputExists 必须清零")
        assertEquals(
            "998877.cbz",
            buildPackagePlans(listOf(renamed), OutputConflictPolicy.Rename).single().outputDisplay,
        )

        val backToExisting = setMetaValue(renamed, MetaField.CbzName, MetaValue.Text("vol_01.cbz"))
        assertTrue(backToExisting.outputExists, "大小写不敏感匹配已有文件时 outputExists 必须恢复 true")

        val changedDir = setMetaValue(backToExisting, MetaField.OutputDir, MetaValue.Text("other_dir"))
        assertFalse(changedDir.outputExists, "切换输出目录后旧目录的 outputExists 必须清除")
    }

    @Test
    fun `readComicInfoFromFile reads tags pageCount and preserved unknown elements`() {
        val cbz = provider.fileAt("file_meta.cbz")
        val xml = """
            <?xml version="1.0" encoding="utf-8"?>
            <ComicInfo>
              <Title>文件卷</Title>
              <Summary>文件摘要</Summary>
              <Tags>单行本, 汉化</Tags>
              <PageCount>64</PageCount>
              <Pages>
                <Page Image="0" Type="FrontCover" />
              </Pages>
            </ComicInfo>
        """.trimIndent().toByteArray(Charsets.UTF_8)
        writeRawStoredZip(cbz, listOf("ComicInfo.xml" to xml))

        val parsed = readComicInfoFromFile(cbz)
        assertEquals("文件卷", parsed?.title)
        assertEquals(listOf("单行本", "汉化"), parsed?.tags)
        assertEquals(64, parsed?.pageCount)
        assertEquals(listOf("summary", "pages"), parsed?.extraElements?.map { it.localName })

        val bad = provider.fileAt("bad_file.cbz")
        bad.writeText("NOT_A_ZIP")
        assertNull(readComicInfoFromFile(bad))
    }

    private fun writeRawStoredZip(target: File, entries: List<Pair<String, ByteArray>>) {
        FileOutputStream(target).use { fos ->
            ZipOutputStream(fos).use { zos ->
                for ((name, bytes) in entries) {
                    val crc = CRC32().apply { update(bytes) }.value
                    val entry = ZipEntry(name).apply {
                        method = ZipEntry.STORED
                        size = bytes.size.toLong()
                        compressedSize = bytes.size.toLong()
                        this.crc = crc
                    }
                    zos.putNextEntry(entry)
                    zos.write(bytes)
                    zos.closeEntry()
                }
            }
        }
    }

    private companion object {
        const val FIXED_TIME = 1_700_000_000_000L
    }
}
