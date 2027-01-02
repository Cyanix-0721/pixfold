package com.cyanix.pixfold.ui.components

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 芯片**宽度**的下限与上限(2026-10-23 用户裁决)。
 *
 * 原实现让 FilterChip 宽度完全跟随内容,长目录名一块就吃掉整行 —— 所谓瀑布流
 * 退化成「一行一块」。给死区间后,**一行只可能排 2 或 3 块**:
 *
 * - 361dp 屏的芯片可行轨道 = 361 − 8×2(底托) − 12×2(行内边距) = **321dp**
 * - 156×2 + 4 = 316 ≤ 321 ⇒ **两个长名放得下**
 * - 156×3 + 8 = 476 > 321 ⇒ **三个长名放不下**
 * - 96×3 + 8 = 296 ≤ 321 ⇒ 三个短名放得下
 * - 96×4 + 12 = 396 > 321 ⇒ 四个短名放不下
 *
 * (行内间距 2026-10-24 由 6dp 收到 **4dp**,见 SingleSelectChipRow 里 ChipFlow 调用处的
 *  KDoc。放宽/收窄 1–2dp 不改变上面四个结论 —— 距离边界最近的是「两个长名」316 对
 *  321,仍有 5dp 余量。)
 *
 * ⇒ [96, 156] 这个区间是「一行 2–3 个」的**充要条件**,不是拍出来的。
 *
 * 上限 156 同时决定每行字数:156 − 左右 padding 28 − 边框 2 = 126dp 内容宽,
 * 13.5sp 全角字约 **9 字/行**。
 */
internal val CHIP_MIN_WIDTH: Dp = 96.dp
internal val CHIP_MAX_WIDTH: Dp = 156.dp

/**
 * 「每行等宽填满」时单块芯片的宽度上限（2026-12-05 用户裁决）。
 *
 * 不设上限时，一行只有 1–2 块会把芯片拉成接近整行宽，读起来像一条按钮而不是一个
 * 可选项。取 2×[CHIP_MAX_WIDTH]，保证「两块并排」时正好铺满 361dp 轨道(≈168dp/块)，
 * 又不会在单块行里夸张到整行。
 */
internal val CHIP_FILL_MAX_WIDTH: Dp = 312.dp

/**
 * 「每行等宽填满」时，决定一行放几块的**参考最小宽度**（2026-12-05）。
 *
 * 用 [CHIP_MIN_WIDTH]（96dp）当参考会把 321dp 轨道排成 3 块、每块仅 ~104dp ——
 * 真机上「chipcheck (30)」这种名字会被从单词中间硬折成两行（实测）。
 * 148dp ⇒ 321dp 轨道排 2 块、每块 ~158dp，常见名字单行放得下。
 */
internal val CHIP_FILL_ROW_MIN_WIDTH: Dp = 148.dp

/**
 * 芯片内容左右内边距（2026-12-06 用户「四向都有点大」后收到 4dp）。
 * label 的确定宽度要减掉它 ×2，见 `SingleSelectChip`。
 */
internal val CHIP_CONTENT_PADDING_HORIZONTAL: Dp = 4.dp

/** 芯片内容上下内边距（可见高 ≈44dp，接近 48dp 触控目标）。 */
internal val CHIP_CONTENT_PADDING_VERTICAL: Dp = 12.dp

/** 芯片高度 = 触控目标高度（2026-12-06 自绘芯片后不再有幽灵留白）。 */
internal val CHIP_HEIGHT: Dp = 48.dp

/**
 * 芯片标签最多保留几个字符(截断时**首尾都保留**)。
 *
 * 10 → 24(2026-10-22)→ **30(2026-10-23)**。
 *
 * 30 是被宽度区间反推出来的:156dp 上限下每行 9 个全角字,文字折到
 * [CHIP_TEXT_MAX_LINES] = 4 行 ⇒ 理论容量 36 字;再留出行尾折行余量与
 * 「(512)」这类后缀的位置,实测 33 字 + 后缀仍是 4 行、34 字跳 5 行 ⇒ 取 **30**
 * (首 15 + … + 尾 14)。
 *
 * ⚠️ **30 只是「宽度未知」时的兜底**(2026-12-08 用户裁决「命名显示还有空间,为什么中间就...了」):
 * 渲染路径已改走 [chipLabelMaxChars],按**实际可用容量**(内容宽 ÷ 字号 × 行数 × 0.9)算,
 * 不再是固定 30 —— 那个 30 是按旧几何(28dp 内边距 / 每行 9 字)推的,内边距收到 4dp、
 * 1 级改等宽铺满后早就过时了。
 *
 * 上限仍然必须有:真实目录名可以长到 30 多个字符,不设上限时一块芯片就占满整宽。
 */
