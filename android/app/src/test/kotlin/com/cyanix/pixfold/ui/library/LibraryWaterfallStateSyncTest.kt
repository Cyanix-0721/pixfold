package com.cyanix.pixfold.ui.library

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.cyanix.pixfold.domain.mock.MockDataB
import com.cyanix.pixfold.ui.components.TAG_WATERFALL_COLLAPSED_LABEL
import com.cyanix.pixfold.ui.components.TAG_WATERFALL_HANDLE
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertTrue

/**
 * 2026-12-06 用户反馈：**打包步骤的顶栏芯片收起状态没和元数据步骤同步**。
 *
 * 两个步骤是同一工作流前后两步。用户在第 2 步（元数据）把卷芯片行收起，
 * 进第 3 步（打包）应当是收起的；在第 3 步改动，回第 2 步也该跟着变。
 * 此前 [com.cyanix.pixfold.ui.components.VolumeChipRows] /
 * [com.cyanix.pixfold.ui.components.VolumeChipRow] 各自 `rememberSaveable`
 * 私有展开态 ⇒ 互不相干 —— 本条守护共享后的一致性。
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
    fun `collapse in pack step is still collapsed when going back to metadata step`() {
        show()

        // 步骤 2：元数据。2026-12-06 起默认**收起** ⇒ 先断默认态，再点把手展开 ——
        // 不先展开的话，后面「仍收起」会被默认态白送，断言就没有杀伤力了。
        goToStep(2)
        rule.onAllNodesWithTag(TAG_WATERFALL_HANDLE)[0].assertIsDisplayed()
        assertTrue(
            rule.onAllNodesWithTag(TAG_WATERFALL_COLLAPSED_LABEL).fetchSemanticsNodes().isNotEmpty(),
            "元数据步骤默认应是收起态",
        )
        rule.onAllNodesWithTag(TAG_WATERFALL_HANDLE)[0].performClick()
        rule.waitForIdle()
        assertTrue(
            rule.onAllNodesWithTag(TAG_WATERFALL_COLLAPSED_LABEL).fetchSemanticsNodes().isEmpty(),
            "点把手后元数据步骤应展开",
        )

        // 步骤 3：打包，收起卷芯片行
        goToStep(3)
        rule.onAllNodesWithTag(TAG_WATERFALL_HANDLE)[0].performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_WATERFALL_COLLAPSED_LABEL).assertIsDisplayed()

        // 回到步骤 2：必须仍是收起态 —— 这就是「同步」。
        goToStep(2)
        assertTrue(
            rule.onAllNodesWithTag(TAG_WATERFALL_COLLAPSED_LABEL).fetchSemanticsNodes().isNotEmpty(),
            "打包步骤收起后，回元数据步骤也应保持收起（两步骤共用同一份展开状态）",
        )
    }

    @Test
    fun `expand in metadata step is still expanded when going to pack step`() {
        show()

        // 步骤 3：默认收起（2026-12-06）—— 先把默认态钉住，证明后面「无摘要」不是没渲染。
        goToStep(3)
        assertTrue(
            rule.onAllNodesWithTag(TAG_WATERFALL_COLLAPSED_LABEL).fetchSemanticsNodes().isNotEmpty(),
            "打包步骤默认应是收起态",
        )

        // 步骤 2 展开
        goToStep(2)
        rule.onAllNodesWithTag(TAG_WATERFALL_HANDLE)[0].performClick()
        rule.waitForIdle()
        assertTrue(
            rule.onAllNodesWithTag(TAG_WATERFALL_COLLAPSED_LABEL).fetchSemanticsNodes().isEmpty(),
            "元数据步骤展开后应无收起摘要",
        )

        // 步骤 3 也必须展开（无收起摘要）
        goToStep(3)
        assertTrue(
            rule.onAllNodesWithTag(TAG_WATERFALL_COLLAPSED_LABEL).fetchSemanticsNodes().isEmpty(),
            "元数据步骤展开后，打包步骤也应展开（共用同一份状态）",
        )
    }
}
