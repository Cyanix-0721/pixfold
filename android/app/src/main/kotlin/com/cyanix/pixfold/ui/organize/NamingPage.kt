package com.cyanix.pixfold.ui.organize

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import com.cyanix.pixfold.ui.components.BoundedBelowChipsRegion
import com.cyanix.pixfold.ui.components.BottomUpSheet
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.cyanix.pixfold.R
import com.cyanix.pixfold.domain.model.ImageCollection
import com.cyanix.pixfold.domain.model.NamingScheme
import com.cyanix.pixfold.domain.model.NamingState
import com.cyanix.pixfold.domain.model.SourceItem
import com.cyanix.pixfold.domain.naming.buildProposals
import com.cyanix.pixfold.domain.naming.namingSchemeSeedOf
import com.cyanix.pixfold.domain.naming.buildRenamePlan
import com.cyanix.pixfold.domain.model.effectiveScheme
import com.cyanix.pixfold.domain.naming.clearOverride
import com.cyanix.pixfold.domain.naming.namingSummaryLine
import com.cyanix.pixfold.domain.naming.setOverride
import com.cyanix.pixfold.domain.sort.PageOrderState
import com.cyanix.pixfold.ui.components.PageActionBar
import com.cyanix.pixfold.ui.text.WarnLine
import com.cyanix.pixfold.ui.text.textOf
import com.cyanix.pixfold.ui.text.warnIcon
import com.cyanix.pixfold.ui.theme.pixFoldSafeDrawingInsets

const val TAG_NAMING_PAGE = "naming-page"
const val TAG_NAMING_TITLE = "naming-title"

/**
 * 工作流 A · 步骤 2:命名结构(验收第 8、9、10 项)。
 *
 * 数据流严格单向(规格 §11):**UI 只调用领域纯函数,不自己算名字**。
 *  - 输入:当前集合的页序 [PageOrderState](含人工调整 —— 命名序号跟随页序,不是原始顺序);
 *  - 状态:[NamingState](scheme + overrides),每次改动产生新实例 -> Compose 自然重组;
 *  - 求值:[buildProposals] 一次算出全部建议 + 警告;[buildRenamePlan] 得出"将跳过"的项。
 *
 * **布局(P0 重构,2026-09-24):固定区 + 唯一滚动容器**。
 * 真机(361dp × 794dp)实测:展开态的命名结构编辑器高达 692dp = 视口的 **87%**,
 * 首屏连一条建议行都放不下 —— 直接违反约束 3「预览是主工作区,不是日志」。
 * 故把页面切成两段:
 *  - **固定区**(永不被挤走):标题 -> 折叠摘要栏 -> 冲突提示 -> 汇总/筛选 -> 分隔线;
 *  - **滚动区**:唯一 [LazyColumn],首项是**展开态**的编辑器,其后是建议行。
 *
 * 三个关键取舍:
 *  1. **编辑器默认折叠**成一行摘要(真实建议名 + 组件数),点击展开、展开态记忆;
 *  2. 展开态的编辑器放进滚动容器**而不是**固定区:用户加组件时它会增长,
 *     留在固定区就会重演 P0(主工作区被挤到 0 高);
 *  3. 汇总/筛选**移出** LazyColumn 固定住(「摘要行吸顶」)—— 它高度恒定,
 *     固定住才谈得上"滚到第 20 行时还知道总共几条有问题",且 `stickyHeader`
 *     在 foundation 1.12.1 已不是实验 API,这里用固定槽位而非 sticky 是为了
 *     与折叠栏连成一条完整的头部带。
 *
 * **⚠️ 一个必须知道的行为陷阱(折叠后实测踩到)**:编辑器是**前插**到 LazyColumn 首项的,
 * 而 LazyList 默认锚定"当前第一个可见项"不使其跳动 —— 于是点"展开"后编辑器被插到
 * 视口**上方**,用户看不到任何变化(离线表现为 14 项既有测试全部失败)。故展开时
 * 用 [LaunchedEffect] 主动 `scrollToItem(0)` 把列表拉回顶部。
 *
 * 效果(Robolectric 实测,`w400dp-h1000dp`;固定区 154dp、建议行高 113dp):
 * 展开态编辑器 692dp → 折叠后固定区 **154dp**,真机 794dp 视口首屏可见 **5 行以上**建议。
 *
 * **为什么把 overrides 放在 NamingState 而不是各自 Composable 的 remember 里**:
 * 覆盖必须能在"改结构"后存活(验收第 9 项)。放在**独立于 scheme 的字段**里,
 * 就不存在"UI 忘了同步"的可能 —— 这是规格 §6.3 指定的机制,不是实现细节。
 *
 * @param initialState 初值(上层持有的批次级状态);为 null 时用集合默认结构。
 * @param onStateChange 状态变化上报(上层据此在离开本页后仍保留覆盖)。
 * @param onBack 返回步骤 1 的回调;**为 null 时不显示返回入口**(单独使用/测试场景)。
 * @param onNext 进入步骤 3 的回调;为 null 时不显示推进按钮(单独使用/测试场景)。
 *
 * ## 底栏(用户 2026-09-25 指定)
 *
 * 「下一步、完成之类的按钮都放到底栏的**右侧**,返回、上一步的按钮改到**左侧**。」
 * 左 = [onBack](返回排序),右 = [onNext](下一步:执行计划)。两处都用 `if (… != null)` 守卫,
 * 因为测试直接组合本页时不传回调 —— 不守卫的话底栏会凭空出现并改变既有断言的可视区域。
 */
