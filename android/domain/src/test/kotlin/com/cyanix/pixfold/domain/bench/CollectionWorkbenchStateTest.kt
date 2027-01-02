package com.cyanix.pixfold.domain.bench

import com.cyanix.pixfold.domain.comic.comicVolumeOf
import com.cyanix.pixfold.domain.comic.defaultCbzName
import com.cyanix.pixfold.domain.comic.setMetaValue
import com.cyanix.pixfold.domain.comic.unchangedFromSuggestion
import com.cyanix.pixfold.domain.model.ComicVolume
import com.cyanix.pixfold.domain.model.ImageCollection
import com.cyanix.pixfold.domain.model.LangChoice
import com.cyanix.pixfold.domain.model.MetaField
import com.cyanix.pixfold.domain.model.MetaValue
import com.cyanix.pixfold.domain.model.NamingScheme
import com.cyanix.pixfold.domain.model.NamingState
import com.cyanix.pixfold.domain.model.SourceItem
import com.cyanix.pixfold.domain.model.Suggestion
import com.cyanix.pixfold.domain.sort.moveItemTo
import com.cyanix.pixfold.domain.sort.pageOrderOf
import com.cyanix.pixfold.domain.source.ProbedRole
import com.cyanix.pixfold.domain.source.ProbedSource
import com.cyanix.pixfold.domain.source.ProbedSourceKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CollectionWorkbenchStateTest {

    private fun imageItem(
        id: String,
        baseName: String,
        ext: String = "jpg",
        collectionId: String = "col-1",
    ) = SourceItem(
        id = id,
        collectionId = collectionId,
        dir = "",
        baseName = baseName,
        ext = ext,
        sizeBytes = 512L,
        modifiedEpochMillis = 0L,
        createdEpochMillis = null,
        seed = id.hashCode(),
        uri = "content://doc/$id",
    )

    private fun cbzItem(id: String) = SourceItem(
        id = id,
        collectionId = id,
        dir = "",
        baseName = "book",
        ext = "cbz",
        sizeBytes = 1024L,
        modifiedEpochMillis = 0L,
        createdEpochMillis = null,
        seed = 0,
        uri = "content://doc/$id",
    )

    private fun zipItem(id: String) = SourceItem(
        id = id,
        collectionId = id,
        dir = "",
        baseName = "raw",
        ext = "zip",
        sizeBytes = 2048L,
        modifiedEpochMillis = 0L,
        createdEpochMillis = null,
        seed = 1,
        uri = "content://doc/$id",
    )

    private fun sampleVolume(
        pages: List<SourceItem> = listOf(imageItem("p1", "001"), imageItem("p2", "002")),
        titleSug: Suggestion<String> = Suggestion("建议标题", "目录名"),
        seriesSug: Suggestion<String> = Suggestion("建议系列", "目录名"),
        writerSug: Suggestion<String> = Suggestion("建议作者", "目录名"),
        volumeSug: Suggestion<Int?> = Suggestion(1, "目录名"),
        outputDirSug: String = "系列A",
        outputExists: Boolean = false,
        dirTitleSug: Suggestion<String> = Suggestion("目录标题", "目录名"),
        dirSeriesSug: Suggestion<String> = Suggestion("目录系列", "目录名"),
        dirWriterSug: Suggestion<String> = Suggestion("目录作者", "目录名"),
        cbzBaseSug: Suggestion<String> = Suggestion("[建议作者] 建议标题", "目录名"),
    ): ComicVolume = comicVolumeOf(
        id = "vol-1",
        dirPath = "系列A/第01卷",
        pages = pages,
        titleSug = titleSug,
        seriesSug = seriesSug,
        writerSug = writerSug,
        volumeSug = volumeSug,
        langSug = Suggestion(null, "无语言线索"),
        outputDirSug = outputDirSug,
        outputExists = outputExists,
        dirWriterSug = dirWriterSug,
        dirTitleSug = dirTitleSug,
        dirSeriesSug = dirSeriesSug,
        cbzBaseSug = cbzBaseSug,
        seriesDir = "系列A",
    )

    @Test
    fun `工作台枚举包含页面信息交付与两种终点`() {
        assertEquals(
            listOf(WorkbenchTab.Pages, WorkbenchTab.Info, WorkbenchTab.Delivery),
            WorkbenchTab.entries,
        )
        assertEquals(
            listOf(DeliveryEndpoint.OrganizeToFolder, DeliveryEndpoint.PackToCbz),
            DeliveryEndpoint.entries,
        )
    }

    @Test
    fun `根级散图文件夹默认整理到文件夹`() {
        val loose = ImageCollection(
            id = "download-2024-10",
            name = "download-2024-10",
            rootDirName = "download-2024-10",
            images = emptyList(),
        )
        assertEquals(DeliveryEndpoint.OrganizeToFolder, defaultDeliveryEndpointFor(loose))
    }

    @Test
    fun `系列内目录与已打包 CBZ 默认打包成 CBZ`() {
        val inSeries = ImageCollection(
            id = "系列A/第01卷",
            name = "第01卷",
            rootDirName = "第01卷",
            images = emptyList(),
            seriesKey = "系列A",
            seriesName = "系列A",
        )
        val packed = ImageCollection(
            id = "book.cbz",
            name = "book",
            rootDirName = "book",
            images = emptyList(),
            packedCbz = cbzItem("book.cbz"),
        )
        assertEquals(DeliveryEndpoint.PackToCbz, defaultDeliveryEndpointFor(inSeries))
        assertEquals(DeliveryEndpoint.PackToCbz, defaultDeliveryEndpointFor(packed))
    }

    @Test
    fun `根级 ZIP 归档默认打包成 CBZ`() {
        val zip = ImageCollection(
            id = "raw.zip",
            name = "raw",
            rootDirName = "raw",
            images = emptyList(),
            sourceZip = SourceItem(
                id = "raw.zip",
                collectionId = "raw.zip",
                dir = "",
                baseName = "raw",
                ext = "zip",
                sizeBytes = 2048L,
                modifiedEpochMillis = 0L,
                createdEpochMillis = null,
                seed = 1,
                uri = "content://doc/raw.zip",
            ),
        )
        assertEquals(DeliveryEndpoint.PackToCbz, defaultDeliveryEndpointFor(zip))
    }

    @Test
    fun `元数据字段分组覆盖全部七个字段且不重复`() {
        assertEquals(
            listOf(MetadataFieldGroup.Identity, MetadataFieldGroup.Numbering, MetadataFieldGroup.Output),
            MetadataFieldGroup.entries,
        )
        assertEquals(
            listOf(MetaField.Title, MetaField.Series, MetaField.Writer),
            IDENTITY_META_FIELDS,
        )
        assertEquals(
            listOf(MetaField.Volume, MetaField.Language),
            NUMBERING_META_FIELDS,
        )
        assertEquals(
            listOf(MetaField.Tags),
            TAGS_META_FIELDS,
        )
        assertEquals(
            listOf(MetaField.CbzName, MetaField.OutputDir),
            OUTPUT_META_FIELDS,
        )
        assertEquals(
            IDENTITY_META_FIELDS + NUMBERING_META_FIELDS + TAGS_META_FIELDS,
            COMIC_INFO_META_FIELDS,
        )
        val combined = IDENTITY_META_FIELDS + NUMBERING_META_FIELDS + TAGS_META_FIELDS + OUTPUT_META_FIELDS
        assertEquals(MetaField.entries.size, combined.size)
        assertEquals(MetaField.entries.toSet(), combined.toSet())
    }

    @Test
    fun `全部接受建议恢复所有字段并清空 overridden`() {
        val base = sampleVolume()
        val edited = base
            .let { setMetaValue(it, MetaField.Title, MetaValue.Text("手改标题")) }
            .let { setMetaValue(it, MetaField.Series, MetaValue.Text("手改系列")) }
            .let { setMetaValue(it, MetaField.Writer, MetaValue.Text("手改作者")) }
            .let { setMetaValue(it, MetaField.Volume, MetaValue.Number(99)) }
            .let { setMetaValue(it, MetaField.Language, MetaValue.Language(LangChoice.Zh)) }
            .let { setMetaValue(it, MetaField.Tags, MetaValue.Tags(listOf("全彩", "短篇"))) }
            .let { setMetaValue(it, MetaField.CbzName, MetaValue.Text("custom.cbz")) }
            .let { setMetaValue(it, MetaField.OutputDir, MetaValue.Text("自定义目录")) }

        assertEquals(MetaField.entries.toSet(), edited.overridden)
        assertTrue(hasAnyDeviatedSuggestion(edited))
        assertEquals(6, changedComicInfoFieldCount(edited))

        val restored = acceptAllSuggestions(edited)
        assertEquals(emptySet(), restored.overridden)
        assertFalse(hasAnyDeviatedSuggestion(restored))
        assertEquals(0, changedComicInfoFieldCount(restored))
        assertEquals(LangChoice.Unset, restored.language)
        assertEquals(defaultCbzName(base), restored.cbzFileName)
        assertEquals(base.outputDirSug, restored.outputDir)
        MetaField.entries.forEach { field ->
            assertTrue(unchangedFromSuggestion(restored, field), "field $field 未恢复建议值")
        }

        val residualOnly = base.copy(overridden = setOf(MetaField.Title, MetaField.OutputDir))
        assertFalse(hasAnyDeviatedSuggestion(residualOnly))
        assertEquals(emptySet(), acceptAllSuggestions(residualOnly).overridden)
    }

    @Test
    fun `偏离检测与 ComicInfo 变更计数区分输出字段`() {
        val base = sampleVolume()
        assertFalse(hasAnyDeviatedSuggestion(base))
        assertEquals(0, changedComicInfoFieldCount(base))

        val outputDirOnly = setMetaValue(base, MetaField.OutputDir, MetaValue.Text("其他目录"))
        assertTrue(hasAnyDeviatedSuggestion(outputDirOnly))
        assertEquals(0, changedComicInfoFieldCount(outputDirOnly))

        val cbzNameOnly = setMetaValue(base, MetaField.CbzName, MetaValue.Text("other.cbz"))
        assertTrue(hasAnyDeviatedSuggestion(cbzNameOnly))
        assertEquals(0, changedComicInfoFieldCount(cbzNameOnly))

        val threeComicInfo = base
            .let { setMetaValue(it, MetaField.Title, MetaValue.Text("新标题")) }
            .let { setMetaValue(it, MetaField.Volume, MetaValue.Number(null)) }
            .let { setMetaValue(it, MetaField.Language, MetaValue.Language(LangChoice.Ja)) }
        assertTrue(hasAnyDeviatedSuggestion(threeComicInfo))
        assertEquals(3, changedComicInfoFieldCount(threeComicInfo))

        val revertedTitle = setMetaValue(threeComicInfo, MetaField.Title, MetaValue.Text("建议标题"))
        assertEquals(2, changedComicInfoFieldCount(revertedTitle))
    }

    @Test
    fun `目录建议检测覆盖三项任一有效值并忽略 null 与空串`() {
        val empty = sampleVolume(
            dirTitleSug = Suggestion(null, ""),
            dirSeriesSug = Suggestion(null, ""),
            dirWriterSug = Suggestion(null, ""),
        )
        assertFalse(hasAnyDirSuggestion(empty))

        val blanks = sampleVolume(
            dirTitleSug = Suggestion("", "目录名"),
            dirSeriesSug = Suggestion("", "目录名"),
            dirWriterSug = Suggestion("", "目录名"),
        )
        assertFalse(hasAnyDirSuggestion(blanks))

        assertTrue(hasAnyDirSuggestion(blanks.copy(dirTitleSug = Suggestion("标题", "目录名"))))
        assertTrue(hasAnyDirSuggestion(blanks.copy(dirSeriesSug = Suggestion("系列", "目录名"))))
        assertTrue(hasAnyDirSuggestion(blanks.copy(dirWriterSug = Suggestion("作者", "目录名"))))
    }

    @Test
    fun `可交付到文件夹对普通目录为真对归档为假`() {
        val folder = ImageCollection(
            id = "col-1",
            name = "Demo",
            rootDirName = "Demo",
            images = listOf(imageItem("i1", "001")),
        )
        val cbz = ImageCollection(
            id = "book.cbz",
            name = "book",
            rootDirName = "book",
            images = emptyList(),
            packedCbz = cbzItem("book.cbz"),
        )
        val zip = ImageCollection(
            id = "raw.zip",
            name = "raw",
            rootDirName = "raw",
            images = emptyList(),
            sourceZip = zipItem("raw.zip"),
        )
        assertTrue(canDeliverToFolder(folder))
        assertFalse(canDeliverToFolder(cbz))
        assertFalse(canDeliverToFolder(zip))
    }

    @Test
    fun `文件夹交付摘要满足改名未变冲突不变式并尊重页序`() {
        val imgUnchanged = imageItem("i1", "Demo_001", "jpg")
        val imgRename = imageItem("i2", "raw2", "PNG")
        val imgDupA = imageItem("i3", "raw3", "jpg")
        val imgDupB = imageItem("i4", "raw4", "jpg")
        val folder = ImageCollection(
            id = "col-1",
            name = "Demo",
            rootDirName = "Demo",
            images = listOf(imgUnchanged, imgRename, imgDupA, imgDupB),
        )
        val namingState = NamingState(
            scheme = NamingScheme(rootDirName = "Demo"),
            overrides = mapOf(
                imgDupA.id to "dup.jpg",
                imgDupB.id to "dup.jpg",
            ),
        )
        val summary = summarizeFolderDelivery(
            collection = folder,
            order = pageOrderOf(folder.images),
            namingState = namingState,
            rootPath = "漫画工作区",
        )
        assertEquals(
            FolderDeliverySummary(
                targetWorkspaceName = "漫画工作区",
                totalCount = 4,
                renameCount = 1,
                conflictOrSkipCount = 2,
                unchangedCount = 1,
                isArchiveUnsupported = false,
            ),
            summary,
        )
        assertEquals(
            summary.totalCount,
            summary.renameCount + summary.unchangedCount + summary.conflictOrSkipCount,
        )

        // 调换前两张页序后，原本无需改名的 Demo_001.jpg 会排到第 2 位而需要改名，验证 order 确实被使用
        val swappedOrder = moveItemTo(pageOrderOf(folder.images), imgRename.id, 0)
        val swappedSummary = summarizeFolderDelivery(folder, swappedOrder, namingState, "漫画工作区")
        assertEquals(
            FolderDeliverySummary(
                targetWorkspaceName = "漫画工作区",
                totalCount = 4,
                renameCount = 2,
                conflictOrSkipCount = 2,
                unchangedCount = 0,
                isArchiveUnsupported = false,
            ),
            swappedSummary,
        )
        assertEquals(
            swappedSummary.totalCount,
            swappedSummary.renameCount + swappedSummary.unchangedCount + swappedSummary.conflictOrSkipCount,
        )

        // 非法字符覆盖（sanitize = false）同样计入 conflictOrSkipCount
        val illegalSummary = summarizeFolderDelivery(
            collection = folder.copy(images = listOf(imgUnchanged)),
            order = pageOrderOf(listOf(imgUnchanged)),
            namingState = NamingState(
                scheme = NamingScheme(rootDirName = "Demo", sanitize = false),
                overrides = mapOf(imgUnchanged.id to "bad:name.jpg"),
            ),
            rootPath = "漫画工作区",
        )
        assertEquals(1, illegalSummary.totalCount)
        assertEquals(1, illegalSummary.conflictOrSkipCount)
        assertEquals(0, illegalSummary.renameCount)
        assertEquals(0, illegalSummary.unchangedCount)
    }

    @Test
    fun `文件夹交付摘要拦截 CBZ 与 ZIP 归档`() {
        val cbz = ImageCollection(
            id = "book.cbz",
            name = "book",
            rootDirName = "book",
            images = emptyList(),
            packedCbz = cbzItem("book.cbz"),
        )
        val zip = ImageCollection(
            id = "raw.zip",
            name = "raw",
            rootDirName = "raw",
            images = emptyList(),
            sourceZip = zipItem("raw.zip"),
        )
        val namingState = NamingState(scheme = NamingScheme(rootDirName = "book"))
        val expected = FolderDeliverySummary(
            targetWorkspaceName = "测试库",
            totalCount = 0,
            renameCount = 0,
            conflictOrSkipCount = 0,
            unchangedCount = 0,
            isArchiveUnsupported = true,
        )
        assertEquals(expected, summarizeFolderDelivery(cbz, pageOrderOf(emptyList()), namingState, "测试库"))
        assertEquals(expected, summarizeFolderDelivery(zip, pageOrderOf(emptyList()), namingState, "测试库"))
    }

    @Test
    fun `CBZ 交付摘要拼接路径并反映页数变更冲突与归档标记`() {
        val folder = ImageCollection(
            id = "col-1",
            name = "Demo",
            rootDirName = "Demo",
            images = listOf(imageItem("p1", "001"), imageItem("p2", "002")),
        )
        val baseVol = sampleVolume(
            pages = folder.images,
            outputDirSug = "系列A",
            outputExists = true,
        )
        val emptyDirVol = setMetaValue(baseVol, MetaField.OutputDir, MetaValue.Text(""))
        assertEquals(baseVol.cbzFileName, summarizeCbzDelivery(folder, emptyDirVol).outputPath)

        val rootSlashVol = setMetaValue(baseVol, MetaField.OutputDir, MetaValue.Text("/"))
        assertEquals(baseVol.cbzFileName, summarizeCbzDelivery(folder, rootSlashVol).outputPath)

        val trailingSlashVol = setMetaValue(baseVol, MetaField.OutputDir, MetaValue.Text("系列A///"))
        val folderSummary = summarizeCbzDelivery(folder, trailingSlashVol)
        assertEquals("系列A/${baseVol.cbzFileName}", folderSummary.outputPath)
        assertEquals(2, folderSummary.pageCount)
        assertEquals(0, folderSummary.changedMetaFieldCount)
        assertEquals(0, folderSummary.pendingIssueCount)
        assertTrue(folderSummary.hasOutputConflict)
        assertFalse(folderSummary.isArchiveSource)

        // probedSource.pageCount 优先于 volume.pageCount；null 时回退到 volume.pageCount
        val probed = ProbedSource(
            collectionId = folder.id,
            sourceKind = ProbedSourceKind.Zip,
            role = ProbedRole.Collection,
            entries = emptyList(),
            coverItem = null,
            pageCount = 12,
            hasComicInfo = false,
            probeFailed = false,
        )
        val failedProbe = probed.copy(pageCount = null, probeFailed = true)
        val zip = ImageCollection(
            id = "raw.zip",
            name = "raw",
            rootDirName = "raw",
            images = emptyList(),
            sourceZip = zipItem("raw.zip"),
        )
        val dirtyVol = baseVol
            .copy(outputExists = false)
            .let { setMetaValue(it, MetaField.Title, MetaValue.Text("")) }
            .let { setMetaValue(it, MetaField.Writer, MetaValue.Text(" ")) }
            .let { setMetaValue(it, MetaField.Volume, MetaValue.Number(null)) }
            .let { setMetaValue(it, MetaField.Language, MetaValue.Language(LangChoice.Zh)) }
            .let { setMetaValue(it, MetaField.OutputDir, MetaValue.Text("输出目录/")) }

        val zipSummary = summarizeCbzDelivery(zip, dirtyVol, probedSource = probed)
        assertEquals(
            CbzDeliverySummary(
                outputPath = "输出目录/${dirtyVol.cbzFileName}",
                pageCount = 12,
                changedMetaFieldCount = 4,
                pendingIssueCount = 3,
                hasOutputConflict = false,
                isArchiveSource = true,
            ),
            zipSummary,
        )
        assertEquals(2, summarizeCbzDelivery(zip, dirtyVol, probedSource = failedProbe).pageCount)
    }

    @Test
    fun `交付摘要各字段与单字段偏离边界精准反映输入`() {
        val folder = ImageCollection("col-f", "Demo", "Demo", listOf(imageItem("p1", "001")))
        val cbz = ImageCollection("col-c", "Book", "Book", emptyList(), packedCbz = cbzItem("col-c"))
        val folderSummary = summarizeFolderDelivery(folder, pageOrderOf(folder.images), NamingState(NamingScheme(rootDirName = "Demo")), "MyWS")
        assertEquals("MyWS", folderSummary.targetWorkspaceName)
        assertFalse(folderSummary.isArchiveUnsupported)
        val cbzFolderSummary = summarizeFolderDelivery(cbz, pageOrderOf(emptyList()), NamingState(NamingScheme(rootDirName = "Book")), "MyWS")
        assertTrue(cbzFolderSummary.isArchiveUnsupported)

        val vol = sampleVolume(pages = folder.images, outputExists = false)
        val unchangedSummary = summarizeCbzDelivery(folder, vol)
        assertEquals(0, unchangedSummary.changedMetaFieldCount)
        assertEquals(0, unchangedSummary.pendingIssueCount)
        assertFalse(unchangedSummary.hasOutputConflict)
        assertFalse(unchangedSummary.isArchiveSource)

        val deviatedSeries = setMetaValue(vol, MetaField.Series, MetaValue.Text("新系列"))
        assertTrue(hasAnyDeviatedSuggestion(deviatedSeries))
        assertEquals(1, changedComicInfoFieldCount(deviatedSeries))
        val cbzSummary = summarizeCbzDelivery(cbz, deviatedSeries.copy(outputExists = true))
        assertEquals(1, cbzSummary.changedMetaFieldCount)
        assertTrue(cbzSummary.hasOutputConflict)
        assertTrue(cbzSummary.isArchiveSource)
    }

    @Test
    fun `archive CBZ delivery summary uses edited pageCount instead of stale probedSource`() {
        val orig = (1..21).map { imageItem("orig-$it", it.toString().padStart(3, '0'), collectionId = "arch-cbz") }
        val added = (22..23).map { imageItem("add-$it", it.toString().padStart(3, '0'), collectionId = "arch-cbz") }
        val cbz = ImageCollection(
            id = "arch-cbz",
            name = "Book",
            rootDirName = "Book",
            images = emptyList(),
            packedCbz = cbzItem("arch-cbz"),
        )
        val probed = ProbedSource(
            collectionId = cbz.id,
            sourceKind = ProbedSourceKind.Cbz,
            role = ProbedRole.Collection,
            entries = orig,
            coverItem = orig.first(),
            pageCount = 21,
            hasComicInfo = true,
            probeFailed = false,
        )
        val baseVolume = sampleVolume(pages = emptyList()).copy(packedPageCount = 21, included = false)
        val draft = applyAddPages(initialBookEditDraft(orig), added, AddPagePlacement.AtEnd)
        val editedVolume = applyBookEditToVolume(baseVolume, draft)

        val summary = summarizeCbzDelivery(cbz, editedVolume, probedSource = probed, hasBookEdits = true)

        assertEquals(23, editedVolume.pageCount)
        assertEquals(23, summary.pageCount, "改书新增 2 页后交付摘要页数应为 23，而非陈旧的 probedSource.pageCount=21")
    }

    @Test
    fun `editing cbzFileName refreshes outputExists against existingOutputNames snapshot`() {
        val base = sampleVolume(outputExists = true).copy(
            cbzFileName = "Vol_01.cbz",
            existingOutputNames = setOf("Vol_01.cbz"),
        )
        val renamed = setMetaValue(base, MetaField.CbzName, MetaValue.Text("998877.cbz"))
        assertFalse(renamed.outputExists)
        val clashAgain = setMetaValue(renamed, MetaField.CbzName, MetaValue.Text("vol_01.cbz"))
        assertTrue(clashAgain.outputExists)
    }
}
