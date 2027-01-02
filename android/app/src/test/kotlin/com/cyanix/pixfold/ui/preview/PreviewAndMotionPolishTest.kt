package com.cyanix.pixfold.ui.preview

import android.content.Context
import android.graphics.Color as AndroidColor
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.core.app.ApplicationProvider
import com.cyanix.pixfold.R
import com.cyanix.pixfold.TestText
import com.cyanix.pixfold.domain.mock.MockData
import com.cyanix.pixfold.domain.model.SourceItem
import com.cyanix.pixfold.domain.settings.AccentChoice
import com.cyanix.pixfold.domain.settings.PixFoldSettings
import com.cyanix.pixfold.domain.settings.ThemeMode
import com.cyanix.pixfold.domain.source.WorkspaceEntry
import com.cyanix.pixfold.domain.source.WorkspaceHandle
import com.cyanix.pixfold.domain.source.WorkspaceListing
import com.cyanix.pixfold.domain.task.TaskProgress
import com.cyanix.pixfold.ui.HomeScreen
import com.cyanix.pixfold.ui.PixFoldNativeTestHost
import com.cyanix.pixfold.ui.PixFoldUiTestDefaults
import com.cyanix.pixfold.ui.assertAccessibleTargets
import com.cyanix.pixfold.ui.assertAllNodesFitViewport
import com.cyanix.pixfold.ui.assertFitsViewport
import com.cyanix.pixfold.ui.components.DialogBlurController
import com.cyanix.pixfold.ui.components.DialogBlurHost
import com.cyanix.pixfold.ui.components.PackProgressDialog
import com.cyanix.pixfold.ui.components.PixFoldInfoDialog
import com.cyanix.pixfold.ui.components.ScrollToTopButton
import com.cyanix.pixfold.ui.components.TAG_PACK_PROGRESS_DIALOG
import com.cyanix.pixfold.ui.components.TAG_SCROLL_TO_TOP
import com.cyanix.pixfold.ui.components.TAG_TASK_CANCEL
import com.cyanix.pixfold.ui.workspace.TAG_WORKSPACE_DRAG_HINT
import com.cyanix.pixfold.ui.workspace.WorkspaceListDialog
import com.cyanix.pixfold.ui.workspace.WorkspaceState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * D4a UI 打磨（预览沉浸态与弹性缩放、弹窗模糊动效、矢量回顶按钮、首页/工作区弹窗/打包进度细节）专项守卫。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = PixFoldUiTestDefaults.QUALIFIER_ZH_PHONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PreviewAndMotionPolishTest {

    @get:Rule
    val rule = createComposeRule()

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private fun items(n: Int): List<SourceItem> = (1..n).map {
        SourceItem(
            id = "p$it",
            collectionId = "c",
            dir = "",
            baseName = "img$it",
            ext = "jpg",
            sizeBytes = 1024L * it,
            modifiedEpochMillis = 0L,
            createdEpochMillis = null,
            seed = it,
        )
    }

    private fun listing(name: String, granted: Boolean, pinned: Boolean = false) =
        WorkspaceListing(
            entry = WorkspaceEntry(
                handle = WorkspaceHandle("content://com.cyanix.pixfold.test/tree/$name", name),
                pinned = pinned,
            ),
            granted = granted,
        )

    private fun readAppSource(relativePath: String): String {
        val file = File(relativePath).takeIf { it.exists() } ?: File("android/app/$relativePath")
        assertTrue(file.exists(), "源码文件不存在: ${file.path}")
        return file.readText()
    }

    // ==================== 1. ImagePreview ====================

    @Test
    fun `imagePreview single tap toggles immersive chrome visibility`() {
        rule.setContent {
            PixFoldNativeTestHost(
                settings = PixFoldSettings(themeMode = ThemeMode.Dark, accent = AccentChoice.Default),
            ) {
                ImagePreview(
                    items = items(3),
                    initialIndex = 0,
                    onClose = {},
                )
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_PREVIEW_TOOLBAR).assertIsDisplayed()
        rule.onNodeWithTag(TAG_PREVIEW_CLOSE).assertIsDisplayed()

        // 单击隐藏顶部与底部浮层
        rule.onNodeWithTag(TAG_PREVIEW_IMAGE).performTouchInput { click(center) }
        rule.mainClock.advanceTimeBy(500L)
        rule.waitForIdle()
        assertTrue(
            rule.onAllNodesWithTag(TAG_PREVIEW_TOOLBAR).fetchSemanticsNodes().isEmpty(),
            "单击图片后底部浮条应隐藏进入沉浸态",
        )
        assertTrue(
            rule.onAllNodesWithTag(TAG_PREVIEW_CLOSE).fetchSemanticsNodes().isEmpty(),
            "单击图片后顶部关闭按钮应随顶栏隐藏",
        )

        // 再次单击恢复浮层
        rule.onNodeWithTag(TAG_PREVIEW_IMAGE).performTouchInput { click(center) }
        rule.mainClock.advanceTimeBy(500L)
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_PREVIEW_TOOLBAR).assertIsDisplayed()
        rule.onNodeWithTag(TAG_PREVIEW_CLOSE).assertIsDisplayed()
    }

    @Test
    fun `imagePreview double tap shows 48dp zoom reset pill and tapping resets zoom to 1_00`() {
        rule.setContent {
            PixFoldNativeTestHost(
                settings = PixFoldSettings(themeMode = ThemeMode.Dark, accent = AccentChoice.Default),
            ) {
                ImagePreview(
                    items = items(3),
                    initialIndex = 0,
                    onClose = {},
                )
            }
        }
        rule.waitForIdle()

        // 初始 1× 不显示复位胶囊，且全节点落在 361dp 视口内
        assertTrue(
            rule.onAllNodesWithTag(TAG_PREVIEW_ZOOM_RESET).fetchSemanticsNodes().isEmpty(),
            "1× 初始态不应显示缩放复位胶囊",
        )
        assertAllNodesFitViewport(rule)
        assertAccessibleTargets(rule)

        // 双击放大到 2×，复位胶囊出现且触控目标 >= 48dp
        rule.onNodeWithTag(TAG_PREVIEW_IMAGE).performTouchInput { doubleClick(center) }
        rule.waitForIdle()

        val zoomedState = rule.onNodeWithTag(TAG_PREVIEW_IMAGE)
            .fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription)
        assertEquals(TestText.of(R.string.preview_zoom_cd, zoomAmount(2f)), zoomedState)

        val resetPill = rule.onNodeWithTag(TAG_PREVIEW_ZOOM_RESET)
        resetPill.assertIsDisplayed()
        resetPill.assertTextContains("2.0×", substring = true)

        val bounds = resetPill.getUnclippedBoundsInRoot()
        assertTrue(
            (bounds.bottom - bounds.top).value >= 48f - 0.5f,
            "缩放复位胶囊高度必须 >= 48dp，实测 ${(bounds.bottom - bounds.top).value}dp",
        )
        assertTrue(
            (bounds.right - bounds.left).value >= 48f - 0.5f,
            "缩放复位胶囊宽度必须 >= 48dp，实测 ${(bounds.right - bounds.left).value}dp",
        )
        val cd = resetPill.fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription)
        assertTrue(cd?.any { it.isNotBlank() } == true, "缩放复位胶囊必须提供非空 contentDescription")
        assertFitsViewport(resetPill, label = TAG_PREVIEW_ZOOM_RESET)
        assertAccessibleTargets(rule)

        // 点击复位胶囊平滑归位到 1.00 并隐藏胶囊
        resetPill.performClick()
        rule.waitForIdle()

        val resetState = rule.onNodeWithTag(TAG_PREVIEW_IMAGE)
            .fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription)
        assertEquals(TestText.of(R.string.preview_zoom_cd, zoomAmount(1f)), resetState)
        assertTrue(
            rule.onAllNodesWithTag(TAG_PREVIEW_ZOOM_RESET).fetchSemanticsNodes().isEmpty(),
            "复位回 1× 后应隐藏缩放复位胶囊",
        )
    }

    @Test
    fun `imagePreview page label pill matches 48dp toolbar height and aligns with nav buttons`() {
        rule.setContent {
            PixFoldNativeTestHost(
                settings = PixFoldSettings(themeMode = ThemeMode.Dark, accent = AccentChoice.Default),
            ) {
                ImagePreview(
                    items = items(3),
                    initialIndex = 0,
                    onClose = {},
                )
            }
        }
        rule.waitForIdle()
        val pillBounds = rule.onNodeWithTag(TAG_PREVIEW_PAGE_PILL, useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        val pillH = (pillBounds.bottom - pillBounds.top).value
        assertTrue(
            pillH in 47.5f..48.5f,
            "页码胶囊高度应固定 48dp、与工具栏按钮等高，实测 ${pillH}dp",
        )
        val prevBounds = rule.onNodeWithTag(TAG_PREVIEW_PREV).getUnclippedBoundsInRoot()
        val prevH = (prevBounds.bottom - prevBounds.top).value
        assertTrue(prevH >= 48f - 0.5f, "上一页按钮高度应 >= 48dp，实测 ${prevH}dp")
        val dy = kotlin.math.abs(
            (pillBounds.top.value + pillBounds.bottom.value) / 2f -
                (prevBounds.top.value + prevBounds.bottom.value) / 2f,
        )
        assertTrue(dy <= 2f, "页码胶囊应与上一页按钮垂直居中对齐，中心偏差 ${dy}dp")
    }

    @Test
    fun `imagePreview double tap spring zoom and pan keep zero outer and content recompositions`() {
        val outerRecompositions = AtomicInteger(0)
        val contentRecompositions = AtomicInteger(0)
        rule.setContent {
            PixFoldNativeTestHost(
                settings = PixFoldSettings(themeMode = ThemeMode.Dark, accent = AccentChoice.Default),
            ) {
                CompositionLocalProvider(
                    LocalPreviewRecompositionObserver provides { scope ->
                        when (scope) {
                            "ImagePreview" -> outerRecompositions.incrementAndGet()
                            "ImagePreviewContent" -> contentRecompositions.incrementAndGet()
                        }
                    },
                ) {
                    ImagePreview(
                        items = items(3),
                        initialIndex = 0,
                        onClose = {},
                    )
                }
            }
        }
        rule.waitForIdle()
        val baselineOuter = outerRecompositions.get()
        val baselineContent = contentRecompositions.get()

        rule.onNodeWithTag(TAG_PREVIEW_IMAGE).performTouchInput { doubleClick(center) }
        rule.waitForIdle()

        rule.onNodeWithTag(TAG_PREVIEW_IMAGE).performTouchInput {
            down(center)
            moveBy(Offset(32f, 24f))
            moveBy(Offset(28f, -16f))
            up()
        }
        rule.waitForIdle()

        assertEquals(baselineOuter, outerRecompositions.get(), "双击缩放与平移期间 ImagePreview 外层不得重组")
        assertEquals(baselineContent, contentRecompositions.get(), "双击缩放与平移期间 ImagePreviewContent 不得重组")
    }

    // ==================== 2. DialogBlurHost ====================

    @Test
    fun `dialogBlurHost animates scrim smoothly without recreating content subtree`() {
        val controller = DialogBlurController()
        var show by mutableStateOf(false)
        var creations = 0

        rule.setContent {
            PixFoldNativeTestHost(
                settings = PixFoldSettings(themeMode = ThemeMode.Light, accent = AccentChoice.Default),
            ) {
                DialogBlurHost(controller = controller) {
                    val marker = remember {
                        creations++
                        "stable"
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.White),
                    ) {
                        Text(marker)
                        if (show) {
                            PixFoldInfoDialog(
                                onDismissRequest = { show = false },
                                confirmText = "OK",
                                title = "T",
                            ) {
                                Text("Body")
                            }
                        }
                    }
                }
            }
        }
        rule.waitForIdle()
        val beforePixel = rule.onRoot().captureToImage().asAndroidBitmap().getPixel(8, 8)
        assertEquals(1, creations)

        rule.mainClock.autoAdvance = false
        try {
            // 直接触发控制器计数，规避 Dialog 窗口首帧注册延迟，正面区分 0 帧硬切与平滑过渡
            controller.acquire()
            rule.mainClock.advanceTimeByFrame()
            val frame1Pixel = rule.onRoot().captureToImage().asAndroidBitmap().getPixel(8, 8)

            rule.mainClock.advanceTimeBy(400L)
            rule.mainClock.advanceTimeByFrame()
            val settledPixel = rule.onRoot().captureToImage().asAndroidBitmap().getPixel(8, 8)

            val firstDelta = abs(AndroidColor.red(frame1Pixel) - AndroidColor.red(beforePixel))
            val settledDelta = abs(AndroidColor.red(settledPixel) - AndroidColor.red(beforePixel))
            assertTrue(
                settledDelta >= 20,
                "弹窗打开动画完成后背景压暗应生效（before=${AndroidColor.red(beforePixel)} settled=${AndroidColor.red(settledPixel)}）",
            )
            assertTrue(
                firstDelta < settledDelta,
                "DialogBlurHost 压暗/模糊应平滑过渡而非 0 帧硬切（frame1Delta=$firstDelta settledDelta=$settledDelta）",
            )
            controller.release()
        } finally {
            rule.mainClock.autoAdvance = true
        }

        // 同时验证真实弹窗开关一轮不重建 content 子树
        show = true
        rule.waitForIdle()
        show = false
        rule.waitForIdle()
        assertEquals(1, creations, "开关弹窗并执行模糊动画不得重建 content 子树")
    }

    // ==================== 3. ScrollToTopButton + ic_arrow_upward ====================

    @Test
    fun `scrollToTopButton uses ic_arrow_upward vector without manual Canvas and meets 48dp target`() {
        var clicks = 0
        rule.setContent {
            PixFoldNativeTestHost {
                ScrollToTopButton(
                    visible = true,
                    onClick = { clicks++ },
                )
            }
        }
        rule.waitForIdle()

        val btn = rule.onNodeWithTag(TAG_SCROLL_TO_TOP)
        btn.assertIsDisplayed()
        val bounds = btn.getUnclippedBoundsInRoot()
        assertTrue((bounds.right - bounds.left).value >= 48f - 0.5f, "回顶按钮宽度必须 >= 48dp")
        assertTrue((bounds.bottom - bounds.top).value >= 48f - 0.5f, "回顶按钮高度必须 >= 48dp")
        val cd = btn.fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription)
        assertTrue(cd?.any { it.isNotBlank() } == true, "回顶按钮必须提供非空 contentDescription")

        btn.performClick()
        assertEquals(1, clicks)

        val src = readAppSource("src/main/kotlin/com/cyanix/pixfold/ui/components/ScrollToTopButton.kt")
        assertTrue(src.contains("R.drawable.ic_arrow_upward"), "ScrollToTopButton 应使用 R.drawable.ic_arrow_upward 矢量图标")
        assertFalse(src.contains("Canvas("), "ScrollToTopButton 不得再保留手工 Canvas 绘箭头")
    }

    // ==================== 4. WorkspaceListDialog, WorkspaceBar & PackProgressDialog ====================

    @Test
    fun `workspaceCurrent zh-rCN uses full-width colon`() {
        val formatted = context.getString(R.string.workspace_current, "照片库")
        assertEquals("当前工作区：照片库", formatted, "中文当前工作区标签应使用全角冒号")
    }

    @Test
    fun `workspaceListDialog shows drag hint when any section has at least two items`() {
        rule.setContent {
            PixFoldNativeTestHost(
                settings = PixFoldSettings(themeMode = ThemeMode.Dark, accent = AccentChoice.Default),
                fontScale = 1.3f,
            ) {
                WorkspaceListDialog(
                    listings = listOf(
                        listing("comics", granted = true, pinned = true),
                        listing("photos", granted = true),
                        listing("archive", granted = false),
                    ),
                    currentTreeUri = "content://com.cyanix.pixfold.test/tree/comics",
                    onDismiss = {},
                    onOpen = {},
                    onRemove = {},
                    onTogglePin = {},
                    onMove = { _, _ -> },
                    onAdd = {},
                )
            }
        }
        rule.waitForIdle()

        rule.onNodeWithTag(TAG_WORKSPACE_DRAG_HINT).assertIsDisplayed()
        assertAllNodesFitViewport(rule)
        assertAccessibleTargets(rule)

        val src = readAppSource("src/main/kotlin/com/cyanix/pixfold/ui/workspace/WorkspaceListDialog.kt")
        assertTrue(
            src.contains("selectedShape = baseShapes.shape"),
            "WorkspaceRow 选中态应沿用 baseShapes.shape 以消除分段圆角接缝",
        )
    }

    @Test
    @Config(sdk = [36], qualifiers = PixFoldUiTestDefaults.QUALIFIER_EN_PHONE)
    fun `workspaceListDialog fits 361dp at 1_3x in en with drag hint visible`() {
        rule.setContent {
            PixFoldNativeTestHost(fontScale = 1.3f) {
                WorkspaceListDialog(
                    listings = listOf(
                        listing("comics", granted = true),
                        listing("stale-1", granted = false),
                        listing("stale-2", granted = false),
                    ),
                    currentTreeUri = "content://com.cyanix.pixfold.test/tree/comics",
                    onDismiss = {},
                    onOpen = {},
                    onRemove = {},
                    onTogglePin = {},
                    onMove = { _, _ -> },
                    onAdd = {},
                )
            }
        }
        rule.waitForIdle()

        rule.onNodeWithTag(TAG_WORKSPACE_DRAG_HINT).assertIsDisplayed()
        assertAllNodesFitViewport(rule)
        assertAccessibleTargets(rule)
    }

    @Test
    fun `workspaceListDialog hides drag hint when every section has at most one item`() {
        rule.setContent {
            PixFoldNativeTestHost {
                WorkspaceListDialog(
                    listings = listOf(
                        listing("comics", granted = true),
                        listing("archive", granted = false),
                    ),
                    currentTreeUri = "content://com.cyanix.pixfold.test/tree/comics",
                    onDismiss = {},
                    onOpen = {},
                    onRemove = {},
                    onTogglePin = {},
                    onMove = { _, _ -> },
                    onAdd = {},
                )
            }
        }
        rule.waitForIdle()

        assertTrue(
            rule.onAllNodesWithTag(TAG_WORKSPACE_DRAG_HINT).fetchSemanticsNodes().isEmpty(),
            "每个分区至多 1 条时不应显示拖拽排序提示",
        )
    }

    @Test
    fun `packProgressDialog centers cancel button horizontally and fits 361dp at 1_3x`() {
        rule.setContent {
            PixFoldNativeTestHost(
                settings = PixFoldSettings(themeMode = ThemeMode.Dark, accent = AccentChoice.Default),
                fontScale = 1.3f,
            ) {
                PackProgressDialog(
                    progress = TaskProgress(total = 4, done = 1, failed = 0, skipped = 0),
                    pageDone = 62,
                    pageTotal = 100,
                    volumeLabel = "[Cior (Ken-1)] 彼女がボクの知らないところで",
                    onCancel = {},
                )
            }
        }
        rule.waitForIdle()

        val dialogBounds = rule.onNodeWithTag(TAG_PACK_PROGRESS_DIALOG).getBoundsInRoot()
        val cancelBounds = rule.onNodeWithTag(TAG_TASK_CANCEL).getBoundsInRoot()
        val dialogCenter = (dialogBounds.left.value + dialogBounds.right.value) / 2f
        val cancelCenter = (cancelBounds.left.value + cancelBounds.right.value) / 2f

        assertEquals(
            dialogCenter,
            cancelCenter,
            1f,
            "打包进度弹窗的取消按钮中心($cancelCenter)必须与弹窗水平中心($dialogCenter)重合",
        )
        assertAllNodesFitViewport(rule)
        assertAccessibleTargets(rule)
    }

    @Test
    fun `homeScreen with ready workspace fits 361dp at 1_3x in zh-rCN`() {
        val ready = WorkspaceState.Ready(
            handle = WorkspaceHandle("content://com.cyanix.pixfold.test/tree/comics", "漫画书库工作区"),
            collections = MockData.workspaceA.collections,
        )
        rule.setContent {
            PixFoldNativeTestHost(
                settings = PixFoldSettings(themeMode = ThemeMode.Dark, accent = AccentChoice.Default),
                fontScale = 1.3f,
            ) {
                HomeScreen(
                    onOpenOrganize = {},
                    onOpenLibrary = {},
                    onOpenSettings = {},
                    contentInsets = WindowInsets(0, 0, 0, 0),
                    workspaceState = ready,
                    onPickWorkspace = {},
                    onOpenWorkspaceList = {},
                )
            }
        }
        rule.waitForIdle()
        assertAllNodesFitViewport(rule)
        assertAccessibleTargets(rule)
    }

    @Test
    fun `homeScreen hero subtitles stay single-line at 361dp 1_0x in zh-rCN without orphan wrap`() {
        val ready = WorkspaceState.Ready(
            handle = WorkspaceHandle("content://com.cyanix.pixfold.test/tree/comics", "漫画书库工作区"),
            collections = MockData.workspaceA.collections,
        )
        rule.setContent {
            PixFoldNativeTestHost(
                settings = PixFoldSettings(themeMode = ThemeMode.Dark, accent = AccentChoice.Default),
                fontScale = 1.0f,
            ) {
                HomeScreen(
                    onOpenOrganize = {},
                    onOpenLibrary = {},
                    onOpenSettings = {},
                    contentInsets = WindowInsets(0, 0, 0, 0),
                    workspaceState = ready,
                    onPickWorkspace = {},
                    onOpenWorkspaceList = {},
                )
            }
        }
        rule.waitForIdle()

        listOf(
            R.string.home_workflow_a_subtitle to "整理图片副标题",
            R.string.home_workflow_b_subtitle to "打包漫画副标题",
        ).forEach { (resId, label) ->
            val layouts = mutableListOf<TextLayoutResult>()
            val _ = rule.onNodeWithText(TestText.of(resId), useUnmergedTree = true)
                .fetchSemanticsNode()
                .config[SemanticsActions.GetTextLayoutResult]
                .action
                ?.invoke(layouts)
            val layout = layouts.firstOrNull()
            assertNotNull(layout, "应能读取${label}的 TextLayoutResult")
            assertEquals(
                1,
                layout.lineCount,
                "361dp @ 1.0x 下${label}应保持单行，不得将末字折成孤字（实测 ${layout.lineCount} 行）",
            )
        }
    }
}
