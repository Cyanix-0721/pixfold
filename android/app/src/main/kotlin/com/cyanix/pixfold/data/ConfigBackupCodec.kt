package com.cyanix.pixfold.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.cyanix.pixfold.domain.bench.NamingTemplate
import com.cyanix.pixfold.domain.bench.SavedTag
import com.cyanix.pixfold.domain.bench.TagLibraryState
import com.cyanix.pixfold.domain.bench.sanitizeTemplateScheme
import com.cyanix.pixfold.domain.comic.normalizeTags
import com.cyanix.pixfold.domain.model.CasePolicy
import com.cyanix.pixfold.domain.model.ExtPolicy
import com.cyanix.pixfold.domain.model.NameComponent
import com.cyanix.pixfold.domain.model.NameComponentKind
import com.cyanix.pixfold.domain.model.NamingScheme
import com.cyanix.pixfold.domain.settings.AccentChoice
import com.cyanix.pixfold.domain.settings.AppLanguage
import com.cyanix.pixfold.domain.settings.CONFIG_BACKUP_SCHEMA_VERSION
import com.cyanix.pixfold.domain.settings.ColorSpecVersion
import com.cyanix.pixfold.domain.settings.ColorStyle
import com.cyanix.pixfold.domain.settings.PixFoldBackupBundle
import com.cyanix.pixfold.domain.settings.PixFoldSettings
import com.cyanix.pixfold.domain.settings.ThemeMode
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

const val MAX_BACKUP_BYTES = 2 * 1024 * 1024
const val BACKUP_APP_ID = "com.cyanix.pixfold"

enum class BackupDecodeError {
    TooLarge,
    InvalidJson,
    UnsupportedSchema,
    InvalidStructure,
    ReadFailed,
}

sealed interface BackupDecodeResult {
    data class Success(val bundle: PixFoldBackupBundle) : BackupDecodeResult
    data class Failure(val error: BackupDecodeError) : BackupDecodeResult
}

fun defaultBackupFileName(localDateCompact: String): String =
    "pixfold-backup-$localDateCompact.json"

fun currentLocalDateCompact(nowEpochMs: Long = System.currentTimeMillis()): String =
    SimpleDateFormat("yyyyMMdd", Locale.ROOT).format(Date(nowEpochMs))

fun encodeBackupJson(bundle: PixFoldBackupBundle): String {
    val envelope = ConfigBackupCodec.StoredBackupEnvelope.of(bundle)
    return backupJson.encodeToString(envelope)
}

fun decodeBackupJson(raw: String): BackupDecodeResult {
    if (raw.toByteArray(Charsets.UTF_8).size > MAX_BACKUP_BYTES) {
        return BackupDecodeResult.Failure(BackupDecodeError.TooLarge)
    }
    if (raw.isBlank()) {
        return BackupDecodeResult.Failure(BackupDecodeError.InvalidJson)
    }
    val rootObj = runCatching {
        backupJson.parseToJsonElement(raw) as? JsonObject
    }.getOrNull() ?: return BackupDecodeResult.Failure(BackupDecodeError.InvalidJson)

    val appId = rootObj["app"]?.let { runCatching { it.jsonPrimitive.content }.getOrNull() }
    val schemaVersion = rootObj["schemaVersion"]?.let { runCatching { it.jsonPrimitive.intOrNull }.getOrNull() }
    val settingsEl = rootObj["settings"]

    if (schemaVersion == null) {
        return BackupDecodeResult.Failure(BackupDecodeError.InvalidStructure)
    }
    if (schemaVersion != CONFIG_BACKUP_SCHEMA_VERSION) {
        return BackupDecodeResult.Failure(BackupDecodeError.UnsupportedSchema)
    }
    if (appId != BACKUP_APP_ID || settingsEl !is JsonObject) {
        return BackupDecodeResult.Failure(BackupDecodeError.InvalidStructure)
    }

    val envelope = runCatching {
        backupJson.decodeFromString<ConfigBackupCodec.StoredBackupEnvelope>(raw)
    }.getOrNull() ?: return BackupDecodeResult.Failure(BackupDecodeError.InvalidJson)

    return BackupDecodeResult.Success(envelope.toDomain())
}

