package com.cyanix.pixfold.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cyanix.pixfold.R
import com.cyanix.pixfold.data.task.PackTaskRequest
import com.cyanix.pixfold.data.task.PagePhase
import com.cyanix.pixfold.domain.comic.includedVolumes
import com.cyanix.pixfold.domain.comic.previewOf
import com.cyanix.pixfold.domain.comic.normalizeCbzFileName
import com.cyanix.pixfold.domain.library.LibraryState
import com.cyanix.pixfold.domain.library.selectVolume
import com.cyanix.pixfold.domain.model.ComicVolume
import com.cyanix.pixfold.domain.model.LangChoice
import com.cyanix.pixfold.domain.plan.ConfirmFlowState
import com.cyanix.pixfold.domain.plan.OutputConflictPolicy
import com.cyanix.pixfold.domain.plan.SourcePolicy
import com.cyanix.pixfold.domain.plan.VolumePackPlan
import com.cyanix.pixfold.domain.plan.buildPackagePlans
import com.cyanix.pixfold.domain.plan.effectiveDangerActions
import com.cyanix.pixfold.domain.plan.planCountsOf
import com.cyanix.pixfold.domain.task.CancellationToken
import com.cyanix.pixfold.domain.task.TaskProgress
import com.cyanix.pixfold.ui.task.withCancellationToken
import com.cyanix.pixfold.ui.components.PackProgressDialog
import com.cyanix.pixfold.ui.components.PageActionBar
import com.cyanix.pixfold.ui.components.PixFoldEmptyState
import com.cyanix.pixfold.ui.components.PixFoldSectionCard
import com.cyanix.pixfold.ui.components.PixFoldSegmentedItem
import com.cyanix.pixfold.ui.components.PixFoldStatusPill
import com.cyanix.pixfold.ui.components.VolumeChipRow
import com.cyanix.pixfold.ui.plan.ConfirmDialog
import com.cyanix.pixfold.ui.plan.PlanHeader
import com.cyanix.pixfold.ui.plan.PlanRow
import com.cyanix.pixfold.ui.plan.TAG_PLAN_CONFIRM
import com.cyanix.pixfold.ui.text.WarnLine
import com.cyanix.pixfold.ui.text.textOf
import com.cyanix.pixfold.ui.text.warnIcon
import com.cyanix.pixfold.ui.theme.pixFoldSurfaceBorder
import com.cyanix.pixfold.ui.theme.pixFoldSafeDrawingInsets

const val TAG_PACK_PAGE = "pack-page"
const val TAG_PACK_LIST = "pack-list"
const val TAG_XML_PREVIEW = "pack-xml-preview"
const val TAG_PAGE_PREVIEW = "pack-page-preview"
const val TAG_PAGE_PREVIEW_COUNT = "pack-page-preview-count"
const val TAG_PACK_VOLUME_SELECTOR = "pack-volume-selector"
const val TAG_PACK_PENDING = "pack-pending-issues"
const val TAG_PACK_EXCLUDED = "pack-excluded"
const val TAG_PACK_INCLUDED_COUNT = "pack-included-count"

/**
 * 步骤 3 的空工作区态（没有任何卷可打包）。
 *
 * 与 `MetadataPage` 的 `TAG_META_EMPTY` 分开：两页的空态文案不同（「没有可编辑的卷」
 * vs 「没有可打包的卷」），共用一个 tag 会让测试无法区分是不是渲染了**错误的**那一页。
 */
const val TAG_PACK_EMPTY = "pack-empty"

/** 执行被阻断/故障时的错误横条（D2b）。 */
const val TAG_PACK_EXECUTION_ERROR = "pack-execution-error"

/** 页码预览第 i 行。 */
fun packPageRowTag(index: Int) = "pack-page-row-$index"

/** 步骤 3 的卷切换 chip。 */
fun packVolumeChipTag(id: String) = "pack-volume-chip-$id"

/** 「全部 N 卷」入口(2026-10-23 起是原地展开,不再是 sheet 打开器)。 */
const val TAG_PACK_VOLUME_ALL = "pack-volume-all"

/**
 * 工作流 B · 步骤 3:预览(验收第 14 项:**ComicInfo.xml 预览与页码列表预览一致**)。
 *
 * **一致性靠结构保证,不靠 UI 小心同步**:XML 与页码来自**同一次** [previewOf] 求值
 * (页序 → 重编号 → XML),不存在"两处各算一份、结果不一致"的可能。
 * 本页是纯展示 + 切卷,不持有自己的状态副本(切卷把新状态上报上层),
 * 因此也不会出现"预览与当前设置不一致"的陈旧副本。
 *
 * P6(验收 15–17)起,本页在预览之下承载**执行计划**:
 * 冲突策略 / 源目录策略 / 危险动作开关 + 操作清单( describe() 契约) + 两次确认 + 执行。
 * 预览仍由 [previewOf] 驱动,与计划**同源**(同一份页序快照),不会互相矛盾。
 */
/**
 * 前台服务打包入队描述符（供图集工作台与书架批量打包复用 `PackTaskService`）。
 */
data class ForegroundPackLauncher(
    val treeUri: String,
    val rootDisplayName: String,
    val workspaceName: String,
    val ownerTag: String,
    val enqueue: (PackTaskRequest) -> Boolean,
)

