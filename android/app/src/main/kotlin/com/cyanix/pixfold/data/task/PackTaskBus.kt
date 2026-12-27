package com.cyanix.pixfold.data.task

import com.cyanix.pixfold.domain.bench.BatchCbzVolumeDiff
import com.cyanix.pixfold.domain.pack.CbzMetaUpdateOutcome
import com.cyanix.pixfold.domain.plan.VolumePackPlan
import com.cyanix.pixfold.domain.task.CancellationToken
import com.cyanix.pixfold.domain.task.TaskProgress
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * 打包与元数据更新前台任务的进程内状态总线（D2b「切后台恢复」+ Live Update）。
 *
 * 与落盘快照（[PackTaskSnapshot]）的分工：
 * - **快照**回答「上次跑到哪」（跨进程、跨重启，只留最小事实）；
 * - **本状态**回答「现在在跑什么、进度多少、结果是什么」（只在进程内，含完整报告）。
 *
 * `Pack` 与 `UpdateMetadata` 共用单槽互斥：同时只允许一个写盘任务在途。
 */
object PackTaskBus {

    private val mutableState = MutableStateFlow<PackTaskState>(PackTaskState.Idle)

    /** UI 观察这个。首帧是 [PackTaskState.Idle]。 */
    val state: StateFlow<PackTaskState> = mutableState.asStateFlow()

    /** 等待被 Service 取走的统一任务请求。只在受理与 [takePendingTask] 之间非空。 */
    @Volatile
    private var pendingTask: PendingForegroundTask? = null

    /** 当前任务的取消令牌。 */
    @Volatile
    private var currentToken: CancellationToken? = null

    /**
     * 请求启动一次打包任务。
     *
     * @return 是否接受。已有任务在跑时返回 `false`（并发写盘会互相覆盖）。
     */
    @Synchronized
    fun requestStart(request: PackTaskRequest): Boolean = requestStartToken(request) != null

    /**
     * 内部入口：受理打包请求并返回本次任务的 [CancellationToken]（已有任务在跑时返回 `null`）。
     */
    @Synchronized
    internal fun requestStartToken(request: PackTaskRequest): CancellationToken? {
        if (mutableState.value is PackTaskState.Running) return null
        val token = CancellationToken()
        pendingTask = PendingForegroundTask.Pack(request)
        currentToken = token
        mutableState.value = PackTaskState.Running(
            progress = TaskProgress(total = request.plans.size),
            cancelling = false,
            ownerTag = request.ownerTag,
            kind = ForegroundTaskKind.Pack,
            currentItemName = request.plans.firstOrNull()?.outputPath,
        )
        return token
    }

    /**
     * 内部入口：受理工作流 C 批量更新元数据请求并返回本次任务的 [CancellationToken]。
     */
    @Synchronized
    internal fun requestStartMetaUpdateToken(request: UpdateMetadataTaskRequest): CancellationToken? {
        if (mutableState.value is PackTaskState.Running) return null
        val token = CancellationToken()
        pendingTask = PendingForegroundTask.MetaUpdate(request)
        currentToken = token
        mutableState.value = PackTaskState.Running(
            progress = TaskProgress(total = request.targets.size),
            cancelling = false,
            ownerTag = request.ownerTag,
            kind = ForegroundTaskKind.UpdateMetadata,
            currentItemName = request.targets.firstOrNull()?.displayName,
        )
        return token
    }

    /**
     * 启动前台服务失败时的原子回滚：仅当仍处于本次 [token] 对应的 `Running` 态时，
     * 清空待取请求、取消令牌并退回 [PackTaskState.Idle]。
     */
    @Synchronized
    internal fun abortStart(token: CancellationToken) {
        if (currentToken !== token) return
        token.cancel()
        pendingTask = null
        currentToken = null
        mutableState.update { current ->
            if (current is PackTaskState.Running) PackTaskState.Idle else current
        }
    }

    /** 查看待执行任务类型（不消费），用于 Service 首帧 `startForeground` 选对标题与目标。 */
    @Synchronized
    internal fun peekPendingTask(): PendingForegroundTask? = pendingTask

    /** Service 侧取统一任务请求。取走后清空，保证一次请求只被启动一次。 */
    @Synchronized
    fun takePendingTask(): PendingForegroundTask? {
        val task = pendingTask
        pendingTask = null
        return task
    }

    /**
     * 兼容入口：仅当待取任务是 [PendingForegroundTask.Pack] 时取出并清空，
     * 不会误吞排队的 `MetaUpdate` 任务。
     */
    @Synchronized
    fun takeRequest(): PackTaskRequest? {
        val pack = pendingTask as? PendingForegroundTask.Pack ?: return null
        pendingTask = null
        return pack.request
    }

