package com.cyanix.pixfold.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.navigation3.runtime.rememberNavBackStack
import com.cyanix.pixfold.R
import com.cyanix.pixfold.data.task.ForegroundTaskKind
import com.cyanix.pixfold.data.task.PackTaskBus
import com.cyanix.pixfold.data.task.PackTaskRequest
import com.cyanix.pixfold.data.task.PackTaskService
import com.cyanix.pixfold.data.task.PackTaskSettled
import com.cyanix.pixfold.data.task.PackTaskState
import com.cyanix.pixfold.domain.model.ComicVolume
import com.cyanix.pixfold.domain.plan.ConfirmFlowState
import com.cyanix.pixfold.domain.plan.ExecutionReport
import com.cyanix.pixfold.domain.plan.OutputConflictPolicy
import com.cyanix.pixfold.domain.plan.SourcePolicy
import com.cyanix.pixfold.domain.plan.buildConfirmSequence
import com.cyanix.pixfold.domain.plan.buildPackagePlans
import com.cyanix.pixfold.domain.plan.cancel
import com.cyanix.pixfold.domain.plan.confirmCurrent
import com.cyanix.pixfold.domain.plan.effectiveDangerActions
import com.cyanix.pixfold.domain.plan.executePackagePlans
import com.cyanix.pixfold.domain.plan.generalSummaryLines
import com.cyanix.pixfold.domain.plan.performUndo
import com.cyanix.pixfold.domain.plan.startConfirmFlow
import com.cyanix.pixfold.domain.plan.UndoScope
import com.cyanix.pixfold.domain.plan.undoRecordOf
import com.cyanix.pixfold.domain.task.CancellationToken
import com.cyanix.pixfold.domain.task.TaskProgress
import com.cyanix.pixfold.domain.text.Msg
import com.cyanix.pixfold.domain.comic.applyDirMetaSuggestions
import com.cyanix.pixfold.domain.library.LibraryState
import com.cyanix.pixfold.domain.library.libraryStateOf
import com.cyanix.pixfold.domain.library.reconcileLibrary
import com.cyanix.pixfold.domain.library.updateVolume
import com.cyanix.pixfold.nav.DestinationSurface
import com.cyanix.pixfold.nav.NavTransitionStyle
import com.cyanix.pixfold.nav.PixFoldNavHost
import com.cyanix.pixfold.nav.LibraryShelfRoute
import com.cyanix.pixfold.nav.LibraryMetadataRoute
import com.cyanix.pixfold.nav.LibraryPackRoute
import com.cyanix.pixfold.nav.goToLibraryStep
import com.cyanix.pixfold.nav.popTo
import com.cyanix.pixfold.nav.popWorkflowStep
import com.cyanix.pixfold.nav.libraryStepIndex
import com.cyanix.pixfold.ui.components.DirMetaButton
import com.cyanix.pixfold.ui.components.PackProgressDialog
import com.cyanix.pixfold.ui.components.ResetAllButton
import com.cyanix.pixfold.ui.task.withCancellationToken
import com.cyanix.pixfold.ui.text.WarnLine
import com.cyanix.pixfold.ui.theme.pixFoldSurfaceBorder
import com.cyanix.pixfold.ui.workspace.WorkspaceState
import com.cyanix.pixfold.ui.workspace.handleOrNull
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.cyanix.pixfold.domain.bench.TagLibraryState
import com.cyanix.pixfold.domain.comic.ComicInfo
import com.cyanix.pixfold.domain.comic.withComicInfoValues
import com.cyanix.pixfold.domain.pack.CbzMetaUpdateOutcome
import com.cyanix.pixfold.domain.pack.CbzMetaUpdatePlan
import com.cyanix.pixfold.domain.pack.CbzMetaUpdater
import com.cyanix.pixfold.domain.pack.UpdateFailure
import com.cyanix.pixfold.domain.pack.UpdatePreflight
import com.cyanix.pixfold.ui.plan.ExecutionReportPage
import com.cyanix.pixfold.ui.theme.pixFoldSafeDrawingInsets

/**
 * 把「预检拒绝」翻成一句能操作的话（D2b）。
 *
 * ### 为什么不是直接显示 `blockers.toString()`
 * 领域层的 `PackBlocker.SpaceInsufficient` 带的是字节数（`shortfallBytes`），
 * 直接打印是 `SpaceInsufficient(space=Insufficient(availableBytes=..., shortfallBytes=...))`。
 * 用户需要的是「还差 1.2 GB」这种可行动的读数。
 *
 * ### 为什么放在组合之外（非 @Composable）
 * 它是纯字符串拼装，但要拿 `Context` 解析文案 —— 而 `Context` 在调用点的闭包里
 * 已经能通过 `LocalContext` 拿到。做成普通函数才能在协程回调里调用。
 *
 * 只报**第一个**阻断理由：目前的阻断项里，空间不足与输出名冲突都是「改完就能
 * 立刻重试」的单点问题，列两条会让用户在本就拥挤的错误行里读两遍。
 * 将来若出现「一次必须全部处理」的类型，再改成列全部。
 */
private fun rejectionText(context: android.content.Context, outcome: PackUiOutcome.Rejected): String {
    val result = outcome.preflight
    val blocker = result.blockers.firstOrNull()
    return when (blocker) {
        is com.cyanix.pixfold.domain.pack.PackBlocker.SpaceInsufficient ->
            context.getString(
                com.cyanix.pixfold.R.string.pack_error_space,
                humanBytes(blocker.shortfallBytes),
                humanBytes(result.availableBytes),
            )
        // 输出名撞车:这是 2026-10-19 真机发现的真实缺陷(两卷写同一路径 ⇒
        // 报告说「成功 2」而磁盘只剩 1 个)。文案给路径 + 下一步动作,
        // 因为用户必须回到步骤 2 改 CBZ 文件名才能继续。
        is com.cyanix.pixfold.domain.pack.PackBlocker.OutputNameCollision ->
            context.resources.getQuantityString(
                com.cyanix.pixfold.R.plurals.pack_error_collision,
                blocker.collidingCount,
                blocker.collidingCount,
                blocker.outputPath,
            ) + "\n" + context.getString(com.cyanix.pixfold.R.string.pack_error_collision_hint)
        // 没有阻断却走到「拒绝」是自相矛盾的（`canProceed` = blockers.isEmpty()）。
        // 与其静默什么都不显示，不如说清楚：让用户知道该报 bug 而不是反复重试。
        null -> context.getString(com.cyanix.pixfold.R.string.pack_error_unknown)
    }
}

const val TAG_B_STEP_TABS = "library-step-tabs"
const val TAG_B_STEP_LIBRARY = "library-step-library"
const val TAG_B_STEP_METADATA = "library-step-metadata"
const val TAG_B_STEP_PACK = "library-step-pack"
const val TAG_B_STEP_BACK = "library-step-back"

/** 工作流 B 的步骤(规格 §10.1:步骤1 漫画库 / 步骤2 元数据 / 步骤3 打包计划)。 */
enum class LibraryStep(val labelRes: Int) {
    Library(R.string.b_step_label_library),
    Metadata(R.string.b_step_label_metadata),
    Pack(R.string.b_step_label_pack),
}

