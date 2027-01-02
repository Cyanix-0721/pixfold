package com.cyanix.pixfold.data

import android.app.Application
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.cyanix.pixfold.domain.bench.NamingTemplate
import com.cyanix.pixfold.domain.bench.SavedTag
import com.cyanix.pixfold.domain.bench.TagLibraryState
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
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ConfigBackupCodecTest {

    @Test
    fun `defaultBackupFileName formats compact date`() {
        assertEquals("pixfold-backup-20270102.json", defaultBackupFileName("20270102"))
    }

    @Test
    fun `encode and decode round-trips all 13 settings fields, multi-component templates, and tag library`() {
        val fullSettings = PixFoldSettings(
            themeMode = ThemeMode.Dark,
            accent = AccentChoice.Purple,
            colorStyle = ColorStyle.Expressive,
            colorSpec = ColorSpecVersion.V2025,
            pureBlack = true,
            predictiveBackAnimation = false,
            portraitDefaultColumns = 3,
            landscapeDefaultColumns = 6,
            language = AppLanguage.English,
            preferredRefreshRateHz = 120,
            cleanCacheOnLaunch = false,
            diskCacheLimitMb = 1024,
            ignoreDisplayCutout = true,
        )
        val template = NamingTemplate(
            id = "user-tpl-1",
            name = "My Rule",
            scheme = NamingScheme(
                rootDirName = "ShouldBeStripped",
                components = listOf(
                    NameComponent(
                        kind = NameComponentKind.RootDir,
                        enabled = true,
                        separatorBefore = "",
                        casePolicy = CasePolicy.Upper,
                        trimSpaces = false,
                    ),
                    NameComponent(
                        kind = NameComponentKind.CustomText,
                        enabled = true,
                        separatorBefore = "-",
                        text = "vol",
                    ),
                    NameComponent(
                        kind = NameComponentKind.ImageIndex,
                        enabled = true,
                        separatorBefore = "_",
                    ),
                ),
                indexStart = 2,
                indexPadding = 4,
                extPolicy = ExtPolicy.Keep,
                sanitize = false,
                replacement = "-",
            ),
            isBuiltIn = false,
            isFavorite = true,
            lastUsedAtEpochMs = 999_000L,
            createdAtEpochMs = 111_000L,
        )
        val tagLibrary = TagLibraryState(
            savedTags = listOf(
                SavedTag("FullColor", isFavorite = true, lastUsedAtEpochMs = 500L, createdAtEpochMs = 100L),
                SavedTag("Doujin", isFavorite = false, lastUsedAtEpochMs = 200L, createdAtEpochMs = 50L),
            ),
            recentTags = listOf("TempTag"),
        )
        val original = PixFoldBackupBundle(
            schemaVersion = CONFIG_BACKUP_SCHEMA_VERSION,
            exportedAtEpochMs = 1_798_000_000_000L,
            appVersionName = "0.1.0",
            settings = fullSettings,
            userTemplates = listOf(template),
            tagLibrary = tagLibrary,
        )

        val encoded = encodeBackupJson(original)
        val decoded = assertIs<BackupDecodeResult.Success>(decodeBackupJson(encoded)).bundle

        assertEquals(CONFIG_BACKUP_SCHEMA_VERSION, decoded.schemaVersion)
        assertEquals(original.exportedAtEpochMs, decoded.exportedAtEpochMs)
        assertEquals(original.appVersionName, decoded.appVersionName)
        assertEquals(fullSettings, decoded.settings)
        assertTrue(decoded.settings.ignoreDisplayCutout, "备份应保留 ignoreDisplayCutout 设置")
        assertEquals(1, decoded.userTemplates.size)
        val rtTpl = decoded.userTemplates.single()
        assertEquals("", rtTpl.scheme.rootDirName, "Template rootDirName must always be stripped")
        assertEquals(template.copy(scheme = template.scheme.copy(rootDirName = "")), rtTpl)
        assertEquals(tagLibrary, decoded.tagLibrary)
    }

    @Test
    fun `rejects oversized raw json and oversized stream without reading entire payload`() {
        val oversized = " ".repeat(MAX_BACKUP_BYTES + 1)
        val rawRes = assertIs<BackupDecodeResult.Failure>(decodeBackupJson(oversized))
        assertEquals(BackupDecodeError.TooLarge, rawRes.error)

        val streamBytes = ByteArray(MAX_BACKUP_BYTES + 16) { 'a'.code.toByte() }
        var bytesReadFromStream = 0
        val countingStream = object : java.io.InputStream() {
            private val delegate = ByteArrayInputStream(streamBytes)
            override fun read(): Int = delegate.read().also { if (it >= 0) bytesReadFromStream++ }
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                check(bytesReadFromStream <= MAX_BACKUP_BYTES + 32 * 1024) { "stream must stop before OOM" }
                return delegate.read(b, off, len).also { if (it > 0) bytesReadFromStream += it }
            }
        }
        val streamRes = assertIs<BackupDecodeResult.Failure>(readBackupFromStream(countingStream))
        assertEquals(BackupDecodeError.TooLarge, streamRes.error)
        // 如果流读取层缺失限长检查，readBackupFromStream 会在调用 decodeBackupJson 之前就把全部字节读完
        val endlessStream = object : java.io.InputStream() {
            var count = 0
            override fun read(): Int = 'a'.code
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                count += len
                check(count <= MAX_BACKUP_BYTES + 64 * 1024) { "stream exceeded cap without early abort" }
                for (i in off until off + len) b[i] = 'a'.code.toByte()
                return len
            }
        }
        val endlessRes = assertIs<BackupDecodeResult.Failure>(readBackupFromStream(endlessStream))
        assertEquals(BackupDecodeError.TooLarge, endlessRes.error)

        val context = ApplicationProvider.getApplicationContext<Application>()
        val tmp = File.createTempFile("pixfold_big_backup_", ".json", context.cacheDir)
        try {
            tmp.writeBytes(streamBytes)
            val uriRes = assertIs<BackupDecodeResult.Failure>(readBackupFromUri(context, Uri.fromFile(tmp)))
            assertEquals(BackupDecodeError.TooLarge, uriRes.error)
        } finally {
            tmp.delete()
        }
    }

    @Test
    fun `rejects corrupt json, unsupported schema versions, and invalid structure`() {
        assertEquals(
            BackupDecodeError.InvalidJson,
            assertIs<BackupDecodeResult.Failure>(decodeBackupJson("")).error,
        )
        assertEquals(
            BackupDecodeError.InvalidJson,
            assertIs<BackupDecodeResult.Failure>(decodeBackupJson("{not json")).error,
        )
        assertEquals(
            BackupDecodeError.UnsupportedSchema,
            assertIs<BackupDecodeResult.Failure>(
                decodeBackupJson("""{"app":"$BACKUP_APP_ID","schemaVersion":2,"settings":{}}"""),
            ).error,
        )
        assertEquals(
            BackupDecodeError.UnsupportedSchema,
            assertIs<BackupDecodeResult.Failure>(
                decodeBackupJson("""{"app":"$BACKUP_APP_ID","schemaVersion":0,"settings":{}}"""),
            ).error,
        )
        assertEquals(
            BackupDecodeError.InvalidStructure,
            assertIs<BackupDecodeResult.Failure>(
                decodeBackupJson("""{"app":"other.app","schemaVersion":1,"settings":{}}"""),
            ).error,
        )
        assertEquals(
            BackupDecodeError.InvalidStructure,
            assertIs<BackupDecodeResult.Failure>(
                decodeBackupJson("""{"app":"$BACKUP_APP_ID","schemaVersion":1}"""),
            ).error,
        )
    }

    @Test
    fun `unknown enum names and non-positive numeric fields fall back safely`() {
        val raw = """
            {
              "app": "$BACKUP_APP_ID",
              "schemaVersion": 1,
              "exportedAtEpochMs": 12345,
              "settings": {
                "themeMode": "NeonFuture",
                "accent": "RainbowUnknown",
                "colorStyle": "Mystery",
                "colorSpec": "V9999",
                "portraitDefaultColumns": -2,
                "landscapeDefaultColumns": 0,
                "language": "Klingon",
                "preferredRefreshRateHz": -60,
                "diskCacheLimitMb": 0
              },
              "userTemplates": [],
              "tagLibrary": { "savedTags": [], "recentTags": [] }
            }
        """.trimIndent()
        val decoded = assertIs<BackupDecodeResult.Success>(decodeBackupJson(raw)).bundle
        assertEquals(PixFoldSettings(), decoded.settings)
        assertFalse(decoded.settings.ignoreDisplayCutout, "旧备份缺失 ignoreDisplayCutout 时应回退为 false")
    }

    @Test
    fun `proguard rules keep all 6 ConfigBackupCodec serializable DTOs`() {
        val rulesFile = File("proguard-rules.pro").takeIf { it.exists() }
            ?: File("android/app/proguard-rules.pro")
        assertTrue(rulesFile.exists(), "Missing proguard-rules.pro: ${rulesFile.path}")
        val rules = rulesFile.readText()
        val dtos = listOf(
            "StoredBackupEnvelope",
            "StoredBackupSettings",
            "StoredBackupTemplate",
            "StoredBackupComponent",
            "StoredBackupTagLibrary",
            "StoredBackupSavedTag",
        )
        dtos.forEach { dto ->
            val fqcn = "com.cyanix.pixfold.data.ConfigBackupCodec\$$dto"
            assertTrue(rules.contains("class $fqcn {"), "Missing class keep rule for $fqcn")
            assertTrue(rules.contains("class $fqcn\$Companion {"), "Missing Companion keep rule for $fqcn")
            assertTrue(rules.contains("class $fqcn\$\$serializer {"), "Missing serializer keep rule for $fqcn")
        }
    }

    @Test
    fun `encode and decode round-trips CMF color style and SPEC_2026`() {
        val target = PixFoldSettings(
            colorStyle = ColorStyle.Cmf,
            colorSpec = ColorSpecVersion.V2026,
        )
        val original = PixFoldBackupBundle(
            schemaVersion = CONFIG_BACKUP_SCHEMA_VERSION,
            exportedAtEpochMs = 1_798_000_000_000L,
            appVersionName = "0.1.0",
            settings = target,
            userTemplates = emptyList(),
            tagLibrary = TagLibraryState(savedTags = emptyList(), recentTags = emptyList()),
        )

        val encoded = encodeBackupJson(original)
        assertTrue(encoded.contains("\"Cmf\""), "导出 JSON 应包含 Cmf 枚举名")
        assertTrue(encoded.contains("\"V2026\""), "导出 JSON 应包含 V2026 枚举名")

        val decoded = assertIs<BackupDecodeResult.Success>(decodeBackupJson(encoded)).bundle
        assertEquals(ColorStyle.Cmf, decoded.settings.colorStyle)
        assertEquals(ColorSpecVersion.V2026, decoded.settings.colorSpec)
    }
}
