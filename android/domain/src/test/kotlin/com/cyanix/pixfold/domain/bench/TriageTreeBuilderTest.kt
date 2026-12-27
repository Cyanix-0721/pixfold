package com.cyanix.pixfold.domain.bench

import com.cyanix.pixfold.domain.model.ImageCollection
import com.cyanix.pixfold.domain.model.SourceItem
import com.cyanix.pixfold.domain.source.ProbedRole
import com.cyanix.pixfold.domain.source.ProbedSource
import com.cyanix.pixfold.domain.source.ProbedSourceKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TriageTreeBuilderTest {

    private fun image(collectionId: String, name: String, seed: Int = 0): SourceItem = SourceItem(
        id = "content://doc/$collectionId/$name",
        collectionId = collectionId,
        dir = "",
        baseName = name.substringBeforeLast('.'),
        ext = name.substringAfterLast('.', "jpg"),
        sizeBytes = 1024L,
        modifiedEpochMillis = 0L,
        createdEpochMillis = null,
        seed = seed,
        uri = "content://doc/$collectionId/$name",
    )

    private fun folder(
        id: String,
        imageNames: List<String>,
        seriesKey: String = "",
        seriesName: String = if (seriesKey.isEmpty()) "" else seriesKey.substringAfterLast('/'),
        name: String = id.substringAfterLast('/').ifEmpty { id },
    ): ImageCollection = ImageCollection(
        id = id,
        name = name,
        rootDirName = name,
        images = imageNames.map { image(id, it) },
        seriesKey = seriesKey,
        seriesName = seriesName,
    )

    private fun packedCbz(
        id: String,
        stem: String,
        seriesKey: String = "",
        seriesName: String = if (seriesKey.isEmpty()) "" else seriesKey.substringAfterLast('/'),
    ): ImageCollection = ImageCollection(
        id = id,
        name = stem,
        rootDirName = stem,
        images = emptyList(),
        seriesKey = seriesKey,
        seriesName = seriesName,
        packedCbz = SourceItem(
            id = "content://doc/$id",
            collectionId = id,
            dir = seriesKey,
            baseName = stem,
            ext = "cbz",
            sizeBytes = 2048L,
            modifiedEpochMillis = 0L,
            createdEpochMillis = null,
            seed = 0,
            uri = "content://doc/$id",
        ),
    )

    private fun zipArchive(
        id: String,
        stem: String,
        seriesKey: String = "",
        seriesName: String = if (seriesKey.isEmpty()) "" else seriesKey.substringAfterLast('/'),
    ): ImageCollection = ImageCollection(
        id = id,
        name = stem,
        rootDirName = stem,
        images = emptyList(),
        seriesKey = seriesKey,
        seriesName = seriesName,
        sourceZip = SourceItem(
            id = "content://doc/$id",
            collectionId = id,
            dir = seriesKey,
            baseName = stem,
            ext = "zip",
            sizeBytes = 4096L,
            modifiedEpochMillis = 0L,
            createdEpochMillis = null,
            seed = 1,
            uri = "content://doc/$id",
        ),
    )

    // ---- buildTriageCandidates: ByDirectory ----

    @Test
    fun `空集合列表生成空候选`() {
        assertEquals(emptyList(), buildTriageCandidates(emptyList(), TriageGroupingMode.ByDirectory))
        assertEquals(emptyList(), buildTriageCandidates(emptyList(), TriageGroupingMode.ByFilenamePrefix))
    }

    @Test
    fun `按目录分组将同一 seriesKey 的未打包目录合为 Series 并统计卷数与图数`() {
        val collections = listOf(
            folder("作品A/第01卷", listOf("01.jpg", "02.jpg"), seriesKey = "作品A"),
            folder("作品A/第02卷", listOf("01.jpg", "02.jpg", "03.jpg"), seriesKey = "作品A"),
        )
        val candidates = buildTriageCandidates(collections, TriageGroupingMode.ByDirectory)
        assertEquals(1, candidates.size)
        val series = candidates.single()
        assertEquals(CandidateKind.Series, series.kind)
        assertEquals("作品A", series.displayName)
        assertEquals("", series.parentPath)
        assertEquals(listOf("作品A/第01卷", "作品A/第02卷"), series.collectionIds)
        assertEquals(2, series.volumeCount)
        assertEquals(5, series.imageCount)
        assertTrue(series.isHighConfidence)
        assertEquals(CandidateDisposition.Unconfirmed, series.disposition)
        assertEquals(collections[0].images.first(), series.coverItem)
        assertFalse(series.isManualOverride)
    }

    @Test
    fun `按目录分组保留单卷 seriesKey 为 Series 且嵌套路径原样保留 parentPath`() {
        val collections = listOf(
            folder("作者A/作品B/第01卷", listOf("01.jpg"), seriesKey = "作者A/作品B"),
            folder("作者A/散图目录", listOf("a.jpg", "b.jpg"), seriesKey = "作者A"),
        )
        val candidates = buildTriageCandidates(collections, TriageGroupingMode.ByDirectory)
        assertEquals(2, candidates.size)
        val nested = candidates[0]
        assertEquals(CandidateKind.Series, nested.kind)
        assertEquals("作品B", nested.displayName)
        assertEquals("作者A", nested.parentPath)
        assertEquals(1, nested.volumeCount)
        assertEquals(1, nested.imageCount)
        assertTrue(nested.isHighConfidence)

        val singleInAuthor = candidates[1]
        assertEquals(CandidateKind.Series, singleInAuthor.kind)
        assertEquals("作者A", singleInAuthor.displayName)
        assertEquals("", singleInAuthor.parentPath)
    }

    @Test
    fun `按目录分组将根级散图标为 LooseImages 将已打包 CBZ 标为 PackedCbz 且封面为空`() {
        val collections = listOf(
            folder("download-2024-10", listOf("01.jpg", "02.jpg")),
            packedCbz("single.cbz", "single"),
            packedCbz("作者A/book.cbz", "book", seriesKey = "作者A"),
        )
        val candidates = buildTriageCandidates(collections, TriageGroupingMode.ByDirectory)
        assertEquals(3, candidates.size)

        val loose = candidates[0]
        assertEquals(CandidateKind.LooseImages, loose.kind)
        assertEquals("download-2024-10", loose.displayName)
        assertEquals("", loose.parentPath)
        assertEquals(2, loose.imageCount)
        assertEquals(collections[0].images.first(), loose.coverItem)
        assertTrue(loose.isHighConfidence)

        val rootCbz = candidates[1]
        assertEquals(CandidateKind.PackedCbz, rootCbz.kind)
        assertEquals("single", rootCbz.displayName)
        assertEquals("", rootCbz.parentPath)
        assertNull(rootCbz.coverItem)
        assertTrue(rootCbz.isHighConfidence)

        val nestedCbz = candidates[2]
        assertEquals(CandidateKind.PackedCbz, nestedCbz.kind)
        assertEquals("book", nestedCbz.displayName)
        assertEquals("作者A", nestedCbz.parentPath)
        assertNull(nestedCbz.coverItem)
        assertTrue(nestedCbz.isHighConfidence)
    }

    @Test
    fun `空未打包目录与过深嵌套标为 Pending 且非高置信`() {
        val collections = listOf(
            folder("emptyDir", emptyList()),
            folder("a/b/c/vol1", listOf("01.jpg"), seriesKey = "a/b/c"),
        )
        val candidates = buildTriageCandidates(collections, TriageGroupingMode.ByDirectory)
        assertEquals(2, candidates.size)
        assertEquals(CandidateKind.Pending, candidates[0].kind)
        assertFalse(candidates[0].isHighConfidence)
        assertNull(candidates[0].coverItem)
        assertEquals(CandidateKind.Pending, candidates[1].kind)
        assertFalse(candidates[1].isHighConfidence)
        assertEquals("a/b", candidates[1].parentPath)
    }

    @Test
    fun `系列封面取第一个有图成员的首张`() {
        val collections = listOf(
            folder("S/vol1", emptyList(), seriesKey = "S"),
            folder("S/vol2", listOf("p1.jpg", "p2.jpg"), seriesKey = "S"),
        )
        val candidate = buildTriageCandidates(collections, TriageGroupingMode.ByDirectory).single()
        assertEquals(collections[1].images.first(), candidate.coverItem)
    }

    // ---- buildTriageCandidates: ByFilenamePrefix ----

    @Test
    fun `按文件名前缀分组将同前缀未打包集合合并为 Series 并保留已打包 CBZ`() {
        val collections = listOf(
            folder("[Author] Hero_01", listOf("01.jpg")),
            folder("[Author] Hero_02", listOf("01.jpg", "02.jpg")),
            folder("solo", listOf("a.jpg")),
            folder("x_01", listOf("1.jpg")),
            folder("x_02", listOf("2.jpg")),
            packedCbz("packed.cbz", "packed"),
        )
        val candidates = buildTriageCandidates(collections, TriageGroupingMode.ByFilenamePrefix)

        val hero = candidates.single { it.displayName == "Hero" }
        assertEquals(CandidateKind.Series, hero.kind)
        assertEquals(listOf("[Author] Hero_01", "[Author] Hero_02"), hero.collectionIds)
        assertEquals(2, hero.volumeCount)
        assertEquals(3, hero.imageCount)
        assertTrue(hero.isHighConfidence)

        val solo = candidates.single { it.displayName == "solo" }
        assertEquals(CandidateKind.LooseImages, solo.kind)
        assertEquals(1, solo.imageCount)
        assertEquals(collections[2].images.first(), solo.coverItem)
        assertTrue(solo.isHighConfidence)

        // 前缀长度 < 2（"x"）不聚合，各自保持单组散图并保留图数与封面
        val shortPrefixCandidates = candidates.filter { it.collectionIds.singleOrNull()?.startsWith("x_") == true }
        assertEquals(2, shortPrefixCandidates.size)
        assertTrue(shortPrefixCandidates.all { it.kind == CandidateKind.LooseImages && it.imageCount == 1 && it.coverItem != null })

        val cbz = candidates.single { it.collectionIds == listOf("packed.cbz") }
        assertEquals(CandidateKind.PackedCbz, cbz.kind)
        assertNull(cbz.coverItem)
    }

    @Test
    fun `按文件名前缀分组支持横线和空格分隔以及图片共同前缀兜底`() {
        val collections = listOf(
            folder("alpha-01", listOf("01.jpg")),
            folder("alpha-02", listOf("02.jpg")),
            folder("beta 01", listOf("01.jpg")),
            folder("beta 02", listOf("02.jpg")),
            folder("dir1", listOf("gamma_01.jpg", "gamma_02.jpg")),
            folder("dir2", listOf("gamma_03.jpg", "gamma_04.jpg")),
        )
        val candidates = buildTriageCandidates(collections, TriageGroupingMode.ByFilenamePrefix)
        assertEquals(3, candidates.size)
        assertEquals(listOf("alpha", "beta", "gamma"), candidates.map { it.displayName })
        assertTrue(candidates.all { it.kind == CandidateKind.Series && it.volumeCount == 2 })
    }

    // ---- buildTriageTree ----

    @Test
    fun `目录树按 parentPath 分层缩进并汇总子树图片数子目录数与候选数`() {
        val c1 = TriageCandidate(
            id = "c1",
            displayName = "作品B",
            parentPath = "作者A/连载",
            kind = CandidateKind.Series,
            collectionIds = listOf("作者A/连载/作品B/1"),
            imageCount = 10,
            volumeCount = 1,
            isHighConfidence = true,
        )
        val c2 = TriageCandidate(
            id = "c2",
            displayName = "作品C",
            parentPath = "作者A",
            kind = CandidateKind.Series,
            collectionIds = listOf("作者A/作品C/1"),
            imageCount = 20,
            volumeCount = 1,
            isHighConfidence = true,
        )
        val c3 = TriageCandidate(
            id = "c3",
            displayName = "散图1",
            parentPath = "",
            kind = CandidateKind.LooseImages,
            collectionIds = listOf("散图1"),
            imageCount = 5,
            volumeCount = 1,
            isHighConfidence = true,
        )

        // 仅展开顶层 作者A，不展开 作者A/连载
        val nodes = buildTriageTree(listOf(c1, c2, c3), expandedFolders = setOf("作者A"))
        assertEquals(4, nodes.size)

        val authorHeader = nodes[0] as TriageTreeNode.FolderHeader
        assertEquals("作者A", authorHeader.path)
        assertEquals("作者A", authorHeader.name)
        assertEquals(0, authorHeader.depth)
        assertEquals(30, authorHeader.imageCount)
        assertEquals(1, authorHeader.subDirCount)
        assertEquals(2, authorHeader.candidateCount)
        assertTrue(authorHeader.isExpanded)

        val subHeader = nodes[1] as TriageTreeNode.FolderHeader
        assertEquals("作者A/连载", subHeader.path)
        assertEquals("连载", subHeader.name)
        assertEquals(1, subHeader.depth)
        assertEquals(10, subHeader.imageCount)
        assertEquals(0, subHeader.subDirCount)
        assertEquals(1, subHeader.candidateCount)
        assertFalse(subHeader.isExpanded)

        val rowC2 = nodes[2] as TriageTreeNode.CandidateRow
        assertEquals("c2", rowC2.candidate.id)
        assertEquals(1, rowC2.depth)

        val rowC3 = nodes[3] as TriageTreeNode.CandidateRow
        assertEquals("c3", rowC3.candidate.id)
        assertEquals(0, rowC3.depth)
    }

    @Test
    fun `目录树默认隐藏已忽略候选并支持 showIgnored 显式展示`() {
        val active = TriageCandidate("a", "A", "", CandidateKind.LooseImages, listOf("a"), 3, 1, true)
        val ignored = TriageCandidate(
            "b", "B", "", CandidateKind.LooseImages, listOf("b"), 4, 1, true,
            disposition = CandidateDisposition.Ignored,
        )

        assertEquals(listOf(active), filterActiveCandidates(listOf(active, ignored)))
        assertEquals(1, buildTriageTree(listOf(active, ignored), emptySet()).size)
        assertEquals(2, buildTriageTree(listOf(active, ignored), emptySet(), showIgnored = true).size)
    }

    // ---- computeBenchSummary ----

    @Test
    fun `摘要统计目录数图数嵌套警告已打包数顶层目录未确认与已确认集合数`() {
        val collections = listOf(
            folder("作者A/作品B/第01卷", listOf("1.jpg", "2.jpg"), seriesKey = "作者A/作品B"),
            folder("作者A/作品B/第02卷", listOf("1.jpg"), seriesKey = "作者A/作品B"),
            folder("独立散图", listOf("x.jpg")),
            packedCbz("作者A/旧本.cbz", "旧本", seriesKey = "作者A"),
            packedCbz("根包.cbz", "根包"),
        )
        val initial = buildInitialBenchState("ws-1", collections)
        val confirmedId = initial.candidates.first { it.kind == CandidateKind.Series }.id
        val state = confirmCandidate(initial, confirmedId)
        val summary = computeBenchSummary(collections, state)

        // 目录集合：作者A, 作者A/作品B, 作者A/作品B/第01卷, 作者A/作品B/第02卷, 独立散图 = 5
        assertEquals(5, summary.totalDirCount)
        assertEquals(4, summary.totalImageCount)
        assertEquals(1, summary.nestedWarningCount)
        assertEquals(2, summary.packedCbzCount)
        // 顶层文件夹：作者A, 独立散图 = 2（根包.cbz 是文件不计目录）
        assertEquals(2, summary.topLevelFolderCount)
        assertEquals(3, summary.unconfirmedCount)
        assertEquals(2, summary.confirmedCollectionCount)
        assertEquals(0, summary.zipArchiveCount)
    }

    @Test
    fun `按目录与按前缀分组均识别 ZipArchive 且 zipArchiveCount 不与 packedCbzCount 重复`() {
        val collections = listOf(
            folder("作者A/作品B/第01卷", listOf("1.jpg"), seriesKey = "作者A/作品B"),
            zipArchive("作者A/压缩包1.zip", "压缩包1", seriesKey = "作者A"),
            zipArchive("根包.zip", "根包"),
            packedCbz("旧书.cbz", "旧书"),
        )

        val byDir = buildTriageCandidates(collections, TriageGroupingMode.ByDirectory)
        val dirZips = byDir.filter { it.kind == CandidateKind.ZipArchive }
        assertEquals(listOf("作者A/压缩包1.zip", "根包.zip"), dirZips.flatMap { it.collectionIds })
        assertTrue(dirZips.all { it.isHighConfidence && it.coverItem == null && it.imageCount == 0 })
        assertEquals("作者A", dirZips[0].parentPath)
        assertEquals("", dirZips[1].parentPath)

        val byPrefix = buildTriageCandidates(collections, TriageGroupingMode.ByFilenamePrefix)
        val pfxZips = byPrefix.filter { it.kind == CandidateKind.ZipArchive }
        assertEquals(listOf("作者A/压缩包1.zip", "根包.zip"), pfxZips.flatMap { it.collectionIds })
        assertTrue(pfxZips.all { it.isHighConfidence && it.coverItem == null && it.imageCount == 0 })

        val state = buildInitialBenchState("ws-zip", collections)
        val summary = computeBenchSummary(collections, state)
        assertEquals(1, summary.packedCbzCount)
        assertEquals(2, summary.zipArchiveCount)
        // 根包.zip 与 旧书.cbz 都是文件，不计入目录数或顶层目录数
        assertEquals(3, summary.totalDirCount)
        assertEquals(1, summary.topLevelFolderCount)
    }

    @Test
    fun `computeBenchSummary 与 buildTriageTree 在传入 probedByCollectionId 时计入已探测归档页数`() {
        val folderCol = folder("作者A/作品B/第01卷", listOf("1.jpg", "2.jpg"), seriesKey = "作者A/作品B")
        val zipCol = zipArchive("作者A/压缩包1.zip", "压缩包1", seriesKey = "作者A")
        val cbzCol = packedCbz("根包.cbz", "根包")
        val collections = listOf(folderCol, zipCol, cbzCol)

        val probedMap = mapOf(
            zipCol.id to ProbedSource(
                collectionId = zipCol.id,
                sourceKind = ProbedSourceKind.Zip,
                role = ProbedRole.Collection,
                entries = emptyList(),
                coverItem = null,
                pageCount = 12,
                hasComicInfo = false,
                probeFailed = false,
            ),
            cbzCol.id to ProbedSource(
                collectionId = cbzCol.id,
                sourceKind = ProbedSourceKind.Cbz,
                role = ProbedRole.Collection,
                entries = emptyList(),
                coverItem = null,
                pageCount = 24,
                hasComicInfo = true,
                probeFailed = false,
            ),
        )

        val state = buildInitialBenchState("ws-probed-summary", collections)
        // 未传 probedByCollectionId 时保持原有仅统计非归档图片的行为
        assertEquals(2, computeBenchSummary(collections, state).totalImageCount)
        val rawAuthorHeader = buildTriageTree(state.candidates, emptySet())
            .filterIsInstance<TriageTreeNode.FolderHeader>()
            .single { it.path == "作者A" }
        assertEquals(2, rawAuthorHeader.imageCount)

        // 传入 probedByCollectionId 后计入已探测归档页数：2 + 12 + 24 = 38；作者A 子树：2 + 12 = 14
        val summaryWithProbed = computeBenchSummary(collections, state, probedMap)
        assertEquals(38, summaryWithProbed.totalImageCount)
        val probedAuthorHeader = buildTriageTree(
            candidates = state.candidates,
            expandedFolders = emptySet(),
            probedByCollectionId = probedMap,
        ).filterIsInstance<TriageTreeNode.FolderHeader>().single { it.path == "作者A" }
        assertEquals(14, probedAuthorHeader.imageCount)
    }

    @Test
    fun `按前缀分组处理空目录 混合大小写前缀 无共同图片前缀以及空候选树`() {
        assertTrue(buildTriageTree(emptyList(), emptySet()).isEmpty())
        val collections = listOf(
            folder("emptyDir", emptyList()),
            folder("Mixed_01", listOf("01.jpg")),
            folder("mixed_02", listOf("02.jpg")),
            folder("boxA", listOf("foo_1.jpg", "bar_2.jpg")),
            folder("boxB", listOf("baz.jpg")),
            folder("singleImgPrefix", listOf("ab_01.jpg")),
        )
        val candidates = buildTriageCandidates(collections, TriageGroupingMode.ByFilenamePrefix)
        assertEquals(CandidateKind.Pending, candidates.first { it.collectionIds == listOf("emptyDir") }.kind)
        val mixedSeries = candidates.single { it.collectionIds == listOf("Mixed_01", "mixed_02") }
        assertEquals(CandidateKind.Series, mixedSeries.kind)
        assertEquals("Mixed", mixedSeries.displayName)
        assertEquals(CandidateKind.LooseImages, candidates.single { it.collectionIds == listOf("boxA") }.kind)
        assertEquals(CandidateKind.LooseImages, candidates.single { it.collectionIds == listOf("boxB") }.kind)
        // 单张图片满足长度 >= 2 前缀兜底
        val singleImg = candidates.single { it.collectionIds == listOf("singleImgPrefix") }
        assertEquals(CandidateKind.LooseImages, singleImg.kind)
        assertEquals("singleImgPrefix", singleImg.displayName)

        // 边界：前缀长度恰好等于 2（"ab"）必须能聚合成 Series；长度为 1（"a"）不得聚合
        val boundaryCols = listOf(
            folder("ab_01", listOf("1.jpg")),
            folder("ab_02", listOf("2.jpg")),
        )
        assertEquals(1, buildTriageCandidates(boundaryCols, TriageGroupingMode.ByFilenamePrefix).size)
        assertEquals(CandidateKind.Series, buildTriageCandidates(boundaryCols, TriageGroupingMode.ByFilenamePrefix).single().kind)
    }

    @Test
    fun `computeBenchSummary 在深层嵌套路径下累加祖先目录且忽略已忽略项`() {
        val collections = listOf(
            folder("root/mid/leaf/vol1", listOf("1.jpg"), seriesKey = "root/mid/leaf"),
            folder("root/solo", listOf("2.jpg"), seriesKey = "root"),
        )
        var state = buildInitialBenchState("ws-deep", collections)
        // 忽略其中一条候选：unconfirmedCount 与 confirmedCollectionCount 都不计忽略项
        val firstId = state.candidates.first().id
        state = ignoreCandidate(state, firstId)
        val summary = computeBenchSummary(collections, state)
        // 祖先目录: root, root/mid, root/mid/leaf, root/mid/leaf/vol1, root/solo = 5
        assertEquals(5, summary.totalDirCount)
        assertEquals(1, summary.topLevelFolderCount)
        assertEquals(1, summary.unconfirmedCount)
        assertEquals(0, summary.confirmedCollectionCount)
        assertEquals(1, summary.nestedWarningCount)
    }
}
