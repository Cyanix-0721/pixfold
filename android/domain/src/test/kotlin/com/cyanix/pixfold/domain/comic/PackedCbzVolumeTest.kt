package com.cyanix.pixfold.domain.comic

import com.cyanix.pixfold.domain.model.ComicVolume
import com.cyanix.pixfold.domain.model.ImageCollection
import com.cyanix.pixfold.domain.model.SourceItem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class PackedCbzVolumeTest {

    private val packed = ImageCollection(
        id = "[青水庵] 子産み島/子産み島2&3.cbz",
        name = "子産み島2&3",
        rootDirName = "子産み島2&3",
        images = emptyList(),
        seriesKey = "[青水庵] 子産み島",
        seriesName = "[青水庵] 子産み島",
        packedCbz = SourceItem(
            id = "content://tree/doc/x",
            collectionId = "[青水庵] 子産み島/子産み島2&3.cbz",
            dir = "",
            baseName = "子産み島2&3",
            ext = "cbz",
            sizeBytes = 1000L,
            modifiedEpochMillis = 5L,
            createdEpochMillis = null,
            seed = 1,
            uri = "content://tree/doc/x",
        ),
    )

    @Test
    fun `packed collection becomes a volume whose cbz file name is the real file name`() {
        val vols = comicVolumesFrom(listOf(packed), "test", OutputExistsProbe { false })
        val v = vols.single()
        assertEquals("子産み島2&3.cbz", v.cbzFileName)
        assertTrue(v.pages.isEmpty())
        assertEquals("[青水庵] 子産み島", v.seriesDir)
        assertEquals("[青水庵] 子産み島", v.outputDir)
        assertEquals(0, v.pageCount)
    }

    @Test
    fun `applyPackedPageCounts fills the count only for volumes without pages`() {
        val vol = comicVolumesFrom(listOf(packed), "test", OutputExistsProbe { false }).single()
        val filled = applyPackedPageCounts(listOf(vol)) { 42 }.single()
        assertEquals(42, filled.pageCount)
        assertEquals(42, filled.packedPageCount)
    }

    @Test
    fun `applyPackedPageCounts leaves unknown as unknown`() {
        val vol = comicVolumesFrom(listOf(packed), "test", OutputExistsProbe { false }).single()
        val same = applyPackedPageCounts(listOf(vol)) { null }.single()
        assertEquals(0, same.pageCount)
        assertEquals(null, same.packedPageCount)
    }
}