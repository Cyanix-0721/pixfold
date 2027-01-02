package com.cyanix.pixfold.ui.redesign.s0

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.cyanix.pixfold.domain.settings.AccentChoice
import com.cyanix.pixfold.domain.settings.PixFoldSettings
import com.cyanix.pixfold.domain.settings.ThemeMode
import com.cyanix.pixfold.ui.PixFoldNativeTestHost
import com.cyanix.pixfold.ui.PixFoldUiTestDefaults
import com.cyanix.pixfold.ui.assertAccessibleTargets
import com.cyanix.pixfold.ui.assertAllNodesFitViewport
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = PixFoldUiTestDefaults.QUALIFIER_ZH_PHONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class S0StaticMockupA11yTest {

    @get:Rule
    val rule = createComposeRule()

    private val pureBlackSettings = PixFoldSettings(
        themeMode = ThemeMode.Dark,
        accent = AccentChoice.Default,
        pureBlack = true,
    )

    @Test
    fun truncateMiddle_preserves_head_and_tail_with_single_ellipsis() {
        assertEquals("短标题", s0TruncateMiddle("短标题", maxChars = 14))
        val longName = "ようこそシャイニーソープ283"
        val truncated = s0TruncateMiddle(longName, maxChars = 11)
        assertEquals(11, truncated.length)
        assertTrue(truncated.startsWith("ようこそシ"))
        assertTrue(truncated.contains("…"))
        assertTrue(truncated.endsWith("ープ283"))
    }

    @Test
    fun fixtures_keep_volume_missing_and_replace_review_counts_consistent() {
        val missingVol = S0MockFixtures.shelfSeriesCards.single { it.id == "v2" }
        assertEquals("—", missingVol.cover.volumeMark, "卷号缺失封面不应显示虚构卷号 02")
        assertTrue(missingVol.meta.contains("卷号缺"), "卷号缺失副行应如实标注卷号缺")
        assertEquals("可交付", missingVol.status, "卷号缺已在 meta 标注，状态仅保留可交付")

        val reviewCount = S0MockFixtures.replacePairs.count { it.needsReview }
        assertEquals(2, reviewCount, "待核对筛选显示「待核对 2」，样本中须恰好有 2 条 needsReview")
        S0MockFixtures.replacePairs.forEach { pair ->
            if (pair.pageLabel != pair.newMark) {
                assertTrue(pair.needsReview, "页码 ${pair.pageLabel} 与新页号 ${pair.newMark} 不一致时须标 needsReview")
                assertEquals("尾号不同 · 待核对", pair.note)
            }
        }
    }

    @Test
    fun bookplateCover_and_segmentedSwitch_meet_a11y_and_viewport() {
        rule.setContent {
            PixFoldNativeTestHost(settings = pureBlackSettings) {
                var selectedTab by remember { mutableStateOf("a") }
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    S0SegmentedSwitch(
                        options = listOf("a" to "待整理 (4)", "b" to "书架 (15)"),
                        selected = selectedTab,
                        onSelect = { selectedTab = it },
                        tagPrefix = "s0-probe-seg",
                    )
                    S0QuietSection {
                        S0BookplateCover(
                            art = S0CoverArt(
                                paletteIndex = 0,
                                spineLabel = "子産み島",
                                volumeMark = "01",
                                sourceBadge = "CBZ",
                            ),
                            modifier = Modifier.width(120.dp),
                            selected = true,
                            cornerBadge = "替换",
                        )
                        Text("状态：2 项待确认")
                    }
                    S0HairlineDivider()
                }
            }
        }
        rule.waitForIdle()
        assertAllNodesFitViewport(rule)
        assertAccessibleTargets(rule)

        rule.onNodeWithTag("s0-probe-seg-0").assertIsSelected()
        rule.onNodeWithTag("s0-probe-seg-1").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("s0-probe-seg-1").assertIsSelected()
    }

    @Test
    fun workspaceTriage_fits_viewport_and_a11y_at_1x_and_1_3x() {
        var fontScale by mutableFloatStateOf(1.0f)
        rule.setContent {
            PixFoldNativeTestHost(settings = pureBlackSettings, fontScale = fontScale) {
                S0WorkspaceBenchScreen(initialTab = S0WorkspaceTab.Triage)
            }
        }
        listOf(1.0f, 1.3f).forEach { scale ->
            fontScale = scale
            rule.waitForIdle()
            assertAllNodesFitViewport(rule)
            assertAccessibleTargets(rule)
        }
        rule.onNodeWithText("当前工作区：test").assertIsDisplayed()
        rule.onNodeWithText("全部确认 (3)").assertIsDisplayed()
        rule.onNodeWithText("按目录分组").assertIsDisplayed()
    }

    @Test
    fun workspaceShelf_multiSelect_fits_viewport_and_a11y_at_1x_and_1_3x() {
        var fontScale by mutableFloatStateOf(1.0f)
        rule.setContent {
            PixFoldNativeTestHost(settings = pureBlackSettings, fontScale = fontScale) {
                S0WorkspaceBenchScreen(
                    initialTab = S0WorkspaceTab.Shelf,
                    multiSelectActive = true,
                )
            }
        }
        listOf(1.0f, 1.3f).forEach { scale ->
            fontScale = scale
            rule.waitForIdle()
            assertAllNodesFitViewport(rule)
            assertAccessibleTargets(rule)
        }
        rule.onNodeWithText("[青水庵] 子産み島 · 6 卷").assertIsDisplayed()
        rule.onNodeWithText("已选 3 项").assertIsDisplayed()
        rule.onNodeWithText("批量设置").assertIsDisplayed()
        rule.onNodeWithText("批量打包 (3)").assertIsDisplayed()
        rule.onNodeWithText("更新元数据").assertIsDisplayed()
    }

    @Test
    fun workspaceEmpty_fits_viewport_and_a11y_at_1x_and_1_3x() {
        var fontScale by mutableFloatStateOf(1.0f)
        rule.setContent {
            PixFoldNativeTestHost(settings = pureBlackSettings, fontScale = fontScale) {
                S0WorkspaceBenchScreen(hasWorkspace = false)
            }
        }
        listOf(1.0f, 1.3f).forEach { scale ->
            fontScale = scale
            rule.waitForIdle()
            assertAllNodesFitViewport(rule)
            assertAccessibleTargets(rule)
        }
        rule.onNodeWithText("选择漫画或图片文件夹").assertIsDisplayed()
        rule.onNodeWithText("选择文件夹").assertIsDisplayed()
        rule.onNodeWithText("最近工作区").assertIsDisplayed()
        rule.onNodeWithText("管理全部").assertIsDisplayed()
        rule.onAllNodesWithText("待整理 (4)").assertCountEquals(0)
        rule.onAllNodesWithText("书架 (15)").assertCountEquals(0)
    }

    @Test
    fun workbenchPages_fits_viewport_and_a11y_at_1x_and_1_3x() {
        var fontScale by mutableFloatStateOf(1.0f)
        rule.setContent {
            PixFoldNativeTestHost(settings = pureBlackSettings, fontScale = fontScale) {
                S0CollectionWorkbenchScreen(initialTab = S0WorkbenchTab.Pages)
            }
        }
        listOf(1.0f, 1.3f).forEach { scale ->
            fontScale = scale
            rule.waitForIdle()
            assertAllNodesFitViewport(rule)
            assertAccessibleTargets(rule)
        }
        rule.onNodeWithText("预览变更（2 项待确认）").assertIsDisplayed()
        rule.onNodeWithText("添加页面").assertIsDisplayed()
        rule.onNodeWithText("替换所选 (2)").assertIsDisplayed()
        rule.onNodeWithText("删除所选").assertIsDisplayed()
    }

    @Test
    fun workbenchDelivery_switches_between_folder_and_cbz_endpoints_without_leaking_comicInfo() {
        var fontScale by mutableFloatStateOf(1.0f)
        rule.setContent {
            PixFoldNativeTestHost(settings = pureBlackSettings, fontScale = fontScale) {
                S0CollectionWorkbenchScreen(
                    initialTab = S0WorkbenchTab.Delivery,
                    initialEndpoint = S0DeliveryEndpoint.PackCbz,
                )
            }
        }
        // PackCbz 下交付段与信息段均须通过 1.0f / 1.3f 视口与触控校验
        listOf(1.0f, 1.3f).forEach { scale ->
            fontScale = scale
            rule.waitForIdle()
            assertAllNodesFitViewport(rule)
            assertAccessibleTargets(rule)
        }
        rule.onAllNodesWithText(".cbz", substring = true, ignoreCase = true)
            .fetchSemanticsNodes().let { assertTrue(it.isNotEmpty(), "打包成 CBZ 下应显示 .cbz 输出") }
        rule.onAllNodesWithText("ComicInfo", substring = true, ignoreCase = true)
            .fetchSemanticsNodes().let { assertTrue(it.isNotEmpty(), "打包成 CBZ 下应显示 ComicInfo 变更") }

        rule.onNodeWithText("信息").performClick()
        listOf(1.0f, 1.3f).forEach { scale ->
            fontScale = scale
            rule.waitForIdle()
            assertAllNodesFitViewport(rule)
            assertAccessibleTargets(rule)
        }
        listOf("标题", "系列", "作者", "卷号", "语言").forEach { field ->
            rule.onNodeWithText(field).assertIsDisplayed()
        }

        // 切回交付段并选择「整理到文件夹」，两段都不得泄漏 ComicInfo / .cbz / 书籍字段
        rule.onNodeWithText("交付").performClick()
        rule.onNodeWithText("整理到文件夹").performClick()
        listOf(1.0f, 1.3f).forEach { scale ->
            fontScale = scale
            rule.waitForIdle()
            assertAllNodesFitViewport(rule)
            assertAccessibleTargets(rule)
        }
        rule.onNodeWithText("当前工作区（原地改名，不新建文件夹）", substring = true).assertIsDisplayed()
        rule.onNodeWithText("在文件管理器中打开", substring = true).assertIsDisplayed()
        rule.onAllNodesWithText("ComicInfo", substring = true, ignoreCase = true).assertCountEquals(0)
        rule.onAllNodesWithText(".cbz", substring = true, ignoreCase = true).assertCountEquals(0)

        rule.onNodeWithText("信息").performClick()
        listOf(1.0f, 1.3f).forEach { scale ->
            fontScale = scale
            rule.waitForIdle()
            assertAllNodesFitViewport(rule)
            assertAccessibleTargets(rule)
        }
        rule.onNodeWithText("当前终点为「整理到文件夹」").assertIsDisplayed()
        listOf("标题", "系列", "作者", "卷号", "语言").forEach { field ->
            rule.onAllNodesWithText(field).assertCountEquals(0)
        }
    }

    @Test
    fun replaceManifest_fits_viewport_and_a11y_at_1x_and_1_3x() {
        var fontScale by mutableFloatStateOf(1.0f)
        rule.setContent {
            PixFoldNativeTestHost(settings = pureBlackSettings, fontScale = fontScale) {
                S0ReplaceManifestScreen()
            }
        }
        listOf(1.0f, 1.3f).forEach { scale ->
            fontScale = scale
            rule.waitForIdle()
            assertAllNodesFitViewport(rule)
            assertAccessibleTargets(rule)
        }
        rule.onNodeWithText("按页序 (31/31)").assertIsDisplayed()
        rule.onNodeWithText("按文件名尾号").assertIsDisplayed()
        rule.onNodeWithText("替换 31 页").assertIsDisplayed()
    }
}
