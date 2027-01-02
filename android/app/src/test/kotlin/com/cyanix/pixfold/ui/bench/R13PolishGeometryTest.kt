package com.cyanix.pixfold.ui.bench

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.cyanix.pixfold.ActivityCompletionSnackbar
import com.cyanix.pixfold.domain.bench.ActivityKind
import com.cyanix.pixfold.domain.bench.ActivityRecord
import com.cyanix.pixfold.domain.bench.BookEditDraft
import com.cyanix.pixfold.domain.bench.BookPageEntry
import com.cyanix.pixfold.domain.bench.DeliveryEndpoint
import com.cyanix.pixfold.domain.bench.WorkbenchTab
import com.cyanix.pixfold.domain.comic.comicVolumesFrom
import com.cyanix.pixfold.domain.model.ImageCollection
import com.cyanix.pixfold.domain.model.NameComponent
import com.cyanix.pixfold.domain.model.NameComponentKind
import com.cyanix.pixfold.domain.model.NamingScheme
import com.cyanix.pixfold.domain.model.NamingState
import com.cyanix.pixfold.domain.model.SourceItem
import com.cyanix.pixfold.domain.naming.namingSchemeSeedOf
import com.cyanix.pixfold.domain.organize.organizeStateOf
import com.cyanix.pixfold.domain.plan.ConfirmFlowState
import com.cyanix.pixfold.domain.plan.ExecEntry
import com.cyanix.pixfold.domain.plan.ExecKind
import com.cyanix.pixfold.domain.plan.ExecOutcome
import com.cyanix.pixfold.domain.plan.ExecutionReport
import com.cyanix.pixfold.domain.text.Msg
import com.cyanix.pixfold.domain.text.TextKey
import com.cyanix.pixfold.domain.text.msg
import com.cyanix.pixfold.ui.PixFoldNativeTestHost
import com.cyanix.pixfold.ui.PixFoldUiTestDefaults
import com.cyanix.pixfold.ui.components.BottomBarInsetRegistry
import com.cyanix.pixfold.ui.components.LocalBottomBarInsetRegistry
import com.cyanix.pixfold.ui.components.PageActionBar
import com.cyanix.pixfold.ui.components.TAG_PAGE_ACTION_BAR
import com.cyanix.pixfold.ui.components.TAG_TWO_PANE_LEFT_FOOTER
import com.cyanix.pixfold.ui.organize.RenamePlanPage
import com.cyanix.pixfold.ui.organize.TAG_A_PLAN_FILTER_ISSUES
import com.cyanix.pixfold.ui.organize.TAG_A_PLAN_FILTER_NONE
import com.cyanix.pixfold.ui.plan.ExecutionReportPage
import com.cyanix.pixfold.ui.plan.TAG_PLAN_SUMMARY
import com.cyanix.pixfold.ui.plan.TAG_REPORT_FILTER_ISSUES
import com.cyanix.pixfold.ui.plan.TAG_REPORT_FILTER_NONE
import com.cyanix.pixfold.ui.plan.reportRowTag
import com.cyanix.pixfold.ui.text.textOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * r13 回归几何与文案测试（独立 `@GraphicsMode(NATIVE)` 类，避免污染非 NATIVE 测试的 classloader）：
 * - `#r7-1` `BottomBarInsetRegistry` 多 token 取最大 / 注销归零 / `1.0×` 与 `1.3×` 字体零重叠；
 * - `#r7-3` S7 改书筛选文案、仅删页空态、无改动空态、英文单复数；
 * - `#r13-2` `RenamePlanPage` 同名无变动项显示「将执行 0」「保持原样」「仅问题 (0)」。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = PixFoldUiTestDefaults.QUALIFIER_ZH_PHONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class R13PolishGeometryTest {

    @get:Rule
    val rule = createComposeRule()

    @Test
    fun `BottomBarInsetRegistry keeps max across tokens and resets when removed`() {
        val registry = BottomBarInsetRegistry()
        val tokenA = Any()
        val tokenB = Any()

        assertEquals(0, registry.bottomInsetPx)
        registry.report(tokenA, -10)
        assertEquals(0, registry.bottomInsetPx)

        registry.report(tokenA, 100)
        assertEquals(100, registry.bottomInsetPx)

        registry.report(tokenB, 180)
        assertEquals(180, registry.bottomInsetPx)

        registry.remove(tokenB)
        assertEquals(100, registry.bottomInsetPx)

        registry.remove(tokenA)
        assertEquals(0, registry.bottomInsetPx)
    }

    @Test
    fun `PageActionBar removes its inset token on dispose and snackbar drops to bottom`() {
        val registry = BottomBarInsetRegistry()
        var showBar by mutableStateOf(true)
        val rec = sampleActivityRecord()

        rule.setContent {
            PixFoldNativeTestHost(fontScale = 1.0f) {
                val context = LocalContext.current
                val scope = remember { CoroutineScope(Dispatchers.Main.immediate) }
                CompositionLocalProvider(LocalBottomBarInsetRegistry provides registry) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        Column(modifier = Modifier.fillMaxSize()) {
                            Spacer(modifier = Modifier.weight(1f))
                            if (showBar) {
                                PageActionBar(
                                    leading = { Button(onClick = {}) { Text("撤销") } },
                                    trailing = { Button(onClick = {}) { Text("完成") } },
                                )
                            }
                        }
                        ActivityCompletionSnackbar(
                            snackRec = rec,
                            context = context,
                            packTreeUri = null,
                            appScope = scope,
                            onDismiss = {},
                            onOpenActivityDetail = {},
                            onMarkUndone = { _, _ -> },
                            onRefreshAfterMutation = {},
                        )
                    }
                }
            }
        }
        rule.waitForIdle()

        assertTrue(registry.bottomInsetPx > 0, "底栏在屏时必须上报正高度")
        val snackWithBar = rule.onNodeWithTag(TAG_ACTIVITY_SNACKBAR).getUnclippedBoundsInRoot()

        showBar = false
        rule.waitForIdle()

        assertEquals(0, registry.bottomInsetPx, "底栏离屏后必须经 DisposableEffect 注销并归零")
        val snackWithoutBar = rule.onNodeWithTag(TAG_ACTIVITY_SNACKBAR).getUnclippedBoundsInRoot()
        assertTrue(
            snackWithoutBar.bottom > snackWithBar.bottom + 20.dp,
            "无底栏时 Snackbar 应回落至贴底（withBar=${snackWithBar.bottom}, withoutBar=${snackWithoutBar.bottom}）",
        )
    }

    @Test
    fun `ActivityCompletionSnackbar clears two-line PageActionBar at 1_0x font scale`() {
        assertSnackbarClearsTwoLineBar(fontScale = 1.0f)
    }

    @Test
    fun `ActivityCompletionSnackbar clears two-line PageActionBar at 1_3x font scale`() {
        assertSnackbarClearsTwoLineBar(fontScale = 1.3f)
    }

    @Test
    fun `book edit filter shows deleted-only and zero-change empty states in zh-rCN`() {
        var draft by mutableStateOf(draftWithDeleted(deletedCount = 2))
        rule.setContent {
            PixFoldNativeTestHost(fontScale = 1.0f) {
                BookEditPagesPanel(
                    draft = draft,
                    selectedIds = emptySet(),
                    onSelectedIdsChange = {},
                    onRequestAdd = {},
                    onRequestReplace = {},
                    onDeleteSelected = {},
                    onResetEdits = {},
                    onExitEdit = {},
                    onGoToDelivery = {},
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        rule.waitForIdle()

        assertEquals("新增/替换 (0)", nodeText(TAG_BOOK_EDIT_FILTER_CHANGED))
        rule.onNodeWithTag(TAG_BOOK_EDIT_FILTER_CHANGED).performClick()
        rule.waitForIdle()

        rule.onNodeWithTag(TAG_BOOK_EDIT_FILTER_EMPTY).assertIsDisplayed()
        rule.onNodeWithText("仅删除 2 页，无新增或替换").assertIsDisplayed()
        val emptyLayout = textLayoutOf("仅删除 2 页，无新增或替换")
        assertEquals(1, emptyLayout.lineCount, "361dp 竖屏下精简后的仅删页空态应稳落单行")

        draft = draftWithDeleted(deletedCount = 0)
        rule.waitForIdle()

        rule.onNodeWithTag(TAG_BOOK_EDIT_FILTER_EMPTY).assertIsDisplayed()
        rule.onNodeWithText("暂无新增或替换的页面").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [36], qualifiers = PixFoldUiTestDefaults.QUALIFIER_EN_PHONE)
    fun `book edit filter uses proper English plurals for deleted-only and zero-change states`() {
        var draft by mutableStateOf(draftWithDeleted(deletedCount = 1))
        rule.setContent {
            PixFoldNativeTestHost(fontScale = 1.0f) {
                BookEditPagesPanel(
                    draft = draft,
                    selectedIds = emptySet(),
                    onSelectedIdsChange = {},
                    onRequestAdd = {},
                    onRequestReplace = {},
                    onDeleteSelected = {},
                    onResetEdits = {},
                    onExitEdit = {},
                    onGoToDelivery = {},
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        rule.waitForIdle()

        assertEquals("Added/Replaced (0)", nodeText(TAG_BOOK_EDIT_FILTER_CHANGED))
        rule.onNodeWithTag(TAG_BOOK_EDIT_FILTER_CHANGED).performClick()
        rule.waitForIdle()

        rule.onNodeWithTag(TAG_BOOK_EDIT_FILTER_EMPTY).assertIsDisplayed()
        rule.onNodeWithText("1 page deleted · none added or replaced").assertIsDisplayed()

        draft = draftWithDeleted(deletedCount = 2)
        rule.waitForIdle()
        rule.onNodeWithText("2 pages deleted · none added or replaced").assertIsDisplayed()

        draft = draftWithDeleted(deletedCount = 0)
        rule.waitForIdle()
        rule.onNodeWithText("No added or replaced pages yet").assertIsDisplayed()
    }

    @Test
    fun `RenamePlanPage shows zero runnable, unchanged pills, and zero issues filter for identical names`() {
        val items = listOf(
            SourceItem("u0", "u-col", "", "000", "jpg", 1024L, 0L, null, 0),
            SourceItem("u1", "u-col", "", "001", "jpg", 1024L, 0L, null, 1),
        )
        val col = ImageCollection("u-col", "原名集", "原名集", items)
        val naming = NamingState(
            NamingScheme(
                rootDirName = "原名集",
                components = listOf(NameComponent(NameComponentKind.OrigName)),
            ),
        )

        rule.setContent {
            PixFoldNativeTestHost(fontScale = 1.0f) {
                RenamePlanPage(
                    collections = listOf(col),
                    orders = emptyMap(),
                    namingState = naming,
                    cleanEmptyDirs = false,
                    onCleanEmptyDirsChange = {},
                    flow = ConfirmFlowState(),
                    onStartConfirm = {},
                    onConfirmStep = {},
                    onCancelConfirm = {},
                    onExecute = {},
                    contentInsets = WindowInsets(0, 0, 0, 0),
                    onBack = {},
                )
            }
        }
        rule.waitForIdle()

        val summary = nodeText(TAG_PLAN_SUMMARY)
        assertTrue(summary.contains("将执行 0"), "同名无变动计划必须显示将执行 0，实际=\"$summary\"")
        rule.onAllNodesWithText("保持原样").assertCountEquals(2)
        assertEquals("仅问题（0）", nodeText(TAG_A_PLAN_FILTER_ISSUES))

        rule.onNodeWithTag(TAG_A_PLAN_FILTER_ISSUES).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_A_PLAN_FILTER_NONE).assertIsDisplayed()
    }

    @Test
    fun `ActivityCompletionSnackbar fits single row without ellipsis for clean zh success`() {
        val rec = sampleActivityRecord(succeededCount = 2, failedCount = 0, skippedCount = 0)
        rule.setContent {
            PixFoldNativeTestHost(fontScale = 1.0f) {
                val context = LocalContext.current
                val scope = remember { CoroutineScope(Dispatchers.Main.immediate) }
                Box(modifier = Modifier.fillMaxSize()) {
                    ActivityCompletionSnackbar(
                        snackRec = rec,
                        context = context,
                        packTreeUri = null,
                        appScope = scope,
                        onDismiss = {},
                        onOpenActivityDetail = {},
                        onMarkUndone = { _, _ -> },
                        onRefreshAfterMutation = {},
                    )
                }
            }
        }
        rule.waitForIdle()

        assertEquals("重命名完成 · 成功 2", nodeText(TAG_ACTIVITY_SNACKBAR_MESSAGE))
        val layout = textLayoutOfTag(TAG_ACTIVITY_SNACKBAR_MESSAGE)
        val diag = "lines=${layout.lineCount} ellip=${(0 until layout.lineCount).map { layout.isLineEllipsized(it) }} " +
            "size=${layout.size} constraints=${layout.layoutInput.constraints}"
        assertEquals(1, layout.lineCount, diag)
        assertTrue(
            (0 until layout.lineCount).none { layout.isLineEllipsized(it) },
            "单行全成功 Snackbar 不得发生省略截断: $diag",
        )
        assertTrue(layout.size.width <= layout.layoutInput.constraints.maxWidth, "单行文案宽度不得超出可用约束: $diag")

        val msgBounds = rule.onNodeWithTag(TAG_ACTIVITY_SNACKBAR_MESSAGE).getUnclippedBoundsInRoot()
        val actBounds = rule.onNodeWithTag(TAG_ACTIVITY_SNACKBAR_ACTIONS).getUnclippedBoundsInRoot()
        assertTrue(msgBounds.right <= actBounds.left, "单行布局下文案与按钮不得水平重叠")
        assertTrue(
            msgBounds.top < actBounds.bottom && actBounds.top < msgBounds.bottom,
            "单行布局下文案与按钮应处于同一垂直行（msg=$msgBounds, act=$actBounds）",
        )
    }

    @Test
    fun `ActivityCompletionSnackbar switches to two-line actionOnNewLine without ellipsis when failed`() {
        val registry = BottomBarInsetRegistry()
        val rec = sampleActivityRecord(succeededCount = 12, failedCount = 1, skippedCount = 0)
        rule.setContent {
            PixFoldNativeTestHost(fontScale = 1.0f) {
                val context = LocalContext.current
                val scope = remember { CoroutineScope(Dispatchers.Main.immediate) }
                CompositionLocalProvider(LocalBottomBarInsetRegistry provides registry) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        Column(modifier = Modifier.fillMaxSize()) {
                            Spacer(modifier = Modifier.weight(1f))
                            PageActionBar(
                                leading = { Button(onClick = {}) { Text("撤销") } },
                                trailing = { Button(onClick = {}) { Text("完成") } },
                                extraContent = { Text("第一行补充说明\n第二行补充说明") },
                            )
                        }
                        ActivityCompletionSnackbar(
                            snackRec = rec,
                            context = context,
                            packTreeUri = null,
                            appScope = scope,
                            onDismiss = {},
                            onOpenActivityDetail = {},
                            onMarkUndone = { _, _ -> },
                            onRefreshAfterMutation = {},
                        )
                    }
                }
            }
        }
        rule.waitForIdle()

        assertEquals("重命名完成 · 成功 12 · 失败 1", nodeText(TAG_ACTIVITY_SNACKBAR_MESSAGE))
        val layout = textLayoutOfTag(TAG_ACTIVITY_SNACKBAR_MESSAGE)
        val diag = "lines=${layout.lineCount} ellip=${(0 until layout.lineCount).map { layout.isLineEllipsized(it) }} " +
            "size=${layout.size} constraints=${layout.layoutInput.constraints}"
        assertTrue(
            (0 until layout.lineCount).none { layout.isLineEllipsized(it) },
            "双行 Snackbar 不得发生省略截断: $diag",
        )
        assertTrue(layout.size.width <= layout.layoutInput.constraints.maxWidth, "双行文案宽度不得超出可用约束: $diag")

        val msgBounds = rule.onNodeWithTag(TAG_ACTIVITY_SNACKBAR_MESSAGE).getUnclippedBoundsInRoot()
        val actBounds = rule.onNodeWithTag(TAG_ACTIVITY_SNACKBAR_ACTIONS).getUnclippedBoundsInRoot()
        assertTrue(
            msgBounds.bottom <= actBounds.top,
            "放不下时应切为双行 actionOnNewLine（msg.bottom=${msgBounds.bottom}, act.top=${actBounds.top}）",
        )
        val snackBounds = rule.onNodeWithTag(TAG_ACTIVITY_SNACKBAR).getUnclippedBoundsInRoot()
        val barBounds = rule.onNodeWithTag(TAG_PAGE_ACTION_BAR).getUnclippedBoundsInRoot()
        assertTrue(
            snackBounds.bottom <= barBounds.top,
            "双行 Snackbar 仍不得压住底栏（snack.bottom=${snackBounds.bottom}, bar.top=${barBounds.top}）",
        )
    }

    @Test
    fun `ActivityCompletionSnackbar shows skipped summary when all items skipped`() {
        val rec = sampleActivityRecord(succeededCount = 0, failedCount = 0, skippedCount = 16)
        rule.setContent {
            PixFoldNativeTestHost(fontScale = 1.0f) {
                val context = LocalContext.current
                val scope = remember { CoroutineScope(Dispatchers.Main.immediate) }
                Box(modifier = Modifier.fillMaxSize()) {
                    ActivityCompletionSnackbar(
                        snackRec = rec,
                        context = context,
                        packTreeUri = null,
                        appScope = scope,
                        onDismiss = {},
                        onOpenActivityDetail = {},
                        onMarkUndone = { _, _ -> },
                        onRefreshAfterMutation = {},
                    )
                }
            }
        }
        rule.waitForIdle()

        assertEquals("重命名完成 · 已跳过 16", nodeText(TAG_ACTIVITY_SNACKBAR_MESSAGE))
    }

    @Test
    fun `book edit 3-row matrix aligns edge-to-edge and handles disabled reset and filter toggles in portrait`() {
        var exitClicked = false
        rule.setContent {
            PixFoldNativeTestHost(fontScale = 1.0f) {
                BookEditPagesPanel(
                    draft = draftWithDeleted(deletedCount = 0),
                    selectedIds = emptySet(),
                    onSelectedIdsChange = {},
                    onRequestAdd = {},
                    onRequestReplace = {},
                    onDeleteSelected = {},
                    onResetEdits = {},
                    onExitEdit = { exitClicked = true },
                    onGoToDelivery = {},
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        rule.waitForIdle()

        rule.onNodeWithTag(TAG_BOOK_EDIT_ADD).assertIsDisplayed().assertIsEnabled()
        rule.onNodeWithTag(TAG_BOOK_EDIT_REPLACE).assertIsDisplayed().assertIsNotEnabled()
        rule.onNodeWithTag(TAG_BOOK_EDIT_DELETE).assertIsDisplayed().assertIsNotEnabled()
        rule.onNodeWithTag(TAG_BOOK_EDIT_RESET).assertIsDisplayed().assertIsNotEnabled()
        rule.onNodeWithTag(TAG_BOOK_EDIT_EXIT).assertIsDisplayed().assertIsEnabled()

        val addBounds = rule.onNodeWithTag(TAG_BOOK_EDIT_ADD).getUnclippedBoundsInRoot()
        val replaceBounds = rule.onNodeWithTag(TAG_BOOK_EDIT_REPLACE).getUnclippedBoundsInRoot()
        val deleteBounds = rule.onNodeWithTag(TAG_BOOK_EDIT_DELETE).getUnclippedBoundsInRoot()
        val allBounds = rule.onNodeWithTag(TAG_BOOK_EDIT_FILTER_ALL).assertIsDisplayed().getUnclippedBoundsInRoot()
        val changedBounds = rule.onNodeWithTag(TAG_BOOK_EDIT_FILTER_CHANGED).assertIsDisplayed().getUnclippedBoundsInRoot()
        val resetBounds = rule.onNodeWithTag(TAG_BOOK_EDIT_RESET).getUnclippedBoundsInRoot()
        val exitBounds = rule.onNodeWithTag(TAG_BOOK_EDIT_EXIT).getUnclippedBoundsInRoot()

        val allTags = listOf(
            TAG_BOOK_EDIT_ADD,
            TAG_BOOK_EDIT_REPLACE,
            TAG_BOOK_EDIT_DELETE,
            TAG_BOOK_EDIT_FILTER_ALL,
            TAG_BOOK_EDIT_FILTER_CHANGED,
            TAG_BOOK_EDIT_RESET,
            TAG_BOOK_EDIT_EXIT,
        )
        listOf(addBounds, replaceBounds, deleteBounds, allBounds, changedBounds, resetBounds, exitBounds)
            .zip(allTags)
            .forEach { (b, tag) ->
                assertTrue(b.bottom - b.top >= 48.dp, "$tag 高度应 ≥48dp，实际=${b.bottom - b.top}")
            }
        rule.onNodeWithTag(TAG_BOOK_EDIT_ADD).assertContentDescriptionEquals("添加页面")
        rule.onNodeWithTag(TAG_BOOK_EDIT_REPLACE).assertContentDescriptionEquals("替换所选")
        rule.onNodeWithTag(TAG_BOOK_EDIT_DELETE).assertContentDescriptionEquals("删除所选")
        listOf(
            TAG_BOOK_EDIT_FILTER_ALL,
            TAG_BOOK_EDIT_FILTER_CHANGED,
            TAG_BOOK_EDIT_RESET,
            TAG_BOOK_EDIT_EXIT,
        ).forEach { assertTagNotEllipsized(it) }

        assertTrue(abs((addBounds.top - replaceBounds.top).value) <= 1f && abs((replaceBounds.top - deleteBounds.top).value) <= 1f)
        assertTrue(abs((addBounds.bottom - replaceBounds.bottom).value) <= 1f && abs((replaceBounds.bottom - deleteBounds.bottom).value) <= 1f)
        val addW = (addBounds.right - addBounds.left).value
        val replaceW = (replaceBounds.right - replaceBounds.left).value
        val deleteW = (deleteBounds.right - deleteBounds.left).value
        assertTrue(abs(addW - replaceW) <= 2f && abs(replaceW - deleteW) <= 2f, "第 1 行应三等分: $addW / $replaceW / $deleteW")
        assertTrue(addBounds.right < replaceBounds.left && replaceBounds.right < deleteBounds.left)

        assertTrue(abs((allBounds.top - changedBounds.top).value) <= 1f && abs((allBounds.bottom - changedBounds.bottom).value) <= 1f)
        assertTrue(allBounds.top > addBounds.bottom)
        assertTrue(abs(allBounds.left.value - addBounds.left.value) <= 1.5f, "第 2 行左缘应与第 1 行对齐")
        assertTrue(abs(changedBounds.right.value - deleteBounds.right.value) <= 1.5f, "第 2 行右缘应与第 1 行对齐")
        assertTrue(allBounds.right <= changedBounds.left)

        assertTrue(abs((resetBounds.top - exitBounds.top).value) <= 1f && abs((resetBounds.bottom - exitBounds.bottom).value) <= 1f)
        val resetW = (resetBounds.right - resetBounds.left).value
        val exitW = (exitBounds.right - exitBounds.left).value
        assertTrue(abs(resetW - exitW) <= 2f, "第 3 行应二等分: $resetW / $exitW")
        assertTrue(resetBounds.top > allBounds.bottom)
        assertTrue(abs(resetBounds.left.value - addBounds.left.value) <= 1.5f, "第 3 行左缘应与第 1 行对齐")
        assertTrue(abs(exitBounds.right.value - deleteBounds.right.value) <= 1.5f, "第 3 行右缘应与第 1 行对齐")
        assertTrue(resetBounds.right < exitBounds.left)

        rule.onNodeWithTag(TAG_BOOK_EDIT_FILTER_CHANGED).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_BOOK_EDIT_FILTER_EMPTY).assertIsDisplayed()

        rule.onNodeWithTag(TAG_BOOK_EDIT_FILTER_ALL).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_BOOK_EDIT_GRID).assertIsDisplayed()

        rule.onNodeWithTag(TAG_BOOK_EDIT_EXIT).performClick()
        rule.waitForIdle()
        assertTrue(exitClicked, "点击完成编辑应触发 onExitEdit")
    }

    @Test
    @Config(sdk = [36], qualifiers = "zh-rCN-w794dp-h361dp-560dpi")
    fun `book edit 3-row matrix clears left footer without clipping in 794x361dp landscape`() {
        val pages = (1..6).map { idx ->
            SourceItem(
                id = "l-$idx",
                collectionId = "l-col",
                dir = "Vol_01",
                baseName = "page_${idx.toString().padStart(3, '0')}",
                ext = "jpg",
                sizeBytes = 2048L,
                modifiedEpochMillis = 1_734_600_000_000L + idx,
                createdEpochMillis = null,
                seed = idx,
            )
        }
        val col = ImageCollection("l-col", "第01卷", "Vol_01", pages)
        val vol = comicVolumesFrom(listOf(col), "test", { false }).single()

        rule.setContent {
            PixFoldNativeTestHost(fontScale = 1.0f) {
                CollectionWorkbenchScreen(
                    collection = col,
                    volume = vol,
                    rootPath = "test",
                    organizeState = organizeStateOf(listOf(col)),
                    onOrganizeStateChange = {},
                    namingState = NamingState(namingSchemeSeedOf(listOf(col))),
                    onNamingStateChange = {},
                    endpoint = DeliveryEndpoint.PackToCbz,
                    onEndpointChange = {},
                    onVolumeChange = {},
                    onBack = {},
                    initialTab = WorkbenchTab.Pages,
                    initialBookEditMode = true,
                    contentInsets = WindowInsets(left = 40.dp, top = 40.dp),
                )
            }
        }
        rule.waitForIdle()

        rule.onAllNodesWithTag(TAG_WORKBENCH_TAB_PAGES).assertCountEquals(0)
        rule.onAllNodesWithTag(TAG_WORKBENCH_TAB_INFO).assertCountEquals(0)
        rule.onAllNodesWithTag(TAG_WORKBENCH_TAB_DELIVERY).assertCountEquals(0)

        val allTags = listOf(
            TAG_BOOK_EDIT_ADD,
            TAG_BOOK_EDIT_REPLACE,
            TAG_BOOK_EDIT_DELETE,
            TAG_BOOK_EDIT_FILTER_ALL,
            TAG_BOOK_EDIT_FILTER_CHANGED,
            TAG_BOOK_EDIT_RESET,
            TAG_BOOK_EDIT_EXIT,
        )
        val iconTags = setOf(TAG_BOOK_EDIT_ADD, TAG_BOOK_EDIT_REPLACE, TAG_BOOK_EDIT_DELETE)
        val boundsByTag = allTags.associateWith { tag ->
            val b = rule.onNodeWithTag(tag).assertIsDisplayed().getUnclippedBoundsInRoot()
            assertTrue(b.bottom - b.top >= 48.dp, "$tag 横屏高度应 ≥48dp，实际=${b.bottom - b.top}")
            if (tag !in iconTags) {
                assertTagNotEllipsized(tag)
            }
            b
        }
        rule.onNodeWithTag(TAG_BOOK_EDIT_ADD).assertContentDescriptionEquals("添加页面")
        rule.onNodeWithTag(TAG_BOOK_EDIT_REPLACE).assertContentDescriptionEquals("替换所选")
        rule.onNodeWithTag(TAG_BOOK_EDIT_DELETE).assertContentDescriptionEquals("删除所选")
        val addBounds = boundsByTag.getValue(TAG_BOOK_EDIT_ADD)
        val deleteBounds = boundsByTag.getValue(TAG_BOOK_EDIT_DELETE)
        val allBounds = boundsByTag.getValue(TAG_BOOK_EDIT_FILTER_ALL)
        val changedBounds = boundsByTag.getValue(TAG_BOOK_EDIT_FILTER_CHANGED)
        val resetBounds = boundsByTag.getValue(TAG_BOOK_EDIT_RESET)
        val exitBounds = boundsByTag.getValue(TAG_BOOK_EDIT_EXIT)

        assertTrue(abs(allBounds.left.value - addBounds.left.value) <= 1.5f, "横屏第 2 行左缘应与第 1 行对齐")
        assertTrue(abs(resetBounds.left.value - addBounds.left.value) <= 1.5f, "横屏第 3 行左缘应与第 1 行对齐")
        assertTrue(abs(changedBounds.right.value - deleteBounds.right.value) <= 1.5f, "横屏第 2 行右缘应与第 1 行对齐")
        assertTrue(abs(exitBounds.right.value - deleteBounds.right.value) <= 1.5f, "横屏第 3 行右缘应与第 1 行对齐")

        val footerBounds = rule.onNodeWithTag(TAG_TWO_PANE_LEFT_FOOTER).assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue(
            resetBounds.bottom <= footerBounds.top,
            "横屏第 3 行还原改动底缘不得压入/裁切于底栏（reset.bottom=${resetBounds.bottom}, footer.top=${footerBounds.top}）",
        )
        assertTrue(
            exitBounds.bottom <= footerBounds.top,
            "横屏第 3 行完成编辑底缘不得压入/裁切于底栏（exit.bottom=${exitBounds.bottom}, footer.top=${footerBounds.top}）",
        )

        rule.onNodeWithTag(TAG_BOOK_EDIT_EXIT).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_WORKBENCH_TAB_PAGES).assertIsDisplayed()
    }

    @Test
    fun `ExecutionReportPage excludes OpStatusUnchanged skips from issues filter while keeping conflicts and failures`() {
        val mixedReport = ExecutionReport(
            kind = ExecKind.Rename,
            entries = listOf(
                ExecEntry("u0", "000.jpg", ExecOutcome.Skipped, reason = msg(TextKey.OpStatusUnchanged)),
                ExecEntry("u1", "001.jpg", ExecOutcome.Skipped, reason = msg(TextKey.OpStatusUnchanged)),
                ExecEntry("c2", "002.jpg", ExecOutcome.Skipped, reason = msg(TextKey.OpStatusSkip)),
                ExecEntry("f3", "003.jpg", ExecOutcome.Failed, reason = msg(TextKey.RenameFailIo)),
            ),
        )
        val allUnchangedReport = ExecutionReport(
            kind = ExecKind.Rename,
            entries = (0..2).map { idx ->
                ExecEntry("au$idx", "00$idx.jpg", ExecOutcome.Skipped, reason = msg(TextKey.OpStatusUnchanged))
            },
        )
        var currentReport by mutableStateOf(mixedReport)
        rule.setContent {
            PixFoldNativeTestHost(fontScale = 1.0f) {
                ExecutionReportPage(
                    report = currentReport,
                    undoMessage = msg(TextKey.UndoNothing),
                    onUndoScope = {},
                    onDone = {},
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        rule.waitForIdle()

        assertEquals("仅问题（2）", nodeText(TAG_REPORT_FILTER_ISSUES))
        rule.onNodeWithTag(TAG_REPORT_FILTER_ISSUES).performClick()
        rule.waitForIdle()
        rule.onAllNodesWithTag(reportRowTag(0)).assertCountEquals(0)
        rule.onAllNodesWithTag(reportRowTag(1)).assertCountEquals(0)
        rule.onNodeWithTag(reportRowTag(2)).assertIsDisplayed()
        rule.onNodeWithTag(reportRowTag(3)).assertIsDisplayed()

        currentReport = allUnchangedReport
        rule.waitForIdle()
        assertEquals("仅问题（0）", nodeText(TAG_REPORT_FILTER_ISSUES))
        rule.onNodeWithTag(TAG_REPORT_FILTER_NONE).assertIsDisplayed()
    }

    @Test
    fun `rename confirm summary omits conflict wording in zh`() {
        var resolved = ""
        rule.setContent {
            PixFoldNativeTestHost(fontScale = 1.0f) {
                resolved = textOf(Msg(TextKey.RenameSummary, listOf(0, 16)))
            }
        }
        rule.waitForIdle()
        assertEquals("将重命名 0 项（跳过 16 项）", resolved)
    }

    private fun assertSnackbarClearsTwoLineBar(fontScale: Float) {
        val registry = BottomBarInsetRegistry()
        val rec = sampleActivityRecord()

        rule.setContent {
            PixFoldNativeTestHost(fontScale = fontScale) {
                val context = LocalContext.current
                val scope = remember { CoroutineScope(Dispatchers.Main.immediate) }
                CompositionLocalProvider(LocalBottomBarInsetRegistry provides registry) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        Column(modifier = Modifier.fillMaxSize()) {
                            Spacer(modifier = Modifier.weight(1f))
                            PageActionBar(
                                leading = { Button(onClick = {}) { Text("撤销") } },
                                trailing = { Button(onClick = {}) { Text("完成") } },
                                extraContent = {
                                    Text("第一行补充说明：无冲突跳过，可安全返回。\n第二行补充说明：点击查看报告核对明细。")
                                },
                            )
                        }
                        ActivityCompletionSnackbar(
                            snackRec = rec,
                            context = context,
                            packTreeUri = null,
                            appScope = scope,
                            onDismiss = {},
                            onOpenActivityDetail = {},
                            onMarkUndone = { _, _ -> },
                            onRefreshAfterMutation = {},
                        )
                    }
                }
            }
        }
        rule.waitForIdle()

        val snackBounds = rule.onNodeWithTag(TAG_ACTIVITY_SNACKBAR).getUnclippedBoundsInRoot()
        val barBounds = rule.onNodeWithTag(TAG_PAGE_ACTION_BAR).getUnclippedBoundsInRoot()
        assertTrue(
            snackBounds.bottom <= barBounds.top,
            "fontScale=$fontScale 下 Snackbar 不得压住双行底栏（snack.bottom=${snackBounds.bottom}, bar.top=${barBounds.top}）",
        )
        assertTrue(
            barBounds.top - snackBounds.bottom >= 8.dp,
            "fontScale=$fontScale 下 Snackbar 与底栏间距应至少 8dp（actual=${barBounds.top - snackBounds.bottom}）",
        )
    }

    private fun nodeText(tag: String): String =
        rule.onNodeWithTag(tag)
            .fetchSemanticsNode()
            .config[SemanticsProperties.Text]
            .joinToString("") { it.text }

    private fun textLayoutOf(text: String): TextLayoutResult {
        val layouts = mutableListOf<TextLayoutResult>()
        val _ = rule.onNodeWithText(text)
            .fetchSemanticsNode()
            .config[SemanticsActions.GetTextLayoutResult]
            .action
            ?.invoke(layouts)
        return layouts.first()
    }

    private fun assertTagNotEllipsized(tag: String) {
        val layout = textLayoutOfTag(tag)
        val diag = "tag=$tag lines=${layout.lineCount} ellip=${(0 until layout.lineCount).map { layout.isLineEllipsized(it) }} " +
            "size=${layout.size} constraints=${layout.layoutInput.constraints}"
        assertEquals(1, layout.lineCount, "按钮文案应稳落单行: $diag")
        assertTrue((0 until layout.lineCount).none { layout.isLineEllipsized(it) }, "按钮文案不得省略截断: $diag")
        assertTrue(layout.size.width <= layout.layoutInput.constraints.maxWidth, "按钮文案宽度不得超出可用约束: $diag")
    }

    private fun textLayoutOfTag(tag: String): TextLayoutResult {
        val layouts = mutableListOf<TextLayoutResult>()
        val _ = rule.onNodeWithTag(tag)
            .fetchSemanticsNode()
            .config[SemanticsActions.GetTextLayoutResult]
            .action
            ?.invoke(layouts)
        return layouts.first()
    }

    private fun draftWithDeleted(deletedCount: Int): BookEditDraft {
        val base = (1..4).map { idx ->
            SourceItem(
                id = "g-$idx",
                collectionId = "g-col",
                dir = "Book",
                baseName = "page_$idx",
                ext = "jpg",
                sizeBytes = 1024L,
                modifiedEpochMillis = 0L,
                createdEpochMillis = null,
                seed = idx,
            )
        }
        val kept = if (deletedCount > 0) base.drop(deletedCount) else base
        return BookEditDraft(
            basePages = base,
            workingPages = kept.map { BookPageEntry(item = it) },
            deletedCount = deletedCount,
        )
    }

    private fun sampleActivityRecord(
        succeededCount: Int = 1,
        failedCount: Int = 0,
        skippedCount: Int = 0,
    ): ActivityRecord {
        val entries = buildList {
            repeat(succeededCount) { idx ->
                add(
                    ExecEntry(
                        id = "ok-$idx",
                        label = "a_$idx.jpg → b_$idx.jpg",
                        outcome = ExecOutcome.Succeeded,
                        createdPath = "test/b_$idx.jpg",
                        originalPath = "test/a_$idx.jpg",
                    ),
                )
            }
            repeat(failedCount) { idx ->
                add(
                    ExecEntry(
                        id = "fail-$idx",
                        label = "f_$idx.jpg",
                        outcome = ExecOutcome.Failed,
                        reason = msg(TextKey.RenameFailIo),
                    ),
                )
            }
            repeat(skippedCount) { idx ->
                add(
                    ExecEntry(
                        id = "skip-$idx",
                        label = "s_$idx.jpg",
                        outcome = ExecOutcome.Skipped,
                        reason = msg(TextKey.OpStatusUnchanged),
                    ),
                )
            }
        }
        return ActivityRecord(
            id = "act:geo-${succeededCount}-${failedCount}-${skippedCount}",
            kind = ActivityKind.Rename,
            timestampEpochMs = 1_798_385_000_000L,
            workspaceName = "test",
            report = ExecutionReport(
                kind = ExecKind.Rename,
                entries = entries,
            ),
        )
    }
}
