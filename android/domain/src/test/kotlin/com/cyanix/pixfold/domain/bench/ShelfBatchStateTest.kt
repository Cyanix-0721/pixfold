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
