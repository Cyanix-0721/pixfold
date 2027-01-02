package com.cyanix.pixfold.ui.bench

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import com.cyanix.pixfold.domain.bench.buildInitialBenchState
import com.cyanix.pixfold.domain.settings.AccentChoice
import com.cyanix.pixfold.domain.settings.PixFoldSettings
import com.cyanix.pixfold.domain.settings.ThemeMode
import com.cyanix.pixfold.ui.LivePreviewConfig
import com.cyanix.pixfold.ui.PixFoldNativeTestHost
import com.cyanix.pixfold.ui.PixFoldUiTestDefaults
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
@Config(sdk = [36], qualifiers = PixFoldUiTestDefaults.QUALIFIER_ZH_PHONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class R17EdgeChecksRenderTest {

    @get:Rule
    val rule = createComposeRule()

    private val lightSettings = PixFoldSettings(ThemeMode.Light, AccentChoice.Default, pureBlack = false)
    private val pureBlackSettings = PixFoldSettings(ThemeMode.Dark, AccentChoice.Default, pureBlack = true)

    @Before
    fun requirePreviewOutDir() {
        Assume.assumeTrue(
            "R17 previews render only when ${LivePreviewConfig.PROP_OUT_DIR} is set",
            !System.getProperty(LivePreviewConfig.PROP_OUT_DIR).isNullOrBlank(),
        )
    }

    @Test
    fun render_r17_edge_none() {
        var settings by mutableStateOf(lightSettings)
        val recent = sampleRecentWorkspaces()
        rule.setContent {
            PixFoldNativeTestHost(settings = settings) {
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
                    recentWorkspaces = recent,
                    contentInsets = WindowInsets(0, 0, 0, 0),
                )
            }
        }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage(LivePreviewConfig.snapshotPath("r17_edge_none_light"))
        settings = pureBlackSettings
        rule.waitForIdle()
        rule.onRoot().captureRoboImage(LivePreviewConfig.snapshotPath("r17_edge_none_pureBlack"))
    }
}