/**
 * 工作流 B 的步骤容器(验收第 11–14 项)。
 *
 * 与 `OrganizeSteps` 同构:状态提在这一层,**三个步骤共享同一个
 * [LibraryState]**(含 `activeVolumeId`)—— 否则"在第 1 步选中的卷"在切到第 2 步时会丢失。
 *
 * ## 步骤切换 = 工作流子 NavDisplay(2026-09-22 NavHost → 2026-11-14 Nav3)
 *
 * 迁移前"当前步骤"是 `var stepIndex by remember { mutableIntStateOf(0) }`,返回靠
 * `stepIndex -= 1` 模拟。现在由本组件自己的 `NavBackStack` + 子 `NavDisplay`
 * 托管步骤返回栈:步骤 3 → 2 → 1 → 首页逐级后退,且步骤级手势跟随的"目标页停在
 * 背后"由 [PixFoldNavHost] 统一提供。
 *
 * 步骤栈深为 1 时 `popWorkflowStep` 返回 false、不消费事件,系统返回交回根
 * `NavDisplay` 处理(根栈此时是 LibraryRoute,再返回即首页),故"步骤 1 再返回 →
 * 回首页"无需本组件写代码,`onBack` 参数因此被删除。
 *
 * @param volumes 库内容;默认由上层注入(便于测试换数据)。
 */
