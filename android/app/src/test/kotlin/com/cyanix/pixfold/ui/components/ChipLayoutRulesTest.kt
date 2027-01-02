package com.cyanix.pixfold.ui.components

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.longClick
import com.cyanix.pixfold.R
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 芯片的排布规则 + 「纯图标动作按钮」回归护栏。
 *
 * ## 只能断语义、不能断外观
 *
 * Robolectric 不做真实文本测量(芯片标签宽度一律 ~0),依赖真实宽度的结论离线断不出,
 * 故这里断**语义事实**;「两级展开」改版(2026-12-10)后二级不再内联插入框,改成
 * 「抽屉内两级转场 + ← 返回」——相关结构由源码结构守卫覆盖。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w361dp-h794dp-560dpi")
class ChipLayoutRulesTest {

    @get:Rule
    val rule = createComposeRule()

    private val manyItems = (1..12).map { "item-$it" }

    private fun showRow(
        items: List<String> = manyItems,
        collapseLines: Int = CHIP_COLLAPSE_LINES,
        emphasized: Boolean = false,
        chipTextMaxLines: Int = Int.MAX_VALUE,
        activeId: String = items.first(),
    ) {
        rule.setContent {
            SingleSelectChipRow(
                items = items,
                activeId = activeId,
                idOf = { it },
                onSelect = {},
                selectorTag = TAG_ROW,
                chipTag = { id -> "chip-$id" },
                allEntryTag = TAG_ALL,
                chipDescription = { it },
                allEntryText = { n -> "all $n" },
                collapseLines = collapseLines,
                emphasized = emphasized,
                chipLabel = { it },
                chipTextMaxLines = chipTextMaxLines,
            )
        }
    }

    @Test
    fun `a collapsing row offers an entry to everything`() {
        showRow()
        rule.onNodeWithTag(TAG_ALL).assertIsDisplayed()
    }

    @Test
    fun `the collapse entry counts every item, not just the shown ones`() {
        showRow()
        rule.onNodeWithText("all 12").assertIsDisplayed()
    }

    @Test
    fun `the collapse chip is the same size as a normal chip`() {
        showRow()
        val chip = rule.onNodeWithTag("chip-item-1").getUnclippedBoundsInRoot()
        val entry = rule.onNodeWithTag(TAG_ALL).getUnclippedBoundsInRoot()
        val chipWidth = chip.right.value - chip.left.value
        val entryWidth = entry.right.value - entry.left.value
        assertTrue(entryWidth in 96f..156f, "收口芯片宽度必须落在 [96,156]dp,实际 $entryWidth")
        assertTrue(chipWidth in 96f..156f, "普通芯片宽度也必须落在 [96,156]dp,实际 $chipWidth")
    }

    @Test
    fun `the chip text is centered inside the chip`() {
        val src = java.io.File("src/main/kotlin/com/cyanix/pixfold/ui/components/SingleSelectChipRow.kt")
            .readText()
        assertTrue(src.contains("textAlign = TextAlign.Center"), "芯片内文字必须居中(用户 2026-10-21 裁决)")
    }

    @Test
    fun `the text line cap is actually applied to the text`() {
        val src = java.io.File("src/main/kotlin/com/cyanix/pixfold/ui/components/SingleSelectChipRow.kt")
            .readText()
        assertTrue(src.contains("maxLines = textMaxLines"), "芯片文字行数上限必须来自参数 textMaxLines")
    }

    @Test
    fun `a row within the line cap shows no entry`() {
        showRow(items = listOf("a", "b"))
        rule.onNodeWithTag(TAG_ALL).assertDoesNotExist()
    }

    @Test
    fun `the collapse chip expands the remaining chips in place`() {
        showRow()
        rule.onNodeWithTag("chip-item-12").assertDoesNotExist()
        rule.onNodeWithTag(TAG_ALL).performClick()
        rule.onNodeWithTag("chip-item-12").assertIsDisplayed()
    }

