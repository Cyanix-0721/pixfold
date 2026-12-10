package com.cyanix.pixfold.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.togetherWith
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.cyanix.pixfold.ui.theme.pixFoldCardBorder

/**
 * 两级芯片行上的一个 **1 级条目**:一个系列,或一个不属于任何系列的单本。
 *
 * 领域层已有两个同构的分组类型(工作流 A 的 `CollectionGroup`、工作流 B 的 `VolumeGroup`),
 * 这里再定义一个 UI 侧的通用形状,是为了让两级芯片行只写一份 —— 两个页面的 tag 体系、
 * 文案、条目类型都不同,但「选中系列后展开其下各单本」的**状态逻辑完全一样**
 * (见 [TwoLevelChipRows])。把状态逻辑复制两遍,下一次改交互就会只改到一半。
 *
 * @param key 1 级条目的稳定标识(key 只用于选中态比较与 testTag,不用于展示)。
 * @param name 显示名。
 * @param isSeries 是否真的是系列(决定点击后是否展开框)。
 * @param members 该条目下的条目(系列 = 系列内各本;单本 = 自身,只有 1 个)。
 */
data class TwoLevelGroup<T>(
    val key: String,
    val name: String,
    val isSeries: Boolean,
    val members: List<T>,
)

/**
 * 一行芯片的 tag 体系 —— **每个页面一套**,避免跨页 tag 撞车。
 *
 * 抽出这个 bundle 是因为两级芯片行有**两套** tag;平铺成十几个参数会让调用点无法阅读,
 * 也容易把 1 级与 2 级的 tag 传错位(那是「点了没反应」类缺陷,而且离线断言会一起写错,
 * 变成自洽的假绿)。
 */
data class ChipRowTags(
    /** 常驻行的 testTag。 */
    val selectorTag: String,
    /** 常驻行芯片的 testTag 生成器。 */
    val chipTag: (id: String) -> String,
    /** 「全部 N 项」入口的 testTag。 */
    val allEntryTag: String,
)

/** 框展开/收起的动画时长。 */
/**
 * 必须短(2026-12-08 用户裁决「动画有点太长不好看」):默认的 expressive spatial spring
 * 会拖到 ~400ms,页内高度慢吞吞地变,看起来就像屏幕在抖。160ms 是「利落的一下」。
 */
private const val BOX_ANIM_MS = 160

