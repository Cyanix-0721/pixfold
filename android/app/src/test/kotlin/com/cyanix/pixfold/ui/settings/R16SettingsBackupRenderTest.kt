package com.cyanix.pixfold.ui.settings

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.cyanix.pixfold.data.SharedImportsCacheStats
import com.cyanix.pixfold.domain.settings.AccentChoice
import com.cyanix.pixfold.domain.settings.BackupPreviewSummary
import com.cyanix.pixfold.domain.settings.PixFoldSettings
import com.cyanix.pixfold.domain.settings.ThemeMode
import com.cyanix.pixfold.ui.LivePreviewConfig
import com.cyanix.pixfold.ui.PixFoldNativeTestHost
import com.cyanix.pixfold.ui.PixFoldUiTestDefaults
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assume
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * r16 设置页「存储」配置与备份三行收口 + 重置/导入确认弹窗双主题预览（受 `-Dpixfold.preview.outDir` 门控）。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = PixFoldUiTestDefaults.QUALIFIER_ZH_PHONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class R16SettingsBackupRenderTest {

    @get:Rule
    val rule = createComposeRule()

    private val pureBlackSettings = PixFoldSettings(
        themeMode = ThemeMode.Dark,
        accent = AccentChoice.Default,
        pureBlack = true,
        diskCacheLimitMb = 1024,
    )

    private val lightSettings = PixFoldSettings(
        themeMode = ThemeMode.Light,
        accent = AccentChoice.Default,
        pureBlack = false,
        diskCacheLimitMb = 1024,
    )

    @Before
    fun requirePreviewOutDir() {
        Assume.assumeTrue(
            "R16 previews render only when ${LivePreviewConfig.PROP_OUT_DIR} is set",
            !System.getProperty(LivePreviewConfig.PROP_OUT_DIR).isNullOrBlank(),
        )
    }

    @Test
    fun render_r16_settings_storage() {
        var settings by mutableStateOf(lightSettings)
        rule.setContent {
            PixFoldNativeTestHost(settings = settings) {
                SettingsScreen(
                    settings = settings,
                    onChange = { settings = it },
                    onBack = {},
                    onOpenLicenses = {},
                    shareCacheStats = SharedImportsCacheStats(fileCount = 3, totalBytes = 42_500_000L),
                    onClearShareCache = { SharedImportsCacheStats(0, 0L) },
                    customTemplateCount = 4,
                    savedTagCount = 12,
                    recentTagCount = 3,
                    onExportBackup = {},
                    onImportBackup = {},
                    onResetWithOptions = {},
                    contentInsets = WindowInsets(0, 0, 0, 0),
                )
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_SETTINGS_RESET).performScrollTo()
        rule.waitForIdle()
        rule.onRoot().captureRoboImage(
            filePath = LivePreviewConfig.snapshotPath("r16_settings_storage_light"),
        )

        settings = pureBlackSettings
        rule.waitForIdle()
        rule.onRoot().captureRoboImage(
            filePath = LivePreviewConfig.snapshotPath("r16_settings_storage_pureBlack"),
        )
    }

    @Test
    fun render_r16_settings_reset_dialog() {
        renderSingle(pureBlackSettings) {
            SettingsScreen(
                settings = pureBlackSettings,
                onChange = {},
                onBack = {},
                onOpenLicenses = {},
                shareCacheStats = SharedImportsCacheStats(fileCount = 1, totalBytes = 12_000_000L),
                onClearShareCache = { SharedImportsCacheStats(0, 0L) },
                customTemplateCount = 4,
                savedTagCount = 12,
                recentTagCount = 2,
                onExportBackup = {},
                onImportBackup = {},
                onResetWithOptions = {},
                contentInsets = WindowInsets(0, 0, 0, 0),
            )
        }
        rule.onNodeWithTag(TAG_SETTINGS_RESET).performScrollTo()
        rule.onNodeWithTag(TAG_SETTINGS_RESET).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_SETTINGS_RESET_DIALOG).captureRoboImage(
            filePath = LivePreviewConfig.snapshotPath("r16_settings_reset_dialog_pureBlack"),
        )
    }

    @Test
    fun render_r16_settings_import_preview() {
        renderSingle(lightSettings) {
            SettingsScreen(
                settings = lightSettings,
                onChange = {},
                onBack = {},
                onOpenLicenses = {},
                customTemplateCount = 4,
                savedTagCount = 12,
                onExportBackup = {},
                onImportBackup = {},
                importPreview = BackupPreviewSummary(
                    exportedAtEpochMs = 1_798_800_000_000L,
                    appVersionName = "0.1.0",
                    templateCount = 6,
                    savedTagCount = 18,
                    recentTagCount = 3,
                ),
                onConfirmImportBackup = {},
                contentInsets = WindowInsets(0, 0, 0, 0),
            )
        }
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_SETTINGS_IMPORT_PREVIEW_DIALOG).captureRoboImage(
            filePath = LivePreviewConfig.snapshotPath("r16_settings_import_preview_light"),
        )
    }

    @Test
    fun render_r16_settings_appearance_cutout_pureBlack() {
        renderSingle(pureBlackSettings.copy(ignoreDisplayCutout = true)) {
            SettingsScreen(
                settings = pureBlackSettings.copy(ignoreDisplayCutout = true),
                onChange = {},
                onBack = {},
                onOpenLicenses = {},
                contentInsets = WindowInsets(0, 0, 0, 0),
            )
        }
        rule.onNodeWithTag(TAG_SETTINGS_IGNORE_CUTOUT).performScrollTo()
        rule.waitForIdle()
        rule.onRoot().captureRoboImage(
            filePath = LivePreviewConfig.snapshotPath("r16_settings_appearance_cutout_pureBlack"),
        )
    }

    private fun renderSingle(settings: PixFoldSettings, content: @Composable () -> Unit) {
        rule.setContent {
            PixFoldNativeTestHost(settings = settings) {
                content()
            }
        }
        rule.waitForIdle()
    }
}
