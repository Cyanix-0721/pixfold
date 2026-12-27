package com.cyanix.pixfold.domain.bench

import com.cyanix.pixfold.domain.comic.comicVolumeOf
import com.cyanix.pixfold.domain.model.ImageCollection
import com.cyanix.pixfold.domain.model.SourceItem
import com.cyanix.pixfold.domain.model.Suggestion
import com.cyanix.pixfold.domain.source.ProbedRole
import com.cyanix.pixfold.domain.source.ProbedSource
import com.cyanix.pixfold.domain.source.ProbedSourceKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WorkspaceBenchStateTest {

    private fun image(collectionId: String, name: String): SourceItem = SourceItem(
        id = "content://doc/$collectionId/$name",
        collectionId = collectionId,
        dir = "",
        baseName = name.substringBeforeLast('.'),
        ext = name.substringAfterLast('.', "jpg"),
        sizeBytes = 1024L,
        modifiedEpochMillis = 0L,
        createdEpochMillis = null,
        seed = 0,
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
    ): ImageCollection = ImageCollection(
        id = id,
        name = stem,
        rootDirName = stem,
        images = emptyList(),
        seriesKey = seriesKey,
        seriesName = if (seriesKey.isEmpty()) "" else seriesKey.substringAfterLast('/'),
        packedCbz = SourceItem(
            id = "content://doc/$id",
            collectionId = id,
            dir = seriesKey,
            baseName = stem,
            ext = "cbz",
            sizeBytes = 4096L,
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
    ): ImageCollection = ImageCollection(
        id = id,
        name = stem,
        rootDirName = stem,
        images = emptyList(),
        seriesKey = seriesKey,
        seriesName = if (seriesKey.isEmpty()) "" else seriesKey.substringAfterLast('/'),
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

    @Test
    fun `空集合初始状态进待整理且无候选`() {
        val state = buildInitialBenchState("ws-empty", emptyList())
        assertEquals("ws-empty", state.workspaceKey)
        assertEquals(BenchSection.Triage, state.section)
        assertEquals(TriageGroupingMode.ByDirectory, state.groupingMode)
        assertEquals(emptyList(), state.candidates)
        assertEquals(emptySet(), state.expandedFolders)
        assertEquals(0, state.nestedWarningCount)
    }

    @Test
    fun `非空集合默认展开顶层目录并记录嵌套警告数`() {
        val collections = listOf(
            folder("作者A/作品B/第01卷", listOf("01.jpg"), seriesKey = "作者A/作品B"),
            folder("散图", listOf("01.jpg")),
        )
        val state = buildInitialBenchState("ws-1", collections)
        assertEquals(BenchSection.Triage, state.section)
        assertEquals(setOf("作者A"), state.expandedFolders)
        assertEquals(1, state.nestedWarningCount)
    }

    @Test
    fun `全部非忽略候选确认后自动切至书架`() {
        val collections = listOf(
            folder("A/第01卷", listOf("01.jpg"), seriesKey = "A"),
            folder("B", listOf("01.jpg")),
            folder("ignored", listOf("01.jpg")),
        )
        var state = buildInitialBenchState("ws-1", collections)
        val idA = state.candidates[0].id
        val idB = state.candidates[1].id
        val idIgnored = state.candidates[2].id

        state = ignoreCandidate(state, idIgnored)
        assertEquals(BenchSection.Triage, state.section)

        state = confirmCandidate(state, idA)
        assertEquals(BenchSection.Triage, state.section)

        state = confirmCandidate(state, idB)
        assertEquals(BenchSection.Shelf, state.section)
    }

    @Test
    fun `批量确认高置信项存在低置信待定项时不自动切书架`() {
        val collections = listOf(
            folder("good", listOf("01.jpg")),
            folder("empty", emptyList()),
        )
        var state = buildInitialBenchState("ws-1", collections)
        state = confirmAllHighConfidence(state)
        assertEquals(BenchSection.Triage, state.section)
        assertEquals(CandidateDisposition.Confirmed, state.candidates[0].disposition)
        assertEquals(CandidateDisposition.Unconfirmed, state.candidates[1].disposition)
    }

    @Test
    fun `批量确认高置信项全部确认后自动切至书架`() {
        val collections = listOf(
            folder("good1", listOf("01.jpg")),
            folder("good2", listOf("02.jpg")),
        )
        val state = confirmAllHighConfidence(buildInitialBenchState("ws-1", collections))
        assertEquals(BenchSection.Shelf, state.section)
        assertTrue(state.candidates.all { it.disposition == CandidateDisposition.Confirmed })
    }

    @Test
    fun `切换分组模式只重分未确认且非手工覆盖的候选`() {
        val collections = listOf(
            folder("foo_01", listOf("01.jpg")),
            folder("foo_02", listOf("02.jpg")),
            folder("bar_01", listOf("01.jpg")),
            folder("bar_02", listOf("02.jpg")),
        )
        var state = buildInitialBenchState("ws-1", collections)
        val confirmedId = state.candidates.first { it.collectionIds == listOf("foo_01") }.id
        val ignoredId = state.candidates.first { it.collectionIds == listOf("foo_02") }.id
        state = confirmCandidate(state, confirmedId)
        state = ignoreCandidate(state, ignoredId)

        state = switchGroupingMode(state, collections, TriageGroupingMode.ByFilenamePrefix)
        assertEquals(TriageGroupingMode.ByFilenamePrefix, state.groupingMode)
        assertEquals(CandidateDisposition.Confirmed, state.candidates.single { it.id == confirmedId }.disposition)
        assertEquals(CandidateDisposition.Ignored, state.candidates.single { it.id == ignoredId }.disposition)

        val barGroup = state.candidates.single { it.displayName == "bar" }
        assertEquals(CandidateKind.Series, barGroup.kind)
        assertEquals(listOf("bar_01", "bar_02"), barGroup.collectionIds)
        assertEquals(CandidateDisposition.Unconfirmed, barGroup.disposition)
    }

    @Test
    fun `对账在 workspaceKey 变化时重置并在同键时保留确认忽略手工项与新增剔除`() {
        val col1 = folder("A/1", listOf("01.jpg"), seriesKey = "A")
        val col2 = folder("B", listOf("01.jpg"))
        val col3 = folder("C", listOf("01.jpg"))
        var state = buildInitialBenchState("ws-1", listOf(col1, col2, col3))
        state = markRecentCollection(state, col1.id)
        state = toggleFolderExpanded(state, "custom")
        state = confirmCandidate(state, state.candidates[0].id)
        state = ignoreCandidate(state, state.candidates[1].id)
        state = changeCandidateKind(state, state.candidates[2].id, CandidateKind.Series)

        val col4 = folder("D", listOf("01.jpg"))
        val reconciled = reconcileBenchState(state, "ws-1", listOf(col1, col3, col4))
        assertEquals(col1.id, reconciled.recentCollectionId)
        assertTrue("custom" in reconciled.expandedFolders)
        // col2 已消失，剔除；col1 保持 Confirmed；col3 保持手工覆盖 Series；col4 新增 Unconfirmed
        assertEquals(3, reconciled.candidates.size)
        assertTrue(reconciled.candidates.any { it.collectionIds == listOf(col1.id) && it.disposition == CandidateDisposition.Confirmed })
        assertTrue(reconciled.candidates.any { it.collectionIds == listOf(col3.id) && it.isManualOverride && it.kind == CandidateKind.Series })
        assertTrue(reconciled.candidates.any { it.collectionIds == listOf(col4.id) && it.disposition == CandidateDisposition.Unconfirmed })

        // workspaceKey 改变 → 重置
        val reset = reconcileBenchState(reconciled, "ws-2", listOf(col4))
        assertEquals("ws-2", reset.workspaceKey)
        assertEquals(BenchSection.Triage, reset.section)
        assertNull(reset.recentCollectionId)
        assertEquals(1, reset.candidates.size)
    }

    @Test
    fun `拆分与合并标记 isManualOverride 并重置为未确认`() {
        val collections = listOf(
            folder("S/第01卷", listOf("01.jpg"), seriesKey = "S"),
            folder("S/第02卷", listOf("01.jpg", "02.jpg"), seriesKey = "S"),
            folder("loose", listOf("x.jpg")),
        )
        var state = buildInitialBenchState("ws-1", collections)
        val seriesId = state.candidates.first { it.kind == CandidateKind.Series }.id
        state = confirmCandidate(state, seriesId)

        val split = splitCandidate(state, seriesId, collections)
        assertEquals(3, split.candidates.size)
        val splitParts = split.candidates.take(2)
        assertTrue(splitParts.all { it.isManualOverride && it.disposition == CandidateDisposition.Unconfirmed && it.volumeCount == 1 })
        assertEquals(listOf("S/第01卷"), splitParts[0].collectionIds)
        assertEquals(listOf("S/第02卷"), splitParts[1].collectionIds)

        val merged = mergeCandidates(split, setOf(splitParts[0].id, split.candidates[2].id), displayName = "自定义组")
        assertEquals(2, merged.candidates.size)
        val mergedItem = merged.candidates.single { it.displayName == "自定义组" }
        assertTrue(mergedItem.isManualOverride)
        assertEquals(CandidateDisposition.Unconfirmed, mergedItem.disposition)
        assertEquals(listOf("S/第01卷", "loose"), mergedItem.collectionIds)
        assertEquals(2, mergedItem.imageCount)
    }

    @Test
    fun `恢复候选与更改类型以及切换页签`() {
        val collections = listOf(folder("A", listOf("01.jpg")))
        var state = buildInitialBenchState("ws-1", collections)
        val id = state.candidates.single().id

        state = ignoreCandidate(state, id)
        assertEquals(CandidateDisposition.Ignored, state.candidates.single().disposition)
        state = restoreCandidate(state, id)
        assertEquals(CandidateDisposition.Unconfirmed, state.candidates.single().disposition)
        state = changeCandidateKind(state, id, CandidateKind.Pending)
        assertEquals(CandidateKind.Pending, state.candidates.single().kind)
        assertFalse(state.candidates.single().isHighConfidence)
        assertTrue(state.candidates.single().isManualOverride)
        state = switchSection(state, BenchSection.Shelf)
        assertEquals(BenchSection.Shelf, state.section)
    }

    @Test
    fun `书架投影仅含已确认项并正确处理封面覆盖卷号缺失待确认数与已打包 CBZ`() {
        val coverOverride = image("override", "custom.jpg")
        val volReady = folder("S/第01卷", listOf("01.jpg", "02.jpg"), seriesKey = "S")
        val volMissingNum = folder("S/外传", listOf("01.jpg"), seriesKey = "S")
        val volIssues = folder("S/第02卷", listOf("01.jpg"), seriesKey = "S")
        val loose = folder("散图", listOf("a.jpg"))
        val cbz = packedCbz("旧书.cbz", "旧书")
        val unconfirmed = folder("未确认", listOf("z.jpg"))
        val collections = listOf(volReady, volMissingNum, volIssues, loose, cbz, unconfirmed)

        var state = buildInitialBenchState("ws-1", collections)
        val seriesCand = state.candidates.first { it.kind == CandidateKind.Series }
        val looseCand = state.candidates.first { it.collectionIds == listOf("散图") }
        val cbzCand = state.candidates.first { it.collectionIds == listOf("旧书.cbz") }
        state = confirmCandidate(state, seriesCand.id)
        state = confirmCandidate(state, looseCand.id)
        state = confirmCandidate(state, cbzCand.id)

        val cvReady = comicVolumeOf(
            id = volReady.id,
            dirPath = volReady.id,
            pages = volReady.images,
            titleSug = Suggestion("第01卷", "test"),
            seriesSug = Suggestion("S", "test"),
            writerSug = Suggestion("作者", "test"),
            volumeSug = Suggestion(1, "test"),
            langSug = Suggestion(null, ""),
            outputDirSug = "S",
            outputExists = false,
        )
        val cvMissingNum = cvReady.copy(
            id = volMissingNum.id,
            dirPath = volMissingNum.id,
            pages = volMissingNum.images,
            volumeSug = Suggestion(null, ""),
            volume = null,
        )
        val cvTwoIssues = cvReady.copy(
            id = volIssues.id,
            dirPath = volIssues.id,
            pages = volIssues.images,
            writer = "",
            volume = null,
        )

        val groups = buildShelfGroups(
            state = state,
            collections = collections,
            volumeByCollectionId = mapOf(
                volReady.id to cvReady,
                volMissingNum.id to cvMissingNum,
                volIssues.id to cvTwoIssues,
            ),
            coverOverrideByCollectionId = mapOf(
                volReady.id to coverOverride,
                loose.id to null,
            ),
        )
        assertEquals(2, groups.size)

        val seriesGroup = groups[0]
        assertFalse(seriesGroup.isLooseGroup)
        assertEquals("S", seriesGroup.name)
        assertEquals(3, seriesGroup.cards.size)

        assertEquals(ShelfStatusKind.Ready, seriesGroup.cards[0].status)
        assertEquals("01", seriesGroup.cards[0].volumeMark)
        assertEquals(coverOverride, seriesGroup.cards[0].coverItem)
        assertEquals(CollectionSourceKind.Folder, seriesGroup.cards[0].sourceKind)

        assertEquals(ShelfStatusKind.MissingVolumeNumber, seriesGroup.cards[1].status)
        assertNull(seriesGroup.cards[1].volumeMark)
        assertEquals(volMissingNum.images.first(), seriesGroup.cards[1].coverItem)

        assertEquals(ShelfStatusKind.PendingIssues(2), seriesGroup.cards[2].status)

        val looseGroup = groups[1]
        assertTrue(looseGroup.isLooseGroup)
        assertEquals(2, looseGroup.cards.size)
        // 显式覆写为 null 应被保留
        assertNull(looseGroup.cards[0].coverItem)
        assertEquals(ShelfStatusKind.Ready, looseGroup.cards[0].status)
        assertEquals(CollectionSourceKind.Cbz, looseGroup.cards[1].sourceKind)
        assertEquals(ShelfStatusKind.PackedCbz, looseGroup.cards[1].status)
    }

    @Test
    fun `书架接入探测结果后使用归档封面页数并将缺 ComicInfo 归档标为 MissingComicInfo`() {
        val zipNoMeta = zipArchive("no-meta.zip", "no-meta")
        val cbzWithMeta = packedCbz("with-meta.cbz", "with-meta")
        val cbzNoMeta = packedCbz("missing-meta.cbz", "missing-meta")
        val zipFailed = zipArchive("failed.zip", "failed")
        val collections = listOf(zipNoMeta, cbzWithMeta, cbzNoMeta, zipFailed)

        val state = confirmAllHighConfidence(buildInitialBenchState("ws-probe", collections))
        val zipCover = image(zipNoMeta.id, "001.jpg")
        val cbzCover = image(cbzWithMeta.id, "001.png")

        val probedMap = mapOf(
            zipNoMeta.id to ProbedSource(
                collectionId = zipNoMeta.id,
                sourceKind = ProbedSourceKind.Zip,
                role = ProbedRole.Collection,
                entries = listOf(zipCover),
                coverItem = zipCover,
                pageCount = 18,
                hasComicInfo = false,
                probeFailed = false,
            ),
            cbzWithMeta.id to ProbedSource(
                collectionId = cbzWithMeta.id,
                sourceKind = ProbedSourceKind.Cbz,
                role = ProbedRole.Collection,
                entries = listOf(cbzCover),
                coverItem = cbzCover,
                pageCount = 24,
                hasComicInfo = true,
                probeFailed = false,
            ),
            cbzNoMeta.id to ProbedSource(
                collectionId = cbzNoMeta.id,
                sourceKind = ProbedSourceKind.Cbz,
                role = ProbedRole.Collection,
                entries = emptyList(),
                coverItem = null,
                pageCount = 0,
                hasComicInfo = false,
                probeFailed = false,
            ),
            zipFailed.id to ProbedSource(
                collectionId = zipFailed.id,
                sourceKind = ProbedSourceKind.Zip,
                role = ProbedRole.Collection,
                entries = emptyList(),
                coverItem = null,
                pageCount = null,
                hasComicInfo = null,
                probeFailed = true,
            ),
        )

        val cards = buildShelfGroups(state, collections, probedByCollectionId = probedMap)
            .single()
            .cards
            .associateBy { it.collectionId }

        val cZipNoMeta = cards.getValue(zipNoMeta.id)
        assertEquals(CollectionSourceKind.Zip, cZipNoMeta.sourceKind)
        assertEquals(zipCover, cZipNoMeta.coverItem)
        assertEquals(18, cZipNoMeta.imageCount)
        assertEquals(ShelfStatusKind.MissingComicInfo, cZipNoMeta.status)

        val cCbzWithMeta = cards.getValue(cbzWithMeta.id)
        assertEquals(CollectionSourceKind.Cbz, cCbzWithMeta.sourceKind)
        assertEquals(cbzCover, cCbzWithMeta.coverItem)
        assertEquals(24, cCbzWithMeta.imageCount)
        assertEquals(ShelfStatusKind.PackedCbz, cCbzWithMeta.status)

        val cCbzNoMeta = cards.getValue(cbzNoMeta.id)
        assertEquals(CollectionSourceKind.Cbz, cCbzNoMeta.sourceKind)
        assertEquals(0, cCbzNoMeta.imageCount)
        assertEquals(ShelfStatusKind.MissingComicInfo, cCbzNoMeta.status)

        val cZipFailed = cards.getValue(zipFailed.id)
        assertEquals(CollectionSourceKind.Zip, cZipFailed.sourceKind)
        assertNull(cZipFailed.coverItem)
        assertEquals(0, cZipFailed.imageCount)
        assertEquals(ShelfStatusKind.Ready, cZipFailed.status)
    }

    @Test
    fun `拆分与合并支持 ZipArchive 且保留无封面语义`() {
        val z1 = zipArchive("s/a.zip", "a", seriesKey = "s")
        val z2 = zipArchive("s/b.zip", "b", seriesKey = "s")
        val collections = listOf(z1, z2)
        val initial = buildInitialBenchState("ws-zmerge", collections)
        val ids = initial.candidates.map { it.id }.toSet()
        val merged = mergeCandidates(initial, ids, displayName = "两包")
        assertEquals(1, merged.candidates.size)
        val m = merged.candidates.single()
        assertEquals(CandidateKind.ZipArchive, m.kind)
        assertNull(m.coverItem)

        val split = splitCandidate(merged, m.id, collections)
        assertEquals(2, split.candidates.size)
        assertTrue(split.candidates.all { it.kind == CandidateKind.ZipArchive && it.coverItem == null })
    }

    @Test
    fun `书架将同 seriesKey 的已确认文件夹 ZIP CBZ 合并进同一系列行并保持顺序`() {
        val folderV1 = folder("青水庵/海辺の記録/01", listOf("001.jpg", "002.jpg"), seriesKey = "青水庵/海辺の記録", seriesName = "海辺の記録")
        val zipV2 = zipArchive("青水庵/海辺の記録/02.zip", "02", seriesKey = "青水庵/海辺の記録")
        val cbzV3 = packedCbz("青水庵/海辺の記録/03.cbz", "03", seriesKey = "青水庵/海辺の記録")
        val collections = listOf(folderV1, zipV2, cbzV3)

        val state = confirmAllHighConfidence(buildInitialBenchState("ws-merge-series", collections))
        val groups = buildShelfGroups(state, collections)

        assertEquals(1, groups.size)
        val group = groups.single()
        assertFalse(group.isLooseGroup)
        assertEquals("海辺の記録", group.name)
        assertEquals(listOf(folderV1.id, zipV2.id, cbzV3.id), group.cards.map { it.collectionId })
        assertEquals(
            listOf(CollectionSourceKind.Folder, CollectionSourceKind.Zip, CollectionSourceKind.Cbz),
            group.cards.map { it.sourceKind },
        )
    }

    @Test
    fun `书架将无文件夹但同 seriesKey 的多个已确认归档合并为独立系列行`() {
        val zipV1 = zipArchive("作品Z/01.zip", "01", seriesKey = "作品Z")
        val cbzV2 = packedCbz("作品Z/02.cbz", "02", seriesKey = "作品Z")
        val collections = listOf(zipV1, cbzV2)

        val state = confirmAllHighConfidence(buildInitialBenchState("ws-archive-series", collections))
        val groups = buildShelfGroups(state, collections)

        assertEquals(1, groups.size)
        val group = groups.single()
        assertFalse(group.isLooseGroup)
        assertEquals("作品Z", group.name)
        assertEquals(listOf(zipV1.id, cbzV2.id), group.cards.map { it.collectionId })
    }

    @Test
    fun `书架中单个带 seriesKey 但无匹配系列或兄弟归档的归档仍落入散图组`() {
        val orphanZip = zipArchive("孤立/01.zip", "01", seriesKey = "孤立")
        val otherFolder = folder("其他", listOf("001.jpg"))
        val collections = listOf(orphanZip, otherFolder)

        val state = confirmAllHighConfidence(buildInitialBenchState("ws-orphan-archive", collections))
        val groups = buildShelfGroups(state, collections)

        assertEquals(1, groups.size)
        val loose = groups.single()
        assertTrue(loose.isLooseGroup)
        assertEquals(listOf(orphanZip.id, otherFolder.id), loose.cards.map { it.collectionId })
    }

    @Test
    fun `reconcileBenchState 保留手工拆分合并覆盖 并校验无图成员封面为空与移除失效 recent`() {
        val c1 = folder("S/01", listOf("1.jpg", "2.jpg"), seriesKey = "S")
        val c2 = folder("S/02", listOf("3.jpg"), seriesKey = "S")
        val c3 = folder("solo", emptyList())
        var state = buildInitialBenchState("ws-r", listOf(c1, c2, c3))
        val seriesId = state.candidates.first { it.kind == CandidateKind.Series }.id
        // 未确认但手工改过类型 => 对账时必须保留；原 Confirmed 成员部分消失后应重算 imageCount/volumeCount/coverItem
        state = changeCandidateKind(state, seriesId, CandidateKind.Series)
        state = markRecentCollection(state, c1.id)
        val afterPartialDelete = reconcileBenchState(state, "ws-r", listOf(c2, c3))
        assertNull(afterPartialDelete.recentCollectionId)
        val keptSeries = afterPartialDelete.candidates.single { it.id == seriesId }
        assertEquals(listOf(c2.id), keptSeries.collectionIds)
        assertEquals(1, keptSeries.volumeCount)
        assertEquals(1, keptSeries.imageCount)
        assertEquals(c2.images.first(), keptSeries.coverItem)
        // c2 也消失 => 该候选整体移除
        val afterAllRemoved = reconcileBenchState(afterPartialDelete, "ws-r", listOf(c3))
        assertFalse(afterAllRemoved.candidates.any { it.id == seriesId })
        assertEquals(1, afterAllRemoved.candidates.size)
        assertEquals(c3.id, afterAllRemoved.candidates.single().collectionIds.single())

        // 归档与空目录均保持 coverItem == null
        val cbz = packedCbz("arc.cbz", "arc")
        val cbzConfirmed = confirmAllHighConfidence(buildInitialBenchState("ws-a", listOf(cbz)))
        val cbzRec = reconcileBenchState(cbzConfirmed, "ws-a", listOf(cbz))
        assertNull(cbzRec.candidates.single().coverItem)
        assertEquals(0, cbzRec.candidates.single().imageCount)
    }

    @Test
    fun `switchGroupingMode 与操作函数在无变化或未知 id 时保持原状态且 maybeAutoSwitch 需要有已确认项`() {
        val c1 = folder("a", listOf("1.jpg"))
        val c2 = folder("b", listOf("2.jpg"))
        val initial = buildInitialBenchState("ws-noop", listOf(c1, c2))
        assertEquals(initial, switchGroupingMode(initial, listOf(c1, c2), TriageGroupingMode.ByDirectory))
        assertEquals(initial, confirmCandidate(initial, "missing"))
        assertEquals(initial, ignoreCandidate(initial, "missing"))
        assertEquals(initial, restoreCandidate(initial, "missing"))
        assertEquals(initial, changeCandidateKind(initial, "missing", CandidateKind.Series))
        assertEquals(initial, splitCandidate(initial, "missing", listOf(c1, c2)))
        // 单成员候选不可拆分
        assertEquals(initial, splitCandidate(initial, initial.candidates[0].id, listOf(c1, c2)))
        // 少于 2 个有效候选不可合并
        assertEquals(initial, mergeCandidates(initial, setOf(initial.candidates[0].id, "missing")))

        // 全部忽略（0 已确认，0 未确认）不应自动切至书架
        val allIgnored = ignoreCandidate(ignoreCandidate(initial, initial.candidates[0].id), initial.candidates[1].id)
        val afterConfirmAll = confirmAllHighConfidence(allIgnored)
        assertEquals(BenchSection.Triage, afterConfirmAll.section)

        // 仅一个已确认、另一个忽略 => 满足 hasConfirmed && !hasUnconfirmed，切至书架
        val oneConfirmed = confirmCandidate(ignoreCandidate(initial, initial.candidates[1].id), initial.candidates[0].id)
        assertEquals(BenchSection.Shelf, oneConfirmed.section)
    }

    @Test
    fun `splitCandidate 与 mergeCandidates 在缺失集合 ID 重复碰撞与混合类型下行为准确`() {
        val c1 = folder("S/01", listOf("1.jpg"), seriesKey = "S")
        val c2 = folder("S/02", listOf("2.jpg"), seriesKey = "S")
        val c3 = packedCbz("S/03.cbz", "03", seriesKey = "S")
        val state = buildInitialBenchState("ws-edge", listOf(c1, c2, c3))
        val seriesCand = state.candidates.first { it.kind == CandidateKind.Series }
        // 拆分时 collections 缺失 c2，且制造一个 manual:split:S/01 冲突以覆盖 ensureUniqueId
        val withConflictId = state.copy(
            candidates = state.candidates + TriageCandidate(
                id = "manual:split:S/01",
                displayName = "dup",
                parentPath = "",
                kind = CandidateKind.LooseImages,
                collectionIds = emptyList(),
                imageCount = 0,
                volumeCount = 0,
                isHighConfidence = true,
            ),
        )
        val split = splitCandidate(withConflictId, seriesCand.id, listOf(c1, c3))
        val firstSplit = split.candidates.first { it.collectionIds == listOf("S/01") }
        val missingSplit = split.candidates.first { it.collectionIds == listOf("S/02") }
        assertEquals("manual:split:S/01#2", firstSplit.id)
        assertEquals(CandidateKind.Pending, missingSplit.kind)
        assertFalse(missingSplit.isHighConfidence)
        assertNull(missingSplit.coverItem)
        assertEquals(0, missingSplit.imageCount)

        // 再次与相同 collectionIds 的已存在候选合并，验证 merge 分支中的 ID 去重、parentPath 归一与混合 kind=Series
        val mixedMerged = mergeCandidates(split, setOf(firstSplit.id, missingSplit.id, split.candidates.first { it.collectionIds == listOf("S/03.cbz") }.id), displayName = "  ")
        val mergedItem = mixedMerged.candidates.first { it.collectionIds.size == 3 }
        assertEquals(CandidateKind.Series, mergedItem.kind)
        assertEquals(firstSplit.displayName, mergedItem.displayName)
        assertEquals(c1.images.first(), mergedItem.coverItem)
    }

    @Test
    fun `buildShelfGroups 按原始 collections 顺序重排混入系列与散图的归档并校验卡片全部字段`() {
        val cbzFirst = packedCbz("S/01.cbz", "01", seriesKey = "S")
        val folderSecond = folder("S/02", listOf("p1.jpg", "p2.jpg"), seriesKey = "S")
        val cbzThird = packedCbz("S/03.cbz", "03", seriesKey = "S")
        val orphanFirst = zipArchive("O/00.zip", "00", seriesKey = "O")
        val looseSecond = folder("loose", listOf("x.jpg"))
        val collections = listOf(cbzFirst, folderSecond, cbzThird, orphanFirst, looseSecond)

        val state = confirmAllHighConfidence(buildInitialBenchState("ws-sort", collections))
        val groups = buildShelfGroups(state, collections)
        val seriesGroup = groups.single { !it.isLooseGroup }
        assertEquals("series:dir:series:S", seriesGroup.key)
        assertEquals(listOf(cbzFirst.id, folderSecond.id, cbzThird.id), seriesGroup.cards.map { it.collectionId })
        assertEquals(listOf("01", "02", "03"), seriesGroup.cards.map { it.title })

        val looseGroup = groups.single { it.isLooseGroup }
        assertEquals(listOf(orphanFirst.id, looseSecond.id), looseGroup.cards.map { it.collectionId })
        // 验证 PendingIssues.count
        val pendingCard = ShelfCollectionCard("p", "p", CollectionSourceKind.Folder, 1, null, ShelfStatusKind.PendingIssues(3), null)
        assertEquals(3, (pendingCard.status as ShelfStatusKind.PendingIssues).count)

        // 系列中无卷号文件夹应为 MissingVolumeNumber；归档与普通文件夹均为 Ready/PackedCbz
        val unnumbered = folder("U/special", listOf("a.jpg"), seriesKey = "U")
        val unnumState = confirmAllHighConfidence(buildInitialBenchState("ws-unnum", listOf(unnumbered)))
        val unnumGroup = buildShelfGroups(unnumState, listOf(unnumbered)).single()
        assertEquals(ShelfStatusKind.MissingVolumeNumber, unnumGroup.cards.single().status)

        // 若卷存在 2 个问题（哪怕包含缺卷号）也应报 PendingIssues(2) 而非 MissingVolumeNumber
        val twoIssueVol = comicVolumeOf(
            id = unnumbered.id,
            dirPath = unnumbered.id,
            pages = unnumbered.images,
            titleSug = Suggestion("special", "dir"),
            seriesSug = Suggestion("U", "dir"),
            writerSug = Suggestion("", ""),
            volumeSug = Suggestion(null, ""),
            langSug = Suggestion(null, ""),
            outputDirSug = "U",
            outputExists = false,
        )
        val cardWithIssues = buildShelfGroups(
            unnumState,
            listOf(unnumbered),
            volumeByCollectionId = mapOf(unnumbered.id to twoIssueVol),
        ).single().cards.single()
        assertEquals(ShelfStatusKind.PendingIssues(2), cardWithIssues.status)
    }
}
