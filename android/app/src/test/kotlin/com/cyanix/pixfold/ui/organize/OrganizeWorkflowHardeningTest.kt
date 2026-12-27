package com.cyanix.pixfold.ui.organize

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import com.cyanix.pixfold.domain.mock.MockData
import com.cyanix.pixfold.domain.model.ImageCollection
import com.cyanix.pixfold.domain.model.NamingScheme
import com.cyanix.pixfold.domain.model.NamingState
import com.cyanix.pixfold.domain.model.SourceItem
import com.cyanix.pixfold.domain.naming.setOverride
import com.cyanix.pixfold.domain.organize.OrganizeState
import com.cyanix.pixfold.domain.organize.organizeStateOf
import com.cyanix.pixfold.domain.plan.RenameActions
import com.cyanix.pixfold.domain.sort.pageOrderOf
import com.cyanix.pixfold.ui.components.TAG_GRID_CARD
import com.cyanix.pixfold.ui.components.TAG_RESET_ALL
import com.cyanix.pixfold.ui.components.TAG_RESET_ALL_CONFIRM
import com.cyanix.pixfold.ui.plan.TAG_CONFIRM_OK
import com.cyanix.pixfold.ui.plan.TAG_REPORT_PAGE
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
 * 工作流 A（`OrganizeSteps` / `SortAndPreviewPage` / `NamingPage`）第二波对抗审查回归测试：
 * 1. 已停留在步骤 1 时触发「重置全部」必须立即同步清掉手动拖拽序；
 * 2. 当前选中集合在重扫/切换后消失并回退首集合时，所有交互必须命中当前展示集合而非幽灵旧 id；
 * 3. `OrganizeSteps` 在异步改名进行中触发「重置全部」，迟到的完成结果不得复活旧报告或误报完成通知；
 * 4. `NamingPage` 收到上层推送的新 `initialState` 时必须及时同步。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w400dp-h1000dp")
class OrganizeWorkflowHardeningTest {

    @get:Rule
    val rule = createComposeRule()

    private fun firstCardDescription(): String {
        val cfg = rule.onAllNodesWithTag(TAG_GRID_CARD)[0].fetchSemanticsNode().config
        val key = SemanticsProperties.ContentDescription
        return if (cfg.contains(key)) cfg[key].firstOrNull() ?: "" else ""
    }

    private fun dragFirstCardToThird() {
        val node = rule.onAllNodesWithTag(TAG_GRID_CARD)[0].fetchSemanticsNode()
        val origin = node.boundsInRoot.topLeft
        val from = node.boundsInRoot.center - origin
        val to = rule.onAllNodesWithTag(TAG_GRID_CARD)[2].fetchSemanticsNode().boundsInRoot.center - origin
        rule.onAllNodesWithTag(TAG_GRID_CARD)[0].performTouchInput {
            down(from)
            advanceEventTime(700)
            moveBy(Offset(0f, -20f))
            moveTo(to)
            up()
        }
    }

    @Test
    fun `resetAll while already on step 1 immediately clears manual drag order`() {
        val collections = MockData.workspaceA.collections
        rule.setContent { OrganizeSteps(collections = collections) }

        val before = firstCardDescription()
        assertTrue(before.isNotEmpty())

        dragFirstCardToThird()
        rule.waitForIdle()
        val afterDrag = firstCardDescription()
        assertTrue(afterDrag != before, "拖拽后首格应发生变化")

        // 直接停留在步骤 1 点击「重置全部」（不切去步骤 2，SortAndPreviewPage 实例不会销毁重建）
        rule.onNodeWithTag(TAG_RESET_ALL).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_RESET_ALL_CONFIRM).performClick()
        rule.waitForIdle()