/** 进程内打包执行时的实时双层进度快照（含页级进度、阶段与卷名）。 */
data class PackLiveProgress(
    val progress: TaskProgress,
    val pageDone: Int? = null,
    val pageTotal: Int? = null,
    val pagePhase: PagePhase = PagePhase.Writing,
    val volumeLabel: String? = null,
)

/**
 * 统一的进程内打包执行包装器：预先发射 `0 / total`，并转发卷级、探测页级与写入页级回调。
 */
internal suspend fun executePackWithLiveProgress(
    executor: PackExecutorPort,
    plans: List<VolumePackPlan>,
    token: CancellationToken,
    shouldEmit: () -> Boolean = { true },
    onLiveProgress: (PackLiveProgress?) -> Unit,
): PackUiOutcome {
    fun labelOf(index: Int): String? =
        plans.getOrNull(index)?.let { it.volume.dirPath.ifEmpty { it.outputDisplay } }

    val lock = Any()
    var current = PackLiveProgress(
        progress = TaskProgress(total = plans.size),
        pageDone = null,
        pageTotal = plans.firstOrNull()?.pageCount?.takeIf { it > 0 },
        pagePhase = PagePhase.Checking,
        volumeLabel = labelOf(0),
    )
    if (shouldEmit()) onLiveProgress(current)
    return withCancellationToken(token) {
        executor.execute(
            plans = plans,
            token = token,
            onProgress = { p ->
                val snapshot = synchronized(lock) {
                    current = PackLiveProgress(
                        progress = p,
                        pageDone = null,
                        pageTotal = plans.getOrNull(p.processed)?.pageCount?.takeIf { it > 0 },
                        pagePhase = PagePhase.Checking,
                        volumeLabel = labelOf(p.processed),
                    )
                    current
                }
                if (shouldEmit()) onLiveProgress(snapshot)
            },
            onPageChecked = { volIdx, checked, total ->
                val snapshot = synchronized(lock) {
                    current = current.copy(
                        pageDone = checked,
                        pageTotal = total,
                        pagePhase = PagePhase.Checking,
                        volumeLabel = labelOf(volIdx) ?: current.volumeLabel,
                    )
                    current
                }
                if (shouldEmit()) onLiveProgress(snapshot)
            },
            onPageWritten = { volIdx, done, total ->
                val snapshot = synchronized(lock) {
                    current = current.copy(
                        pageDone = done,
                        pageTotal = total,
                        pagePhase = PagePhase.Writing,
                        volumeLabel = labelOf(volIdx) ?: current.volumeLabel,
                    )
                    current
                }
                if (shouldEmit()) onLiveProgress(snapshot)
            },
        )
    }
}

