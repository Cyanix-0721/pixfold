package com.cyanix.pixfold.ui.settings

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.cyanix.pixfold.R
import com.cyanix.pixfold.TestText
import com.cyanix.pixfold.data.BackupDecodeError
import com.cyanix.pixfold.data.SharedImportsCacheStats
import com.cyanix.pixfold.domain.settings.AccentChoice
import com.cyanix.pixfold.domain.settings.BackupPreviewSummary
import com.cyanix.pixfold.domain.settings.BackupRestoreMode
import com.cyanix.pixfold.domain.settings.ConfigResetOptions
import com.cyanix.pixfold.domain.settings.PixFoldSettings
import com.cyanix.pixfold.domain.settings.ThemeMode
import com.cyanix.pixfold.ui.PixFoldNativeTestHost
import com.cyanix.pixfold.ui.PixFoldUiTestDefaults
import com.cyanix.pixfold.ui.assertAccessibleTargets
import com.cyanix.pixfold.ui.assertAllNodesFitViewport
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = PixFoldUiTestDefaults.QUALIFIER_ZH_PHONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SettingsBackupRestoreUiTest {

    @get:Rule
    val rule = createComposeRule()

    private val lightSettings = PixFoldSettings(
        themeMode = ThemeMode.Light,
        accent = AccentChoice.Default,
        pureBlack = false,
        diskCacheLimitMb = 1024,
    )

    @Test
    fun `portrait settings keeps exactly one reset button and reset dialog defaults checkboxes off`() {
        var latestSettings = lightSettings
        var latestOptions: ConfigResetOptions? = null

        rule.setContent {
            PixFoldNativeTestHost(settings = lightSettings) {
                SettingsScreen(
                    settings = lightSettings,
                    onChange = { latestSettings = it },
                    onBack = {},
                    onOpenLicenses = {},
                    customTemplateCount = 4,
                    savedTagCount = 12,
                    recentTagCount = 2,
                    onExportBackup = {},
                    onImportBackup = {},
                    onResetWithOptions = { latestOptions = it },
                    contentInsets = WindowInsets(0, 0, 0, 0),
                )
            }
        }
        rule.waitForIdle()
        // Review Focus #5: 全页严格只有 1 个 TAG_SETTINGS_RESET
        rule.onAllNodesWithTag(TAG_SETTINGS_RESET).assertCountEquals(1)

        rule.onNodeWithTag(TAG_SETTINGS_RESET).performScrollTo()
        rule.onNodeWithTag(TAG_SETTINGS_RESET).performClick()
        rule.waitForIdle()

        rule.onNodeWithTag(TAG_SETTINGS_RESET_DIALOG).assertIsDisplayed()
        rule.onNodeWithTag(TAG_SETTINGS_RESET_CLEAR_TEMPLATES).assertIsOff()
        rule.onNodeWithTag(TAG_SETTINGS_RESET_CLEAR_TAGS).assertIsOff()

        // 默认不勾选直接确认 -> 仅重置 PixFoldSettings，不清空模板或标签库
        rule.onNodeWithTag(TAG_SETTINGS_RESET_CONFIRM).performClick()
        rule.waitForIdle()
        assertEquals(PixFoldSettings(), latestSettings)
        assertEquals(ConfigResetOptions(clearCustomTemplates = false, clearTagLibrary = false), latestOptions)

        // 再次打开并显式勾选两项 -> 上报 (true, true)
        rule.onNodeWithTag(TAG_SETTINGS_RESET).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_SETTINGS_RESET_CLEAR_TEMPLATES).performClick()
        rule.onNodeWithTag(TAG_SETTINGS_RESET_CLEAR_TAGS).performClick()
        rule.onNodeWithTag(TAG_SETTINGS_RESET_CONFIRM).performClick()
        rule.waitForIdle()
        assertEquals(ConfigResetOptions(clearCustomTemplates = true, clearTagLibrary = true), latestOptions)
    }

    @Test
    fun `reset dialog disables optional checkboxes when template and tag counts are zero`() {
        rule.setContent {
            PixFoldNativeTestHost(settings = lightSettings) {
                SettingsScreen(
                    settings = lightSettings,
                    onChange = {},
                    onBack = {},
                    onOpenLicenses = {},
                    customTemplateCount = 0,
                    savedTagCount = 0,
                    recentTagCount = 0,
                    onExportBackup = {},
                    onImportBackup = {},
                    onResetWithOptions = {},
                    contentInsets = WindowInsets(0, 0, 0, 0),
                )
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_SETTINGS_RESET).performScrollTo()
        rule.onNodeWithTag(TAG_SETTINGS_RESET).performClick()
        rule.waitForIdle()

        rule.onNodeWithTag(TAG_SETTINGS_RESET_CLEAR_TEMPLATES).assertIsNotEnabled()
        rule.onNodeWithTag(TAG_SETTINGS_RESET_CLEAR_TAGS).assertIsNotEnabled()
    }

    @Test
    fun `import preview defaults to MergeKeep and supports switching to OverwriteAll`() {
        val modes = mutableListOf<BackupRestoreMode>()
        val preview = BackupPreviewSummary(
            exportedAtEpochMs = 1_798_800_000_000L,
            appVersionName = "0.1.0",
            templateCount = 6,
            savedTagCount = 18,
            recentTagCount = 3,
        )
        rule.setContent {
            PixFoldNativeTestHost(settings = lightSettings) {
                SettingsScreen(
                    settings = lightSettings,
                    onChange = {},
                    onBack = {},
                    onOpenLicenses = {},
                    importPreview = preview,
                    onConfirmImportBackup = { modes += it },
                    contentInsets = WindowInsets(0, 0, 0, 0),
                )
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_SETTINGS_IMPORT_PREVIEW_DIALOG).assertIsDisplayed()
        rule.onNodeWithTag(TAG_SETTINGS_IMPORT_CONFIRM).performClick()
        rule.waitForIdle()
        assertEquals(listOf(BackupRestoreMode.MergeKeep), modes)

        rule.onNodeWithTag(TAG_SETTINGS_IMPORT_MODE_OVERWRITE).performClick()
        rule.onNodeWithTag(TAG_SETTINGS_IMPORT_CONFIRM).performClick()
        rule.waitForIdle()
        assertEquals(listOf(BackupRestoreMode.MergeKeep, BackupRestoreMode.OverwriteAll), modes)
    }

    @Test
    fun `all five BackupDecodeError values show readable error dialog without confirming import`() {
        var confirmed = 0
        val expectedByError = mapOf(
            BackupDecodeError.TooLarge to R.string.settings_import_error_too_large,
            BackupDecodeError.InvalidJson to R.string.settings_import_error_invalid_json,
            BackupDecodeError.UnsupportedSchema to R.string.settings_import_error_unsupported_schema,
            BackupDecodeError.InvalidStructure to R.string.settings_import_error_invalid_structure,
            BackupDecodeError.ReadFailed to R.string.settings_import_error_read_failed,
        )
        var currentError by mutableStateOf<BackupDecodeError?>(BackupDecodeError.TooLarge)

        rule.setContent {
            PixFoldNativeTestHost(settings = lightSettings) {
                SettingsScreen(
                    settings = lightSettings,
                    onChange = {},
                    onBack = {},
                    onOpenLicenses = {},
                    importError = currentError,
                    onConfirmImportBackup = { confirmed++ },
                    onDismissImportError = { currentError = null },
                    contentInsets = WindowInsets(0, 0, 0, 0),
                )
            }
        }
        expectedByError.forEach { (err, msgRes) ->
            currentError = err
            rule.waitForIdle()
            rule.onNodeWithTag(TAG_SETTINGS_IMPORT_ERROR_DIALOG).assertIsDisplayed()
            rule.onNodeWithText(TestText.of(msgRes)).assertExists()
        }
        assertEquals(0, confirmed)
    }

    @Test
    fun `storage backup rows and dialogs satisfy 1_3x viewport and 48dp touch targets`() {
        var preview by mutableStateOf<BackupPreviewSummary?>(null)
        rule.setContent {
            PixFoldNativeTestHost(settings = lightSettings, fontScale = 1.3f) {
                SettingsScreen(
                    settings = lightSettings,
                    onChange = {},
                    onBack = {},
                    onOpenLicenses = {},
                    shareCacheStats = SharedImportsCacheStats(3, 42_500_000L),
                    onClearShareCache = { SharedImportsCacheStats(0, 0L) },
                    customTemplateCount = 4,
                    savedTagCount = 12,
                    recentTagCount = 3,
                    onExportBackup = {},
                    onImportBackup = {},
                    importPreview = preview,
                    onResetWithOptions = {},
                    contentInsets = WindowInsets(0, 0, 0, 0),
                )
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_SETTINGS_RESET).performScrollTo()
        rule.waitForIdle()
        assertAllNodesFitViewport(rule)
        assertAccessibleTargets(rule)

        rule.onNodeWithTag(TAG_SETTINGS_RESET).performClick()
        rule.waitForIdle()
        assertAllNodesFitViewport(rule)
        assertAccessibleTargets(rule)
        rule.onNodeWithText(TestText.of(R.string.settings_reset_cancel)).performClick()
        rule.waitForIdle()

        preview = BackupPreviewSummary(
            exportedAtEpochMs = 1_798_800_000_000L,
            appVersionName = "0.1.0",
            templateCount = 6,
            savedTagCount = 18,
            recentTagCount = 3,
        )
        rule.waitForIdle()
        assertAllNodesFitViewport(rule)
        assertAccessibleTargets(rule)
    }
}
