package com.cyanix.pixfold.domain

import com.cyanix.pixfold.domain.bench.BatchMetaDraft
import com.cyanix.pixfold.domain.bench.BenchSection
import com.cyanix.pixfold.domain.bench.CandidateDisposition
import com.cyanix.pixfold.domain.bench.CandidateKind
import com.cyanix.pixfold.domain.bench.CollectionSourceKind
import com.cyanix.pixfold.domain.bench.RenameScope
import com.cyanix.pixfold.domain.bench.ShelfCollectionCard
import com.cyanix.pixfold.domain.bench.ShelfSeriesGroup
import com.cyanix.pixfold.domain.bench.ShelfStatusKind
import com.cyanix.pixfold.domain.bench.TriageCandidate
import com.cyanix.pixfold.domain.bench.TriageGroupingMode
import com.cyanix.pixfold.domain.bench.buildBatchMetaRevisionSheet
import com.cyanix.pixfold.domain.bench.buildInitialBenchState
import com.cyanix.pixfold.domain.bench.buildShelfGroups
import com.cyanix.pixfold.domain.bench.buildTriageCandidates
import com.cyanix.pixfold.domain.bench.buildTriageTree
import com.cyanix.pixfold.domain.bench.changeCandidateKind
import com.cyanix.pixfold.domain.bench.computeBenchSummary
import com.cyanix.pixfold.domain.bench.confirmCandidate
import com.cyanix.pixfold.domain.bench.evaluateBatchRenameDesk
import com.cyanix.pixfold.domain.bench.ignoreCandidate
import com.cyanix.pixfold.domain.bench.isRenameRuleModified
import com.cyanix.pixfold.domain.bench.isSeriesFullySelected
import com.cyanix.pixfold.domain.bench.mergeCandidates
import com.cyanix.pixfold.domain.bench.reconcileShelfSelection
import com.cyanix.pixfold.domain.bench.restoreCandidate
import com.cyanix.pixfold.domain.bench.restoreSelectedCollectionsToTriage
import com.cyanix.pixfold.domain.bench.splitCandidate
import com.cyanix.pixfold.domain.comic.comicVolumesFrom
import com.cyanix.pixfold.domain.model.LangChoice
import com.cyanix.pixfold.domain.source.ProbedRole
import com.cyanix.pixfold.domain.source.ProbedSource
import com.cyanix.pixfold.domain.source.ProbedSourceKind
import com.cyanix.pixfold.domain.model.ImageCollection
import com.cyanix.pixfold.domain.model.NameComponent
import com.cyanix.pixfold.domain.model.NameComponentKind
import com.cyanix.pixfold.domain.model.NamingScheme
import com.cyanix.pixfold.domain.model.NamingState
import com.cyanix.pixfold.domain.model.SortField
import com.cyanix.pixfold.domain.model.SortKey
import com.cyanix.pixfold.domain.model.SortRule
import com.cyanix.pixfold.domain.model.SourceItem
import com.cyanix.pixfold.domain.model.defaultRule
import com.cyanix.pixfold.domain.organize.organizeStateOf
import com.cyanix.pixfold.domain.source.ArchiveEntryRef
import com.cyanix.pixfold.domain.source.ArchiveEntryUri
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * 针对 PITest 存活变异点的纯测试加固（不修改 `domain/src/main`）。
 *
 * 覆盖 `WorkspaceBenchStateKt`、`TriageTreeBuilderKt`、`ArchiveEntryUri` 与 `BatchRenameStateKt` 的边界条件。
 */
class DomainMutationHardeningTest {

    private fun img(colId: String, name: String, seed: Int = 1): SourceItem = SourceItem(
        id = "$colId-$name",
        collectionId = colId,
        dir = colId,
        baseName = name,
        ext = "jpg",
        sizeBytes = 100L,
        modifiedEpochMillis = 1_700_000_000_000L + seed,
        createdEpochMillis = null,
        seed = seed,
    )

    private fun folderCol(
        id: String,
        name: String = id,
        seriesKey: String = "",
        seriesName: String = "",
        images: List<SourceItem> = listOf(img(id, "001")),
    ): ImageCollection = ImageCollection(
        id = id,
        name = name,
        rootDirName = name,
        seriesKey = seriesKey,
        seriesName = seriesName,
        images = images,
    )