/**
 * **两级单选芯片行**:1 级选系列或单本,点开系列后在其下方**内联展开一个背景框**列出该系列各本。
 *
 * ## 交互(2026-12-08 用户裁决,推翻 2026-10-23 的浮层方案)
 *
 * 用户原话:「放弃用浮层,改成 series 为核心展开一个背景框,然后放单本的 chip
 * (UI 上和 series 本身区分开)」+「框只和 series 芯片一样宽,像从它身上长出来」+
 * 「框里的单本 chip 等宽多列」。
 *
 * 2026-10-23 曾裁决用 `Popup` 浮层(理由:兄弟行会把页面内容整体下移、长系列把页面主体
 * 挤出视口)。2026-12-08 改判:浮层盖住下方内容、位置与芯片脱节,读起来像「插进来一块板」。
 * 改回**占位内联**后,位移由芯片区的实测限高 + 内部竖滚兜住
 * (见 [WaterfallChipSection] 的 `LocalChipMaxHeight`),不会重演 2026-10-18 的规模回归。
 *
 * ## 框的几何
 *
 * - **左边**对齐被点的那枚 series 芯片(框从它身上长出来);
 * - **宽度** = 芯片宽 × 列数(成员 < [CHILD_BOX_TWO_COLUMN_THRESHOLD] 时 1 列 = 与芯片同宽,
 *   否则 [CHILD_BOX_MAX_COLUMNS] 列);
 * - **顶边**贴 1 级行的下沿,中间留 [CHILD_BOX_GAP];
 * - 框内单本 chip 走 `fillRows`(等宽多列),与 1 级同一套排版语言。
 *
 * ## 收起的三条触发(用户明确列举,缺一条都会让用户找不到出口)
 *
 * 1. **再点同一个 series** —— 最自然的 toggle。
 * 2. **点另一个 series** —— 心智上是「换一个看」,旧框必须让位。
 * 3. **点 series 外的单本** —— 用户已把注意力移走,框不该留。
 *
 * ## 三条承重规则(承自旧实现,不改)
 *
 * 1. **单本没有框**:单本本身就是叶子,再给它一个只有自己的框毫无信息量。
 *    单本 1 级芯片的 tag 由 [singleTopChipTag] 指定 —— 各页面沿用它既有的「条目 tag」,
 *    既有点击这些 tag 的测试因此不受影响。
 * 2. **同一系列内切走再切回来,回到上次看的那一本**:用户在框里刚选的那本,
 *    不该因为点了一下 1 级系列芯片就被换掉。状态用 `remember(groups.map { it.key })` 记
 *    —— **不能**直接用 `groups` 实例作 key(见函数体注释:重扫/元数据回填会白清一遍)。
 *    换工作区/换库时 key 序列必然变,该清就清。
 * 3. **必须自带 Column**:两个 `SingleSelectChipRow` 若挂在非 Column 容器下会重叠在
 *    同一位置,bounds 完全一致、点击命中最上层,表现为「点系列芯片却切了/选了书」。
 *    2026-10-19 实测:测试断言失败后打印 bounds 才发现 A 与 A/第01卷 都在 `(67,42)-(185,154)`。
 *
 * @param groups 1 级条目(顺序即展示顺序)。
 * @param activeItemId 当前选中**条目**的 id(不是 1 级 key)。
 * @param idOf 取条目 id。
 * @param onSelect 选中某个条目。
 * @param topTags 1 级行的 tag 体系。
 * @param childTags 框内 2 级行的 tag 体系。
 * @param singleTopChipTag 单本 1 级芯片的 tag 生成器。
 * @param topChipDescription 1 级芯片的无障碍文案。
 * @param topChipLabel 1 级芯片标签。
 * @param topAllEntryText 1 级「全部 N 项」文案。
 * @param childChipDescription 框内芯片的无障碍文案。
 * @param childChipLabel 框内芯片标签。
 * @param childAllEntryText 框内「全部 N 项」文案。**当前恒不会显示** ——
 *   框内传 `collapseLines = Int.MAX_VALUE`(不收口),因此没有收口芯片。
 *   保留参数是为了两级的调用形态对称,以及将来真要收口时不必改签名。
 */
