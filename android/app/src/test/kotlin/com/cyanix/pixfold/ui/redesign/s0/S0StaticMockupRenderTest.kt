package com.cyanix.pixfold.ui.redesign.s0

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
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
 * S0 静态视觉稿出图套件（受 `-Dpixfold.preview.outDir` 门控）。
 *
 * 未显式传入 `-Dpixfold.preview.outDir` 时（常规单测与 `--visual` 闸门）全部跳过，
 * 避免草稿截图污染 `src/test/snapshots/` 既有 30 张黄金图基线。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = PixFoldUiTestDefaults.QUALIFIER_ZH_PHONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class S0StaticMockupRenderTest {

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
            "S0 static mockups render only when ${LivePreviewConfig.PROP_OUT_DIR} is set",
            !System.getProperty(LivePreviewConfig.PROP_OUT_DIR).isNullOrBlank(),
        )
    }

    @Test
    fun render_workspace_triage() {
        captureBothThemes(baseName = "s0_workspace_triage") {
            S0WorkspaceBenchScreen(initialTab = S0WorkspaceTab.Triage)
        }
    }

    @Test
    fun render_workspace_shelf() {
        captureBothThemes(baseName = "s0_workspace_shelf") {
            S0WorkspaceBenchScreen(
                initialTab = S0WorkspaceTab.Shelf,
                multiSelectActive = true,
            )
        }
    }

    @Test
    fun render_workspace_empty() {
        captureBothThemes(baseName = "s0_workspace_empty") {
            S0WorkspaceBenchScreen(hasWorkspace = false)
        }
    }

    @Test
    fun render_workbench_pages() {
        captureBothThemes(baseName = "s0_workbench_pages") {
            S0CollectionWorkbenchScreen(initialTab = S0WorkbenchTab.Pages)
        }
    }

    @Test
    fun render_workbench_delivery() {
        captureBothThemes(baseName = "s0_workbench_delivery") {
            S0CollectionWorkbenchScreen(
                initialTab = S0WorkbenchTab.Delivery,
                initialEndpoint = S0DeliveryEndpoint.PackCbz,
            )
        }
    }

    @Test
    fun render_replace_manifest() {
        captureBothThemes(baseName = "s0_replace_manifest") {
            S0ReplaceManifestScreen()
        }
    }

    private fun captureBothThemes(
        baseName: String,
        content: @Composable () -> Unit,
    ) {
        var settings by mutableStateOf(pureBlackSettings)
        rule.setContent {
            PixFoldNativeTestHost(settings = settings) {
                content()
            }
        }
        rule.waitForIdle()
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