    private fun cbzCol(id: String, name: String = id, seriesKey: String = ""): ImageCollection = ImageCollection(
        id = id,
        name = name,
        rootDirName = "",
        seriesKey = seriesKey,
        seriesName = "",
        images = emptyList(),
        packedCbz = SourceItem(
            id = "$id-cbz",
            collectionId = id,
            dir = seriesKey,
            baseName = name,
            ext = "cbz",
            sizeBytes = 1024L,
            modifiedEpochMillis = 1_700_000_000_000L,
            createdEpochMillis = null,
            seed = 10,
            uri = "content://test/$id.cbz",
        ),
    )

    private fun zipCol(id: String, name: String = id, seriesKey: String = ""): ImageCollection = ImageCollection(
        id = id,
        name = name,
        rootDirName = "",
        seriesKey = seriesKey,
        seriesName = "",
        images = emptyList(),
        sourceZip = SourceItem(
            id = "$id-zip",
            collectionId = id,
            dir = seriesKey,
            baseName = name,
            ext = "zip",
            sizeBytes = 1024L,
            modifiedEpochMillis = 1_700_000_000_000L,
            createdEpochMillis = null,
            seed = 20,
            uri = "content://test/$id.zip",
        ),
    )

    // ---- WorkspaceBenchStateKt: splitCandidate & mergeCandidates ----

    @Test
    fun `splitCandidate handles missing id, single collection, and all target kinds`() {
        val cFolder = folderCol("f1", "Folder One", seriesKey = "s/a", images = listOf(img("f1", "001"), img("f1", "002")))
        val cEmpty = folderCol("e1", "Empty One", seriesKey = "s/a", images = emptyList())
        val cCbz = cbzCol("cbz1", "Packed.cbz")
        val cZip = zipCol("zip1", "Archive.zip")

        val multi = TriageCandidate(
            id = "m1",
            displayName = "Merged",
            parentPath = "parent",
            kind = CandidateKind.Series,
            collectionIds = listOf("f1", "e1", "cbz1", "zip1", "dir/missing"),
            imageCount = 2,
            volumeCount = 5,
            isHighConfidence = true,
            disposition = CandidateDisposition.Confirmed,
            coverItem = cFolder.images.first(),
        )
        val neighborBefore = TriageCandidate(
            id = "manual:split:f1",
            displayName = "Before",
            parentPath = "",
            kind = CandidateKind.LooseImages,
            collectionIds = listOf("other"),
            imageCount = 1,
            volumeCount = 1,
            isHighConfidence = true,
        )
        val single = TriageCandidate(
            id = "single",
            displayName = "Single",
            parentPath = "",
            kind = CandidateKind.LooseImages,
            collectionIds = listOf("f1"),
            imageCount = 2,
            volumeCount = 1,
            isHighConfidence = true,
        )
        val base = buildInitialBenchState("ws", emptyList()).copy(
            candidates = listOf(neighborBefore, multi, single),
        )

        // missing candidate id & size < 2 are no-ops
        assertSame(base, splitCandidate(base, "no-such", listOf(cFolder)))
        assertSame(base, splitCandidate(base, "single", listOf(cFolder)))

        val split = splitCandidate(base, "m1", listOf(cFolder, cEmpty, cCbz, cZip))
        assertEquals(7, split.candidates.size)
        assertEquals("manual:split:f1", split.candidates[0].id)
        assertEquals("single", split.candidates.last().id)

        val parts = split.candidates.subList(1, 6)
        // Unique ID collision avoided when "manual:split:f1" already exists
        assertTrue(parts[0].id != "manual:split:f1")
        assertEquals(CandidateKind.LooseImages, parts[0].kind)
        assertEquals(2, parts[0].imageCount)
        assertNotNull(parts[0].coverItem)
        assertTrue(parts[0].isHighConfidence)
        assertEquals(CandidateDisposition.Unconfirmed, parts[0].disposition)
        assertTrue(parts[0].isManualOverride)

        // Empty folder -> Pending, low confidence, no cover
        assertEquals(CandidateKind.Pending, parts[1].kind)
        assertEquals(0, parts[1].imageCount)
        assertFalse(parts[1].isHighConfidence)
        assertNull(parts[1].coverItem)

        // PackedCbz & ZipArchive -> archive kinds, null cover, high confidence
        assertEquals(CandidateKind.PackedCbz, parts[2].kind)
        assertNull(parts[2].coverItem)
        assertTrue(parts[2].isHighConfidence)
        assertEquals(CandidateKind.ZipArchive, parts[3].kind)
        assertNull(parts[3].coverItem)
        assertTrue(parts[3].isHighConfidence)

        // Missing collection -> Pending, fallback display name after '/', parentPath preserved
        assertEquals(CandidateKind.Pending, parts[4].kind)
        assertEquals("missing", parts[4].displayName)
        assertEquals("parent", parts[4].parentPath)
        assertFalse(parts[4].isHighConfidence)
        assertNull(parts[4].coverItem)
    }