@Composable
fun NamingPage(
    collection: ImageCollection,
    order: PageOrderState,
    modifier: Modifier = Modifier,
    contentInsets: WindowInsets = pixFoldSafeDrawingInsets(),
    initialState: NamingState? = null,
    onStateChange: (NamingState) -> Unit = {},
    onBack: (() -> Unit)? = null,
    onNext: (() -> Unit)? = null,
    // ---- 集合芯片行(2026-10-19 用户要求「整理图片的步骤2也加上芯片选取」)----
    //
    // 三个参数都给默认值,让既有调用点(38 个测试用例的 `show()`、`ReplacementFieldTest`)
    // 零改动兼容 —— 不传就没有芯片行,行为与改前完全一致。
    //
    // **选中项与步骤 1 共用同一个 `activeId`**(用户 2026-10-19 裁决「共用同一个选中项」):
    // 步骤 2 只有 `onSelectCollection` 上报,由上层改写那个唯一的 activeId,
    // 于是「步骤 2 切了集合 → 回步骤 1 也是新选的」自然成立,不需要任何同步逻辑。
    collections: List<ImageCollection> = emptyList(),
    onSelectCollection: (String) -> Unit = {},
    waterfallExpanded: Boolean? = null,
    onWaterfallExpandedChange: ((Boolean) -> Unit)? = null,
    /** 是否显示顶部标题行；工作台嵌入时顶栏已有图集名，可传 false 节省首屏高度。 */
    showTitle: Boolean = true,
    /** 是否使用紧凑双行预览行（点击单行展开输入框，一次仅展开 1 行）。 */
    compactRows: Boolean = false,
    /** 可选的随列表滚动收起的顶部内容；非 null 时摘要栏与筛选条并入同一滚动流（筛选条吸顶）。 */
    scrollableTopHeader: (@Composable () -> Unit)? = null,
    /** 底栏主按钮文案覆盖；为 null 时沿用工作流 A 默认文案。 */
    nextLabel: String? = null,
    /** 底栏主按钮 testTag 覆盖；默认为 [TAG_TO_PLAN]。 */
    nextTag: String = TAG_TO_PLAN,
    /** 是否显示底部 [PageActionBar]；双栏左栏固定主动作时传 false。 */
    showActionBar: Boolean = true,
    /** 是否显示顶部摘要栏与冲突筛选；双栏左栏承载时传 false。 */
    showInlineSummaryHeader: Boolean = true,
    /** 可选外部受控「仅问题」筛选状态。 */
    externalConflictOnly: Boolean? = null,
    onConflictOnlyChange: ((Boolean) -> Unit)? = null,
    /** 可选外部受控命名规则面板开关。 */
    externalSchemeSheetOpen: Boolean? = null,
    onSchemeSheetOpenChange: ((Boolean) -> Unit)? = null,
) {
    // 状态模式:**本地状态权威,初值取自 initialState,每次变更上报上层**。
    // 不用 `initialState ?: local` —— 那样一旦上层传值,就地编辑就永不显示(实测踩过)。
    //
    // `remember(collection)` 的 key(2026-10-19,与 `SortAndPreviewPage` 同源缺陷):
    // 换工作区 / 刷新后集合变了,旧命名状态的 `overrides` 键是旧集合项的 id,
    // 与新集合完全不匹配 —— 不重播种就会带着一堆指向不存在项的覆盖继续算建议。
    // `ImageCollection` 是 data class,内容相同的重扫结果 equals 相等 ⇒ 不会误重置。
    var state by remember(collection, initialState) {
        mutableStateOf(initialState ?: NamingState(namingSchemeSeedOf(listOf(collection))))
    }
    fun update(next: NamingState) {
        state = next
        onStateChange(next)
    }

    // 唯一求值入口:页序 + **生效结构** + 覆盖 -> 建议(含警告)。
    // 生效结构 = 批次级 scheme,但根目录名默认**跟随当前集合**
    // (用户 2026-09-18 指定);用户改过则以用户的为准(effectiveScheme 内聚该判定)。
    val pageOrder: List<SourceItem> = order.order
    val effective = remember(state, collection) { effectiveScheme(state, collection) }
    val proposals = remember(pageOrder, effective, state.overrides) {
        buildProposals(pageOrder, effective, overrides = state.overrides)
    }
    val plan = remember(proposals) { buildRenamePlan(proposals) }
    val skipped = remember(plan) { plan.count { it.isSkipped } }
    val conflictCount = remember(proposals) { proposals.count { it.hasConflict } }
    val warningOnlyCount = remember(proposals) {
        proposals.count { !it.hasConflict && it.hasWarningOnly }
    }

    var localConflictOnly by remember { mutableStateOf(false) }
    val conflictOnly = externalConflictOnly ?: localConflictOnly
    val setConflictOnly: (Boolean) -> Unit = { next ->
        localConflictOnly = next
        onConflictOnlyChange?.invoke(next)
    }
    var editingItemId by remember(collection.id) { mutableStateOf<String?>(null) }
    val shown = remember(conflictOnly, proposals) {
        if (conflictOnly) proposals.filter { it.warnings.isNotEmpty() } else proposals
    }

    // 命名结构编辑面板的开关(2026-12-07 用户裁决:改为底部上滑面板)。
    // 状态 hoist 在本页而不是面板内部,`rememberSaveable` 扛住进程重建。
    var localSchemeSheetOpen by rememberSaveable { mutableStateOf(false) }
    val schemeSheetOpen = externalSchemeSheetOpen ?: localSchemeSheetOpen
    val setSchemeSheetOpen: (Boolean) -> Unit = { next ->
        localSchemeSheetOpen = next
        onSchemeSheetOpenChange?.invoke(next)
    }

    val listState = rememberLazyListState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(contentInsets)
            .testTag(TAG_NAMING_PAGE),
    ) {
        // ---- 固定区(不随列表滚动):集合芯片 + 标题 + 折叠摘要栏 + 冲突提示 + 汇总 ----

        // 集合芯片行放最上方(与步骤 1 同一位置语义):先选在哪一本上命名,再看这一本的标题。
        // **不在外层判 `collections.size > 1`**:该判据在 [CollectionChipRows] 内部已有,外面再判
        // 一层就是冗余守卫 —— 变异实测把外层改成 `if (true)` 后没有任何断言能红(2026-10-19 M13),
        // 留着只会让后来者以为两层都在承重。
        CollectionChipRows(
            collections = collections,
            activeId = collection.id,
            onSelect = onSelectCollection,
            waterfallExpanded = waterfallExpanded,
            onWaterfallExpandedChange = onWaterfallExpandedChange,
        )

        // 2026-12-06：芯片之下的全部内容（标题/摘要/冲突提示/汇总 + 列表）收进共享的
        // 「有界 + 裁剪」区域（见 BoundedBelowChipsRegion）—— 芯片长到碰底栏时这里被裁掉，
        // 底栏永远留在屏内。
        BoundedBelowChipsRegion {
            val summaryText = namingSummaryLine(effective, proposals.firstOrNull()?.finalName, order.manualCount)
                .map { textOf(it) }
                .joinToString("")
            if (showInlineSummaryHeader && scrollableTopHeader == null) {
                if (showTitle) {
                    Text(
                        // 标题用**清洗后**的名字(`derived.title`),与最终产出的 CBZ 名同源;
                        // 芯片行则用原始目录名(`name`)——那里要能对上文件管理器里的目录(用户 2026-10-19 裁决)。
                        text = pluralStringResource(
                            R.plurals.a_naming_title,
                            pageOrder.size,
                            collection.derived.title,
                            pageOrder.size,
                        ),
                        style = MaterialTheme.typography.titleMediumEmphasized,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                            .testTag(TAG_NAMING_TITLE),
                    )
                }

                SchemeSummaryBar(
                    // 摘要样本取**首个最终名**(含逐项覆盖),与建议表同源,结构上排除不一致。
                    // `namingSummaryLine` 返回领域层的 `List<Msg>`(语言无关),在此现场解析并连接;
                    // 手工调整段**自带段首分隔符**,故连接符用空串(见 `domain_naming_summary_manual`)。
                    // `map` 必须内联:`joinToString` 的 transform 是普通 lambda,里面调不了 @Composable。
                    summary = summaryText,
                    onClick = { setSchemeSheetOpen(true) },
                )

                if (skipped > 0) {
                    // 警示由矢量图标承担(2026-10-05);`padding` 留在外层 `Row` 上,
                    // 使排版位置与改前一致(原来 padding 挂在 `Text` 上)。
                    WarnLine(
                        icon = warnIcon(R.plurals.a_naming_conflicts) ?: R.drawable.ic_warning_triangle,
                        text = pluralStringResource(R.plurals.a_naming_conflicts, skipped, skipped),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                    )
                }

                ProposalSummary(
                    total = proposals.size,
                    conflictCount = conflictCount,
                    warningOnlyCount = warningOnlyCount,
                    conflictOnly = conflictOnly,
                    onConflictOnlyChange = setConflictOnly,
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }

            // ---- 唯一滚动容器:展开态的编辑器(可达) + 建议行 ----
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .testTag(TAG_PROPOSAL_LIST),
                contentPadding = PaddingValues(vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
            ) {
                if (scrollableTopHeader != null) {
                    item(key = "workbench-top-header") {
                        scrollableTopHeader()
                    }
                    if (showTitle) {
                        item(key = "naming-title") {
                            Text(
                                text = pluralStringResource(
                                    R.plurals.a_naming_title,
                                    pageOrder.size,
                                    collection.derived.title,
                                    pageOrder.size,
                                ),
                                style = MaterialTheme.typography.titleMediumEmphasized,
                                color = MaterialTheme.colorScheme.onBackground,
                                modifier = Modifier
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                                    .testTag(TAG_NAMING_TITLE),
                            )
                        }
                    }
                    item(key = "scheme-bar") {
                        SchemeSummaryBar(
                            summary = summaryText,
                            onClick = { setSchemeSheetOpen(true) },
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                    if (skipped > 0) {
                        item(key = "skipped-warn") {
                            WarnLine(
                                icon = warnIcon(R.plurals.a_naming_conflicts) ?: R.drawable.ic_warning_triangle,
                                text = pluralStringResource(R.plurals.a_naming_conflicts, skipped, skipped),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                            )
                        }
                    }
                    stickyHeader(key = "proposal-summary") {
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                ProposalSummary(
                                    total = proposals.size,
                                    conflictCount = conflictCount,
                                    warningOnlyCount = warningOnlyCount,
                                    conflictOnly = conflictOnly,
                                    onConflictOnlyChange = setConflictOnly,
                                )
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            }
                        }
                    }
                }

                if (shown.isEmpty()) {
                    item(key = "empty") {
                        Text(
                            text = stringResource(
                                if (conflictOnly) {
                                    R.string.a_naming_empty_issues
                                } else {
                                    R.string.a_naming_empty_images
                                },
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                        )
                    }
                }

                itemsIndexed(
                    items = shown,
                    key = { _, it -> it.image.id },
                    contentType = { _, _ -> "proposal" },
                ) { index, proposal ->
                    ProposalRow(
                        proposal = proposal,
                        overrideText = state.overrides[proposal.image.id],
                        onOverride = { id, name -> update(setOverride(state, id, name)) },
                        onResetOverride = { id -> update(clearOverride(state, id)) },
                        index = index,
                        count = shown.size,
                        compact = compactRows,
                        expandedForEdit = !compactRows || editingItemId == proposal.image.id,
                        onToggleEdit = if (compactRows) {
                            {
                                editingItemId = if (editingItemId == proposal.image.id) {
                                    null
                                } else {
                                    proposal.image.id
                                }
                            }
                        } else {
                            null
                        },
                    )
                }
            }
        } // BoundedBelowChipsRegion

        // 底栏:左 = 返回排序,右 = 下一步:执行计划(用户 2026-09-25 指定)。
        // 任一回调为 null 时不渲染底栏 —— 测试直接组合本页,底栏凭空出现会改变可视区域。
        if (showActionBar && (onBack != null || onNext != null)) {
            val back = onBack
            val next = onNext
            // 要进 semantics{},故先在组合上下文里解析
            val backCd = stringResource(R.string.a_naming_back_cd)
            val resolvedNextLabel = nextLabel ?: stringResource(R.string.a_naming_next)
            val nextCd = nextLabel ?: stringResource(R.string.a_naming_next_cd)
            PageActionBar(
                leading = {
                    if (back != null) {
                        FilledTonalButton(
                            onClick = back,
                            shapes = ButtonDefaults.shapes(),
                            contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
                            modifier = Modifier
                                .testTag(TAG_STEP_BACK)
                                .semantics { contentDescription = backCd },
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_arrow_back),
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.a_naming_back))
                        }
                    }
                },
                trailing = {
                    if (next != null) {
                        Button(
                            onClick = next,
                            shapes = ButtonDefaults.shapes(),
                            modifier = Modifier
                                .testTag(nextTag)
                                .semantics { contentDescription = nextCd },
                        ) { Text(resolvedNextLabel) }
                    }
                },
            )
        }
    }

    // 命名结构编辑面板(底部上滑;改动即时生效,下拉/点外部收回)。
    if (schemeSheetOpen) {
        BottomUpSheet(onDismissRequest = { setSchemeSheetOpen(false) }) {
            SchemeEditor(
                state = state,
                effective = effective,
                onChange = { update(it) },
            )
        }
    }
}
