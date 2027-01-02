package com.cyanix.pixfold.domain.settings

import com.cyanix.pixfold.domain.bench.NamingTemplate
import com.cyanix.pixfold.domain.bench.SavedTag
import com.cyanix.pixfold.domain.bench.TAG_LIBRARY_MAX_RECENT
import com.cyanix.pixfold.domain.bench.TAG_LIBRARY_MAX_SAVED
import com.cyanix.pixfold.domain.bench.TagLibraryState
import com.cyanix.pixfold.domain.model.NameComponent
import com.cyanix.pixfold.domain.model.NameComponentKind
import com.cyanix.pixfold.domain.model.NamingScheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ConfigBackupTest {

    private fun scheme(rootDir: String = "", padding: Int = 3) = NamingScheme(
        rootDirName = rootDir,
        components = listOf(
            NameComponent(NameComponentKind.RootDir),
            NameComponent(NameComponentKind.ImageIndex),
        ),
        indexPadding = padding,
    )

    private fun tpl(
        id: String,
        name: String,
        rootDir: String = "",
        padding: Int = 3,
        isBuiltIn: Boolean = false,
        isFavorite: Boolean = false,
        lastUsed: Long = 100L,
        created: Long = 100L,
    ) = NamingTemplate(
        id = id,
        name = name,
        scheme = scheme(rootDir, padding),
        isBuiltIn = isBuiltIn,
        isFavorite = isFavorite,
        lastUsedAtEpochMs = lastUsed,
        createdAtEpochMs = created,
    )

    @Test
    fun `summarizeBackupBundle counts only user templates and deduplicated tags`() {
        val bundle = PixFoldBackupBundle(
            exportedAtEpochMs = 1_700_000_000_000L,
            appVersionName = "0.1.0",
            settings = PixFoldSettings(pureBlack = true),
            userTemplates = listOf(
                tpl("b1", "builtin", isBuiltIn = true),
                tpl("u1", "Custom 1"),
                tpl("u2", "custom 1"),
            ),
            tagLibrary = TagLibraryState(
                savedTags = listOf(
                    SavedTag("FullColor", isFavorite = true),
                    SavedTag("fullcolor"),
                    SavedTag("Doujin"),
                ),
                recentTags = listOf("RecentA", "doujin", "recenta", "RecentB"),
            ),
        )
        val summary = summarizeBackupBundle(bundle)
        assertEquals(1_700_000_000_000L, summary.exportedAtEpochMs)
        assertEquals("0.1.0", summary.appVersionName)
        assertEquals(1, summary.templateCount)
        assertEquals(2, summary.savedTagCount)
        assertEquals(2, summary.recentTagCount)
    }

    @Test
    fun `mergeKeep applies settings, merges templates and tags by name with favorite OR, strips rootDirName and resolves id collisions`() {
        val localTemplates = listOf(
            tpl("same-id", "Alpha", padding = 2, isFavorite = true, lastUsed = 200L, created = 50L),
            tpl("collide-id", "LocalOnly", padding = 4, isFavorite = false, lastUsed = 150L, created = 60L),
        )
        val importedTemplates = listOf(
            tpl("builtin:x", "IgnoredBuiltIn", isBuiltIn = true),
            // Same name (case/space insensitive) as Alpha, newer lastUsed -> takes imported padding=5, keeps favorite OR=true, strips rootDirName
            tpl("other-id", "  alpha ", rootDir = "SecretDir", padding = 5, isFavorite = false, lastUsed = 500L, created = 90L),
            // Different name but colliding id with LocalOnly -> must disambiguate id
            tpl("collide-id", "ImportedNew", rootDir = "Leak", padding = 3, isFavorite = true, lastUsed = 300L, created = 80L),
        )
        val localTags = TagLibraryState(
            savedTags = listOf(
                SavedTag("Color", isFavorite = true, lastUsedAtEpochMs = 200L, createdAtEpochMs = 50L),
                SavedTag("LocalTag", isFavorite = false, lastUsedAtEpochMs = 100L, createdAtEpochMs = 10L),
            ),
            recentTags = listOf("TempLocal", "SharedRecent"),
        )
        val importedTags = TagLibraryState(
            savedTags = listOf(
                SavedTag("color", isFavorite = false, lastUsedAtEpochMs = 900L, createdAtEpochMs = 80L),
                SavedTag("ImportedTag", isFavorite = true, lastUsedAtEpochMs = 400L, createdAtEpochMs = 40L),
            ),
            recentTags = listOf("sharedrecent", "localtag", "TempImported"),
        )
        val nextSettings = PixFoldSettings(pureBlack = true, diskCacheLimitMb = 1024)
        val bundle = PixFoldBackupBundle(
            exportedAtEpochMs = 1_000L,
            settings = nextSettings,
            userTemplates = importedTemplates,
            tagLibrary = importedTags,
        )

        val result = applyBackupRestore(
            currentSettings = PixFoldSettings(),
            currentTemplates = localTemplates,
            currentTagLibrary = localTags,
            bundle = bundle,
            mode = BackupRestoreMode.MergeKeep,
        )

        assertEquals(nextSettings, result.settings)
        // Templates: Alpha (updated), LocalOnly, ImportedNew (no builtin, unique ids, blank rootDirName)
        assertEquals(3, result.userTemplates.size)
        assertEquals(3, result.userTemplates.map { it.id }.toSet().size)
        val alpha = result.userTemplates.first { it.name.equals("alpha", ignoreCase = true) }
        assertTrue(alpha.isFavorite)
        assertEquals(5, alpha.scheme.indexPadding)
        assertEquals("", alpha.scheme.rootDirName)
        val importedNew = result.userTemplates.first { it.name == "ImportedNew" }
        assertEquals("", importedNew.scheme.rootDirName)
        assertTrue(importedNew.isFavorite)

        // Tags: favorite OR, minPositive createdAt, max lastUsedAt, recent excludes saved & deduplicated
        val color = result.tagLibrary.savedTags.first { it.name.equals("color", ignoreCase = true) }
        assertTrue(color.isFavorite)
        assertEquals(50L, color.createdAtEpochMs)
        assertEquals(900L, color.lastUsedAtEpochMs)
        assertEquals(3, result.tagLibrary.savedTags.size)
        assertEquals(listOf("sharedrecent", "TempImported", "TempLocal"), result.tagLibrary.recentTags)
    }

    @Test
    fun `overwriteAll replaces user templates and tag library, strips builtins and rootDirName, and caps limits`() {
        val localTemplates = listOf(tpl("old", "OldTpl"))
        val localTags = TagLibraryState(savedTags = listOf(SavedTag("OldTag")), recentTags = listOf("OldRecent"))

        val manySaved = (1..(TAG_LIBRARY_MAX_SAVED + 5)).map { idx ->
            SavedTag(
                name = "Tag$idx",
                isFavorite = idx == 1, // favorite oldest should survive eviction
                lastUsedAtEpochMs = idx.toLong(),
                createdAtEpochMs = idx.toLong(),
            )
        }
        val manyRecent = (1..(TAG_LIBRARY_MAX_RECENT + 4)).map { "Rec$it" }
        val bundle = PixFoldBackupBundle(
            exportedAtEpochMs = 2_000L,
            settings = PixFoldSettings(cleanCacheOnLaunch = false),
            userTemplates = listOf(
                tpl("b1", "BuiltIn", isBuiltIn = true),
                tpl("n1", "Fresh", rootDir = "ShouldBeCleared", padding = 2),
            ),
            tagLibrary = TagLibraryState(savedTags = manySaved, recentTags = manyRecent),
        )

        val result = applyBackupRestore(
            currentSettings = PixFoldSettings(),
            currentTemplates = localTemplates,
            currentTagLibrary = localTags,
            bundle = bundle,
            mode = BackupRestoreMode.OverwriteAll,
        )

        assertEquals(false, result.settings.cleanCacheOnLaunch)
        assertEquals(listOf("Fresh"), result.userTemplates.map { it.name })
        assertEquals("", result.userTemplates.single().scheme.rootDirName)
        assertEquals(TAG_LIBRARY_MAX_SAVED, result.tagLibrary.savedTags.size)
        assertTrue(result.tagLibrary.savedTags.any { it.name == "Tag1" }, "Favorite tag must survive cap eviction")
        assertEquals(TAG_LIBRARY_MAX_RECENT, result.tagLibrary.recentTags.size)
    }
}