    @Test
    fun `mergeCandidates enforces kind, parentPath, blank displayName, and cover rules`() {
        val cover = img("f2", "001")
        val cbzA = TriageCandidate("a", "A", "p1", CandidateKind.PackedCbz, listOf("ca"), 0, 1, true)
        val cbzB = TriageCandidate("b", "B", "p1", CandidateKind.PackedCbz, listOf("cb"), 0, 1, true)
        val zipA = TriageCandidate("z1", "Z1", "p1", CandidateKind.ZipArchive, listOf("cza"), 0, 1, true)
        val zipB = TriageCandidate("z2", "Z2", "p2", CandidateKind.ZipArchive, listOf("czb"), 0, 1, true)
        val f1 = TriageCandidate("f1", "F1", "p1", CandidateKind.LooseImages, listOf("cf1"), 3, 1, true, coverItem = null)
        val f2 = TriageCandidate("f2", "F2", "p2", CandidateKind.LooseImages, listOf("cf2"), 5, 1, true, coverItem = cover)

        val state = buildInitialBenchState("ws", emptyList()).copy(
            candidates = listOf(cbzA, cbzB, zipA, zipB, f1, f2),
        )
        // < 2 targets is a no-op
        assertSame(state, mergeCandidates(state, setOf("a")))

        // all CBZ with blank displayName falls back to first title & keeps shared parentPath
        val mergedCbz = mergeCandidates(state, setOf("a", "b"), displayName = "   ")
        val mCbz = mergedCbz.candidates.first()
        assertEquals(CandidateKind.PackedCbz, mCbz.kind)
        assertEquals("A", mCbz.displayName)
        assertEquals("p1", mCbz.parentPath)
        assertNull(mCbz.coverItem)
        assertEquals(2, mCbz.volumeCount)
        assertTrue(mCbz.isManualOverride)

        // all ZIP with distinct parentPaths clears parentPath
        val mergedZip = mergeCandidates(state, setOf("z1", "z2"), displayName = "Custom Zip")
        val mZip = mergedZip.candidates.first { it.isManualOverride }
        assertEquals(CandidateKind.ZipArchive, mZip.kind)
        assertEquals("Custom Zip", mZip.displayName)
        assertEquals("", mZip.parentPath)
        assertNull(mZip.coverItem)

        // mixed folder merges to Series and picks first non-null coverItem
        val mergedMixed = mergeCandidates(state, setOf("f1", "f2"))
        val mMixed = mergedMixed.candidates.last()
        assertEquals(CandidateKind.Series, mMixed.kind)
        assertEquals(8, mMixed.imageCount)
        assertEquals(cover, mMixed.coverItem)
        assertEquals("", mMixed.parentPath)
    }

    // ---- TriageTreeBuilderKt ----

