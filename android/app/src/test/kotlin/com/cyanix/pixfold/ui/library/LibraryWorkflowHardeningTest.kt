package com.cyanix.pixfold.ui.library

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import com.cyanix.pixfold.R
import com.cyanix.pixfold.TestText
import com.cyanix.pixfold.domain.library.libraryStateOf
import com.cyanix.pixfold.domain.mock.MockDataB
import com.cyanix.pixfold.domain.model.MetaField
import com.cyanix.pixfold.domain.plan.ExecKind
import com.cyanix.pixfold.domain.plan.ExecutionReport
import com.cyanix.pixfold.domain.plan.VolumePackPlan
import com.cyanix.pixfold.domain.task.CancellationToken
import com.cyanix.pixfold.domain.task.TaskProgress
import com.cyanix.pixfold.ui.components.TAG_RESET_ALL
import com.cyanix.pixfold.ui.components.TAG_RESET_ALL_CONFIRM
import com.cyanix.pixfold.ui.plan.TAG_CONFIRM_OK
import com.cyanix.pixfold.ui.plan.TAG_PLAN_CONFIRM
import com.cyanix.pixfold.ui.plan.TAG_REPORT_PAGE
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 工作流 B/C（`LibrarySteps` / `MetadataPage`）第二波对抗审查回归测试：
 * 1. `startAtPackStep` 从 `false` → `true`（热启动点击通知）必须跳转至步骤 3 并回清标志；
 * 2. 计划页预检遇到协程取消时必须重抛 `CancellationException`，不得误显示 `Unavailable` 提示；
 * 3. 进程内打包执行中点击「重置全部」，迟到的执行结果不得复活旧 `ExecutionReportPage`；
 * 4. `MetadataPage` 卷号输入框粘贴超过 `Int.MAX_VALUE` 的数字时忽略溢出，不误清已有合法卷号。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w400dp-h1200dp")
class LibraryWorkflowHardeningTest {

    @get:Rule
    val rule = createComposeRule()

    private val library = MockDataB.library

    @Test
    fun `startAtPackStep transitioning false to true on hot notification jumps to pack step`() {
        var startAtPack by mutableStateOf(false)
        val handledCount = AtomicInteger(0)

        rule.setContent {
            LibrarySteps(
                rootPath = library.rootPath,
                volumes = library.volumes,
                startAtPackStep = startAtPack,
                onStartAtPackStepHandled = {
                    handledCount.incrementAndGet()
                    startAtPack = false
                },
            )
        }
        rule.waitForIdle()
        // 初始停留在步骤 1（漫画库）
        rule.onNodeWithTag(TAG_LIBRARY_NEXT).assertIsDisplayed()

        // 模拟应用存活状态下用户点击打包通知（onNewIntent 将 startAtPackStep 置 true）
        startAtPack = true
        rule.waitForIdle()

        rule.onNodeWithTag(TAG_PLAN_CONFIRM).assertIsDisplayed()
        assertEquals(1, handledCount.get(), "热启动点通知必须触发跳转并回清标志")

        // 用户退回步骤 1 后再次点第二条通知，仍须能再次直达步骤 3
        rule.onNodeWithTag(TAG_B_STEP_LIBRARY).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_LIBRARY_NEXT).assertIsDisplayed()

