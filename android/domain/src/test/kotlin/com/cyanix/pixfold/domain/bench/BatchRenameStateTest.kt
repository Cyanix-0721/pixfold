package com.cyanix.pixfold.domain.bench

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
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BatchRenameStateTest {

    @Test
    fun `evaluateBatchRenameDesk computes single and multi scope summaries and excludes archives`() {
        val folderA = sampleFolder("a", "BookA", listOf("raw_1", "raw_2"))
        val folderB = sampleFolder("b", "BookB", listOf("BookB_001"))
        val archive = ImageCollection(
            id = "cbz",
            name = "BookC",
            rootDirName = "BookC",
            images = emptyList(),
            packedCbz = SourceItem(
                id = "cbz-f",
                collectionId = "cbz",
                dir = "",
                baseName = "BookC",
                ext = "cbz",
                sizeBytes = 500L,
                modifiedEpochMillis = 10L,
                createdEpochMillis = null,
                seed = 9,
                uri = "content://test/bookc.cbz",
            ),
        )
        val organize = organizeStateOf(listOf(folderA, folderB))
        val naming = NamingState(NamingScheme(rootDirName = "BookA"))

        val single = evaluateBatchRenameDesk(
            allFolderCollections = listOf(folderA, folderB, archive),
            scope = RenameScope.SingleCollection("a"),
            organizeState = organize,
            namingState = naming,
        )
        assertEquals(2, single.totalCount)
        assertEquals(2, single.changedCount)
        assertEquals(0, single.conflictCount)
        assertTrue(single.hasActiveRule)
        assertTrue(single.canPreviewChanges)

        val multi = evaluateBatchRenameDesk(
            allFolderCollections = listOf(folderA, folderB, archive),
            scope = RenameScope.MultiCollections(listOf("a", "b", "cbz")),
            organizeState = organize,
            namingState = naming,
        )
        assertEquals(listOf("a", "b"), multi.targetCollections.map { it.id })
        assertEquals(3, multi.totalCount)
        assertEquals(2, multi.changedCount)
        assertTrue(multi.canPreviewChanges)
    }

    @Test
    fun `zero state disables preview when no naming components are enabled`() {
        val folderA = sampleFolder("a", "BookA", listOf("raw_1"))
        val organize = organizeStateOf(listOf(folderA))
        val emptyNaming = NamingState(
            scheme = NamingScheme(
                rootDirName = "BookA",
                components = listOf(
                    NameComponent(NameComponentKind.RootDir, enabled = false),
                    NameComponent(NameComponentKind.ImageIndex, enabled = false),
                ),
            ),
        )

        val summary = evaluateBatchRenameDesk(
            allFolderCollections = listOf(folderA),
            scope = RenameScope.SingleCollection("a"),
            organizeState = organize,
            namingState = emptyNaming,
        )
        assertFalse(summary.hasActiveRule)
        assertFalse(summary.canPreviewChanges)
    }

    @Test
    fun `isRenameRuleModified ignores unoverridden rootDirName and detects scheme or sort changes`() {
        val clean = NamingState(NamingScheme(rootDirName = "DifferentCollectionTitle"))
        assertFalse(isRenameRuleModified(clean, defaultRule()))

        val withRootOverride = clean.copy(rootDirNameOverride = "Custom")
        assertTrue(isRenameRuleModified(withRootOverride, defaultRule()))

        val withPaddingChange = clean.copy(scheme = clean.scheme.copy(indexPadding = 2))
        assertTrue(isRenameRuleModified(withPaddingChange, defaultRule()))

        val customSort = SortRule(listOf(SortKey(SortField.Size, ascending = false)))
        assertTrue(isRenameRuleModified(clean, customSort))
    }

    @Test
    fun `evaluateBatchRenameDesk counts conflicts warnings skipped and empty multi scope`() {
        val folderA = sampleFolder("a", "BookA", listOf("raw_1", "raw_2"))
        val folderB = sampleFolder("b", "BookB", listOf("BookB_001"))
        val organize = organizeStateOf(listOf(folderA, folderB))
        // 空 MultiCollections 范围应回退到全部文件夹集合
        val allScope = evaluateBatchRenameDesk(
            allFolderCollections = listOf(folderA, folderB),
            scope = RenameScope.MultiCollections(emptyList()),
            organizeState = organize,
            namingState = NamingState(NamingScheme(rootDirName = "BookA")),
        )
        assertEquals(listOf("a", "b"), allScope.targetCollections.map { it.id })
        assertEquals(3, allScope.totalCount)
        assertEquals(0, allScope.skippedCount)
        assertEquals(2, allScope.changedCount)
        assertEquals("a", allScope.rows.first().collectionId)
        assertEquals("BookA", allScope.rows.first().collectionTitle)

        // 覆盖两张为同名，触发 conflictCount = 2 与 skippedCount = 2
        val conflictNaming = NamingState(
            scheme = NamingScheme(rootDirName = "BookA"),
            overrides = mapOf(
                "a-0" to "dup.jpg",
                "a-1" to "dup.jpg",
            ),
        )
        val conflictDesk = evaluateBatchRenameDesk(
            allFolderCollections = listOf(folderA),
            scope = RenameScope.SingleCollection("a"),
            organizeState = organize,
            namingState = conflictNaming,
        )
        assertEquals(2, conflictDesk.conflictCount)
        assertEquals(0, conflictDesk.warningOnlyCount)
        assertEquals(2, conflictDesk.skippedCount)
        assertEquals(2, conflictDesk.changedCount)
    }

    private fun sampleFolder(id: String, name: String, baseNames: List<String>) = ImageCollection(
        id = id,
        name = name,
        rootDirName = name,
        images = baseNames.mapIndexed { idx, base ->
            SourceItem(
                id = "$id-$idx",
                collectionId = id,
                dir = name,
                baseName = base,
                ext = "jpg",
                sizeBytes = 100L + idx,
                modifiedEpochMillis = 100L + idx,
                createdEpochMillis = null,
                seed = idx,
            )
        },
    )
}
