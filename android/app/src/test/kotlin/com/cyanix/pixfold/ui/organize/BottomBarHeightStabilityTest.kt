package com.cyanix.pixfold.ui.organize

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import com.cyanix.pixfold.domain.model.ImageCollection
import com.cyanix.pixfold.domain.model.SourceItem
import com.cyanix.pixfold.ui.components.TAG_PAGE_ACTION_BAR
import com.cyanix.pixfold.ui.expandChipWaterfall
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 底栏高度稳定性（2026-12-06 真机缺陷：展开态底栏比收起态矮 7px）。
 *
 * 真机读数：排序/命名页芯片瀑布流展开时底栏 133px、收起时 140px，屏底还空 20px。
 * 底栏是页面 Column 的**非加权末项**，芯片区无限长高时它只能拿到「剩余约束」，
 * 于是被压矮 —— 上限算式只要多数 1dp，底栏就少 1dp。
 *
 * 这里用足够多的集合把芯片区顶到上限，再断两态底栏高度一致、且底栏完整落在视口内。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w361dp-h794dp-560dpi")
class BottomBarHeightStabilityTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    /** 12 个单本集合：芯片区必然顶到上限（小于上限时底栏不会被压，探针会失去意义）。 */
    private val collections = (1..12).map { i ->
        ImageCollection(
            id = "c$i",
            name = "集合c$i",
            rootDirName = "集合c$i",
            images = (1..3).map { p -> page("c$i", p) },
        )
    }

    private fun setSteps() {
        rule.setContent {
            OrganizeSteps(
                collections = collections,
                contentInsets = WindowInsets(0, 0, 0, 0),
            )
        }
        rule.waitForIdle()
    }

   private fun barBounds(): DpRect {
       val bounds = rule.onNodeWithTag(TAG_PAGE_ACTION_BAR).getUnclippedBoundsInRoot()
        println("BAR_BOUNDS top=${bounds.top} bottom=${bounds.bottom} height=${bounds.heightDp()}")
       return bounds
    }

    private fun DpRect.heightDp() = bottom - top

    @Test
    fun `sort page keeps the bottom bar height when the waterfall expands`() {
        setSteps()
        val collapsed = barBounds()

        rule.expandChipWaterfall()
        val expanded = barBounds()

        assertEquals(
            collapsed.heightDp(),
            expanded.heightDp(),
            "展开态底栏被压矮：收起=${collapsed.heightDp()} 展开=${expanded.heightDp()}",
        )
    }

    @Test
    fun `naming page keeps the bottom bar height when the waterfall expands`() {
        setSteps()
        rule.onNodeWithTag(TAG_STEP_NAMING).performClick()
        rule.waitForIdle()
        val collapsed = barBounds()

        rule.expandChipWaterfall()
        val expanded = barBounds()

        assertEquals(
            collapsed.heightDp(),
            expanded.heightDp(),
            "命名页展开态底栏被压矮：收起=${collapsed.heightDp()} 展开=${expanded.heightDp()}",
        )
    }

    @Test
    fun `expanded waterfall never pushes the bottom bar out of the viewport`() {
        setSteps()
        rule.expandChipWaterfall()
        val expanded = barBounds()

        assertTrue(expanded.heightDp() > 0.dp, "展开态底栏高度必须为正，实测=${expanded.heightDp()}")
        assertTrue(
            expanded.bottom <= 794.dp + 0.5.dp,
            "展开态底栏底边必须落在视口内，实测 bottom=${expanded.bottom}",
        )
    }

    private fun page(collectionId: String, index: Int) = SourceItem(
        id = "$collectionId#$index",
        collectionId = collectionId,
        dir = "",
        baseName = index.toString().padStart(4, '0'),
        ext = "jpg",
        sizeBytes = 1024,
        modifiedEpochMillis = 0,
        createdEpochMillis = null,
        seed = index,
    )
}