    @Test
    fun `buildTriageCandidates handles empty, nesting threshold, empty series, and archives`() {
        assertTrue(buildTriageCandidates(emptyList(), TriageGroupingMode.ByDirectory).isEmpty())
        assertTrue(buildTriageCandidates(emptyList(), TriageGroupingMode.ByFilenamePrefix).isEmpty())

        val normalSeries = listOf(
            folderCol("n1", "Vol1", seriesKey = "author/series", seriesName = "MySeries"),
            folderCol("n2", "Vol2", seriesKey = "author/series", seriesName = "MySeries"),
        )
        val overNested = folderCol("ov1", "Deep", seriesKey = "a/b/c", seriesName = "")
        val emptySeries = folderCol("es1", "EmptyS", seriesKey = "empty/s", images = emptyList())
        val emptyLoose = folderCol("el1", "EmptyL", images = emptyList())
        val cbz = cbzCol("c1", "Book.cbz", seriesKey = "arc")
        val zip = zipCol("z1", "Book.zip", seriesKey = "arc")

        val byDir = buildTriageCandidates(
            normalSeries + listOf(overNested, emptySeries, emptyLoose, cbz, zip),
            TriageGroupingMode.ByDirectory,
        )
        assertEquals(CandidateKind.Series, byDir[0].kind)
        assertEquals("MySeries", byDir[0].displayName)
        assertEquals("author", byDir[0].parentPath)
        assertTrue(byDir[0].isHighConfidence)

        // > 1 slash -> Pending
        assertEquals(CandidateKind.Pending, byDir[1].kind)
        assertEquals("c", byDir[1].displayName)
        assertFalse(byDir[1].isHighConfidence)

        // 0 images -> Pending
        assertEquals(CandidateKind.Pending, byDir[2].kind)
        assertFalse(byDir[2].isHighConfidence)
        assertEquals(CandidateKind.Pending, byDir[3].kind)

        // Archives keep distinct kinds
        assertEquals(CandidateKind.PackedCbz, byDir[4].kind)
        assertEquals(CandidateKind.ZipArchive, byDir[5].kind)

        // Filename prefix grouping: case-insensitive merge + single member + parentPath
        val p1 = folderCol("p1", "Series_01", seriesKey = "same", images = listOf(img("p1", "Abc_001")))
        val p2 = folderCol("p2", "Series_02", seriesKey = "same", images = listOf(img("p2", "abc_002")))
        val solo = folderCol("s1", "Unique_01", seriesKey = "other", images = listOf(img("s1", "xyz_001")))
        val byPfx = buildTriageCandidates(listOf(p1, p2, solo, emptyLoose, cbz, zip), TriageGroupingMode.ByFilenamePrefix)
        assertEquals(CandidateKind.Series, byPfx[0].kind)
        assertEquals("same", byPfx[0].parentPath)
        assertEquals(2, byPfx[0].volumeCount)
        assertEquals(CandidateKind.LooseImages, byPfx[1].kind)
        assertEquals("other", byPfx[1].parentPath)
        assertEquals(CandidateKind.Pending, byPfx[2].kind)
        assertEquals(CandidateKind.PackedCbz, byPfx[3].kind)
        assertEquals(CandidateKind.ZipArchive, byPfx[4].kind)
    }

    // ---- ArchiveEntryUri ----

    @Test
    fun `ArchiveEntryUri round trips special characters and rejects malformed inputs`() {
        assertFalse(ArchiveEntryUri.isArchiveEntryUri(null))
        assertTrue(ArchiveEntryUri.isArchiveEntryUri("PIXFOLD-ARCHIVE://entry?archive=a&path=b"))

        val ref = ArchiveEntryRef(
            archiveUri = "content://com.android/tree/primary%3AComics%20~1.-_#",
            entryPath = "第01巻/画像 #1 ?%&+=\\001.jpg",
        )
        val encoded = ArchiveEntryUri.encode(ref)
        assertEquals(ref, ArchiveEntryUri.parse(encoded))
        assertTrue("~1.-_" in encoded)
        assertFalse(" " in encoded)

        // Reject malformed inputs
        val bad = listOf(
            null,
            "",
            "http://entry?archive=a&path=b",
            "pixfold-archive://wrong?archive=a&path=b",
            "pixfold-archive://entry?",
            "pixfold-archive://entry?archive=a&path=b#frag",
            "pixfold-archive://entry?archive&path=b",
            "pixfold-archive://entry?=a&path=b",
            "pixfold-archive://entry?archive=a&archive=c&path=b",
            "pixfold-archive://entry?archive=a&path=b&path=c",
            "pixfold-archive://entry?archive=a&path=b&extra=1",
            "pixfold-archive://entry?archive=&path=b",
            "pixfold-archive://entry?archive=a&path=",
            "pixfold-archive://entry?archive=%2&path=b",
            "pixfold-archive://entry?archive=%GG&path=b",
            "pixfold-archive://entry?archive=%2G&path=b",
            "pixfold-archive://entry?archive=%FF&path=b",
            "pixfold-archive://entry?archive=中文&path=b",
        )
        bad.forEach { uri ->
            assertNull(ArchiveEntryUri.parse(uri), "Expected null for malformed URI: $uri")
        }
    }

    // ---- BatchRenameStateKt ----