@Composable
fun PackPreviewPage(
    libraryState: LibraryState,
    onLibraryChange: (LibraryState) -> Unit,
    modifier: Modifier = Modifier,
    contentInsets: WindowInsets = pixFoldSafeDrawingInsets(),
    conflictPolicy: OutputConflictPolicy = OutputConflictPolicy.Rename,
    sourcePolicy: SourcePolicy = SourcePolicy.Keep,
    cleanEmptyDirs: Boolean = false,
    onConflictPolicyChange: (OutputConflictPolicy) -> Unit = {},
    onSourcePolicyChange: (SourcePolicy) -> Unit = {},
    onCleanEmptyDirsChange: (Boolean) -> Unit = {},
    confirmFlow: ConfirmFlowState = ConfirmFlowState(),
    onStartConfirm: () -> Unit = {},
    onConfirmStep: () -> Unit = {},
    onCancelConfirm: () -> Unit = {},
    onExecute: () -> Unit = {},
       showPlanSection: Boolean = false,
       onBack: (() -> Unit)? = null,
       /** 卷芯片瀑布流展开态（与元数据页共享，见 `LibrarySteps`）。 */
       waterfallExpanded: Boolean? = null,
       onWaterfallExpandedChange: ((Boolean) -> Unit)? = null,
    /**
     * 是否正在真实执行（D2b）。
     *
     * `true` 时底部按钮变成「取消」、上方显示进度条 —— 用户必须在长任务里有**两件事**：
     * 知道还要多久（进度）、以及能中途叫停（取消）。只给进度不给取消，在 30 卷
     * × 每卷 20 页的规模下就是「关掉应用才能停」。
     *
     * 刻意不做成「根据 executor 是否为空自动推断」：测试里可以注入执行器但只想看
     * 静态布局，两种需求要能分开表达。
     */
    executing: Boolean = false,
    /**
     * 是否由本页内置渲染 [PackProgressDialog]。
     *
     * 默认 `true`（进程内执行与直接组合本页的测试均保持原行为）；
     * 前台服务路径由外层独立小组件收集逐页进度并渲染弹窗时传 `false`，避免双弹窗。
     */
    showProgressDialog: Boolean = true,
    /**
     * 打包进度（D2b）。`null` = 未开始或无进度可报。
     *
     * 类型用领域层已算好的 [TaskProgress] 而不是「已完成/总数」两个 Int：分段进度条
     * 需要 `fraction`，而 `fraction` 在空任务时返回 1f（不是 NaN），这个边界已经在
     * 领域层单测里钉住了，UI 侧不该再算一遍。
     */
    progress: TaskProgress? = null,
    /**
     * 进度按需读取提供者：传入时仅在弹窗叶节点内读取，避免高频进度刷新重组整页预览。
     */
    progressProvider: (() -> TaskProgress?)? = null,
    /**
     * 进程内打包实时双层进度提供者（优先于 [progressProvider] / [progress] / [pageDone] / [pageTotal] / [volumeLabel]）。
     */
    liveProgressProvider: (() -> PackLiveProgress?)? = null,
    /**
     * 当前卷已写页数（双层圆环**外环**）。`null` = 还不知道 —— 外环画不确定态。
     *
     * 为什么需要它：一卷 1600 页时，只有卷进度会让内圈从 0 直接跳到 100%，
     * 看起来像卡死。页级进度只在**当前卷**内有意义，故与 [progress] 分开传。
     */
    pageDone: Int? = null,
    /** 当前卷总页数；与 [pageDone] 同时为 `null` 时外环不画百分比。 */
    pageTotal: Int? = null,
    /** 弹窗底部显示的卷名（正在写哪一卷）。`null` = 不显示。 */
    volumeLabel: String? = null,
    /** 用户要求中止执行。仅在 [executing] 为 true 时有意义。 */
    onCancelExecution: () -> Unit = {},
    /**
     * 取消已发出、任务正在收尾（D2b）。
     *
     * 它会禁用「取消」按钮**但不隐藏它**：任务不是在收到信号的那一毫秒就停，
     * 当前这一卷要写完（否则磁盘上会留下半个 CBZ）。这段时间里用户需要看到
     * 「我已经按过了」的反馈，否则会连点，而连点会让上层重复发取消信号。
     */
    cancelling: Boolean = false,
    /**
     * 执行被阻断/故障的一句话说明（D2b）。`null` = 无故障。
     *
     * 与 `ExecutionReportPage` 的报告是**两种东西**：报告说「哪些卷成功了」，
     * 这里说「这次压根没跑起来」。前者是终局，后者是错误态 —— 混进报告里
     * 会让用户以为部分卷已经写出来了。
     */
    executionError: String? = null,
    /**
     * 计划页预检结论（D4b）。`null` = 还没算出来（进入步骤 3 的那一刻起算）。
     *
     * 为什么必须在**计划页**显示而不是等「执行」时才说：这三类告知项
     * （空间临界 / 估算只是下界 / 需要 Zip64）都是「让用户决定还打不打」的信息。
     * 等按下执行再说，用户要么已经删了源文件、要么已经等了半小时。
     *
     * 与 [executionError] 的区别：那个是「已经按了执行、结果没跑起来」，
     * 这个是「还没按，先告诉你风险」。两者可以同时为 null。
     */
    pagePreflight: PackUiPreflight? = null,
    /** 是否显示顶部卷切换芯片行；图集工作台单卷嵌入时传 false。 */
    showVolumeSelector: Boolean = true,
    /** 是否显示内置 [PackHeader] 卡片；工作台嵌入合并摘要卡时传 false。 */
    showHeader: Boolean = true,
    /** 是否显示底部 [PageActionBar]；双栏左栏固定主动作时传 false。 */
    showActionBar: Boolean = true,
    /** 是否在右栏底部内联渲染 [PackPreflightPanel] 与 [executionError]；双栏移至左栏时传 false。 */
    showPreflightAndError: Boolean = true,
    /** 可选的随列表滚动收起的顶部内容。 */
    topHeaderContent: (@Composable () -> Unit)? = null,
    /** 底部确认按钮是否可点（批量打包读取归档页列表期间传 false，防止写出空 CBZ）。 */
    confirmEnabled: Boolean = true,
) {
    LocalRecompositionObserver.current?.let { observe ->
        SideEffect { observe("PackPreviewPage") }
    }
    // 空工作区必须**先于**任何 `activeVolume` 读取判定（2026-10-19）。
    // 真实 SAF 扫描可能一卷都不产生（目录里没有图片，或图片全散在根目录 ——
    // 按「每个直接含图片的目录 = 一个集合」的规则，根目录本身不构成卷）。
    // 此时 `LibraryState.activeVolume` 落到 `volumes.first()`，
    // 直接抛 `NoSuchElementException: List is empty.`，整页崩在组合期。
    // 步骤 2（`MetadataPage`）已有同样的防护；本页是同一缺陷的第二个落点。
    if (libraryState.volumes.isEmpty()) {
        PackEmptyState(
            modifier = modifier,
            contentInsets = contentInsets,
            onBack = onBack,
        )
        return
    }

    val volume = libraryState.activeVolume
    val preview = remember(volume) { previewOf(volume) }
    val includedCount = remember(libraryState.volumes) { includedVolumes(libraryState.volumes).size }
    val plans = remember(showPlanSection, libraryState.volumes, conflictPolicy, sourcePolicy) {
        if (showPlanSection) {
            buildPackagePlans(
                libraryState.volumes,
                conflictPolicy = conflictPolicy,
                sourcePolicy = sourcePolicy,
            )
        } else {
            emptyList()
        }
    }
    val dangers = remember(plans, cleanEmptyDirs) {
        if (plans.isEmpty()) emptySet() else effectiveDangerActions(plans, cleanEmptyDirs)
    }
    val dangersList = remember(dangers) { dangers.toList() }
    val planCounts = remember(plans) { planCountsOf(plans) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(contentInsets)
            .testTag(TAG_PACK_PAGE),
    ) {
        // 2026-09-25 真机实测:原为 `Row + horizontalScroll`,5 卷时第 4、5 卷芯片落在
        // 视口外 ⇒ 改 FlowRow 换行。2026-10-18:该行在 `LazyColumn` 之外且不设个数上限,
        // 卷一多就把下方预览挤到不可达(步骤 2 同源,40 卷实测已证)⇒ 改用全站共用的
        // `VolumeChipRow`。2026-10-23 起判据从「常驻 5 个」改为「收起态最多 3 行芯片」
        // (`CHIP_COLLAPSE_LINES`),溢出时给「全部 N 卷」虚线芯片原地展开。
        // 芯片标签保留本页特有语义:未勾选的卷要标出来,否则用户会误以为它也会被打包。
        if (showVolumeSelector) {
            VolumeChipRow(
                volumes = libraryState.volumes,
                activeId = volume.id,
                onSelect = { onLibraryChange(selectVolume(libraryState, it)) },
                selectorTag = TAG_PACK_VOLUME_SELECTOR,
                chipTag = ::packVolumeChipTag,
                allEntryTag = TAG_PACK_VOLUME_ALL,
                chipDescription = { id -> stringResource(R.string.pack_volume_chip_cd, id) },
                chipLabel = { v -> v.title.ifEmpty { v.id } },
                chipSuffix = { v ->
                    // 「未勾选」是固定短标记,单独走后缀:它不该被名称的长度上限截掉。
                    if (v.included) "" else stringResource(R.string.pack_volume_suffix_excluded)
                },
                waterfallExpanded = waterfallExpanded,
                onWaterfallExpandedChange = onWaterfallExpandedChange,
            )
        }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) {
            val fontScale = LocalDensity.current.fontScale
            val pageGridColumns = when {
                maxWidth >= 680.dp -> 2
                maxWidth >= 520.dp && fontScale <= 1.15f -> 2
                else -> 1
            }
            val badgeMinWidth = when {
                preview.pages.size >= 1000 -> 40.dp
                preview.pages.size >= 100 -> 34.dp
                preview.pages.size >= 10 -> 28.dp
                else -> 24.dp
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag(TAG_PACK_LIST),
                contentPadding = PaddingValues(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
            ) {
            if (topHeaderContent != null) {
                item(key = "top-header") {
                    topHeaderContent()
                }
            }
            if (showHeader) {
                item(key = "header") {
                    PackHeader(
                        volume = volume,
                        includedCount = includedCount,
                        totalCount = libraryState.volumes.size,
                    )
                }
            }

            // ---- ComicInfo.xml 预览 ----
            item(key = "xml") {
                val colorScheme = MaterialTheme.colorScheme
                val highlightedXml = remember(preview.xml, colorScheme) {
                    highlightComicInfoXml(preview.xml, colorScheme)
                }
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    shape = MaterialTheme.shapes.largeIncreased,
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    border = pixFoldSurfaceBorder(),
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_code),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = stringResource(R.string.pack_xml_title),
                                style = MaterialTheme.typography.labelMedium,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                border = pixFoldSurfaceBorder(),
                            ) {
                                Text(
                                    text = "UTF-8",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = FontFamily.Monospace,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                )
                            }
                        }
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                        )
                        Text(
                            text = highlightedXml,
                            style = MaterialTheme.typography.bodySmall.copy(
                                // 等宽字体:XML 的缩进与对齐才有意义
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                lineHeight = 16.sp,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                                .testTag(TAG_XML_PREVIEW),
                        )
                    }
                }
            }

            // ---- 页码列表预览 ----
            item(key = "page-header") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = pluralStringResource(R.plurals.pack_page_header, preview.pages.size, preview.pages.size),
                        style = MaterialTheme.typography.titleSmallEmphasized,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.testTag(TAG_PAGE_PREVIEW_COUNT),
                    )
                    Text(
                        text = stringResource(R.string.pack_page_hint),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag(TAG_PAGE_PREVIEW),
                    )
                    if (!preview.consistent) {
                        // pageIssues 是领域层的 `List<Msg>` —— 逐条解析后在**这里**拼接,
                        // 连接符也是资源(中英标点不同)。`map` 必须内联:`joinToString` 的
                        // transform 是普通 lambda,里面调不了 @Composable。
                        val issueSeparator = stringResource(R.string.pack_page_issue_separator)
                        val issues = preview.pageIssues.map { textOf(it) }.joinToString(issueSeparator)
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.errorContainer,
                            border = pixFoldSurfaceBorder(),
                        ) {
                            WarnLine(
                                icon = warnIcon(R.string.pack_page_issues) ?: R.drawable.ic_warning_triangle,
                                text = stringResource(R.string.pack_page_issues, issues),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            )
                        }
                    }
                    if (pageGridColumns == 1) {
                        PagePreviewColumnHeader(
                            badgeMinWidth = badgeMinWidth,
                            cellHorizontalPadding = 12.dp,
                            dividerHorizontalPadding = 8.dp,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            PagePreviewColumnHeader(
                                badgeMinWidth = badgeMinWidth,
                                cellHorizontalPadding = 10.dp,
                                dividerHorizontalPadding = 6.dp,
                                modifier = Modifier.weight(1f),
                            )
                            if (preview.pages.size > 1) {
                                PagePreviewColumnHeader(
                                    badgeMinWidth = badgeMinWidth,
                                    cellHorizontalPadding = 10.dp,
                                    dividerHorizontalPadding = 6.dp,
                                    modifier = Modifier.weight(1f),
                                )
                            } else {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }

            val pageCount = preview.pages.size
            if (pageGridColumns == 1) {
                itemsIndexed(
                    items = preview.pages,
                    key = { _, page -> "page-${page.item.id}" },
                    contentType = { _, _ -> "page" },
                ) { i, page ->
                    PagePreviewRowCard(
                        pageIndex = i,
                        rowIndex = i,
                        rowCount = pageCount,
                        originalFileName = page.item.fileName,
                        newFileName = page.fileName,
                        isManual = volume.pageOrder.isManual(page.item.id),
                        badgeMinWidth = badgeMinWidth,
                        cellHorizontalPadding = 12.dp,
                        dividerHorizontalPadding = 8.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp),
                    )
                }
            } else {
                val rowCount = (pageCount + 1) / 2
                items(
                    count = rowCount,
                    key = { r -> "page-pair-${preview.pages[r * 2].item.id}" },
                    contentType = { "page-pair" },
                ) { r ->
                    val leftIdx = r * 2
                    val leftPage = preview.pages[leftIdx]
                    val rightIdx = leftIdx + 1
                    val rightPage = preview.pages.getOrNull(rightIdx)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        PagePreviewRowCard(
                            pageIndex = leftIdx,
                            rowIndex = r,
                            rowCount = rowCount,
                            originalFileName = leftPage.item.fileName,
                            newFileName = leftPage.fileName,
                            isManual = volume.pageOrder.isManual(leftPage.item.id),
                            badgeMinWidth = badgeMinWidth,
                            cellHorizontalPadding = 10.dp,
                            dividerHorizontalPadding = 6.dp,
                            modifier = Modifier.weight(1f),
                        )
                        if (rightPage != null) {
                            PagePreviewRowCard(
                                pageIndex = rightIdx,
                                rowIndex = r,
                                rowCount = rowCount,
                                originalFileName = rightPage.item.fileName,
                                newFileName = rightPage.fileName,
                                isManual = volume.pageOrder.isManual(rightPage.item.id),
                                badgeMinWidth = badgeMinWidth,
                                cellHorizontalPadding = 10.dp,
                                dividerHorizontalPadding = 6.dp,
                                modifier = Modifier.weight(1f),
                            )
                        } else {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }

            // ---- P6:执行计划(仅当前卷? 不 —— 计划覆盖全部 included 卷) ----
            if (showPlanSection) {
                item(key = "plan-header", contentType = "plan-header") {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        PixFoldSectionCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            contentPadding = PaddingValues(14.dp),
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.pack_plan_title),
                                    style = MaterialTheme.typography.titleMediumEmphasized,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )

                                // ---- 策略选择(默认 Rename / Keep) ----
                                Text(
                                    text = stringResource(R.string.pack_conflict_policy_title),
                                    style = MaterialTheme.typography.labelMediumEmphasized,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                // 2026-09-25:改 FlowRow(同源缺陷,与卷芯片行一并处理)
                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    OutputConflictPolicy.entries.forEach { p ->
                                        FilterChip(
                                            selected = conflictPolicy == p,
                                            onClick = { onConflictPolicyChange(p) },
                                            label = { Text(textOf(p.textKey)) },
                                            modifier = Modifier.testTag("policy-conflict-" + p.name),
                                        )
                                    }
                                }
                                Text(
                                    text = stringResource(R.string.pack_source_policy_title),
                                    style = MaterialTheme.typography.labelMediumEmphasized,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(top = 2.dp),
                                )
                                // 2026-09-25:改 FlowRow(同源缺陷)
                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    SourcePolicy.entries.forEach { p ->
                                        FilterChip(
                                            selected = sourcePolicy == p,
                                            onClick = { onSourcePolicyChange(p) },
                                            label = { Text(textOf(p.textKey)) },
                                            modifier = Modifier.testTag("policy-source-" + p.name),
                                        )
                                    }
                                }
                                FilterChip(
                                    selected = cleanEmptyDirs,
                                    onClick = { onCleanEmptyDirsChange(!cleanEmptyDirs) },
                                    label = {
                                        Text(
                                            stringResource(
                                                if (cleanEmptyDirs) {
                                                    R.string.pack_clean_empty_on
                                                } else {
                                                    R.string.pack_clean_empty_off
                                                },
                                            ),
                                        )
                                    },
                                    modifier = Modifier.testTag(TAG_CLEAN_EMPTY_TOGGLE),
                                )
                                if (sourcePolicy == SourcePolicy.Delete) {
                                    Surface(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = MaterialTheme.shapes.medium,
                                        color = MaterialTheme.colorScheme.errorContainer,
                                        border = pixFoldSurfaceBorder(),
                                    ) {
                                        WarnLine(
                                            icon = warnIcon(R.string.pack_delete_warning) ?: R.drawable.ic_warning_triangle,
                                            text = stringResource(R.string.pack_delete_warning),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onErrorContainer,
                                            modifier = Modifier
                                                .padding(horizontal = 10.dp, vertical = 6.dp)
                                                .testTag(TAG_DELETE_WARNING),
                                        )
                                    }
                                }
                            }
                        }

                        PlanHeader(counts = planCounts, dangers = dangersList)
                    }
                }

                itemsIndexed(
                    items = plans,
                    key = { _, plan -> "plan-row-${plan.volume.id}" },
                    contentType = { _, _ -> "plan-row" },
                ) { i, plan ->
                    PlanRow(plan, i, count = plans.size)
                }
            }
        }
        }

        // 计划页预检（D4b）:**按下执行之前**就该看到的结论。
        // 放在 executionError 之前 —— 预检是「还不知道会怎样」，故障是「已经怎样了」。
        if (showPreflightAndError && pagePreflight != null) {
            PackPreflightPanel(pagePreflight)
        }

        // 执行故障横条:必须是**错误色**而不是普通的提示色 —— 它是「这次什么都没写成」,
        // 不是「有个小提醒」。放在底栏正上方,因为用户的视线在按钮附近。
        if (showPreflightAndError && executionError != null) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.errorContainer,
                border = pixFoldSurfaceBorder(),
            ) {
                WarnLine(
                    icon = warnIcon(R.string.pack_error_space) ?: R.drawable.ic_warning_triangle,
                    text = executionError,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .testTag(TAG_PACK_EXECUTION_ERROR),
                )
            }
        }

        // 底栏:左 = 返回上一步,右 = 确认打包(用户 2026-09-25 指定)。
        if (showActionBar && showPlanSection && executing) {
            Spacer(Modifier.height(72.dp))
        } else if (showActionBar && showPlanSection) {
            val back = onBack
            val backCd = stringResource(R.string.b_step_back_cd)
            val confirmCd = stringResource(R.string.pack_confirm_cd)
            PageActionBar(
                leading = {
                    if (back != null) {
                        FilledTonalButton(
                            onClick = back,
                            shapes = ButtonDefaults.shapes(),
                            contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
                            modifier = Modifier
                                .testTag(TAG_B_STEP_BACK)
                                .semantics { contentDescription = backCd },
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_arrow_back),
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.b_step_back))
                        }
                    }
                },
                trailing = {
                    Button(
                        onClick = onStartConfirm,
                        enabled = confirmEnabled,
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier
                            .testTag(TAG_PLAN_CONFIRM)
                            .semantics { contentDescription = confirmCd },
                    ) { Text(stringResource(R.string.pack_confirm)) }
                },
            )
        }
    }

    // 打包进度弹窗（D2b / 2026-10-20 用户裁决「弹窗双层圆圈 + 背景高斯模糊」）。
    // 与确认框同层：独立窗口，放进滚动容器会被裁切。
    if (showPlanSection && executing && showProgressDialog) {
        PackProgressDialogHost(
            progress = progress,
            progressProvider = progressProvider,
            liveProgressProvider = liveProgressProvider,
            pageDone = pageDone,
            pageTotal = pageTotal,
            onCancel = onCancelExecution,
            cancelling = cancelling,
            volumeLabel = volumeLabel,
        )
    }

    // 确认对话框:严格按领域层给出的序列推进(通用 → 危险)。
    // 必须在 Column **之外**:弹窗是独立窗口层,放进滚动容器会被裁切。
    val step = confirmFlow.currentStep
    if (step != null) {
        ConfirmDialog(
            step = step,
            stepIndex = confirmFlow.stepIndex,
            totalSteps = confirmFlow.totalSteps,
            onConfirm = onConfirmStep,
            onCancel = onCancelConfirm,
        )
    }
}