@Composable
fun LibrarySteps(
    rootPath: String,
    volumes: List<ComicVolume>,
    modifier: Modifier = Modifier,
    contentInsets: WindowInsets = pixFoldSafeDrawingInsets(),
    /**
     * 步骤级返回是否使用**预测性返回动画**(来自 `settings.predictiveBackAnimation`)。
     * 默认 true(与设置默认值一致);false 时工作流子 NavDisplay 的手势转场被关掉,
     * 但普通返回动画保留(即"关掉手势跟随,但不硬切")。
     */
    predictiveBackAnimation: Boolean = true,
    /**
     * 工作区状态（D2b）。`null` = **不显示**工作区条、且执行走模拟。
     *
     * 与 `OrganizeSteps` 的同名参数保持完全一致的语义（理由见那里的长注释）：
     * 默认 `null` 让既有 UI 测试的布局与断言一行都不用改 —— 它们是在「没有工作区
     * 概念」的前提下写的。真实应用由 `PixFoldApp` 注入实际状态。
     */
    workspaceState: WorkspaceState? = null,
    /** 用户要求选择/更换工作区目录。仅 [workspaceState] 非 null 时会被调用。 */
    onPickWorkspace: () -> Unit = {},
    /**
     * 用户点整条工作区条要求打开**工作区列表弹窗**（2026-10-25 规格 §7.1）。
     *
     * 只是往 [LibraryPage] 透传：真正弹窗挂在 `PixFoldApp` 顶层（与页面切换解耦），
     * 这里经手但不持有。默认 `{}` ⇒ 既有 `LibrarySteps(…)` 测试一行都不用改。
     */
    onOpenWorkspaceList: () -> Unit = {},
    /**
     * 真实执行器（D2b）。`null` = **走模拟执行**（`executePackagePlans`）。
     *
     * 这个参数是「D1 原型」与「真实写入」之间唯一的开关，刻意做成可空而不做成
     * `Boolean`：执行器自身携带工作区 URI 与平台上下文，测试里根本无法构造真实现，
     * 而 `false` 那种布尔开关会让「忘了传执行器」与「故意不传」在类型上无法区分 ——
     * 前者是缺陷（用户点确认却什么都没写），后者是测试的正当需求。
     *
     * ⚠️ **2026-10-19 起真实应用不再走这条路径**，改用前台服务（见 [backgroundPacking]）：
     * 在组合作用域里跑执行器，用户切到别的应用就会中断。这里保留它是因为
     * 「进程内的同步执行」仍是单元测试与将来「只需要打一卷」的轻量场景的正当需求。
     */
    packExecutor: PackExecutorPort? = null,
    /**
     * 把打包交给前台服务（D2b 第 2 项「后台任务与进度 · 切后台恢复」）。
     *
     * `true` 时：
     * - 点「确认打包」→ [PackTaskService.enqueue]，**不**在组合作用域里起协程；
     * - 进度、取消、结果全部来自 [PackTaskBus]，Activity 重建/切后台都不影响任务；
     * - 通知栏有持续进度（Android 16 上是状态栏胶囊 / Live Update）。
     *
     * 与 [packExecutor] 的关系：两者互斥，[backgroundPacking] 优先。做成两颗参数而不是
     * 一个三态枚举，是因为它们回答的是两个不同问题（「谁来执行」与「在哪个生命周期里执行」），
     * 而目前的组合只有三种：模拟（都空）/ 进程内（只给执行器）/ 前台服务（给服务标记）。
     */
    backgroundPacking: Boolean = false,
    /**
     * 上次打包被中断时，交给界面展示的恢复提示（D2b）。`null` = 没有需要提示的中断。
     *
     * 由上层（`PixFoldApp`）在启动时用 `recoverPackTask(快照, 服务是否还活着)` 算出，
     * 提示被用户关掉后由上层清成 `null`。放上层是因为它要读落盘快照 + 问系统服务状态，
     * 两件事都超出本组件的职责。
     */
    interruptedNotice: String? = null,
    /** 用户确认/关闭了恢复提示。 */
    onDismissInterruptedNotice: () -> Unit = {},
    /**
     * 打开后是否直接落到「步骤 3 · 打包计划」。
     *
     * 用于「点打包通知回到进度/结果」（2026-10-20 真机缺陷：点通知落在首页）。
     * 只把人送到能看见进度的那一页，**不另存状态** —— 进度本身来自
     * [PackTaskBus]，Activity 重建也拿得到。默认 false ⇒ 既有测试零改动。
     */
    startAtPackStep: Boolean = false,
    /**
     * 「已把人送到步骤 3」之后回调上层清零。
     *
     * **为什么必须回清**（2026-10-20 真机第二轮）：热启动点通知时 `onNewIntent`
     * 把标志置 true；若不清零，用户从打包页按返回回书架、再点「打包漫画」，
     * 又会立刻被弹回步骤 3。默认空实现 ⇒ 既有测试零改动。
     */
    onStartAtPackStepHandled: () -> Unit = {},
    /**
     * 工作区结构警告（2026-10-20 裁决「Series 三条语义」第 ③ 条：系列下出现
     * 嵌套目录要警告）。由 `PixFoldApp` 从扫描结果算出（`nestedDirWarnings`），
     * 传给书架页显示。警告说「工作区目录层级有问题」，与用户在库里的操作无关。
     * 默认空 ⇒ 既有测试零改动。
     */
    workspaceWarnings: List<Msg> = emptyList(),
    /**
     * 工作流 C 的平台层（就地更新已有 CBZ 的元数据）。
     *
     * `null` = **两个入口都不渲染**、且工作流 C 的一切入口都不出现（默认值 ⇒
     * 既有 24 处导航测试一行都不用改，与 [packExecutor] 同一既定做法）。
     * 真实应用由 `PixFoldApp` 用 `remember(workspaceHandle)` 构造 `SafMetaUpdater` 注入。
     *
     * 为什么不像 [packExecutor] 那样「null 就走模拟」：更新元数据是**不可逆**的
     * 写盘动作（用户裁决 Q3 甲：三段式替换、没有撤销）。模拟成功会让界面报「已更新」
     * 而磁盘上什么都没变 —— 那比不显示入口糟得多。
     */
    metaUpdater: CbzMetaUpdater? = null,
    /** 上层会话保留的当前选中卷 id（用于配置变更恢复）；默认 null 选第一卷。 */
    initialActiveVolumeId: String? = null,
    /** 当前选中卷变更上报。 */
    onActiveVolumeChange: (String) -> Unit = {},
    /** 卷列表编辑（勾选、元数据修改、工作流 C 回填）上报到上层会话以跨配置变更保留。 */
    onVolumesChange: (List<ComicVolume>) -> Unit = {},
    /** 重置全部时从上层取回干净基线卷列表（清除手工编辑）；null 时直接用入参 [volumes]。 */
    onResetVolumes: (() -> List<ComicVolume>)? = null,
    tagLibraryState: TagLibraryState = TagLibraryState(),
    onTagLibraryChange: (TagLibraryState) -> Unit = {},
    /**
     * 根级共享元素 scope（2026-12-05）。由 `PixFoldApp` 的根 `SharedTransitionLayout` 注入，
     * 用于首页「打包漫画」卡片 ↔ 本工作流整页的容器变换（key = `wf-library`）。
     * `null` = 不挂 sharedBounds、行为退化为普通切换（既有测试一行都不用改）。
     */
) {
    LocalRecompositionObserver.current?.let { observe ->
        SideEffect { observe("LibrarySteps") }
    }
    // 跨步骤共享的唯一状态源。这些状态**必须留在工作流子 NavDisplay 之外** ——
    // 它们要跨步骤存活,而 NavDisplay 里每个 destination 都是独立作用域。
    //
    // ⚠️ key 用 `volumes`（2026-10-19，与工作流 A 的热切换白屏同源）：
    // 工作流 B 的数据源接上真实工作区后，重扫/换工作区都会传下**新的** `volumes`。
    // 若无 key，本组件组合实例不销毁 ⇒ 仍持旧库，用户删除的卷阴魂不散、
    // 新增的卷永远不出现。带 key 后每次来源变化都重新播种。
    //
    // ⚠️ 重建 state 会不会丢掉用户在步骤 2 填的元数据？**不会**，前提是上层做了
    // 对账：`PixFoldApp` 在组合期调 `reconcileLibrary(旧, 新扫描)`，传下来的
    // `volumes` 已经是「扫描事实 + 用户调整」的合并结果。这里的重新播种只是
    // 换了 state 的外壳（activeVolumeId 等容器字段），卷内容本身不丢。
    // 换言之：**对账的责任在上层，本组件只负责不缓存**。
    //
    // 唯一需要额外保住的是「当前选中的是哪一卷」—— 它在 `LibraryState` 里，
    // 而 `libraryStateOf` 一律把当前卷设成第一卷。用户删了张图、列表刷新一下
    // 就被拽回第一本，是很突兀的体验。
    val stateKey = workspaceState?.handleOrNull()?.treeUri ?: rootPath
    var state by remember(stateKey) {
        val seeded = libraryStateOf(rootPath, volumes)
        val restored = initialActiveVolumeId
            ?.takeIf { id -> volumes.any { it.id == id } }
            ?.let { id -> seeded.copy(activeVolumeId = id) }
            ?: seeded
        mutableStateOf(restored)
    }
    val lastSyncedVolumes = remember(stateKey) { LastLibraryVolumes(volumes) }
    if (lastSyncedVolumes.volumes != volumes) {
        lastSyncedVolumes.volumes = volumes
        state = reconcileLibrary(previous = state, scanned = volumes)
    }
    fun updateLibraryState(next: LibraryState) {
        val volumesChanged = next.volumes != state.volumes
        val activeChanged = next.activeVolumeId != state.activeVolumeId
        state = next
        if (volumesChanged) {
            lastSyncedVolumes.volumes = next.volumes
            onVolumesChange(next.volumes)
        }
        if (activeChanged) {
            onActiveVolumeChange(next.activeVolumeId)
        }
    }

    // P6:策略(默认 Rename / Keep,与归档语义一致)、危险动作、确认流程、执行报告。
    // 全部按 stateKey 隔离 —— 同工作区刷新不丢状态，切工作区时绝不泄漏上一工作区的报告或确认框。
    var conflictPolicy by remember(stateKey) { mutableStateOf(OutputConflictPolicy.Rename) }
    // 卷芯片瀑布流的展开/收起态也提到这一层 —— 元数据页(步骤 2)与打包页(步骤 3)
    // 共用同一份，用户在一处收起，切到另一处仍是收起的（2026-12-06 用户反馈「打包页
    // 顶栏集合缩放状态没和整理图片同步」）。
    var waterfallExpanded by rememberSaveable { mutableStateOf(false) }
    var sourcePolicy by remember(stateKey) { mutableStateOf(SourcePolicy.Keep) }
    var cleanEmptyDirs by remember(stateKey) { mutableStateOf(false) }
    var confirmFlow by remember(stateKey) { mutableStateOf(ConfirmFlowState()) }
    var report by remember(stateKey) { mutableStateOf<ExecutionReport?>(null) }
    // 领域层的 `Msg`(语言无关);成品文案由 ExecutionReportPage 现场解析
    var undoMessage by remember(stateKey) { mutableStateOf<Msg?>(null) }

    // ---- 真实执行(D2b)----
    // 正在执行时,计划区与底栏都换形态(见 PackPreviewPage 的 executing 参数)。
    var executing by remember(stateKey) { mutableStateOf(false) }
    var progress by remember(stateKey) { mutableStateOf<TaskProgress?>(null) }
    val liveProgressState = remember(stateKey) { mutableStateOf<PackLiveProgress?>(null) }
    // 执行器故障(拿不到授权 / 输出目录不可写)。与「报告里的失败项」分开显示:
    // 后者是部分成功,前者是压根没跑起来。
    var executionError by remember(stateKey) { mutableStateOf<String?>(null) }
    // 取消令牌。每次执行新建一个 —— 复用会让「上次取消过」污染下一次。
    var cancelToken by remember(stateKey) { mutableStateOf<CancellationToken?>(null) }
    // 取消已发出、任务正在收尾。必须在**执行结束时**复位 —— 否则下一次执行
    // 一进来「取消」按钮就是禁用态,用户再也停不下来。
    var cancelling by remember(stateKey) { mutableStateOf(false) }
    // 计划页预检(D4b)。进入步骤 3 时算,**不写盘**。
    // 之前预检只在「按下执行」之后那一刻跑 ⇒ 用户在计划页看不到任何结论,
    // 空间临界 / 估算下界 / 需要 Zip64 三类告知项全都没有出口。
    var pagePreflight by remember(stateKey) { mutableStateOf<PackUiPreflight?>(null) }
    val packRunGen = remember(stateKey) { LibraryRunGeneration() }
    val updateRequestGen = remember(stateKey) { LibraryRunGeneration() }
    val updateRunGen = remember(stateKey) { LibraryRunGeneration() }
    val scope = rememberCoroutineScope()

    // ---- 工作流 C：就地更新已有 CBZ 的元数据（2026-10-26 规格 §8.6）----
    //
    // 全部 remember(stateKey)：与 state 同域（区分同名不同 treeUri 的工作区），换工作区必须归零 ——
    // 否则用户在 A 工作区点了「更新」，切到 B 后确认框还浮着，一按确认就往 A 的
    // 路径写（target 里存的是旧卷对象）。
    //
    // 和打包链状态分开持有，理由与「打包进度不复用执行报告」同源：
    // 两种动作的取消语义、结果形态、可撤销性都不同，混在一个状态里必然要加判别字段。
    /** 非 null ⇒ 确认框显示中。存的是**快照**，不是 id：换库后对不上就关掉它。 */
    var updateTarget by remember(stateKey) { mutableStateOf<ComicVolume?>(null) }
    /** 确认框里的体积读数；null = 还没算出来 / 拿不到（显示「未知」）。 */
    var updateSizeBytes by remember(stateKey) { mutableStateOf<Long?>(null) }
    /** 确认框里的条目数；null = 未知（那一行不显示）。 */
    var updateEntryCount by remember(stateKey) { mutableStateOf<Int?>(null) }
    /** 非 null ⇒ 空间不足之类的**执行前**结论，确认框上要明确说出来。 */
    var updatePreflight by remember(stateKey) { mutableStateOf<UpdatePreflight?>(null) }
    /** 执行中 ⇒ 进度弹窗。 */
    var updating by remember(stateKey) { mutableStateOf(false) }
    // 用 mutableIntStateOf 而不是 mutableStateOf(0)：后者会把 Int 装箱，
    // 每次进度回调（每个条目一次）都多一次分配，而进度回调正是本功能最热的写点。
    var updateDone by remember(stateKey) { mutableIntStateOf(0) }
    var updateTotal by remember(stateKey) { mutableIntStateOf(0) }
    // 取消已发出、正等条目边界。**每次执行前复位** —— 复用会让上次的取消污染下一次
    // （与打包链 `cancelling` 同一个坑，2026-10-19 踩过）。
    var updateCancelling by remember(stateKey) { mutableStateOf(false) }
    var updateCancelToken by remember(stateKey) { mutableStateOf<CancellationToken?>(null) }
    /** 非 null ⇒ 结果弹框（`Cancelled` 不设它：取消不弹「失败」）。 */
    var updateResult by remember(stateKey) { mutableStateOf<CbzMetaUpdateOutcome?>(null) }
    //
    // 结果与进度弹窗要显示**包名**，而那时 `updateTarget` 已经被清成 null 了
    // （startUpdate 一进门就清：确认框关掉才轮到进度框）。所以名字得单独留一份 ——
    // 指望进度运行时再回 `updateTarget` 拿，会拿到 null 并让弹窗写「null」。
    var updateVolumeName by remember(stateKey) { mutableStateOf("") }

    DisposableEffect(stateKey) {
        onDispose {
            packRunGen.value++
            updateRequestGen.value++
            updateRunGen.value++
            cancelToken?.cancel()
            updateCancelToken?.cancel()
        }
    }
    // 拒绝文案与结果故障要在非 composable 的回调里取 `Context` 解析文案
    val context = androidx.compose.ui.platform.LocalContext.current
    // 这两条文案要**在组合期**取，不能在点击回调里 `context.getString`：
    // 前者不会被记为配置依赖，语言/字号一变还拿着旧 Configuration 的字符串
    // （lint `LocalContextGetResourceValueCall`）。取值时机与展示时机解耦后，
    // 回调里只需把字符串塞进状态。
    val unknownErrorText = androidx.compose.ui.res.stringResource(
        com.cyanix.pixfold.R.string.pack_error_unknown,
    )
    val busyErrorText = androidx.compose.ui.res.stringResource(
        com.cyanix.pixfold.R.string.pack_error_busy,
    )

    // ---- 前台服务执行（D2b 第 2 项）----
    // Service 是唯一执行方，这里只订阅**粗粒度运行态**（是否在跑），
    // 把逐页进度/卷进度/取消态的细粒度收集隔离在 [BackgroundPackProgressDialog] 内部：
    // 1,599 页打包期间每写一页都发射一次页进度，若在顶层直接 `collectAsState()`，
    // 每一页都会驱动整棵 `LibrarySteps` + `PackPreviewPage` 重组。
    // `initialValue = PackTaskBus.isRunning()` 保证首帧即反映运行态（避免通知进页闪一帧未开始态），
    // `collectAsStateWithLifecycle` 保证退到后台自动停止收集。
    val isBackgroundRunning by remember {
        PackTaskBus.state.map { it is PackTaskState.Running }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = PackTaskBus.isRunning())

    // 判据仍是「总线在跑」，不是 `backgroundPacking`（2026-10-20 真机缺陷：通知回来时
    // 工作区恢复慢一拍，`backgroundPacking` 暂为 false，但总线已在 Running）。
    val effectiveExecuting =
        isBackgroundRunning || (!backgroundPacking && executing)

    // 收尾结果只在副作用里消费一次，不在组合期直接收集全量 StateFlow。
    // 展示完把总线拨回 Idle，否则下次进打包页还会看到上一次的报告。
    LaunchedEffect(backgroundPacking) {
        if (!backgroundPacking) return@LaunchedEffect
        PackTaskBus.state.collect { busState ->
            val settled = busState as? PackTaskState.Settled ?: return@collect
            if (settled.kind != ForegroundTaskKind.Pack || settled.ownerTag != null) return@collect
            when (val outcome = settled.outcome) {
                is PackTaskSettled.Done -> report = outcome.report
                is PackTaskSettled.Cancelled -> report = outcome.report
                is PackTaskSettled.Rejected -> executionError = outcome.message
                is PackTaskSettled.Error -> executionError = outcome.message
                is PackTaskSettled.MetaUpdateDone -> Unit
            }
            PackTaskBus.consumeResult()
        }
    }


    val backStack = rememberNavBackStack(LibraryShelfRoute)
    // 当前步骤**从导航栈派生**(理由同 OrganizeSteps):手势进行中栈不变,序号稳定。
    val currentIndex = backStack.lastOrNull().libraryStepIndex()

    // 点通知进来 ⇒ 直接落到步骤 3。
    //
    // 每次 `startAtPackStep` 从 false → true（含冷启即 true 与热启动 `onNewIntent`）只跳一次；
    // 若调用方持续传常量 `true` 未回清，`handledStartAtPack` 防止回退后被无限弹回；
    // 一旦上层清回 `false`，标记复位，下一次点通知仍可正常直达步骤 3。
    var handledStartAtPack by remember { mutableStateOf(false) }
    LaunchedEffect(startAtPackStep) {
        if (!startAtPackStep) {
            handledStartAtPack = false
            return@LaunchedEffect
        }
        if (handledStartAtPack) return@LaunchedEffect
        handledStartAtPack = true
        // 复用 `goToLibraryStep`：它保证返回栈是**线性链**（往回 pop、往前 push），
        // 直接 `navigate(LibraryPackRoute)` 会让返回栈变成 [Shelf, Pack] ——
        // 少掉元数据这一步，按返回会从打包页直接回书架。
        backStack.goToLibraryStep(current = currentIndex, target = LibraryStep.Pack.ordinal)
        // 跳完立刻回清上层标志：这个参数在 Activity 重建后仍是 true，若留着，
        // 用户从步骤 3 按返回回书架后会立刻被弹回来（真机第二轮实测）。
        onStartAtPackStepHandled()
    }
    // 执行器的**最新值**，但不作为 `LaunchedEffect` 的 key。
    //
    // 为什么不直接把它当 key（2026-10-20 真机缺陷）：调用方一旦没 `remember`
    // （`PixFoldApp` 当时就是这样），每次重组都会新建一个 `SafPackExecutor`，
    // 对象身份变了 ⇒ 预检无限重启，每次先把结论清空再被取消 ⇒ 界面上永远看不到。
    // 把「对象是否稳定」这个要求推给每个调用方是脆弱契约，改由本层吸收。
    val currentExecutor by rememberUpdatedState(packExecutor)

    // 计划页预检（D4b）：进入步骤 3（或计划本身变化）就算一次,但**不写盘**。
    //
    // 依赖里刻意含 `conflictPolicy` / `sourcePolicy`：它们改变 `buildPackagePlans`
    // 的输出（跳过哪些卷、写到哪个路径），而阻断项之一的「输出名撞车」直接吃
    // `outputPath` —— 用户切一下策略就可能从「撞车」变成「不撞」,界面必须跟着变。
    //
    // `packExecutor == null`（测试/模拟路径）时不跑：那时压根没有平台去问空间,
    // 算出来的结论会是一条假的「空间无法判定」。
    LaunchedEffect(currentIndex, state.volumes, conflictPolicy, sourcePolicy) {
        if (currentIndex != LibraryStep.Pack.ordinal) return@LaunchedEffect
        val executor = currentExecutor ?: return@LaunchedEffect
        pagePreflight = null
        val plans = buildPackagePlans(state.volumes, conflictPolicy, sourcePolicy)
        pagePreflight = runCatching { executor.preflight(plans) }.getOrElse { e ->
            if (e is CancellationException) throw e
            PackUiPreflight.Unavailable(e.message ?: e::class.simpleName ?: "预检失败")
        }
    }

    /**
     * 重置**整个工作流**的调整(用户 2026-10-14 裁决,B 侧与 A 侧同构)。
     *
     * 「全部」= 卷勾选回到初始(全部 included)、当前卷回到第一卷、输出冲突与源文件
     * 策略回到默认(重命名 / 保留)、危险动作开关复位、确认流程与报告复位,
     * 并**回到步骤 1**。
     */
    /**
     * 「按目录结构获取」是否可用:目录推导出的值里**至少有一个非空**。
     *
     * 不逐个字段判:`Title` / `Series` / `Writer` 三个目录来源任一有值就够 ——
     * 全都推不出来时这个按钮点下去什么都不会变,不该让人点。
     */
    fun dirMetaAvailable(volume: ComicVolume): Boolean =
        volume.dirTitleSug.hasValue ||
            volume.dirSeriesSug.hasValue ||
            volume.dirWriterSug.hasValue

    /**
     * 把当前卷全部元数据按目录结构重填(用户 2026-10-22 裁决)。
     *
     * 空工作区时 `activeVolumeOrNull` 为 null ⇒ **什么都不做**(不读 `activeVolume`,
     * 那个属性在空列表上会抛异常)。
     */
    fun applyDirMetaToActiveVolume() {
        val volume = state.activeVolumeOrNull ?: return
        updateLibraryState(updateVolume(state, applyDirMetaSuggestions(volume)))
    }

    /**
     * 打开发更新确认框（工作流 C 入口的共同落点）。
     *
     * 存在性判定与空间预检合并在单次 `preflight` 中完成（IO 线程），避免
     * `targetExists` + `preflight` 触发两次 SAF 目录树遍历：
     *  - 返回 [UpdatePreflight.TargetMissing] 时直接切到结果框，不弹「体积未知」的确认框；
     *  - 返回 [UpdatePreflight.Ready] 时带出体积；拿不到体积则保持 `null` ⇒ 显示「未知」。
     */
    fun requestUpdate(volume: ComicVolume) {
        val updater = metaUpdater ?: return
        val reqGen = ++updateRequestGen.value
        updatePreflight = null
        updateSizeBytes = null
        // 总条目数 = 页数 + 新写的 ComicInfo —— 确认框显示「条目数：N」、进度圈的总数都靠它。
        updateEntryCount = updateEntryCountOf(volume)
        updateDone = 0
        updateTotal = 0
        updateCancelling = false
        updateTarget = volume
        updateVolumeName = volume.existingCbzFileName
        scope.launch {
            val plan = CbzMetaUpdatePlan(
                volumeId = volume.id,
                comicInfoXml = ComicInfo.build(volume),
                targetDisplayName = volume.existingCbzFileName,
                entryCount = 0,
            )
            val pre = withContext(Dispatchers.IO) {
                runCatching { updater.preflight(plan, volume) }.getOrElse { e ->
                    if (e is CancellationException) throw e
                    UpdatePreflight.Unknown
                }
            }
            // 期间用户可能已关掉/重开确认框、切工作区或重置 —— 过期预检结论一律丢弃。
            if (updateRequestGen.value != reqGen || updateTarget?.id != volume.id) return@launch
            if (pre is UpdatePreflight.TargetMissing) {
                updateTarget = null
                updateResult = CbzMetaUpdateOutcome.Failed(UpdateFailure.TargetMissing, volume.existingCbzFileName)
                return@launch
            }
            updatePreflight = pre
            updateSizeBytes = (pre as? UpdatePreflight.Ready)?.estimatedReadBytes
        }
    }

    /**
     * 真正执行更新（确认框点「更新」之后）。
     *
     * `shouldStop` 传 `{ token.isCancelled }`：平台层**只在条目边界**问一次，
     * 停在条目中间会留下中央目录不完整的包，而原包此刻一字节未动。
     */
    fun startUpdate(volume: ComicVolume) {
        val updater = metaUpdater ?: return
        if (updating) return
        updateRequestGen.value++
        val myGen = ++updateRunGen.value
        updateTarget = null
        // 每次执行前复位：上次取消过会让这一次的按钮一进来就是禁用态。
        updateCancelling = false
        updateDone = 0
        // 总数先放上（= updateEntryCount）：原生 rewrite 的回调 total 恒 0（顺序读不知道总数），
        // 不先给的话进度就只剩「当前」一个数、转不确定态的圈（2026-12-16 用户指出的问题）。
        updateTotal = updateEntryCount ?: 0
        updating = true
        val token = CancellationToken()
        updateCancelToken = token
        val plan = CbzMetaUpdatePlan(
            volumeId = volume.id,
            comicInfoXml = ComicInfo.build(volume),
            targetDisplayName = volume.existingCbzFileName,
            entryCount = updateEntryCount ?: 0,
        )
        scope.launch {
            try {
                val outcome = withCancellationToken(token) {
                    withContext(Dispatchers.IO) {
                        runCatching {
                            updater.update(plan, volume, { token.isCancelled }) { done, total ->
                                if (updateRunGen.value == myGen) {
                                    updateDone = done
                                    // total=0（原生 rewrite）不覆盖 startUpdate 的预期总数。
                                    if (total > 0) updateTotal = total
                                }
                            }
                        }.getOrElse { e ->
                            if (e is CancellationException) throw e
                            CbzMetaUpdateOutcome.Failed(
                                UpdateFailure.ReadFailed,
                                e.message ?: e::class.simpleName,
                            )
                        }
                    }
                }
                if (updateRunGen.value == myGen) {
                    if (outcome is CbzMetaUpdateOutcome.Updated) {
                        // 规格 §8.8：磁盘上的 XML 已经是新的，但内存里的 title/series 还是旧的。
                        // 用**刚写进去的那份 XML** 回填，不重读磁盘 —— 用户下次看到的就是新值。
                        // 建议值一个字都不动（与 applyExistingComicInfo 同一立场）。
                        updateLibraryState(updateVolume(state, withComicInfoValues(volume, plan.comicInfoXml)))
                    }
                    // 取消是用户自己按的，弹「更新失败：已取消」等于把他的决定说成一次故障。
                    val suppressed = outcome is CbzMetaUpdateOutcome.Failed &&
                        outcome.reason == UpdateFailure.Cancelled
                    // `updating = false` 必须放在 `finally`（在 `updateResult` 之后）：
                    // 先设结果再关进度，任何一帧都至少有一个框在，界面不会闪一下空白。
                    if (!suppressed) updateResult = outcome
                }
            } finally {
                if (updateRunGen.value == myGen) {
                    updateCancelToken = null
                    updateCancelling = false
                    updating = false
                }
            }
        }
    }

    fun resetAll() {
        // 重置时若有任务在跑,先推进代数并叫停 —— 否则重置完界面归零,后台还在往磁盘写,
        // 迟到协程还会把旧报告或旧结果框写回已重置的界面。
        packRunGen.value++
        updateRequestGen.value++
        updateRunGen.value++
        if (PackTaskBus.isRunning()) PackTaskBus.requestCancel()
        if (!backgroundPacking) cancelToken?.cancel()
        cancelToken = null
        executing = false
        cancelling = false
        progress = null
        executionError = null
        val baseline = onResetVolumes?.invoke() ?: volumes
        lastSyncedVolumes.volumes = baseline
        state = libraryStateOf(rootPath, baseline)
        onActiveVolumeChange(state.activeVolumeId)
        conflictPolicy = OutputConflictPolicy.Rename
        sourcePolicy = SourcePolicy.Keep
        cleanEmptyDirs = false
        confirmFlow = ConfirmFlowState()
        report = null
        undoMessage = null
        // 工作流 C 的弹窗也归零：重置后还浮着一个「要更新 xxx 吗」的框，
        // 用户点确认就会往盘上写 —— 而他已经明确说「全部重来」。
        updateTarget = null
        updateResult = null
        updating = false
        updateCancelling = false
        updateCancelToken?.cancel()
        updateCancelToken = null
        // 回到步骤 1(退回一律用 pop,保持返回链线性)
        backStack.goToLibraryStep(currentIndex, 0)
    }

    // 状态栏那一格也跟页签头带取色（用户 2026-12-14「加上状态栏自适应」）：
    // 整页不再吃 top inset —— 交给屏幕上第一条的容器吃掉，它的底色就铺到屏幕顶边。
    //  · 常态：页签头带 Surface（surfaceContainerLow）的内层加 padding；
    //  · 「上次被打断」提示条出现时：它才是第一条，top inset 归它（底色跟着它走）。
    // 这里的 top 是从 contentInsets 切出来的（系统给的，含状态栏 + 挖孔），不是常量。
    val topInset = contentInsets.only(WindowInsetsSides.Top)
    val hasInterruptedNotice = interruptedNotice != null

    Column(
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(contentInsets.exclude(topInset)),
    ) {
        // 上次被打断的提示（D2b 第 2 项）。放在**页签行之上**：它讲的是「上一轮
        // 遗留的问题」，与本轮选到哪一步无关；塞进某个步骤里会让只在别的步骤
        // 工作的用户永远看不到它。
        if (interruptedNotice != null) {
            InterruptedNoticeRow(
                text = interruptedNotice,
                onDismiss = onDismissInterruptedNotice,
                topInset = topInset,
            )
        }

        // 页签行 + 右侧「按目录结构获取」「重置全部」：统一落在 surfaceContainerLow 头带 + 纯黑底边分隔线上。
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    // top inset 从整页让位挪到这里：Surface 的底色跟着铺进状态栏那一格。
                    // 提示条在场时 top 已归它（见上），这里不重复吃。
                    .windowInsetsPadding(if (hasInterruptedNotice) WindowInsets(0, 0, 0, 0) else topInset),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PrimaryTabRow(
                        selectedTabIndex = currentIndex,
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        divider = {},
                        modifier = Modifier
                            .weight(1f)
                            .testTag(TAG_B_STEP_TABS),
                    ) {
                        LibraryStep.entries.forEachIndexed { i, step ->
                            // 要进 semantics{},故先在组合上下文里解析
                            val stepLabel = stringResource(step.labelRes)
                            val selected = currentIndex == i
                            Tab(
                                selected = selected,
                                // 跳步走 goToLibraryStep,保证返回链始终线性(详见该函数注释)
                                onClick = { backStack.goToLibraryStep(currentIndex, i) },
                                text = {
                                    Text(
                                        text = stepLabel,
                                        style = if (selected) {
                                            MaterialTheme.typography.titleSmallEmphasized
                                        } else {
                                            MaterialTheme.typography.titleSmall
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                                modifier = Modifier
                                    .testTag(
                                        when (step) {
                                            LibraryStep.Library -> TAG_B_STEP_LIBRARY
                                            LibraryStep.Metadata -> TAG_B_STEP_METADATA
                                            LibraryStep.Pack -> TAG_B_STEP_PACK
                                        },
                                    )
                                    .semantics { contentDescription = stepLabel },
                            )
                        }
                    }

                    // 「按目录结构获取」紧邻重置:两者都是「我想重来一遍」类动作,
                    // 放在同一槽位,用户找它们时不必跨页面。作用于**当前卷**(用户 2026-10-22 裁决)。
                    DirMetaButton(
                        onApply = { applyDirMetaToActiveVolume() },
                        enabled = state.activeVolumeOrNull?.let { dirMetaAvailable(it) } == true,
                    )
                    ResetAllButton(onReset = { resetAll() })
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }

        // 步骤内容不重复叠加 inset(外层已处理)
        val innerInsets = WindowInsets(0, 0, 0, 0)

        // 返回入口已随「底栏化」迁入各页自己的底栏(用户 2026-09-25 指定:
        // 左 = 退回、右 = 推进)。原先常驻在 TabRow 与内容之间的那个返回按钮已删除 ——
        // 它把内容夹在中间,且与底栏的推进按钮分处两端,不符合统一的底栏布局。
        PixFoldNavHost(
            backStack = backStack,
            predictiveBackAnimation = predictiveBackAnimation,
            // 步骤级 = 只淡出:上级页原样露出(用户规格)
            style = NavTransitionStyle.Step,
            // weight 挂在工作流子 NavDisplay 自身(ColumnScope 扩展),理由同 OrganizeSteps
            modifier = Modifier.weight(1f),
        ) {
            composable<LibraryShelfRoute> {
                DestinationSurface {
                    Column(modifier = Modifier.fillMaxSize()) {
                        LibraryPage(
                            state = state,
                            onStateChange = ::updateLibraryState,
                            contentInsets = innerInsets,
                            onNext = { backStack.add(LibraryMetadataRoute) },
                            // 工作区条只在注入状态时出现(D2b);默认 null ⇒ 既有测试布局不变
                            workspaceState = workspaceState,
                            onPickWorkspace = onPickWorkspace,
                            onOpenWorkspaceList = onOpenWorkspaceList,
                            // 结构警告来自扫描结果,不是库状态 —— 由 PixFoldApp 现算注入
                            workspaceWarnings = workspaceWarnings,
                            // 工作流 C 入口一。`metaUpdater == null` ⇒ 不渲染这个图标
                            // （默认路径),既有测试与「无工作区」状态都走这条。
                            onUpdateMeta = metaUpdater?.let { _ -> { vol: ComicVolume -> requestUpdate(vol) } },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            composable<LibraryMetadataRoute> {
                DestinationSurface {
                    Column(modifier = Modifier.fillMaxSize()) {
                        MetadataPage(
                            libraryState = state,
                            onLibraryChange = ::updateLibraryState,
                            contentInsets = innerInsets,
                            onNext = { backStack.add(LibraryPackRoute) },
                            onBack = { backStack.popWorkflowStep() },
                            // 工作流 C 入口二（底栏第三槽）。
                            onUpdateMeta = metaUpdater?.let { _ -> { vol: ComicVolume -> requestUpdate(vol) } },
                            waterfallExpanded = waterfallExpanded,
                            onWaterfallExpandedChange = { waterfallExpanded = it },
                            tagLibraryState = tagLibraryState,
                            onTagLibraryChange = onTagLibraryChange,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            composable<LibraryPackRoute> {
                DestinationSurface {
                    val currentReport = report
                    if (currentReport != null) {
                        Column(modifier = Modifier.fillMaxSize()) {
                            ExecutionReportPage(
                                report = currentReport,
                                undoMessage = undoMessage,
                                onUndoScope = { scope ->
                                    // 用户选的档位必须传到领域层:危险档多删的就是
                                    // 「被本次覆盖掉的那些位置」(见 UndoScope)。
                                    undoMessage = performUndo(undoRecordOf(currentReport, scope)).message
                                },
                                onDone = {
                                    // 同 OrganizeSteps:用 pop 让 [Metadata, Pack] 整体出栈
                                    report = null
                                    undoMessage = null
                                    backStack.popTo(LibraryShelfRoute)
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    } else {
                        Column(modifier = Modifier.fillMaxSize()) {
                            PackPreviewPage(
                                libraryState = state,
                                onLibraryChange = ::updateLibraryState,
                                contentInsets = innerInsets,
                                conflictPolicy = conflictPolicy,
                                sourcePolicy = sourcePolicy,
                                cleanEmptyDirs = cleanEmptyDirs,
                                onConflictPolicyChange = { conflictPolicy = it },
                                onSourcePolicyChange = { sourcePolicy = it },
                                onCleanEmptyDirsChange = { cleanEmptyDirs = it },
                                confirmFlow = confirmFlow,
                                onStartConfirm = {
                                    val plans = buildPackagePlans(state.volumes, conflictPolicy, sourcePolicy)
                                    val dangers = effectiveDangerActions(plans, cleanEmptyDirs)
                                    confirmFlow = startConfirmFlow(
                                        buildConfirmSequence(dangers, generalSummaryLines(plans, dangers)),
                                    )
                                },
                                onConfirmStep = {
                                    val (next, done) = confirmFlow.confirmCurrent()
                                    confirmFlow = next
                                    if (done) {
                                        val plans = buildPackagePlans(
                                            state.volumes,
                                            conflictPolicy,
                                            sourcePolicy,
                                        )
                                        val executor = packExecutor
                                        if (backgroundPacking) {
                                            // ---- 前台服务（D2b 第 2 项）----
                                            // 请求与执行分离：这里只把「要打什么」交给总线，
                                            // 真正的读字节/写 ZIP 在 Service 里跑，故切后台、
                                            // 旋转屏幕、Activity 被回收都不影响它。
                                            //
                                            // 用当前工作区的 tree URI + 显示名。两者都缺失
                                            // （不该发生 —— 没工作区时 `volumes` 是 mock，
                                            // 用户点确认会被预检拦住）时退回 `rootPath`，
                                            // 让失败发生在 `SafPackExecutor` 里并显示成错误，
                                            // 而不是静默什么都不做。
                                            val treeUri = workspaceState?.handleOrNull()?.treeUri
                                            val rootName = workspaceState?.handleOrNull()?.displayName
                                            if (treeUri == null || rootName == null) {
                                                executionError = unknownErrorText
                                            } else {
                                                executionError = null
                                                try {
                                                    val accepted = PackTaskService.enqueue(
                                                        context = context,
                                                        request = PackTaskRequest(
                                                            treeUri = treeUri,
                                                            rootDisplayName = rootName,
                                                            plans = plans,
                                                            workspaceName = rootName,
                                                        ),
                                                    )
                                                    // `false` = 已有任务在跑。并发写同一批输出路径
                                                    // 会互相覆盖，故必须让用户知道这次没启动。
                                                    if (!accepted) {
                                                        executionError = busyErrorText
                                                    }
                                                } catch (e: Exception) {
                                                    executionError = e.message ?: unknownErrorText
                                                }
                                            }
                                        } else if (executor == null) {
                                            // 没有真实执行器 ⇒ D1 原型的模拟路径。
                                            // 这条分支存在的意义是让既有 UI 测试不必构造
                                            // 平台对象;真实应用永远会注入执行器。
                                            report = executePackagePlans(plans)
                                        } else {
                                            // ---- 真实执行(D2b)----
                                            if (executing) return@PackPreviewPage
                                            // 令牌每次新建:复用会让上次的取消污染这一次。
                                            val token = CancellationToken()
                                            val myGen = ++packRunGen.value
                                            cancelToken = token
                                            executing = true
                                            cancelling = false
                                            progress = null
                                            liveProgressState.value = null
                                            executionError = null
                                            scope.launch {
                                                val outcome = try {
                                                    executePackWithLiveProgress(
                                                        executor = executor,
                                                        plans = plans,
                                                        token = token,
                                                        shouldEmit = { packRunGen.value == myGen },
                                                        onLiveProgress = { p ->
                                                            liveProgressState.value = p
                                                            progress = p?.progress
                                                        },
                                                    )
                                                } finally {
                                                    // 无论成功、被拒、异常还是取消,都必须复位 ——
                                                    // 留在 executing 会让底栏永远停在「取消」,
                                                    // 用户再也点不到「确认打包」。
                                                    if (packRunGen.value == myGen) {
                                                        executing = false
                                                        cancelling = false
                                                        cancelToken = null
                                                        progress = null
                                                        liveProgressState.value = null
                                                    }
                                                }
                                                if (packRunGen.value == myGen) {
                                                    when (outcome) {
                                                        is PackUiOutcome.Done -> report = outcome.report
                                                        is PackUiOutcome.Rejected ->
                                                            executionError = rejectionText(context, outcome)
                                                        is PackUiOutcome.Error ->
                                                            executionError = outcome.message
                                                    }
                                                }
                                            }
                                        }
                                    }
                                },
                                onCancelConfirm = { confirmFlow = confirmFlow.cancel() },
                                onExecute = {},
                                showPlanSection = true,
                                // 执行态:底栏换「取消」+ 上方进度条(见 PackPreviewPage)
                                // 服务路径由独立小组件 [BackgroundPackProgressDialog] 收集逐页进度，
                                // 避免每写一页触发 PackPreviewPage 全树重组。
                                executing = effectiveExecuting,
                                showProgressDialog = !isBackgroundRunning,
                                progress = if (backgroundPacking || isBackgroundRunning) null else progress,
                                liveProgressProvider = if (backgroundPacking || isBackgroundRunning) null else ({ liveProgressState.value }),
                                pageDone = null,
                                pageTotal = null,
                                volumeLabel = null,
                                onCancelExecution = {
                                    if (backgroundPacking || PackTaskBus.isRunning()) {
                                        // 服务侧取消：令牌在总线里，`requestCancel` 会置
                                        // `cancelling = true` 并让执行方在**卷间**停下。
                                        PackTaskBus.requestCancel()
                                    } else {
                                        // 先让界面进入「取消中」,再发信号:反过来的话
                                        // 信号发出去后界面仍可点,存在连点窗口。
                                        cancelling = true
                                        cancelToken?.cancel()
                                    }
                                },
                                cancelling = if (backgroundPacking || isBackgroundRunning) false else cancelling,
                                executionError = executionError,
                                pagePreflight = pagePreflight,
                                onBack = { backStack.popWorkflowStep() },
                                waterfallExpanded = waterfallExpanded,
                                onWaterfallExpandedChange = { waterfallExpanded = it },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (isBackgroundRunning) {
                            BackgroundPackProgressDialog(
                                volumes = state.volumes,
                                onCancel = { PackTaskBus.requestCancel() },
                            )
                        }
                    }
                }
            }
        }

        // ---- 工作流 C 的三个弹窗（2026-10-26 规格 §8.3–§8.5）----
        //
        // 挂在 Column 内的最外层（NavDisplay 之外）：更新动作与「当前停在哪一页」无关 ——
        // 用户在步骤 2 点「更新元数据」时，页签/返回栈都可能变化，弹窗跟着页面走会
        // 出现「页面变了弹窗还浮着」或反过来的错位。
        //
        // 三者互斥且**顺序有讲究**：先确认框，再进度，最后结果。同一帧里至多一个非空
        // （startUpdate 会先清 updateTarget 才置 updating，收尾会先清 updating 才置
        // updateResult），所以这里是三个独立的 if 而不是 when。
        val confirmTarget = updateTarget
        if (confirmTarget != null) {
            CbzUpdateConfirmDialog(
                volumeName = confirmTarget.cbzFileName,
                entryCount = updateEntryCount,
                sizeBytes = updateSizeBytes,
                // 拿到 NoSpace 时**不许**继续 —— 预检的结论是「写了就会失败」，
                // 让它走到执行只会在磁盘上留一个删掉的临时包和多等十几秒。
                onConfirm = {
                    val pre = updatePreflight
                    if (pre is UpdatePreflight.NoSpace) {
                        updateTarget = null
                        updateResult = CbzMetaUpdateOutcome.Failed(UpdateFailure.NoSpace)
                    } else {
                        startUpdate(confirmTarget)
                    }
                },
                onCancel = {
                    updateRequestGen.value++
                    updateTarget = null
                },
            )
        }
        if (updating) {
            CbzUpdateProgressDialog(
                done = updateDone,
                total = updateTotal,
                cancelling = updateCancelling,
                volumeName = updateVolumeName,
                onCancel = {
                    updateCancelling = true
                    updateCancelToken?.cancel()
                },
            )
        }
        val result = updateResult
        if (result != null) {
            CbzUpdateResultDialog(
                outcome = result,
                volumeName = updateVolumeName,
                onDone = { updateResult = null },
            )
        }
    }
}

/**
 * 「上次打包被中断」的提示条（D2b 第 2 项）。
 *
 * ### 为什么不是 `Snackbar`
 * Snackbar 会自动消失（默认 4 秒），而这条消息讲的是**磁盘上可能有不完整的文件** ——
 * 用户可能正在看别的地方，错过就再也看不到了。它必须等到用户主动关掉。
 *
 * ### 为什么不用 `AlertDialog`
 * 它不阻塞任何操作：用户可能只是想先看看库里的内容，或者干脆是别人点了别人的
 * 打包。用模态对话框会强制用户处理一件「可能跟我没关系」的事。
 *
 * ### 为什么不自动删掉可疑文件
 * 中断时刻的真实状态不可知 —— 文件可能是完整的（旧文件被原地覆盖到一半），
 * 也可能是零字节（`createDocument` 刚建好就死了）。自动删除会毁掉可能完好的数据。
 * 这里只陈述事实 + 给出确认，删不删由用户决定（[onDismiss] 只关提示，不碰磁盘）。
 */
@Composable
private fun InterruptedNoticeRow(
    text: String,
    onDismiss: () -> Unit,
    topInset: WindowInsets = WindowInsets(0, 0, 0, 0),
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(TAG_B_INTERRUPTED_NOTICE),
        color = MaterialTheme.colorScheme.errorContainer,
        border = pixFoldSurfaceBorder(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                // top inset 归这条提示：Surface 的 errorContainer 底色跟着铺到屏幕顶边。
                .windowInsetsPadding(topInset)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            WarnLine(
                icon = R.drawable.ic_warning_triangle,
                text = text,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = onDismiss,
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.testTag(TAG_B_INTERRUPTED_DISMISS),
            ) {
                Text(stringResource(R.string.b_interrupted_dismiss))
            }
        }
    }
}

/** 「上次打包被中断」提示条。 */
const val TAG_B_INTERRUPTED_NOTICE = "library-interrupted-notice"

/** 关掉「上次打包被中断」提示。 */
const val TAG_B_INTERRUPTED_DISMISS = "library-interrupted-dismiss"

/**
 * 前台服务打包进度弹窗的独立状态观察容器（P0 #3）。
 *
 * 把 `PackTaskBus.state.collectAsStateWithLifecycle()` 隔离在这个小 Composable 内，
 * 使千页级打包的逐页进度更新只重组弹窗自身，不驱动外层 `LibrarySteps` 与 `PackPreviewPage` 重组。
 */
@Composable
private fun BackgroundPackProgressDialog(
    volumes: List<ComicVolume>,
    onCancel: () -> Unit,
) {
    val busState by PackTaskBus.state.collectAsStateWithLifecycle()
    val running = busState as? PackTaskState.Running ?: return
    // 正在写的卷名（弹窗底部一行）。取 `processed` 指向的那一卷：
    // 用 `dirPath`（含作者前缀）而不是清洗后的 `title`（User said m15457）。
    // 2026-12-16 真机缺陷：`progress.processed` 是**计划列表**（buildPackagePlans 过滤后的
    // included 卷）里的下标，不能拿去索引全量 volumes（只勾 1 卷时显示成了第一卷
    // [A極振り…]）。按同一个过滤（included）后的列表取。
    val includedVolumes = remember(volumes) { volumes.filter { it.included } }
    val volumeLabel = remember(running.progress.processed, includedVolumes) {
        includedVolumes.getOrNull(running.progress.processed)?.dirPath?.takeIf { it.isNotEmpty() }
    }
    PackProgressDialog(
        progress = running.progress,
        pageDone = running.pageDone,
        pageTotal = running.pageTotal,
        onCancel = onCancel,
        cancelling = running.cancelling,
        volumeLabel = volumeLabel,
        pagePhase = running.pagePhase,
    )
}

/**
 * 更新时要显示的**页数**（= `volume.pageCount`）。
 *
 * 2026-12-16 用户指正：之前给的是「页数 + ComicInfo」= 条目数（1600）—— 把 ComicInfo
 * 也算进去了。界面说「页数」就该是 1599。页数为 0 = 未知 ⇒ null：**不编数字**。
 */
internal fun updateEntryCountOf(volume: ComicVolume): Int? =
    if (volume.pageCount > 0) volume.pageCount else null

/** 记录上一次对账的卷列表（普通可变字段，避免组合期写快照状态触发多余重组）。 */
private class LastLibraryVolumes(var volumes: List<ComicVolume>)

/** 记录工作流 B/C 异步协程的运行代数，避免重置或切工作区后迟到结果回写界面。 */
private class LibraryRunGeneration(var value: Int = 0)

/** 仅供测试观测关键节点的重组次数；生产环境下为 null，零运行时开销。 */
internal val LocalRecompositionObserver = staticCompositionLocalOf<((String) -> Unit)?> { null }
