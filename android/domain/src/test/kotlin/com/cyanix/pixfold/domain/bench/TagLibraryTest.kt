package com.cyanix.pixfold.domain.bench

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TagLibraryTest {

    @Test
    fun `addSavedTags splits deduplicates refreshes timestamp and clears recent`() {
        val initial = TagLibraryState(
            savedTags = listOf(SavedTag(name = "Color", isFavorite = true, lastUsedAtEpochMs = 10L, createdAtEpochMs = 5L)),
            recentTags = listOf("短篇", "color"),
        )
        val next = addSavedTags(initial, "color, 短篇， 汉化", nowEpochMs = 100L)

        assertEquals(listOf("Color", "短篇", "汉化"), next.savedTags.map { it.name })
        assertEquals(100L, next.savedTags[0].lastUsedAtEpochMs)
        assertTrue(next.savedTags[0].isFavorite)
        assertEquals(5L, next.savedTags[0].createdAtEpochMs)
        assertEquals(100L, next.savedTags[1].createdAtEpochMs)
        assertTrue(next.recentTags.isEmpty(), "已入库标签应从 recentTags 移除")
    }

    @Test
    fun `addSavedTags evicts oldest non favorite when exceeding max 200`() {
        val fav = SavedTag(name = "Fav", isFavorite = true, lastUsedAtEpochMs = 1L, createdAtEpochMs = 1L)
        val items = (1..TAG_LIBRARY_MAX_SAVED).map { idx ->
            if (idx == 1) fav else SavedTag(name = "T$idx", lastUsedAtEpochMs = idx.toLong(), createdAtEpochMs = idx.toLong())
        }
        val next = addSavedTags(TagLibraryState(savedTags = items), "NewTag", nowEpochMs = 999L)

        assertEquals(TAG_LIBRARY_MAX_SAVED, next.savedTags.size)
        assertTrue(next.savedTags.any { it.name == "Fav" }, "收藏标签不应被最先淘汰")
        assertFalse(next.savedTags.any { it.name == "T2" }, "最久未用的非收藏项应被淘汰")
        assertTrue(next.savedTags.any { it.name == "NewTag" })
    }

    @Test
    fun `removeSavedTag clears matching recent and does not mutate external lists`() {
        val externalVolumeTags = listOf("全彩", "短篇")
        val state = TagLibraryState(
            savedTags = listOf(SavedTag("全彩"), SavedTag("汉化")),
            recentTags = listOf("full", "全彩", "临时"),
        )
        val next = removeSavedTag(state, "全彩")

        assertEquals(listOf("汉化"), next.savedTags.map { it.name })
        assertEquals(listOf("full", "临时"), next.recentTags)
        assertEquals(listOf("全彩", "短篇"), externalVolumeTags)
    }

    @Test
    fun `recordTagUsage updates saved timestamps and caps unstored recents at 12`() {
        var state = TagLibraryState(
            savedTags = listOf(SavedTag("全彩", lastUsedAtEpochMs = 1L)),
        )
        state = recordTagUsage(state, (1..15).map { "R$it" } + "全彩", nowEpochMs = 50L)

        assertEquals(50L, state.savedTags.single().lastUsedAtEpochMs)
        assertEquals(TAG_LIBRARY_MAX_RECENT, state.recentTags.size)
        assertEquals("R15", state.recentTags.first())
        assertFalse(state.recentTags.contains("全彩"))
        assertFalse(state.recentTags.contains("R1"))
    }

    @Test
    fun `toggleFavoriteTag removeRecentTag and quickPickTags ordering`() {
        var state = TagLibraryState(
            savedTags = listOf(
                SavedTag("OldNormal", isFavorite = false, lastUsedAtEpochMs = 50L, createdAtEpochMs = 1L),
                SavedTag("FavOld", isFavorite = true, lastUsedAtEpochMs = 10L, createdAtEpochMs = 2L),
                SavedTag("FavNew", isFavorite = true, lastUsedAtEpochMs = 80L, createdAtEpochMs = 3L),
                SavedTag("NewNormal", isFavorite = false, lastUsedAtEpochMs = 90L, createdAtEpochMs = 4L),
            ),
            recentTags = listOf("Recent1", "Recent2"),
        )
        val quick = quickPickTags(state, excludeTags = listOf("favold", "recent1"), maxCount = 4)
        assertEquals(listOf("FavNew", "NewNormal", "OldNormal", "Recent2"), quick)

        state = toggleFavoriteTag(state, "NewNormal")
        assertTrue(state.savedTags.first { it.name == "NewNormal" }.isFavorite)

        state = removeRecentTag(state, "recent1")
        assertEquals(listOf("Recent2"), state.recentTags)
    }

    @Test
    fun `quickPickTags handles zero maxCount, truncation inside savedTags and recentTags, and recordTagUsage filters saved from recent`() {
        val state = TagLibraryState(
            savedTags = listOf(
                SavedTag("Fav1", isFavorite = true, lastUsedAtEpochMs = 30L),
                SavedTag("Saved2", isFavorite = false, lastUsedAtEpochMs = 20L),
            ),
            recentTags = listOf("Fav1", "RecA", "RecB", "RecC"),
        )
        assertEquals(emptyList(), quickPickTags(state, maxCount = 0))
        assertEquals(listOf("Fav1"), quickPickTags(state, maxCount = 1))
        assertEquals(listOf("Fav1", "Saved2", "RecA"), quickPickTags(state, maxCount = 3))

        val recorded = recordTagUsage(state, listOf("RecNew"), nowEpochMs = 99L)
        assertEquals(listOf("RecNew", "RecA", "RecB", "RecC"), recorded.recentTags)
    }
}