@Composable
private fun PackProgressDialogHost(
    progress: TaskProgress?,
    progressProvider: (() -> TaskProgress?)?,
    liveProgressProvider: (() -> PackLiveProgress?)?,
    pageDone: Int?,
    pageTotal: Int?,
    onCancel: () -> Unit,
    cancelling: Boolean,
    volumeLabel: String?,
) {
    val live = liveProgressProvider?.invoke()
    val currentProgress = live?.progress ?: progressProvider?.invoke() ?: progress ?: TaskProgress(total = 0)
    PackProgressDialog(
        progress = currentProgress,
        pageDone = live?.pageDone ?: pageDone,
        pageTotal = live?.pageTotal ?: pageTotal,
        onCancel = onCancel,
        cancelling = cancelling,
        volumeLabel = live?.volumeLabel ?: volumeLabel,
        pagePhase = live?.pagePhase ?: PagePhase.Writing,
    )
}

/** 「清理空目录」开关(默认关闭;勾选后仍需在确认对话框中再次确认)。 */
const val TAG_CLEAN_EMPTY_TOGGLE = "pack-clean-empty-toggle"

/** 选择删除源目录时的红色警告。 */
const val TAG_DELETE_WARNING = "pack-delete-warning"

@Composable
private fun PackHeader(volume: ComicVolume, includedCount: Int, totalCount: Int) {
    val outputText = stringResource(
        R.string.pack_output,
        "${volume.outputDir}/${normalizeCbzFileName(volume.cbzFileName)}",
    ) +
        if (volume.outputExists) stringResource(R.string.pack_output_exists) else ""
    val languageText = stringResource(R.string.pack_language_iso, langLabel(volume))
    val includedText = pluralStringResource(R.plurals.pack_included_count, includedCount, includedCount, totalCount) +
        if (includedCount < totalCount) stringResource(R.string.pack_included_count_hint) else ""
    // pendingIssues 是领域 `List<Msg>` —— 逐条解析后拼接(`map` 内联,理由同页码问题行)。
    val issuesText = volume.pendingIssues.map { textOf(it) }.joinToString(" / ")

    PixFoldSectionCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        contentPadding = PaddingValues(14.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = volume.dirPath,
                style = MaterialTheme.typography.titleMediumEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = outputText,
                style = MaterialTheme.typography.bodySmall,
                color = if (volume.outputExists) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                PixFoldStatusPill(
                    text = includedText,
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.testTag(TAG_PACK_INCLUDED_COUNT),
                )
                PixFoldStatusPill(
                    text = languageText,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    border = pixFoldSurfaceBorder(),
                )
            }
            if (!volume.included) {
                // 未勾选 = 本次不打包。必须显式说明,否则"能看到预览"会被当成"会被打包"。
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.errorContainer,
                    border = pixFoldSurfaceBorder(),
                ) {
                    WarnLine(
                        icon = warnIcon(R.string.pack_excluded_warning) ?: R.drawable.ic_warning_triangle,
                        text = stringResource(R.string.pack_excluded_warning),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                            .testTag(TAG_PACK_EXCLUDED),
                    )
                }
            }
            if (volume.pendingIssues.isNotEmpty()) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    border = pixFoldSurfaceBorder(),
                ) {
                    Text(
                        text = stringResource(R.string.meta_pending_prefix) + issuesText,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                            .testTag(TAG_PACK_PENDING),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PackEmptyState(
    modifier: Modifier,
    contentInsets: WindowInsets,
    onBack: (() -> Unit)?,
) {
    val raw = stringResource(R.string.b_pack_empty)
    val title = raw.substringBefore('\n')
    val subtitle = raw.substringAfter('\n', "")
    Column(
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(contentInsets)
            .testTag(TAG_PACK_PAGE),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentAlignment = Alignment.Center,
        ) {
            PixFoldEmptyState(
                polygon = MaterialShapes.Cookie7Sided,
                iconRes = R.drawable.ic_folder_open,
                title = title,
                subtitle = subtitle,
                modifier = Modifier.testTag(TAG_PACK_EMPTY),
            )
        }

        if (onBack != null) {
            val backCd = stringResource(R.string.b_step_back_cd)
            PageActionBar(
                leading = {
                    FilledTonalButton(
                        onClick = onBack,
                        shapes = ButtonDefaults.shapes(),
                        contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
                        modifier = Modifier
                            .testTag(TAG_B_STEP_BACK)
                            .semantics { contentDescription = backCd },
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_arrow_back),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.b_step_back))
                    }
                },
            )
        }
    }
}

