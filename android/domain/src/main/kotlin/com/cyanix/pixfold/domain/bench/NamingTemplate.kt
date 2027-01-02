package com.cyanix.pixfold.domain.bench

import com.cyanix.pixfold.domain.model.ImageCollection
import com.cyanix.pixfold.domain.model.NameComponent
import com.cyanix.pixfold.domain.model.NameComponentKind
import com.cyanix.pixfold.domain.model.NamingScheme
import com.cyanix.pixfold.domain.model.NamingState
import com.cyanix.pixfold.domain.naming.namingSchemeSeedOf

const val TEMPLATE_ID_ROOT_INDEX_3 = "builtin:root_index_3"
const val TEMPLATE_ID_INDEX_3 = "builtin:index_3"
const val TEMPLATE_ID_ROOT_INDEX_2 = "builtin:root_index_2"
const val TEMPLATE_ID_ROOT_ORIG = "builtin:root_orig"

/**
 * 命名规则模板（S5，规格 §4.5）：**只存规则，不存数据**。
 *
 * [scheme] 在构造与保存时一律经 [sanitizeTemplateScheme] 清空 `rootDirName`，
 * 套用时由 `effectiveScheme` 自动跟随目标图集清洗后的标题。
 */
data class NamingTemplate(
    val id: String,
    val name: String,
    val scheme: NamingScheme,
    val isBuiltIn: Boolean = false,
    val isFavorite: Boolean = false,
    val lastUsedAtEpochMs: Long = 0L,
    val createdAtEpochMs: Long = 0L,
)

/**
 * 模板分组视图：`默认` / `收藏` / `最近` / `自定义`。
 */
data class NamingTemplateCatalog(
    val defaults: List<NamingTemplate>,
    val favorites: List<NamingTemplate>,
    val recent: List<NamingTemplate>,
    val others: List<NamingTemplate>,
)

/**
 * 命名模板持久化端口（跨工作区共享）。
 *
 * 注意：该接口为平台持久化端口，不得列入 `compose_stability.conf`。
 */
interface NamingTemplateStore {
    fun loadUserTemplates(): List<NamingTemplate>
    fun saveUserTemplates(templates: List<NamingTemplate>)
}

/**
 * 内存模板存储（供单测与默认回退使用）。
 */
class InMemoryNamingTemplateStore(
    initial: List<NamingTemplate> = emptyList(),
) : NamingTemplateStore {
    private var templates: List<NamingTemplate> = initial
        .filterNot { it.isBuiltIn }
        .map { it.copy(scheme = sanitizeTemplateScheme(it.scheme)) }

    override fun loadUserTemplates(): List<NamingTemplate> = templates

    override fun saveUserTemplates(templates: List<NamingTemplate>) {
        this.templates = templates
            .filterNot { it.isBuiltIn }
            .map { it.copy(scheme = sanitizeTemplateScheme(it.scheme)) }
    }
}

/**
 * 剥离图集具体目录名，确保模板只存命名规则、不泄露具体工作区/图集数据。
 */
fun sanitizeTemplateScheme(scheme: NamingScheme): NamingScheme =
    scheme.copy(rootDirName = "")

/**
 * 4 个内置命名模板预设。
 */
fun builtInNamingTemplates(): List<NamingTemplate> = listOf(
    NamingTemplate(
        id = TEMPLATE_ID_ROOT_INDEX_3,
        name = "root_index_3",
        scheme = sanitizeTemplateScheme(
            NamingScheme(
                rootDirName = "",
                components = listOf(
                    NameComponent(NameComponentKind.RootDir),
                    NameComponent(NameComponentKind.ImageIndex),
                ),
                indexPadding = 3,
            ),
        ),
        isBuiltIn = true,
    ),
    NamingTemplate(
        id = TEMPLATE_ID_INDEX_3,
        name = "index_3",
        scheme = sanitizeTemplateScheme(
            NamingScheme(
                rootDirName = "",
                components = listOf(
                    NameComponent(NameComponentKind.ImageIndex),
                ),
                indexPadding = 3,
            ),
        ),
        isBuiltIn = true,
    ),
    NamingTemplate(
        id = TEMPLATE_ID_ROOT_INDEX_2,
        name = "root_index_2",
        scheme = sanitizeTemplateScheme(
            NamingScheme(
                rootDirName = "",
                components = listOf(
                    NameComponent(NameComponentKind.RootDir),
                    NameComponent(NameComponentKind.ImageIndex),
                ),
                indexPadding = 2,
            ),
        ),
        isBuiltIn = true,
    ),
    NamingTemplate(
        id = TEMPLATE_ID_ROOT_ORIG,
        name = "root_orig",
        scheme = sanitizeTemplateScheme(
            NamingScheme(
                rootDirName = "",
                components = listOf(
                    NameComponent(NameComponentKind.RootDir),
                    NameComponent(NameComponentKind.OrigName),
                ),
                indexPadding = 3,
            ),
        ),
        isBuiltIn = true,
    ),
)