    @Test
    fun `evaluateBatchRenameDesk and isRenameRuleModified handle edge cases`() {
        val f1 = folderCol("f1", "Col1", images = listOf(img("f1", "IMG_001", 1), img("f1", "IMG_002", 2)))
        val f2 = folderCol("f2", "Col2", images = listOf(img("f2", "RAW_001", 3)))
        val arch = cbzCol("a1", "Book.cbz")
        val all = listOf(f1, f2, arch)
        val organize = organizeStateOf(listOf(f1, f2))

        // Empty MultiCollections falls back to all folder-only collections (archive excluded)
        val allSummary = evaluateBatchRenameDesk(
            allFolderCollections = all,
            scope = RenameScope.MultiCollections(emptyList()),
            organizeState = organize,
            namingState = NamingState(NamingScheme(rootDirName = "")),
        )
        assertEquals(2, allSummary.targetCollections.size)
        assertEquals(3, allSummary.totalCount)
        assertEquals(3, allSummary.changedCount)
        assertTrue(allSummary.hasActiveRule)
        assertTrue(allSummary.canPreviewChanges)

        // All components disabled -> hasActiveRule=false, canPreviewChanges=false
        val disabledState = NamingState(
            NamingScheme(
                rootDirName = "",
                components = listOf(NameComponent(NameComponentKind.ImageIndex, enabled = false)),
            ),
        )
        val disabledSummary = evaluateBatchRenameDesk(
            allFolderCollections = listOf(f1),
            scope = RenameScope.SingleCollection("f1"),
            organizeState = organizeStateOf(emptyList()),
            namingState = disabledState,
        )
        assertFalse(disabledSummary.hasActiveRule)
        assertFalse(disabledSummary.canPreviewChanges)

        // Conflict count when two items override to the exact same final name
        val conflictNaming = NamingState(
            scheme = NamingScheme(rootDirName = ""),
            overrides = mapOf(
                f1.images[0].id to "dup.jpg",
                f1.images[1].id to "dup.jpg",
            ),
        )
        val conflictSummary = evaluateBatchRenameDesk(
            allFolderCollections = listOf(f1),
            scope = RenameScope.SingleCollection("f1"),
            organizeState = organize,
            namingState = conflictNaming,
        )
        assertEquals(2, conflictSummary.conflictCount)

        // isRenameRuleModified edge cases
        val cleanNaming = NamingState(NamingScheme(rootDirName = "ignored"))
        assertFalse(isRenameRuleModified(cleanNaming, defaultRule()))
        val customSort = SortRule(listOf(SortKey(SortField.FileName, ascending = false)))
        assertTrue(isRenameRuleModified(cleanNaming, customSort))
        assertTrue(isRenameRuleModified(cleanNaming.copy(rootDirNameOverride = "Custom"), defaultRule()))
        assertTrue(isRenameRuleModified(disabledState, defaultRule()))
    }

    // ---- Sniper boundary tests for ArchiveEntryUri, WorkspaceBenchStateKt, TriageTreeBuilderKt ----

    @Test
    fun `ArchiveEntryUri verifies unreserved hex and DEL boundaries`() {
        val unreserved = "AZaz09-._~"
        val encoded = ArchiveEntryUri.encode(ArchiveEntryRef(unreserved, "path"))
        assertTrue("archive=$unreserved&" in encoded, "All RFC 3986 unreserved boundary chars stay literal: $encoded")

        // Neighbor reserved/punctuation chars must be percent-encoded
        for (ch in listOf('@', '[', '`', '{', '/', ':', ' ', ',')) {
            val enc = ArchiveEntryUri.encode(ArchiveEntryRef("a${ch}b", "p"))
            assertFalse("a${ch}b" in enc, "Char '$ch' must be percent-encoded: $enc")
            assertEquals("a${ch}b", ArchiveEntryUri.parse(enc)?.archiveUri)
        }

        // Exact hex digit boundaries: '0', '9', 'A', 'F', 'a', 'f'
        val hexRef = ArchiveEntryUri.parse("pixfold-archive://entry?archive=%30%39%41%46%61%66&path=%41")
        assertEquals(ArchiveEntryRef("09AFaf", "A"), hexRef)

        // Neighbor non-hex chars ('/', ':', '@', 'G', '`', 'g') must be rejected
        for (bad in listOf("%/0", "%:0", "%@0", "%G0", "%`0", "%g0", "%0/", "%0:", "%0@", "%0G", "%0`", "%0g")) {
            assertNull(ArchiveEntryUri.parse("pixfold-archive://entry?archive=$bad&path=p"), "Reject $bad")
        }

        // DEL (0x7F) is accepted; 0x80 literal is rejected; exact-end %41 accepted; truncated %4 rejected
        assertEquals("\u007F", ArchiveEntryUri.parse("pixfold-archive://entry?archive=\u007F&path=p")?.archiveUri)
        assertNull(ArchiveEntryUri.parse("pixfold-archive://entry?archive=\u0080&path=p"))
        assertNull(ArchiveEntryUri.parse("pixfold-archive://entry?archive=%4&path=p"))
        assertNull(ArchiveEntryUri.parse("pixfold-archive://entry?archive=a&path=%4"))

        // eqIndex == 0 vs eqIndex == 1
        assertNull(ArchiveEntryUri.parse("pixfold-archive://entry?=v&path=p"))
        assertNull(ArchiveEntryUri.parse("pixfold-archive://entry?a=v&path=p"))

        // Multibyte UTF-8 round-trip
        val multi = ArchiveEntryRef("content://x/é", "漢/字")
        assertEquals(multi, ArchiveEntryUri.parse(ArchiveEntryUri.encode(multi)))
    }

