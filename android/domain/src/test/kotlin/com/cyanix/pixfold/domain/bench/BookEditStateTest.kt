package com.cyanix.pixfold.domain.bench

import com.cyanix.pixfold.domain.comic.comicVolumesFrom
import com.cyanix.pixfold.domain.model.ImageCollection
import com.cyanix.pixfold.domain.model.SourceItem
import com.cyanix.pixfold.domain.plan.buildPackagePlans
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BookEditStateTest {

    @Test
    fun `trailingNumberOf extracts trailing digits and returns null when absent`() {
        assertEquals(12, trailingNumberOf("page_012"))
        assertEquals(3, trailingNumberOf("IMG-003-final"))
        assertEquals(1, trailingNumberOf("001"))
        assertNull(trailingNumberOf("cover"))
        assertNull(trailingNumberOf(""))
    }

    @Test
    fun `buildReplacePairs matches by page order`() {
        val orig = samplePages("orig", listOf("001", "002", "003"))
        val reps = samplePages("hd", listOf("A_1", "A_2"))
        val pairs = buildReplacePairs(
            targets = orig.withIndex().toList(),
            replacements = reps,
            mode = ReplaceMatchMode.ByPageOrder,
        )
        assertEquals(listOf("hd-0", "hd-1", null), pairs.map { it.newItem?.id })
    }

    @Test
    fun `buildReplacePairs matches by trailing number and leaves unmatched null`() {
        val orig = samplePages("orig", listOf("page_001", "page_002", "cover"))
        val reps = samplePages("hd", listOf("hd_2", "hd_001", "hd_99"))
        val pairs = buildReplacePairs(
            targets = orig.withIndex().toList(),
            replacements = reps,
            mode = ReplaceMatchMode.ByTrailingNumber,
        )
        assertEquals(listOf("hd-1", "hd-0", null), pairs.map { it.newItem?.id })
    }

    @Test
    fun `overrideReplacePair updates only targeted entry`() {
        val orig = samplePages("orig", listOf("001", "002"))
        val reps = samplePages("hd", listOf("r1", "r2"))
        val base = buildReplacePairs(orig.withIndex().toList(), reps, ReplaceMatchMode.ByPageOrder)
        val overridden = overrideReplacePair(base, "orig-0", reps[1])
        val cleared = overrideReplacePair(overridden, "orig-1", null)
        assertEquals("hd-1", cleared[0].newItem?.id)
        assertNull(cleared[1].newItem)
    }

    @Test
    fun `applyReplacePairs marks Replaced badge and preserves original item`() {
        val orig = samplePages("orig", listOf("001", "002", "003"))
        val hd = samplePages("hd", listOf("hd_002"))
        val draft = initialBookEditDraft(orig)
        val pairs = buildReplacePairs(
            targets = listOf(IndexedValue(1, orig[1])),
            replacements = hd,
            mode = ReplaceMatchMode.ByPageOrder,
        )
        val next = applyReplacePairs(draft, pairs)
        assertEquals(1, next.replacedCount)
        assertEquals(0, next.addedCount)
        assertTrue(next.hasChanges)
        assertEquals(PageBadgeKind.Replaced, next.workingPages[1].badge)
        assertEquals("hd-0", next.workingPages[1].item.id)
        assertEquals("orig-1", next.workingPages[1].replacedOriginal?.id)
        assertEquals(listOf("hd-0"), next.editedOnlyPages.map { it.item.id })
    }

    @Test
    fun `applyAddPages supports after selection, end, and natural name sorting`() {
        val orig = samplePages("orig", listOf("001", "005", "010"))
        val draft = initialBookEditDraft(orig)
        val added = samplePages("add", listOf("002"))

        val atEnd = applyAddPages(draft, added, AddPagePlacement.AtEnd)
        assertEquals(listOf("orig-0", "orig-1", "orig-2", "add-0"), atEnd.workingPages.map { it.item.id })
        assertEquals(PageBadgeKind.Added, atEnd.workingPages.last().badge)

        val afterFirst = applyAddPages(draft, added, AddPagePlacement.AfterSelection, anchorPageId = "orig-0")
        assertEquals(listOf("orig-0", "add-0", "orig-1", "orig-2"), afterFirst.workingPages.map { it.item.id })

        val byName = applyAddPages(draft, added, AddPagePlacement.ByNaturalName)
        assertEquals(listOf("orig-0", "add-0", "orig-1", "orig-2"), byName.workingPages.map { it.item.id })
        assertEquals(1, byName.addedCount)
    }

    @Test
    fun `applyDeletePages counts only original deletions and applyBookEditToVolume updates pages`() {
        val orig = samplePages("orig", listOf("001", "002", "003"))
        val draftWithAdded = applyAddPages(
            initialBookEditDraft(orig),
            samplePages("add", listOf("004")),
            AddPagePlacement.AtEnd,
        )
        val afterDelete = applyDeletePages(draftWithAdded, setOf("orig-1", "add-0"))
        assertEquals(1, afterDelete.deletedCount)
        assertEquals(0, afterDelete.addedCount)
        assertEquals(listOf("orig-0", "orig-2"), afterDelete.workingPages.map { it.item.id })

        val col = ImageCollection(
            id = "c1",
            name = "Book",
            rootDirName = "Book",
            seriesKey = "",
            seriesName = "",
            images = orig,
        )
        val volume = comicVolumesFrom(listOf(col), "ws", { false }).single()
        val updated = applyBookEditToVolume(volume, afterDelete)
        assertEquals(listOf("orig-0", "orig-2"), updated.pages.map { it.id })
        assertEquals(listOf("orig-0", "orig-2"), updated.pageOrder.order.map { it.id })
        assertFalse(initialBookEditDraft(orig).hasChanges)

        // #r7-4 回归：归档初始 included=false，改书后必须置 included=true；删空所有页仍须保留 included=true 以显式失败而非静默 0/0/0
        val archiveVolume = volume.copy(pages = emptyList(), included = false)
        val repacked = applyBookEditToVolume(archiveVolume, afterDelete)
        assertTrue(repacked.included, "归档改书后必须置 included=true，否则 buildPackagePlans 返回空队列")
        val emptiedDraft = applyDeletePages(afterDelete, setOf("orig-0", "orig-2"))
        val emptied = applyBookEditToVolume(archiveVolume, emptiedDraft)
        assertTrue(emptied.pages.isEmpty())
        assertTrue(emptied.included, "删空所有页面后仍须保留 included=true，使重打包显式失败而非静默 0/0/0")
    }

    @Test
    fun `empty inputs targetIndex basePages and duplicate add or replace generate unique ids`() {
        val orig = samplePages("orig", listOf("001", "002"))
        val draft = initialBookEditDraft(orig)
        assertEquals(orig, draft.basePages)
        assertTrue(buildReplacePairs(emptyList(), orig, ReplaceMatchMode.ByPageOrder).isEmpty())
        assertEquals(draft, applyAddPages(draft, emptyList(), AddPagePlacement.AtEnd))
        assertEquals(draft, applyDeletePages(draft, emptySet()))

        // P0 #3 回归：连续两次添加同一个 SourceItem（相同 id / uri）不得产生重复 item.id
        val samePick = samplePages("picked", listOf("extra")).single()
        val addedOnce = applyAddPages(draft, listOf(samePick), AddPagePlacement.AtEnd)
        val addedTwice = applyAddPages(addedOnce, listOf(samePick), AddPagePlacement.AfterSelection, anchorPageId = "missing")
        assertEquals(2, addedTwice.addedCount)
        val idsAfterAdd = addedTwice.workingPages.map { it.item.id }
        assertEquals(idsAfterAdd.size, idsAfterAdd.toSet().size)
        // 删除第二个新增页不影响第一个新增页
        val afterDeleteOne = applyDeletePages(addedTwice, setOf(idsAfterAdd.last()))
        assertEquals(1, afterDeleteOne.addedCount)
        assertEquals(0, afterDeleteOne.deletedCount)
        assertEquals(3, afterDeleteOne.workingPages.size)

        // P0 #3 回归：替换预览把同一张候选图赋给两页时，结果中两页 item.id 互不相同
        val basePairs = buildReplacePairs(orig.withIndex().toList(), listOf(samePick), ReplaceMatchMode.ByPageOrder)
        assertEquals(listOf(0, 1), basePairs.map { it.targetIndex })
        val bothSame = overrideReplacePair(basePairs, "orig-1", samePick)
        val replaced = applyReplacePairs(draft, bothSame)
        assertEquals(2, replaced.replacedCount)
        val replacedIds = replaced.workingPages.map { it.item.id }
        assertEquals(2, replacedIds.toSet().size)
        assertEquals(samePick.uri, replaced.workingPages[0].item.uri)
        assertEquals(samePick.uri, replaced.workingPages[1].item.uri)
    }

    @Test
    fun `applyBookEditToVolume clears stale packedPageCount for archive repack`() {
        val orig = samplePages("arch", (1..21).map { it.toString().padStart(3, '0') })
        val added = samplePages("extra", listOf("022", "023"))
        val draft = applyAddPages(initialBookEditDraft(orig), added, AddPagePlacement.AtEnd)
        val col = ImageCollection(
            id = "arch-1",
            name = "Book",
            rootDirName = "Book",
            seriesKey = "",
            seriesName = "",
            images = emptyList(),
        )
        val archiveVolume = comicVolumesFrom(listOf(col), "ws", { true })
            .single()
            .copy(packedPageCount = 21, included = false)

        val edited = applyBookEditToVolume(archiveVolume, draft)

        assertEquals(23, edited.pageCount, "改书后 pageCount 必须反映编辑后的 23 页，而非旧 packedPageCount=21")
        assertEquals(23, buildPackagePlans(listOf(edited)).single().pageCount)
    }

    private fun samplePages(prefix: String, names: List<String>): List<SourceItem> =
        names.mapIndexed { idx, base ->
            SourceItem(
                id = "$prefix-$idx",
                collectionId = "c1",
                dir = "Book",
                baseName = base,
                ext = "jpg",
                sizeBytes = 1024L,
                modifiedEpochMillis = 1_700_000_000_000L + idx,
                createdEpochMillis = null,
                seed = idx,
            )
        }
}