        startAtPack = true
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_PLAN_CONFIRM).assertIsDisplayed()
        assertEquals(2, handledCount.get(), "标志复位后第二次热通知仍须正常直达步骤 3")
    }

    @Test
    fun `preflight cancellation on policy change does not surface false Unavailable banner`() {
        val gate = CompletableDeferred<PackUiPreflight>()
        val calls = AtomicInteger(0)
        val executor = object : PackExecutorPort {
            override suspend fun preflight(plans: List<VolumePackPlan>): PackUiPreflight {
                val n = calls.incrementAndGet()
                return if (n == 1) {
                    // 第一次挂起等待被切策略取消
                    gate.await()
                } else {
                    // 第二次直接挂起，若第一次吞掉 CancellationException 会把 Unavailable 写上屏
                    CompletableDeferred<PackUiPreflight>().await()
                }
            }

            override suspend fun execute(
                plans: List<VolumePackPlan>,
                token: CancellationToken,
                onProgress: (TaskProgress) -> Unit,
                onPageWritten: (volumeIndex: Int, pageDone: Int, pageTotal: Int) -> Unit,
                onPageChecked: (volumeIndex: Int, checked: Int, total: Int) -> Unit,
            ): PackUiOutcome = PackUiOutcome.Error("unused")
        }

        rule.setContent {
            LibrarySteps(
                rootPath = library.rootPath,
                volumes = library.volumes,
                packExecutor = executor,
                startAtPackStep = true,
            )
        }
        rule.waitForIdle()
        assertEquals(1, calls.get())

        // 切换冲突策略重启 preflight（取消第 1 个协程）
        rule.onNodeWithTag(TAG_PACK_LIST)
            .performScrollToNode(hasTestTag("policy-conflict-Overwrite"))
        rule.onNodeWithTag("policy-conflict-Overwrite").performClick()
        rule.waitForIdle()

        assertTrue(calls.get() >= 2, "切换策略后应发起新一轮预检")
        assertTrue(
            rule.onAllNodesWithTag(TAG_PACK_PREFLIGHT).fetchSemanticsNodes().isEmpty(),
            "协程取消被正确重抛后不得在屏幕上渲染虚假的 Unavailable 预检条",
        )
    }

    @Test
    fun `resetAll while in-process pack is executing suppresses stale report`() {
        val started = CountDownLatch(1)
        val release = CompletableDeferred<PackUiOutcome>()
        val executor = object : PackExecutorPort {
            override suspend fun preflight(plans: List<VolumePackPlan>): PackUiPreflight =
                PackUiPreflight.Unavailable("skip")

            override suspend fun execute(
                plans: List<VolumePackPlan>,
                token: CancellationToken,
                onProgress: (TaskProgress) -> Unit,
                onPageWritten: (volumeIndex: Int, pageDone: Int, pageTotal: Int) -> Unit,
                onPageChecked: (volumeIndex: Int, checked: Int, total: Int) -> Unit,
            ): PackUiOutcome {
                started.countDown()
                return try {
                    release.await()
                } catch (_: CancellationException) {
                    // 模拟阻塞执行器收到取消令牌后正常返回部分报告
                    PackUiOutcome.Done(ExecutionReport(entries = emptyList(), kind = ExecKind.Package))
                }
            }
        }

        rule.setContent {
            LibrarySteps(
                rootPath = library.rootPath,
                volumes = library.volumes,
                packExecutor = executor,
                startAtPackStep = true,
            )
        }
        rule.waitForIdle()

        // 发起打包
        rule.onNodeWithTag(TAG_PLAN_CONFIRM).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_CONFIRM_OK).performClick()
        assertTrue(started.await(5, TimeUnit.SECONDS), "进程内打包应已开始")

        // 在打包未结束时点击「重置全部」
        rule.onNodeWithTag(TAG_RESET_ALL).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_RESET_ALL_CONFIRM).performClick()
        rule.waitForIdle()

        // 放行旧任务返回部分报告
        release.complete(PackUiOutcome.Done(ExecutionReport(entries = emptyList(), kind = ExecKind.Package)))
        rule.waitForIdle()

        // 切回步骤 3：绝不能出现重置前旧任务的报告页
        rule.onNodeWithTag(TAG_B_STEP_PACK).performClick()
        rule.waitForIdle()
        assertTrue(
            rule.onAllNodesWithTag(TAG_REPORT_PAGE).fetchSemanticsNodes().isEmpty(),
            "resetAll 后旧执行协程迟到返回不得复活旧 ExecutionReportPage",
        )
        rule.onNodeWithText(TestText.of(R.string.pack_confirm)).assertExists()
    }

    @Test
    fun `MetadataPage volume number ignores integer overflow paste instead of wiping valid number`() {
        var state by mutableStateOf(libraryStateOf(library.rootPath, library.volumes))
        val initialNumber = state.activeVolume.volume
        assertTrue(initialNumber != null, "夹具前提：首卷应有有效卷号")

        rule.setContent {
            MetadataPage(
                libraryState = state,
                onLibraryChange = { state = it },
                contentInsets = WindowInsets(0, 0, 0, 0),
            )
        }
        rule.waitForIdle()

        // 粘贴超过 Int.MAX_VALUE 的超长数字
        rule.onNodeWithTag(metaFieldTag(MetaField.Volume)).performTextReplacement("999999999999999")
        rule.waitForIdle()

        assertEquals(
            initialNumber,
            state.activeVolume.volume,
            "超过 Int.MAX_VALUE 的输入溢出应被忽略，不得把原有合法卷号清空为 null",
        )
        val shown = rule.onNodeWithTag(metaFieldTag(MetaField.Volume))
            .fetchSemanticsNode()
            .config[SemanticsProperties.EditableText].text
        assertEquals(initialNumber.toString(), shown)
    }
}