/**
 * LanguageISO 的实际取值说明(不写入时给出"为什么")。
 *
 * 因为要取 `stringResource`,本函数是 `@Composable`;`ifEmpty` 是 inline 函数,
 * 故其 lambda 里可以直接调 composable。
 */
@Composable
private fun langLabel(volume: ComicVolume): String = when (volume.language) {
    LangChoice.Zh -> "zh"
    LangChoice.Ja -> "ja"
    // Unset = 不写入标签,是合法终态(用户 2026-10-20 裁决),文案不再说「未确认」。
    LangChoice.Unset -> stringResource(R.string.pack_lang_unset)
}

/** 计划页预检提示区（D4b）。阻断项用错误色，告知项用普通提示色。 */
const val TAG_PACK_PREFLIGHT = "pack-preflight"

/** 预检「阻断」行：这次不能打。 */
const val TAG_PACK_PREFLIGHT_BLOCKER = "pack-preflight-blocker"

/** 预检「告知」行：能打，但该知道。 */
const val TAG_PACK_PREFLIGHT_WARNING = "pack-preflight-warning"

/**
 * 把预检结论渲染成底栏正上方的一块提示区（D4b）。
 *
 * ### 为什么阻断与告知用两种颜色
 * 空间不足 / 输出名撞车是「你现在点执行也不会开始」，红色；空间临界 / 估算下界 /
 * 需要 Zip64 是「照打，但你可能想知道」，普通提示色。同一堆信息用同一种颜色，
 * 用户就得分不清「点下去会怎样」。
 *
 * ### 为什么空间「无法判定」单独一条
 * `PackUiPreflight.Ready.availableBytes == null` 意味着 provider 报不出可用空间
 * （非 external-storage 树、或 StatFs 失败）。此时领域层按「充足」放行 ——
 * 这是**刻意的**（问不到不等于不足），但界面**不能**因此一声不吭：
 * 用户会以为应用确认过空间。所以单独说「无法判断」。
 *
 * 与 `executionError` 的区别：那个是「按了执行、结果没跑起来」，
 * 这个是「还没按，先告诉你」。
 */
