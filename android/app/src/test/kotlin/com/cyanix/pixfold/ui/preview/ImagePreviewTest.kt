package com.cyanix.pixfold.ui.preview

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.geometry.Offset
import androidx.test.core.app.ApplicationProvider
import androidx.compose.ui.unit.dp
import com.cyanix.pixfold.R
import com.cyanix.pixfold.TestText
import com.cyanix.pixfold.domain.model.SourceItem
import com.cyanix.pixfold.ui.workspace.ThumbnailSource
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** 验收第 2 项:大图预览——自适应窗口、可缩放、可拖动平移、可翻页。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ImagePreviewTest {

    @get:Rule
    val rule = createComposeRule()

    /** 期望值走 `R.string` 解析,而不是手写中文字面量(换语言时本文件不该红)。 */
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private fun pageLabel(index: Int, count: Int) = context.getString(R.string.preview_page_label, index, count)

    private fun zoomCd(scale: Float) = context.getString(R.string.preview_zoom_cd, zoomAmount(scale))

    private val items: List<SourceItem> = (1..3).map {
        SourceItem(
            id = "p$it", collectionId = "c", dir = "", baseName = "img$it", ext = "jpg",
            sizeBytes = 1024L * it, modifiedEpochMillis = 0, createdEpochMillis = 0, seed = it,
        )
    }

    /**
     * 断言输入框的**可编辑文本**。
     *
     * 不能用 `assertTextEquals`:它比对 `Text + EditableText`,而 `OutlinedTextField` 的
     * **label**("新文件名")也算 `Text`,断言会永远失败(命名页测试实测踩过)。
     * 这里直接读 `SemanticsProperties.EditableText`,只比对真正的值。
     */
    private fun assertField(tag: String, expected: String) {
        val node = rule.onNodeWithTag(tag).fetchSemanticsNode()
        val actual = node.config[SemanticsProperties.EditableText].text
        assertEquals(expected, actual, "输入框内容不符")
    }

    @Test
    fun `shows one based page label on open`() {
        rule.setContent { ImagePreview(items, initialIndex = 0, onClose = {}) }
        rule.onNodeWithTag(TAG_PREVIEW_PAGE_LABEL).assertTextEquals(pageLabel(1, 3))
    }

    /**
     * 预览要按“实际显示尺寸”取图，不能沿用网格的 512px 缩略图。
     *
     * 真机回归（2026-11-14）：全屏预览明显糊。根因是 ImagePreview 调 ItemThumb 时
     * 没传尺寸 ⇒ 默认 512，512×512 被拉伸到 1264×2780；源图本身是 2800×4200 级。
     * 这条测试把“请求尺寸 ≥ 显示边长”钉死，避免以后又悄悄退回缩略图尺寸。
     */
    @Test
    fun `preview requests the image at the display size instead of the 512 thumbnail size`() {
        val requested = CopyOnWriteArrayList<Pair<Int, Int>>()
        val source = ThumbnailSource { _, widthPx, heightPx ->
            requested += widthPx to heightPx
            null
        }
        val withUri = items.map { it.copy(uri = "content://doc/${it.id}") }
        rule.setContent {
            Box(Modifier.requiredSize(width = 400.dp, height = 1000.dp)) {
                ImagePreview(withUri, initialIndex = 0, onClose = {}, imageSource = source)
            }
        }
        rule.waitForIdle()

        val node = rule.onNodeWithTag(TAG_PREVIEW_IMAGE).fetchSemanticsNode()
        val (widthPx, heightPx) = requested.last()
        assertTrue(
            widthPx >= node.size.width && heightPx >= node.size.height,
            "预览应按显示尺寸取图（显示 ${node.size.width}x${node.size.height}px），" +
                "实际请求 ${widthPx}x${heightPx}px；沿用 512px 缩略图放大到整屏就会模糊",
        )
    }

    /**
     * 双击放大 2× 后仍然要清晰，所以取图不能只等于显示尺寸。
     *
     * 真机回归（2026-11-15）：普通视图已经清晰，但双击放大后明显发糊——因为只按
     * 1264×2780 的显示尺寸解码，2× 后每屏只剩约 632 个源像素。预览页最大可放大 5×，
     * 至少要为双击倍率预留真实像素；长边仍由 `MAX_PREVIEW_REQUEST_PX` 兜底。
     */
    @Test
    fun `preview requests extra pixels for double tap zoom`() {
        val requested = CopyOnWriteArrayList<Pair<Int, Int>>()
        val source = ThumbnailSource { _, widthPx, heightPx ->
            requested += widthPx to heightPx
            null
        }
        val withUri = items.map { it.copy(uri = "content://doc/${it.id}") }
        rule.setContent {
            Box(Modifier.requiredSize(width = 400.dp, height = 1000.dp)) {
                ImagePreview(withUri, initialIndex = 0, onClose = {}, imageSource = source)
            }
        }
        rule.waitForIdle()

        val node = rule.onNodeWithTag(TAG_PREVIEW_IMAGE).fetchSemanticsNode()
        val (widthPx, heightPx) = requested.last()
        assertTrue(
            widthPx >= node.size.width * 2 && heightPx >= node.size.height * 2,
            "双击放大后要清晰，取图应至少为显示尺寸的 2 倍（显示 ${node.size.width}x${node.size.height}px），" +
                "实际请求 ${widthPx}x${heightPx}px；只按显示尺寸解码，放大后必然发糊",
        )
    }

    @Test
    fun `next button actually updates the visible label`() {
        rule.setContent { ImagePreview(items, initialIndex = 0, onClose = {}) }
        rule.onNodeWithTag(TAG_PREVIEW_NEXT).performClick()
        // 关键:断言**界面文本真的变了** —— 只断言内部 index 会放过"数据对、界面不动"
        rule.onNodeWithTag(TAG_PREVIEW_PAGE_LABEL).assertTextEquals(pageLabel(2, 3))
    }

    @Test
    fun `previous button actually updates the visible label`() {
        rule.setContent { ImagePreview(items, initialIndex = 2, onClose = {}) }
        rule.onNodeWithTag(TAG_PREVIEW_PAGE_LABEL).assertTextEquals(pageLabel(3, 3))
        rule.onNodeWithTag(TAG_PREVIEW_PREV).performClick()
        rule.onNodeWithTag(TAG_PREVIEW_PAGE_LABEL).assertTextEquals(pageLabel(2, 3))
    }

    @Test
    fun `prev disabled on first page and next disabled on last page`() {
        rule.setContent { ImagePreview(items, initialIndex = 0, onClose = {}) }
        rule.onNodeWithTag(TAG_PREVIEW_PREV).assertIsNotEnabled()
        rule.onNodeWithTag(TAG_PREVIEW_NEXT).assertIsEnabled()
    }

    @Test
    fun `next disabled on last page`() {
        rule.setContent { ImagePreview(items, initialIndex = 2, onClose = {}) }
        rule.onNodeWithTag(TAG_PREVIEW_NEXT).assertIsNotEnabled()
        rule.onNodeWithTag(TAG_PREVIEW_PREV).assertIsEnabled()
    }

    @Test
    fun `close button invokes callback`() {
        var closed = false
        rule.setContent { ImagePreview(items, initialIndex = 0, onClose = { closed = true }) }
        rule.onNodeWithTag(TAG_PREVIEW_CLOSE).performClick()
        assertTrue(closed, "关闭按钮应回调")
    }

    @Test
    fun `double tap zooms in and updates reported state`() {
        rule.setContent { ImagePreview(items, initialIndex = 0, onClose = {}) }

        val before = rule.onNodeWithTag(TAG_PREVIEW_IMAGE)
            .fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription)
        assertEquals(zoomCd(MIN_SCALE), before, "初始应为未缩放")

        rule.onNodeWithTag(TAG_PREVIEW_IMAGE).performTouchInput { doubleClick() }

        val after = rule.onNodeWithTag(TAG_PREVIEW_IMAGE)
            .fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription)
        assertEquals(zoomCd(2f), after, "双击应放大到 2 倍")
    }

    @Test
    fun `switching page resets zoom`() {
        rule.setContent { ImagePreview(items, initialIndex = 0, onClose = {}) }
        rule.onNodeWithTag(TAG_PREVIEW_IMAGE).performTouchInput { doubleClick() }
        rule.onNodeWithTag(TAG_PREVIEW_NEXT).performClick()

        val after = rule.onNodeWithTag(TAG_PREVIEW_IMAGE)
            .fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription)
        assertEquals(zoomCd(MIN_SCALE), after, "翻页后应复位缩放")
    }

    /**
     * 用户 2026-12-06 裁决:未缩放时左右滑动切换前后张。
     * 真机回归(2026-12-08):已挂 detectHorizontalDragGestures 但**失效**——左右滑不动。
     * 这两条用真实 swipe 钉死行为,修复前应红。
     */
    @Test
    fun `swipe left on unscaled image goes to next page`() {
        rule.setContent { ImagePreview(items, initialIndex = 0, onClose = {}) }
        rule.onNodeWithTag(TAG_PREVIEW_PAGE_LABEL).assertTextEquals(pageLabel(1, 3))
        rule.onNodeWithTag(TAG_PREVIEW_IMAGE).performTouchInput { swipeLeft() }
        rule.onNodeWithTag(TAG_PREVIEW_PAGE_LABEL).assertTextEquals(pageLabel(2, 3))
    }

    @Test
    fun `swipe right on unscaled image goes to previous page`() {
        rule.setContent { ImagePreview(items, initialIndex = 1, onClose = {}) }
        rule.onNodeWithTag(TAG_PREVIEW_PAGE_LABEL).assertTextEquals(pageLabel(2, 3))
        rule.onNodeWithTag(TAG_PREVIEW_IMAGE).performTouchInput { swipeRight() }
        rule.onNodeWithTag(TAG_PREVIEW_PAGE_LABEL).assertTextEquals(pageLabel(1, 3))
    }

    // ================= 滑动翻页动画(2026-12-08 用户裁决:要能看到切换页的那种滑动) =================

    /**
     * 三页常驻:有相邻页时就应预先组合好(旧版"抬手瞬间硬切"永远只有当前页)。
     * 相邻页设计上位于视口外(由 viewport 守卫跳过),但节点存在正是"能看到切换"的前提。
     */
    @Test
    fun `adjacent pages are precomposed for prev and next`() {
        rule.setContent { ImagePreview(items, initialIndex = 1, onClose = {}) }
        rule.onAllNodesWithTag("preview-image-prev").assertCountEquals(1)
        rule.onAllNodesWithTag("preview-image-next").assertCountEquals(1)
    }

    @Test
    fun `first page has no previous page node`() {
        rule.setContent { ImagePreview(items, initialIndex = 0, onClose = {}) }
        rule.onAllNodesWithTag("preview-image-prev").assertCountEquals(0)
        rule.onAllNodesWithTag("preview-image-next").assertCountEquals(1)
    }

    @Test
    fun `last page has no next page node`() {
        rule.setContent { ImagePreview(items, initialIndex = 2, onClose = {}) }
        rule.onAllNodesWithTag("preview-image-next").assertCountEquals(0)
        rule.onAllNodesWithTag("preview-image-prev").assertCountEquals(1)
    }

    @Test
    fun `drag past threshold flips to next page`() {
        rule.setContent { ImagePreview(items, initialIndex = 0, onClose = {}) }
        val wPx = rule.onNodeWithTag(TAG_PREVIEW_IMAGE).fetchSemanticsNode().size.width.toFloat()
        rule.onNodeWithTag(TAG_PREVIEW_IMAGE).performTouchInput {
            down(center)
            moveBy(Offset(-wPx * 0.6f, 0f))
            up()
        }
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_PREVIEW_PAGE_LABEL).assertTextEquals(pageLabel(2, 3))
    }

    @Test
    fun `small drag below threshold keeps the page`() {
        rule.setContent { ImagePreview(items, initialIndex = 0, onClose = {}) }
        val wPx = rule.onNodeWithTag(TAG_PREVIEW_IMAGE).fetchSemanticsNode().size.width.toFloat()
        rule.onNodeWithTag(TAG_PREVIEW_IMAGE).performTouchInput {
            down(center)
            moveBy(Offset(-wPx * 0.1f, 0f))
            up()
        }
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_PREVIEW_PAGE_LABEL).assertTextEquals(pageLabel(1, 3))
    }

    // ================= 用户 2026-09-25 裁决:预览页加改名入口 =================
    //
    // 裁决原文:「那就不做菜单，点开图片预览的是否加个重命名按钮吧」——
    // 即放弃"图钉/重命名收进溢出菜单",改为在预览页给一个直接的改名入口。

    /** 不传 `rename` 时本页**不该**出现入口(它是可选接线,不是本页固有功能)。 */
    @Test
    fun `rename entry is absent when rename wiring is not provided`() {
        rule.setContent { ImagePreview(items, initialIndex = 0, onClose = {}) }
        rule.onAllNodesWithTag(TAG_PREVIEW_RENAME).assertCountEquals(0)
    }

    @Test
    fun `rename entry opens a dialog prefilled with the current final name`() {
        val show = { _: SourceItem -> "当前最终名.jpg" }
        rule.setContent {
            ImagePreview(
                items,
                initialIndex = 0,
                onClose = {},
                rename = PreviewRename(emptyMap(), show) { _, _ -> },
            )
        }
        rule.onNodeWithTag(TAG_PREVIEW_RENAME).performClick()
        // 初值必须是**当前最终名**:用户点改名是想在已有结果上微调,不是从零重打。
        assertField(TAG_PREVIEW_RENAME_FIELD, "当前最终名.jpg")
    }

    @Test
    fun `confirming the dialog reports the edited name for the visible image`() {
        var renamed: Pair<String, String>? = null
        rule.setContent {
            ImagePreview(
                items,
                initialIndex = 1,
                onClose = {},
                rename = PreviewRename(emptyMap(), { it.fileName }) { item, name ->
                    renamed = item.id to name
                },
            )
        }
        rule.onNodeWithTag(TAG_PREVIEW_RENAME).performClick()
        rule.onNodeWithTag(TAG_PREVIEW_RENAME_FIELD).performTextReplacement("改过的名字.jpg")
        rule.onNodeWithTag(TAG_PREVIEW_RENAME_SAVE).performClick()

        // 必须是**当前显示的那一张**(initialIndex = 1 ⇒ p2),不是首张。
        assertEquals("p2" to "改过的名字.jpg", renamed, "应回传当前图的 id 与新名字")
        // 保存后对话框关闭 —— 否则用户会以为没生效。
        rule.onAllNodesWithTag(TAG_PREVIEW_RENAME_FIELD).assertCountEquals(0)
    }

    @Test
    fun `cancel discards the edit`() {
        var renamed: Pair<String, String>? = null
        rule.setContent {
            ImagePreview(
                items,
                initialIndex = 0,
                onClose = {},
                rename = PreviewRename(emptyMap(), { it.fileName }) { item, name ->
                    renamed = item.id to name
                },
            )
        }
        rule.onNodeWithTag(TAG_PREVIEW_RENAME).performClick()
        rule.onNodeWithTag(TAG_PREVIEW_RENAME_FIELD).performTextReplacement("不该生效.jpg")
        rule.onNodeWithTag(TAG_PREVIEW_RENAME_CANCEL).performClick()

        assertNull(renamed, "取消不应写回")
        rule.onAllNodesWithTag(TAG_PREVIEW_RENAME_FIELD).assertCountEquals(0)
    }

    /**
     * 有覆盖时必须显示反馈行。
     *
     * 这一条钉的是"改完能看见":D1 不写真实文件,若保存后画面毫无变化,
     * 用户无从确认是否生效 —— 界面上也就没有任何可断言的东西。
     */
    @Test
    fun `an overridden image shows the pending rename notice`() {
        val shown = items[1]
        rule.setContent {
            ImagePreview(
                items,
                initialIndex = 1,
                onClose = {},
                rename = PreviewRename(
                    overrides = mapOf(shown.id to "新名字.jpg"),
                    finalNameOf = { if (it.id == shown.id) "新名字.jpg" else it.fileName },
                    onRename = { _, _ -> },
                ),
            )
        }
        rule.onNodeWithTag(TAG_PREVIEW_RENAMED)
            .assertTextEquals(TestText.of(R.string.preview_renamed, "新名字.jpg"))
    }

    /** 未覆盖的图不该出现反馈行 —— 否则"哪些改过"就看不出来了。 */
    @Test
    fun `an untouched image shows no rename notice`() {
        rule.setContent {
            ImagePreview(
                items,
                initialIndex = 0,
                onClose = {},
                rename = PreviewRename(emptyMap(), { it.fileName }) { _, _ -> },
            )
        }
        rule.onAllNodesWithTag(TAG_PREVIEW_RENAMED).assertCountEquals(0)
    }

    /**
     * 顶部两个按钮的触摸目标 ≥ 48dp(设计硬指标,规格 §10 / `docs/product/HANDBOOK.md` 验收走查)。
     *
     * ⚠️ 这条**曾经是空洞测试**:原先两个按钮带 `Modifier.heightIn(min = 48.dp)`,
     * 注释写「M3 `TextButton` 默认最小高度只有 40dp,不达标」。变异实测推翻了该说法 ——
     * 把 `heightIn` 删掉后本测试依然全绿。探针实测(裸 `TextButton` / 加 `heightIn` 的
     * `TextButton` 均为 52px,只有显式 `Modifier.size(height = 20.dp)` 才压到 20px)证明:
     * 裸 `TextButton` 的高度由 M3 的 `minimumInteractiveComponentSize` 抬到 48dp+,
     * `heightIn(min = 48.dp)` 加不加都一样 ⇒ 修饰符冗余,已删除。
     *
     * 现在这条守的是**真正会打破指标的那种改动**:一旦有人给按钮加上显式小尺寸
     * (`Modifier.size` / `height`),M3 的最小交互尺寸便不再生效,本断言就会红。
     */
    @Test
    fun `top bar buttons keep a 48dp minimum touch target`() {
        rule.setContent {
            ImagePreview(
                items,
                initialIndex = 0,
                onClose = {},
                rename = PreviewRename(emptyMap(), { it.fileName }) { _, _ -> },
            )
        }
        val minPx = with(rule.density) { 48.dp.roundToPx() }
        for (tag in listOf(TAG_PREVIEW_RENAME, TAG_PREVIEW_CLOSE)) {
            val h = rule.onNodeWithTag(tag).fetchSemanticsNode().size.height
            assertTrue(h >= minPx, "$tag 触控高度应 ≥ 48dp,实际 ${h}px(下限 ${minPx}px)")
        }
    }

    /** 翻页后反馈行要跟着换成"这一张"的状态。 */
    @Test
    fun `the notice follows the current page`() {
        val second = items[1]
        rule.setContent {
            ImagePreview(
                items,
                initialIndex = 0,
                onClose = {},
                rename = PreviewRename(
                    overrides = mapOf(second.id to "新名字.jpg"),
                    finalNameOf = { if (it.id == second.id) "新名字.jpg" else it.fileName },
                    onRename = { _, _ -> },
                ),
            )
        }
        // 首张未覆盖 ⇒ 无提示
        rule.onAllNodesWithTag(TAG_PREVIEW_RENAMED).assertCountEquals(0)
        rule.onNodeWithTag(TAG_PREVIEW_NEXT).performClick()
        rule.onNodeWithTag(TAG_PREVIEW_RENAMED)
            .assertTextEquals(TestText.of(R.string.preview_renamed, "新名字.jpg"))
    }
}