    /**
     * Service 开始执行，返回本次任务的取消令牌。
     */
    @Synchronized
    fun begin(): CancellationToken = currentToken ?: CancellationToken().also { currentToken = it }

    /** 当前令牌（Service 内部取用；任务未开始时为 null）。 */
    fun currentToken(): CancellationToken? = currentToken

    /** 服务已销毁（`onDestroy`）。把运行中状态标成中断，避免 UI 永远显示「正在运行」。 */
    @Synchronized
    fun onServiceGone() {
        pendingTask = null
        currentToken = null
        mutableState.update { current ->
            val running = current as? PackTaskState.Running ?: return@update current
            PackTaskState.Settled(
                outcome = PackTaskSettled.Error(
                    "后台任务被系统中断（进度 ${running.progress.processed}/${running.progress.total}）",
                ),
                ownerTag = running.ownerTag,
                kind = running.kind,
            )
        }
    }

    /**
     * 令牌绑定的服务销毁通知：仅当总线仍指向该次任务的 [token] 时才标记中断，
     * 防止上一轮已收尾的旧服务 `onDestroy` 晚到并误杀新一轮刚入队的任务。
     */
    @Synchronized
    internal fun onServiceGone(token: CancellationToken) {
        if (currentToken !== token) return
        onServiceGone()
    }

    /**
     * 打包进度推进（由 Service 节流后调用）。
     */
    fun publish(
        progress: TaskProgress,
        cancelling: Boolean,
        pageDone: Int? = null,
        pageTotal: Int? = null,
    ) {
        mutableState.update { current ->
            val running = current as? PackTaskState.Running ?: return@update current
            running.copy(
                progress = progress,
                cancelling = cancelling || running.cancelling,
                pageDone = pageDone,
                pageTotal = pageTotal,
            )
        }
    }

    /**
     * 只更新当前卷的页进度，不动卷进度。
     */
    fun publishPage(pageDone: Int, pageTotal: Int, phase: PagePhase = PagePhase.Writing) {
        mutableState.update { current ->
            val running = current as? PackTaskState.Running ?: return@update current
            running.copy(pageDone = pageDone, pageTotal = pageTotal, pagePhase = phase)
        }
    }

    /**
     * 工作流 C 元数据更新进度推进（卷进度 + 当前卷条目进度 + 已完成单卷结果快照）。
     */
    fun publishMetaProgress(
        doneCount: Int,
        totalCount: Int,
        currentItemName: String?,
        entryDone: Int? = null,
        entryTotal: Int? = null,
        latestOutcomes: Map<String, CbzMetaUpdateOutcome> = emptyMap(),
    ) {
        mutableState.update { current ->
            val running = current as? PackTaskState.Running ?: return@update current
            running.copy(
                progress = TaskProgress(total = totalCount, done = doneCount),
                currentItemName = currentItemName,
                pageDone = entryDone,
                pageTotal = entryTotal,
                pagePhase = PagePhase.Writing,
                metaOutcomes = latestOutcomes,
            )
        }
    }

    /** 用户点了取消。 */
    fun requestCancel() {
        currentToken?.cancel()
        mutableState.update { current ->
            val running = current as? PackTaskState.Running ?: return@update current
            running.copy(cancelling = true)
        }
    }

    /** 任务收尾。保留当前 `Running` 态上的 `ownerTag` 与 `kind`。 */
    @Synchronized
    fun settle(outcome: PackTaskSettled) {
        currentToken = null
        val prev = mutableState.value as? PackTaskState.Running
        mutableState.value = PackTaskState.Settled(
            outcome = outcome,
            ownerTag = prev?.ownerTag,
            kind = prev?.kind ?: ForegroundTaskKind.Pack,
        )
    }

    /** 令牌绑定的任务收尾：仅当总线仍指向该次任务的 [token] 时才写入终态。 */
    @Synchronized
    internal fun settle(outcome: PackTaskSettled, token: CancellationToken) {
        if (currentToken !== token) return
        settle(outcome)
    }

    /**
     * 消费掉上一次的结果（把 `Settled` 拨回 `Idle`）。
     */
    fun consumeResult() {
        mutableState.update { current ->
            if (current is PackTaskState.Settled) PackTaskState.Idle else current
        }
    }

    /**
     * 仅当终态属于 [ownerTag] 时原子消费并返回结局，防止多入口抢消费或重组重复记账。
     */
    @Synchronized
    fun consumeResultFor(ownerTag: String): PackTaskSettled? {
        val settled = mutableState.value as? PackTaskState.Settled ?: return null
        if (settled.ownerTag != ownerTag) return null
        mutableState.value = PackTaskState.Idle
        return settled.outcome
    }

    /** 进程内是否有任务正在跑。 */
    fun isRunning(): Boolean = mutableState.value is PackTaskState.Running

