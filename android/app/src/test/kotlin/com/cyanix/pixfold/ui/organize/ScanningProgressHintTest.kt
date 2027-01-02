package com.cyanix.pixfold.ui.organize

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import com.cyanix.pixfold.domain.mock.MockData
import com.cyanix.pixfold.domain.model.ImageCollection
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertTrue

/**
 * 渐进式加载的「正在扫描：还剩 N 个目录」提示（2026-12-05 用户裁决 A）。
 *
 * 背景：大工作区（真机 2551 张/36 目录）扫描要先 ~4 秒，改渐进式后集合会陆续加进来。
 * 用户的要求是「后加进来的不要突兀」——除淡入外，明确显示「还剩 N 个目录」，
 * 让用户知道列表还会变多，而不是觉得集合自己跳出来。
 *
 * 判据（本文件守护的）：
 * - `scanningRemainingDirs > 0` ⇒ 提示可见；
 * - `null` / `0` ⇒ 提示不存在（扫完/未启用渐进式时不该留一条常驻提示占高度）。
 *
 * 注：芯片淡入是纯视觉动效，Robolectric 不做真实动画计时，**不设断言**——
 * 老实承认它只是观感，不是可证伪的行为。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w400dp-h1000dp")
class ScanningProgressHintTest {

    @get:Rule
    val rule = createComposeRule()

    private val collections: List<ImageCollection> = MockData.workspaceA.collections

    private fun setPage(remaining: Int?) {
        rule.setContent {
            SortAndPreviewPage(
                collections = collections,
                contentInsets = WindowInsets(0, 0, 0, 0),
                scanningRemainingDirs = remaining,
            )
        }
    }

    private fun hintShown(): Boolean =
        rule.onAllNodesWithTag(TAG_SCANNING_REMAINING).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun `扫描中显示还剩几个目录的提示`() {
        setPage(remaining = 3)
        rule.waitForIdle()
        assertTrue(hintShown(), "scanningRemainingDirs=3 时必须显示『正在扫描』提示")
        rule.onNodeWithTag(TAG_SCANNING_REMAINING).assertExists()
    }

    @Test
    fun `扫完后提示消失`() {
        setPage(remaining = null)
        rule.waitForIdle()
        assertTrue(!hintShown(), "scanningRemainingDirs=null 时不该有扫描提示")
    }

    @Test
    fun `剩余为 0 也不显示提示`() {
        setPage(remaining = 0)
        rule.waitForIdle()
        assertTrue(!hintShown(), "剩余 0 个目录 = 已扫完，不该显示提示")
    }
}
