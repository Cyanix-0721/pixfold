package com.cyanix.pixfold.ui.settings

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import com.cyanix.pixfold.data.SharedImportsCacheStats
import com.cyanix.pixfold.domain.settings.AccentChoice
import com.cyanix.pixfold.domain.settings.PixFoldSettings
import com.cyanix.pixfold.domain.settings.ThemeMode
import com.cyanix.pixfold.ui.LivePreviewConfig
import com.cyanix.pixfold.ui.PixFoldNativeTestHost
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
 * r16 设置页横屏双栏「存储」分类预览（受 `-Dpixfold.preview.outDir` 门控）。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "zh-rCN-w794dp-h361dp-560dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class R16SettingsBackupLandscapeRenderTest {

    @get:Rule
    val rule = createComposeRule()

    private val pureBlackSettings = PixFoldSettings(
        themeMode = ThemeMode.Dark,
        accent = AccentChoice.Default,
        pureBlack = true,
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
    fun render_r16_settings_storage_landscape() {
        rule.setContent {
            PixFoldNativeTestHost(settings = pureBlackSettings) {
                SettingsScreen(
                    settings = pureBlackSettings,
                    onChange = {},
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
        rule.onNodeWithTag(settingsCategoryTag(SettingsCategory.Storage)).performClick()
        rule.waitForIdle()
        rule.onRoot().captureRoboImage(
            filePath = LivePreviewConfig.snapshotPath("r16_settings_storage_landscape_pureBlack"),
        )
    }
}
