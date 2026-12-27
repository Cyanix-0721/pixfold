package com.cyanix.pixfold.ui

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.cyanix.pixfold.domain.mock.MockData
import com.cyanix.pixfold.domain.mock.MockDataB
import com.cyanix.pixfold.domain.settings.AccentChoice
import com.cyanix.pixfold.domain.settings.PixFoldSettings
import com.cyanix.pixfold.domain.settings.ThemeMode
import com.cyanix.pixfold.ui.library.LibrarySteps
import com.cyanix.pixfold.ui.library.TAG_B_INTERRUPTED_DISMISS
import com.cyanix.pixfold.ui.library.TAG_B_INTERRUPTED_NOTICE
import com.cyanix.pixfold.ui.library.TAG_B_STEP_TABS
import com.cyanix.pixfold.ui.organize.OrganizeSteps
import com.cyanix.pixfold.ui.organize.TAG_STEP_TABS
import com.cyanix.pixfold.ui.workspace.TAG_WORKSPACE_BAR
import com.cyanix.pixfold.ui.workspace.WorkspaceState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 工作流 A/B 的「状态栏自适应」守护（用户 2026-12-14）：
 * 状态栏那一格要刷成页签头带的 surfaceContainerLow，而不是露根 Surface 的 background。
 *
 * 判据必须取像素 —— 「状态栏那格是什么颜色」在语义树里根本不存在。
 * 注入 `contentInsets = WindowInsets(top = 40.dp)` 模拟系统给的状态栏高度
 * （Robolectric 下系统 inset 恒为 0，与 HomeScreenTest 同一套注入办法）。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w361dp-h794dp-560dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WorkflowStatusBarBandTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val settings = PixFoldSettings(
        themeMode = ThemeMode.Light,
        accent = AccentChoice.Default,
    )

    private fun bitmap(): Bitmap = rule.onRoot().captureToImage().asAndroidBitmap()

    @Test
    fun organizeTopInsetPaintsBandColor() {
        var bandColor = 0
        rule.setContent {
            PixFoldNativeTestHost(settings = settings) {
                bandColor = MaterialTheme.colorScheme.surfaceContainerLow.toArgb()
                OrganizeSteps(
                    collections = MockData.workspaceA.collections,
                    contentInsets = WindowInsets(top = 40.dp),
                )
            }
        }
        rule.waitForIdle()
        assertEquals(
            bandColor,
            bitmap().getPixel(4, 4),
            "整理图片的状态栏那格必须是页签头带的 surfaceContainerLow",
        )
        val tabsTop = rule.onNodeWithTag(TAG_STEP_TABS).getUnclippedBoundsInRoot().top.value
        assertTrue(tabsTop >= 40f, "页签行仍须让开 40dp 顶部 inset，实测 top=${tabsTop}dp")
    }

    @Test
    fun libraryTopInsetPaintsBandColor() {
        var bandColor = 0
        rule.setContent {
            PixFoldNativeTestHost(settings = settings) {
                bandColor = MaterialTheme.colorScheme.surfaceContainerLow.toArgb()
                LibrarySteps(
                    rootPath = MockDataB.library.rootPath,
                    volumes = MockDataB.library.volumes,
                    contentInsets = WindowInsets(top = 40.dp),
                )
            }
        }
        rule.waitForIdle()
        assertEquals(
            bandColor,
            bitmap().getPixel(4, 4),
            "打包漫画的状态栏那格必须是页签头带的 surfaceContainerLow",
        )
        val tabsTop = rule.onNodeWithTag(TAG_B_STEP_TABS).getUnclippedBoundsInRoot().top.value
        assertTrue(tabsTop >= 40f, "页签行仍须让开 40dp 顶部 inset，实测 top=${tabsTop}dp")
    }

    @Test
    fun organizeWorkspaceBarTakesTopInsetWhenShown() {
        rule.setContent {
            PixFoldNativeTestHost(settings = settings) {
                OrganizeSteps(
                    collections = MockData.workspaceA.collections,
                    contentInsets = WindowInsets(top = 40.dp),
                    workspaceState = WorkspaceState.Loading,
                )
            }
        }
        rule.waitForIdle()
        val bar = rule.onNodeWithTag(TAG_WORKSPACE_BAR).getUnclippedBoundsInRoot()
        assertEquals(0f, bar.top.value, "工作区条出现时它才是屏幕上第一条，应从顶边开始")
        assertTrue(
            bar.bottom.value - bar.top.value >= 40f + 30f,
            "工作区条要吃掉 top inset（高度应含 40dp）：实测 ${bar.bottom.value - bar.top.value}dp",
        )
    }

    @Test
    fun libraryInterruptedNoticeTakesTopInsetWhenShown() {
        var errorContainer = 0
        rule.setContent {
            PixFoldNativeTestHost(settings = settings) {
                errorContainer = MaterialTheme.colorScheme.errorContainer.toArgb()
                LibrarySteps(
                    rootPath = MockDataB.library.rootPath,
                    volumes = MockDataB.library.volumes,
                    contentInsets = WindowInsets(top = 40.dp),
                    interruptedNotice = "上次被打断",
                )
            }
        }
        rule.waitForIdle()
        assertEquals(
            errorContainer,
            bitmap().getPixel(4, 4),
            "提示条出现时状态栏那格要跟它的 errorContainer 底色",
        )
        val notice = rule.onNodeWithTag(TAG_B_INTERRUPTED_NOTICE).getUnclippedBoundsInRoot()
        assertEquals(0f, notice.top.value, "提示条应从屏幕顶边开始")
        val dismissTop = rule.onNodeWithTag(TAG_B_INTERRUPTED_DISMISS).getUnclippedBoundsInRoot().top.value
        assertTrue(dismissTop >= 40f, "提示条内容仍须让开 40dp 顶部 inset，实测 top=${dismissTop}dp")
    }
}
