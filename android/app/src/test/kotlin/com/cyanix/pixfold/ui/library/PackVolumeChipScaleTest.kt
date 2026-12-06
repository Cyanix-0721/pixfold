package com.cyanix.pixfold.ui.library

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import com.cyanix.pixfold.domain.mock.MockDataB
import com.cyanix.pixfold.domain.model.ComicVolume
import com.cyanix.pixfold.domain.library.LibraryState
import com.cyanix.pixfold.domain.library.libraryStateOf
import com.cyanix.pixfold.ui.expandChipWaterfall
import com.cyanix.pixfold.ui.organize.TAG_COLLECTION_WATERFALL_HANDLE
import com.cyanix.pixfold.ui.organize.TAG_COLLECTION_COLLAPSED_LABEL
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals

/**
 * 步骤 3 的卷切换芯片必须**限个数**（规模回归护栏）。
 *
 * 与 [MetadataVolumeChipStickyTest] 同源：步骤 2 修好后，步骤 3 的
 * `PackPreviewPage` 卷芯片行仍是「在 `LazyColumn` 之外、无个数上限」的旧形态。
 * 2026-10-18 真机实测（步骤 2 修前）：40 卷时 13 行芯片占 834.9dp（视口 835.3dp），
 * 下方列表永久不可达 —— 步骤 3 的结构完全相同，故风险相同。
 *
 * 为什么单开一个类：`PackPreviewPageTest` 用 `w400dp-h2000dp` 的高视口，
 * 整页一屏装下、`LazyColumn` 不滚动，「滚到底仍可见」在那种配置下天然成立、
 * **证明不了真机行为**（项目既有教训）。故这里用真机等价尺寸 `w361dp-h794dp-560dpi`。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w361dp-h794dp-560dpi")
class PackVolumeChipScaleTest {

    @get:Rule
    val rule = createComposeRule()

    private val library = MockDataB.library

    /** 最近一次上报给上层的状态（用于断言「点了真的切了卷」）。 */
    private var latest: LibraryState? = null

    private fun show(volumes: List<ComicVolume> = library.volumes) {
        rule.setContent {
            var state by remember { mutableStateOf(libraryStateOf(library.rootPath, volumes)) }
            PackPreviewPage(
                libraryState = state,
                onLibraryChange = {
                    state = it
                    latest = it
                },
                contentInsets = WindowInsets(0, 0, 0, 0),
            )
        }
    }

    /** 把预览列表滚到页码区最后一行（该页唯一会随卷数变长的内容）。 */
    private fun scrollToBottom() {
        // 规模数据的第 1 卷由 `library.volumes[0]`（aot-1，16 页）派生，
        // 故页码区最后一行是第 16 行（index 15）。
        rule.onNodeWithTag(TAG_PACK_LIST)
            .performScrollToNode(hasTestTag(packPageRowTag(15)))
        rule.waitForIdle()
    }

    /** 造 `count` 卷的规模数据（真机 mock 只有 5 卷，几十卷形态从未在真机出现过）。 */
    private fun manyVolumes(count: Int): List<ComicVolume> = (1..count).map { i ->
        val base = library.volumes[(i - 1) % library.volumes.size]
        base.copy(
            id = "scale-$i",
            title = "规模测试 $i",
            dirPath = "${library.rootPath}\\scale-$i",
        )
    }

    @Test
    fun `overflowing volumes keep the preview list reachable without a collapse entry`() {
        show(manyVolumes(40))

        // 回归：卷芯片必须复用集合页的拖动瀑布流容器（用户 2026-12-06 反馈打包页没有拖动条，
        // 导致顶栏集合一直展开）。没这个节点就无法主动收起让出预览空间。
        //
        // 2026-12-06 用户裁决：默认**收起** —— 起始态已是收起，断言顺序跟着翻转：
        // 先断默认收起态，再点把手展开，再点一次收起，最后重新展开做后续结构断言。
        rule.onNodeWithTag(TAG_COLLECTION_WATERFALL_HANDLE).assertIsDisplayed()
        rule.onNodeWithTag(TAG_COLLECTION_COLLAPSED_LABEL).assertIsDisplayed()
        rule.onNodeWithTag(packVolumeChipTag("scale-1")).assertDoesNotExist()
        rule.expandChipWaterfall()
        rule.onNodeWithTag(packVolumeChipTag("scale-1")).assertExists()
        // 收起必须真的让出空间（把手可点两向切换，不是摆设）。
        rule.onNodeWithTag(TAG_COLLECTION_WATERFALL_HANDLE).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_COLLECTION_COLLAPSED_LABEL).assertIsDisplayed()
        rule.onNodeWithTag(packVolumeChipTag("scale-1")).assertDoesNotExist()
        // 后续「不收口 / 每卷可达」的断言必须在展开态做。
        rule.expandChipWaterfall()
        rule.onNodeWithTag(packVolumeChipTag("scale-1")).assertExists()

        // 2026-12-05 用户裁决「三处一律不再收口」：不再有「全部 N 卷」收口芯片，
        // 所有卷芯片常驻在**限高 + 内部竖滚**的芯片区里（`CHIP_EXPANDED_MAX_HEIGHT`）。
        // 芯片区高度受控 ⇒ 下方预览列表永远可达。
        rule.onNodeWithTag(TAG_PACK_VOLUME_ALL).assertDoesNotExist()

        // 40 卷全都在组合里（不收口），但滚出芯片区视口的不算「可见」。
        rule.onNodeWithTag(packVolumeChipTag("scale-6")).assertExists()
        rule.onNodeWithTag(packVolumeChipTag("scale-40")).assertExists()

        // 预览内容必须真的可达（滚到页码区最后一行，它在视口内）。
        scrollToBottom()
        rule.onNodeWithTag(packPageRowTag(15)).assertIsDisplayed()
    }

    @Test
    fun `every volume is reachable by scrolling the chip area and switching works`() {
        show(manyVolumes(40))
        // 默认收起 ⇒ 先展开，否则芯片不在语义树里（performScrollTo 会找不到节点）。
        rule.expandChipWaterfall()

        // 不收口 ⇒ 第 40 卷直接可达（芯片区内部竖滚），点它必须真的切卷。
        val target = rule.onNodeWithTag(packVolumeChipTag("scale-40"))
        target.performScrollTo().assertIsDisplayed().performClick()
        rule.waitForIdle()

        assertEquals("scale-40", latest?.activeVolumeId, "点卷必须真的切卷")

        // 切完之后当前卷必须仍然**可见**（否则用户看不出「我在预览哪一卷」）。
        rule.onNodeWithTag(packVolumeChipTag("scale-40")).performScrollTo().assertIsDisplayed()
        rule.onNodeWithTag(packVolumeChipTag("scale-40")).assertIsSelected()
    }

    @Test
    fun `five volumes show no all-volumes entry`() {
        show()
        // 默认收起 ⇒ 先展开，5 个芯片才在树上。
        rule.expandChipWaterfall()

        // 5 卷是今天的真机形态 ⇒ 不降级：不出现多余入口，5 个芯片全部可见。
        rule.onNodeWithTag(TAG_PACK_VOLUME_ALL).assertDoesNotExist()
        rule.onNodeWithTag(packVolumeChipTag("aot-1")).assertIsDisplayed()
        rule.onNodeWithTag(packVolumeChipTag("op-102")).assertIsDisplayed()
    }

}
