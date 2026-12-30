package com.cyanix.pixfold.domain.bench

import com.cyanix.pixfold.domain.comic.comicVolumesFrom
import com.cyanix.pixfold.domain.model.ImageCollection
import com.cyanix.pixfold.domain.model.LangChoice
import com.cyanix.pixfold.domain.model.MetaField
import com.cyanix.pixfold.domain.model.SourceItem
import com.cyanix.pixfold.domain.model.Suggestion
import com.cyanix.pixfold.domain.source.ArchiveEntryInfo
import com.cyanix.pixfold.domain.source.ArchiveIndexResult
import com.cyanix.pixfold.domain.source.probeCollection
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ShelfBatchStateTest {

    @Test
    fun `selection toggle series toggle and reconcile follow shelf cards`() {
        val groupA = ShelfSeriesGroup(
            key = "series:a",
            name = "Series A",
            isLooseGroup = false,
            cards = listOf(card("a1"), card("a2")),
        )
        val groupB = ShelfSeriesGroup(
            key = "series:b",
            name = "Series B",
            isLooseGroup = false,
            cards = listOf(card("b1")),
        )

        var selected = toggleShelfSelection(emptySet(), "a1")
        assertEquals(setOf("a1"), selected)
        assertFalse(isSeriesFullySelected(selected, groupA))

        selected = toggleSeriesSelection(selected, groupA)
        assertEquals(setOf("a1", "a2"), selected)
        assertTrue(isSeriesFullySelected(selected, groupA))

        selected = toggleSeriesSelection(selected, groupB)
        assertEquals(setOf("a1", "a2", "b1"), selected)

        selected = toggleSeriesSelection(selected, groupA)
        assertEquals(setOf("b1"), selected)

        selected = toggleShelfSelection(selected, "b1")
        assertTrue(selected.isEmpty())

        assertEquals(
            setOf("a2"),
            reconcileShelfSelection(setOf("a2", "removed"), listOf(groupA)),
        )
    }

    @Test
    fun `restore selected collections moves only matching confirmed candidates back to triage`() {
        val state = WorkspaceBenchState(
            workspaceKey = "ws",
            section = BenchSection.Shelf,
            groupingMode = TriageGroupingMode.ByDirectory,
            candidates = listOf(
                TriageCandidate("c1", "A", "", CandidateKind.Series, listOf("a1", "a2"), 10, 2, true, CandidateDisposition.Confirmed),
                TriageCandidate("c2", "B", "", CandidateKind.LooseImages, listOf("b1"), 5, 1, true, CandidateDisposition.Confirmed),
                TriageCandidate("c3", "C", "", CandidateKind.LooseImages, listOf("c1"), 3, 1, true, CandidateDisposition.Ignored),
            ),
            expandedFolders = emptySet(),
        )

        val next = restoreSelectedCollectionsToTriage(state, setOf("a2"))
        assertEquals(CandidateDisposition.Unconfirmed, next.candidates[0].disposition)
        assertEquals(CandidateDisposition.Confirmed, next.candidates[1].disposition)
        assertEquals(CandidateDisposition.Ignored, next.candidates[2].disposition)
    }

    @Test
    fun `batch capabilities preserve shelf order and detect updatable cbz volumes`() {
        val folder = folderCollection("f1", "Folder 1")
        val packedCbz = cbzCollection("cbz1", "Packed 1")
        val folderWithExistingCbz = folderCollection("f2", "Folder 2")
        val volumes = comicVolumesFrom(
            collections = listOf(folder, packedCbz, folderWithExistingCbz),
            rootDisplayName = "Root",
            outputExists = { it.id == "f2" },
        ).associateBy { it.id }
        val groups = listOf(
            ShelfSeriesGroup("s1", "S1", false, listOf(card("cbz1"), card("f1"))),
            ShelfSeriesGroup("loose", "Loose", true, listOf(card("f2"))),
        )
        val caps = summarizeShelfBatchCapabilities(
            selectedIds = setOf("f2", "cbz1", "f1"),
            shelfGroups = groups,
            collectionsById = listOf(folder, packedCbz, folderWithExistingCbz).associateBy { it.id },
            volumeByCollectionId = volumes,
        )

        assertEquals(3, caps.selectedCount)
        assertEquals(listOf("cbz1", "f1", "f2"), caps.selectedVolumeIds)
        assertEquals(listOf("cbz1", "f2"), caps.updatableCbzVolumeIds)
        assertTrue(caps.canBatchEdit)
        assertTrue(caps.canBatchPack)
        assertTrue(caps.canBatchUpdateMeta)
    }

    @Test
    fun `batch meta revision respects overrides includes unselected volumes and counts path conflicts`() {
        val c1 = folderCollection("v1", "Vol 01")
        val c2 = folderCollection("v2", "Vol 02")
        val c3 = folderCollection("v3", "Vol 03")
        val base = comicVolumesFrom(listOf(c1, c2, c3), "Root", { false })
        val v1 = base[0].copy(
            series = "Old",
            included = false, // 书架多选的未勾选卷仍应参与批量设置并还原 included = false
            cbzFileName = "Shared.cbz",
            outputDir = "Out",
        )
        val v2 = base[1].copy(
            series = "CustomSeries",
            overridden = setOf(MetaField.Series),
            cbzFileName = "Shared.cbz",
            outputDir = "Out",
        )
        val v3 = base[2].copy(
            series = "Old",
            cbzFileName = "Unique.cbz",
            outputDir = "Out",
        )

        val keptSheet = buildBatchMetaRevisionSheet(
            selectedVolumes = listOf(v1, v2, v3),
            draft = BatchMetaDraft(
                series = "Unified",
                language = LangChoice.Ja,
                outputDir = "NewOut",
                forceOverrideExceptions = false,
            ),
        )
        assertEquals(3, keptSheet.targetVolumeCount)
        assertEquals(3, keptSheet.affectedVolumeCount)
        assertEquals(1, keptSheet.skippedExceptionVolumeCount)
        // v1: Series+Lang+OutputDir (3), v2: Lang+OutputDir (2, Series skipped), v3: Series+Lang+OutputDir (3)
        assertEquals(8, keptSheet.changedRowCount)
        // v1 和 v2 同在 NewOut/Shared.cbz
        assertEquals(1, keptSheet.conflictCount)
        assertFalse(keptSheet.updatedVolumes[0].included)
        assertEquals("Unified", keptSheet.updatedVolumes[0].series)
        assertEquals("CustomSeries", keptSheet.updatedVolumes[1].series)
        assertTrue(keptSheet.volumeRevisions[1].rows.any { it.field == MetaField.Series && it.skippedByException })

        val forcedSheet = buildBatchMetaRevisionSheet(
            selectedVolumes = listOf(v1, v2, v3),
            draft = BatchMetaDraft(
                series = "Unified",
                forceOverrideExceptions = true,
            ),
        )
        assertEquals(0, forcedSheet.skippedExceptionVolumeCount)
        assertEquals("Unified", forcedSheet.updatedVolumes[1].series)
        assertFalse(MetaField.Series in forcedSheet.updatedVolumes[1].overridden)
    }

    @Test
    fun `batch cbz update sheet detects field diffs missing comicinfo and builds xml plans`() {
        val cbz1 = cbzCollection("cbz-1", "Book 1")
        val cbz2 = cbzCollection("cbz-2", "Book 2")
        val volumes = comicVolumesFrom(listOf(cbz1, cbz2), "Root", { true })
        val v1 = volumes[0].copy(
            titleSug = Suggestion("Old Title", "ComicInfo"),
            title = "New Title",
            langSug = Suggestion("", ""),
            language = LangChoice.Ja,
        )
        val v2 = volumes[1].copy(
            titleSug = Suggestion("Book 2", "dir"),
            title = "Book 2",
        )
        val probedMissing = probeCollection(cbz2) {
            ArchiveIndexResult(
                entries = listOf(ArchiveEntryInfo("001.jpg", 100L)),
                hasComicInfo = false,
            )
        }

        val sheet = buildBatchCbzUpdateSheet(
            selectedVolumes = listOf(v1, v2),
            probedById = mapOf(cbz2.id to probedMissing),
        )
        assertEquals(2, sheet.volumeCount)
        assertEquals(1, sheet.changedVolumeCount)
        assertEquals(2, sheet.changedFieldRowCount)
        assertFalse(sheet.entries[0].missingComicInfo)
        assertTrue(sheet.entries[0].plan.comicInfoXml.contains("<Title>New Title</Title>"))
        assertTrue(sheet.entries[0].plan.comicInfoXml.contains("<LanguageISO>ja</LanguageISO>"))
        assertTrue(sheet.entries[1].missingComicInfo)
        assertTrue(sheet.entries[1].fieldChanges.isEmpty())
    }

    @Test
    fun `empty selection empty group and draft flags behave accurately`() {
        val emptyGroup = ShelfSeriesGroup("empty", "Empty", false, emptyList())
        assertFalse(isSeriesFullySelected(emptySet(), emptyGroup))
        assertEquals(setOf("x"), toggleSeriesSelection(setOf("x"), emptyGroup))
        assertTrue(reconcileShelfSelection(setOf("gone"), listOf(emptyGroup)).isEmpty())

        val emptyDraft = BatchMetaDraft()
        assertFalse(emptyDraft.hasAnyActiveField)
        assertTrue(BatchMetaDraft(series = "S").hasAnyActiveField)
        assertTrue(BatchMetaDraft(writer = "W").hasAnyActiveField)
        assertTrue(BatchMetaDraft(language = LangChoice.Zh).hasAnyActiveField)
        assertTrue(BatchMetaDraft(outputDir = "Out").hasAnyActiveField)
        assertFalse(BatchMetaDraft(series = "   ", writer = "", outputDir = " ").hasAnyActiveField)

        val caps = summarizeShelfBatchCapabilities(emptySet(), listOf(emptyGroup), emptyMap(), emptyMap())
        assertEquals(0, caps.selectedCount)
        assertFalse(caps.canBatchEdit)
        assertFalse(caps.canBatchPack)
        assertFalse(caps.canBatchUpdateMeta)

        // 空选中卷或空草稿 => 返回原列表且全部计数 0
        val vol = comicVolumesFrom(listOf(folderCollection("v1", "V1")), "Root", { false }).single()
        val emptySheet = buildBatchMetaRevisionSheet(emptyList(), BatchMetaDraft(series = "S"))
        assertEquals(0, emptySheet.targetVolumeCount)
        assertEquals(0, emptySheet.changedRowCount)
        val inactiveSheet = buildBatchMetaRevisionSheet(listOf(vol), BatchMetaDraft())
        assertEquals(1, inactiveSheet.targetVolumeCount)
        assertEquals(0, inactiveSheet.changedRowCount)
        assertEquals(listOf(vol), inactiveSheet.updatedVolumes)
    }

    @Test
    fun `batch meta tags append replace clear and override semantics`() {
        val v1 = comicVolumesFrom(listOf(folderCollection("v1", "V1")), "Root", { false }).single()
            .copy(tags = listOf("全彩", "Short"))
        val v2 = comicVolumesFrom(listOf(folderCollection("v2", "V2")), "Root", { false }).single()
            .copy(tags = listOf("保留"), overridden = setOf(MetaField.Tags))

        val appendSheet = buildBatchMetaRevisionSheet(
            listOf(v1, v2),
            BatchMetaDraft(tags = listOf("short", "汉化"), tagsMode = BatchMetaTagsMode.Append),
        )
        assertEquals(listOf("全彩", "Short", "汉化"), appendSheet.updatedVolumes[0].tags)
        assertEquals(listOf("保留"), appendSheet.updatedVolumes[1].tags)
        assertEquals(1, appendSheet.skippedExceptionVolumeCount)

        val replaceClearDraft = BatchMetaDraft(tags = emptyList(), tagsMode = BatchMetaTagsMode.Replace)
        assertTrue(replaceClearDraft.hasAnyActiveField)
        val clearSheet = buildBatchMetaRevisionSheet(listOf(v1, v2), replaceClearDraft.copy(forceOverrideExceptions = true))
        assertEquals(emptyList(), clearSheet.updatedVolumes[0].tags)
        assertEquals(emptyList(), clearSheet.updatedVolumes[1].tags)
        assertFalse(MetaField.Tags in clearSheet.updatedVolumes[1].overridden)
    }

    @Test
    fun `batch cbz update sheet detects tag diffs`() {
        val cbz = cbzCollection("cbz-t", "Tagged")
        val vol = comicVolumesFrom(listOf(cbz), "Root", { true }).single().copy(
            tagsSug = Suggestion(listOf("旧标签"), "ComicInfo"),
            tags = listOf("新标签"),
        )
        val sheet = buildBatchCbzUpdateSheet(listOf(vol))
        assertEquals(1, sheet.changedVolumeCount)
        assertTrue(sheet.entries.single().fieldChanges.any { it.field == MetaField.Tags })
        assertTrue(sheet.entries.single().plan.comicInfoXml.contains("<Tags>新标签</Tags>"))
    }

    @Test
    fun `batch meta revision covers writer title fallback seriesName and zero-change rows`() {
        val c1 = folderCollection("v1", "Vol 01")
        val c2 = folderCollection("v2", "Vol 02")
        val base = comicVolumesFrom(listOf(c1, c2), "Root", { false })
        val v1 = base[0].copy(
            title = "",
            series = "",
            seriesDir = "FallbackSeriesDir",
            writer = "OldWriter",
            volume = 3,
            language = LangChoice.Ja,
            cbzFileName = "v1.cbz",
            outputDir = "Out",
        )
        val v2 = base[1].copy(
            writer = "SameWriter",
            overridden = setOf(MetaField.Writer),
            cbzFileName = "v2.cbz",
            outputDir = "Out",
        )
        val sheet = buildBatchMetaRevisionSheet(
            selectedVolumes = listOf(v1, v2),
            draft = BatchMetaDraft(writer = "SameWriter", forceOverrideExceptions = false),
        )
        assertEquals(2, sheet.targetVolumeCount)
        assertEquals(1, sheet.affectedVolumeCount)
        assertEquals(1, sheet.skippedExceptionVolumeCount)
        assertEquals(1, sheet.changedRowCount)
        val rev1 = sheet.volumeRevisions.single { it.volumeId == "v1" }
        assertEquals("v1.cbz", rev1.volumeTitle)
        assertEquals("FallbackSeriesDir", rev1.seriesName)
        assertEquals(0, rev1.skippedExceptionCount)
        assertEquals("OldWriter", rev1.rows.single().beforeText)
        assertEquals("SameWriter", rev1.rows.single().afterText)
        val rev2 = sheet.volumeRevisions.single { it.volumeId == "v2" }
        assertEquals(1, rev2.skippedExceptionCount)
        assertTrue(rev2.rows.single().skippedByException)
    }

    @Test
    fun `batch cbz update sheet reports all five metadata diffs and uses fallback displayName`() {
        val cbz = cbzCollection("cbz-all", "AllDiff")
        val base = comicVolumesFrom(listOf(cbz), "Root", { true }).single()
        val edited = base.copy(
            titleSug = Suggestion("OldT", "ComicInfo"),
            title = "",
            seriesSug = Suggestion("OldS", "ComicInfo"),
            series = "NewS",
            writerSug = Suggestion("OldW", "ComicInfo"),
            writer = "NewW",
            volumeSug = Suggestion(1, "ComicInfo"),
            volume = 2,
            langSug = Suggestion("en", "ComicInfo"),
            language = LangChoice.Zh,
            cbzFileName = "fallback.cbz",
        )
        val sheet = buildBatchCbzUpdateSheet(listOf(edited), emptyMap())
        assertEquals(1, sheet.changedVolumeCount)
        assertEquals(5, sheet.changedFieldRowCount)
        val entry = sheet.entries.single()
        // #r8-7：工作流 C 实际更新磁盘源文件名，标题为空时的兜底显示名也应使用源文件名而非编辑后的输出名。
        assertEquals("AllDiff.cbz", entry.displayName)
        assertEquals("AllDiff.cbz", entry.plan.targetDisplayName)
        val byField = entry.fieldChanges.associateBy { it.field }
        assertEquals("OldT", byField.getValue(MetaField.Title).beforeText)
        assertEquals("", byField.getValue(MetaField.Title).afterText)
        assertEquals("OldS", byField.getValue(MetaField.Series).beforeText)
        assertEquals("NewS", byField.getValue(MetaField.Series).afterText)
        assertEquals("OldW", byField.getValue(MetaField.Writer).beforeText)
        assertEquals("NewW", byField.getValue(MetaField.Writer).afterText)
        assertEquals("1", byField.getValue(MetaField.Volume).beforeText)
        assertEquals("2", byField.getValue(MetaField.Volume).afterText)
        assertEquals("en", byField.getValue(MetaField.Language).beforeText)
        assertEquals("zh", byField.getValue(MetaField.Language).afterText)
    }

    @Test
    fun `buildBatchCbzUpdateSheet fills entryCount from probed entries or falls back to volume pageCount`() {
        val cbzProbed = cbzCollection("cbz-p", "Probed")
        val volProbed = comicVolumesFrom(listOf(cbzProbed), "Root", { true }).single()
        val probed = mapOf(
            cbzProbed.id to probeCollection(cbzProbed) {
                ArchiveIndexResult(
                    entries = listOf(
                        ArchiveEntryInfo("001.jpg", 10L),
                        ArchiveEntryInfo("002.jpg", 10L),
                        ArchiveEntryInfo("003.jpg", 10L),
                    ),
                    hasComicInfo = true,
                )
            },
        )
        val sheetProbed = buildBatchCbzUpdateSheet(listOf(volProbed), probed)
        assertEquals(3, sheetProbed.entries.single().plan.entryCount)

        val cbzFallback = folderCollection("cbz-f", "Fallback")
        val volFallback = comicVolumesFrom(listOf(cbzFallback), "Root", { true }).single()
        val sheetFallback = buildBatchCbzUpdateSheet(listOf(volFallback), emptyMap())
        assertEquals(volFallback.pageCount, sheetFallback.entries.single().plan.entryCount)
    }

    @Test
    fun `batch capabilities exclude non-cbz folders without existing output and restore handles empty match`() {
        val folderOnly = folderCollection("f1", "FolderOnly")
        val vol = comicVolumesFrom(listOf(folderOnly), "Root", { false }).single()
        val group = ShelfSeriesGroup("s1", "S1", false, listOf(card("f1")))
        val caps = summarizeShelfBatchCapabilities(setOf("f1"), listOf(group), mapOf("f1" to folderOnly), mapOf("f1" to vol))
        assertTrue(caps.canBatchEdit)
        assertTrue(caps.canBatchPack)
        assertFalse(caps.canBatchUpdateMeta)
        assertTrue(caps.updatableCbzVolumeIds.isEmpty())

        val state = WorkspaceBenchState(
            workspaceKey = "ws",
            section = BenchSection.Shelf,
            groupingMode = TriageGroupingMode.ByDirectory,
            candidates = listOf(
                TriageCandidate("c1", "A", "", CandidateKind.LooseImages, listOf("a1"), 1, 1, true, CandidateDisposition.Confirmed),
            ),
            expandedFolders = emptySet(),
        )
        assertEquals(state, restoreSelectedCollectionsToTriage(state, setOf("other")))
    }
    @Test
    fun `batch meta revision covers tags volume cbzName title values, empty series group, and reconcile subset`() {
        val c1 = folderCollection("sv1", "Vol 01")
        val base = comicVolumesFrom(listOf(c1), "Root", { false }).single().copy(
            title = "标题1",
            volume = 5,
            cbzFileName = "vol5.cbz",
            tags = listOf("全彩"),
        )
        val sheet = buildBatchMetaRevisionSheet(
            selectedVolumes = listOf(base),
            draft = BatchMetaDraft(tags = listOf("短篇"), tagsMode = BatchMetaTagsMode.Append),
        )
        val diff = sheet.volumeRevisions.single().rows.single()
        assertEquals("sv1", diff.volumeId)
        assertEquals("全彩", diff.beforeText)
        assertEquals("全彩, 短篇", diff.afterText)

        val emptyGroup = ShelfSeriesGroup(
            key = "empty",
            name = "Empty",
            isLooseGroup = false,
            cards = emptyList(),
        )
        assertFalse(isSeriesFullySelected(setOf("sv1"), emptyGroup))

        val nonEmptyGroup = ShelfSeriesGroup(
            key = "g1",
            name = "G1",
            isLooseGroup = false,
            cards = listOf(card("sv1"), card("sv2")),
        )
        assertEquals(setOf("sv1"), reconcileShelfSelection(setOf("sv1", "gone"), listOf(nonEmptyGroup)))

        val cbzVol = comicVolumesFrom(listOf(cbzCollection("sv-c", "C")), "Root", { true }).single()
        val cbzSheet = buildBatchCbzUpdateSheet(
            listOf(
                cbzVol.copy(
                    titleSug = Suggestion("OldTitle", "ComicInfo"),
                    title = "NewTitle",
                    cbzFileName = "new.cbz",
                ),
            ),
        )
        assertEquals("OldTitle", cbzSheet.entries.single().fieldChanges.first { it.field == MetaField.Title }.beforeText)
    }
}

private fun card(id: String): ShelfCollectionCard = ShelfCollectionCard(
    collectionId = id,
    title = id,
    sourceKind = CollectionSourceKind.Folder,
    imageCount = 4,
    volumeMark = "01",
    status = ShelfStatusKind.Ready,
    coverItem = null,
)

private fun folderCollection(id: String, name: String): ImageCollection = ImageCollection(
    id = id,
    name = name,
    rootDirName = name,
    seriesKey = "Series",
    seriesName = "Series",
    images = listOf(
        SourceItem("$id-1", id, name, "001", "jpg", 100L, 1_000L, null, 1),
    ),
)

private fun cbzCollection(id: String, name: String): ImageCollection = ImageCollection(
    id = id,
    name = name,
    rootDirName = name,
    seriesKey = "Series",
    seriesName = "Series",
    images = emptyList(),
    packedCbz = SourceItem("$id-cbz", id, "Series", name, "cbz", 200L, 2_000L, null, 2, uri = "content://test/$id.cbz"),
)