    @Test
    fun `buildShelfGroups handles archive buckets dedup cover overrides and missing comic info`() {
        val c1 = cbzCol("z1", "Vol 02.cbz", seriesKey = "arc/shared")
        val c2 = cbzCol("z2", "Vol 01.cbz", seriesKey = "arc/shared")
        val soloZip = zipCol("solo", "Solo.zip", seriesKey = "arc/solo")
        val looseImg = folderCol("l1", "Loose", images = listOf(img("l1", "001")))
        val collections = listOf(c2, c1, soloZip, looseImg)

        val candidates = listOf(
            TriageCandidate("k1", "Vol 02", "arc/shared", CandidateKind.PackedCbz, listOf("z1"), 0, 1, true, CandidateDisposition.Confirmed),
            TriageCandidate("k2", "Vol 01", "arc/shared", CandidateKind.PackedCbz, listOf("z2"), 0, 1, true, CandidateDisposition.Confirmed),
            // Duplicate collectionId "z2" must be deduplicated
            TriageCandidate("kdup", "Dup", "arc/shared", CandidateKind.PackedCbz, listOf("z2"), 0, 1, true, CandidateDisposition.Confirmed),
            TriageCandidate("ks", "Solo", "arc/solo", CandidateKind.ZipArchive, listOf("solo"), 0, 1, true, CandidateDisposition.Confirmed),
            TriageCandidate("kl", "Loose", "", CandidateKind.LooseImages, listOf("l1"), 1, 1, true, CandidateDisposition.Confirmed),
        )
        val probedMissing = ProbedSource(
            collectionId = "z1",
            sourceKind = ProbedSourceKind.Cbz,
            role = ProbedRole.Collection,
            entries = emptyList(),
            coverItem = img("z1", "cover"),
            pageCount = 12,
            hasComicInfo = false,
        )
        val state = buildInitialBenchState("ws", emptyList()).copy(candidates = candidates)
        val groups = buildShelfGroups(
            state = state,
            collections = collections,
            coverOverrideByCollectionId = mapOf("z1" to null),
            probedByCollectionId = mapOf("z1" to probedMissing),
        )
        assertEquals(2, groups.size)
        val sharedGroup = groups[0]
        assertEquals("series:arc/shared", sharedGroup.key)
        assertEquals("shared", sharedGroup.name)
        // Sorted by collections order: c2 (z2) before c1 (z1)
        assertEquals(listOf("z2", "z1"), sharedGroup.cards.map { it.collectionId })
        val z1Card = sharedGroup.cards[1]
        assertEquals(CollectionSourceKind.Cbz, z1Card.sourceKind)
        assertEquals(12, z1Card.imageCount)
        assertNull(z1Card.coverItem)
        assertEquals(ShelfStatusKind.MissingComicInfo, z1Card.status)

        val looseGroup = groups[1]
        assertTrue(looseGroup.isLooseGroup)
        assertEquals(listOf("solo", "l1"), looseGroup.cards.map { it.collectionId })
        assertEquals(CollectionSourceKind.Zip, looseGroup.cards[0].sourceKind)
    }

