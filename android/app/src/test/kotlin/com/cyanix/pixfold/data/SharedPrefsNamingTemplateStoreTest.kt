package com.cyanix.pixfold.data

import android.content.Context
import androidx.core.content.edit
import androidx.test.core.app.ApplicationProvider
import com.cyanix.pixfold.domain.bench.NamingTemplate
import com.cyanix.pixfold.domain.model.CasePolicy
import com.cyanix.pixfold.domain.model.ExtPolicy
import com.cyanix.pixfold.domain.model.NameComponent
import com.cyanix.pixfold.domain.model.NameComponentKind
import com.cyanix.pixfold.domain.model.NamingScheme
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * [SharedPrefsNamingTemplateStore] 独立持久化测试：
 * 覆盖用户模板完整往返、内置模板过滤、`rootDirName` 清空隔离、
 * 损坏 JSON 回退、未知枚举/字段兼容与非法数字钳制。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SharedPrefsNamingTemplateStoreTest {

    private companion object {
        const val PREFS_NAME = "pixfold_naming_templates"
        const val KEY_TEMPLATES = "templates_v1"
    }

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        prefs().edit(commit = true) { clear() }
    }

    private fun prefs() = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun store() = SharedPrefsNamingTemplateStore(context)

    @Test
    fun `missing and corrupt prefs return empty list`() {
        assertTrue(store().loadUserTemplates().isEmpty())

        prefs().edit(commit = true) { putString(KEY_TEMPLATES, "{corrupt") }
        assertTrue(store().loadUserTemplates().isEmpty())

        prefs().edit(commit = true) { putString(KEY_TEMPLATES, "") }
        assertTrue(store().loadUserTemplates().isEmpty())
    }

    @Test
    fun `round trips user templates strips built ins and clears rootDirName`() {
        val builtIn = NamingTemplate(
            id = "builtin-1",
            name = "Built-in",
            scheme = NamingScheme(rootDirName = "Secret"),
            isBuiltIn = true,
        )
        val user = NamingTemplate(
            id = "user-1",
            name = "  漫画模板  ",
            scheme = NamingScheme(
                rootDirName = "ShouldBeStripped",
                components = listOf(
                    NameComponent(
                        kind = NameComponentKind.Prefix,
                        enabled = true,
                        separatorBefore = "-",
                        casePolicy = CasePolicy.Upper,
                        trimSpaces = false,
                        text = "CH",
                    ),
                    NameComponent(
                        kind = NameComponentKind.ImageIndex,
                        enabled = true,
                        separatorBefore = "_",
                        casePolicy = CasePolicy.Keep,
                        trimSpaces = true,
                    ),
                ),
                indexStart = 10,
                indexPadding = 4,
                extPolicy = ExtPolicy.Upper,
                sanitize = false,
                replacement = "-",
            ),
            isBuiltIn = false,
            isFavorite = true,
            lastUsedAtEpochMs = 200L,
            createdAtEpochMs = 100L,
        )

        store().saveUserTemplates(listOf(builtIn, user))
        val raw = prefs().getString(KEY_TEMPLATES, "")!!
        assertFalse(raw.contains("builtin-1"))
        assertFalse(raw.contains("ShouldBeStripped"))

        val loaded = store().loadUserTemplates()
        assertEquals(1, loaded.size)
        val got = loaded.single()
        assertEquals("user-1", got.id)
        assertEquals("漫画模板", got.name)
        assertFalse(got.isBuiltIn)
        assertTrue(got.isFavorite)
        assertEquals(200L, got.lastUsedAtEpochMs)
        assertEquals(100L, got.createdAtEpochMs)
        assertEquals("", got.scheme.rootDirName)
        assertEquals(10, got.scheme.indexStart)
        assertEquals(4, got.scheme.indexPadding)
        assertEquals(ExtPolicy.Upper, got.scheme.extPolicy)
        assertFalse(got.scheme.sanitize)
        assertEquals("-", got.scheme.replacement)
        assertEquals(user.scheme.components, got.scheme.components)
    }

    @Test
    fun `drops invalid templates recovers unknown enums and coerces bounds`() {
        val raw = """
            [
              {"id":"","name":"NoId"},
              {"id":"no-name","name":"   "},
              {
                "id":"fallback-comps",
                "name":"  Recovered  ",
                "components":[{"kind":"FutureComponent","enabled":true}],
                "indexStart":0,
                "indexPadding":-2,
                "extPolicy":"FutureExt",
                "unknownField":123
              },
              {
                "id":"bad-case",
                "name":"BadCase",
                "components":[
                  {"kind":"FutureComponent"},
                  {"kind":"OrigName","casePolicy":"FutureCase"}
                ]
              }
            ]
        """.trimIndent()
        prefs().edit(commit = true) { putString(KEY_TEMPLATES, raw) }

        val loaded = store().loadUserTemplates()
        assertEquals(2, loaded.size)

        val first = loaded[0]
        assertEquals("fallback-comps", first.id)
        assertEquals("Recovered", first.name)
        assertEquals(NamingScheme.DEFAULT_COMPONENTS, first.scheme.components)
        assertEquals(1, first.scheme.indexStart)
        assertEquals(1, first.scheme.indexPadding)
        assertEquals(ExtPolicy.Lower, first.scheme.extPolicy)
        assertEquals("", first.scheme.rootDirName)

        val second = loaded[1]
        assertEquals("bad-case", second.id)
        assertEquals(1, second.scheme.components.size)
        assertEquals(NameComponentKind.OrigName, second.scheme.components.single().kind)
        assertEquals(CasePolicy.Keep, second.scheme.components.single().casePolicy)
    }
}