@Composable
internal fun PackPreflightPanel(
    preflight: PackUiPreflight,
    horizontalPadding: Dp = 12.dp,
) {
    val rows = preflightRows(preflight)
    if (rows.isEmpty()) return
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPadding, vertical = 6.dp)
            .testTag(TAG_PACK_PREFLIGHT),
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
    ) {
        rows.forEachIndexed { index, row ->
            val container = if (row.blocking) {
                MaterialTheme.colorScheme.errorContainer
            } else {
                MaterialTheme.colorScheme.tertiaryContainer
            }
            val contentColor = if (row.blocking) {
                MaterialTheme.colorScheme.onErrorContainer
            } else {
                MaterialTheme.colorScheme.onTertiaryContainer
            }
            PixFoldSegmentedItem(
                shapes = ListItemDefaults.segmentedShapes(index = index, count = rows.size),
                colors = ListItemDefaults.segmentedColors(
                    containerColor = container,
                    disabledContainerColor = container,
                ),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                modifier = Modifier.testTag(
                    if (row.blocking) TAG_PACK_PREFLIGHT_BLOCKER else TAG_PACK_PREFLIGHT_WARNING,
                ),
            ) {
                WarnLine(
                    icon = warnIcon(row.iconKey) ?: R.drawable.ic_warning_triangle,
                    text = row.text,
                    style = MaterialTheme.typography.labelMedium,
                    color = contentColor,
                )
            }
        }
    }
}