/**
 * 将用户模板按 `默认 / 收藏 / 最近 / 自定义` 归类，避免同一模板在多区重复出现。
 */
fun buildNamingTemplateCatalog(
    userTemplates: List<NamingTemplate>,
    recentLimit: Int = 5,
): NamingTemplateCatalog {
    val cleanUsers = userTemplates.filterNot { it.isBuiltIn }
    val favorites = cleanUsers
        .filter { it.isFavorite }
        .sortedByDescending { maxOf(it.lastUsedAtEpochMs, it.createdAtEpochMs) }
    val favoriteIds = favorites.mapTo(HashSet()) { it.id }

    val recent = cleanUsers
        .filter { it.id !in favoriteIds && it.lastUsedAtEpochMs > 0L }
        .sortedByDescending { it.lastUsedAtEpochMs }
        .take(recentLimit.coerceAtLeast(0))
    val recentIds = recent.mapTo(HashSet()) { it.id }

    val others = cleanUsers
        .filter { it.id !in favoriteIds && it.id !in recentIds }
        .sortedByDescending { it.createdAtEpochMs }

    return NamingTemplateCatalog(
        defaults = builtInNamingTemplates(),
        favorites = favorites,
        recent = recent,
        others = others,
    )
}

/**
 * 基于当前规则创建用户模板（强制清空 `rootDirName`）。
 */
fun createUserNamingTemplate(
    id: String,
    name: String,
    scheme: NamingScheme,
    nowEpochMs: Long,
    isFavorite: Boolean = false,
): NamingTemplate {
    val trimmed = name.trim()
    require(trimmed.isNotEmpty()) { "模板名称不能为空" }
    return NamingTemplate(
        id = id,
        name = trimmed,
        scheme = sanitizeTemplateScheme(scheme),
        isBuiltIn = false,
        isFavorite = isFavorite,
        lastUsedAtEpochMs = nowEpochMs,
        createdAtEpochMs = nowEpochMs,
    )
}

/**
 * 套用模板规则到当前 [NamingState]：清空 `rootDirNameOverride` 使其跟随目标图集，并保留逐项覆盖 [NamingState.overrides]。
 */
fun applyNamingTemplate(
    state: NamingState,
    template: NamingTemplate,
): NamingState = state.copy(
    scheme = sanitizeTemplateScheme(template.scheme),
    rootDirNameOverride = null,
)

/**
 * 记录用户模板最近使用时间（内置模板为无操作）。
 */
fun markTemplateUsed(
    templates: List<NamingTemplate>,
    templateId: String,
    nowEpochMs: Long,
): List<NamingTemplate> = templates.map { tpl ->
    if (!tpl.isBuiltIn && tpl.id == templateId) {
        tpl.copy(lastUsedAtEpochMs = nowEpochMs)
    } else {
        tpl
    }
}

/**
 * 切换用户模板收藏状态（内置模板不可修改）。
 */
fun toggleTemplateFavorite(
    templates: List<NamingTemplate>,
    templateId: String,
): List<NamingTemplate> = templates.map { tpl ->
    if (!tpl.isBuiltIn && tpl.id == templateId) {
        tpl.copy(isFavorite = !tpl.isFavorite)
    } else {
        tpl
    }
}

/**
 * 删除指定用户模板（内置模板不会被删除）。
 */
fun deleteUserTemplate(
    templates: List<NamingTemplate>,
    templateId: String,
): List<NamingTemplate> = templates.filterNot { !it.isBuiltIn && it.id == templateId }

/**
 * 重置命名规则到默认种子（保留逐项覆盖 [NamingState.overrides]，清除 `rootDirNameOverride`）。
 */
fun resetNamingRule(
    state: NamingState,
    collections: List<ImageCollection>,
): NamingState = state.copy(
    scheme = namingSchemeSeedOf(collections),
    rootDirNameOverride = null,
)
