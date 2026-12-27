package com.cyanix.pixfold.ui.components

import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import com.cyanix.pixfold.ui.PixFoldNativeTestHost
import com.cyanix.pixfold.ui.PixFoldUiTestDefaults
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs
import kotlin.test.assertTrue

/**
 * 芯片内文字必须**居中**（用户 2026-12-06 连续三轮反馈「文字偏左」）。
 *
 * ## 为什么用语义盒而不是像素墨迹
 *
 * 像素墨迹会被字形侧边距干扰：前半轮我们量到「墨迹中心比芯片中心偏左 15px」，
 * 但那 15px 是括号等字形自身的侧边距，不是排版问题 —— 换成语义盒（Text 节点的
 * `boundsInRoot`）后，带 `horizontalArrangement = Arrangement.Center` 的偏差是
 * **0.0~0.5px**，去掉该参数则变成 **-91~-202px**（整块贴左）。
 *
 * ## 本类守什么
 *
 * 用 NATIVE 图形后端（真实 Skia + Minikin 文本测量）渲染两种宽度差异很大的标签，
 * 断言内部 Text 盒的水平中心与芯片盒的水平中心相差 ≤1px。
 * 变异实测（去掉 `horizontalArrangement`）：偏差 -91 / -202px ⇒ 本断言有杀伤力。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = PixFoldUiTestDefaults.QUALIFIER_ZH_PHONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ChipLabelCenteredTest {

    @get:Rule
    val rule = createComposeRule()

    private val items = listOf("短名", "进击的巨人 (3)")

    private fun setRow() {
        rule.setContent {
            PixFoldNativeTestHost(fontScale = 1.0f) {
                SingleSelectChipRow(
                    items = items,
                    activeId = items[1],
                    idOf = { it },
                    onSelect = {},
                    selectorTag = "row",
                    chipTag = { "chip-$it" },
                    allEntryTag = "all",
                    chipDescription = { it },
                    allEntryText = { "$it" },
                    chipLabel = { it },
                    fillRows = true,
                )
            }
        }
        rule.waitForIdle()
    }

    /** 取芯片内带文本的语义节点（未合并树）。 */
    private fun innerTextNode(chip: SemanticsNode): SemanticsNode? {
        if (chip.config.getOrNull(SemanticsProperties.Text)?.isNotEmpty() == true) return chip
        return chip.children.firstNotNullOfOrNull { innerTextNode(it) }
    }

    @Test
    fun `chip label box is horizontally centered inside the chip box`() {
        setRow()

        items.forEach { item ->
            val chip = rule.onAllNodesWithTag("chip-$item", useUnmergedTree = true)
                .fetchSemanticsNodes()
                .maxByOrNull { it.boundsInRoot.width }
            assertTrue(chip != null, "应能找到芯片 chip-$item")

            val chipBounds = chip!!.boundsInRoot
            val chipCx = (chipBounds.left + chipBounds.right) / 2f
            val text = innerTextNode(chip)
            assertTrue(text != null, "芯片 chip-$item 内应有文本节点")

            val textBounds = text!!.boundsInRoot
            val textCx = (textBounds.left + textBounds.right) / 2f
            val off = textCx - chipCx

            assertTrue(
                abs(off) <= 1f,
                "芯片「$item」的文字盒应水平居中：芯片中心=$chipCx 文字中心=$textCx 偏差=${off}px",
            )
        }
    }
}
