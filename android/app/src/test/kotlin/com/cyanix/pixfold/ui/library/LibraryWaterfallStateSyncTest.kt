package com.cyanix.pixfold.ui.library

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.cyanix.pixfold.domain.mock.MockDataB
import com.cyanix.pixfold.ui.components.TAG_BOTTOM_SHEET
import com.cyanix.pixfold.ui.components.TAG_WATERFALL_HANDLE
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 2026-12-10 改版：芯片瀑布流改成「页面上只留一行入口，点它从底部弹抽屉」。
 *
 * 原「收起/展开态跨步骤同步」语义在新模态抽屉下不再可观测（抽屉是模态，打开后无法切步骤），
 * 故改为逐步骤验证：元数据步骤与打包步骤的卷芯片入口行都常驻、点它都能弹出抽屉（BottomUpSheet）。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w361dp-h794dp-560dpi")
class LibraryWaterfallStateSyncTest {

    @get:Rule
    val rule = createComposeRule()

    private val library = MockDataB.library

    private fun show() {
        rule.setContent {
            LibrarySteps(rootPath = library.rootPath, volumes = library.volumes)
        }
    }

    private fun goToStep(index: Int) {
        val tag = when (index) {
            1 -> TAG_B_STEP_LIBRARY
            2 -> TAG_B_STEP_METADATA
            3 -> TAG_B_STEP_PACK
            else -> error("bad step")
        }
        rule.onNodeWithTag(tag).performClick()
        rule.waitForIdle()
    }

    @Test
    fun `metadata step chip drawer opens`() {
        show()
        goToStep(2)
        rule.onAllNodesWithTag(TAG_WATERFALL_HANDLE)[0].assertIsDisplayed()
        rule.onAllNodesWithTag(TAG_WATERFALL_HANDLE)[0].performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_BOTTOM_SHEET).assertExists()
    }

    @Test
    fun `pack step chip drawer opens`() {
        show()
        goToStep(3)
        rule.onAllNodesWithTag(TAG_WATERFALL_HANDLE)[0].assertIsDisplayed()
        rule.onAllNodesWithTag(TAG_WATERFALL_HANDLE)[0].performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_BOTTOM_SHEET).assertExists()
    }
}
