package com.cyanix.pixfold.data

import android.content.Context
import androidx.core.content.edit
import com.cyanix.pixfold.domain.bench.SavedTag
import com.cyanix.pixfold.domain.bench.TagLibraryState
import com.cyanix.pixfold.domain.bench.TagLibraryStore
import com.cyanix.pixfold.domain.comic.normalizeTags
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * 常用标签库持久化（SharedPreferences + JSON，跨工作区共享）。
 *
 * 与 [SharedPrefsNamingTemplateStore] 同构：
 * - `ignoreUnknownKeys = true`，保障升降级兼容；
 * - 损坏 JSON 静默回退为空状态，绝不在冷启动/组合期崩溃。
 */
class SharedPrefsTagLibraryStore(context: Context) : TagLibraryStore {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun load(): TagLibraryState {
        val raw = prefs.getString(KEY_LIBRARY, null)
        if (raw.isNullOrEmpty()) return TagLibraryState()
        val decoded = runCatching {
            json.decodeFromString<StoredTagLibrary>(raw)
        }.getOrNull() ?: return TagLibraryState()
        return decoded.toDomain()
    }

    override fun save(state: TagLibraryState) {
        val encoded = json.encodeToString(StoredTagLibrary.of(state))
        prefs.edit { putString(KEY_LIBRARY, encoded) }
    }

    @Serializable
    private data class StoredSavedTag(
        val name: String,
        val isFavorite: Boolean = false,
        val lastUsedAtEpochMs: Long = 0L,
        val createdAtEpochMs: Long = 0L,
    ) {
        fun toDomain(): SavedTag? {
            val trimmed = name.trim()
            if (trimmed.isEmpty()) return null
            return SavedTag(
                name = trimmed,
                isFavorite = isFavorite,
                lastUsedAtEpochMs = lastUsedAtEpochMs,
                createdAtEpochMs = createdAtEpochMs,
            )
        }

        companion object {
            fun of(tag: SavedTag) = StoredSavedTag(
                name = tag.name.trim(),
                isFavorite = tag.isFavorite,
                lastUsedAtEpochMs = tag.lastUsedAtEpochMs,
                createdAtEpochMs = tag.createdAtEpochMs,
            )
        }
    }

    @Serializable
    private data class StoredTagLibrary(
        val savedTags: List<StoredSavedTag> = emptyList(),
        val recentTags: List<String> = emptyList(),
    ) {
        fun toDomain(): TagLibraryState = TagLibraryState(
            savedTags = savedTags.mapNotNull { it.toDomain() },
            recentTags = normalizeTags(recentTags),
        )

        companion object {
            fun of(state: TagLibraryState) = StoredTagLibrary(
                savedTags = state.savedTags.map { StoredSavedTag.of(it) },
                recentTags = normalizeTags(state.recentTags),
            )
        }
    }

    private companion object {
        const val PREFS_NAME = "pixfold_tag_library"
        const val KEY_LIBRARY = "tag_library_v1"

        val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }
    }
}