internal const val CHIP_LABEL_MAX_CHARS = 30

/**
 * 芯片**内部文字**最多折几行(兜底上限,两级相同)。
 *
 * 3 → **4**(m00110 用户原话:「内容上限提到4行吧」)。
 * 4 → **6**(2026-12-08 用户裁决:「chip 大点也无妨,不然瀑布流不就白做了」)——
 * 行数放宽后芯片高矮差异变大,瀑布流的错落感才回来;芯片区有 [LocalChipMaxHeight]
 * 实测限高 + 内部竖滚兜住,不会重现 2026-10-18「40 卷吃满视口」那个缺陷。
 *
 * 与 [CHIP_COLLAPSE_LINES] 是两个互不冲突的维度:前者管**一块芯片**里文字折多少行,
 * 后者管**芯片块**排多少行。曾经的 TOP_CHIP_MAX_LINES 把后者钉在 2 行,
 * 已随瀑布流改版作废。
 */
internal const val CHIP_TEXT_MAX_LINES = 6

/**
 * 收起态最多排几行**芯片块**(2026-10-23 用户裁决,替代作废的 TOP_CHIP_MAX_LINES)。
 *
 * **为什么上限从「条数」换成「行数」**:旧实现钉 VISIBLE_SINGLE_SELECT_CHIPS = 5
 * (2026-10-18 真机实测「5 个正好 2 行」),前提是「芯片宽度跟随内容、5 个差不多 2 行」。
 * 现在宽度被钉进 [CHIP_MIN_WIDTH]..[CHIP_MAX_WIDTH]、文字可折 4 行,同样 5 块可能是
 * 2.7 行也可能是 5 行 —— **条数不再能预测视觉高度,行数才是用户看得见的那条线**。
 *
 * 3 行 ≈ 280dp(35% 视口,含 4 行文字芯片的实测值),不给收口的话 40 卷约 20 行
 * ≈ 1860dp,是 2026-10-18 缺陷(834.9dp)的两倍多。
 */
internal const val CHIP_COLLAPSE_LINES = 3

/**
 * **展开态**芯片区的最大高度,超出则在区内部竖向滚动。
 *
 * ## 为什么展开态必须有上限(2026-10-24 评审 C1)
 *
 * 芯片行在宿主页面里是**常驻在滚动容器之外**的(2026-10-18 裁决,否则换卷要先回顶),
 * 代价是它自己不滚。收起态有 [CHIP_COLLAPSE_LINES] 兜着,3 行封顶;一旦展开,
 * 40 卷在 321dp 轨道上约 14 行 ≈ 1200dp,而视口只有 794dp —— 而下方内容靠
 * `weight(1f)` 占剩余空间,会被直接挤成 0。
 *
 * 结果比「变长」糟得多:用户既看不到下面的内容,**也够不到收起入口**,
 * 被困在一个只能靠返回键逃出的界面里。这是 2026-10-18 那个 834.9dp 缺陷的同型形态。
 *
 * 318dp ≈ 40% 视口,与 series 浮层的高度上限取同一个值 —— 两块浮出内容不该有两种上限。
 */
internal val CHIP_EXPANDED_MAX_HEIGHT: Dp = 318.dp

/** 首尾之间用的省略标记。用单字符省略号而不是三个点,省两个字符宽度给正文。 */
private const val CHIP_LABEL_ELLIPSIS = "…"

