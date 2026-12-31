package com.cyanix.pixfold.data

import android.content.Context
import androidx.core.content.edit
import androidx.test.core.app.ApplicationProvider
import com.cyanix.pixfold.domain.bench.SavedTag
import com.cyanix.pixfold.domain.bench.TagLibraryState
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SharedPrefsTagLibraryStoreTest {

    private companion object {
        const val PREFS_NAME = "pixfold_tag_library"
        const val KEY_LIBRARY = "tag_library_v1"
    }

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        prefs().edit(commit = true) { clear() }
    }

    private fun prefs() = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun store() = SharedPrefsTagLibraryStore(context)

    @Test
    fun `missing and corrupt prefs return empty state`() {
        assertEquals(TagLibraryState(), store().load())

        prefs().edit(commit = true) { putString(KEY_LIBRARY, "{broken") }
        assertEquals(TagLibraryState(), store().load())

        prefs().edit(commit = true) { putString(KEY_LIBRARY, "") }
        assertEquals(TagLibraryState(), store().load())
    }

    @Test
    fun `round trips saved and recent tags and ignores unknown json fields`() {
        val state = TagLibraryState(
            savedTags = listOf(
                SavedTag(name = "全彩", isFavorite = true, lastUsedAtEpochMs = 200L, createdAtEpochMs = 100L),
                SavedTag(name = "Short", isFavorite = false, lastUsedAtEpochMs = 150L, createdAtEpochMs = 120L),
            ),
            recentTags = listOf("临时", "Draft"),
        )
        store().save(state)
        assertEquals(state, store().load())

        prefs().edit(commit = true) {
            putString(
                KEY_LIBRARY,
                """{"savedTags":[{"name":"漢化","isFavorite":true,"futureFlag":42}],"recentTags":["temp"],"extra":true}""",
            )
        }
        val loaded = store().load()
        assertEquals(1, loaded.savedTags.size)
        assertEquals("漢化", loaded.savedTags.single().name)
        assertTrue(loaded.savedTags.single().isFavorite)
        assertEquals(listOf("temp"), loaded.recentTags)
    }
}
