package com.cyanix.pixfold.data.task

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import com.cyanix.pixfold.MainActivity
import com.cyanix.pixfold.R
import com.cyanix.pixfold.data.saf.FilesystemSpaceSource
import com.cyanix.pixfold.data.saf.SafMetaUpdater
import com.cyanix.pixfold.data.saf.SafPackExecutor
import com.cyanix.pixfold.data.saf.outputDirRelOf
import com.cyanix.pixfold.domain.pack.CbzMetaUpdateOutcome
import com.cyanix.pixfold.domain.pack.PackBlocker
import com.cyanix.pixfold.domain.pack.UpdateFailure
import com.cyanix.pixfold.domain.plan.ExecutionReport
import com.cyanix.pixfold.domain.task.CancellationToken
import com.cyanix.pixfold.domain.task.PackStepStage
import com.cyanix.pixfold.domain.task.PackTaskPhase
import com.cyanix.pixfold.domain.task.PackTaskSnapshot
import com.cyanix.pixfold.domain.task.TaskProgress
import com.cyanix.pixfold.domain.task.abbreviateNotificationFileName
import com.cyanix.pixfold.domain.task.computeContinuousFraction
import com.cyanix.pixfold.domain.task.computeTwoPhaseVolumeFraction
import com.cyanix.pixfold.domain.task.currentVolumeIndexOneBased
import com.cyanix.pixfold.domain.task.shouldEmitLiveNotification
import com.cyanix.pixfold.domain.task.shouldEmitProgress
import com.cyanix.pixfold.ui.library.PackUiOutcome
import com.cyanix.pixfold.ui.library.humanBytes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 打包与工作流 C 元数据更新任务的前台服务（D2b「后台任务与进度 · 切后台恢复」+ Live Update）。
 */