@Composable
fun <T> TwoLevelChipRows(
    groups: List<TwoLevelGroup<T>>,
    activeItemId: String,
    idOf: (T) -> String,
    onSelect: (String) -> Unit,
    topTags: ChipRowTags,
    childTags: ChipRowTags,
    singleTopChipTag: (String) -> String,
    topChipDescription: @Composable (TwoLevelGroup<T>) -> String,
    topChipLabel: @Composable (TwoLevelGroup<T>) -> String,
    topAllEntryText: @Composable (Int) -> String,
    childChipDescription: @Composable (T) -> String,
    childChipLabel: @Composable (T) -> String,
    childAllEntryText: @Composable (Int) -> String,
    modifier: Modifier = Modifier,
    childChipSuffix: @Composable (T) -> String = { "" },
    /**
     * 1 级行最多排几行（收口）。
     *
     * 2026-12-05 用户裁决：**统一**为不再收口（打包页 / 元数据页 / 集合页三处一致）——
     * 「不再需要『全部 N 项』和『收起』的选项，因为已经有更方便的拖动条了」。
     * 故默认 `Int.MAX_VALUE`；组件仍保留收口能力（传有限值即可），供单测/将来复用。
     */
    topCollapseLines: Int = Int.MAX_VALUE,
    /** 1 级行是否自带底色。集合页由外层 Surface 统一垫底 ⇒ 传 false，避免叠两层。 */
    topSurface: Boolean = true,
    /** 1 级行是否每行等宽填满（2026-12-05 用户裁决，三处统一开启）。 */
    topFillRows: Boolean = true,
) {
    // ## 只有一个东西可选时整块不渲染
    //
    // 判据是「**条目总数** ≤ 1」,不是「分组数 ≤ 1」:1 个系列含 N 本(N ≥ 2)时
    // 用户需要在系列内切换,N 本必须渲染;而 1 个系列含 1 本与 1 个单本条目一样,
    // 无可切换 —— 这两种才是该早退的形态。
    if (groups.isEmpty()) return
    val totalMembers = groups.sumOf { it.members.size }
    if (totalMembers <= 1) return

    val activeItem = groups.asSequence()
        .flatMap { it.members.asSequence() }
        .firstOrNull { idOf(it) == activeItemId }
    // 当前条目不在任何分组里(脏状态)⇒ 退回第一个分组的第一个成员,不让页面白屏。
    val activeGroup = groups.firstOrNull { group -> group.members.any { idOf(it) == activeItemId } }
        ?: groups.first()

    // ## 两级转场（2026-12-10 用户裁决：抽屉内转场，不再内联插入框）
    //
    // 第一层：全部 series + 单本；点 series ⇒ 抽屉内转场只显示该 series 的各单本，
    // 顶部一条「← 返回」回到第一层。状态语义保持：
    //  - 点单本（第一层的单本 / 第二层任意本）⇒ onSelect；
    //  - 点 series ⇒ 进入它的单本层。
    // 重置键用分组 key 序列（重扫/元数据回填不误清，见历史注释）。
    val groupKeys = groups.map { it.key }
    var openKey by remember(groupKeys) { mutableStateOf<String?>(null) }
    val openGroup = groups.firstOrNull { it.key == openKey && it.isSeries }

    // 必须自带 Column：保证上下两行不重叠（承重规则 3）。
    Column(modifier = modifier.fillMaxWidth()) {
        if (openGroup != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { openKey = null }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "← 返回",
                    style = MaterialTheme.typography.labelLargeEmphasized,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = openGroup.name,
                    style = MaterialTheme.typography.labelLargeEmphasized,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 10.dp),
                )
            }
            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
        }

        AnimatedContent(
            targetState = openGroup,
            transitionSpec = {
                fadeIn(tween(BOX_ANIM_MS)) togetherWith fadeOut(tween(BOX_ANIM_MS))
            },
            label = "two-level-transition",
        ) { og ->
            if (og == null) {
                SingleSelectChipRow(
                    items = groups,
                    activeId = activeGroup.key,
                    idOf = { it.key },
                    onSelect = { key ->
                        val g = groups.firstOrNull { it.key == key } ?: return@SingleSelectChipRow
                        if (g.isSeries) {
                            openKey = key
                        } else {
                            onSelect(idOf(g.members.first()))
                        }
                    },
                    selectorTag = topTags.selectorTag,
                    chipTag = { key ->
                        val g = groups.firstOrNull { it.key == key }
                        if (g == null || g.isSeries) topTags.chipTag(key) else singleTopChipTag(idOf(g.members.first()))
                    },
                    allEntryTag = topTags.allEntryTag,
                    chipDescription = topChipDescription,
                    allEntryText = topAllEntryText,
                    chipLabel = topChipLabel,
                    collapseLines = topCollapseLines,
                    surface = topSurface,
                    fillRows = topFillRows,
                )
            } else {
                SingleSelectChipRow(
                    items = og.members,
                    activeId = activeItemId,
                    idOf = idOf,
                    onSelect = { id -> onSelect(id) },
                    selectorTag = childTags.selectorTag,
                    chipTag = childTags.chipTag,
                    allEntryTag = childTags.allEntryTag,
                    chipDescription = childChipDescription,
                    allEntryText = childAllEntryText,
                    chipLabel = childChipLabel,
                    chipSuffix = childChipSuffix,
                    collapseLines = Int.MAX_VALUE,
                    fillRows = true,
                    surface = false,
                )
            }
        }
    }
}

