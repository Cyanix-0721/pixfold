package com.cyanix.pixfold.domain.settings

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DiskCachePolicyTest {

    private fun entry(
        id: String,
        sizeMb: Long,
        ageMillis: Long,
        now: Long = 10_000_000_000L,
        kind: DiskCacheEntryKind = DiskCacheEntryKind.ShareBatch,
    ): DiskCacheEntry = DiskCacheEntry(
        id = id,
        sizeBytes = sizeMb * 1024L * 1024L,
        lastModifiedMillis = now - ageMillis,
        kind = kind,
    )

    @Test
    fun `defaults match approved spec`() {
        val defaults = PixFoldSettings()
        assertEquals(true, defaults.cleanCacheOnLaunch)
        assertEquals(null, defaults.diskCacheLimitMb)
        assertEquals(listOf(null, 256, 512, 1024, 2048, 5120), DiskCacheLimitPresets.optionsMb)
    }

    @Test
    fun `cleanOnLaunch false deletes nothing by launch even for very old entries`() {
        val entries = listOf(entry("share:old", sizeMb = 50, ageMillis = 365L * 86_400_000L))
        val toDelete = selectDiskCacheEntriesToDelete(
            entries = entries,
            cleanOnLaunch = false,
            limitMb = null,
            isAppLaunch = true,
        )
        assertTrue(toDelete.isEmpty())
    }

    @Test
    fun `cleanOnLaunch true clears all unprotected entries on app launch only`() {
        val entries = listOf(
            entry("share:a", sizeMb = 10, ageMillis = 1_000L),
            entry("share:current", sizeMb = 20, ageMillis = 500L),
            entry("repack:tmp1", sizeMb = 30, ageMillis = 100L, kind = DiskCacheEntryKind.RepackStage),
            entry("repack:live", sizeMb = 40, ageMillis = 100L, kind = DiskCacheEntryKind.RepackStage),
        )
        val launchDelete = selectDiskCacheEntriesToDelete(
            entries = entries,
            cleanOnLaunch = true,
            limitMb = null,
            isAppLaunch = true,
            protectedIds = setOf("share:current"),
            skipIds = setOf("repack:live"),
        )
        assertEquals(setOf("share:a", "repack:tmp1"), launchDelete.toSet())

        val runtimeDelete = selectDiskCacheEntriesToDelete(
            entries = entries,
            cleanOnLaunch = true,
            limitMb = null,
            isAppLaunch = false,
        )
        assertTrue(runtimeDelete.isEmpty())
    }

    @Test
    fun `size limit evicts oldest deletable entries while counting protected and skipped bytes`() {
        val entries = listOf(
            entry("share:protected_big", sizeMb = 200, ageMillis = 900_000L),
            entry("repack:live", sizeMb = 100, ageMillis = 800_000L, kind = DiskCacheEntryKind.RepackStage),
            entry("share:oldest", sizeMb = 120, ageMillis = 700_000L),
            entry("share:tie_b", sizeMb = 120, ageMillis = 500_000L),
            entry("share:tie_a", sizeMb = 120, ageMillis = 500_000L),
            entry("share:newest", sizeMb = 50, ageMillis = 100_000L),
        )
        val toDelete = selectDiskCacheEntriesToDelete(
            entries = entries,
            cleanOnLaunch = false,
            limitMb = 512,
            isAppLaunch = false,
            protectedIds = setOf("share:protected_big"),
            skipIds = setOf("repack:live"),
        )
        assertEquals(listOf("share:oldest", "share:tie_a"), toDelete)
    }

    @Test
    fun `size limit never deletes protected entries even if protected alone exceeds limit`() {
        val entries = listOf(
            entry("share:current", sizeMb = 400, ageMillis = 10_000L),
            entry("share:old", sizeMb = 50, ageMillis = 20_000L),
        )
        val toDelete = selectDiskCacheEntriesToDelete(
            entries = entries,
            cleanOnLaunch = false,
            limitMb = 256,
            isAppLaunch = false,
            protectedIds = setOf("share:current"),
        )
        assertEquals(listOf("share:old"), toDelete)
    }
}
