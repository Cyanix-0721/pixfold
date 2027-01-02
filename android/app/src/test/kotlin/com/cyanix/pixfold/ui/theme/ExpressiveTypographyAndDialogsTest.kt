package com.cyanix.pixfold.ui.theme

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Typography
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.cyanix.pixfold.R
import com.cyanix.pixfold.TestText
import com.cyanix.pixfold.domain.mock.MockDataB
import com.cyanix.pixfold.domain.pack.CbzMetaUpdateOutcome
import com.cyanix.pixfold.domain.pack.UpdateFailure
import com.cyanix.pixfold.domain.plan.ExecKind
import com.cyanix.pixfold.domain.plan.ExecOutcome
import com.cyanix.pixfold.domain.plan.ExecutionReport
import com.cyanix.pixfold.domain.plan.OutputConflictPolicy
import com.cyanix.pixfold.domain.plan.buildPackagePlans
import com.cyanix.pixfold.domain.plan.executePackagePlans
import com.cyanix.pixfold.domain.settings.AccentChoice
import com.cyanix.pixfold.domain.settings.PixFoldSettings
import com.cyanix.pixfold.domain.settings.ThemeMode
import com.cyanix.pixfold.domain.task.TaskProgress
import com.cyanix.pixfold.ui.PixFoldNativeTestHost
import com.cyanix.pixfold.ui.PixFoldUiTestDefaults
import com.cyanix.pixfold.ui.assertAccessibleTargets
import com.cyanix.pixfold.ui.assertAllNodesFitViewport
import com.cyanix.pixfold.ui.components.DialogBody
import com.cyanix.pixfold.ui.components.PixFoldDialog
import com.cyanix.pixfold.ui.components.PixFoldDialogShell
import com.cyanix.pixfold.ui.components.PixFoldShapeBadge
import com.cyanix.pixfold.ui.components.TAG_PIXFOLD_DIALOG
import com.cyanix.pixfold.ui.components.TaskProgressBar
import com.cyanix.pixfold.ui.library.CbzUpdateConfirmDialog
import com.cyanix.pixfold.ui.library.CbzUpdateProgressDialog
import com.cyanix.pixfold.ui.library.CbzUpdateResultDialog
import com.cyanix.pixfold.ui.library.TAG_UPDATE_CANCEL
import com.cyanix.pixfold.ui.library.TAG_UPDATE_CONFIRM_DIALOG
import com.cyanix.pixfold.ui.library.TAG_UPDATE_CONFIRM_SIZE
import com.cyanix.pixfold.ui.library.TAG_UPDATE_PROGRESS_DIALOG
import com.cyanix.pixfold.ui.library.TAG_UPDATE_PROGRESS_LOADING
import com.cyanix.pixfold.ui.library.TAG_UPDATE_PROGRESS_WAVY
import com.cyanix.pixfold.ui.library.TAG_UPDATE_RESULT_DIALOG
import com.cyanix.pixfold.ui.plan.ExecutionReportPage
import com.cyanix.pixfold.ui.plan.TAG_REPORT_EMPTY
import com.cyanix.pixfold.ui.plan.TAG_REPORT_FILTER_ISSUES
import com.cyanix.pixfold.ui.plan.TAG_REPORT_FILTER_NONE
import com.cyanix.pixfold.ui.plan.TAG_REPORT_PAGE
import com.cyanix.pixfold.ui.plan.TAG_REPORT_UNDO
import com.cyanix.pixfold.ui.text.resolveText
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Round 2 D4a M3E 排版层次、均衡标题断行、报告页打磨、工作流 C 弹窗与等宽进度读数守卫。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = PixFoldUiTestDefaults.QUALIFIER_ZH_PHONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ExpressiveTypographyAndDialogsTest {

    @get:Rule
    val rule = createComposeRule()

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private fun channelDistance(a: Int, b: Int): Int =
        abs(AndroidColor.red(a) - AndroidColor.red(b)) +
            abs(AndroidColor.green(a) - AndroidColor.green(b)) +
            abs(AndroidColor.blue(a) - AndroidColor.blue(b))

    private fun hex(color: Int): String = String.format("#%08X", color)

    private fun readTextLayout(node: SemanticsNodeInteraction): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        val _ = node.fetchSemanticsNode()
            .config[SemanticsActions.GetTextLayoutResult]
            .action
            ?.invoke(results)
        return requireNotNull(results.firstOrNull()) { "未能读取节点的 TextLayoutResult" }
    }

    private fun sampleSafe(bitmap: Bitmap, x: Int, y: Int): Int =
        bitmap.getPixel(
            x.coerceIn(0, bitmap.width - 1),
            y.coerceIn(0, bitmap.height - 1),
        )

    // ================= 1. True M3E Typography (15 *Emphasized roles) =================

    @Test
    fun `pixFoldTheme provides strict weight hierarchy across all 15 emphasized roles`() {
        var resolved: Typography? = null
        rule.setContent {
            PixFoldNativeTestHost {
                resolved = MaterialTheme.typography
            }
        }
        rule.waitForIdle()

        val typo = requireNotNull(resolved)
        data class RoleCheck(
            val name: String,
            val baseline: TextStyle,
            val emphasized: TextStyle,
            val expectedWeight: FontWeight,
        )

        val pairs = listOf(
            RoleCheck("displayLarge", typo.displayLarge, typo.displayLargeEmphasized, FontWeight.SemiBold),
            RoleCheck("displayMedium", typo.displayMedium, typo.displayMediumEmphasized, FontWeight.SemiBold),
            RoleCheck("displaySmall", typo.displaySmall, typo.displaySmallEmphasized, FontWeight.SemiBold),
            RoleCheck("headlineLarge", typo.headlineLarge, typo.headlineLargeEmphasized, FontWeight.SemiBold),
            RoleCheck("headlineMedium", typo.headlineMedium, typo.headlineMediumEmphasized, FontWeight.SemiBold),
            RoleCheck("headlineSmall", typo.headlineSmall, typo.headlineSmallEmphasized, FontWeight.SemiBold),
            RoleCheck("titleLarge", typo.titleLarge, typo.titleLargeEmphasized, FontWeight.SemiBold),
            RoleCheck("titleMedium", typo.titleMedium, typo.titleMediumEmphasized, FontWeight.SemiBold),
            RoleCheck("titleSmall", typo.titleSmall, typo.titleSmallEmphasized, FontWeight.SemiBold),
            RoleCheck("bodyLarge", typo.bodyLarge, typo.bodyLargeEmphasized, FontWeight.Medium),
            RoleCheck("bodyMedium", typo.bodyMedium, typo.bodyMediumEmphasized, FontWeight.Medium),
            RoleCheck("bodySmall", typo.bodySmall, typo.bodySmallEmphasized, FontWeight.Medium),
            RoleCheck("labelLarge", typo.labelLarge, typo.labelLargeEmphasized, FontWeight.SemiBold),
            RoleCheck("labelMedium", typo.labelMedium, typo.labelMediumEmphasized, FontWeight.SemiBold),
            RoleCheck("labelSmall", typo.labelSmall, typo.labelSmallEmphasized, FontWeight.SemiBold),
        )

        assertEquals(15, pairs.size, "必须覆盖全部 15 个 *Emphasized 语义角色")
        pairs.forEach { check ->
            val baseWeight = check.baseline.fontWeight
            val emphWeight = check.emphasized.fontWeight
            assertNotNull(baseWeight, "${check.name} 基线字重不应为空")
            assertNotNull(emphWeight, "${check.name}Emphasized 字重不应为空")
            assertEquals(
                check.expectedWeight,
                emphWeight,
                "${check.name}Emphasized 应为 ${check.expectedWeight}，实测 $emphWeight",
            )
            assertTrue(
                emphWeight.weight > baseWeight.weight,
                "${check.name}Emphasized(${emphWeight.weight}) 必须严格重于 ${check.name}(${baseWeight.weight})",
            )
        }
    }

    // ================= 2. Balanced editorial headings (LineBreak.Heading) =================

    @Test
    fun `pixFoldDialogShell provides LineBreak Heading to title slot`() {
        var providedStyle: TextStyle? = null
        rule.setContent {
            PixFoldNativeTestHost(fontScale = 1.3f) {
                PixFoldDialogShell(
                    onDismissRequest = {},
                    title = {
                        providedStyle = LocalTextStyle.current
                        Text(
                            text = "弹窗均衡折行标题校验",
                            modifier = Modifier.testTag("shell-title"),
                        )
                    },
                    buttons = {
                        Button(onClick = {}, shapes = ButtonDefaults.shapes()) {
                            Text("确定")
                        }
                    },
                ) {
                    DialogBody("正文说明")
                }
            }
        }
        rule.waitForIdle()

        assertEquals(
            LineBreak.Heading,
            providedStyle?.lineBreak,
            "PixFoldDialogShell 标题槽应提供 LineBreak.Heading",
        )
        val layout = readTextLayout(rule.onNodeWithTag("shell-title"))
        assertEquals(
            LineBreak.Heading,
            layout.layoutInput.style.lineBreak,
            "PixFoldDialogShell 标题文本排版应生效 LineBreak.Heading",
        )
        assertAllNodesFitViewport(rule)
        assertAccessibleTargets(rule)
    }

    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    @Test
    fun `pixFoldDialog uses LineBreak Heading and centers title when heroBadge is present`() {
        val titleText = "有些文件已经存在，继续操作将会覆盖它们"
        rule.setContent {
            PixFoldNativeTestHost(fontScale = 1.3f) {
                PixFoldDialog(
                    onDismissRequest = {},
                    title = titleText,
                    heroBadge = {
                        PixFoldShapeBadge(
                            polygon = MaterialShapes.SoftBurst,
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer,
                            iconRes = R.drawable.ic_warning_triangle,
                            size = 56.dp,
                            iconSize = 28.dp,
                        )
                    },
                    confirmButton = {
                        Button(onClick = {}, shapes = ButtonDefaults.shapes()) {
                            Text("继续")
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = {}, shapes = ButtonDefaults.shapes()) {
                            Text("取消")
                        }
                    },
                ) {
                    DialogBody("确认后将写入目标位置。")
                }
            }
        }
        rule.waitForIdle()

        val titleNode = rule.onNodeWithText(titleText)
        val layout = readTextLayout(titleNode)
        assertEquals(
            LineBreak.Heading,
            layout.layoutInput.style.lineBreak,
            "PixFoldDialog 标题应使用 LineBreak.Heading",
        )
        assertEquals(
            TextAlign.Center,
            layout.layoutInput.style.textAlign,
            "带 heroBadge 时 PixFoldDialog 标题应居中对齐",
        )
        val dlgBounds = rule.onNodeWithTag(TAG_PIXFOLD_DIALOG).getBoundsInRoot()
        val titleBounds = titleNode.getBoundsInRoot()
        val dlgCenter = ((dlgBounds.left + dlgBounds.right) / 2f).value
        val titleCenter = ((titleBounds.left + titleBounds.right) / 2f).value
        assertEquals(
            dlgCenter,
            titleCenter,
            1.5f,
            "带 heroBadge 时 PixFoldDialog 标题中心($titleCenter)应与弹窗中心($dlgCenter)重合",
        )
        assertAllNodesFitViewport(rule)
        assertAccessibleTargets(rule)
    }

    @Test
    fun `undoScopeDialog uses LineBreak Heading and fits 361dp at 1_3x in zh-rCN`() {
        verifyUndoScopeDialogAtLargeFont()
    }

    @Test
    @Config(sdk = [36], qualifiers = PixFoldUiTestDefaults.QUALIFIER_EN_PHONE)
    fun `undoScopeDialog uses LineBreak Heading and fits 361dp at 1_3x in en`() {
        verifyUndoScopeDialogAtLargeFont()
    }

    private fun verifyUndoScopeDialogAtLargeFont() {
        val op102 = MockDataB.library.volumes.first { it.id == "op-102" }
        val report = executePackagePlans(
            buildPackagePlans(listOf(op102), conflictPolicy = OutputConflictPolicy.Overwrite),
        )
        rule.setContent {
            PixFoldNativeTestHost(fontScale = 1.3f) {
                ExecutionReportPage(
                    report = report,
                    undoMessage = null,
                    onUndoScope = {},
                    onDone = {},
                    contentInsets = WindowInsets(0, 0, 0, 0),
                )
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_REPORT_UNDO).performClick()
        rule.waitForIdle()

        val titleNode = rule.onNodeWithText(TestText.of(R.string.report_undo_warning_title))
        titleNode.assertIsDisplayed()
        val layout = readTextLayout(titleNode)
        assertEquals(
            LineBreak.Heading,
            layout.layoutInput.style.lineBreak,
            "UndoScopeDialog 标题必须启用 LineBreak.Heading",
        )
        assertEquals(
            FontWeight.SemiBold,
            layout.layoutInput.style.fontWeight,
            "UndoScopeDialog 标题应继承 PixFoldTypography.headlineSmallEmphasized (SemiBold)",
        )
        assertAllNodesFitViewport(rule)
        assertAccessibleTargets(rule)
    }

    // ================= 3. ExecutionReportPage pills & empty states =================

    @Test
    fun `executionReportPage summary pills use tonal containers and ic_forbidden only when non-zero`() {
        val library = MockDataB.library
        val aot1 = library.volumes.first { it.id == "aot-1" }
        val aot2 = library.volumes.first { it.id == "aot-2" }
        val op102 = library.volumes.first { it.id == "op-102" }
        val noPages = aot1.copy(pageOrder = aot1.pageOrder.copy(order = emptyList()))

        val withSkipped = executePackagePlans(
            buildPackagePlans(listOf(aot2, op102), conflictPolicy = OutputConflictPolicy.Skip),
        )
        assertEquals(1, withSkipped.succeededCount)
        assertEquals(1, withSkipped.skippedCount)
        assertEquals(0, withSkipped.failedCount)

        val onlyFailed = executePackagePlans(
            buildPackagePlans(listOf(noPages), conflictPolicy = OutputConflictPolicy.Skip),
        )
        assertEquals(0, onlyFailed.succeededCount)
        assertEquals(0, onlyFailed.skippedCount)
        assertEquals(1, onlyFailed.failedCount)

        var currentReport by mutableStateOf(withSkipped)
        var capturedScheme: ColorScheme? = null

        rule.setContent {
            PixFoldNativeTestHost(
                settings = PixFoldSettings(
                    themeMode = ThemeMode.Light,
                    accent = AccentChoice.Default,
                    pureBlack = false,
                ),
            ) {
                capturedScheme = MaterialTheme.colorScheme
                ExecutionReportPage(
                    report = currentReport,
                    undoMessage = null,
                    onUndoScope = {},
                    onDone = {},
                    contentInsets = WindowInsets(0, 0, 0, 0),
                )
            }
        }
        rule.waitForIdle()

        val scheme = requireNotNull(capturedScheme)
        val density = rule.density.density
        val succeededWord = resolveText(context, ExecOutcome.Succeeded.textKey)
        val skippedWord = resolveText(context, ExecOutcome.Skipped.textKey)

        // 状态 A: Succeeded=1 (primaryContainer), Skipped=1 (secondaryContainer + ic_forbidden), Failed=0 (muted)
        val bmpWithSkipped = rule.onRoot().captureToImage().asAndroidBitmap()
        val skipped1Bounds = rule.onNodeWithText("$skippedWord 1").getBoundsInRoot()
        val skipped1BgX = ((skipped1Bounds.right + 5.dp).value * density).toInt()
        val skipped1CenterY = (((skipped1Bounds.top + skipped1Bounds.bottom) / 2f).value * density).toInt()
        val skipped1BgPixel = sampleSafe(bmpWithSkipped, skipped1BgX, skipped1CenterY)
        assertTrue(
            channelDistance(skipped1BgPixel, scheme.secondaryContainer.toArgb()) <= 8,
            "Skipped > 0 胶囊应使用 secondaryContainer(${hex(scheme.secondaryContainer.toArgb())})，实测 ${hex(skipped1BgPixel)}",
        )

        // 在文本左侧 [left - 18dp .. left - 4dp] 扫描 14dp 图标槽，验证 ic_forbidden 确实绘制了非底色笔画
        val iconStartX = ((skipped1Bounds.left - 18.dp).value * density).toInt()
        val iconEndX = ((skipped1Bounds.left - 4.dp).value * density).toInt()
        val iconTopY = (skipped1Bounds.top.value * density).toInt()
        val iconBottomY = (skipped1Bounds.bottom.value * density).toInt()
        var iconStrokePixels = 0
        for (x in iconStartX..iconEndX) {
            for (y in iconTopY..iconBottomY) {
                val p = sampleSafe(bmpWithSkipped, x, y)
                if (channelDistance(p, scheme.onSecondaryContainer.toArgb()) <= 80 &&
                    channelDistance(p, scheme.secondaryContainer.toArgb()) >= 24
                ) {
                    iconStrokePixels++
                }
            }
        }
        assertTrue(
            iconStrokePixels >= 10,
            "Skipped > 0 胶囊文本左侧应绘制 ic_forbidden 图标（命中图标像素=$iconStrokePixels）",
        )

        val succeeded1Bounds = rule.onNodeWithText("$succeededWord 1").getBoundsInRoot()
        val succeeded1BgPixel = sampleSafe(
            bmpWithSkipped,
            ((succeeded1Bounds.right + 5.dp).value * density).toInt(),
            (((succeeded1Bounds.top + succeeded1Bounds.bottom) / 2f).value * density).toInt(),
        )
        assertTrue(
            channelDistance(succeeded1BgPixel, scheme.primaryContainer.toArgb()) <= 8,
            "Succeeded > 0 胶囊应使用 primaryContainer(${hex(scheme.primaryContainer.toArgb())})，实测 ${hex(succeeded1BgPixel)}",
        )

        // 状态 B: Succeeded=0 & Skipped=0 -> 两者都切换为冷静 surfaceContainerHighest 零态
        currentReport = onlyFailed
        rule.waitForIdle()

        val bmpZero = rule.onRoot().captureToImage().asAndroidBitmap()
        val skipped0Bounds = rule.onNodeWithText("$skippedWord 0").getBoundsInRoot()
        val skipped0BgPixel = sampleSafe(
            bmpZero,
            ((skipped0Bounds.right + 5.dp).value * density).toInt(),
            (((skipped0Bounds.top + skipped0Bounds.bottom) / 2f).value * density).toInt(),
        )
        assertTrue(
            channelDistance(skipped0BgPixel, scheme.surfaceContainerHighest.toArgb()) <= 8,
            "Skipped == 0 胶囊应退回 surfaceContainerHighest(${hex(scheme.surfaceContainerHighest.toArgb())})，实测 ${hex(skipped0BgPixel)}",
        )

        val succeeded0Bounds = rule.onNodeWithText("$succeededWord 0").getBoundsInRoot()
        val succeeded0BgPixel = sampleSafe(
            bmpZero,
            ((succeeded0Bounds.right + 5.dp).value * density).toInt(),
            (((succeeded0Bounds.top + succeeded0Bounds.bottom) / 2f).value * density).toInt(),
        )
        assertTrue(
            channelDistance(succeeded0BgPixel, scheme.surfaceContainerHighest.toArgb()) <= 8,
            "Succeeded == 0 胶囊应退回 surfaceContainerHighest(${hex(scheme.surfaceContainerHighest.toArgb())})，实测 ${hex(succeeded0BgPixel)}",
        )
        assertAllNodesFitViewport(rule)
        assertAccessibleTargets(rule)
    }

    @Test
    fun `executionReportPage filter-none renders centered badge above TAG_REPORT_FILTER_NONE with exact text`() {
        val aot2 = MockDataB.library.volumes.first { it.id == "aot-2" }
        val allSucceeded = executePackagePlans(buildPackagePlans(listOf(aot2)))
        var capturedScheme: ColorScheme? = null

        rule.setContent {
            PixFoldNativeTestHost(fontScale = 1.3f) {
                capturedScheme = MaterialTheme.colorScheme
                ExecutionReportPage(
                    report = allSucceeded,
                    undoMessage = null,
                    onUndoScope = {},
                    onDone = {},
                    contentInsets = WindowInsets(0, 0, 0, 0),
                )
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_REPORT_FILTER_ISSUES).performClick()
        rule.waitForIdle()

        val filterNoneNode = rule.onNodeWithTag(TAG_REPORT_FILTER_NONE)
        filterNoneNode.assertIsDisplayed()
        filterNoneNode.assertTextEquals(TestText.of(R.string.common_filter_none))

        val pageBounds = rule.onNodeWithTag(TAG_REPORT_PAGE).getBoundsInRoot()
        val textBounds = filterNoneNode.getBoundsInRoot()
        val pageCenter = ((pageBounds.left + pageBounds.right) / 2f).value
        val textCenter = ((textBounds.left + textBounds.right) / 2f).value
        assertEquals(
            pageCenter,
            textCenter,
            2.0f,
            "筛空文案中心($textCenter)应在报告页水平居中($pageCenter)",
        )

        val scheme = requireNotNull(capturedScheme)
        val density = rule.density.density
        val bmp = rule.onRoot().captureToImage().asAndroidBitmap()
        // 48dp 徽章在文本上方 12dp 处，偏移中心 16dp 避开 24dp 图标，应命中徽章容器底色
        val badgeSampleX = ((pageCenter + 16f) * density).toInt()
        val badgeSampleY = ((textBounds.top.value - 36f) * density).toInt()
        val badgePixel = sampleSafe(bmp, badgeSampleX, badgeSampleY)
        assertTrue(
            channelDistance(badgePixel, scheme.background.toArgb()) >= 16,
            "TAG_REPORT_FILTER_NONE 上方应绘制居中 48dp M3E 徽章（sample=${hex(badgePixel)} bg=${hex(scheme.background.toArgb())}）",
        )

        assertAllNodesFitViewport(rule)
        assertAccessibleTargets(rule)
    }

    @Test
    fun `executionReportPage empty report renders centered badge above TAG_REPORT_EMPTY with exact text`() {
        val emptyReport = ExecutionReport(entries = emptyList(), kind = ExecKind.Package)
        var capturedScheme: ColorScheme? = null

        rule.setContent {
            PixFoldNativeTestHost(fontScale = 1.3f) {
                capturedScheme = MaterialTheme.colorScheme
                ExecutionReportPage(
                    report = emptyReport,
                    undoMessage = null,
                    onUndoScope = {},
                    onDone = {},
                    contentInsets = WindowInsets(0, 0, 0, 0),
                )
            }
        }
        rule.waitForIdle()

        val emptyNode = rule.onNodeWithTag(TAG_REPORT_EMPTY)
        emptyNode.assertIsDisplayed()
        emptyNode.assertTextEquals(TestText.of(R.string.report_empty))

        val pageBounds = rule.onNodeWithTag(TAG_REPORT_PAGE).getBoundsInRoot()
        val textBounds = emptyNode.getBoundsInRoot()
        val pageCenter = ((pageBounds.left + pageBounds.right) / 2f).value
        val textCenter = ((textBounds.left + textBounds.right) / 2f).value
        assertEquals(
            pageCenter,
            textCenter,
            2.0f,
            "空报告文案中心($textCenter)应在报告页水平居中($pageCenter)",
        )

        val scheme = requireNotNull(capturedScheme)
        val density = rule.density.density
        val bmp = rule.onRoot().captureToImage().asAndroidBitmap()
        val badgeSampleX = ((pageCenter + 16f) * density).toInt()
        val badgeSampleY = ((textBounds.top.value - 36f) * density).toInt()
        val badgePixel = sampleSafe(bmp, badgeSampleX, badgeSampleY)
        assertTrue(
            channelDistance(badgePixel, scheme.background.toArgb()) >= 16,
            "TAG_REPORT_EMPTY 上方应绘制居中 48dp M3E 徽章（sample=${hex(badgePixel)} bg=${hex(scheme.background.toArgb())}）",
        )

        assertAllNodesFitViewport(rule)
        assertAccessibleTargets(rule)
    }

    // ================= 4. Workflow C CbzUpdateDialogs M3E craft =================

    @Test
    fun `cbzUpdateProgressDialog centers tonal cancel button and indicators at 361dp 1_3x in zh-rCN`() {
        verifyCbzUpdateProgressDialogAtLargeFont()
    }

    @Test
    @Config(sdk = [36], qualifiers = PixFoldUiTestDefaults.QUALIFIER_EN_PHONE)
    fun `cbzUpdateProgressDialog centers tonal cancel button and indicators at 361dp 1_3x in en`() {
        verifyCbzUpdateProgressDialogAtLargeFont()
    }

    private fun verifyCbzUpdateProgressDialogAtLargeFont() {
        var total by mutableIntStateOf(20)
        var capturedScheme: ColorScheme? = null
        val volumeName = "[Cior (Ken-1)] 彼女がボクの知らないところで Vol.01.cbz"

        rule.setContent {
            PixFoldNativeTestHost(
                settings = PixFoldSettings(
                    themeMode = ThemeMode.Light,
                    accent = AccentChoice.Default,
                    pureBlack = false,
                ),
                fontScale = 1.3f,
            ) {
                capturedScheme = MaterialTheme.colorScheme
                CbzUpdateProgressDialog(
                    done = 5,
                    total = total,
                    cancelling = false,
                    volumeName = volumeName,
                    onCancel = {},
                )
            }
        }
        rule.waitForIdle()

        val scheme = requireNotNull(capturedScheme)
        val dlgNode = rule.onNodeWithTag(TAG_UPDATE_PROGRESS_DIALOG)
        val dlgBounds = dlgNode.getBoundsInRoot()
        val dlgCenter = ((dlgBounds.left + dlgBounds.right) / 2f).value

        // 确定态波浪圆环居中
        val wavyBounds = rule.onNodeWithTag(TAG_UPDATE_PROGRESS_WAVY).getBoundsInRoot()
        val wavyCenter = ((wavyBounds.left + wavyBounds.right) / 2f).value
        assertEquals(dlgCenter, wavyCenter, 1.5f, "波浪进度环应水平居中")

        // 标题与卷名均居中且使用 LineBreak.Heading
        val titleLayout = readTextLayout(rule.onNodeWithText(TestText.of(R.string.update_meta_progress_title)))
        assertEquals(LineBreak.Heading, titleLayout.layoutInput.style.lineBreak, "更新进度弹窗标题应使用 LineBreak.Heading")
        assertEquals(TextAlign.Center, titleLayout.layoutInput.style.textAlign, "更新进度弹窗标题应居中")

        val volumeLayout = readTextLayout(rule.onNodeWithText(volumeName))
        assertEquals(LineBreak.Heading, volumeLayout.layoutInput.style.lineBreak, "卷名应使用 LineBreak.Heading")
        assertEquals(TextAlign.Center, volumeLayout.layoutInput.style.textAlign, "卷名应居中")

        // 取消按钮水平居中、最小宽 >= 120dp、FilledTonalButton 着底
        val cancelNode = rule.onNodeWithTag(TAG_UPDATE_CANCEL)
        val cancelBounds = cancelNode.getUnclippedBoundsInRoot()
        val cancelCenter = ((cancelBounds.left + cancelBounds.right) / 2f).value
        val cancelWidth = (cancelBounds.right - cancelBounds.left).value
        assertEquals(
            dlgCenter,
            cancelCenter,
            1.5f,
            "取消按钮中心($cancelCenter)必须与弹窗中心($dlgCenter)重合",
        )
        assertTrue(
            cancelWidth >= 120f - 0.5f,
            "取消按钮应有 widthIn(min = 120.dp)，实测 ${cancelWidth}dp",
        )

        val density = rule.density.density
        val dlgBmp = dlgNode.captureToImage().asAndroidBitmap()
        val btnSampleX = ((cancelBounds.left - dlgBounds.left + 8.dp).value * density).toInt()
        val btnSampleY = ((((cancelBounds.top + cancelBounds.bottom) / 2f) - dlgBounds.top).value * density).toInt()
        val btnPixel = sampleSafe(dlgBmp, btnSampleX, btnSampleY)
        assertTrue(
            channelDistance(btnPixel, scheme.secondaryContainer.toArgb()) <= 10,
            "取消按钮应为 FilledTonalButton(secondaryContainer=${hex(scheme.secondaryContainer.toArgb())})，实测 ${hex(btnPixel)}",
        )

        assertAllNodesFitViewport(rule)
        assertAccessibleTargets(rule)

        // 切不确定态：ContainedLoadingIndicator 展示且同样居中
        total = 0
        rule.waitForIdle()
        val loadingBounds = rule.onNodeWithTag(TAG_UPDATE_PROGRESS_LOADING).getBoundsInRoot()
        val loadingCenter = ((loadingBounds.left + loadingBounds.right) / 2f).value
        assertEquals(dlgCenter, loadingCenter, 1.5f, "不确定态加载器应水平居中")
        assertAllNodesFitViewport(rule)
        assertAccessibleTargets(rule)
    }

    @Test
    fun `cbzUpdateResultDialog renders centered 56dp hero badge and centered title for Updated and Failed`() {
        var outcome by mutableStateOf<CbzMetaUpdateOutcome>(
            CbzMetaUpdateOutcome.Updated(entryCount = 24, xmlBytes = 512),
        )
        var capturedScheme: ColorScheme? = null

        rule.setContent {
            PixFoldNativeTestHost(
                settings = PixFoldSettings(
                    themeMode = ThemeMode.Light,
                    accent = AccentChoice.Default,
                    pureBlack = false,
                ),
                fontScale = 1.3f,
            ) {
                capturedScheme = MaterialTheme.colorScheme
                CbzUpdateResultDialog(
                    outcome = outcome,
                    volumeName = "Vol.01.cbz",
                    onDone = {},
                )
            }
        }
        rule.waitForIdle()

        val scheme = requireNotNull(capturedScheme)
        val density = rule.density.density

        // 1. Updated: primaryContainer Cookie9Sided 56dp badge + centered title
        run {
            val dlgNode = rule.onNodeWithTag(TAG_UPDATE_RESULT_DIALOG)
            val dlgBounds = dlgNode.getBoundsInRoot()
            val titleNode = rule.onNodeWithText(TestText.of(R.string.update_meta_done_title))
            val titleBounds = titleNode.getBoundsInRoot()
            val titleLayout = readTextLayout(titleNode)
            assertEquals(TextAlign.Center, titleLayout.layoutInput.style.textAlign, "成功结果标题应居中")
            assertEquals(LineBreak.Heading, titleLayout.layoutInput.style.lineBreak, "成功结果标题应启用 LineBreak.Heading")

            val topOffsetDp = (titleBounds.top - dlgBounds.top).value
            assertTrue(
                topOffsetDp >= 24f + 56f + 16f - 2f,
                "成功结果标题上方应预留 56dp heroBadge + 16dp 间距，实测距弹窗顶 ${topOffsetDp}dp",
            )
            val dlgBmp = dlgNode.captureToImage().asAndroidBitmap()
            val badgeX = (dlgBmp.width / 2) + (18f * density).toInt()
            val badgeY = ((24f + 28f) * density).toInt()
            val badgePixel = sampleSafe(dlgBmp, badgeX, badgeY)
            assertTrue(
                channelDistance(badgePixel, scheme.primaryContainer.toArgb()) <= 10,
                "Updated 顶部徽章应使用 primaryContainer(${hex(scheme.primaryContainer.toArgb())})，实测 ${hex(badgePixel)}",
            )
            assertAllNodesFitViewport(rule)
            assertAccessibleTargets(rule)
        }

        // 2. Failed: errorContainer SoftBurst 56dp badge + centered title
        outcome = CbzMetaUpdateOutcome.Failed(UpdateFailure.NoSpace)
        rule.waitForIdle()

        run {
            val dlgNode = rule.onNodeWithTag(TAG_UPDATE_RESULT_DIALOG)
            val dlgBounds = dlgNode.getBoundsInRoot()
            val titleNode = rule.onNodeWithText(TestText.of(R.string.update_meta_fail_title))
            val titleBounds = titleNode.getBoundsInRoot()
            val titleLayout = readTextLayout(titleNode)
            assertEquals(TextAlign.Center, titleLayout.layoutInput.style.textAlign, "失败结果标题应居中")
            assertEquals(LineBreak.Heading, titleLayout.layoutInput.style.lineBreak, "失败结果标题应启用 LineBreak.Heading")

            val topOffsetDp = (titleBounds.top - dlgBounds.top).value
            assertTrue(
                topOffsetDp >= 24f + 56f + 16f - 2f,
                "失败结果标题上方应预留 56dp heroBadge + 16dp 间距，实测距弹窗顶 ${topOffsetDp}dp",
            )
            val dlgBmp = dlgNode.captureToImage().asAndroidBitmap()
            val badgeX = (dlgBmp.width / 2) + (18f * density).toInt()
            val badgeY = ((24f + 28f) * density).toInt()
            val badgePixel = sampleSafe(dlgBmp, badgeX, badgeY)
            assertTrue(
                channelDistance(badgePixel, scheme.errorContainer.toArgb()) <= 10,
                "Failed 顶部徽章应使用 errorContainer(${hex(scheme.errorContainer.toArgb())})，实测 ${hex(badgePixel)}",
            )
            assertAllNodesFitViewport(rule)
            assertAccessibleTargets(rule)
        }
    }

    @Test
    fun `cbzUpdateConfirmDialog wraps size warning in surfaceContainer summary box and fits 361dp 1_3x`() {
        var capturedScheme: ColorScheme? = null
        rule.setContent {
            PixFoldNativeTestHost(
                settings = PixFoldSettings(
                    themeMode = ThemeMode.Dark,
                    accent = AccentChoice.Default,
                    pureBlack = false,
                ),
                fontScale = 1.3f,
            ) {
                capturedScheme = MaterialTheme.colorScheme
                CbzUpdateConfirmDialog(
                    volumeName = "进击的巨人 第01卷.cbz",
                    entryCount = 48,
                    sizeBytes = 512L * 1024L * 1024L,
                    onConfirm = {},
                    onCancel = {},
                )
            }
        }
        rule.waitForIdle()

        val scheme = requireNotNull(capturedScheme)
        val dlgNode = rule.onNodeWithTag(TAG_UPDATE_CONFIRM_DIALOG)
        val sizeNode = rule.onNodeWithTag(TAG_UPDATE_CONFIRM_SIZE)
        sizeNode.assertIsDisplayed()

        val dlgBounds = dlgNode.getBoundsInRoot()
        val sizeBounds = sizeNode.getBoundsInRoot()
        val density = rule.density.density
        val dlgBmp = dlgNode.captureToImage().asAndroidBitmap()

        // 在体积行左侧 6dp（12dp 摘要框内边距区）取样，应命中 surfaceContainer 且与弹窗底 surfaceContainerHigh 可分
        val boxX = ((sizeBounds.left - dlgBounds.left - 6.dp).value * density).toInt()
        val boxY = ((((sizeBounds.top + sizeBounds.bottom) / 2f) - dlgBounds.top).value * density).toInt()
        val boxPixel = sampleSafe(dlgBmp, boxX, boxY)
        assertTrue(
            channelDistance(boxPixel, scheme.surfaceContainer.toArgb()) <= 8,
            "确认框体积摘要应包裹在 surfaceContainer(${hex(scheme.surfaceContainer.toArgb())}) 容器中，实测 ${hex(boxPixel)}",
        )
        assertTrue(
            channelDistance(boxPixel, scheme.surfaceContainerHigh.toArgb()) >= 12,
            "摘要框底色(${hex(boxPixel)})应与弹窗底色(${hex(scheme.surfaceContainerHigh.toArgb())})有层次区分",
        )
        assertAllNodesFitViewport(rule)
        assertAccessibleTargets(rule)
    }

    // ================= 5. TaskProgressBar tabular numerals (tnum) =================

    @Test
    fun `taskProgressBar renders progress counter with tabular numerals tnum at 361dp 1_3x`() {
        rule.setContent {
            PixFoldNativeTestHost(fontScale = 1.3f) {
                TaskProgressBar(
                    progress = TaskProgress(total = 12, done = 3, failed = 1),
                    onCancel = {},
                )
            }
        }
        rule.waitForIdle()

        val countNode = rule.onNodeWithText("4 / 12")
        countNode.assertIsDisplayed()
        val layout = readTextLayout(countNode)
        assertEquals(
            "tnum",
            layout.layoutInput.style.fontFeatureSettings,
            "TaskProgressBar 进度计数必须启用等宽数字 fontFeatureSettings = \"tnum\"",
        )
        assertEquals(
            FontWeight.SemiBold,
            layout.layoutInput.style.fontWeight,
            "TaskProgressBar 进度计数应继承 labelLargeEmphasized (SemiBold)",
        )
        assertAllNodesFitViewport(rule)
        assertAccessibleTargets(rule)
    }
}