/**
 * 芯片标签的字符上限 —— **按实际可用容量 + 字符视觉宽度算**,不是固定常量(2026-12-08 用户裁决)。
 *
 * 用户原话:「命名显示还有空间,为什么中间就...了」。根因:[CHIP_LABEL_MAX_CHARS] = 30
 * 是 2026-10-23 按「156dp 芯片 / 28dp 左右内边距 / 每行 9 个全角字」推的;内边距后来
 * 收到 [CHIP_CONTENT_PADDING_HORIZONTAL] = 4dp、1 级芯片又改成等宽铺满,内容宽约 150dp,
 * 1.0 字号下每行约 10.7 字、4 行 40 字 —— 30 字只占 3 行,第 4 行空着,名字却在中间被砍。
 *
 * ## 为什么还要按字符视觉宽度算(2026-12-08 真机读数)
 *
 * 第一版只按「全角字宽 × 字符数」算容量,真机上照样提前截断:
 * 标签 `[A極振り (Sian)] ようこそシャイニーソープ283…イニーカラーズ) [中国翻訳] [DL版] (31)`
 * 里有大量半角字符,每行实际能放 **13.5 个字符**,而估算按「每行 10 个全角字」算 ——
 * 54 字符只占 4 行,白空 2 行,却已经触了字符上限(实测文字节点 152.6×80dp = 4 行)。
 *
 * 所以容量改成**逐字符累加视觉宽度**:半角(ASCII / 拉丁 / 数字 / 半角标点)按 0.5 计,
 * 其余按 1 计,累加到「每行全角字数 × 行数 × 0.9」为止。
 *
 * 字号变大(fontScale 1.3)时容量自动收紧,不会超 [CHIP_TEXT_MAX_LINES] 行被
 * `TextOverflow.Ellipsis` 裁掉尾部 —— 尾部正是卷号所在。
 *
 * @param label 待截断的标签(容量与它的字符构成有关,不是纯几何量)。
 * @param contentWidthDp 芯片**内容**宽(芯片宽 − 左右内边距 − 边框)。
 * @param fontSizeDp 实际字号(已含 fontScale)。
 * @param maxLines 芯片内文字行数上限。
 * @return 字符上限;几何不可用(首帧 / 探测副本)时回退 [CHIP_LABEL_MAX_CHARS]。
 */
internal fun chipLabelMaxChars(
    label: String,
    contentWidthDp: Float,
    fontSizeDp: Float,
    maxLines: Int,
): Int {
    if (contentWidthDp <= 0f || fontSizeDp <= 0f || maxLines <= 0) return CHIP_LABEL_MAX_CHARS
    val capacity = (contentWidthDp / fontSizeDp) * maxLines * 0.9f
    var used = 0f
    var count = 0
    for (ch in label) {
        // 半角(ASCII / 拉丁 / 数字 / 半角标点)按半个全角字宽计;CJK 标点 U+2E80 起按全角。
        val width = if (ch.code < 0x2E80) 0.5f else 1f
        if (used + width > capacity) break
        used += width
        count++
    }
    // 下限 3:少于 3 个字符放不下「首 + … + 尾」,truncateChipLabel 会退化成纯截断。
    return count.coerceAtLeast(3)
}

/**
 * 把过长的芯片标签压到 [maxChars] 以内,**保留首尾**。
 *
 * ## 为什么必须保留尾部
 *
 * 纯尾部省略(TextOverflow.Ellipsis)会把同系列的两本截成一模一样:
 * 「彼女がボクの知らないところで…第01巻」与「…第02巻」—— 截完都只剩前缀,
 * 而**区分它们的信息恰恰在尾部**(卷号、「[DL版]」之类的版本标记)。
 * 首尾双保留让两本在芯片上仍可分辨。
 *
 * ## 为什么要有 maxChars < 3 的退路
 *
 * 首 + 省略 + 尾 至少要 3 个字符。上限被传到 1 或 2 时(理论路径,但这是公开的
 * 纯函数)退化成**纯截断**,而不是拼出比上限更长的串 —— 后者会让调用方以为
 * 「上限生效了」,实际芯片反而更宽。
 */
internal fun truncateChipLabel(label: String, maxChars: Int = CHIP_LABEL_MAX_CHARS): String {
    if (maxChars <= 0) return ""
    if (label.length <= maxChars) return label
    if (maxChars < 3) return label.take(maxChars)
    // 首尾各分一半,余下的 1 个字符给省略标记。maxChars=30 ⇒ 首 15 + … + 尾 14。
    val tail = (maxChars - 1) / 2
    val head = maxChars - 1 - tail
    return label.take(head) + CHIP_LABEL_ELLIPSIS + label.takeLast(tail)
}