    /** 仅供测试：把总线拨回初始态。 */
    @Synchronized
    internal fun resetForTest() {
        pendingTask = null
        currentToken = null
        mutableState.value = PackTaskState.Idle
    }
}

/** 前台服务执行的任务类型。 */
enum class ForegroundTaskKind {
    Pack,
    UpdateMetadata,
}

/** 点通知后的回跳策略。 */
enum class TaskNotificationTarget {
    /** 兼容已退役的旧三步页测试入口（带 `EXTRA_OPEN_LIBRARY_PACK = true`）。 */
    LegacyLibrary,

    /** 恢复到用户当前所在页面（不带 `EXTRA_OPEN_LIBRARY_PACK`，避免拉回旧 `LibraryRoute`）。 */
    ResumeCurrentScreen,
}

/** 待服务取走的统一任务请求。 */
sealed interface PendingForegroundTask {
    data class Pack(val request: PackTaskRequest) : PendingForegroundTask
    data class MetaUpdate(val request: UpdateMetadataTaskRequest) : PendingForegroundTask
}

/**
 * 打包与元数据更新任务的生命周期状态（进程内）。
 */
sealed interface PackTaskState {

    /** 没有任务（含「上一次结果已被消费」）。 */
    data object Idle : PackTaskState

    /**
     * 正在执行。
     */
    data class Running(
        val progress: TaskProgress,
        val cancelling: Boolean,
        val pageDone: Int? = null,
        val pageTotal: Int? = null,
        /** 页级进度现在处于哪个阶段：检查缺页 / 写入。 */
        val pagePhase: PagePhase = PagePhase.Writing,
        val ownerTag: String? = null,
        val kind: ForegroundTaskKind = ForegroundTaskKind.Pack,
        val currentItemName: String? = null,
        val metaOutcomes: Map<String, CbzMetaUpdateOutcome> = emptyMap(),
    ) : PackTaskState

    /** 已收尾。结果要被对应宿主通过 [PackTaskBus.consumeResultFor] 或 [PackTaskBus.consumeResult] 取走。 */
    data class Settled(
        val outcome: PackTaskSettled,
        val ownerTag: String? = null,
        val kind: ForegroundTaskKind = ForegroundTaskKind.Pack,
    ) : PackTaskState
}

/**
 * 前台任务的结局（平台层内部类型）。
 */
sealed interface PackTaskSettled {

    /** 打包跑完了（可能有失败的卷）。 */
    data class Done(val report: com.cyanix.pixfold.domain.plan.ExecutionReport) : PackTaskSettled

    /** 用户取消打包。`report` 是中断时的部分结果。 */
    data class Cancelled(val report: com.cyanix.pixfold.domain.plan.ExecutionReport) : PackTaskSettled

    /** 工作流 C 批量更新元数据结束（含取消时已处理项与未执行项结果）。 */
    data class MetaUpdateDone(
        val outcomes: Map<String, CbzMetaUpdateOutcome>,
        val cancelled: Boolean,
    ) : PackTaskSettled

    /** 预检拒绝，一个字节都没写。 */
    data class Rejected(val message: String) : PackTaskSettled

    /** 执行器自身故障。 */
    data class Error(val message: String) : PackTaskSettled
}

/**
 * 一次打包请求的完整输入。
 */
data class PackTaskRequest(
    /** 工作区根的 tree URI 字符串（`WorkspaceHandle.treeUri`）。 */
    val treeUri: String,

    /** 工作区根的显示名，用于把 `outputDir` 反解成相对路径。 */
    val rootDisplayName: String,

    /** 待执行的卷计划（含每卷的页列表与 `uri`）。 */
    val plans: List<VolumePackPlan>,

    /** 通知与恢复提示里给用户看的名字（工作区显示名）。 */
    val workspaceName: String,

    /** 发起方标识（用于单槽共享总线上精准消费终态）。 */
    val ownerTag: String? = null,

    /** 点通知回跳目标。默认保持兼容旧 `LibraryRoute` 测试路径。 */
    val returnTarget: TaskNotificationTarget = TaskNotificationTarget.LegacyLibrary,
)

/**
 * 工作流 C 批量更新 CBZ 元数据请求的完整输入。
 */
data class UpdateMetadataTaskRequest(
    val treeUri: String,
    val rootDisplayName: String,
    val targets: List<BatchCbzVolumeDiff>,
    val workspaceName: String,
    val ownerTag: String = "batch_meta_update",
    val returnTarget: TaskNotificationTarget = TaskNotificationTarget.ResumeCurrentScreen,
)

/**
 * 页级进度所处阶段：
 * - [Checking] = 探测「每页能不能打开」；
 * - [Writing] = 真正写页。
 */
enum class PagePhase { Checking, Writing }
