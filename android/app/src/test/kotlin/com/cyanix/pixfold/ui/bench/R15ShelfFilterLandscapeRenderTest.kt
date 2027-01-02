package com.cyanix.pixfold.ui.bench

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import com.cyanix.pixfold.domain.bench.ShelfFilterState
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

/**
 * r15 书架折叠检索筛选面板横屏双栏预览（右栏顶部展开，左栏保持紧凑不溢出）。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "zh-rCN-w794dp-h361dp-560dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class R15ShelfFilterLandscapeRenderTest {

    @get:Rule
    val rule = createComposeRule()

    private val pureBlackSettings = PixFoldSettings(
        themeMode = ThemeMode.Dark,
        accent = AccentChoice.Default,
        pureBlack = true,
    )

    @Before
    fun requirePreviewOutDir() {
        Assume.assumeTrue(
            "R15 previews render only when ${LivePreviewConfig.PROP_OUT_DIR} is set",
            !System.getProperty(LivePreviewConfig.PROP_OUT_DIR).isNullOrBlank(),
        )
    }

    @Test
    fun render_r15_shelf_filter_landscape() {
        val sample = buildR15SampleShelf()
        val activeFilter = ShelfFilterState(
            requiredTags = setOf("全彩", "单行本"),
        )
        rule.setContent {
            PixFoldNativeTestHost(settings = pureBlackSettings) {
                WorkspaceBenchScreen(
                    workspaceState = WorkspaceState.Ready(sample.handle, sample.collections),
                    benchState = sample.benchState,
                    onBenchStateChange = {},
                    onPickWorkspace = {},
                    onOpenWorkspaceList = {},
                    onStartScan = {},
                    onOpenCollection = {},
                    onOpenActivity = {},
                    onOpenSettings = {},
                    volumeByCollectionId = sample.volumes,
                    tagLibraryState = sample.tagLibrary,
                    initialShelfFilter = activeFilter,
                    initialShelfFilterExpanded = true,
                    contentInsets = WindowInsets(0, 0, 0, 0),
                )
            }
        }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage(
            filePath = LivePreviewConfig.snapshotPath("r15_shelf_filter_landscape_pureBlack"),
        )
    }
}
