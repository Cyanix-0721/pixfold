package com.cyanix.pixfold.ui.components

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 芯片标签的长度上限(2026-10-21 用户裁决)。
 *
 * 用户原话:「chip跟随内容长度变化,不过要有长度限制,比如最长10个字(过长则显示title首尾)」。
 *
 * ## 为什么截断要发生在渲染前,而不是靠 `maxLines = 1` + `TextOverflow.Ellipsis`
 *
 * 省略号截尾只会砍掉尾部,同系列两本 `…彼女がボクの知らないところで第01巻` 与 `…第02巻`
 * 截完长得一模一样 —— 恰恰把「区分它们」的信息丢了。首尾保留则两本的尾部(卷号)都在,
 * 一眼能分辨。
 *
 * ## 为什么单位是字符数而不是 dp
 *
 * 判据是**字符数**,不是 dp:10 个中文与 10 个拉丁字母的物理宽度不同,但那是排版后果,
 * 不是这条规则本身。dp 口径还测不出来 —— Robolectric 把文本宽度全算成 ~0
 * (本目录 `ChipRowWrappingTest` 顶部有实测读数)。
 *
 * 上限 2026-10-22 由 10 改到 24(用户:「显示太短了,首尾几个字都要显示」),
 * 前提也跟着变了:芯片内文字此时已允许折行,宽度上限不再需要「够排进一行」。
 *
 * 2026-10-23 由 24 改到 30 —— 同一次改版把芯片宽度钉进 [96,156]dp、文字行数放宽到
 * [CHIP_TEXT_MAX_LINES] = 4,于是「装得下多少字」也跟着变大:156dp 芯片的内容宽
 * 126dp、每行 9 个全角字、4 行 36 字;实测 33 字 + `(512)` 后缀仍是 4 行、
 * 34 字跳 5 行 ⇒ 取 30 留余量(后缀长度不固定,不能贴着 33 用)。
 */
class ChipLabelTruncationTest {

    @Test
    fun a_short_label_is_left_untouched() {
        assertEquals("第01卷", truncateChipLabel("第01卷"))
    }

    @Test
    fun a_label_at_the_limit_is_left_untouched() {
        val exactlyAtLimit = "一二三四五六七八九十".repeat(3)
        assertEquals(CHIP_LABEL_MAX_CHARS, exactlyAtLimit.length, "夹具本身必须正好在限上")
        assertEquals(exactlyAtLimit, truncateChipLabel(exactlyAtLimit))
    }

    @Test
    fun a_long_label_keeps_its_head_and_tail() {
        // 夹具必须**超过 30 字上限**,否则截断根本不该发生(每次放宽上限都会让旧夹具
        // 落进「不截断」区间,断 contains("…") 就必然失败 —— 2026-10-22 踩过一次)。
        val long = "[青水庵 (にやすけ 青水庵)] 彼女がボクの知らないところで第01巻"
        val cut = truncateChipLabel(long)

        assertTrue(cut.length <= CHIP_LABEL_MAX_CHARS, "截断后不能超过上限,实际: $cut")
        assertTrue(cut.startsWith(long.take(1)), "首部必须保留,实际: $cut")
        assertTrue(cut.endsWith(long.takeLast(1)), "尾部必须保留(卷号在那里),实际: $cut")
        assertTrue(cut.contains("…"), "首尾之间必须有省略标记,实际: $cut")
    }

    @Test
    fun truncating_never_returns_more_than_the_limit() {
        val veryLong = "あ".repeat(200)
        assertEquals(CHIP_LABEL_MAX_CHARS, truncateChipLabel(veryLong).length)
    }

    @Test
    fun `the fallback constant stays thirty for unknown widths`() {
        assertEquals(
            30,
            CHIP_LABEL_MAX_CHARS,
            "宽度未知时的**兜底**上限仍是 30(2026-10-23 推导);渲染路径按实际容量算," +
                "见 the_limit_follows_the_real_capacity",
        )
    }

    /**
     * 上限必须**跟着实际可用容量 + 字符视觉宽度走**,不是固定常量(2026-12-08 用户裁决)。
     *
     * 用户原话:「命名显示还有空间,为什么中间就...了」。根因:30 是按「156dp 芯片 /
     * 28dp 内边距 / 每行 9 字」推的;内边距收到 4dp、1 级改等宽铺满后内容宽约 150dp,
     * 1.0 字号下每行约 10.7 字、4 行 40 字 —— 30 字只占 3 行,第 4 行空着,名字却在中间被砍。
     *
     * 第二层根因(真机读数):只按「全角字宽 × 字符数」算还不够 —— 标签里半角字符多时
     * 每行实际能放 13.5 个字符,估算却按 10 个算 ⇒ 提前截断、白空两行。
     * 故容量 = (内容宽 / 字号) × 行数 × 0.9,再**逐字符累加视觉宽度**(半角 0.5 / 全角 1)。
     */
    @Test
    fun the_limit_follows_the_real_capacity() {
        val fullWidth = "あ".repeat(200)
        val halfWidth = "a".repeat(200)
        // 1 级芯片(361dp 屏 2 列):内容宽约 150dp、14sp、4 行 ⇒ 10.71 × 4 × 0.9 = 38.57 ⇒ 38 个全角字
        assertEquals(
            38,
            chipLabelMaxChars(fullWidth, contentWidthDp = 150f, fontSizeDp = 14f, maxLines = 4),
            "1.0 字号下 1 级芯片应能装 38 个全角字,不是 30",
        )
        // 1.3 字号:8.24 × 4 × 0.9 = 29.67 ⇒ 29 —— 自动收紧,不会超 4 行被 Ellipsis 裁掉尾部卷号
        assertEquals(
            29,
            chipLabelMaxChars(fullWidth, contentWidthDp = 150f, fontSizeDp = 18.2f, maxLines = 4),
            "1.3 字号下必须自动收紧,否则超 4 行、尾部卷号被 Ellipsis 吃掉",
        )
        // 宽芯片(240dp 面板):内容宽约 210dp ⇒ 15 × 4 × 0.9 = 54
        assertEquals(
            54,
            chipLabelMaxChars(fullWidth, contentWidthDp = 210f, fontSizeDp = 14f, maxLines = 4),
            "宽芯片应能装更多字",
        )
        // 半角字符只占半个字宽 ⇒ 同样的几何能放**两倍**的字符(真机回归:标签里半角一堆)
        assertEquals(
            77,
            chipLabelMaxChars(halfWidth, contentWidthDp = 150f, fontSizeDp = 14f, maxLines = 4),
            "半角标签应能放 77 个字符(38.57 ÷ 0.5)",
        )
    }

    @Test
    fun `an unusable geometry falls back to the constant instead of crashing`() {
        val label = "あ".repeat(200)
        assertEquals(CHIP_LABEL_MAX_CHARS, chipLabelMaxChars(label, 0f, 14f, 4), "宽度未知(首帧/探测)")
        assertEquals(CHIP_LABEL_MAX_CHARS, chipLabelMaxChars(label, 150f, 0f, 4), "字号未知")
        assertEquals(CHIP_LABEL_MAX_CHARS, chipLabelMaxChars(label, 150f, 14f, 0), "行数未知")
    }

    @Test
    fun a_tiny_limit_falls_back_to_plain_truncation() {
        // 放不下「首 + … + 尾」三件套时,不能拼出比 maxChars 更长的串。
        assertEquals(2, truncateChipLabel("abcdefgh", maxChars = 2).length)
    }
}
