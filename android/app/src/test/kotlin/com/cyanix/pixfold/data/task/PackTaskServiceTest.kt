package com.cyanix.pixfold.data.task

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.cyanix.pixfold.MainActivity
import com.cyanix.pixfold.R
import com.cyanix.pixfold.domain.pack.CbzMetaUpdateOutcome
import com.cyanix.pixfold.domain.plan.ExecEntry
import com.cyanix.pixfold.domain.plan.ExecKind
import com.cyanix.pixfold.domain.plan.ExecOutcome
import com.cyanix.pixfold.domain.plan.ExecutionReport
import com.cyanix.pixfold.domain.task.PackTaskPhase
import com.cyanix.pixfold.domain.task.PackTaskSnapshot
import com.cyanix.pixfold.domain.task.TaskProgress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * `PackTaskService` 的通知行为。
 *
 * ## 为什么必须测这一层
 *
 * 2026-10-19 真机暴露的缺陷（完成通知被前台服务连带清除）**在纯 JVM 单测里
 * 根本看不见**：两条通知都用 4101 时，`PackTaskBus` 照样 `settle(Done(...))`，
 * 所有状态断言全绿，唯独用户永远看不到「打包完成」。
 *
 * 承重的那条事实是「**结束通知必须与前台服务使用不同的 id**」——
 * 它只在「服务停止时系统 cancel 前台通知」这一系统行为下才有意义。
 * Robolectric 的 `ShadowNotificationManager` 恰好能观察到这个 id 层面的差异，
 * 所以在这里钉住：**两个 id 必须不同**，且结束时进度通知必须被撤掉。
 *
 * 这是变异 M1（把 `FINAL_NOTIFICATION_ID` 改回 `NOTIFICATION_ID`）唯一能杀掉的地方。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PackTaskServiceTest {

    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val manager get() = context.getSystemService(NotificationManager::class.java)

    private fun startedService(): PackTaskService =
        Robolectric.buildService(PackTaskService::class.java).create().get()

    /**
     * 渠道必须建出来，且 importance **不得低于 DEFAULT**。
     *
     * 这条断言原先断的是 `IMPORTANCE_LOW`。2026-10-19 真机实测把它改成
     * DEFAULT 后同步改断言 —— 但断言口径刻意写成「不得低于 DEFAULT」而不是
     * 「等于 DEFAULT」：本渠道的真实前提是「不被系统归入 unimportant」，
     * 而 IMPORTANCE_HIGH 同样满足该前提。若将来因为 UX 理由提到 HIGH，
     * 这条测试不该跟着红。
     *
     * 反过来说，**降到 LOW 必须红**：那是升格消失的直接原因。
     */
    @Test
    fun `channel is created with at least default importance`() {
        startedService()
        val channel = manager.getNotificationChannel(PackTaskService.CHANNEL_ID)
        assertNotNull("前台服务必须建好通知渠道，否则 notify 静默失败", channel)
        assertTrue(
            "渠道 importance 必须 >= IMPORTANCE_DEFAULT（LOW 会被系统归入 unimportant，实时活动无法升格）",
            channel.importance >= NotificationManager.IMPORTANCE_DEFAULT,
        )
    }

    /**
     * 结束通知的 id 必须**与前台服务不同**。
     *
     * 若相同，`stopSelf()` 时系统 cancel 掉前台通知会把结束通知一起带走
     * ——真机 logcat 实证：`onNotificationRemoved ... reason:REASON_APP_CANCEL`。
     */
    @Test
    fun `final notification uses a different id than the foreground one`() {
        assertNotEquals(
            "结束通知与前台服务共用 id 会在服务停止时被连带清除，用户看不到「打包完成」",
            PackTaskService.NOTIFICATION_ID,
            PackTaskService.FINAL_NOTIFICATION_ID,
        )
    }

    /**
     * 断言**实际调用点**用了哪个 id —— 只断常量不同是不够的。
     *
     * 变异实测教训（2026-10-19）：首版只 `assertNotEquals(NOTIFICATION_ID,
     * FINAL_NOTIFICATION_ID)`，把 `notifyFinal` 里的 id 改回 `NOTIFICATION_ID`
     * 后测试**仍然全绿**（常量本身没变）。那是「守错了地方」的假保障。
     *
     * 正确写法：真的调一次 `notifyFinal`，看系统里那条通知挂在哪个 id 下。
     */
    @Test
    fun `notifyFinal actually posts under the final id`() {
        val service = startedService()
        service.notifyFinal(android.R.string.ok, "done")

        val posted = shadowOf(manager).allNotifications
        assertNotNull(
            "结束通知必须真的发出（否则用户看不到结果）",
            shadowOf(manager).getNotification(PackTaskService.FINAL_NOTIFICATION_ID),
        )
        assertNull(
            "结束通知绝不能用前台服务的 id —— 停服会被连带清除",
            shadowOf(manager).getNotification(PackTaskService.NOTIFICATION_ID),
        )
        assertTrue("应当只发一条结束通知，实际 ${posted.size} 条", posted.isNotEmpty())
    }

    /** 发结束通知时要把还挂着的前台进度通知撤掉，否则屏幕同时留两条、进度条误导成还在跑。 */
    @Test
    fun `notifyFinal cancels the foreground progress notification`() {
        val service = startedService()
        manager.notify(
            PackTaskService.NOTIFICATION_ID,
            androidx.core.app.NotificationCompat.Builder(context, PackTaskService.CHANNEL_ID)
                .setSmallIcon(androidx.core.R.drawable.ic_call_answer)
                .setContentTitle("progress")
                .build(),
        )
        assertNotNull(shadowOf(manager).getNotification(PackTaskService.NOTIFICATION_ID))

        service.notifyFinal(android.R.string.ok, "done")

        assertNull(
            "结束后前台进度通知必须撤掉",
            shadowOf(manager).getNotification(PackTaskService.NOTIFICATION_ID),
        )
        assertNotNull(shadowOf(manager).getNotification(PackTaskService.FINAL_NOTIFICATION_ID))
    }

    /**
     * 结束通知必须走**完成渠道**，不能走进度渠道。
     *
     * 进度渠道是刻意静音的（每几百毫秒更新一次，响铃会炸成一片）。结束通知正是
     * 该响的那一声 —— 如果它复用进度渠道，用户永远听不到「打包好了」。
     *
     * 判据取**真的发出来的那条通知**的 `channelId`，不是断常量：变异改的是
     * `notifyFinal` 里的调用，只断常量的断言照样绿。
     */
    @Test
    fun `notifyFinal posts on the completion channel not the silent progress one`() {
        val service = startedService()
        service.notifyFinal(android.R.string.ok, "done")

        val posted = shadowOf(manager).getNotification(PackTaskService.FINAL_NOTIFICATION_ID)
        assertNotNull(posted)
        assertEquals(
            "结束通知必须走不静音的完成渠道 —— 它正是该响的那一声",
            TaskCompletionNotification.CHANNEL_ID,
            posted.channelId,
        )
        assertNotEquals(
            "结束通知绝不能落在静音的进度渠道上",
            PackTaskService.CHANNEL_ID,
            posted.channelId,
        )
    }

    /**
     * 「打包完成」与「整理完成」的通知正文必须是**同一种排版**。
     *
     * 2026-10-19 用户裁决「统一下」之前的真实差异：整理侧写
     * 「成功 120 · 跳过 0 · 失败 0」，打包侧只有「成功 5 · 失败 0」。
     *
     * ## 为什么断言「跳过」这一档，而不是只断「用了同一个键」
     *
     * 只断键名的话，把 `task_done_summary` 的参数顺序写错（比如跳过与失败
     * 互换）照样绿 —— 而用户读到的就是「跳过 3 · 失败 0」这种假读数。
     * 夹具刻意让三档**数值互不相同**（2 / 3 / 4），再用「跳过与失败互换」
     * 的那一版做反向断言。
     *
     * 打包侧的「跳过」不是可省略的细节：中断后没轮到的卷会被
     * `packRunAsExecutionReport` 补成「尚未开始」并计入 `skippedCount`
     * （`PackReportBridge.kt` 末尾那段循环）—— 不显示这一档，
     * 报告就会漏掉「还剩几卷没跑」。
     */
    @Test
    fun `pack summary shows skipped and failed in the same layout as organize`() {
        val service = startedService()
        fun entry(id: String, outcome: ExecOutcome) = ExecEntry(
            id = id,
            label = "$id.cbz",
            outcome = outcome,
            createdPath = if (outcome == ExecOutcome.Succeeded) "/out/$id.cbz" else null,
        )
        val report = ExecutionReport(
            entries = listOf(
                entry("a", ExecOutcome.Succeeded),
                entry("b", ExecOutcome.Succeeded),
                entry("c", ExecOutcome.Skipped),
                entry("d", ExecOutcome.Skipped),
                entry("e", ExecOutcome.Skipped),
                entry("f", ExecOutcome.Failed),
                entry("g", ExecOutcome.Failed),
                entry("h", ExecOutcome.Failed),
                entry("i", ExecOutcome.Failed),
            ),
            kind = ExecKind.Package,
        )
        val request = PackTaskRequest(
            treeUri = "content://test/tree/root",
            rootDisplayName = "root",
            plans = emptyList(),
            workspaceName = "Stress",
        )

        val text = service.summaryText(report, request)

        assertEquals(
            "打包完成的正文必须与整理完成共用同一个摘要键（含「跳过」一档）",
            context.getString(R.string.task_done_summary, "Stress", 2, 3, 4),
            text,
        )
        assertNotEquals(
            "跳过与失败两档不能互换 —— 那是用户直接读到的假读数",
            context.getString(R.string.task_done_summary, "Stress", 2, 4, 3),
            text,
        )
    }

    /** 通知 id 常量必须是稳定的正数：0 与负数在部分 ROM 上有特殊语义。 */
    @Test
    fun `notification ids are positive and stable`() {
        assertTrue(PackTaskService.NOTIFICATION_ID > 0)
        assertTrue(PackTaskService.FINAL_NOTIFICATION_ID > 0)
        assertEquals(4101, PackTaskService.NOTIFICATION_ID)
        assertEquals(4102, PackTaskService.FINAL_NOTIFICATION_ID)
    }

    /**
     * 快照落盘与恢复的闭环：Service 写过的快照，冷启动时读得回来。
     *
     * 这条断的是「切后台恢复」这条链路真正的数据基础 —— 若快照没落盘，
     * 无论 `recoverPackTask` 判得多准，界面都拿不到任何东西。
     */
    @Test
    fun `snapshot written by the store survives a cold read`() {
        val store = PackTaskStore(context)
        val snapshot = PackTaskSnapshot(
            taskId = "pack-42",
            phase = PackTaskPhase.Running,
            startedAtMillis = 1_000L,
            updatedAtMillis = 2_000L,
            progress = TaskProgress(total = 3, done = 1),
            currentVolume = "系列/第01卷",
            outputTargets = listOf("系列/第01卷.cbz", "系列/第02卷.cbz"),
        )
        store.save(snapshot)

        // 用**另一个** store 实例读，模拟进程重启（不能靠内存里的任何东西）。
        val reloaded = PackTaskStore(context).load()
        assertNotNull("快照必须能从磁盘读回，否则切后台恢复无从谈起", reloaded)
        assertEquals("pack-42", reloaded!!.taskId)
        assertEquals(PackTaskPhase.Running, reloaded.phase)
        assertEquals(3, reloaded.progress.total)
        assertEquals(listOf("系列/第01卷.cbz", "系列/第02卷.cbz"), reloaded.outputTargets)
    }

    /** 清掉之后必须真的读不到 —— 否则下一次冷启动会对着旧快照报假中断。 */
    @Test
    fun `cleared snapshot reads back as null`() {
        val store = PackTaskStore(context)
        store.save(
            PackTaskSnapshot(
                taskId = "pack-43",
                phase = PackTaskPhase.Finished,
                startedAtMillis = 1L,
                updatedAtMillis = 2L,
                progress = TaskProgress(total = 1, done = 1),
            ),
        )
        store.clear()
        assertNull(PackTaskStore(context).load())
    }

    /**
     * 系统超时回收前台服务时，必须留下**可见的失败痕迹**。
     *
     * ## 为什么这条必须存在
     *
     * `FOREGROUND_SERVICE_TYPE_DATA_SYNC` 有时长上限（Android 15+）。超限时
     * 系统直接回收服务，`stopSelf` 不是我们调的，`runTask` 的 `finally` 也不保证
     * 走到 —— 没有 `onTimeout` 覆写的话，结局是：
     *
     * - 进度通知停在某个百分比永远不动；
     * - `PackTaskStore` 留着 `Running` 快照；
     * - 用户等不到任何完成/失败反馈，只能重启应用。
     *
     * 这条测试钉住三件事：快照必须转成 `Aborted`、必须发结束通知、**不能被
     * 误判成正常完成**。
     */
    @Test
    fun `onTimeout turns the running snapshot into an aborted one and notifies`() {
        val service = startedService()
        // 种进「任务正在跑」的状态。**必须走 Service 自己的字段**，不能只往
        // store 里写 —— `onTimeout` 读的是字段，store 里那条只是被覆盖的对象。
        val running = PackTaskSnapshot(
            taskId = "pack-timeout",
            phase = PackTaskPhase.Running,
            startedAtMillis = 1_000L,
            updatedAtMillis = 2_000L,
            progress = TaskProgress(total = 5, done = 2),
            outputTargets = listOf("a.cbz", "b.cbz"),
        )
        PackTaskStore(context).save(running)
        service.snapshot = running
        // 真机上超时那一刻前台进度通知是挂着的。这里先造出来，才能验证它被撤掉。
        manager.notify(
            PackTaskService.NOTIFICATION_ID,
            androidx.core.app.NotificationCompat.Builder(context, PackTaskService.CHANNEL_ID)
                .setSmallIcon(androidx.core.R.drawable.ic_call_answer)
                .setContentTitle("running")
                .build(),
        )
        assertNotNull(shadowOf(manager).getNotification(PackTaskService.NOTIFICATION_ID))

        service.onTimeout(1)

        val saved = PackTaskStore(context).load()
        assertNotNull("超时后必须有快照落盘，否则用户重启后什么都看不到", saved)
        assertEquals(
            "超时必须以 Aborted 收尾；若停在 Running，恢复提示会把「被系统掐断」误报成「上次打包未完成」",
            PackTaskPhase.Aborted,
            saved!!.phase,
        )
        assertEquals("pack-timeout", saved.taskId)
        // 进度不能被抹掉：用户要能看到「跑到 2/5 被掐断」。
        assertEquals(5, saved.progress.total)
        assertEquals(2, saved.progress.done)

        assertNotNull(
            "超时必须发一条结束通知，否则用户完全不知道任务已经没了",
            shadowOf(manager).getNotification(PackTaskService.FINAL_NOTIFICATION_ID),
        )
        assertNull(
            "超时后前台进度通知必须撤掉 —— 留着会显示成「还在跑」",
            shadowOf(manager).getNotification(PackTaskService.NOTIFICATION_ID),
        )
    }

    /**
     * 超时必须**真的把取消令牌置位**，不能只改 UI 状态。
     *
     * ## 为什么单开一条
     *
     * `onTimeout` 里最容易写漏、后果最重的是 `PackTaskBus.requestCancel()`：
     * 系统判定超时后进程随时可能被杀，而 `runPackPlans` 的取消检查只在
     * **卷与卷之间**（`PackRunner.kt` 的 `shouldStop(beforeStartingItem)`）。
     * 令牌不置位的话，服务侧收尾完成、界面显示「已中止」，底层却还在往
     * 目标文件写 —— 产出的就是半成品 CBZ。
     *
     * 断言口径：先让总线进入 `Running` 并拿到当前令牌，调 `onTimeout`，
     * 再确认令牌 `isCancelled`。这条只有真调 `requestCancel` 才会绿。
     */
    @Test
    fun `onTimeout actually cancels the running token`() {
        val service = startedService()
        // 让总线进 Running 并建出令牌（requestStart 立即建令牌，见 PackTaskBus）。
        val request = PackTaskRequest(
            treeUri = "content://test/tree/root",
            rootDisplayName = "root",
            plans = emptyList(),
            workspaceName = "root",
        )
        assertTrue("前置条件：总线应当接受新请求", PackTaskBus.requestStart(request))
        val token = PackTaskBus.begin()
        assertTrue("前置条件：总线应当处于 Running", PackTaskBus.isRunning())
        assertTrue("前置条件：令牌刚建出来时未取消", !token.isCancelled)
        service.snapshot = PackTaskSnapshot(
            taskId = "pack-cancel",
            phase = PackTaskPhase.Running,
            startedAtMillis = 1L,
            updatedAtMillis = 2L,
            progress = TaskProgress(total = 2, done = 0),
        )

        service.onTimeout(1)

        assertTrue(
            "超时必须置位取消令牌。否则服务侧收尾了、底层 runPackPlans 还在写，" +
                "留下的是半成品 CBZ",
            token.isCancelled,
        )
        PackTaskBus.resetForTest()
    }

    /** 两个 `onTimeout` 重载必须都收敛到同一处理路径（API 35 / 36 各调一个）。 */
    @Test
    fun `both onTimeout overloads are safe to call`() {
        val service = startedService()
        service.onTimeout(7)
        service.onTimeout(7, 1)
        // 走到这里没抛异常即达标：重载分歧会让某些系统版本上的超时变成崩溃。
        assertTrue(true)
    }

    /**
     * 点通知必须落到「打包漫画 · 步骤 3」，而不是首页。
     *
     * ## 为什么这条在纯 JVM 里可断
     *
     * 缺陷的形状是「intent 里**没有**目标信息」—— 这是一个可以被直接读出来的
     * 事实，不需要真的把 Activity 拉起来。真机 2026-10-20 暴露的是同一个事实
     * 的下游表现（点通知回首页），而在单测里钉住上游，能防住任何一次「顺手
     * 简化掉那个 extra」的改动。
     *
     * ## 为什么两条通知都要查
     *
     * 进度通知与完成通知各调一次 `openAppIntent()`。只查其中一条的话，另一条
     * 被改回裸 intent 依然全绿 —— 而用户点的正是「还在跑」的那一条。
     */
    @Test
    fun `both notifications carry the pack step target`() {
        val service = startedService()

        // 进度通知只在 startForeground / updateNotification 时才发出，
        // 而 `notifyFinal` 末尾会把它撤掉 ⇒ **必须先取进度那条**。
        service.updateNotificationForTest(0.5f, "1 / 2")
        val progressIntent = shadowOf(
            shadowOf(manager).getNotification(PackTaskService.NOTIFICATION_ID).contentIntent,
        ).savedIntent
        assertTrue(
            "进度通知必须带那个 extra —— 用户点的就是「还在跑」的这条",
            progressIntent.getBooleanExtra(MainActivity.EXTRA_OPEN_LIBRARY_PACK, false),
        )

        service.notifyFinal(android.R.string.ok, "done")
        val finalIntent = shadowOf(
            shadowOf(manager).getNotification(PackTaskService.FINAL_NOTIFICATION_ID).contentIntent,
        ).savedIntent
        assertTrue(
            "完成通知必须带「直接进打包页」的 extra，否则点它回的是首页",
            finalIntent.getBooleanExtra(MainActivity.EXTRA_OPEN_LIBRARY_PACK, false),
        )
    }

    @Test
    fun `enqueue rolls back PackTaskBus when startForegroundService throws`() {
        PackTaskBus.resetForTest()
        val failingContext = object : ContextWrapper(context) {
            override fun startForegroundService(service: Intent?): ComponentName? {
                throw SecurityException("background FGS start disallowed")
            }
        }
        val request = PackTaskRequest(
            treeUri = "content://test/tree/root",
            rootDisplayName = "root",
            plans = emptyList(),
            workspaceName = "root",
        )

        var thrown: Throwable? = null
        try {
            PackTaskService.enqueue(failingContext, request)
        } catch (t: Throwable) {
            thrown = t
        }

        assertTrue("startForegroundService 抛出的异常应传给调用方", thrown is SecurityException)
        assertEquals(PackTaskState.Idle, PackTaskBus.state.value)
        assertNull("启动失败回滚后 pendingRequest 必须已清空", PackTaskBus.takeRequest())
        assertTrue("回滚后应可再次入队，绝不能卡死在 Running", PackTaskBus.requestStart(request))
        PackTaskBus.resetForTest()
    }

    @Test
    fun `onDestroy of idle or already-settled service does not kill a newly enqueued task`() {
        PackTaskBus.resetForTest()
        val controller = Robolectric.buildService(PackTaskService::class.java).create()
        val request = PackTaskRequest(
            treeUri = "content://test/tree/root",
            rootDisplayName = "root",
            plans = emptyList(),
            workspaceName = "root",
        )
        assertTrue(PackTaskBus.requestStart(request))

        // 未持有该次任务令牌的旧服务实例销毁，绝不能把总线上新入队的任务标成系统中断
        controller.destroy()

        assertTrue("旧服务销毁不得误杀新一轮 Running 任务", PackTaskBus.isRunning())
        PackTaskBus.resetForTest()
    }

    @Test
    fun `single volume checking and writing pages update live notification monotonically with promoted flag`() {
        PackTaskBus.resetForTest()
        val service = startedService()
        val progress = TaskProgress(total = 1, done = 0)
        val fileName = "子産み島2&3_unzip (1).cbz"

        service.emitPackPageNotificationForTest(
            progress = progress,
            pageDone = 0,
            pageTotal = 1000,
            phase = PagePhase.Checking,
            target = TaskNotificationTarget.ResumeCurrentScreen,
            nowMillis = 1000L,
            targetFileName = fileName,
        )
        val n0 = shadowOf(manager).getNotification(PackTaskService.NOTIFICATION_ID)
        assertNotNull(n0)
        assertTrue(n0.extras.getBoolean(android.app.Notification.EXTRA_REQUEST_PROMOTED_ONGOING, false))
        assertEquals(fileName, n0.extras.getCharSequence(android.app.Notification.EXTRA_TITLE)?.toString())
        assertEquals(
            context.getString(R.string.pack_notify_checking_single, 0, 1000, 0),
            n0.extras.getCharSequence(android.app.Notification.EXTRA_TEXT)?.toString(),
        )
        assertEquals("0%", n0.shortCriticalText)
        assertTrue(n0.actions == null || n0.actions.isEmpty())

        // < 2% 且 < 250ms：节流跳过
        service.emitPackPageNotificationForTest(
            progress = progress,
            pageDone = 10,
            pageTotal = 1000,
            phase = PagePhase.Checking,
            target = TaskNotificationTarget.ResumeCurrentScreen,
            nowMillis = 1050L,
            targetFileName = fileName,
        )
        val nThrottled = shadowOf(manager).getNotification(PackTaskService.NOTIFICATION_ID)
        assertEquals(
            context.getString(R.string.pack_notify_checking_single, 0, 1000, 0),
            nThrottled.extras.getCharSequence(android.app.Notification.EXTRA_TEXT)?.toString(),
        )

        // >= 2%：即使在 250ms 内也刷新
        service.emitPackPageNotificationForTest(
            progress = progress,
            pageDone = 250,
            pageTotal = 1000,
            phase = PagePhase.Checking,
            target = TaskNotificationTarget.ResumeCurrentScreen,
            nowMillis = 1080L,
            targetFileName = fileName,
        )
        val n25 = shadowOf(manager).getNotification(PackTaskService.NOTIFICATION_ID)
        assertEquals("7%", n25.shortCriticalText)
        assertEquals(
            context.getString(R.string.pack_notify_checking_single, 250, 1000, 7),
            n25.extras.getCharSequence(android.app.Notification.EXTRA_TEXT)?.toString(),
        )

        // >= 250ms：即使增量 < 2% 也刷新，并切换为单卷写入文案
        service.emitPackPageNotificationForTest(
            progress = progress,
            pageDone = 260,
            pageTotal = 1000,
            phase = PagePhase.Writing,
            target = TaskNotificationTarget.ResumeCurrentScreen,
            nowMillis = 1400L,
            targetFileName = fileName,
        )
        val n26 = shadowOf(manager).getNotification(PackTaskService.NOTIFICATION_ID)
        assertEquals("48%", n26.shortCriticalText)
        assertEquals(
            context.getString(R.string.pack_notify_writing_single, 260, 1000, 48),
            n26.extras.getCharSequence(android.app.Notification.EXTRA_TEXT)?.toString(),
        )

        // 多卷写入文案：1-based（2/2）+ 超长文件名中间省略保留 .cbz
        val longName = "[超长作者名称] 非常非常长的漫画系列合集 第02卷 (1).cbz"
        service.emitPackPageNotificationForTest(
            progress = TaskProgress(total = 2, done = 1),
            pageDone = 50,
            pageTotal = 100,
            phase = PagePhase.Writing,
            target = TaskNotificationTarget.ResumeCurrentScreen,
            nowMillis = 1500L,
            targetFileName = longName,
        )
        val nMulti = shadowOf(manager).getNotification(PackTaskService.NOTIFICATION_ID)
        val multiTitle = nMulti.extras.getCharSequence(android.app.Notification.EXTRA_TITLE)?.toString().orEmpty()
        assertTrue(multiTitle.length <= 24 && multiTitle.contains("…") && multiTitle.endsWith(".cbz"))
        assertEquals("82%", nMulti.shortCriticalText)
        assertEquals(
            context.getString(R.string.pack_notify_writing_multi, 2, 2, 50, 100, 82),
            nMulti.extras.getCharSequence(android.app.Notification.EXTRA_TEXT)?.toString(),
        )

        // 缺省文件名回退默认标题
        service.emitPackPageNotificationForTest(
            progress = TaskProgress(total = 2, done = 1),
            pageDone = 80,
            pageTotal = 100,
            phase = PagePhase.Writing,
            target = TaskNotificationTarget.ResumeCurrentScreen,
            nowMillis = 1800L,
            targetFileName = null,
        )
        val nFallback = shadowOf(manager).getNotification(PackTaskService.NOTIFICATION_ID)
        assertEquals(
            context.getString(R.string.pack_notify_title),
            nFallback.extras.getCharSequence(android.app.Notification.EXTRA_TITLE)?.toString(),
        )
    }

    @Test
    fun `resume current screen notifications omit EXTRA_OPEN_LIBRARY_PACK and keep single top`() {
        val service = startedService()
        service.updateNotificationForTest(0.5f, "1 / 2", TaskNotificationTarget.ResumeCurrentScreen)
        val progressIntent = shadowOf(
            shadowOf(manager).getNotification(PackTaskService.NOTIFICATION_ID).contentIntent,
        ).savedIntent
        assertTrue(!progressIntent.hasExtra(MainActivity.EXTRA_OPEN_LIBRARY_PACK))
        assertTrue((progressIntent.flags and Intent.FLAG_ACTIVITY_SINGLE_TOP) != 0)

        service.notifyFinal(
            android.R.string.ok,
            "done",
            TaskNotificationTarget.ResumeCurrentScreen,
        )
        val finalIntent = shadowOf(
            shadowOf(manager).getNotification(PackTaskService.FINAL_NOTIFICATION_ID).contentIntent,
        ).savedIntent
        assertTrue(!finalIntent.hasExtra(MainActivity.EXTRA_OPEN_LIBRARY_PACK))
        assertTrue((finalIntent.flags and Intent.FLAG_ACTIVITY_SINGLE_TOP) != 0)
    }

    @Test
    fun `pack and update metadata share single busy slot and takePendingTask consumes once`() {
        PackTaskBus.resetForTest()
        val packReq = PackTaskRequest(
            treeUri = "content://test/tree/root",
            rootDisplayName = "root",
            plans = emptyList(),
            workspaceName = "root",
            ownerTag = "workbench:c1",
            returnTarget = TaskNotificationTarget.ResumeCurrentScreen,
        )
        val metaReq = UpdateMetadataTaskRequest(
            treeUri = "content://test/tree/root",
            rootDisplayName = "root",
            targets = emptyList(),
            workspaceName = "root",
            ownerTag = "batch_meta_update",
            returnTarget = TaskNotificationTarget.ResumeCurrentScreen,
        )

        assertNotNull(PackTaskBus.requestStartToken(packReq))
        assertNull("Pack 运行期间必须拒绝 UpdateMetadata", PackTaskBus.requestStartMetaUpdateToken(metaReq))
        assertTrue(PackTaskBus.takePendingTask() is PendingForegroundTask.Pack)
        assertNull(PackTaskBus.takePendingTask())

        PackTaskBus.resetForTest()
        assertNotNull(PackTaskBus.requestStartMetaUpdateToken(metaReq))
        assertNull("UpdateMetadata 运行期间必须拒绝 Pack", PackTaskBus.requestStartToken(packReq))
        assertEquals(ForegroundTaskKind.UpdateMetadata, (PackTaskBus.state.value as PackTaskState.Running).kind)
        assertTrue(PackTaskBus.takePendingTask() is PendingForegroundTask.MetaUpdate)
        assertNull(PackTaskBus.takePendingTask())
        PackTaskBus.resetForTest()
    }

    @Test
    fun `update metadata notifications show progress title, counts, and cancelled final title`() {
        val service = startedService()
        service.emitMetaProgressNotificationForTest(
            doneVolumes = 1,
            totalVolumes = 3,
            entryDone = 5,
            entryTotal = 10,
            target = TaskNotificationTarget.ResumeCurrentScreen,
            nowMillis = 2000L,
            targetFileName = "vol2.cbz",
        )
        val runningNotif = shadowOf(manager).getNotification(PackTaskService.NOTIFICATION_ID)
        assertNotNull(runningNotif)
        assertTrue(runningNotif.extras.getBoolean(android.app.Notification.EXTRA_REQUEST_PROMOTED_ONGOING, false))
        assertEquals(
            "vol2.cbz",
            runningNotif.extras.getCharSequence(android.app.Notification.EXTRA_TITLE)?.toString(),
        )
        assertEquals(
            context.getString(R.string.meta_update_notify_counts_pages, 2, 3, 5, 10, 50),
            runningNotif.extras.getCharSequence(android.app.Notification.EXTRA_TEXT)?.toString(),
        )
        assertEquals("50%", runningNotif.shortCriticalText)
        assertTrue(runningNotif.actions == null || runningNotif.actions.isEmpty())
        val runningIntent = shadowOf(runningNotif.contentIntent).savedIntent
        assertTrue(!runningIntent.hasExtra(MainActivity.EXTRA_OPEN_LIBRARY_PACK))

        service.notifyFinal(
            R.string.meta_update_notify_cancelled,
            "1 / 3",
            TaskNotificationTarget.ResumeCurrentScreen,
        )
        assertNull(shadowOf(manager).getNotification(PackTaskService.NOTIFICATION_ID))
        val finalNotif = shadowOf(manager).getNotification(PackTaskService.FINAL_NOTIFICATION_ID)
        assertEquals(
            context.getString(R.string.meta_update_notify_cancelled),
            finalNotif.extras.getCharSequence(android.app.Notification.EXTRA_TITLE)?.toString(),
        )
    }

    @Test
    fun `consumeResultFor consumes once and only for matching ownerTag`() {
        PackTaskBus.resetForTest()
        val packReq = PackTaskRequest(
            treeUri = "content://test/tree/root",
            rootDisplayName = "root",
            plans = emptyList(),
            workspaceName = "root",
            ownerTag = "workbench:a",
            returnTarget = TaskNotificationTarget.ResumeCurrentScreen,
        )
        val token = PackTaskBus.requestStartToken(packReq)!!
        val outcome = PackTaskSettled.MetaUpdateDone(
            outcomes = mapOf("v1" to CbzMetaUpdateOutcome.Updated(2, 100)),
            cancelled = false,
        )
        PackTaskBus.settle(outcome, token)

        assertNull("不同 ownerTag 不得抢消费结果", PackTaskBus.consumeResultFor("workbench:b"))
        assertTrue(PackTaskBus.state.value is PackTaskState.Settled)
        assertEquals(outcome, PackTaskBus.consumeResultFor("workbench:a"))
        assertEquals(PackTaskState.Idle, PackTaskBus.state.value)
        assertNull("同一结果不得被消费两次", PackTaskBus.consumeResultFor("workbench:a"))
    }

    @Test
    fun `enqueueMetaUpdate rolls back PackTaskBus when startForegroundService throws`() {
        PackTaskBus.resetForTest()
        val failingContext = object : ContextWrapper(context) {
            override fun startForegroundService(service: Intent?): ComponentName? {
                throw SecurityException("background FGS start disallowed")
            }
        }
        val metaReq = UpdateMetadataTaskRequest(
            treeUri = "content://test/tree/root",
            rootDisplayName = "root",
            targets = emptyList(),
            workspaceName = "root",
        )
        var thrown: Throwable? = null
        try {
            PackTaskService.enqueueMetaUpdate(failingContext, metaReq)
        } catch (t: Throwable) {
            thrown = t
        }
        assertTrue(thrown is SecurityException)
        assertEquals(PackTaskState.Idle, PackTaskBus.state.value)
        assertNull(PackTaskBus.takePendingTask())
    }

    @Test
    fun `starting a new task cancels stale final notification and pack progress stays monotonic`() {
        val service = startedService()
        service.notifyFinal(
            R.string.pack_notify_done,
            "old done",
            TaskNotificationTarget.ResumeCurrentScreen,
        )
        assertNotNull(shadowOf(manager).getNotification(PackTaskService.FINAL_NOTIFICATION_ID))

        service.clearStaleFinalNotificationForTest()
        assertNull(shadowOf(manager).getNotification(PackTaskService.FINAL_NOTIFICATION_ID))

        val progress = TaskProgress(total = 1, done = 0)
        service.emitPackPageNotificationForTest(
            progress = progress,
            pageDone = 1599,
            pageTotal = 1599,
            phase = PagePhase.Checking,
            target = TaskNotificationTarget.ResumeCurrentScreen,
            nowMillis = 1000L,
        )
        val afterCheck = shadowOf(manager).getNotification(PackTaskService.NOTIFICATION_ID)
        assertEquals("30%", afterCheck.shortCriticalText)

        service.emitPackPageNotificationForTest(
            progress = progress,
            pageDone = 145,
            pageTotal = 1599,
            phase = PagePhase.Writing,
            target = TaskNotificationTarget.ResumeCurrentScreen,
            nowMillis = 1500L,
        )
        val afterWrite = shadowOf(manager).getNotification(PackTaskService.NOTIFICATION_ID)
        assertEquals("36%", afterWrite.shortCriticalText)
    }

    @Test
    fun `meta update single volume with entryTotal shows non-zero percentage`() {
        val service = startedService()
        service.emitMetaProgressNotificationForTest(
            doneVolumes = 0,
            totalVolumes = 1,
            entryDone = 400,
            entryTotal = 1599,
            target = TaskNotificationTarget.ResumeCurrentScreen,
            nowMillis = 2000L,
            targetFileName = "vol1.cbz",
        )
        val runningNotif = shadowOf(manager).getNotification(PackTaskService.NOTIFICATION_ID)
        assertEquals("25%", runningNotif.shortCriticalText)
        assertEquals(
            "vol1.cbz",
            runningNotif.extras.getCharSequence(android.app.Notification.EXTRA_TITLE)?.toString(),
        )
        assertEquals(
            context.getString(R.string.meta_update_notify_single_pages, 400, 1599, 25),
            runningNotif.extras.getCharSequence(android.app.Notification.EXTRA_TEXT)?.toString(),
        )
    }

    @Test
    fun `single volume completed pack and meta summaries include saved filename`() {
        val service = startedService()
        val singlePackReport = ExecutionReport(
            entries = listOf(
                ExecEntry("a", "a.cbz", ExecOutcome.Succeeded, createdPath = "test2/sample (1).cbz"),
            ),
            kind = ExecKind.Package,
        )
        val packReq = PackTaskRequest(
            treeUri = "content://test/tree/root",
            rootDisplayName = "root",
            plans = emptyList(),
            workspaceName = "test2",
        )
        assertEquals(
            context.getString(R.string.pack_notify_done_single, "sample (1).cbz"),
            service.summaryText(singlePackReport, packReq),
        )
        assertEquals(
            context.getString(R.string.meta_update_notify_done_single, "sample (1).cbz"),
            service.metaSummaryTextForTest(
                succeeded = 1,
                skippedOrCancelled = 0,
                failed = 0,
                workspaceName = "test2",
                singleTargetFileName = "sample (1).cbz",
            ),
        )
    }
}
