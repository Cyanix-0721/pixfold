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
 * 设置页「存储 → 清理分享临时缓存」3 场景 × 双主题离线出图套件（受 `-Dpixfold.preview.outDir` 门控）。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = PixFoldUiTestDefaults.QUALIFIER_ZH_PHONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SettingsShareCacheRenderTest {

    @get:Rule
    val rule = createComposeRule()

    private val pureBlackSettings = PixFoldSettings(
        themeMode = ThemeMode.Dark,
        accent = AccentChoice.Default,
        pureBlack = true,
    )

    private val lightSettings = PixFoldSettings(
        themeMode = ThemeMode.Light,
        accent = AccentChoice.Default,
        pureBlack = false,
    )

    @Before
    fun requirePreviewOutDir() {
        Assume.assumeTrue(
            "Settings share cache previews render only when ${LivePreviewConfig.PROP_OUT_DIR} is set",
            !System.getProperty(LivePreviewConfig.PROP_OUT_DIR).isNullOrBlank(),
        )
    }

    @Test
    fun render_settings_share_cache_populated() {
        val populated = SharedImportsCacheStats(
            fileCount = 3,
            totalBytes = (84.6 * 1024.0 * 1024.0).toLong(),
        )
        captureBothThemes(
            baseName = "settings_share_cache_populated",
            afterRender = {
                rule.onNodeWithTag(TAG_SETTINGS_CLEAR_SHARE_CACHE).performScrollTo()
                rule.waitForIdle()
            },
        ) { current ->
            SettingsScreen(
                settings = current,
                onChange = {},
                onBack = {},
                onOpenLicenses = {},
                contentInsets = WindowInsets(0, 0, 0, 0),
                shareCacheStats = populated,
                onClearShareCache = { populated },
            )
        }
    }

    @Test
    fun render_settings_share_cache_dialog() {
        val populated = SharedImportsCacheStats(
            fileCount = 3,
            totalBytes = (84.6 * 1024.0 * 1024.0).toLong(),
        )
        captureBothThemes(
            baseName = "settings_share_cache_dialog",
            afterRender = {
                rule.onNodeWithTag(TAG_SETTINGS_CLEAR_SHARE_CACHE).performScrollTo()
                rule.onNodeWithTag(TAG_SETTINGS_CLEAR_SHARE_CACHE).performClick()
                rule.waitForIdle()
            },
        ) { current ->
            SettingsScreen(
                settings = current,
                onChange = {},
                onBack = {},
                onOpenLicenses = {},
                contentInsets = WindowInsets(0, 0, 0, 0),
                shareCacheStats = populated,
                onClearShareCache = { populated },
            )
        }
    }

    @Test
    fun render_settings_share_cache_empty() {
        captureBothThemes(
            baseName = "settings_share_cache_empty",
            afterRender = {
                rule.onNodeWithTag(TAG_SETTINGS_CLEAR_SHARE_CACHE).performScrollTo()
                rule.waitForIdle()
            },
        ) { current ->
            SettingsScreen(
                settings = current,
                onChange = {},
                onBack = {},
                onOpenLicenses = {},
                contentInsets = WindowInsets(0, 0, 0, 0),
                shareCacheStats = SharedImportsCacheStats(0, 0L),
                onClearShareCache = { SharedImportsCacheStats(0, 0L) },
            )
        }
    }

    private fun captureBothThemes(
        baseName: String,
        afterRender: () -> Unit = {},
        content: @Composable (PixFoldSettings) -> Unit,
    ) {
        var settings by mutableStateOf(pureBlackSettings)
        rule.setContent {
            PixFoldNativeTestHost(settings = settings) {
                content(settings)
            }
        }
        rule.waitForIdle()
        afterRender()
        rule.onRoot().captureRoboImage(
            filePath = LivePreviewConfig.snapshotPath("${baseName}_pure_black"),
        )

        settings = lightSettings
        rule.waitForIdle()
        rule.onRoot().captureRoboImage(
            filePath = LivePreviewConfig.snapshotPath("${baseName}_light"),
        )
    }
}