class PackTaskService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null
    private lateinit var store: PackTaskStore
    private lateinit var notifications: NotificationManager

    /** `startForeground` 只能成功调一次（重复调用抛 `IllegalStateException`）。 */
    private val foregroundStarted = AtomicBoolean(false)

    @Volatile
    private var activeRunSettled: AtomicBoolean? = null

    @Volatile
    private var activeToken: CancellationToken? = null

    @Volatile
    private var activeReturnTarget: TaskNotificationTarget = TaskNotificationTarget.LegacyLibrary

    @Volatile
    private var activeNotifyTitleRes: Int = R.string.pack_notify_title

    @Volatile
    private var latestPackProgress: TaskProgress = TaskProgress()

    private val throttleLock = Any()
    private var lastLiveFraction: Float? = null
    private var lastLiveEmitAtMillis: Long = 0L

    /**
     * 当前打包任务的快照（`internal` 供 `onTimeout` 离线测试写入）。
     */
    @Volatile
    internal var snapshot: PackTaskSnapshot? = null

    override fun onCreate() {
        super.onCreate()
        store = PackTaskStore(this)
        notifications = getSystemService(NotificationManager::class.java)
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // 必须无条件先 startForeground（5 秒内），避免 ForegroundServiceDidNotStartInTimeException。
        val peeked = PackTaskBus.peekPendingTask()
        val prepTitleRes = when (peeked) {
            is PendingForegroundTask.MetaUpdate -> R.string.meta_update_notify_title
            is PendingForegroundTask.Pack, null -> R.string.pack_notify_title
        }
        val prepTarget = when (peeked) {
            is PendingForegroundTask.MetaUpdate -> peeked.request.returnTarget
            is PendingForegroundTask.Pack -> peeked.request.returnTarget
            null -> TaskNotificationTarget.LegacyLibrary
        }
        val prepTargetFileName = when (peeked) {
            is PendingForegroundTask.MetaUpdate -> peeked.request.targets.firstOrNull()?.plan?.targetDisplayName
            is PendingForegroundTask.Pack -> peeked.request.plans.firstOrNull()?.outputDisplay
            null -> null
        }
        val prepNotification = buildProgressNotification(
            fraction = 0f,
            text = getString(R.string.pack_notify_preparing),
            titleRes = prepTitleRes,
            target = prepTarget,
            titleOverride = prepTargetFileName,
        )
        val startedFresh = startForegroundIfNeeded(prepNotification)

        if (job != null) {
            Log.w(TAG, "已有后台任务在执行，忽略新的启动请求")
            return START_NOT_STICKY
        }

        val pending = PackTaskBus.takePendingTask()
        if (pending == null) {
            Log.w(TAG, "没有待执行的请求，停止服务")
            stopSelf(startId)
            return START_NOT_STICKY
        }

        if (!startedFresh) {
            notifications.notify(NOTIFICATION_ID, prepNotification)
        }
        when (pending) {
            is PendingForegroundTask.Pack -> runPackTask(pending.request, startId)
            is PendingForegroundTask.MetaUpdate -> runMetaUpdateTask(pending.request, startId)
        }
        return START_NOT_STICKY
    }

    private fun resetThrottle() {
        synchronized(throttleLock) {
            lastLiveFraction = null
            lastLiveEmitAtMillis = 0L
        }
    }

    private fun clearStaleFinalNotification() {
        notifications.cancel(FINAL_NOTIFICATION_ID)
    }

    internal fun clearStaleFinalNotificationForTest() = clearStaleFinalNotification()

    private fun runPackTask(request: PackTaskRequest, startId: Int) {
        clearStaleFinalNotification()
        val startedAt = System.currentTimeMillis()
        val taskId = "pack-$startedAt"
        val initialProgress = TaskProgress(total = request.plans.size)
        var snapshot = PackTaskSnapshot(
            taskId = taskId,
            phase = PackTaskPhase.Running,
            startedAtMillis = startedAt,
            updatedAtMillis = startedAt,
            progress = initialProgress,
            outputTargets = request.plans.map { it.outputPath },
        )
        this.snapshot = snapshot
        latestPackProgress = initialProgress
        activeReturnTarget = request.returnTarget
        activeNotifyTitleRes = R.string.pack_notify_title
        resetThrottle()
        store.save(snapshot)

        val executor = SafPackExecutor(this, request.treeUri.toUri(), request.rootDisplayName)
        val token: CancellationToken = PackTaskBus.begin()
        val runSettled = AtomicBoolean(false)
        activeRunSettled = runSettled
        activeToken = token

        var lastEmitted: TaskProgress? = null
        var lastEmitAt = 0L

        job = scope.launch {
            try {
                val outcome = executor.execute(
                    plans = request.plans,
                    token = token,
                    onProgress = { progress ->
                        if (runSettled.get()) return@execute
                        latestPackProgress = progress
                        val now = System.currentTimeMillis()
                        if (shouldEmitProgress(lastEmitted, progress, lastEmitAt, now)) {
                            lastEmitted = progress
                            lastEmitAt = now
                            snapshot = snapshot.withProgress(progress, nowMillis = now)
                            this@PackTaskService.snapshot = snapshot
                            if (runSettled.get()) return@execute
                            store.save(snapshot)
                            PackTaskBus.publish(progress, cancelling = token.isCancelled)
                            synchronized(throttleLock) {
                                lastLiveFraction = progress.fraction
                                lastLiveEmitAtMillis = now
                            }
                            updateNotification(
                                fraction = progress.fraction,
                                text = countsText(progress),
                                target = request.returnTarget,
                                titleRes = R.string.pack_notify_title,
                                titleOverride = request.plans.getOrNull(progress.processed)?.outputDisplay
                                    ?: request.plans.firstOrNull()?.outputDisplay,
                            )
                        }
                    },
                    onPageWritten = { volumeIndex, done, total ->
                        if (runSettled.get()) return@execute
                        PackTaskBus.publishPage(done, total, PagePhase.Writing)
                        emitPackPageNotification(
                            progress = latestPackProgress,
                            pageDone = done,
                            pageTotal = total,
                            phase = PagePhase.Writing,
                            target = request.returnTarget,
                            targetFileName = request.plans.getOrNull(volumeIndex)?.outputDisplay,
                        )
                    },
                    onPageChecked = { volumeIndex, checked, total ->
                        if (runSettled.get()) return@execute
                        PackTaskBus.publishPage(checked, total, PagePhase.Checking)
                        emitPackPageNotification(
                            progress = latestPackProgress,
                            pageDone = checked,
                            pageTotal = total,
                            phase = PagePhase.Checking,
                            target = request.returnTarget,
                            targetFileName = request.plans.getOrNull(volumeIndex)?.outputDisplay,
                        )
                    },
                )
                if (runSettled.compareAndSet(false, true)) {
                    finishPackWith(outcome, snapshot, request, cancelled = token.isCancelled, token = token)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "打包任务异常终止", e)
                if (runSettled.compareAndSet(false, true)) {
                    val detail = e.message ?: e::class.simpleName ?: getString(R.string.pack_error_unknown)
                    store.save(snapshot.finished(PackTaskPhase.Aborted, System.currentTimeMillis(), detail))
                    PackTaskBus.settle(PackTaskSettled.Error(detail), token)
                    notifyFinal(R.string.pack_notify_failed, detail, request.returnTarget)
                }
            } finally {
                if (activeToken === token) activeToken = null
                if (activeRunSettled === runSettled) activeRunSettled = null
                job = null
                stopSelf(startId)
            }
        }
    }

    private fun runMetaUpdateTask(request: UpdateMetadataTaskRequest, startId: Int) {
        clearStaleFinalNotification()
        val total = request.targets.size
        activeReturnTarget = request.returnTarget
        activeNotifyTitleRes = R.string.meta_update_notify_title
        this.snapshot = null
        resetThrottle()

        val space = FilesystemSpaceSource(this)
        val updater = SafMetaUpdater(
            context = this,
            treeUri = request.treeUri.toUri(),
            spaceBytesOf = { space.availableBytesOf(it) },
            dirOfVolume = { vol -> outputDirRelOf(vol.outputDir, request.rootDisplayName) },
        )
        val token: CancellationToken = PackTaskBus.begin()
        val runSettled = AtomicBoolean(false)
        activeRunSettled = runSettled
        activeToken = token

        job = scope.launch {
            val outcomes = LinkedHashMap<String, CbzMetaUpdateOutcome>()
            try {
                for ((idx, entry) in request.targets.withIndex()) {
                    if (runSettled.get()) break
                    if (token.isCancelled) {
                        outcomes[entry.volume.id] = CbzMetaUpdateOutcome.Failed(UpdateFailure.Cancelled)
                        PackTaskBus.publishMetaProgress(
                            doneCount = idx + 1,
                            totalCount = total,
                            currentItemName = entry.displayName,
                            entryDone = null,
                            entryTotal = null,
                            latestOutcomes = outcomes.toMap(),
                        )
                        continue
                    }
                    PackTaskBus.publishMetaProgress(
                        doneCount = idx,
                        totalCount = total,
                        currentItemName = entry.displayName,
                        entryDone = null,
                        entryTotal = null,
                        latestOutcomes = outcomes.toMap(),
                    )
                    emitMetaProgressNotification(
                        doneVolumes = idx,
                        totalVolumes = total,
                        entryDone = null,
                        entryTotal = null,
                        target = request.returnTarget,
                        targetFileName = entry.plan.targetDisplayName,
                    )
                    val result = withContext(Dispatchers.IO) {
                        runCatching {
                            updater.update(
                                plan = entry.plan,
                                volume = entry.volume,
                                shouldStop = { token.isCancelled },
                                onProgress = { entryDone, entryTotal ->
                                    if (!runSettled.get()) {
                                        PackTaskBus.publishMetaProgress(
                                            doneCount = idx,
                                            totalCount = total,
                                            currentItemName = entry.displayName,
                                            entryDone = entryDone,
                                            entryTotal = entryTotal,
                                            latestOutcomes = outcomes.toMap(),
                                        )
                                        emitMetaProgressNotification(
                                            doneVolumes = idx,
                                            totalVolumes = total,
                                            entryDone = entryDone,
                                            entryTotal = entryTotal,
                                            target = request.returnTarget,
                                            targetFileName = entry.plan.targetDisplayName,
                                        )
                                    }
                                },
                            )
                        }.getOrElse { err ->
                            if (err is CancellationException) throw err
                            CbzMetaUpdateOutcome.Failed(
                                reason = UpdateFailure.ReadFailed,
                                detail = err.message ?: err::class.simpleName,
                            )
                        }
                    }
                    outcomes[entry.volume.id] = result
                    PackTaskBus.publishMetaProgress(
                        doneCount = idx + 1,
                        totalCount = total,
                        currentItemName = entry.displayName,
                        entryDone = null,
                        entryTotal = null,
                        latestOutcomes = outcomes.toMap(),
                    )
                    emitMetaProgressNotification(
                        doneVolumes = idx + 1,
                        totalVolumes = total,
                        entryDone = null,
                        entryTotal = null,
                        target = request.returnTarget,
                        targetFileName = entry.plan.targetDisplayName,
                    )
                }
                if (runSettled.compareAndSet(false, true)) {
                    val snapshotOutcomes = outcomes.toMap()
                    val cancelled = token.isCancelled
                    val succeeded = snapshotOutcomes.values.count { it is CbzMetaUpdateOutcome.Updated }
                    val skippedOrCancelled = snapshotOutcomes.values.count {
                        it is CbzMetaUpdateOutcome.Failed && it.reason == UpdateFailure.Cancelled
                    }
                    val failed = snapshotOutcomes.size - succeeded - skippedOrCancelled
                    val body = metaSummaryText(
                        succeeded = succeeded,
                        skippedOrCancelled = skippedOrCancelled,
                        failed = failed,
                        workspaceName = request.workspaceName,
                        singleTargetFileName = request.targets.singleOrNull()?.plan?.targetDisplayName,
                    )
                    PackTaskBus.settle(
                        PackTaskSettled.MetaUpdateDone(outcomes = snapshotOutcomes, cancelled = cancelled),
                        token,
                    )
                    val titleRes = if (cancelled) {
                        R.string.meta_update_notify_cancelled
                    } else {
                        R.string.meta_update_notify_done
                    }
                    notifyFinal(titleRes, body, request.returnTarget)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "批量更新元数据任务异常终止", e)
                if (runSettled.compareAndSet(false, true)) {
                    val detail = e.message ?: e::class.simpleName ?: getString(R.string.pack_error_unknown)
                    PackTaskBus.settle(PackTaskSettled.Error(detail), token)
                    notifyFinal(R.string.meta_update_notify_failed, detail, request.returnTarget)
                }
            } finally {
                if (activeToken === token) activeToken = null
                if (activeRunSettled === runSettled) activeRunSettled = null
                job = null
                stopSelf(startId)
            }
        }
    }

    private fun emitPackPageNotification(
        progress: TaskProgress,
        pageDone: Int,
        pageTotal: Int,
        phase: PagePhase,
        target: TaskNotificationTarget,
        nowMillis: Long = System.currentTimeMillis(),
        targetFileName: String? = null,
    ) {
        val stage = when (phase) {
            PagePhase.Checking -> PackStepStage.Checking
            PagePhase.Writing -> PackStepStage.Writing
        }
        val fraction = computeTwoPhaseVolumeFraction(
            processedItems = progress.processed,
            totalItems = progress.total,
            stage = stage,
            stepDone = pageDone,
            stepTotal = pageTotal,
        )
        val shouldEmit = synchronized(throttleLock) {
            if (shouldEmitLiveNotification(lastLiveFraction, fraction, lastLiveEmitAtMillis, nowMillis)) {
                lastLiveFraction = fraction
                lastLiveEmitAtMillis = nowMillis
                true
            } else {
                false
            }
        }
        if (!shouldEmit) return
        val percent = (fraction.coerceIn(0f, 1f) * 100).toInt()
        val currentIdx = currentVolumeIndexOneBased(progress.processed, progress.total)
        val text = when {
            phase == PagePhase.Checking && progress.total <= 1 ->
                getString(R.string.pack_notify_checking_single, pageDone, pageTotal, percent)
            phase == PagePhase.Checking ->
                getString(R.string.pack_notify_checking_multi, currentIdx, progress.total, pageDone, pageTotal, percent)
            progress.total <= 1 ->
                getString(R.string.pack_notify_writing_single, pageDone, pageTotal, percent)
            else ->
                getString(R.string.pack_notify_writing_multi, currentIdx, progress.total, pageDone, pageTotal, percent)
        }
        updateNotification(
            fraction = fraction,
            text = text,
            target = target,
            titleRes = R.string.pack_notify_title,
            titleOverride = targetFileName,
        )
    }

    internal fun emitPackPageNotificationForTest(
        progress: TaskProgress,
        pageDone: Int,
        pageTotal: Int,
        phase: PagePhase,
        target: TaskNotificationTarget,
        nowMillis: Long,
        targetFileName: String? = null,
    ) = emitPackPageNotification(progress, pageDone, pageTotal, phase, target, nowMillis, targetFileName)

    private fun emitMetaProgressNotification(
        doneVolumes: Int,
        totalVolumes: Int,
        entryDone: Int?,
        entryTotal: Int?,
        target: TaskNotificationTarget,
        nowMillis: Long = System.currentTimeMillis(),
        targetFileName: String? = null,
    ) {
        val fraction = computeContinuousFraction(
            processedItems = doneVolumes,
            totalItems = totalVolumes,
            currentStepDone = entryDone,
            currentStepTotal = entryTotal,
        )
        val shouldEmit = synchronized(throttleLock) {
            if (shouldEmitLiveNotification(lastLiveFraction, fraction, lastLiveEmitAtMillis, nowMillis)) {
                lastLiveFraction = fraction
                lastLiveEmitAtMillis = nowMillis
                true
            } else {
                false
            }
        }
        if (!shouldEmit) return
        val percent = (fraction.coerceIn(0f, 1f) * 100).toInt()
        val currentIdx = currentVolumeIndexOneBased(doneVolumes, totalVolumes)
        val text = when {
            entryDone != null && entryTotal != null && entryTotal > 0 && totalVolumes <= 1 ->
                getString(R.string.meta_update_notify_single_pages, entryDone, entryTotal, percent)
            entryDone != null && entryTotal != null && entryTotal > 0 ->
                getString(R.string.meta_update_notify_counts_pages, currentIdx, totalVolumes, entryDone, entryTotal, percent)
            else ->
                getString(R.string.meta_update_notify_counts, currentIdx, totalVolumes, percent)
        }
        updateNotification(
            fraction = fraction,
            text = text,
            target = target,
            titleRes = R.string.meta_update_notify_title,
            titleOverride = targetFileName,
        )
    }

    internal fun emitMetaProgressNotificationForTest(
        doneVolumes: Int,
        totalVolumes: Int,
        entryDone: Int?,
        entryTotal: Int?,
        target: TaskNotificationTarget,
        nowMillis: Long,
        targetFileName: String? = null,
    ) = emitMetaProgressNotification(doneVolumes, totalVolumes, entryDone, entryTotal, target, nowMillis, targetFileName)

    private fun finishPackWith(
        outcome: PackUiOutcome,
        snapshot: PackTaskSnapshot,
        request: PackTaskRequest,
        cancelled: Boolean,
        token: CancellationToken,
    ) {
        val now = System.currentTimeMillis()
        when (outcome) {
            is PackUiOutcome.Done -> {
                val report = outcome.report
                if (cancelled) {
                    store.save(snapshot.finished(PackTaskPhase.Cancelled, now))
                    PackTaskBus.settle(PackTaskSettled.Cancelled(report), token)
                    notifyFinal(R.string.pack_notify_cancelled, summaryText(report, request), request.returnTarget)
                } else {
                    store.save(snapshot.finished(PackTaskPhase.Finished, now))
                    PackTaskBus.settle(PackTaskSettled.Done(report), token)
                    notifyFinal(R.string.pack_notify_done, summaryText(report, request), request.returnTarget)
                }
            }
            is PackUiOutcome.Rejected -> {
                store.save(snapshot.finished(PackTaskPhase.Rejected, now))
                val message = rejectionMessageOf(outcome)
                PackTaskBus.settle(PackTaskSettled.Rejected(message), token)
                notifyFinal(R.string.pack_notify_rejected, message, request.returnTarget)
            }
            is PackUiOutcome.Error -> {
                store.save(snapshot.finished(PackTaskPhase.Aborted, now, outcome.message))
                PackTaskBus.settle(PackTaskSettled.Error(outcome.message), token)
                notifyFinal(R.string.pack_notify_failed, outcome.message, request.returnTarget)
            }
        }
    }

    private fun rejectionMessageOf(outcome: PackUiOutcome.Rejected): String {
        val blocker = outcome.preflight.blockers.firstOrNull()
            ?: return getString(R.string.pack_error_unknown)
        return when (blocker) {
            is PackBlocker.SpaceInsufficient -> getString(
                R.string.pack_error_space,
                humanBytes(blocker.shortfallBytes),
                humanBytes(blocker.space.availableBytes),
            )
            is PackBlocker.OutputNameCollision -> resources.getQuantityString(
                R.plurals.pack_error_collision,
                blocker.collidingCount,
                blocker.collidingCount,
                blocker.outputPath,
            )
        }
    }

    internal fun summaryText(report: ExecutionReport, request: PackTaskRequest): String {
        val singleEntry = report.entries.singleOrNull()
        if (singleEntry != null && report.succeededCount == 1 && report.skippedCount == 0 && report.failedCount == 0) {
            val savedName = singleEntry.createdPath
                ?.substringAfterLast('/')
                ?.takeIf { it.isNotBlank() }
                ?: request.plans.firstOrNull()?.outputDisplay?.takeIf { it.isNotBlank() }
                ?: singleEntry.label
            if (savedName.isNotBlank()) {
                return getString(R.string.pack_notify_done_single, abbreviateNotificationFileName(savedName))
            }
        }
        return getString(
            R.string.task_done_summary,
            request.workspaceName,
            report.succeededCount,
            report.skippedCount,
            report.failedCount,
        )
    }

    private fun metaSummaryText(
        succeeded: Int,
        skippedOrCancelled: Int,
        failed: Int,
        workspaceName: String,
        singleTargetFileName: String?,
    ): String {
        if (succeeded == 1 && skippedOrCancelled == 0 && failed == 0 && !singleTargetFileName.isNullOrBlank()) {
            return getString(R.string.meta_update_notify_done_single, abbreviateNotificationFileName(singleTargetFileName))
        }
        return getString(
            R.string.task_done_summary,
            workspaceName,
            succeeded,
            skippedOrCancelled,
            failed,
        )
    }

    internal fun metaSummaryTextForTest(
        succeeded: Int,
        skippedOrCancelled: Int,
        failed: Int,
        workspaceName: String,
        singleTargetFileName: String?,
    ): String = metaSummaryText(succeeded, skippedOrCancelled, failed, workspaceName, singleTargetFileName)

    // ---- 通知 ----

    private fun createChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.pack_notify_channel),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = getString(R.string.pack_notify_channel_desc)
            setSound(null, null)
            enableVibration(false)
        }
        notifications.createNotificationChannel(channel)
        notifications.deleteNotificationChannel(LEGACY_CHANNEL_ID)
    }

    private fun startForegroundIfNeeded(notification: Notification): Boolean {
        if (!foregroundStarted.compareAndSet(false, true)) return false
        startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        return true
    }

    private fun updateNotification(
        fraction: Float,
        text: String,
        target: TaskNotificationTarget = TaskNotificationTarget.LegacyLibrary,
        titleRes: Int = R.string.pack_notify_title,
        titleOverride: String? = null,
    ) {
        val notification = buildProgressNotification(
            fraction = fraction,
            text = text,
            titleRes = titleRes,
            target = target,
            titleOverride = titleOverride,
        )
        if (!foregroundStarted.get()) {
            startForegroundIfNeeded(notification)
            return
        }
        notifications.notify(NOTIFICATION_ID, notification)
    }

    /** [updateNotification] 的测试入口。 */
    internal fun updateNotificationForTest(
        fraction: Float,
        text: String,
        target: TaskNotificationTarget = TaskNotificationTarget.LegacyLibrary,
    ) = updateNotification(fraction, text, target = target)

    private fun buildProgressNotification(
        fraction: Float,
        text: String,
        titleRes: Int = R.string.pack_notify_title,
        target: TaskNotificationTarget = TaskNotificationTarget.LegacyLibrary,
        titleOverride: String? = null,
    ): Notification {
        val resolvedTitle = titleOverride
            ?.let(::abbreviateNotificationFileName)
            ?.takeIf { it.isNotEmpty() }
            ?: getString(titleRes)
        return OngoingProgressNotification.build(
            context = this,
            channelId = CHANNEL_ID,
            smallIcon = R.drawable.ic_pack_progress,
            title = resolvedTitle,
            text = text,
            fraction = fraction,
            shortText = "${(fraction.coerceIn(0f, 1f) * 100).toInt()}%",
            contentIntent = openAppIntent(target),
        )
    }

    /**
     * 发「结束通知」（使用独立的 [FINAL_NOTIFICATION_ID] 与 `task_done` 渠道）。
     */
    internal fun notifyFinal(
        titleRes: Int,
        body: String,
        target: TaskNotificationTarget = TaskNotificationTarget.LegacyLibrary,
    ) {
        notifications.notify(
            FINAL_NOTIFICATION_ID,
            TaskCompletionNotification.build(
                context = this,
                smallIcon = R.drawable.ic_pack_progress,
                title = getString(titleRes),
                body = body,
                contentIntent = openAppIntent(target),
            ),
        )
        notifications.cancel(NOTIFICATION_ID)
    }

    private fun openAppIntent(target: TaskNotificationTarget): PendingIntent {
        val (requestCode, intent) = when (target) {
            TaskNotificationTarget.LegacyLibrary -> 0 to Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(MainActivity.EXTRA_OPEN_LIBRARY_PACK, true)
            }
            TaskNotificationTarget.ResumeCurrentScreen -> 1 to Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
        }
        return PendingIntent.getActivity(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun countsText(progress: TaskProgress): String {
        val currentIdx = currentVolumeIndexOneBased(progress.processed, progress.total)
        val percent = (progress.fraction.coerceIn(0f, 1f) * 100).toInt()
        return getString(R.string.pack_notify_counts, currentIdx, progress.total, percent)
    }

    override fun onDestroy() {
        val token = activeToken
        val unsettled = activeRunSettled?.compareAndSet(false, true) == true
        activeToken = null
        activeRunSettled = null
        scope.cancel()
        if (token != null && unsettled) {
            PackTaskBus.onServiceGone(token)
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onTimeout(startId: Int) {
        handleTimeout()
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        handleTimeout()
    }

    private fun handleTimeout() {
        Log.w(TAG, "前台服务超时，系统即将回收；主动收尾以免任务状态永远停在 Running")
        val now = System.currentTimeMillis()
        val detail = getString(R.string.pack_error_timeout)
        val token = activeToken
        val target = activeReturnTarget
        val failTitleRes = if (activeNotifyTitleRes == R.string.meta_update_notify_title) {
            R.string.meta_update_notify_failed
        } else {
            R.string.pack_notify_failed
        }
        val shouldSettle = activeRunSettled?.compareAndSet(false, true) ?: true
        activeToken = null
        PackTaskBus.requestCancel()
        if (shouldSettle) {
            val _ = runCatching {
                snapshot?.let { store.save(it.finished(PackTaskPhase.Aborted, now, detail)) }
                val settled = PackTaskSettled.Error(detail)
                if (token != null) {
                    PackTaskBus.settle(settled, token)
                } else {
                    PackTaskBus.settle(settled)
                }
                notifyFinal(failTitleRes, detail, target)
            }
        }
        job?.cancel()
        stopSelf()
    }

    companion object {
        private const val TAG = "PackTaskService"
        const val CHANNEL_ID = "pack_task_live"
        private const val LEGACY_CHANNEL_ID = "pack_task"
        const val NOTIFICATION_ID = 4101
        const val FINAL_NOTIFICATION_ID = 4102

        /**
         * 请求执行一次打包任务。
         */
        fun enqueue(context: Context, request: PackTaskRequest): Boolean {
            val token = PackTaskBus.requestStartToken(request) ?: return false
            try {
                ContextCompat.startForegroundService(
                    context,
                    Intent(context, PackTaskService::class.java),
                )
            } catch (t: Throwable) {
                Log.e(TAG, "启动前台打包服务失败，回滚总线状态", t)
                PackTaskBus.abortStart(token)
                throw t
            }
            return true
        }

        /**
         * 请求执行一次工作流 C 批量更新元数据任务。
         */
        fun enqueueMetaUpdate(context: Context, request: UpdateMetadataTaskRequest): Boolean {
            val token = PackTaskBus.requestStartMetaUpdateToken(request) ?: return false
            try {
                ContextCompat.startForegroundService(
                    context,
                    Intent(context, PackTaskService::class.java),
                )
            } catch (t: Throwable) {
                Log.e(TAG, "启动前台元数据更新服务失败，回滚总线状态", t)
                PackTaskBus.abortStart(token)
                throw t
            }
            return true
        }
    }
}