/** 预检面板的一行：文案 + 用哪个图标键 + 是否阻断。 */
private data class PreflightRow(val text: String, val iconKey: Int, val blocking: Boolean)

/**
 * 预检结论 → 可渲染的行。
 *
 * 抽成普通函数（而不是在 `@Composable` 里内联 `when`）是因为**每一行都要取
 * `stringResource`**，而 `when` 里分散取会让「阻断项在前、告知项在后」这个顺序
 * 约束看不出来。顺序必须稳定：用户要能一眼看出「红色 = 现在打不了」。
 */
@Composable
private fun preflightRows(preflight: PackUiPreflight): List<PreflightRow> = when (preflight) {
    is PackUiPreflight.Unavailable -> listOf(
        PreflightRow(
            text = stringResource(R.string.pack_warn_space_unknown) + " " + preflight.message,
            iconKey = R.string.pack_error_space,
            blocking = false,
        ),
    )

    is PackUiPreflight.Ready -> {
        val result = preflight.result
        val rows = mutableListOf<PreflightRow>()

        // ---- 阻断项（红）：现在打不了 ----
        for (blocker in result.blockers) {
            val text = when (blocker) {
                is com.cyanix.pixfold.domain.pack.PackBlocker.SpaceInsufficient ->
                    stringResource(
                        R.string.pack_error_space,
                        humanBytes(blocker.shortfallBytes),
                        humanBytes(result.availableBytes),
                    )

                is com.cyanix.pixfold.domain.pack.PackBlocker.OutputNameCollision ->
                    pluralStringResource(
                        R.plurals.pack_error_collision,
                        blocker.collidingCount,
                        blocker.collidingCount,
                        blocker.outputPath,
                    ) + "\n" + stringResource(R.string.pack_error_collision_hint)
            }
            rows += PreflightRow(text, R.string.pack_error_space, blocking = true)
        }

        // ---- 告知项（普通色）：能打，但该知道 ----
        for (warning in result.warnings) {
            val text = when (warning) {
                is com.cyanix.pixfold.domain.pack.PackWarning.SpaceMarginal ->
                    stringResource(
                        R.string.pack_warn_space_marginal,
                        humanBytes(warning.space.availableBytes),
                        humanBytes(warning.space.estimatedBytes),
                    )

                is com.cyanix.pixfold.domain.pack.PackWarning.EstimateIsLowerBound ->
                    stringResource(R.string.pack_warn_estimate_lower_bound, warning.volumeCount)

                // Zip64 是纯告知、不影响任何决策 —— 用户看到也改变不了行为，没必要知道（2026-12-07 裁决）。
                // 判定与测试仍在 domain 层保留（`assessZip64Need` / `Zip64AssessmentTest`）。
                is com.cyanix.pixfold.domain.pack.PackWarning.Zip64Required -> null
            } ?: continue
            rows += PreflightRow(text, R.string.pack_error_space, blocking = false)
        }

        // ---- 空间无法判定：单独一条，且**不能**说「充足」 ----
        if (preflight.availableBytes == null && result.blockers.isEmpty()) {
            rows += PreflightRow(
                text = stringResource(R.string.pack_warn_space_unknown),
                iconKey = R.string.pack_error_space,
                blocking = false,
            )
        }
        rows
    }
}