fun readBackupFromStream(input: InputStream): BackupDecodeResult {
    val out = ByteArrayOutputStream()
    val buf = ByteArray(16 * 1024)
    var total = 0
    return try {
        while (true) {
            val read = input.read(buf)
            if (read <= 0) break
            total += read
            if (total > MAX_BACKUP_BYTES) {
                return BackupDecodeResult.Failure(BackupDecodeError.TooLarge)
            }
            out.write(buf, 0, read)
        }
        decodeBackupJson(out.toString(Charsets.UTF_8.name()))
    } catch (_: Exception) {
        BackupDecodeResult.Failure(BackupDecodeError.ReadFailed)
    }
}

fun readBackupFromUri(context: Context, uri: Uri): BackupDecodeResult {
    // 读流前先查 OpenableColumns.SIZE，拦截误选大体积 CBZ（如 4.73 GiB）
    val declaredSize = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (idx >= 0 && !cursor.isNull(idx)) cursor.getLong(idx) else null
            } else {
                null
            }
        }
    }.getOrNull()
    if (declaredSize != null && declaredSize > MAX_BACKUP_BYTES.toLong()) {
        return BackupDecodeResult.Failure(BackupDecodeError.TooLarge)
    }
    return try {
        context.contentResolver.openInputStream(uri)?.use { stream ->
            readBackupFromStream(stream)
        } ?: BackupDecodeResult.Failure(BackupDecodeError.ReadFailed)
    } catch (_: Exception) {
        BackupDecodeResult.Failure(BackupDecodeError.ReadFailed)
    }
}

fun writeBackupToUri(context: Context, uri: Uri, bundle: PixFoldBackupBundle): Boolean = try {
    val encoded = encodeBackupJson(bundle)
    context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
        out.write(encoded.toByteArray(Charsets.UTF_8))
        out.flush()
    } != null
} catch (_: Exception) {
    false
}

private val backupJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    prettyPrint = true
}

/**
 * 命名空间外壳，供 `proguard-rules.pro` 精确 keep 全部 6 个 `@Serializable` Wire DTO。
 */
object ConfigBackupCodec {

    @Serializable
    data class StoredBackupEnvelope(
        val app: String = BACKUP_APP_ID,
        val schemaVersion: Int = CONFIG_BACKUP_SCHEMA_VERSION,
        val exportedAtEpochMs: Long = 0L,
        val appVersionName: String = "",
        val settings: StoredBackupSettings = StoredBackupSettings(),
        val userTemplates: List<StoredBackupTemplate> = emptyList(),
        val tagLibrary: StoredBackupTagLibrary = StoredBackupTagLibrary(),
    ) {
        fun toDomain(): PixFoldBackupBundle = PixFoldBackupBundle(
            schemaVersion = schemaVersion,
            exportedAtEpochMs = exportedAtEpochMs,
            appVersionName = appVersionName,
            settings = settings.toDomain(),
            userTemplates = userTemplates.mapNotNull { it.toDomain() },
            tagLibrary = tagLibrary.toDomain(),
        )

        companion object {
            fun of(bundle: PixFoldBackupBundle) = StoredBackupEnvelope(
                app = BACKUP_APP_ID,
                schemaVersion = CONFIG_BACKUP_SCHEMA_VERSION,
                exportedAtEpochMs = bundle.exportedAtEpochMs,
                appVersionName = bundle.appVersionName,
                settings = StoredBackupSettings.of(bundle.settings),
                userTemplates = bundle.userTemplates
                    .filterNot { it.isBuiltIn }
                    .map { StoredBackupTemplate.of(it.copy(scheme = sanitizeTemplateScheme(it.scheme))) },
                tagLibrary = StoredBackupTagLibrary.of(bundle.tagLibrary),
            )
        }
    }