    @Test
    fun `the collapse chip stays reachable after expanding`() {
        showRow()
        rule.onNodeWithTag(TAG_ALL).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_ALL).assertIsDisplayed().performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("chip-item-12").assertDoesNotExist()
    }

    @Test
    fun `the collapse chip has a 48dp touch target`() {
        showRow()
        val entry = rule.onNodeWithTag(TAG_ALL).getUnclippedBoundsInRoot()
        val height = entry.bottom.value - entry.top.value
        assertTrue(height >= 48f, "收口芯片触摸目标必须 ≥48dp(AGENTS.md §2.7),实际 $height")
    }

    @Test
    fun `the row collapses at three chip lines`() {
        assertEquals(3, CHIP_COLLAPSE_LINES)
        val src = java.io.File("src/main/kotlin/com/cyanix/pixfold/ui/components/TwoLevelChipRows.kt").readText()
        val code = src.lines().filterNot { it.trimStart().startsWith("//") || it.trimStart().startsWith("*") }
        assertFalse(code.any { it.contains("TOP_CHIP_MAX_LINES") }, "TOP_CHIP_MAX_LINES 已作废")
        assertTrue(src.contains("collapseLines = Int.MAX_VALUE"), "二级(单本层)必须不收口")
    }

    @Test
    fun `both levels share the same chip text line cap`() {
        assertEquals(6, CHIP_TEXT_MAX_LINES)
        val src = java.io.File("src/main/kotlin/com/cyanix/pixfold/ui/components/TwoLevelChipRows.kt").readText()
        assertEquals(false, src.contains("chipTextMaxLines ="), "两级文字行数上限应统一走默认值")
    }

    /**
     * 一级行垫底色;二级(单本层)不再自垫底托(2026-12-10 改为抽屉内转场,底托由抽屉承担)。
     * 只能守源码:Robolectric LEGACY 渲染不出真实颜色。
     */
    @Test
    fun `the top row paints a backdrop and the child row does not double it`() {
        val row = java.io.File("src/main/kotlin/com/cyanix/pixfold/ui/components/SingleSelectChipRow.kt").readText()
        val two = java.io.File("src/main/kotlin/com/cyanix/pixfold/ui/components/TwoLevelChipRows.kt").readText()
        assertTrue(row.contains("alpha = if (emphasized) 0.45f else 0.18f"), "1 级行要垫底色(0.45/0.18),不能裸着")
        assertTrue(row.contains(".padding(horizontal = 0.dp, vertical = 2.dp)"), "芯片行横向外边距清零、纵向留 2dp")
        assertTrue(two.contains("surface = false"), "二级单本层不再垫底托(抽屉已有底色)")
    }

    /** 2026-12-10 改版:二级不再内联插入框,改为「抽屉内两级转场 + ← 返回」。 */
    @Test
    fun `two level rows transition inside the sheet with a back row`() {
        val two = java.io.File("src/main/kotlin/com/cyanix/pixfold/ui/components/TwoLevelChipRows.kt").readText()
        val wf = java.io.File("src/main/kotlin/com/cyanix/pixfold/ui/components/WaterfallChipSection.kt").readText()
        val code = two.lines()
            .filterNot { it.trimStart().startsWith("//") || it.trimStart().startsWith("*") }
            .joinToString("\n")
        assertTrue(wf.contains("BottomUpSheet("), "芯片瀑布流入口必须用 BottomUpSheet 从底部弹抽屉")
        assertTrue(code.contains("AnimatedContent("), "两级之间必须用 AnimatedContent 转场")
        assertTrue(two.contains("\u2190 返回"), "进入 series 后必须有「\u2190 返回」回第一层")
        assertTrue(code.contains("openKey"), "二级层必须由可空 openKey 驱动")
    }

    /** 2026-12-10 抽屉改版把实测限高机制删了一半，剩下的全是死代码（2026-12-15 清理）。 */
    @Test
    fun `the drawer refactor left no dead bottom-bar measurement code`() {
        fun code(path: String) = java.io.File(path).readText()
            .lines()
            .filterNot { it.trimStart().startsWith("//") || it.trimStart().startsWith("*") }
            .joinToString("\n")

        val wf = code("src/main/kotlin/com/cyanix/pixfold/ui/components/WaterfallChipSection.kt")
        val bar = code("src/main/kotlin/com/cyanix/pixfold/ui/components/PageActionBar.kt")
        val org = code("src/main/kotlin/com/cyanix/pixfold/ui/organize/OrganizeSteps.kt")
        val lib = code("src/main/kotlin/com/cyanix/pixfold/ui/library/LibrarySteps.kt")
        listOf(
            "WaterfallDragHandle",
            "WATERFALL_HANDLE_RESERVE",
            "CHIP_MIN_SECTION_HEIGHT",
            "BOTTOM_BAR_MIN_RESERVE",
            "BottomBarHeightState",
            "LocalBottomBarHeight",
            "topInWindowPx",
        ).forEach { name -> assertFalse(wf.contains(name), "WaterfallChipSection 里还残留死代码 $name") }
        assertFalse(bar.contains("LocalBottomBarHeight"), "PageActionBar 不该再写 LocalBottomBarHeight")
        assertFalse(bar.contains("onGloballyPositioned"), "PageActionBar 不该再上报实测高度")
        assertFalse(org.contains("LocalBottomBarHeight"), "OrganizeSteps 的 provider 该删")
        assertFalse(lib.contains("LocalBottomBarHeight"), "LibrarySteps 的 provider 该删")
    }

    // ---- 纯图标动作按钮 ----

    @Test
    fun `the icon action fires on tap and shows a tooltip on long press`() {
        var clicks = 0
        val description = "恢复建议值 标题"
        rule.setContent {
            MetaActionButton(
                icon = ImageVector.vectorResource(R.drawable.ic_undo),
                description = description,
                onClick = { clicks++ },
                tag = TAG_ACTION,
            )
        }
        rule.onNodeWithTag(TAG_ACTION).performClick()
        assertEquals(1, clicks)
        rule.onNodeWithTag(TAG_ACTION).performTouchInput { longClick() }
        rule.onNodeWithText(description).assertIsDisplayed()
    }

    @Test
    fun `a disabled icon action does not fire`() {
        var clicks = 0
        rule.setContent {
            MetaActionButton(
                icon = ImageVector.vectorResource(R.drawable.ic_undo),
                description = "恢复建议值 标题",
                onClick = { clicks++ },
                tag = TAG_ACTION,
                enabled = false,
            )
        }
        rule.onNodeWithTag(TAG_ACTION).performClick()
        assertEquals(0, clicks)
    }

    private companion object {
        const val TAG_ROW = "test-chip-row"
        const val TAG_ALL = "test-chip-all"
        const val TAG_ACTION = "test-meta-action"
    }
}
