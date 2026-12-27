package com.cyanix.pixfold.domain.bench

import com.cyanix.pixfold.domain.model.ImageCollection
import com.cyanix.pixfold.domain.model.NameComponent
import com.cyanix.pixfold.domain.model.NameComponentKind
import com.cyanix.pixfold.domain.model.NamingScheme
import com.cyanix.pixfold.domain.model.NamingState
import com.cyanix.pixfold.domain.model.SourceItem
import com.cyanix.pixfold.domain.model.effectiveScheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NamingTemplateTest {

    @Test
    fun `templates always strip rootDirName so no workspace data is stored`() {
        val rawScheme = NamingScheme(
            rootDirName = "[SecretAuthor] MyBook",
            components = listOf(
                NameComponent(NameComponentKind.RootDir),
                NameComponent(NameComponentKind.ImageIndex),
            ),
            indexPadding = 2,
        )
        val created = createUserNamingTemplate(
            id = "tpl-1",
            name = "两位序号",
            scheme = rawScheme,
            nowEpochMs = 1_000L,
        )
        assertEquals("", created.scheme.rootDirName)

        val store = InMemoryNamingTemplateStore()
        store.saveUserTemplates(listOf(created.copy(scheme = rawScheme)))
        assertEquals("", store.loadUserTemplates().single().scheme.rootDirName)
    }

    @Test
    fun `applying template clears rootDirNameOverride and preserves per item overrides`() {
        val colA = sampleFolder("a", "[Author] BookA")
        val state = NamingState(
            scheme = NamingScheme(
                rootDirName = "OldName",
                components = listOf(NameComponent(NameComponentKind.OrigName)),
            ),
            overrides = mapOf("a-1" to "custom_cover.jpg"),
            rootDirNameOverride = "ManualRoot",
        )
        val tpl = builtInNamingTemplates().first { it.id == TEMPLATE_ID_ROOT_INDEX_2 }

        val applied = applyNamingTemplate(state, tpl)
        assertNull(applied.rootDirNameOverride)
        assertEquals(mapOf("a-1" to "custom_cover.jpg"), applied.overrides)
        assertEquals(2, applied.scheme.indexPadding)
        assertEquals(colA.derived.title, effectiveScheme(applied, colA).rootDirName)
    }

    @Test
    fun `catalog groups defaults favorites recent and others without duplicates`() {
        val baseScheme = NamingScheme(rootDirName = "")
        val fav = createUserNamingTemplate("u-1", "Fav", baseScheme, nowEpochMs = 100L, isFavorite = true)
        val recentOld = createUserNamingTemplate("u-2", "RecentOld", baseScheme, nowEpochMs = 200L)
        val recentNew = createUserNamingTemplate("u-3", "RecentNew", baseScheme, nowEpochMs = 500L)
        val unused = NamingTemplate(
            id = "u-4",
            name = "Unused",
            scheme = baseScheme,
            isBuiltIn = false,
            isFavorite = false,
            lastUsedAtEpochMs = 0L,
            createdAtEpochMs = 300L,
        )

        val catalog = buildNamingTemplateCatalog(listOf(fav, recentOld, recentNew, unused), recentLimit = 1)
        assertEquals(4, catalog.defaults.size)
        assertEquals(listOf("u-1"), catalog.favorites.map { it.id })
        assertEquals(listOf("u-3"), catalog.recent.map { it.id })
        assertEquals(listOf("u-4", "u-2"), catalog.others.map { it.id })
    }

    @Test
    fun `favorite used delete and reset helpers ignore built in templates`() {
        val builtIn = builtInNamingTemplates().first()
        val user = createUserNamingTemplate("u-1", "Mine", NamingScheme(rootDirName = ""), nowEpochMs = 10L)

        val favorited = toggleTemplateFavorite(listOf(builtIn, user), builtIn.id)
        assertFalse(favorited.first().isFavorite)

        val toggledUser = toggleTemplateFavorite(listOf(builtIn, user), user.id)
        assertTrue(toggledUser.last().isFavorite)

        val used = markTemplateUsed(toggledUser, user.id, nowEpochMs = 999L)
        assertEquals(999L, used.last().lastUsedAtEpochMs)

        val afterDeleteBuiltIn = deleteUserTemplate(used, builtIn.id)
        assertEquals(2, afterDeleteBuiltIn.size)

        val afterDeleteUser = deleteUserTemplate(afterDeleteBuiltIn, user.id)
        assertEquals(listOf(builtIn.id), afterDeleteUser.map { it.id })

        val col = sampleFolder("a", "BookA")
        val dirtyState = NamingState(
            scheme = NamingScheme(
                rootDirName = "X",
                components = listOf(NameComponent(NameComponentKind.ImageIndex)),
                indexPadding = 4,
            ),
            overrides = mapOf("a-1" to "keep.jpg"),
            rootDirNameOverride = "Override",
        )
        val reset = resetNamingRule(dirtyState, listOf(col))
        assertNull(reset.rootDirNameOverride)
        assertEquals(3, reset.scheme.indexPadding)
        assertEquals(mapOf("a-1" to "keep.jpg"), reset.overrides)
    }

    @Test
    fun `template name trimming recent limit boundary and store initial templates`() {
        val baseScheme = NamingScheme(rootDirName = "")
        val trimmed = createUserNamingTemplate("t1", "  My Name  ", baseScheme, nowEpochMs = 1L)
        assertEquals("My Name", trimmed.name)
        val store = InMemoryNamingTemplateStore(listOf(trimmed.copy(scheme = baseScheme.copy(rootDirName = "leak"))))
        assertEquals("", store.loadUserTemplates().single().scheme.rootDirName)

        // recentLimit = 0 时 recent 必为空且全部进 others
        val catalogZero = buildNamingTemplateCatalog(listOf(trimmed), recentLimit = 0)
        assertTrue(catalogZero.recent.isEmpty())
        assertEquals(listOf("t1"), catalogZero.others.map { it.id })
    }

    private fun sampleFolder(id: String, name: String) = ImageCollection(
        id = id,
        name = name,
        rootDirName = name,
        images = listOf(
            SourceItem(
                id = "$id-1",
                collectionId = id,
                dir = name,
                baseName = "001",
                ext = "jpg",
                sizeBytes = 100L,
                modifiedEpochMillis = 1L,
                createdEpochMillis = null,
                seed = 1,
            ),
        ),
    )
}