    @Test
    fun `confirm ignore restore changeKind and triple id collision`() {
        val f1 = folderCol("f1", "One")
        val f2 = folderCol("f2", "Two")
        val base = buildInitialBenchState("ws", listOf(f1, f2)).copy(
            candidates = listOf(
                TriageCandidate("manual:split:f1", "Existing1", "", CandidateKind.LooseImages, listOf("x1"), 1, 1, true),
                TriageCandidate("manual:split:f1#2", "Existing2", "", CandidateKind.LooseImages, listOf("x2"), 1, 1, true),
                TriageCandidate("m", "Merged", "", CandidateKind.Series, listOf("f1", "f2"), 2, 2, true),
            ),
        )
        // Split hits both "manual:split:f1" and "#2", forcing suffix increment to "#3"
        val split = splitCandidate(base, "m", listOf(f1, f2))
        assertTrue(split.candidates.any { it.id == "manual:split:f1#3" })

        // Confirming while unconfirmed remain keeps Triage; confirming last flips to Shelf
        val c1 = confirmCandidate(buildInitialBenchState("ws", listOf(f1, f2)), base.candidates[0].id)
        val afterFirst = confirmCandidate(base, "m")
        assertEquals(BenchSection.Triage, afterFirst.section)
        val afterIgnore1 = ignoreCandidate(afterFirst, "manual:split:f1")
        assertEquals(BenchSection.Triage, afterIgnore1.section)
        val afterIgnoreLast = ignoreCandidate(afterIgnore1, "manual:split:f1#2")
        assertEquals(BenchSection.Triage, afterIgnoreLast.section)
        // Confirming the last remaining unconfirmed candidate flips to Shelf
        val lastConfirmBase = ignoreCandidate(base, "manual:split:f1#2")
        val lastConfirmMid = confirmCandidate(lastConfirmBase, "m")
        assertEquals(BenchSection.Triage, lastConfirmMid.section)
        val lastConfirmDone = confirmCandidate(lastConfirmMid, "manual:split:f1")
        assertEquals(BenchSection.Shelf, lastConfirmDone.section)

        // Restore resets to Unconfirmed; changeKind flips kind
        val restored = restoreCandidate(afterIgnoreLast, "manual:split:f1")
        assertEquals(CandidateDisposition.Unconfirmed, restored.candidates.first().disposition)
        val changed = changeCandidateKind(restored, "manual:split:f1", CandidateKind.Series)
        assertEquals(CandidateKind.Series, changed.candidates.first().kind)
        // No-op paths for missing IDs
        assertEquals(c1, confirmCandidate(c1, "missing"))
        assertEquals(c1, ignoreCandidate(c1, "missing"))
        assertEquals(c1, restoreCandidate(c1, "missing"))
        assertEquals(c1, changeCandidateKind(c1, "missing", CandidateKind.Series))
    }

    @Test
    fun `triage builder prefix fallback and computeBenchSummary counts`() {
        // Title has separator with short 1-char prefix -> must NOT fall back to image prefix
        val shortTitleSep = folderCol("st1", "x_01", images = listOf(img("st1", "Same_001"), img("st1", "Same_002")))
        val shortTitleSep2 = folderCol("st2", "x_02", images = listOf(img("st2", "Same_003")))
        // Title has no separator -> falls back to common image prefix; disagreeing images do not merge
        val noSepMatch1 = folderCol("ns1", "Alpha", images = listOf(img("ns1", "Hero_001")))
        val noSepMatch2 = folderCol("ns2", "Beta", images = listOf(img("ns2", "hero_002")))
        val noSepMismatch = folderCol("nm1", "Gamma", images = listOf(img("nm1", "Foo_001"), img("nm1", "Bar_002")))
        val cbz = cbzCol("c1", "Vol.cbz", seriesKey = "dir/sub")
        val zip = zipCol("z1", "Vol.zip", seriesKey = "dir/sub")

        val byPrefix = buildTriageCandidates(
            listOf(shortTitleSep, shortTitleSep2, noSepMatch1, noSepMatch2, noSepMismatch, cbz, zip),
            TriageGroupingMode.ByFilenamePrefix,
        )
        // Only ns1 + ns2 should group into a Series
        val series = byPrefix.filter { it.kind == CandidateKind.Series }
        assertEquals(1, series.size)
        assertEquals(listOf("ns1", "ns2"), series.single().collectionIds)

        // Ignored filtering & empty tree
        val ignoredOnly = byPrefix.take(1).map { it.copy(disposition = CandidateDisposition.Ignored) }
        assertTrue(buildTriageTree(ignoredOnly, emptySet(), showIgnored = false).isEmpty())
        assertEquals(1, buildTriageTree(ignoredOnly, emptySet(), showIgnored = true).size)

        // computeBenchSummary counts including probed pageCount override
        val cols = listOf(shortTitleSep, cbz, zip)
        val state = buildInitialBenchState("ws", cols).copy(
            candidates = listOf(
                TriageCandidate("cand1", "One", "dir/sub", CandidateKind.LooseImages, listOf("st1"), 2, 1, true, CandidateDisposition.Confirmed),
                TriageCandidate("cand2", "Cbz", "dir/sub", CandidateKind.PackedCbz, listOf("c1"), 0, 1, true, CandidateDisposition.Unconfirmed),
            ),
        )
        val probedCbz = ProbedSource("c1", ProbedSourceKind.Cbz, ProbedRole.Collection, emptyList(), null, pageCount = 20, hasComicInfo = true)
        val summary = computeBenchSummary(cols, state, mapOf("c1" to probedCbz))
        assertEquals(3, summary.totalDirCount) // "dir", "dir/sub", "st1"
        assertEquals(2, summary.topLevelFolderCount) // "dir", "st1"
        assertEquals(22, summary.totalImageCount) // 2 + 20
        assertEquals(1, summary.packedCbzCount)
        assertEquals(1, summary.zipArchiveCount)
        assertEquals(1, summary.unconfirmedCount)
        assertEquals(1, summary.confirmedCollectionCount)
    }