        assertEquals(
            before,
            firstCardDescription(),
            "停留在步骤 1 原地触发「重置全部」也必须立即把 SortAndPreviewPage 恢复到自动序",
        )
    }

    @Test
    fun `SortAndPreviewPage targets fallback collection when old active collection disappears`() {
        fun makeCol(id: String) = ImageCollection(
            id = id,
            name = id,
            rootDirName = id,
            images = (1..3).map { i ->
                SourceItem(
                    id = "$id#$i",
                    collectionId = id,
                    dir = "",
                    baseName = "%02d".format(i),
                    ext = "jpg",
                    sizeBytes = 1024,
                    modifiedEpochMillis = 0,
                    createdEpochMillis = null,
                    seed = i,
                )
            },
        )

        val colA = makeCol("col-a")
        val colB = makeCol("col-b")
        var collections by mutableStateOf(listOf(colA, colB))
        var latestState: OrganizeState? = null
        var lastReportedActiveId: String? = null

        rule.setContent {
            SortAndPreviewPage(
                collections = collections,
                initialCollectionId = "col-b",
                contentInsets = WindowInsets(0, 0, 0, 0),
                onActiveCollectionChange = { lastReportedActiveId = it },
                onStateChange = { latestState = it },
            )
        }
        rule.waitForIdle()
        assertEquals("col-b", lastReportedActiveId)

        // 重扫后 col-b 被删除，只剩 col-a；界面回退展示 col-a
        collections = listOf(colA)
        rule.waitForIdle()

        assertEquals("col-a", lastReportedActiveId, "旧集合消失后应上报回退后的当前集合 id")

        // 点「本组独立」开关：必须写入 col-a 而不是幽灵旧 id col-b
        rule.onNodeWithTag(TAG_CUSTOM_RULE_TOGGLE).performClick()
        rule.waitForIdle()

        val state = latestState ?: error("点击开关后应触发 onStateChange")
        assertTrue("col-a" in state.customRuleCollections, "交互必须作用于回退展示的 col-a")
        assertTrue("col-b" !in state.customRuleCollections, "不得把变更写入已消失的幽灵集合 col-b")
    }

    @Test
    fun `OrganizeSteps resetAll suppresses stale rename report from completing IO task`() {
        val item = SourceItem(
            id = "img-1",
            collectionId = "c1",
            dir = "",
            baseName = "orig",
            ext = "jpg",
            sizeBytes = 512,
            modifiedEpochMillis = 0,
            createdEpochMillis = null,
            seed = 1,
            uri = "content://test/doc/1",
        )
        val collections = listOf(ImageCollection("c1", "c1", "c1", listOf(item)))
        val renameEntered = CountDownLatch(1)
        val allowFinish = CountDownLatch(1)
        val completedCallbacks = AtomicInteger(0)

        val blockingRename = RenameActions { uri, _ ->
            renameEntered.countDown()
            allowFinish.await(5, TimeUnit.SECONDS)
            "$uri-renamed"
        }

        rule.setContent {
            OrganizeSteps(
                collections = collections,
                renameActions = blockingRename,
                onTaskCompleted = { completedCallbacks.incrementAndGet() },
            )
        }

        // 进入步骤 3 并确认执行真实改名
        rule.onNodeWithTag(TAG_STEP_PLAN).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_A_PLAN_CONFIRM).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_CONFIRM_OK).performClick()

        assertTrue(renameEntered.await(5, TimeUnit.SECONDS), "改名 IO 任务应已开始执行")

        // 在改名尚未结束时点「重置全部」
        rule.onNodeWithTag(TAG_RESET_ALL).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_RESET_ALL_CONFIRM).performClick()
        rule.waitForIdle()

        // 放行阻塞中的 IO 线程，等待其返回
        allowFinish.countDown()
        Thread.sleep(150)
        rule.waitForIdle()

        // 再次切回步骤 3：绝不能看到重置前旧任务的报告页，且完成通知回调为 0
        rule.onNodeWithTag(TAG_STEP_PLAN).performClick()
        rule.waitForIdle()
        assertTrue(
            rule.onAllNodesWithTag(TAG_REPORT_PAGE).fetchSemanticsNodes().isEmpty(),
            "resetAll 后迟到结束的旧改名协程不得复活旧 ExecutionReportPage",
        )
        rule.onNodeWithTag(TAG_A_PLAN_CONFIRM).assertIsDisplayed()
        assertEquals(0, completedCallbacks.get(), "已重置任务的迟到返回不得触发 onTaskCompleted 通知")
    }

    @Test
    fun `NamingPage syncs when parent pushes a new initialState`() {
        val item = SourceItem("p1", "c1", "", "raw", "jpg", 1024, 0, 0, 1)
        val collection = ImageCollection("c1", "图集", "图集", listOf(item))
        val order = pageOrderOf(collection.images)
        val initialA = setOverride(NamingState(NamingScheme("图集")), "p1", "覆盖A.jpg")
        val initialB = setOverride(NamingState(NamingScheme("图集")), "p1", "外部重置B.jpg")

        var externalNaming by mutableStateOf(initialA)

        rule.setContent {
            NamingPage(
                collection = collection,
                order = order,
                initialState = externalNaming,
                onStateChange = { externalNaming = it },
                contentInsets = WindowInsets(0, 0, 0, 0),
            )
        }
        rule.waitForIdle()

        fun fieldText(): String =
            rule.onNodeWithTag(proposalFieldTag("p1"))
                .fetchSemanticsNode()
                .config[SemanticsProperties.EditableText].text

        assertEquals("覆盖A.jpg", fieldText())

        // 上层直接切换 initialState（如外部应用模板或重置）
        externalNaming = initialB
        rule.waitForIdle()

        assertEquals("外部重置B.jpg", fieldText(), "NamingPage 必须响应上层传入的新 initialState")
    }
}
