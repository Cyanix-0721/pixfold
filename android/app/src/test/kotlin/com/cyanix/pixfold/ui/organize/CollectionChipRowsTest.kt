package com.cyanix.pixfold.ui.organize

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.cyanix.pixfold.domain.model.ImageCollection
import com.cyanix.pixfold.domain.model.SourceItem
import com.cyanix.pixfold.domain.source.SERIES_PREFIX
import com.cyanix.pixfold.ui.expandChipWaterfall
import com.cyanix.pixfold.ui.theme.PixFoldTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertTrue

/**
 * 两级集合芯片的 UI 契约（2026-12-10 改版：底部抽屉 + 抽屉内两级转场）。
 *
 * - 页面上只有一行可点入口（[TAG_COLLECTION_WATERFALL_HANDLE]），点它用 BottomUpSheet
 *   从底部弹抽屉，芯片瀑布流在抽屉里。
 * - 抽屉第一层：所有 series + 单本；点 series → 抽屉内转场只显示该 series 的各单本，
 *   顶部「← 返回」回第一层。**点开 series 不默认选中任何单本**（用户明确要求）。
 * - 单本 1 级芯片沿用 [collectionTag]（既有测试按它点）。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w361dp-h794dp-560dpi")
class CollectionChipRowsTest {

    @get:Rule
    val rule = createComposeRule()

    private fun setContent(collections: List<ImageCollection>, initial: String) {
        rule.setContent {
            var activeId by remember { mutableStateOf(initial) }
            PixFoldTheme(darkTheme = false, dynamicColor = false) {
                CollectionChipRows(
                    collections = collections,
                    activeId = activeId,
                    onSelect = { activeId = it },
                )
            }
        }
    }

    @Test
    fun `单本集合的芯片沿用 collectionTag`() {
        setContent(listOf(collection("trip"), collection("scan")), initial = "trip")
        rule.expandChipWaterfall()

        rule.onNodeWithTag(collectionTag("trip")).assertIsDisplayed()
        rule.onNodeWithTag(collectionTag("scan")).assertIsDisplayed()
    }

    @Test
    fun `点入口打开抽屉列出全部集合芯片`() {
        setContent(listOf(collection("trip"), collection("scan")), initial = "trip")

        // 默认：入口行在，芯片不在（未开抽屉）
        rule.onNodeWithTag(TAG_COLLECTION_WATERFALL_HANDLE).assertIsDisplayed()
        assertTrue(
            rule.onAllNodesWithTag(collectionTag("trip")).fetchSemanticsNodes().isEmpty(),
            "抽屉未打开时芯片不应出现在语义树里",
        )
        rule.expandChipWaterfall()
        rule.onNodeWithTag(collectionTag("trip")).assertIsDisplayed()
        rule.onNodeWithTag(collectionTag("scan")).assertIsDisplayed()
    }

    @Test
    fun `未点开系列时只有 1 级芯片行`() {
        setContent(
            listOf(collection("trip"), seriesBook("S", "S/第01卷"), seriesBook("S", "S/第02卷")),
            initial = "trip",
        )
        rule.expandChipWaterfall()

        assertTrue(
            rule.onAllNodesWithTag(TAG_COLLECTION_BOOK_ROW).fetchSemanticsNodes().isEmpty(),
            "没点开系列时不该出现 2 级单本层",
        )
    }

    @Test
    fun `点开系列在抽屉内转场到该系列的单本且不默认选中`() {
        setContent(
            listOf(collection("trip"), seriesBook("S", "S/第01卷"), seriesBook("S", "S/第02卷")),
            initial = "trip",
        )
        rule.expandChipWaterfall()

        rule.onNodeWithTag(groupTag("${SERIES_PREFIX}S")).performClick()
        rule.waitForIdle()

        // 转场到该系列的两本
        rule.onNodeWithTag(TAG_COLLECTION_BOOK_ROW).assertIsDisplayed()
        rule.onNodeWithTag(collectionTag("S/第01卷")).assertIsDisplayed()
        rule.onNodeWithTag(collectionTag("S/第02卷")).assertIsDisplayed()
        // 用户明确要求：点开 series 不默认选中任何单本
        rule.onNodeWithTag(collectionTag("S/第01卷")).assertIsNotSelected()
        rule.onNodeWithTag(collectionTag("S/第02卷")).assertIsNotSelected()
    }

    @Test
    fun `点返回回到第一层`() {
        setContent(
            listOf(seriesBook("S", "S/第01卷"), seriesBook("S", "S/第02卷")),
            initial = "S/第01卷",
        )
        rule.expandChipWaterfall()

        rule.onNodeWithTag(groupTag("${SERIES_PREFIX}S")).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_COLLECTION_BOOK_ROW).assertIsDisplayed()

        rule.onNodeWithText("← 返回").performClick()
        rule.waitForIdle()

        assertTrue(
            rule.onAllNodesWithTag(TAG_COLLECTION_BOOK_ROW).fetchSemanticsNodes().isEmpty(),
            "点「← 返回」应回到第一层（单本层消失）",
        )
        rule.onNodeWithTag(groupTag("${SERIES_PREFIX}S")).assertIsDisplayed()
    }

    @Test
    fun `系列芯片的标签含系列名与图片总数`() {
        setContent(
            listOf(
                seriesBook("S", "S/第01卷", pages = 3),
                seriesBook("S", "S/第02卷", pages = 4),
            ),
            initial = "S/第01卷",
        )
        rule.expandChipWaterfall()

        rule.onNodeWithTag(groupTag("${SERIES_PREFIX}S"))
            .assertTextContainsFragments("S", "7")
    }

    @Test
    fun `只有一个单本集合时不渲染芯片行`() {
        setContent(listOf(collection("solo")), initial = "solo")

        assertTrue(
            rule.onAllNodesWithTag(TAG_COLLECTION_ROW).fetchSemanticsNodes().isEmpty(),
            "只有一个单本集合时不该渲染芯片行",
        )
        assertTrue(
            rule.onAllNodesWithTag(TAG_COLLECTION_WATERFALL_HANDLE).fetchSemanticsNodes().isEmpty(),
            "只有一个集合时瀑布流本就不存在，不该显示入口行",
        )
    }

    @Test
    fun `集合侧不再出现全部N项收口芯片`() {
        setContent((1..12).map { collection("c$it") }, initial = "c1")
        rule.expandChipWaterfall()

        assertTrue(
            rule.onAllNodesWithTag(TAG_COLLECTION_GROUP_ALL).fetchSemanticsNodes().isEmpty(),
            "集合瀑布流不应再出现「全部 N 项」收口芯片",
        )
        assertTrue(
            rule.onAllNodesWithTag(TAG_COLLECTION_BOOK_ALL).fetchSemanticsNodes().isEmpty(),
            "2 级单本层本就不收口，也不该出现「全部 N 项」",
        )
        (1..12).forEach { i ->
            rule.onNodeWithTag(collectionTag("c$i")).assertExists()
        }
    }

    // ---- 夹具 ----

    private fun collection(id: String, pages: Int = 1) = ImageCollection(
        id = id,
        name = id,
        rootDirName = id,
        images = (1..pages).map { page(id, it) },
    )

    private fun seriesBook(series: String, id: String, pages: Int = 1) = ImageCollection(
        id = id,
        name = id.substringAfterLast('/'),
        rootDirName = id.substringAfterLast('/'),
        images = (1..pages).map { page(id, it) },
        seriesKey = series,
        seriesName = series,
    )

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

private fun SemanticsNodeInteraction.assertTextContainsFragments(vararg fragments: String) {
    val node = fetchSemanticsNode()
    val text = node.config
        .getOrNull(SemanticsProperties.Text)
        ?.joinToString(" ") { it.text }
        .orEmpty()
    fragments.forEach { fragment ->
        assertTrue(text.contains(fragment), "芯片标签里应含「$fragment」,实际=\"$text\"")
    }
}