    @Test
    fun `batchRename warningOnly and empty images plus ShelfBatchState boundaries`() {
        val f1 = folderCol("f1", "Col1", images = listOf(img("f1", "IMG_001", 1), img("f1", "IMG_002", 2)))
        val emptyCol = folderCol("empty", "EmptyCol", images = emptyList())
        val organize = organizeStateOf(listOf(f1, emptyCol))

        // Single non-conflicting override triggers ProposalWarningType.Overridden -> warningOnlyCount=1, conflictCount=0
        val overriddenSummary = evaluateBatchRenameDesk(
            allFolderCollections = listOf(f1),
            scope = RenameScope.SingleCollection("f1"),
            organizeState = organize,
            namingState = NamingState(
                scheme = NamingScheme(rootDirName = ""),
                overrides = mapOf(f1.images[0].id to "custom_001.jpg"),
            ),
        )
        assertEquals(1, overriddenSummary.warningOnlyCount)
        assertEquals(0, overriddenSummary.conflictCount)

        // Empty collection with active rule -> totalCount=0, hasActiveRule=true, canPreviewChanges=false
        val emptySummary = evaluateBatchRenameDesk(
            allFolderCollections = listOf(emptyCol),
            scope = RenameScope.SingleCollection("empty"),
            organizeState = organize,
            namingState = NamingState(NamingScheme(rootDirName = "")),
        )
        assertEquals(0, emptySummary.totalCount)
        assertTrue(emptySummary.hasActiveRule)
        assertFalse(emptySummary.canPreviewChanges)

        // ShelfBatchState: reconcileShelfSelection & isSeriesFullySelected
        val emptyGroup = ShelfSeriesGroup("g0", "Empty", false, emptyList())
        val card1 = ShelfCollectionCard("f1", "Col1", CollectionSourceKind.Folder, 2, "01", ShelfStatusKind.Ready, null)
        val card2 = ShelfCollectionCard("f2", "Col2", CollectionSourceKind.Folder, 2, "02", ShelfStatusKind.Ready, null)
        val group = ShelfSeriesGroup("g1", "Series", false, listOf(card1, card2))

        assertFalse(isSeriesFullySelected(setOf("f1", "f2"), emptyGroup))
        assertFalse(isSeriesFullySelected(setOf("f1"), group))
        assertTrue(isSeriesFullySelected(setOf("f1", "f2"), group))

        assertEquals(emptySet(), reconcileShelfSelection(emptySet(), listOf(group)))
        val exact = setOf("f1")
        assertSame(exact, reconcileShelfSelection(exact, listOf(group)))
        assertEquals(setOf("f1"), reconcileShelfSelection(setOf("f1", "stale"), listOf(group)))

        // restoreSelectedCollectionsToTriage
        val state = buildInitialBenchState("ws", listOf(f1)).copy(
            candidates = listOf(
                TriageCandidate("k1", "Col1", "", CandidateKind.LooseImages, listOf("f1"), 2, 1, true, CandidateDisposition.Confirmed),
                TriageCandidate("k2", "Col2", "", CandidateKind.LooseImages, listOf("f2"), 2, 1, true, CandidateDisposition.Confirmed),
            ),
        )
        assertSame(state, restoreSelectedCollectionsToTriage(state, emptySet()))
        val restored = restoreSelectedCollectionsToTriage(state, setOf("f1"))
        assertEquals(CandidateDisposition.Unconfirmed, restored.candidates[0].disposition)
        assertEquals(CandidateDisposition.Confirmed, restored.candidates[1].disposition)

        // buildBatchMetaRevisionSheet exercises series/writer/language/outputDir in formatMetaFieldValue
        val vol = comicVolumesFrom(listOf(f1), "ws") { false }.single().copy(
            series = "OldSeries",
            writer = "OldWriter",
            language = LangChoice.Zh,
            outputDir = "old/out",
        )
        val sheet = buildBatchMetaRevisionSheet(
            selectedVolumes = listOf(vol),
            draft = BatchMetaDraft(
                series = "NewSeries",
                writer = "NewWriter",
                language = LangChoice.Ja,
                outputDir = "new/out",
            ),
        )
        assertEquals(1, sheet.affectedVolumeCount)
        assertEquals(4, sheet.changedRowCount)
    }
}