@Composable
private fun PagePreviewColumnHeader(
    badgeMinWidth: Dp,
    cellHorizontalPadding: Dp,
    dividerHorizontalPadding: Dp,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = cellHorizontalPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .widthIn(min = badgeMinWidth)
                .clearAndSetSemantics {},
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "#",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
            )
        }
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.pack_page_col_original),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(0.62f),
            )
            Spacer(Modifier.width(dividerHorizontalPadding * 2 + 1.dp))
            Text(
                text = stringResource(R.string.pack_page_col_new),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(0.38f),
            )
        }
    }
}

@Composable
private fun PagePreviewRowCard(
    pageIndex: Int,
    rowIndex: Int,
    rowCount: Int,
    originalFileName: String,
    newFileName: String,
    isManual: Boolean,
    badgeMinWidth: Dp,
    cellHorizontalPadding: Dp,
    dividerHorizontalPadding: Dp,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = ListItemDefaults.segmentedShapes(index = rowIndex, count = rowCount.coerceAtLeast(1)).shape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = pixFoldSurfaceBorder(),
        modifier = modifier.testTag(packPageRowTag(pageIndex)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = cellHorizontalPadding, vertical = 7.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.widthIn(min = badgeMinWidth),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = "${pageIndex + 1}",
                            style = MaterialTheme.typography.labelSmallEmphasized,
                        )
                    }
                }
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = originalFileName,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.MiddleEllipsis,
                        modifier = Modifier
                            .weight(0.62f)
                            .alignByBaseline(),
                    )
                    Box(
                        modifier = Modifier
                            .padding(horizontal = dividerHorizontalPadding)
                            .width(1.dp)
                            .height(16.dp)
                            .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                            .align(Alignment.CenterVertically),
                    )
                    Text(
                        text = newFileName,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(0.38f)
                            .alignByBaseline(),
                    )
                }
            }
            if (isManual) {
                PixFoldStatusPill(
                    text = stringResource(R.string.pack_page_manual),
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(start = badgeMinWidth + 8.dp),
                )
            }
        }
    }
}
