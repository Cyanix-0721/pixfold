package com.cyanix.pixfold.ui.bench

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import com.cyanix.pixfold.domain.bench.buildInitialBenchState
import com.cyanix.pixfold.domain.settings.AccentChoice
import com.cyanix.pixfold.domain.settings.PixFoldSettings
import com.cyanix.pixfold.domain.settings.ThemeMode
import com.cyanix.pixfold.ui.LivePreviewConfig
import com.cyanix.pixfold.ui.PixFoldNativeTestHost
import com.cyanix.pixfold.ui.workspace.WorkspaceState
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assume
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "zh-rCN-w794dp-h361dp-560dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class R17EdgeChecksLandscapeRenderTest {

    @get:Rule
    val rule = createComposeRule()

    private val pureBlackSettings = PixFoldSettings(ThemeMode.Dark, AccentChoice.Default, pureBlack = true)

    @Before
    fun requirePreviewOutDir() {
        Assume.assumeTrue(
            "R17 previews render only when ${LivePreviewConfig.PROP_OUT_DIR} is set",
            !System.getProperty(LivePreviewConfig.PROP_OUT_DIR).isNullOrBlank(),
        )
    }

    @Test
    fun render_r17_edge_none_landscape() {
        rule.setContent {
            PixFoldNativeTestHost(settings = pureBlackSettings) {
                WorkspaceBenchScreen(
                    workspaceState = WorkspaceState.None,
                    benchState = buildInitialBenchState(null, emptyList()),
                    onBenchStateChange = {},
                    onPickWorkspace = {},
                    onOpenWorkspaceList = {},
                    onStartScan = {},
                    onOpenCollection = {},
                    onOpenActivity = {},
                    onOpenSettings = {},
                    recentWorkspaces = sampleRecentWorkspaces(),
                    contentInsets = WindowInsets(0, 0, 0, 0),
                )
            }
        }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage(LivePreviewConfig.snapshotPath("r17_edge_none_landscape_pureBlack"))
    }
}
