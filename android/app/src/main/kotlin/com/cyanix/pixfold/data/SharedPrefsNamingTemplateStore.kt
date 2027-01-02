package com.cyanix.pixfold.data

import android.content.Context
import androidx.core.content.edit
import com.cyanix.pixfold.domain.bench.NamingTemplate
import com.cyanix.pixfold.domain.bench.NamingTemplateStore
import com.cyanix.pixfold.domain.bench.sanitizeTemplateScheme
import com.cyanix.pixfold.domain.model.CasePolicy
import com.cyanix.pixfold.domain.model.ExtPolicy
import com.cyanix.pixfold.domain.model.NameComponent
import com.cyanix.pixfold.domain.model.NameComponentKind
import com.cyanix.pixfold.domain.model.NamingScheme
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * 命名规则模板持久化（SharedPreferences + JSON，跨工作区共享）。
 *
 * 与 [com.cyanix.pixfold.data.saf.SafTreeStore] 遵循相同的容错原则：
 * - `ignoreUnknownKeys = true`，避免升降级回滚时整批丢失；
 * - 损坏 JSON 静默回退为空列表，绝不在冷启动/组合期崩溃；
 * - 读取与写入均强制清空 `rootDirName`，保证模板只存规则不存数据。
 */
class SharedPrefsNamingTemplateStore(context: Context) : NamingTemplateStore {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun loadUserTemplates(): List<NamingTemplate> {
        val raw = prefs.getString(KEY_TEMPLATES, null)
        if (raw.isNullOrEmpty()) return emptyList()
        val decoded = runCatching {
            json.decodeFromString<List<StoredTemplate>>(raw)
        }.getOrNull() ?: return emptyList()
        return decoded.mapNotNull { it.toDomain() }
    }

    override fun saveUserTemplates(templates: List<NamingTemplate>) {
        val clean = templates
            .filterNot { it.isBuiltIn }
            .map { StoredTemplate.of(it.copy(scheme = sanitizeTemplateScheme(it.scheme))) }
        val encoded = json.encodeToString(clean)
        prefs.edit { putString(KEY_TEMPLATES, encoded) }
    }

    @Serializable
    private data class StoredComponent(
        val kind: String,
        val enabled: Boolean = true,
        val separatorBefore: String = "_",
        val casePolicy: String = CasePolicy.Keep.name,
        val trimSpaces: Boolean = true,
        val text: String = "",
    ) {
        fun toDomain(): NameComponent? {
            val resolvedKind = NameComponentKind.entries.firstOrNull { it.name == kind } ?: return null
            val resolvedCase = CasePolicy.entries.firstOrNull { it.name == casePolicy } ?: CasePolicy.Keep
            return NameComponent(
                kind = resolvedKind,
                enabled = enabled,
                separatorBefore = separatorBefore,
                casePolicy = resolvedCase,
                trimSpaces = trimSpaces,
                text = text,
            )
        }

        companion object {
            fun of(comp: NameComponent) = StoredComponent(
                kind = comp.kind.name,
                enabled = comp.enabled,
                separatorBefore = comp.separatorBefore,
                casePolicy = comp.casePolicy.name,
                trimSpaces = comp.trimSpaces,
                text = comp.text,
            )
        }
    }

    @Serializable
    private data class StoredTemplate(
        val id: String,
        val name: String,
        val components: List<StoredComponent> = emptyList(),
        val indexStart: Int = 1,
        val indexPadding: Int = 3,
        val extPolicy: String = ExtPolicy.Lower.name,
        val sanitize: Boolean = true,
        val replacement: String = NamingScheme.DEFAULT_REPLACEMENT,
        val isFavorite: Boolean = false,
        val lastUsedAtEpochMs: Long = 0L,
        val createdAtEpochMs: Long = 0L,
    ) {
        fun toDomain(): NamingTemplate? {
            val trimmedName = name.trim()
            if (id.isBlank() || trimmedName.isEmpty()) return null
            val resolvedComponents = components.mapNotNull { it.toDomain() }
                .ifEmpty { NamingScheme.DEFAULT_COMPONENTS }
            val resolvedExt = ExtPolicy.entries.firstOrNull { it.name == extPolicy } ?: ExtPolicy.Lower
            return NamingTemplate(
                id = id,
                name = trimmedName,
                scheme = sanitizeTemplateScheme(
                    NamingScheme(
                        rootDirName = "",
                        components = resolvedComponents,
                        indexStart = indexStart.coerceAtLeast(1),
                        indexPadding = indexPadding.coerceAtLeast(1),
                        extPolicy = resolvedExt,
                        sanitize = sanitize,
                        replacement = replacement,
                    ),
                ),
                isBuiltIn = false,
                isFavorite = isFavorite,
                lastUsedAtEpochMs = lastUsedAtEpochMs,
                createdAtEpochMs = createdAtEpochMs,
            )
        }

        companion object {
            fun of(template: NamingTemplate) = StoredTemplate(
                id = template.id,
                name = template.name.trim(),
                components = template.scheme.components.map { StoredComponent.of(it) },
                indexStart = template.scheme.indexStart,
                indexPadding = template.scheme.indexPadding,
                extPolicy = template.scheme.extPolicy.name,
                sanitize = template.scheme.sanitize,
                replacement = template.scheme.replacement,
                isFavorite = template.isFavorite,
                lastUsedAtEpochMs = template.lastUsedAtEpochMs,
                createdAtEpochMs = template.createdAtEpochMs,
            )
        }
    }

    private companion object {
        const val PREFS_NAME = "pixfold_naming_templates"
        const val KEY_TEMPLATES = "templates_v1"

        val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }
    }
}