    @Serializable
    data class StoredBackupSettings(
        val themeMode: String = ThemeMode.System.name,
        val accent: String = AccentChoice.System.name,
        val colorStyle: String = ColorStyle.TonalSpot.name,
        val colorSpec: String = ColorSpecVersion.V2021.name,
        val pureBlack: Boolean = false,
        val predictiveBackAnimation: Boolean = true,
        val portraitDefaultColumns: Int? = null,
        val landscapeDefaultColumns: Int? = null,
        val language: String = AppLanguage.System.name,
        val preferredRefreshRateHz: Int? = null,
        val cleanCacheOnLaunch: Boolean = true,
        val diskCacheLimitMb: Int? = null,
        val ignoreDisplayCutout: Boolean = false,
    ) {
        fun toDomain(): PixFoldSettings = PixFoldSettings(
            themeMode = enumOrFallback(themeMode, ThemeMode.entries, ThemeMode.System),
            accent = enumOrFallback(accent, AccentChoice.entries, AccentChoice.System),
            colorStyle = enumOrFallback(colorStyle, ColorStyle.entries, ColorStyle.TonalSpot),
            colorSpec = enumOrFallback(colorSpec, ColorSpecVersion.entries, ColorSpecVersion.V2021),
            pureBlack = pureBlack,
            predictiveBackAnimation = predictiveBackAnimation,
            portraitDefaultColumns = portraitDefaultColumns?.takeIf { it > 0 },
            landscapeDefaultColumns = landscapeDefaultColumns?.takeIf { it > 0 },
            language = enumOrFallback(language, AppLanguage.entries, AppLanguage.System),
            preferredRefreshRateHz = preferredRefreshRateHz?.takeIf { it > 0 },
            cleanCacheOnLaunch = cleanCacheOnLaunch,
            diskCacheLimitMb = diskCacheLimitMb?.takeIf { it > 0 },
            ignoreDisplayCutout = ignoreDisplayCutout,
        )

        companion object {
            fun of(s: PixFoldSettings) = StoredBackupSettings(
                themeMode = s.themeMode.name,
                accent = s.accent.name,
                colorStyle = s.colorStyle.name,
                colorSpec = s.colorSpec.name,
                pureBlack = s.pureBlack,
                predictiveBackAnimation = s.predictiveBackAnimation,
                portraitDefaultColumns = s.portraitDefaultColumns,
                landscapeDefaultColumns = s.landscapeDefaultColumns,
                language = s.language.name,
                preferredRefreshRateHz = s.preferredRefreshRateHz,
                cleanCacheOnLaunch = s.cleanCacheOnLaunch,
                diskCacheLimitMb = s.diskCacheLimitMb,
                ignoreDisplayCutout = s.ignoreDisplayCutout,
            )
        }
    }

    @Serializable
    data class StoredBackupComponent(
        val kind: String,
        val enabled: Boolean = true,
        val separatorBefore: String = "_",
        val casePolicy: String = CasePolicy.Keep.name,
        val trimSpaces: Boolean = true,
        val text: String = "",
    ) {
        fun toDomain(): NameComponent? {
            val resolvedKind = NameComponentKind.entries.firstOrNull { it.name == kind } ?: return null
            val resolvedCase = enumOrFallback(casePolicy, CasePolicy.entries, CasePolicy.Keep)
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
            fun of(comp: NameComponent) = StoredBackupComponent(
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
    data class StoredBackupTemplate(
        val id: String,
        val name: String,
        val components: List<StoredBackupComponent> = emptyList(),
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
            val resolvedExt = enumOrFallback(extPolicy, ExtPolicy.entries, ExtPolicy.Lower)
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
            fun of(template: NamingTemplate) = StoredBackupTemplate(
                id = template.id,
                name = template.name.trim(),
                components = template.scheme.components.map { StoredBackupComponent.of(it) },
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

    @Serializable
    data class StoredBackupSavedTag(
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
            fun of(tag: SavedTag) = StoredBackupSavedTag(
                name = tag.name.trim(),
                isFavorite = tag.isFavorite,
                lastUsedAtEpochMs = tag.lastUsedAtEpochMs,
                createdAtEpochMs = tag.createdAtEpochMs,
            )
        }
    }

    @Serializable
    data class StoredBackupTagLibrary(
        val savedTags: List<StoredBackupSavedTag> = emptyList(),
        val recentTags: List<String> = emptyList(),
    ) {
        fun toDomain(): TagLibraryState = TagLibraryState(
            savedTags = savedTags.mapNotNull { it.toDomain() },
            recentTags = normalizeTags(recentTags),
        )

        companion object {
            fun of(state: TagLibraryState) = StoredBackupTagLibrary(
                savedTags = state.savedTags.map { StoredBackupSavedTag.of(it) },
                recentTags = normalizeTags(state.recentTags),
            )
        }
    }
}

private fun <T : Enum<T>> enumOrFallback(raw: String, entries: List<T>, fallback: T): T =
    entries.firstOrNull { it.name == raw } ?: fallback
