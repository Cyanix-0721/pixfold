package com.cyanix.pixfold.ui.organize

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.TextLayoutResult
import com.cyanix.pixfold.R
import com.cyanix.pixfold.TestText
import com.cyanix.pixfold.domain.mock.MockData
import com.cyanix.pixfold.domain.model.ImageCollection
import com.cyanix.pixfold.domain.model.NamingScheme
import com.cyanix.pixfold.domain.model.NamingState
import com.cyanix.pixfold.domain.model.SourceItem
import com.cyanix.pixfold.domain.naming.setOverride
import com.cyanix.pixfold.domain.plan.ConfirmFlowState
import com.cyanix.pixfold.domain.plan.PlanCounts
import com.cyanix.pixfold.domain.sort.pageOrderOf
import com.cyanix.pixfold.ui.PixFoldNativeTestHost
import com.cyanix.pixfold.ui.PixFoldUiTestDefaults
import com.cyanix.pixfold.ui.assertAccessibleTargets
import com.cyanix.pixfold.ui.assertAllNodesFitViewport
import com.cyanix.pixfold.ui.plan.PlanHeader
import com.cyanix.pixfold.ui.plan.PlanItemUnit
import com.cyanix.pixfold.ui.plan.TAG_PLAN_SUMMARY
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 工作流 A（整理图片）UI 打磨专项守卫（`@GraphicsMode(NATIVE)`）。
 *
 * 覆盖 5 项打磨交付：
 * 1. `PlanHeader` 图片单位文案（不再错用「卷」）与 361dp 无孤字折行；
 * 2. 步骤 2/3 返回按钮去 Unicode `"← "`、改矢量 `ic_arrow_back`；
 * 3. `CollectionChipRows` 一体化卡片容器 + 收起态当前集合摘要 + 旋转指示箭头；
 * 4. `RuleSummaryBar` 与 `SchemeSummaryBar` 平滑旋转箭头；
 * 5. `SchemeEditor` 361dp @ 1.3x 响应式不溢出 + `ProposalTable` 48dp 紧凑恢复图标按钮。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = PixFoldUiTestDefaults.QUALIFIER_ZH_PHONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OrganizeUiPolishTest {

    @get:Rule
    val rule = createComposeRule()

    // ================= 1. PlanHeader 图片单位文案与 361dp 排版 =================

    @Test
    fun `renamePlanPage header uses image unit wording without orphan wrap in zh-rCN`() {
        val misc = MockData.workspaceA.collections.filter { it.id == "misc" }
        val naming = NamingState(NamingScheme(rootDirName = "杂图"))
            .let { setOverride(it, "misc-5", "dup.jpg") }
            .let { setOverride(it, "misc-9", "dup.jpg") }

        rule.setContent {
            PixFoldNativeTestHost(fontScale = 1.0f) {
                RenamePlanPage(
                    collections = misc,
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

        val summaryNode = rule.onNodeWithTag(TAG_PLAN_SUMMARY)
        summaryNode.assertIsDisplayed()
        val summaryText = summaryNode.fetchSemanticsNode()
            .config[SemanticsProperties.Text]
            .joinToString("") { it.text }
        assertFalse(summaryText.contains("卷"), "图片改名计划页不应出现「卷」，实际=\"$summaryText\"")
        assertTrue(
            summaryText.contains("张图片") && summaryText.contains("跳过 2 项"),
            "图片改名计划页应使用图片与项量词，实际=\"$summaryText\"",
        )

        val layouts = mutableListOf<TextLayoutResult>()
        summaryNode.fetchSemanticsNode()
            .config[SemanticsActions.GetTextLayoutResult]
            .action
            ?.invoke(layouts)
        val layout = layouts.firstOrNull()
        assertTrue(layout != null, "应能读取计划标题排版结果")
        if (layout.lineCount > 1) {
            val lastLineChars = layout.getLineEnd(layout.lineCount - 1) - layout.getLineStart(layout.lineCount - 1)
            assertTrue(
                lastLineChars > 1,
                "361dp 下计划标题不应在第二行孤立折出单个字符（lineCount=${layout.lineCount}, lastLineChars=$lastLineChars, text=\"$summaryText\"）",
            )
        }
        assertAllNodesFitViewport(rule)
        assertAccessibleTargets(rule)
    }

    @Test
    @Config(sdk = [36], qualifiers = PixFoldUiTestDefaults.QUALIFIER_EN_PHONE)
    fun `renamePlanPage header uses image unit wording and fits 361dp at 1_3x in en`() {
        val misc = MockData.workspaceA.collections.filter { it.id == "misc" }
        val naming = NamingState(NamingScheme(rootDirName = "Misc"))
            .let { setOverride(it, "misc-5", "dup.jpg") }
            .let { setOverride(it, "misc-9", "dup.jpg") }

        rule.setContent {
            PixFoldNativeTestHost(fontScale = 1.3f) {
                RenamePlanPage(
                    collections = misc,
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

        val summaryText = rule.onNodeWithTag(TAG_PLAN_SUMMARY)
            .fetchSemanticsNode()
            .config[SemanticsProperties.Text]
            .joinToString("") { it.text }
        assertFalse(
            summaryText.contains("volume", ignoreCase = true),
            "RenamePlanPage should not say volume in en, actual=\"$summaryText\"",
        )
        assertTrue(
            summaryText.contains("images") && summaryText.contains("2 skipped"),
            "RenamePlanPage should use image wording in en, actual=\"$summaryText\"",
        )
        assertAllNodesFitViewport(rule)
        assertAccessibleTargets(rule)
    }

    @Test
    fun `planHeader defaults to volume unit while image unit switches to image resources`() {
        val counts = PlanCounts(total = 12, skipped = 2)
        var unit by mutableStateOf(PlanItemUnit.Volume)
        rule.setContent {
            PixFoldNativeTestHost {
                PlanHeader(counts = counts, dangers = emptyList(), unit = unit)
            }
        }
        rule.waitForIdle()

        val expectedVolume = TestText.plural(R.plurals.plan_summary_title, 12, 12, 10) +
            TestText.of(R.string.plan_summary_skipped, 2)
        val actualVolume = rule.onNodeWithTag(TAG_PLAN_SUMMARY)
            .fetchSemanticsNode()
            .config[SemanticsProperties.Text]
            .joinToString("") { it.text }
        assertEquals(expectedVolume, actualVolume)

        unit = PlanItemUnit.Image
        rule.waitForIdle()

        val expectedImage = TestText.plural(R.plurals.plan_image_summary_title, 12, 12, 10) +
            TestText.of(R.string.plan_image_summary_skipped, 2)
        val actualImage = rule.onNodeWithTag(TAG_PLAN_SUMMARY)
            .fetchSemanticsNode()
            .config[SemanticsProperties.Text]
            .joinToString("") { it.text }
        assertEquals(expectedImage, actualImage)
    }

    // ================= 2. Workflow A 返回按钮矢量图标 =================

    @Test
    fun `workflow A back buttons drop unicode arrow and use vector ic_arrow_back`() {
        assertFalse(
            TestText.of(R.string.a_naming_back).contains("←"),
            "a_naming_back 不应包含 Unicode ← 字符",
        )
        assertFalse(
            TestText.of(R.string.a_plan_back).contains("←"),
            "a_plan_back 不应包含 Unicode ← 字符",
        )

        val namingSrc = readAppSource("src/main/kotlin/com/cyanix/pixfold/ui/organize/NamingPage.kt")
        val planSrc = readAppSource("src/main/kotlin/com/cyanix/pixfold/ui/organize/RenamePlanPage.kt")
        assertTrue(namingSrc.contains("R.drawable.ic_arrow_back"), "NamingPage 返回按钮应使用 ic_arrow_back")
        assertTrue(namingSrc.contains("ButtonWithIconContentPadding"), "NamingPage 返回按钮应使用 ButtonWithIconContentPadding")
        assertTrue(planSrc.contains("R.drawable.ic_arrow_back"), "RenamePlanPage 返回按钮应使用 ic_arrow_back")
        assertTrue(planSrc.contains("ButtonWithIconContentPadding"), "RenamePlanPage 返回按钮应使用 ButtonWithIconContentPadding")
    }

    // ================= 3. CollectionWaterfallHandle 一体化与收起态当前集合标签 =================

    @Test
    fun `collectionChipRows shows active collection label when collapsed and satisfies a11y at 1_3x in zh-rCN`() {
        verifyCollectionWaterfallCollapsedLabel(fontScale = 1.3f, expectedPrefix = "当前集合：")
    }

    @Test
    @Config(sdk = [36], qualifiers = PixFoldUiTestDefaults.QUALIFIER_EN_PHONE)
    fun `collectionChipRows shows active collection label when collapsed and satisfies a11y at 1_3x in en`() {
        verifyCollectionWaterfallCollapsedLabel(fontScale = 1.3f, expectedPrefix = "Current set:")
    }

    private fun verifyCollectionWaterfallCollapsedLabel(fontScale: Float, expectedPrefix: String) {
        val collections = listOf(
            collection("trip", "旅行照片", pages = 30),
            seriesBook("海贼王", "op/第01卷", "第01卷", pages = 12),
            seriesBook("海贼王", "op/第02卷", "第02卷", pages = 8),
        )
        var activeId by mutableStateOf("trip")
        rule.setContent {
            PixFoldNativeTestHost(fontScale = fontScale) {
                CollectionChipRows(
                    collections = collections,
                    activeId = activeId,
                    onSelect = { activeId = it },
                )
            }
        }
        rule.waitForIdle()

        // 展开态：芯片行可见，收起摘要标签不显示
        rule.onNodeWithTag(TAG_COLLECTION_ROW).assertIsDisplayed()
        rule.onNodeWithTag(TAG_COLLECTION_WATERFALL_HANDLE).assertIsDisplayed()
        assertTrue(
            rule.onAllNodesWithTag(TAG_COLLECTION_COLLAPSED_LABEL).fetchSemanticsNodes().isEmpty(),
            "展开态不应显示收起态当前集合标签",
        )
        assertAllNodesFitViewport(rule)
        assertAccessibleTargets(rule)

        // 收起态：显示当前集合（含名与数量）
        rule.onNodeWithTag(TAG_COLLECTION_WATERFALL_HANDLE).performClick()
        rule.waitForIdle()

        assertTrue(
            rule.onAllNodesWithTag(TAG_COLLECTION_ROW).fetchSemanticsNodes().isEmpty(),
            "收起后集合芯片行应隐藏",
        )
        val collapsedLabel = rule.onNodeWithTag(TAG_COLLECTION_COLLAPSED_LABEL)
        collapsedLabel.assertIsDisplayed()
        val labelText = collapsedLabel.fetchSemanticsNode()
            .config[SemanticsProperties.Text]
            .joinToString("") { it.text }
        assertTrue(
            labelText.startsWith(expectedPrefix) && labelText.contains("旅行照片") && labelText.contains("30"),
            "收起态标签应展示当前集合与数量，实际=\"$labelText\"",
        )
        assertAllNodesFitViewport(rule)
        assertAccessibleTargets(rule)

        // 切换到系列下的单本，收起态标签同步更新为系列 + 单本 + 数量
        activeId = "op/第01卷"
        rule.waitForIdle()
        val seriesLabelText = rule.onNodeWithTag(TAG_COLLECTION_COLLAPSED_LABEL)
            .fetchSemanticsNode()
            .config[SemanticsProperties.Text]
            .joinToString("") { it.text }
        assertTrue(
            seriesLabelText.contains("海贼王") && seriesLabelText.contains("第01卷") && seriesLabelText.contains("12"),
            "系列成员收起态应展示系列名与卷名，实际=\"$seriesLabelText\"",
        )
        assertAllNodesFitViewport(rule)
        assertAccessibleTargets(rule)

        // 再次点击展开，标签消失、芯片行恢复
        rule.onNodeWithTag(TAG_COLLECTION_WATERFALL_HANDLE).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_COLLECTION_ROW).assertIsDisplayed()
        assertTrue(
            rule.onAllNodesWithTag(TAG_COLLECTION_COLLAPSED_LABEL).fetchSemanticsNodes().isEmpty(),
            "重新展开后收起态当前集合标签应隐藏",
        )

        // 2026-12-06：瀑布流容器已抽到共享组件 `WaterfallChipSection`，
        // 集合/打包/元数据三页共用；底托与边框的唯一实现也在那里。
        val chipSrc = readAppSource("src/main/kotlin/com/cyanix/pixfold/ui/components/WaterfallChipSection.kt")
        assertTrue(chipSrc.contains("surfaceContainerLow"), "CollectionChipRows 应使用 surfaceContainerLow 一体化底托")
        assertTrue(chipSrc.contains("MaterialTheme.shapes.large"), "CollectionChipRows 容器应使用 MaterialTheme.shapes.large")
        assertTrue(chipSrc.contains("pixFoldSurfaceBorder()"), "CollectionChipRows 容器应提供纯黑模式描边")
        // 2026-12-05 用户裁决：去掉手柄右端的三角箭头（与拖动条功能重复），
        // 收起态也改成和展开态一样把拖动条居中。故这里反向守护：不得再有箭头。
        assertTrue(
            !chipSrc.contains("ic_arrow_drop_down"),
            "CollectionWaterfallHandle 不应再有三角箭头（2026-12-05 用户裁决，与拖动条功能重复）",
        )
    }

    // ================= 4. RuleSummaryBar & SchemeSummaryBar 平滑旋转箭头 =================

    @Test
    fun `ruleSummaryBar and schemeSummaryBar animate chevron rotation instead of icon swap`() {
        val sortSrc = readAppSource("src/main/kotlin/com/cyanix/pixfold/ui/organize/SortAndPreviewPage.kt")
        val schemeSrc = readAppSource("src/main/kotlin/com/cyanix/pixfold/ui/organize/SchemeEditor.kt")
        val ruleBarBody = functionBody(sortSrc, "private fun RuleSummaryBar(")
        val schemeBarBody = functionBody(schemeSrc, "fun SchemeSummaryBar(")

        assertTrue(ruleBarBody.contains("animateFloatAsState"), "RuleSummaryBar 应使用 animateFloatAsState 旋转箭头")
        assertTrue(ruleBarBody.contains("rotationZ"), "RuleSummaryBar 应通过 graphicsLayer rotationZ 旋转箭头")
        assertFalse(ruleBarBody.contains("ic_arrow_drop_up"), "RuleSummaryBar 不应再硬切 ic_arrow_drop_up")

        assertTrue(schemeBarBody.contains("animateFloatAsState"), "SchemeSummaryBar 应使用 animateFloatAsState 旋转箭头")
        assertTrue(schemeBarBody.contains("rotationZ"), "SchemeSummaryBar 应通过 graphicsLayer rotationZ 旋转箭头")
        assertFalse(schemeBarBody.contains("ic_arrow_drop_up"), "SchemeSummaryBar 不应再硬切 ic_arrow_drop_up")
    }

    // ================= 5. SchemeEditor 361dp 不溢出 + ProposalTable 48dp 紧凑恢复按钮 =================

    @Test
    fun `schemeEditor row 2 gives CaseField enough room so 保持原样 does not clip at 361dp in zh-rCN`() {
        val collections = MockData.workspaceA.collections
        val trip = collections.first { it.id == "trip" }

        rule.setContent {
            PixFoldNativeTestHost(fontScale = 1.0f) {
                NamingPage(
                    collection = trip,
                    order = pageOrderOf(trip.images),
                    collections = collections,
                    contentInsets = WindowInsets(0, 0, 0, 0),
                    onBack = {},
                    onNext = {},
                )
            }
        }
        rule.waitForIdle()

        rule.onNodeWithTag(TAG_SCHEME_TOGGLE).performClick()
        rule.waitForIdle()

        val sepNode = rule.onNodeWithTag(compSepTag(0))
        val caseNode = rule.onNodeWithTag("scheme-comp-case-0")
        sepNode.assertIsDisplayed()
        caseNode.assertIsDisplayed()

        val sepBounds = sepNode.getUnclippedBoundsInRoot()
        val caseBounds = caseNode.getUnclippedBoundsInRoot()
        val sepWidthDp = (sepBounds.right - sepBounds.left).value
        val caseWidthDp = (caseBounds.right - caseBounds.left).value
        assertTrue(
            sepWidthDp >= 72f,
            "分隔符输入框(compSepTag(0)) 在 361dp 下应 >= 72dp 以完整显示「分隔符」标签，实测 ${sepWidthDp}dp",
        )
        assertTrue(
            caseWidthDp >= 134f,
            "CaseField(scheme-comp-case-0) 在 361dp 下应 >= 134dp 以完整显示「保持原样」+ 下拉箭头，实测 ${caseWidthDp}dp（分隔符宽 ${sepWidthDp}dp）",
        )
        assertTrue(
            caseWidthDp > sepWidthDp * 1.65f,
            "行 2 权重应偏向 CaseField 而非均分给分隔符（case=${caseWidthDp}dp vs sep=${sepWidthDp}dp）",
        )

        val sepLayouts = mutableListOf<TextLayoutResult>()
        sepNode.fetchSemanticsNode()
            .config[SemanticsActions.GetTextLayoutResult]
            .action
            ?.invoke(sepLayouts)
        val sepLabelLayout = sepLayouts.firstOrNull { it.layoutInput.text.text == "分隔符" }
            ?: run {
                val list = mutableListOf<TextLayoutResult>()
                rule.onNode(
                    hasText("分隔符") and hasAnyAncestor(hasTestTag(compSepTag(0))),
                    useUnmergedTree = true,
                ).fetchSemanticsNode()
                    .config[SemanticsActions.GetTextLayoutResult]
                    .action
                    ?.invoke(list)
                list.firstOrNull()
            }
        assertTrue(sepLabelLayout != null, "应能读取分隔符字段的「分隔符」标签排版结果")
        assertFalse(
            sepLabelLayout.isLineEllipsized(0),
            "361dp @ 1.0x 下「分隔符」标签不应被省略（sepWidth=${sepWidthDp}dp, box=${sepLabelLayout.size.width}px, lineRight=${sepLabelLayout.getLineRight(0)}px）",
        )
        assertEquals(
            "分隔符".length,
            sepLabelLayout.getLineEnd(0),
            "361dp @ 1.0x 下「分隔符」全部 3 字应完整排在首行（sepWidth=${sepWidthDp}dp）",
        )
        assertTrue(
            sepLabelLayout.getLineRight(0) <= sepLabelLayout.size.width + 0.5f,
            "361dp @ 1.0x 下「分隔符」绘制右边界(${sepLabelLayout.getLineRight(0)}px)不应超出标签盒宽(${sepLabelLayout.size.width}px)",
        )

        val caseLayouts = mutableListOf<TextLayoutResult>()
        caseNode.fetchSemanticsNode()
            .config[SemanticsActions.GetTextLayoutResult]
            .action
            ?.invoke(caseLayouts)
        val valueLayout = caseLayouts.firstOrNull { it.layoutInput.text.text == "保持原样" }
            ?: caseLayouts.lastOrNull()
        assertTrue(valueLayout != null, "应能读取 CaseField 的文本排版结果")
        assertFalse(
            valueLayout.didOverflowWidth || valueLayout.isLineEllipsized(0),
            "361dp @ 1.0x 下 CaseField「保持原样」不应水平裁切（text=\"${valueLayout.layoutInput.text.text}\", box=${valueLayout.size.width}px, lineRight=${valueLayout.getLineRight(0)}px）",
        )
        assertTrue(
            valueLayout.getLineRight(0) <= valueLayout.size.width + 0.5f,
            "361dp @ 1.0x 下 CaseField「保持原样」绘制右边界(${valueLayout.getLineRight(0)}px)不应超出文本槽宽(${valueLayout.size.width}px)",
        )
        assertAllNodesFitViewport(rule)
        assertAccessibleTargets(rule)
    }

    @Test
    fun `expanded SchemeEditor and ProposalTable fit 361dp at 1_3x in zh-rCN with 48dp targets`() {
        verifyNamingPageExpandedAndRestore(fontScale = 1.3f)
    }

    @Test
    @Config(sdk = [36], qualifiers = PixFoldUiTestDefaults.QUALIFIER_EN_PHONE)
    fun `expanded SchemeEditor and ProposalTable fit 361dp at 1_3x in en with 48dp targets`() {
        verifyNamingPageExpandedAndRestore(fontScale = 1.3f)
    }

    private fun verifyNamingPageExpandedAndRestore(fontScale: Float) {
        val collections = MockData.workspaceA.collections
        val trip = collections.first { it.id == "trip" }
        val firstId = trip.images.first().id

        rule.setContent {
            PixFoldNativeTestHost(fontScale = fontScale) {
                NamingPage(
                    collection = trip,
                    order = pageOrderOf(trip.images),
                    collections = collections,
                    contentInsets = WindowInsets(0, 0, 0, 0),
                    onBack = {},
                    onNext = {},
                )
            }
        }
        rule.waitForIdle()

        // 5b: ProposalTable 恢复按钮紧凑 48dp 图标按钮 + 禁用/启用/点击恢复契约
        val resetBtn = rule.onNodeWithTag(proposalResetTag(firstId))
        resetBtn.assertIsDisplayed()
        resetBtn.assertIsNotEnabled()
        val resetNode = resetBtn.fetchSemanticsNode()
        val resetBounds = resetBtn.getUnclippedBoundsInRoot()
        val resetWidthDp = (resetBounds.right - resetBounds.left).value
        val resetHeightDp = (resetBounds.bottom - resetBounds.top).value
        assertTrue(
            resetWidthDp in 47.5f..48.5f,
            "恢复建议按钮应为紧凑 48dp 图标按钮，实测宽度 ${resetWidthDp}dp",
        )
        assertTrue(
            resetHeightDp >= 47.5f,
            "恢复建议按钮触控高度必须 >= 48dp，实测 ${resetHeightDp}dp",
        )
        assertTrue(
            resetNode.config.getOrNull(SemanticsProperties.Text).isNullOrEmpty(),
            "恢复建议按钮应为纯图标按钮，不应再带宽文字标签",
        )
        assertTrue(
            resetNode.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it.isNotBlank() } == true,
            "纯图标恢复按钮必须提供非空 contentDescription",
        )

        // 覆盖后按钮启用，点击后恢复建议名
        rule.onNodeWithTag(proposalFieldTag(firstId)).performTextReplacement("手工改名.jpg")
        rule.waitForIdle()
        resetBtn.assertIsEnabled()
        resetBtn.performClick()
        rule.waitForIdle()
        val restored = rule.onNodeWithTag(proposalFieldTag(firstId))
            .fetchSemanticsNode()
            .config[SemanticsProperties.EditableText].text
        assertEquals("旅行照片_001.jpg", restored, "点击紧凑恢复图标按钮后应恢复建议名")
        assertAllNodesFitViewport(rule)
        assertAccessibleTargets(rule)

        // 5a: 展开 SchemeEditor，再新增一个 CustomText 组件，覆盖全部字段行
        rule.onNodeWithTag(TAG_SCHEME_TOGGLE).performClick()
        rule.waitForIdle()
        assertAllNodesFitViewport(rule)
        assertAccessibleTargets(rule)

        rule.onNodeWithTag(TAG_SCHEME_ADD).performClick()
        rule.waitForIdle()
        // DEFAULT_COMPONENTS 含 3 个内置组件（0..2），新增 CustomText 下标为 3
        rule.onNodeWithTag(TAG_PROPOSAL_LIST).performScrollToNode(hasTestTag(compTextTag(3)))
        rule.waitForIdle()
        rule.onNodeWithTag(compTextTag(3)).assertIsDisplayed()
        assertAllNodesFitViewport(rule)
        assertAccessibleTargets(rule)

        val tableSrc = readAppSource("src/main/kotlin/com/cyanix/pixfold/ui/organize/ProposalTable.kt")
        assertTrue(tableSrc.contains("FilledTonalIconButton("), "ProposalTable 恢复按钮应使用 FilledTonalIconButton")
        assertTrue(tableSrc.contains("TooltipBox("), "ProposalTable 恢复按钮应包裹在 TooltipBox 中")
        assertTrue(tableSrc.contains("R.drawable.ic_undo"), "ProposalTable 恢复按钮应使用 ic_undo 矢量图标")

        // 滚到全局选项行，验证 rootDir 在第 1 行、indexStart + indexPadding 并排在第 2 行且全部在 361dp 内
        rule.onNodeWithTag(TAG_PROPOSAL_LIST).performScrollToNode(hasTestTag(TAG_SCHEME_SANITIZE))
        rule.waitForIdle()
        val rootDirBounds = rule.onNodeWithTag(TAG_SCHEME_ROOT_DIR).getUnclippedBoundsInRoot()
        val startBounds = rule.onNodeWithTag(TAG_SCHEME_INDEX_START).getUnclippedBoundsInRoot()
        val padBounds = rule.onNodeWithTag(TAG_SCHEME_INDEX_PADDING).getUnclippedBoundsInRoot()
        assertTrue(
            rootDirBounds.bottom.value <= startBounds.top.value + 1f,
            "根目录名应独占第一行在起始序号之上（rootBottom=${rootDirBounds.bottom} startTop=${startBounds.top}）",
        )
        assertTrue(
            startBounds.right.value <= padBounds.left.value + 0.5f,
            "起始序号与补零位数应并排且不重叠（startRight=${startBounds.right} padLeft=${padBounds.left}）",
        )
        assertAllNodesFitViewport(rule)
        assertAccessibleTargets(rule)
    }

    @Test
    fun `sortAndPreviewPage fits 361dp at 1_3x in zh-rCN when waterfall collapsed and rule expanded`() {
        rule.setContent {
            PixFoldNativeTestHost(fontScale = 1.3f) {
                SortAndPreviewPage(
                    collections = MockData.workspaceA.collections,
                    contentInsets = WindowInsets(0, 0, 0, 0),
                    onNext = {},
                )
            }
        }
        rule.waitForIdle()
        assertAllNodesFitViewport(rule)
        assertAccessibleTargets(rule)

        rule.onNodeWithTag(TAG_COLLECTION_WATERFALL_HANDLE).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_COLLECTION_COLLAPSED_LABEL).assertIsDisplayed()
        assertAllNodesFitViewport(rule)
        assertAccessibleTargets(rule)

        rule.onNodeWithTag(TAG_RULE_SUMMARY_TOGGLE).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_SORT_RULE_EDITOR).assertIsDisplayed()
        assertAllNodesFitViewport(rule)
        assertAccessibleTargets(rule)
    }

    // ---- 夹具与源码辅助 ----

    private fun collection(id: String, name: String, pages: Int) = ImageCollection(
        id = id,
        name = name,
        rootDirName = name,
        images = (1..pages).map { page(id, it) },
    )

    private fun seriesBook(series: String, id: String, name: String, pages: Int) = ImageCollection(
        id = id,
        name = name,
        rootDirName = name,
        images = (1..pages).map { page(id, it) },
        seriesKey = series,
        seriesName = series,
    )

    private fun page(collectionId: String, index: Int) = SourceItem(
        id = "$collectionId#$index",
        collectionId = collectionId,
        dir = "",
        baseName = index.toString().padStart(4, '0'),
        ext = "jpg",
        sizeBytes = 1024,
        modifiedEpochMillis = 0,
        createdEpochMillis = null,
        seed = index,
    )

    private fun readAppSource(relativePath: String): String {
        val file = File(relativePath).takeIf { it.exists() } ?: File("android/app/$relativePath")
        assertTrue(file.exists(), "源码文件不存在: ${file.path}")
        return file.readText()
    }

    private fun functionBody(source: String, signature: String): String {
        val start = source.indexOf(signature)
        assertTrue(start >= 0, "找不到函数签名: $signature")
        val open = source.indexOf('{', start)
        assertTrue(open >= 0, "找不到函数体左花括号: $signature")
        var depth = 0
        for (i in open until source.length) {
            when (source[i]) {
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) return source.substring(open, i + 1)
                }
            }
        }
        error("函数体花括号未闭合: $signature")
    }
}
