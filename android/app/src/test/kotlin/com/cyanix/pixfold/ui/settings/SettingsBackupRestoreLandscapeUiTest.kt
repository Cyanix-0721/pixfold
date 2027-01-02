package com.cyanix.pixfold.ui.settings

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.cyanix.pixfold.data.SharedImportsCacheStats
import com.cyanix.pixfold.domain.settings.AccentChoice
import com.cyanix.pixfold.domain.settings.PixFoldSettings
import com.cyanix.pixfold.domain.settings.ThemeMode
import com.cyanix.pixfold.ui.PixFoldNativeTestHost
import com.cyanix.pixfold.ui.assertAccessibleTargets
import com.cyanix.pixfold.ui.assertAllNodesFitViewport
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "zh-rCN-w794dp-h361dp-560dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SettingsBackupRestoreLandscapeUiTest {

    @get:Rule
    val rule = createComposeRule()

    private val pureBlackSettings = PixFoldSettings(
        themeMode = ThemeMode.Dark,
        accent = AccentChoice.Default,
        pureBlack = true,
        diskCacheLimitMb = 1024,
    )

    @Test
    fun `landscape storage holds export import and reset while about has no reset button`() {
        rule.setContent {
            PixFoldNativeTestHost(settings = pureBlackSettings, fontScale = 1.3f) {
                SettingsScreen(
                    settings = pureBlackSettings,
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
                    onResetWithOptions = {},
                    contentInsets = WindowInsets(0, 0, 0, 0),
                )
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag(settingsCategoryTag(SettingsCategory.Storage)).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_SETTINGS_EXPORT_BACKUP).assertIsDisplayed()
        rule.onNodeWithTag(TAG_SETTINGS_IMPORT_BACKUP).assertExists()
        rule.onNodeWithTag(TAG_SETTINGS_RESET).assertExists()
        assertAllNodesFitViewport(rule, maxWidthDp = 794.dp)
        assertAccessibleTargets(rule)

        rule.onNodeWithTag(settingsCategoryTag(SettingsCategory.About)).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_SETTINGS_RESET).assertDoesNotExist()
    }
}
