package com.cyanix.pixfold.ui.bench

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.cyanix.pixfold.domain.bench.buildInitialBenchState
import com.cyanix.pixfold.domain.settings.AccentChoice
import com.cyanix.pixfold.domain.settings.PixFoldSettings
import com.cyanix.pixfold.domain.settings.ThemeMode
import com.cyanix.pixfold.ui.PixFoldNativeTestHost
import com.cyanix.pixfold.ui.assertAccessibleTargets
import com.cyanix.pixfold.ui.assertAllNodesFitViewport
import com.cyanix.pixfold.ui.workspace.WorkspaceState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "zh-rCN-w794dp-h361dp-560dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class EdgeUiClosureLandscapeTest {

    @get:Rule
    val rule = createComposeRule()

    private val pureBlackSettings = PixFoldSettings(
        themeMode = ThemeMode.Dark,
        accent = AccentChoice.Default,
        pureBlack = true,
    )

    @Test
    fun `landscape empty workspace hides tabs and passes 1_3x viewport and 48dp touch targets`() {
        rule.setContent {
            PixFoldNativeTestHost(settings = pureBlackSettings, fontScale = 1.3f) {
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
        rule.onNodeWithTag(TAG_BENCH_TAB_TRIAGE).assertDoesNotExist()
        rule.onNodeWithTag(TAG_BENCH_TAB_SHELF).assertDoesNotExist()
        rule.onNodeWithTag(TAG_BENCH_PICK_FOLDER).assertIsDisplayed()
        assertAllNodesFitViewport(rule, maxWidthDp = 794.dp)
        assertAccessibleTargets(rule)
    }
}
