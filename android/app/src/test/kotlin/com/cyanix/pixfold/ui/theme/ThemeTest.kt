package com.cyanix.pixfold.ui.theme

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.v2.createComposeRule
import com.cyanix.pixfold.domain.settings.AccentChoice
import com.cyanix.pixfold.domain.settings.PixFoldSettings
import com.cyanix.pixfold.domain.settings.ThemeMode
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * M3 合规断言(HANDBOOK §6.5 / 规格 §2 约束 13)。
 *
 * 钉死两件事:
 *  1. 主题确实经 material3 语义角色提供颜色/排版/形状(组件才能不硬编码);
 *  2. 深色模式确实切换了配色(不能只做浅色一套)。
 *
 * 用 `dynamicColor = false` 走静态 scheme,使断言在测试环境**确定**(动态取色依赖系统壁纸资源)。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ThemeTest {

    @get:Rule
    val rule = createComposeRule()

    @Test
    fun `theme exposes material3 semantic roles`() {
        var hasColorScheme = false
        var hasTypography = false
        var hasShapes = false

        rule.setContent {
            PixFoldTheme(dynamicColor = false) {
                val density = LocalDensity.current
                hasColorScheme = MaterialTheme.colorScheme.primary != androidx.compose.ui.graphics.Color.Unspecified
                hasTypography = MaterialTheme.typography.bodyMedium.fontSize.value > 0f
                hasShapes = MaterialTheme.shapes.medium.topStart.toPx(Size(100f, 100f), density) > 0f &&
                    MaterialTheme.shapes.small != MaterialTheme.shapes.large
            }
        }

        assertTrue(hasColorScheme, "应提供 colorScheme 语义角色")
        assertTrue(hasTypography, "应提供 typography 语义层级")
        assertTrue(hasShapes, "应提供 shapes 语义层级")
    }

    @Test
    fun `dark theme uses a different color scheme than light`() {
        var lightPrimary: androidx.compose.ui.graphics.Color? = null
        var darkPrimary: androidx.compose.ui.graphics.Color? = null

        rule.setContent {
            if (darkPrimary == null) {
                PixFoldTheme(darkTheme = false, dynamicColor = false) { lightPrimary = MaterialTheme.colorScheme.primary }
                PixFoldTheme(darkTheme = true, dynamicColor = false) { darkPrimary = MaterialTheme.colorScheme.primary }
            }
        }

        assertNotEquals(lightPrimary, darkPrimary, "深色模式必须切换配色(不能只做浅色一套)")
    }

    /**
     * expressive 主题必须真的把 `MotionScheme.expressive()` 装进去。
     *
     * 为什么这条断言有意义:`MaterialExpressiveTheme` 与 `MaterialTheme` 的差别**只**在
     * motionScheme(颜色/形状/排版走同一套)。若谁把调用改回 `MaterialTheme`,编译照过、
     * 界面对、所有既有测试照绿 —— 只有动效悄悄退回 standard。这里用「默认空间动效规格
     * 与 standard 不相等」把它钉住(SpringSpec 是 data class,可直接比较)。
     */
    @Test
    fun `expressive theme installs the expressive motion scheme`() {
        var spatial: androidx.compose.animation.core.FiniteAnimationSpec<Float>? = null

        rule.setContent {
            PixFoldTheme(dynamicColor = false) {
                spatial = MaterialTheme.motionScheme.defaultSpatialSpec()
            }
        }

        val standard = androidx.compose.material3.MotionScheme.standard().defaultSpatialSpec<Float>()
        assertNotEquals(
            standard,
            spatial,
            "主题装的应是 MotionScheme.expressive(),而不是 standard",
        )
    }

    @Test
    fun `PixFoldTheme exposes LocalIgnoreDisplayCutout and switches pixFoldSafeDrawingInsets`() {
        var defaultFlag: Boolean? = null
        var ignoredFlag: Boolean? = null
        var defaultInsets: WindowInsets? = null
        var ignoredInsets: WindowInsets? = null

        rule.setContent {
            PixFoldTheme(
                settings = PixFoldSettings(
                    themeMode = ThemeMode.Light,
                    accent = AccentChoice.Default,
                    ignoreDisplayCutout = false,
                ),
            ) {
                defaultFlag = LocalIgnoreDisplayCutout.current
                defaultInsets = pixFoldSafeDrawingInsets()
            }
            PixFoldTheme(
                settings = PixFoldSettings(
                    themeMode = ThemeMode.Light,
                    accent = AccentChoice.Default,
                    ignoreDisplayCutout = true,
                ),
            ) {
                ignoredFlag = LocalIgnoreDisplayCutout.current
                ignoredInsets = pixFoldSafeDrawingInsets()
            }
        }
        rule.waitForIdle()

        assertEquals(false, defaultFlag, "默认应关闭忽略挖孔")
        assertEquals(true, ignoredFlag, "开启忽略挖孔后 LocalIgnoreDisplayCutout 应为 true")
        assertNotEquals(
            defaultInsets,
            ignoredInsets,
            "开启忽略挖孔应切换到 systemBars ∪ ime 而不是继续返回 safeDrawing",
        )
        assertFalse(defaultFlag == ignoredFlag)
    }
}
