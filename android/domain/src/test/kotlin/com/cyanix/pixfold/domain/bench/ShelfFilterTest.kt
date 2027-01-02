package com.cyanix.pixfold.domain.bench

import com.cyanix.pixfold.domain.model.ComicVolume
import com.cyanix.pixfold.domain.model.ImageCollection
import com.cyanix.pixfold.domain.model.SourceItem
import com.cyanix.pixfold.domain.model.Suggestion
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ShelfFilterTest {

    private fun item(id: String, name: String): SourceItem {
        val base = name.substringBeforeLast('.', name)
        val ext = name.substringAfterLast('.', "")
        return SourceItem(
            id = id,
            collectionId = id.substringBefore('-'),
            dir = "series",
            baseName = base,
            ext = ext,
            sizeBytes = 1024L,
            modifiedEpochMillis = 1_000L,
            createdEpochMillis = 1_000L,
            seed = id.hashCode(),
            uri = "file:///tmp/$name",
        )
    }

    private fun volume(
        id: String,
        dirPath: String = "series/$id",
        title: String = "Title $id",
        series: String = "Series $id",
        writer: String = "Writer $id",
        volumeNo: Int? = 1,
        cbzFileName: String = "$id.cbz",
        tags: List<String> = emptyList(),
        sourceCbzFileName: String? = null,
    ) = ComicVolume(
        id = id,
        dirPath = dirPath,
        pages = listOf(item("$id-p1", "001.jpg")),
        titleSug = Suggestion(title, "dir"),
        seriesSug = Suggestion(series, "dir"),
        writerSug = Suggestion(writer, "dir"),
        volumeSug = Suggestion(volumeNo, "dir"),
        langSug = Suggestion(null, ""),
        outputDirSug = "out",
        outputExists = false,
        title = title,
        series = series,
        writer = writer,
        volume = volumeNo,
        cbzFileName = cbzFileName,
        outputDir = "out",
        tags = tags,
        sourceCbzFileName = sourceCbzFileName,
    )

    private fun card(
        id: String,
        title: String = id,
        sourceKind: CollectionSourceKind = CollectionSourceKind.Folder,
        status: ShelfStatusKind = ShelfStatusKind.Ready,
    ) = ShelfCollectionCard(
        collectionId = id,
        title = title,
        sourceKind = sourceKind,
        imageCount = 10,
        volumeMark = "01",
        status = status,
        coverItem = null,
    )

    @Test
    fun `isActive ignores blank query and detects every active filter dimension`() {
        assertFalse(ShelfFilterState().isActive)
        assertFalse(ShelfFilterState(query = "   \t ").isActive)
        assertTrue(ShelfFilterState(query = "foo").isActive)
        assertTrue(ShelfFilterState(statusFilter = ShelfSourceStatusFilter.FoldersOnly).isActive)
        assertTrue(ShelfFilterState(selectedGroupKey = "series:a").isActive)
        assertTrue(ShelfFilterState(requiredTags = setOf("FullColor")).isActive)
    }

    @Test
    fun `keyword query matches title, collection name, dirPath, series, writer, cbzFileName and tags case-insensitively`() {
        val g = ShelfSeriesGroup(
            key = "series:a",
            name = "Series A",
            isLooseGroup = false,
            cards = listOf(
                card("c1", title = "RawDirName"),
                card("c2", title = "SecondBook"),
            ),
        )
        val collections = mapOf(
            "c1" to ImageCollection("c1", "ColAlpha", "RootAlpha", listOf(item("i1", "001.jpg")), seriesName = "ParentAlpha"),
            "c2" to ImageCollection("c2", "ColBeta", "RootBeta", listOf(item("i2", "001.jpg"))),
        )
        val volumes = mapOf(
            "c1" to volume(
                id = "c1",
                dirPath = "AuthorX/VolumePathZ",
                title = "StarTitle",
                series = "GalaxySeries",
                writer = "KuroWriter",
                cbzFileName = "PackedFileName.cbz",
                tags = listOf("FullColor", "Tankobon"),
            ),
            "c2" to volume(
                id = "c2",
                dirPath = "Other/Path",
                title = "Moon",
                series = "Night",
                writer = "Shiro",
                cbzFileName = "Other.cbz",
                tags = listOf("Mono"),
            ),
        )

        listOf(
            "rawdirname",
            "colalpha",
            "volumepathz",
            "startitle",
            "galaxyseries",
            "kurowriter",
            "packedfilename",
            "fullcolor",
            "rootalpha",
            "parentalpha",
        ).forEach { q ->
            val result = filterShelfGroups(listOf(g), ShelfFilterState(query = q), collections, volumes)
            assertEquals(listOf("c1"), result.flatMap { it.cards }.map { it.collectionId }, "query=$q")
        }
    }

    @Test
    fun `status filter distinguishes folders, cbz, untagged, and pending issues including packed cbz`() {
        val g1 = ShelfSeriesGroup(
            key = "series:mix",
            name = "Mix",
            isLooseGroup = false,
            cards = listOf(
                card("folder_ok", sourceKind = CollectionSourceKind.Folder, status = ShelfStatusKind.Ready),
                card("folder_missing", sourceKind = CollectionSourceKind.Folder, status = ShelfStatusKind.MissingVolumeNumber),
                card("zip_missing", sourceKind = CollectionSourceKind.Zip, status = ShelfStatusKind.MissingComicInfo),
                card("cbz_ok", sourceKind = CollectionSourceKind.Cbz, status = ShelfStatusKind.PackedCbz),
                card("cbz_pending", sourceKind = CollectionSourceKind.Cbz, status = ShelfStatusKind.PackedCbz),
            ),
        )
        val collections = mapOf(
            "folder_ok" to ImageCollection("folder_ok", "folder_ok", "folder_ok", emptyList()),
            "folder_missing" to ImageCollection("folder_missing", "folder_missing", "folder_missing", emptyList()),
            "zip_missing" to ImageCollection("zip_missing", "zip_missing", "zip_missing", emptyList(), sourceZip = item("z1", "z.zip")),
            "cbz_ok" to ImageCollection("cbz_ok", "cbz_ok", "cbz_ok", emptyList(), packedCbz = item("p1", "ok.cbz")),
            "cbz_pending" to ImageCollection("cbz_pending", "cbz_pending", "cbz_pending", emptyList(), packedCbz = item("p2", "pend.cbz")),
        )
        val volumes = mapOf(
            "folder_ok" to volume("folder_ok", tags = listOf("Tagged")),
            "folder_missing" to volume("folder_missing", volumeNo = null, tags = emptyList()),
            "zip_missing" to volume("zip_missing", tags = emptyList()),
            "cbz_ok" to volume("cbz_ok", tags = listOf("Tagged"), sourceCbzFileName = "ok.cbz"),
            // Review Focus #1: card.status is PackedCbz, but writer is blank -> pendingIssues non-empty!
            "cbz_pending" to volume("cbz_pending", writer = "  ", tags = listOf("Tagged"), sourceCbzFileName = "pend.cbz"),
        )

        val folders = filterShelfGroups(listOf(g1), ShelfFilterState(statusFilter = ShelfSourceStatusFilter.FoldersOnly), collections, volumes)
        assertEquals(listOf("folder_ok", "folder_missing"), folders.flatMap { it.cards }.map { it.collectionId })

        val cbzOnly = filterShelfGroups(listOf(g1), ShelfFilterState(statusFilter = ShelfSourceStatusFilter.CbzOnly), collections, volumes)
        assertEquals(listOf("cbz_ok", "cbz_pending"), cbzOnly.flatMap { it.cards }.map { it.collectionId })

        val pending = filterShelfGroups(listOf(g1), ShelfFilterState(statusFilter = ShelfSourceStatusFilter.NeedsConfirmation), collections, volumes)
        assertEquals(listOf("folder_missing", "zip_missing", "cbz_pending"), pending.flatMap { it.cards }.map { it.collectionId })

        val untagged = filterShelfGroups(listOf(g1), ShelfFilterState(statusFilter = ShelfSourceStatusFilter.Untagged), collections, volumes)
        assertEquals(listOf("folder_missing", "zip_missing"), untagged.flatMap { it.cards }.map { it.collectionId })
    }

    @Test
    fun `requiredTags uses AND intersection case-insensitively and prunes empty groups preserving order`() {
        val g1 = ShelfSeriesGroup(
            key = "series:1",
            name = "One",
            isLooseGroup = false,
            cards = listOf(card("a"), card("b")),
        )
        val g2 = ShelfSeriesGroup(
            key = "series:2",
            name = "Two",
            isLooseGroup = false,
            cards = listOf(card("c")),
        )
        val g3 = ShelfSeriesGroup(
            key = "loose",
            name = "Loose",
            isLooseGroup = true,
            cards = listOf(card("d"), card("e")),
        )
        val volumes = mapOf(
            "a" to volume("a", tags = listOf("Color", "Doujin")),
            "b" to volume("b", tags = listOf("Color")),
            "c" to volume("c", tags = listOf("Doujin")),
            "d" to volume("d", tags = listOf("color", "doujin", "Chinese")),
            "e" to volume("e", tags = listOf("Chinese")),
        )

        val res = filterShelfGroups(
            unfilteredGroups = listOf(g1, g2, g3),
            filter = ShelfFilterState(requiredTags = setOf("COLOR", "doujin")),
            collectionsById = emptyMap(),
            volumeByCollectionId = volumes,
        )
        assertEquals(listOf("series:1", "loose"), res.map { it.key })
        assertEquals(listOf("a"), res[0].cards.map { it.collectionId })
        assertEquals(listOf("d"), res[1].cards.map { it.collectionId })

        val singleGroup = filterShelfGroups(
            unfilteredGroups = listOf(g1, g2, g3),
            filter = ShelfFilterState(selectedGroupKey = "series:2"),
            collectionsById = emptyMap(),
            volumeByCollectionId = volumes,
        )
        assertEquals(listOf("series:2"), singleGroup.map { it.key })
        assertEquals(listOf("c"), singleGroup.single().cards.map { it.collectionId })
    }

    @Test
    fun `reconcileShelfFilter clears stale selectedGroupKey and keeps valid one`() {
        val groups = listOf(
            ShelfSeriesGroup("series:1", "One", false, listOf(card("a"))),
        )
        assertEquals(
            "series:1",
            reconcileShelfFilter(ShelfFilterState(selectedGroupKey = "series:1"), groups).selectedGroupKey,
        )
        assertNull(
            reconcileShelfFilter(ShelfFilterState(selectedGroupKey = "series:gone"), groups).selectedGroupKey,
        )
    }

    @Test
    fun `availableShelfFilterTags ranks shelf frequency then favorites then saved then recent deduplicated`() {
        val groups = listOf(
            ShelfSeriesGroup("series:1", "One", false, listOf(card("a"), card("b"), card("c"))),
        )
        val volumes = mapOf(
            "a" to volume("a", tags = listOf("FreqTop", "Alpha")),
            "b" to volume("b", tags = listOf("freqtop", "Beta")),
            "c" to volume("c", tags = listOf("FreqTop", "Beta", "Alpha")),
        )
        val lib = TagLibraryState(
            savedTags = listOf(
                SavedTag(name = "SavedNormal", isFavorite = false, lastUsedAtEpochMs = 500L),
                SavedTag(name = "SavedFav", isFavorite = true, lastUsedAtEpochMs = 100L),
                SavedTag(name = "FREQTOP", isFavorite = true, lastUsedAtEpochMs = 999L),
            ),
            recentTags = listOf("RecentOne", "alpha", "RecentTwo"),
        )
        val ordered = availableShelfFilterTags(groups, volumes, lib)
        assertEquals(
            listOf("FreqTop", "Alpha", "Beta", "SavedFav", "SavedNormal", "RecentOne", "RecentTwo"),
            ordered,
        )
    }
}
