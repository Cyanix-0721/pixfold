package com.cyanix.pixfold.ui.components

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cyanix.pixfold.R
import com.cyanix.pixfold.TestText
import com.cyanix.pixfold.domain.mock.MockData
import com.cyanix.pixfold.domain.model.SortField
import com.cyanix.pixfold.domain.model.SortKey
import com.cyanix.pixfold.domain.model.SortRule
import com.cyanix.pixfold.domain.model.SourceItem
import com.cyanix.pixfold.domain.organize.organizeStateOf
import com.cyanix.pixfold.domain.organize.updatePageOrder
import com.cyanix.pixfold.domain.settings.AccentChoice
import com.cyanix.pixfold.domain.settings.PixFoldSettings
import com.cyanix.pixfold.domain.settings.ThemeMode
import com.cyanix.pixfold.domain.sort.moveItemTo
import com.cyanix.pixfold.ui.PixFoldNativeTestHost
import com.cyanix.pixfold.ui.PixFoldUiTestDefaults
import com.cyanix.pixfold.ui.assertAccessibleTargets
import com.cyanix.pixfold.ui.assertAllNodesFitViewport
import com.cyanix.pixfold.ui.organize.CollectionChipRows
import com.cyanix.pixfold.ui.organize.SortAndPreviewPage
import com.cyanix.pixfold.ui.organize.SortRuleEditor
import com.cyanix.pixfold.ui.organize.TAG_COLLECTION_COLLAPSED_LABEL
import com.cyanix.pixfold.ui.organize.TAG_COLLECTION_WATERFALL_HANDLE
import com.cyanix.pixfold.ui.organize.TAG_COLLECTION_WATERFALL_PILL
import com.cyanix.pixfold.ui.organize.TAG_RESET_MANUAL
import com.cyanix.pixfold.ui.organize.fieldTag
import com.cyanix.pixfold.ui.organize.ruleRemoveTag
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Round 2 D4a M3E 网格、列表行、图钉、排序规则编辑器、手动重置与集合拉手打磨守卫（`@GraphicsMode(NATIVE)`）。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = PixFoldUiTestDefaults.QUALIFIER_ZH_PHONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MediaGridAndSortPolishTest {

    @get:Rule
    val rule = createComposeRule()

    private val darkSettings = PixFoldSettings(
        themeMode = ThemeMode.Dark,
        accent = AccentChoice.Default,
        pureBlack = false,
    )

    private val pureBlackSettings = PixFoldSettings(
        themeMode = ThemeMode.Dark,
        accent = AccentChoice.Default,
        pureBlack = true,
    )

    private fun px(dpValue: Float): Int = (dpValue * rule.density.density).toInt()

    private fun channelDistance(a: Int, b: Int): Int =
        abs(AndroidColor.red(a) - AndroidColor.red(b)) +
            abs(AndroidColor.green(a) - AndroidColor.green(b)) +
            abs(AndroidColor.blue(a) - AndroidColor.blue(b))

    private fun hex(color: Int): String =
        String.format("#%02X%02X%02X", AndroidColor.red(color), AndroidColor.green(color), AndroidColor.blue(color))

    private fun sampleItem(id: String, baseName: String) = SourceItem(
        id = id,
        collectionId = "trip",
        dir = "day1",
        baseName = baseName,
        ext = "jpg",
        sizeBytes = 2048L,
        modifiedEpochMillis = 0L,
        createdEpochMillis = null,
        seed = 1,
    )

    private fun textLayoutOf(text: String): TextLayoutResult {
        val layouts = mutableListOf<TextLayoutResult>()
        rule.onNodeWithText(text, useUnmergedTree = true)
            .fetchSemanticsNode()
            .config[SemanticsActions.GetTextLayoutResult]
            .action
            ?.invoke(layouts)
        return layouts.firstOrNull() ?: error("未能读取文本「$text」的 TextLayoutResult")
    }

    private fun readAppSource(relativePath: String): String {
        val file = File(relativePath).takeIf { it.exists() } ?: File("android/app/$relativePath")
        assertTrue(file.exists(), "源码文件不存在: ${file.path}")
        return file.readText()
    }

    private fun nonCommentCode(source: String): String =
        source.lines()
            .filterNot { it.trimStart().startsWith("//") || it.trimStart().startsWith("*") }
            .map { it.substringBefore("//") }
            .joinToString("\n")

    // ================= 1. MiddleEllipsis + 固定态区分 + 等宽页码 =================

    @Test
    fun `draggableThumbCard uses MiddleEllipsis for long filenames and tabular numerals for pageIndex`() {
        val item = sampleItem("i1", "IMG_20260701_001")
        rule.setContent {
            PixFoldNativeTestHost(settings = darkSettings) {
                Box(modifier = Modifier.fillMaxSize()) {
                    Box(modifier = Modifier.padding(8.dp).width(78.dp)) {
                        DraggableThumbCard(
                            item = item,
                            isPinned = false,
                            isDragging = false,
                            onClick = {},
                            onPin = {},
                            pageIndex = 12,
                        )
                    }
                }
            }
        }
        rule.waitForIdle()

        val cardBounds = rule.onNodeWithTag(TAG_GRID_CARD).getUnclippedBoundsInRoot()
        assertTrue(
            (cardBounds.right - cardBounds.left).value <= 80f,
            "窄卡宽度应模拟 4 列网格（<= 80dp），实测 ${(cardBounds.right - cardBounds.left).value}dp",
        )

        val nameLayout = textLayoutOf(item.fileName)
        assertEquals(
            TextOverflow.MiddleEllipsis,
            nameLayout.layoutInput.overflow,
            "4 列窄卡片文件名必须使用 TextOverflow.MiddleEllipsis 以保留尾部序号",
        )
        assertTrue(
            nameLayout.isLineEllipsized(0),
            "80dp 窄卡上长文件名应触发省略以便验证中间省略生效",
        )

        val indexLayout = textLayoutOf("12")
        assertEquals(
            "tnum",
            indexLayout.layoutInput.style.fontFeatureSettings,
            "网格卡片页码角标应使用等宽数字 fontFeatureSettings=\"tnum\"",
        )
    }

    @Test
    fun `draggableThumbCard pinned state renders primary border and primaryContainer pageIndex badge`() {
        val unpinnedItem = sampleItem("u1", "IMG_20260701_007")
        val pinnedItem = sampleItem("p1", "IMG_20260701_008")
        var primaryArgb = 0
        var primaryContainerArgb = 0

        rule.setContent {
            PixFoldNativeTestHost(settings = darkSettings) {
                primaryArgb = MaterialTheme.colorScheme.primary.toArgb()
                primaryContainerArgb = MaterialTheme.colorScheme.primaryContainer.toArgb()
                Row(
                    modifier = Modifier.padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(modifier = Modifier.width(100.dp).testTag("card-unpinned")) {
                        DraggableThumbCard(
                            item = unpinnedItem,
                            isPinned = false,
                            isDragging = false,
                            onClick = {},
                            onPin = {},
                            pageIndex = 7,
                        )
                    }
                    Box(modifier = Modifier.width(100.dp).testTag("card-pinned")) {
                        DraggableThumbCard(
                            item = pinnedItem,
                            isPinned = true,
                            isDragging = false,
                            onClick = {},
                            onPin = {},
                            pageIndex = 8,
                        )
                    }
                }
            }
        }
        rule.waitForIdle()

        val bmp = rule.onRoot().captureToImage().asAndroidBitmap()
        val unpinnedBounds = rule.onNodeWithTag("card-unpinned").getBoundsInRoot()
        val pinnedBounds = rule.onNodeWithTag("card-pinned").getBoundsInRoot()

        val unpinnedBorderPx = bmp.getPixel(
            px((unpinnedBounds.left + unpinnedBounds.right).value / 2f),
            px(unpinnedBounds.top.value) + 2,
        )
        val pinnedBorderPx = bmp.getPixel(
            px((pinnedBounds.left + pinnedBounds.right).value / 2f),
            px(pinnedBounds.top.value) + 2,
        )
        assertTrue(
            channelDistance(pinnedBorderPx, primaryArgb) <= 36,
            "已固定网格卡片上边应呈现 primary 描边: pixel=${hex(pinnedBorderPx)} expected=${hex(primaryArgb)}",
        )
        assertTrue(
            channelDistance(pinnedBorderPx, unpinnedBorderPx) >= 40,
            "已固定与未固定卡片顶边应明显可分: pinned=${hex(pinnedBorderPx)} unpinned=${hex(unpinnedBorderPx)}",
        )

        val unpinnedIndexBounds = rule.onNodeWithText("7", useUnmergedTree = true).getBoundsInRoot()
        val pinnedIndexBounds = rule.onNodeWithText("8", useUnmergedTree = true).getBoundsInRoot()
        val unpinnedPillPx = bmp.getPixel(
            px(unpinnedIndexBounds.left.value - 3f),
            px((unpinnedIndexBounds.top + unpinnedIndexBounds.bottom).value / 2f),
        )
        val pinnedPillPx = bmp.getPixel(
            px(pinnedIndexBounds.left.value - 3f),
            px((pinnedIndexBounds.top + pinnedIndexBounds.bottom).value / 2f),
        )
        assertTrue(
            channelDistance(pinnedPillPx, primaryContainerArgb) <= 36,
            "已固定网格卡片页码胶囊应抬升至 primaryContainer: pixel=${hex(pinnedPillPx)} expected=${hex(primaryContainerArgb)}",
        )
        assertTrue(
            channelDistance(pinnedPillPx, unpinnedPillPx) >= 30,
            "已固定与未固定卡片页码胶囊底色应明显区分: pinned=${hex(pinnedPillPx)} unpinned=${hex(unpinnedPillPx)}",
        )
    }

    @Test
    fun `thumbRow uses MiddleEllipsis, tabular pageIndex, and pinned border plus primaryContainer badge`() {
        val unpinnedItem = sampleItem("r1", "IMG_20260701_super_long_series_title_chapter_007")
        val pinnedItem = sampleItem("r2", "IMG_20260701_super_long_series_title_chapter_008")
        var primaryContainerArgb = 0

        rule.setContent {
            PixFoldNativeTestHost(settings = darkSettings) {
                primaryContainerArgb = MaterialTheme.colorScheme.primaryContainer.toArgb()
                Box(modifier = Modifier.fillMaxSize()) {
                    Column(modifier = Modifier.width(240.dp).padding(vertical = 8.dp)) {
                        ThumbRow(
                            item = unpinnedItem,
                            onClick = {},
                            isPinned = false,
                            onPin = {},
                            pageIndex = 7,
                        )
                        ThumbRow(
                            item = pinnedItem,
                            onClick = {},
                            isPinned = true,
                            onPin = {},
                            pageIndex = 8,
                        )
                    }
                }
            }
        }
        rule.waitForIdle()

        val nameLayout = textLayoutOf(pinnedItem.fileName)
        assertEquals(
            TextOverflow.MiddleEllipsis,
            nameLayout.layoutInput.overflow,
            "列表行文件名必须使用 TextOverflow.MiddleEllipsis",
        )
        assertTrue(
            nameLayout.isLineEllipsized(0),
            "240dp 窄列表行长文件名应触发省略",
        )

        val indexLayout = textLayoutOf("8")
        assertEquals(
            "tnum",
            indexLayout.layoutInput.style.fontFeatureSettings,
            "列表行页码胶囊应使用等宽数字 fontFeatureSettings=\"tnum\"",
        )

        val bmp = rule.onRoot().captureToImage().asAndroidBitmap()
        val rows = rule.onAllNodesWithTag(TAG_LIST_ROW).fetchSemanticsNodes()
        assertEquals(2, rows.size)
        val unpinnedRow = rows[0].boundsInRoot
        val pinnedRow = rows[1].boundsInRoot

        val unpinnedBorderPx = bmp.getPixel(
            ((unpinnedRow.left + unpinnedRow.right) / 2f).toInt(),
            unpinnedRow.top.toInt() + 1,
        )
        val pinnedBorderPx = bmp.getPixel(
            ((pinnedRow.left + pinnedRow.right) / 2f).toInt(),
            pinnedRow.top.toInt() + 1,
        )
        assertTrue(
            channelDistance(pinnedBorderPx, unpinnedBorderPx) >= 30,
            "已固定列表行顶边应有 primary 描边以区分未固定行: pinned=${hex(pinnedBorderPx)} unpinned=${hex(unpinnedBorderPx)}",
        )

        val unpinnedIndexBounds = rule.onNodeWithText("7", useUnmergedTree = true).getBoundsInRoot()
        val pinnedIndexBounds = rule.onNodeWithText("8", useUnmergedTree = true).getBoundsInRoot()
        val unpinnedPillPx = bmp.getPixel(
            px(unpinnedIndexBounds.left.value - 3f),
            px((unpinnedIndexBounds.top + unpinnedIndexBounds.bottom).value / 2f),
        )
        val pinnedPillPx = bmp.getPixel(
            px(pinnedIndexBounds.left.value - 3f),
            px((pinnedIndexBounds.top + pinnedIndexBounds.bottom).value / 2f),
        )
        assertTrue(
            channelDistance(pinnedPillPx, primaryContainerArgb) <= 36,
            "已固定列表行页码胶囊应使用 primaryContainer: pixel=${hex(pinnedPillPx)} expected=${hex(primaryContainerArgb)}",
        )
        assertTrue(
            channelDistance(pinnedPillPx, unpinnedPillPx) >= 20,
            "已固定列表行页码胶囊应与未固定行区分: pinned=${hex(pinnedPillPx)} unpinned=${hex(unpinnedPillPx)}",
        )
    }

    @Test
    fun `dragGhost aligns card and row shapes, uses MiddleEllipsis, and draws visible primary lift border in PureBlack`() {
        val item = sampleItem("g1", "IMG_20260701_001")
        var style by mutableStateOf(DragGhostStyle.Card)
        var primaryArgb = 0

        rule.setContent {
            PixFoldNativeTestHost(settings = pureBlackSettings) {
                primaryArgb = MaterialTheme.colorScheme.primary.toArgb()
                Box(modifier = Modifier.fillMaxSize()) {
                    val density = rule.density.density
                    DragGhost(
                        item = item,
                        pointerInRoot = { Offset(180f * density, 220f * density) },
                        containerInRoot = { Offset.Zero },
                        sizeInRoot = if (style == DragGhostStyle.Card) {
                            Size(110f * density, 140f * density)
                        } else {
                            Size(280f * density, 68f * density)
                        },
                        style = style,
                    )
                }
            }
        }
        rule.waitForIdle()

        listOf(DragGhostStyle.Card, DragGhostStyle.Row).forEach { targetStyle ->
            style = targetStyle
            rule.waitForIdle()
            val ghost = rule.onNodeWithTag(TAG_DRAG_GHOST)
            ghost.assertIsDisplayed()
            val bounds = ghost.fetchSemanticsNode().boundsInRoot
            val bmp = rule.onRoot().captureToImage().asAndroidBitmap()
            val bgPixel = bmp.getPixel(4, 4)
            val borderSample = (0..6).map { dy ->
                bmp.getPixel(((bounds.left + bounds.right) / 2f).toInt(), bounds.top.toInt() + dy)
            }.minByOrNull { channelDistance(it, primaryArgb) }!!
            assertTrue(
                channelDistance(borderSample, bgPixel) >= 40 && channelDistance(borderSample, primaryArgb) <= 60,
                "PureBlack 模式下 DragGhost($targetStyle) 顶边应有清晰的 primary 抬升描边: border=${hex(borderSample)} bg=${hex(bgPixel)} primary=${hex(primaryArgb)}",
            )
        }

        val ghostCode = nonCommentCode(readAppSource("src/main/kotlin/com/cyanix/pixfold/ui/components/DragGhost.kt"))
        val middleCount = Regex("TextOverflow\\.MiddleEllipsis").findAll(ghostCode).count()
        val endCount = Regex("TextOverflow\\.Ellipsis").findAll(ghostCode).count()
        assertEquals(2, middleCount, "DragGhost 的 Card 与 Row 形态均应使用 TextOverflow.MiddleEllipsis")
        assertEquals(0, endCount, "DragGhost 不应残留 TextOverflow.Ellipsis")
        assertTrue(ghostCode.contains("MaterialTheme.shapes.large"), "DragGhost Card 形态应对齐 MaterialTheme.shapes.large")
        assertTrue(ghostCode.contains("MaterialTheme.shapes.medium"), "DragGhost Row 形态应对齐 MaterialTheme.shapes.medium")
        assertTrue(ghostCode.contains("BorderStroke("), "DragGhost 应声明抬升描边 BorderStroke")
    }

    // ================= 2. PinToggle 平滑变色 + 纯黑描边 =================

    @Test
    fun `pinToggle animates colors smoothly, preserves 32dp size, and draws PureBlack border inside small rounded corners`() {
        var isPinned by mutableStateOf(false)
        var primaryArgb = 0

        rule.setContent {
            PixFoldNativeTestHost(settings = pureBlackSettings) {
                primaryArgb = MaterialTheme.colorScheme.primary.toArgb()
                Box(modifier = Modifier.padding(24.dp)) {
                    PinToggle(
                        isPinned = isPinned,
                        itemName = "IMG_20260701_001.jpg",
                        onClick = { isPinned = !isPinned },
                    )
                }
            }
        }
        rule.waitForIdle()

        val bounds = rule.onNodeWithTag(TAG_PIN_TOGGLE).getBoundsInRoot()
        assertEquals(32f, (bounds.right - bounds.left).value, 0.5f, "PinToggle 视觉宽度必须保持 32dp")
        assertEquals(32f, (bounds.bottom - bounds.top).value, 0.5f, "PinToggle 视觉高度必须保持 32dp")

        val unpinnedBmp = rule.onRoot().captureToImage().asAndroidBitmap()
        val leftPx = px(bounds.left.value)
        val topPx = px(bounds.top.value)
        val rightPx = px(bounds.right.value)
        val bottomPx = px(bounds.bottom.value)
        val bg = unpinnedBmp.getPixel(4, 4)

        val topEdgePx = unpinnedBmp.getPixel((leftPx + rightPx) / 2, topPx + 1)
        assertTrue(
            channelDistance(topEdgePx, bg) >= 24,
            "纯黑模式下未固定 PinToggle 顶边应有 pixFoldSurfaceBorder 描边: edge=${hex(topEdgePx)} bg=${hex(bg)}",
        )

        listOf(
            "topLeft" to unpinnedBmp.getPixel(leftPx + 1, topPx + 1),
            "topRight" to unpinnedBmp.getPixel(rightPx - 2, topPx + 1),
            "bottomLeft" to unpinnedBmp.getPixel(leftPx + 1, bottomPx - 2),
            "bottomRight" to unpinnedBmp.getPixel(rightPx - 2, bottomPx - 2),
        ).forEach { (corner, pixel) ->
            assertEquals(
                0,
                channelDistance(pixel, bg),
                "PinToggle 纯黑描边必须严格裁切在 shapes.small 圆角内($corner): pixel=${hex(pixel)} bg=${hex(bg)}",
            )
        }

        isPinned = true
        rule.waitForIdle()

        val pinnedBmp = rule.onRoot().captureToImage().asAndroidBitmap()
        val pinnedFillPx = pinnedBmp.getPixel((leftPx + rightPx) / 2, topPx + 6)
        assertTrue(
            channelDistance(pinnedFillPx, primaryArgb) <= 36,
            "切换固定态后 PinToggle 容器应动画到 primary: pixel=${hex(pinnedFillPx)} expected=${hex(primaryArgb)}",
        )

        val pinCode = nonCommentCode(readAppSource("src/main/kotlin/com/cyanix/pixfold/ui/components/PinToggle.kt"))
        assertTrue(pinCode.contains("animateColorAsState"), "PinToggle 应使用 animateColorAsState 平滑过渡配色")
        assertTrue(pinCode.contains("fastEffectsSpec()"), "PinToggle 配色过渡应使用 MaterialTheme.motionScheme.fastEffectsSpec()")
    }

    // ================= 3. SortRuleEditor 结构化级卡片 =================

    @Test
    fun `sortRuleEditor structures level header above chips and fits 361dp at 1_3x in zh-rCN`() {
        verifyStructuredSortRuleEditor(fontScale = 1.3f)
    }

    @Test
    @Config(sdk = [36], qualifiers = PixFoldUiTestDefaults.QUALIFIER_EN_PHONE)
    fun `sortRuleEditor structures level header above chips and fits 361dp at 1_3x in en`() {
        verifyStructuredSortRuleEditor(fontScale = 1.3f)
    }

    private fun verifyStructuredSortRuleEditor(fontScale: Float) {
        val twoLevels = SortRule(
            listOf(
                SortKey(SortField.DirName, true),
                SortKey(SortField.NaturalName, true),
            ),
        )
        rule.setContent {
            PixFoldNativeTestHost(settings = darkSettings, fontScale = fontScale) {
                SortRuleEditor(
                    rule = twoLevels,
                    onRuleChange = {},
                    scopeLabel = TestText.of(R.string.a_rule_scope_default),
                )
            }
        }
        rule.waitForIdle()

        assertAllNodesFitViewport(rule)
        assertAccessibleTargets(rule)

        (0..1).forEach { index ->
            val levelLabel = TestText.of(R.string.a_sort_level, index + 1)
            val pillBounds = rule.onNodeWithText(levelLabel, useUnmergedTree = true).getUnclippedBoundsInRoot()
            val removeBounds = rule.onNodeWithTag(ruleRemoveTag(index)).getUnclippedBoundsInRoot()
            val firstChipBounds = rule.onNodeWithTag(fieldTag(index, SortField.entries.first()))
                .getUnclippedBoundsInRoot()

            val pillCenterY = (pillBounds.top.value + pillBounds.bottom.value) / 2f
            val removeCenterY = (removeBounds.top.value + removeBounds.bottom.value) / 2f
            assertTrue(
                abs(pillCenterY - removeCenterY) <= 12f,
                "第 ${index + 1} 级的级别胶囊(y=$pillCenterY)与删除按钮(y=$removeCenterY)应在同一标题行垂直居中对齐",
            )
            assertTrue(
                pillBounds.right.value <= removeBounds.left.value + 0.5f,
                "第 ${index + 1} 级的级别胶囊(${pillBounds.right})应在删除按钮(${removeBounds.left})左侧且不重叠",
            )
            assertTrue(
                pillBounds.bottom.value <= firstChipBounds.top.value + 1f &&
                    removeBounds.bottom.value <= firstChipBounds.top.value + 1f,
                "第 ${index + 1} 级的标题行(pillBottom=${pillBounds.bottom}, removeBottom=${removeBounds.bottom})应整体位于字段芯片行(chipTop=${firstChipBounds.top})上方",
            )
        }
    }

    // ================= 4. SortAndPreviewPage 手动重置按钮两态视觉提示 =================

    @Test
    fun `sortAndPreviewPage manual reset transitions from quiet disabled text to active tonal pill at 1_3x in zh-rCN`() {
        verifyManualResetVisualCue(fontScale = 1.3f)
    }

    @Test
    @Config(sdk = [36], qualifiers = PixFoldUiTestDefaults.QUALIFIER_EN_PHONE)
    fun `sortAndPreviewPage manual reset transitions from quiet disabled text to active tonal pill at 1_3x in en`() {
        verifyManualResetVisualCue(fontScale = 1.3f)
    }

    private fun verifyManualResetVisualCue(fontScale: Float) {
        val collections = MockData.workspaceA.collections
        val trip = collections.first { it.id == "trip" }
        val baseState = organizeStateOf(collections)
        val baseOrder = baseState.orders.getValue(trip.id)
        val manualOrder = moveItemTo(
            moveItemTo(baseOrder, trip.images[0].id, 2),
            trip.images[3].id,
            1,
        )
        assertEquals(2, manualOrder.manualCount, "前提：构造出的测试页序应恰好有 2 处人工调整")
        val manualState = updatePageOrder(baseState, trip.id, manualOrder)

        var withManual by mutableStateOf(false)
        rule.setContent {
            PixFoldNativeTestHost(settings = darkSettings, fontScale = fontScale) {
                key(withManual) {
                    SortAndPreviewPage(
                        collections = collections,
                        initialCollectionId = trip.id,
                        externalState = if (withManual) manualState else baseState,
                        contentInsets = WindowInsets(0, 0, 0, 0),
                        onNext = {},
                    )
                }
            }
        }
        rule.waitForIdle()

        // manualCount == 0：安静的透明底禁用文本
        val disabledBtn = rule.onNodeWithTag(TAG_RESET_MANUAL)
        disabledBtn.assertIsDisplayed()
        disabledBtn.assertIsNotEnabled()
        val disabledText = disabledBtn.fetchSemanticsNode()
            .config[SemanticsProperties.Text]
            .joinToString("") { it.text }
        assertEquals(TestText.of(R.string.a_reset_manual, 0), disabledText)
        assertAllNodesFitViewport(rule)
        assertAccessibleTargets(rule)

        val disabledBounds = disabledBtn.getUnclippedBoundsInRoot()
        val disabledBmp = rule.onRoot().captureToImage().asAndroidBitmap()
        val disabledBg = disabledBmp.getPixel(4, px((disabledBounds.top + disabledBounds.bottom).value / 2f))
        val disabledBtnEdge = disabledBmp.getPixel(
            px(disabledBounds.left.value + 3f),
            px((disabledBounds.top + disabledBounds.bottom).value / 2f),
        )
        assertTrue(
            channelDistance(disabledBtnEdge, disabledBg) <= 12,
            "manualCount == 0 时重置按钮应保持透明底轻提示: btn=${hex(disabledBtnEdge)} bg=${hex(disabledBg)}",
        )

        // manualCount == 2：亮起清晰的 tonal pill + 图标，高度 >= 48dp 且 361dp @ 1.3x 不溢出
        withManual = true
        rule.waitForIdle()

        val activeBtn = rule.onNodeWithTag(TAG_RESET_MANUAL)
        activeBtn.assertIsDisplayed()
        activeBtn.assertIsEnabled()
        val activeText = activeBtn.fetchSemanticsNode()
            .config[SemanticsProperties.Text]
            .joinToString("") { it.text }
        assertEquals(TestText.of(R.string.a_reset_manual, 2), activeText)
        assertTrue(
            rule.onAllNodesWithText(TestText.plural(R.plurals.a_manual_count, 2, 2))
                .fetchSemanticsNodes().isEmpty(),
            "有人工调整时不应再出现「已手动调整 N 处」只读胶囊(与重置按钮重复,2026-12-05 修复)",
        )
        assertAllNodesFitViewport(rule)
        assertAccessibleTargets(rule)

        val activeBounds = activeBtn.getUnclippedBoundsInRoot()
        val activeHeightDp = (activeBounds.bottom - activeBounds.top).value
        assertTrue(
            activeHeightDp >= 36f - 0.5f,
            "激活态重置按钮(新版压低高度)应 >= 36dp，实测 ${activeHeightDp}dp",
        )
        val activeBmp = rule.onRoot().captureToImage().asAndroidBitmap()
        val activeBg = activeBmp.getPixel(4, px((activeBounds.top + activeBounds.bottom).value / 2f))
        val activeBtnContainer = activeBmp.getPixel(
            px(activeBounds.left.value + 8f),
            px((activeBounds.top + activeBounds.bottom).value / 2f),
        )
        assertTrue(
            channelDistance(activeBtnContainer, activeBg) >= 24,
            "manualCount > 0 时重置按钮应亮起清晰的 tonal 胶囊底色: btn=${hex(activeBtnContainer)} bg=${hex(activeBg)}",
        )
    }

    // ================= 5. CollectionWaterfallHandle 展开态拉手居中对称 =================

    @Test
    fun `collectionChipRows centers expanded waterfall grip pill horizontally and preserves collapsed label`() {
        rule.setContent {
            PixFoldNativeTestHost(settings = darkSettings, fontScale = 1.3f) {
                CollectionChipRows(
                    collections = MockData.workspaceA.collections,
                    activeId = "trip",
                    onSelect = {},
                )
            }
        }
        rule.waitForIdle()

        // 2026-12-06 用户裁决：默认收起 ⇒ 起始就是收起态，摘要标签可见。
        rule.onNodeWithTag(TAG_COLLECTION_COLLAPSED_LABEL).assertIsDisplayed()
        assertAllNodesFitViewport(rule)
        assertAccessibleTargets(rule)

        // 展开态：拉手横条静止宽 36dp 且严格水平居中，收起摘要标签消失。
        rule.onNodeWithTag(TAG_COLLECTION_WATERFALL_HANDLE).performClick()
        rule.waitForIdle()
        val handleBounds = rule.onNodeWithTag(TAG_COLLECTION_WATERFALL_HANDLE).getUnclippedBoundsInRoot()
        val pillBounds = rule.onNodeWithTag(TAG_COLLECTION_WATERFALL_PILL, useUnmergedTree = true)
            .getUnclippedBoundsInRoot()

        val handleCenterX = (handleBounds.left.value + handleBounds.right.value) / 2f
        val pillCenterX = (pillBounds.left.value + pillBounds.right.value) / 2f
        val pillWidthDp = (pillBounds.right - pillBounds.left).value

        assertEquals(36f, pillWidthDp, 1.0f, "展开态拉手横条静止宽度应为 36dp，实测 ${pillWidthDp}dp")
        assertTrue(
            abs(pillCenterX - handleCenterX) <= 1.0f,
            "展开态拉手横条应严格水平居中于 handle(handleCenterX=$handleCenterX, pillCenterX=$pillCenterX)",
        )
        assertTrue(
            rule.onAllNodesWithTag(TAG_COLLECTION_COLLAPSED_LABEL).fetchSemanticsNodes().isEmpty(),
            "展开态不应显示收起态摘要标签",
        )
        assertAllNodesFitViewport(rule)
        assertAccessibleTargets(rule)
    }
}
