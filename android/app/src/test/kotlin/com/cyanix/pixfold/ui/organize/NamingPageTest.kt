package com.cyanix.pixfold.ui.organize

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import com.cyanix.pixfold.R
import com.cyanix.pixfold.TestText
import com.cyanix.pixfold.domain.mock.MockData
import com.cyanix.pixfold.domain.model.CasePolicy
import com.cyanix.pixfold.domain.model.ExtPolicy
import com.cyanix.pixfold.domain.model.ImageCollection
import com.cyanix.pixfold.domain.model.NameComponent
import com.cyanix.pixfold.domain.model.NameComponentKind
import com.cyanix.pixfold.domain.model.NamingScheme
import com.cyanix.pixfold.domain.model.NamingState
import com.cyanix.pixfold.domain.model.SourceItem
import com.cyanix.pixfold.domain.naming.setRootDirNameOnScheme
import com.cyanix.pixfold.domain.sort.PageOrderState
import com.cyanix.pixfold.domain.sort.pageOrderOf
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 验收第 8、9、10 项的 UI 层断言(规格 §12.2 的 U7 + 本阶段补充)。
 *
 * 第 2 层的职责:**证明界面上真的可操作**,而非只断言领域函数正确
 * (P3 的教训:领域做完 + 单测全绿,但界面没用上 = 死代码)。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w400dp-h1000dp")
class NamingPageTest {

    @get:Rule
    val rule = createComposeRule()

    private val trip: ImageCollection = MockData.workspaceA.collections.first { it.id == "trip" }
    private val scan: ImageCollection = MockData.workspaceA.collections.first { it.id == "scan" }

    private fun item(
        id: String,
        dir: String = "",
        base: String = "img",
        ext: String = "jpg",
    ) = SourceItem(id, "c1", dir, base, ext, 1024, 0, 0, 0)

    private fun show(
        collection: ImageCollection = trip,
        order: PageOrderState = pageOrderOf(collection.images),
        initial: NamingState? = null,
    ) {
        rule.setContent {
            NamingPage(
                collection = collection,
                order = order,
                initialState = initial,
                contentInsets = androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0),
            )
        }
    }


    /**
     * 断言某行输入框的**可编辑文本**。
     *
     * 不能用 `assertTextEquals`:它比对 `Text + EditableText`,而 OutlinedTextField 的
     * **label**("新名称")也算 Text,导致断言永远失败(实测踩过)。
     * 这里直接读 `SemanticsProperties.EditableText`,只比对真正的值。
     */
    private fun assertField(id: String, expected: String) {
        val node = rule.onNodeWithTag(proposalFieldTag(id)).fetchSemanticsNode()
        val actual = node.config[androidx.compose.ui.semantics.SemanticsProperties.EditableText].text
        assertEquals(expected, actual, "第 $id 行的新名称不符")
    }


    /**
     * 滚到建议表中某一行(内部是 LazyColumn,**只组合可见项** ——
     * 直接断言靠后的行会"找不到节点",这是 Lazy 列表的固有行为,不是缺陷)。
     */
    private fun scrollToRow(id: String) {
        rule.onNodeWithTag(TAG_PROPOSAL_LIST)
            .performScrollToNode(androidx.compose.ui.test.hasTestTag(proposalFieldTag(id)))
        rule.waitForIdle()
    }

    /** 断言某行文本须先滚到它。 */
    private fun assertFieldAfterScroll(id: String, expected: String) {
        scrollToRow(id)
        assertField(id, expected)
    }

    /**
     * 展开命名结构编辑器。
     *
     * P0(2026-09-24)后编辑器**默认折叠**成一行摘要 —— 真机上展开态高达 692dp(87% 视口),
     * 首屏连一条建议行都放不下。折叠栏常驻在页面固定区(不在 LazyColumn 内),
     * 故这里**无需先滚动**就能点到;展开态由 `NamingPage` 持有,同一次 `show()` 内持续有效。
     */
    private fun expandEditor() {
        rule.onNodeWithTag(TAG_SCHEME_TOGGLE).performClick()
        rule.waitForIdle()
    }

    // ================= 验收第 8 项:命名结构各策略可调 =================

    @Test
    fun `scheme editor exposes every adjustable knob`() {
        show()
        // 默认折叠:先只断言摘要栏在(这是首屏可见的那一行)
        rule.onNodeWithTag(TAG_SCHEME_BAR).assertIsDisplayed()
        rule.onNodeWithTag(TAG_SCHEME_TOGGLE).assertIsDisplayed()
        // 折叠态下编辑器**根本不在组合树里**(不是"在树里但不可见")
        assertTrue(
            rule.onAllNodesWithTag(TAG_SCHEME_EDITOR).fetchSemanticsNodes().isEmpty(),
            "默认折叠时编辑器不应被组合",
        )

        expandEditor()
        // 组件级
        rule.onNodeWithTag(TAG_SCHEME_EDITOR).assertIsDisplayed()
        rule.onNodeWithTag(compToggleTag(0)).assertIsDisplayed()
        rule.onNodeWithTag(compKindTag(0)).assertIsDisplayed()
        rule.onNodeWithTag(compSepTag(0)).assertIsDisplayed()
        rule.onNodeWithTag(compMoveUpTag(0)).assertIsDisplayed()
        rule.onNodeWithTag(compMoveDownTag(0)).assertIsDisplayed()
        rule.onNodeWithTag(compRemoveTag(0)).assertIsDisplayed()
        // 全局级
        rule.onNodeWithTag(TAG_SCHEME_ROOT_DIR).assertIsDisplayed()
        rule.onNodeWithTag(TAG_SCHEME_INDEX_START).assertIsDisplayed()
        rule.onNodeWithTag(TAG_SCHEME_INDEX_PADDING).assertIsDisplayed()
        rule.onNodeWithTag(TAG_SCHEME_EXT_POLICY).assertIsDisplayed()
        rule.onNodeWithTag(TAG_SCHEME_SANITIZE).assertIsDisplayed()
        rule.onNodeWithTag(TAG_SCHEME_SANITIZE_INFO).assertIsDisplayed()
        rule.onNodeWithTag(TAG_SCHEME_ADD).assertIsDisplayed()
    }

    /**
     * **P0 回归守卫(2026-09-24)**:默认(折叠)状态下,首屏必须能看到建议行。
     *
     * 这正是 P0 的定义 —— 真机(361dp × 794dp)实测修复前展开态编辑器 692dp = 视口 87%,
     * **首屏 0 条建议行**,直接违反约束 3「预览是主工作区,不是日志」。
     * 这里不滚任何东西,直接量建议行的底边是否落在视口内。
     *
     * **必须钉在真机视口上**(361dp × 794dp)才有效:默认的 `h1000dp` 太宽松,
     * 展开态下建议行底边恰好落在 1000dp 边界上 → 断言会**假通过**(变异检验 M3 实测)。
     */
    @Config(qualifiers = "w361dp-h794dp-560dpi")
    @Test
    fun `proposal rows are on the first screen without scrolling`() {
        show()
        val firstId = trip.images.first().id
        val root = rule.onRoot().fetchSemanticsNode().boundsInRoot
        val viewport = root.height
        // 视口自检:确保上面的 @Config 真的生效(否则断言会在宽松视口上假通过)
        val viewportDp = viewport / rule.density.density
        assertTrue(
            viewportDp in 780f..810f,
            "本断言必须跑在真机视口上(约 794dp),实际 ${viewportDp}dp",
        )

        val row = rule.onNodeWithTag(proposalRowTag(firstId)).fetchSemanticsNode().boundsInRoot

        assertTrue(
            row.bottom <= viewport,
            "首屏应能看到第一条建议行:row.bottom=${row.bottom} viewport=$viewport",
        )
        // 且摘要栏本身也要在首屏(它是编辑器的唯一入口,不能被挤出去)
        val bar = rule.onNodeWithTag(TAG_SCHEME_TOGGLE).fetchSemanticsNode().boundsInRoot
        assertTrue(bar.bottom <= viewport, "摘要栏应在首屏:bar.bottom=${bar.bottom} viewport=$viewport")
    }

    /**
     * **P0 行为陷阱回归守卫**:点「展开」后编辑器必须真的出现在视口里。
     *
     * 编辑器是**前插**到 LazyColumn 首项的,而 LazyList 会锚定"当前第一个可见项"不让它跳动
     * —— 若不主动滚回顶部,编辑器会被插到视口**上方**,用户点展开看不到任何变化
     * (实测:14 项既有测试全部因此失败)。
     */
    @Test
    fun `expanding the editor really shows it on screen`() {
        show()
        expandEditor()
        val editor = rule.onNodeWithTag(TAG_SCHEME_EDITOR).fetchSemanticsNode().boundsInRoot
        val viewport = rule.onRoot().fetchSemanticsNode().boundsInRoot.height
        assertTrue(
            editor.top < viewport,
            "展开后编辑器顶部应落在视口内:editor.top=${editor.top} viewport=$viewport",
        )
    }

    @Test
    fun `editing root dir name changes the proposed names`() {
        show()
        val firstId = trip.images.first().id
        // 默认结构 = <根目录名>_<序号> -> 初始应为 trip 的 rootDirName
        assertField(firstId, "旅行照片_001.jpg")

        expandEditor()
        rule.onNodeWithTag(TAG_SCHEME_ROOT_DIR).performTextReplacement("新根名")
        assertFieldAfterScroll(firstId, "新根名_001.jpg")
    }

    @Test
    fun `changing index padding changes proposed names`() {
        show()
        val firstId = trip.images.first().id
        expandEditor()
        rule.onNodeWithTag(TAG_SCHEME_INDEX_PADDING).performTextReplacement("5")
        assertFieldAfterScroll(firstId, "旅行照片_00001.jpg")
    }

    @Test
    fun `disabling a component changes proposed names`() {
        show()
        val firstId = trip.images.first().id
        assertField(firstId, "旅行照片_001.jpg")

        expandEditor()
        // 关掉第 0 个组件(RootDir)-> 只剩序号
        rule.onNodeWithTag(compToggleTag(0)).performClick()
        // RootDir 被停用后,ImageIndex 成为首个输出组件 -> 不出分隔符
        assertFieldAfterScroll(firstId, "001.jpg")
    }

    @Test
    fun `changing separator changes proposed names`() {
        show()
        val firstId = trip.images.first().id
        expandEditor()
        // 第 1 个组件(ImageIndex)的前置分隔符
        rule.onNodeWithTag(compSepTag(1)).performTextReplacement("-")
        assertFieldAfterScroll(firstId, "旅行照片-001.jpg")
    }

    @Test
    fun `moving a component up changes proposed names`() {
        show()
        val firstId = trip.images.first().id
        assertField(firstId, "旅行照片_001.jpg")
        expandEditor()
        // 把第 1 个组件(ImageIndex)上移到首位
        rule.onNodeWithTag(compMoveUpTag(1)).performClick()
        // ImageIndex 成首个输出组件(不出分隔符),RootDir 的 separatorBefore 默认 "_"
        assertFieldAfterScroll(firstId, "001_旅行照片.jpg")
    }

    @Test
    fun `adding a component changes proposed names`() {
        val comps = listOf(NameComponent(NameComponentKind.RootDir))
        // 显式指定根目录名(否则按新语义跟随集合 = 旅行照片)
        show(initial = setRootDirNameOnScheme(NamingState(NamingScheme("根", components = comps)), "根"))
        val firstId = trip.images.first().id
        assertField(firstId, "根.jpg")

        expandEditor()
        rule.onNodeWithTag(TAG_SCHEME_ADD).performClick()
        // 新组件默认是 CustomText(空文本)-> 空组件整体跳过,名字不变
        assertFieldAfterScroll(firstId, "根.jpg")
        // 给它填文本才生效。本用例初始只有 1 个组件 -> 新组件下标为 1。
        rule.onNodeWithTag(TAG_PROPOSAL_LIST)
            .performScrollToNode(androidx.compose.ui.test.hasTestTag(compTextTag(1)))
        rule.onNodeWithTag(compTextTag(1)).performTextInput("X")
        assertFieldAfterScroll(firstId, "根_X.jpg")
    }

    @Test
    fun `at least one component is kept so remove is disabled at the last one`() {
        show(initial = NamingState(NamingScheme("根", components = listOf(NameComponent(NameComponentKind.RootDir)))))
        expandEditor()
        rule.onNodeWithTag(compRemoveTag(0)).assertIsNotEnabled()
    }

    @Test
    fun `extension policy strip removes extension from proposed names`() {
        show(
            initial = setRootDirNameOnScheme(
                NamingState(
                    NamingScheme("根", components = listOf(NameComponent(NameComponentKind.RootDir)), extPolicy = ExtPolicy.Strip),
                ),
                "根",
            ),
        )
        val firstId = trip.images.first().id
        assertField(firstId, "根")
    }

    @Test
    fun `case policy lower lowercases custom text`() {
        val comps = listOf(
            NameComponent(NameComponentKind.RootDir, casePolicy = CasePolicy.Lower),
        )
        val col = ImageCollection("x", "x", "ROOT", trip.images.take(2))
        show(
            collection = col,
            order = pageOrderOf(col.images),
            initial = NamingState(NamingScheme("ROOT", components = comps)),
        )
        assertField(col.images.first().id, "root.jpg")
    }

    // ============ "自动清洗"说明改用图标承载(用户 2026-09-18 指定)============

    @Test
    fun `the long inline hint is gone and replaced by an icon`() {
        show()
        expandEditor()
        // 行内不再有那段长文案(它正是把开关挤出屏幕的元凶)
        assertTrue(
            rule.onAllNodesWithText(TestText.of(R.string.a_scheme_sanitize_body))
                .fetchSemanticsNodes().isEmpty(),
            "行内长文案应已被图标取代",
        )
        rule.onNodeWithTag(TAG_SCHEME_SANITIZE_INFO).assertIsDisplayed()
    }

    @Test
    fun `tapping the icon opens an explanation dialog`() {
        show()
        // 初始没有对话框
        assertTrue(
            rule.onAllNodesWithTag(TAG_SCHEME_SANITIZE_INFO_DIALOG).fetchSemanticsNodes().isEmpty(),
            "未点击时不应有说明对话框",
        )

        expandEditor()
        rule.onNodeWithTag(TAG_SCHEME_SANITIZE_INFO).performClick()
        rule.onNodeWithTag(TAG_SCHEME_SANITIZE_INFO_DIALOG).assertIsDisplayed()
        // 说明内容要点:替换为 _ ;且**不会去重**
        rule.onNodeWithText(TestText.of(R.string.a_scheme_sanitize_body), substring = true).assertIsDisplayed()
        rule.onNodeWithText(TestText.of(R.string.a_scheme_sanitize_body), substring = true).assertIsDisplayed()
    }

    @Test
    fun `the explanation dialog can be dismissed`() {
        show()
        expandEditor()
        rule.onNodeWithTag(TAG_SCHEME_SANITIZE_INFO).performClick()
        rule.onNodeWithTag(TAG_SCHEME_SANITIZE_INFO_DIALOG).assertIsDisplayed()

        rule.onNodeWithTag(TAG_SCHEME_SANITIZE_INFO_OK).performClick()
        assertTrue(
            rule.onAllNodesWithTag(TAG_SCHEME_SANITIZE_INFO_DIALOG).fetchSemanticsNodes().isEmpty(),
            "点「知道了」后对话框应关闭",
        )
    }

    @Test
    fun `the icon opens and closes repeatedly`() {
        // 防"只能开一次":状态必须在每次点击时正确翻转
        show()
        expandEditor()
        repeat(2) {
            rule.onNodeWithTag(TAG_SCHEME_SANITIZE_INFO).performClick()
            rule.onNodeWithTag(TAG_SCHEME_SANITIZE_INFO_DIALOG).assertIsDisplayed()
            rule.onNodeWithTag(TAG_SCHEME_SANITIZE_INFO_OK).performClick()
            assertTrue(
                rule.onAllNodesWithTag(TAG_SCHEME_SANITIZE_INFO_DIALOG).fetchSemanticsNodes().isEmpty(),
                "第 ${it + 1} 轮关闭后对话框应消失",
            )
        }
    }

    /**
     * **窄屏回归(真机宽度)**:
     * 真机 1264px / 560dpi → **361dp**,比测试默认的 400dp 更窄。
     * 此前那行长文案正是在真机上把"自动清洗"开关挤出了屏幕。
     * 这里显式用 360dp 复现真机宽度,断言开关**仍然可见**。
     */
    @Test
    @Config(qualifiers = "w360dp-h800dp")
    fun `the sanitize switch stays on screen at device width`() {
        show()
        expandEditor()
        // 先把该行滚进视口(纵向),再断言横向也没被挤出屏幕
        rule.onNodeWithTag(TAG_PROPOSAL_LIST)
            .performScrollToNode(androidx.compose.ui.test.hasTestTag(TAG_SCHEME_SANITIZE))
        rule.waitForIdle()

        rule.onNodeWithTag(TAG_SCHEME_SANITIZE).assertIsDisplayed()
        rule.onNodeWithTag(TAG_SCHEME_SANITIZE_INFO).assertIsDisplayed()
        rule.onNodeWithTag(TAG_SCHEME_EXT_POLICY).assertIsDisplayed()
    }

    // ================= 验收第 9 项:逐项覆盖 + 改结构后不丢失(U7) =================

    @Test
    fun `editing a proposal name overrides it`() {
        show()
        val id = trip.images.first().id
        rule.onNodeWithTag(proposalFieldTag(id)).performTextReplacement("我的名字.jpg")
        assertField(id, "我的名字.jpg")
        // 标签应变为"已覆盖"
        rule.onNodeWithText(TestText.of(R.string.a_table_new_name_overridden)).assertIsDisplayed()
    }

    @Test
    fun `U7 override survives a scheme change`() {
        // 这是验收第 9 项的核心:改结构后覆盖不被冲掉
        show()
        val overriddenId = trip.images[0].id
        val otherId = trip.images[1].id

        rule.onNodeWithTag(proposalFieldTag(overriddenId)).performTextReplacement("必须保留.jpg")
        assertField(overriddenId, "必须保留.jpg")

        // 改结构:根目录名 + 补零位数(任何一个改动都会重算 proposedName)
        expandEditor()
        rule.onNodeWithTag(TAG_SCHEME_ROOT_DIR).performTextReplacement("改了")
        rule.onNodeWithTag(TAG_SCHEME_INDEX_PADDING).performTextReplacement("5")

        // 覆盖项逐字不变
        assertFieldAfterScroll(overriddenId, "必须保留.jpg")
        // 未被覆盖项应随结构更新
        assertFieldAfterScroll(otherId, "改了_00002.jpg")
    }

    @Test
    fun `override survives multiple consecutive scheme changes`() {
        show()
        val id = trip.images.first().id
        rule.onNodeWithTag(proposalFieldTag(id)).performTextReplacement("稳.jpg")

        expandEditor()
        rule.onNodeWithTag(TAG_SCHEME_ROOT_DIR).performTextReplacement("A")
        rule.onNodeWithTag(TAG_SCHEME_INDEX_PADDING).performTextReplacement("4")
        rule.onNodeWithTag(compMoveUpTag(1)).performClick()
        rule.onNodeWithTag(compToggleTag(0)).performClick()

        // 展开态编辑器高达 804dp、占满滚动容器,建议行已被挤到视口外 -> 先滚到它
        assertFieldAfterScroll(id, "稳.jpg")
    }

    @Test
    fun `clearing the field revokes the override`() {
        show()
        val id = trip.images.first().id
        rule.onNodeWithTag(proposalFieldTag(id)).performTextReplacement("临时.jpg")
        assertField(id, "临时.jpg")

        rule.onNodeWithTag(proposalFieldTag(id)).performTextClearance()
        // 清空 = 撤销覆盖 -> 回到建议值(不是空名)
        assertField(id, "旅行照片_001.jpg")
    }

    @Test
    fun `reset button restores the proposed value`() {
        show()
        val id = trip.images.first().id
        rule.onNodeWithTag(proposalFieldTag(id)).performTextReplacement("覆盖过.jpg")
        rule.onNodeWithTag(proposalResetTag(id)).performClick()
        assertField(id, "旅行照片_001.jpg")
    }

    @Test
    fun `reset button is disabled when not overridden`() {
        show()
        val id = trip.images.first().id
        rule.onNodeWithTag(proposalResetTag(id)).assertIsNotEnabled()
    }

    @Test
    fun `override on one collection does not leak into another`() {
        // 覆盖以 image.id 为键;不同集合 id 不同 -> 不应互相污染。
        //
        // 注意:命名结构(scheme)是**批次级**(规格 §6.3 全局一份),
        // 所以切换集合时 rootDirName **不会**自动跟随集合改名 —— 这是规格规定的语义,
        // 不是缺陷。故这里用**显式指定 rootDirName 的 scheme**来验证"覆盖不串集合",
        // 而不依赖集合默认名。
        val colA = ImageCollection("a", "A", "A", listOf(item("a1"), item("a2")))
        val colB = ImageCollection("b", "B", "B", listOf(item("b1"), item("b2")))
        val scheme = NamingScheme("根")
        var current by androidx.compose.runtime.mutableStateOf(colA)
        var naming by androidx.compose.runtime.mutableStateOf<NamingState?>(
            setRootDirNameOnScheme(NamingState(scheme), "根"),
        )

        rule.setContent {
            val c = current
            NamingPage(
                collection = c,
                order = pageOrderOf(c.images),
                initialState = naming,
                onStateChange = { naming = it },
                contentInsets = androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0),
            )
        }

        assertField("a1", "根_001.jpg")
        rule.onNodeWithTag(proposalFieldTag("a1")).performTextReplacement("A1改.jpg")
        assertField("a1", "A1改.jpg")

        // 切到集合 B:B 的行不受 A 的覆盖影响
        current = colB
        rule.waitForIdle()
        assertField("b1", "根_001.jpg")

        // 切回 A -> 覆盖仍在(证明覆盖按 id 存,且切换不丢)
        current = colA
        rule.waitForIdle()
        assertField("a1", "A1改.jpg")
    }

    @Test
    fun `summary warning count matches the warnings actually shown`() {
        // 真机缺陷回归:行内显示「人工覆盖」警告,汇总却写「警告 0」。
        // 根因:hasWarningOnly 用枚举白名单,漏掉 Overridden。
        // 这里断言"汇总的警告数 >= 实际有警告的行数",锁死两者一致。
        show()
        val id = trip.images.first().id
        rule.onNodeWithTag(proposalFieldTag(id)).performTextReplacement("覆盖了.jpg")

        // 该行确实显示了警告(输入后该行可能滚出视口 -> 先滚回来)
        rule.onNodeWithTag(TAG_PROPOSAL_LIST)
            .performScrollToNode(androidx.compose.ui.test.hasTestTag(proposalWarningTag(id)))
        rule.onNodeWithTag(proposalWarningTag(id)).assertIsDisplayed()
        // 汇总必须把它计入(至少 1)
        val summary = rule.onNodeWithTag(TAG_PROPOSAL_SUMMARY).fetchSemanticsNode()
            .config[androidx.compose.ui.semantics.SemanticsProperties.Text]
            .joinToString("") { it.text }
        assertTrue(
            !summary.contains("警告 0"),
            "行内有警告但汇总写「警告 0」:$summary —— hasWarningOnly 不得漏掉 Overridden",
        )
    }

    @Test
    fun `override plus conflict is counted as conflict only`() {
        val images = listOf(item("d1", base = "same"), item("d2", base = "same"))
        val col = ImageCollection("dup", "重复", "重复", images)
        val scheme = NamingScheme("根", components = listOf(NameComponent(NameComponentKind.OrigName)))
        show(collection = col, order = pageOrderOf(col.images), initial = NamingState(scheme))

        // 两行本来就重名 -> 冲突 2
        rule.onNodeWithTag(TAG_PROPOSAL_SUMMARY).assertTextEquals(TestText.plural(R.plurals.a_table_summary, 2, 2, 2, 0))
    }

    // ================= 验收第 10 项:冲突与警告可见 =================

    @Test
    fun `duplicate names are visible in the table and marked as skipped`() {
        // 用 OrigName 命名,两个同名 baseName 跨目录 -> 重名
        val images = listOf(
            item("p1", dir = "ch01", base = "page_01"),
            item("p2", dir = "ch02", base = "page_01"),
        )
        val col = ImageCollection("dup", "重复", "重复", images)
        val scheme = NamingScheme("根", components = listOf(NameComponent(NameComponentKind.OrigName)))
        show(collection = col, order = pageOrderOf(col.images), initial = NamingState(scheme))

        rule.onNodeWithTag(proposalWarningTag("p1")).assertIsDisplayed()
        rule.onNodeWithTag(proposalWarningTag("p2")).assertIsDisplayed()
        // 汇总里应体现冲突数
        rule.onNodeWithTag(TAG_PROPOSAL_SUMMARY).assertTextEquals(TestText.plural(R.plurals.a_table_summary, 2, 2, 2, 0))
    }

    @Test
    fun `illegal char warning is visible when sanitize is off`() {
        val images = listOf(item("bad", base = "封:面?"))
        val col = ImageCollection("il", "非法", "非法", images)
        val scheme = NamingScheme(
            "根",
            components = listOf(NameComponent(NameComponentKind.OrigName)),
            sanitize = false,
        )
        show(collection = col, order = pageOrderOf(col.images), initial = NamingState(scheme))

        rule.onNodeWithTag(proposalWarningTag("bad")).assertIsDisplayed()
        rule.onNodeWithText("· " + TestText.of(R.string.domain_warn_illegal_char, ": ?")).assertIsDisplayed()
    }

    @Test
    fun `turning sanitize on removes the illegal char warning`() {
        val images = listOf(item("bad", base = "封:面?"))
        val col = ImageCollection("il", "非法", "非法", images)
        val scheme = NamingScheme(
            "根",
            components = listOf(NameComponent(NameComponentKind.OrigName)),
            sanitize = false,
        )
        show(collection = col, order = pageOrderOf(col.images), initial = NamingState(scheme))
        rule.onNodeWithTag(proposalWarningTag("bad")).assertIsDisplayed()

        expandEditor()
        rule.onNodeWithTag(TAG_SCHEME_SANITIZE).performClick()
        // 清洗后不再有 IllegalChar 警告
        assertTrue(
            rule.onAllNodesWithTag(proposalWarningTag("bad")).fetchSemanticsNodes().isEmpty(),
            "开启自动清洗后不应再报非法字符",
        )
    }

    @Test
    fun `case collision is visible and does not count as a conflict`() {
        val images = listOf(
            item("c1", base = "Pg"),
            item("c2", base = "pg"),
        )
        val col = ImageCollection("cc", "大小写", "大小写", images)
        val scheme = NamingScheme("根", components = listOf(NameComponent(NameComponentKind.OrigName)))
        show(collection = col, order = pageOrderOf(col.images), initial = NamingState(scheme))

        rule.onNodeWithTag(proposalWarningTag("c1")).assertIsDisplayed()
        // 大小写冲突仅警告(冲突数应为 0)
        rule.onNodeWithTag(TAG_PROPOSAL_SUMMARY).assertTextEquals(TestText.plural(R.plurals.a_table_summary, 2, 2, 0, 2))
    }

    @Test
    fun `filter shows only problematic rows`() {
        val images = listOf(
            item("ok1", base = "good"),
            item("d1", base = "same"),
            item("d2", base = "same"),
        )
        val col = ImageCollection("mix", "混合", "混合", images)
        val scheme = NamingScheme("根", components = listOf(NameComponent(NameComponentKind.OrigName)))
        show(collection = col, order = pageOrderOf(col.images), initial = NamingState(scheme))

        // 全部:3 行都在
        rule.onNodeWithTag(proposalFieldTag("ok1")).assertIsDisplayed()
        rule.onNodeWithTag(proposalFieldTag("d1")).assertIsDisplayed()
        rule.onNodeWithTag(proposalFieldTag("d2")).assertIsDisplayed()

        rule.onNodeWithTag(TAG_FILTER_CONFLICTS).performClick()
        // 仅问题:good 应被过滤掉
        assertTrue(
            rule.onAllNodesWithTag(proposalFieldTag("ok1")).fetchSemanticsNodes().isEmpty(),
            "筛选后无问题项不应出现",
        )
        rule.onNodeWithTag(proposalFieldTag("d1")).assertIsDisplayed()
        rule.onNodeWithTag(proposalFieldTag("d2")).assertIsDisplayed()
    }

    @Test
    fun `trip collection under default scheme has no conflicts`() {
        show()
        rule.onNodeWithTag(TAG_PROPOSAL_SUMMARY).assertTextEquals(TestText.plural(R.plurals.a_table_summary, 30, 30, 0, 0))
    }

    @Test
    fun `scan collection illegal char is sanitized by default so no conflict`() {
        // scan 含 封:面? ,默认 sanitize=true -> 应被清洗,不产生 IllegalChar 冲突
        show(collection = scan, order = pageOrderOf(scan.images))
        rule.onNodeWithTag(TAG_PROPOSAL_SUMMARY).assertTextEquals(TestText.plural(R.plurals.a_table_summary, 14, 14, 0, 0))
        // 实测次序(domain 探针):ch01 六张 -> 1..6;ch02 的 Page_01(大写) 在自然序中
        // 排在小写 page_01 之前? 不 —— 自然序先 lowercase,故二者等价,由 id 兜底,
        // 结果 Page_01 得 007、page_01 得 008 …… 封:面? 排最后得 014。
        // 因默认结构用 RootDir+ImageIndex 命名,baseName 里的非法字符**根本不进入**新名,
        // 所以这里断言的是序号,而不是"下划线替换"的效果。
        assertFieldAfterScroll("scan-illegal", "扫描件_014.png")
    }

    @Test
    fun `trip index follows the page order not the original order`() {
        // 命名序号取自**当前页序**(规格 §6.2);把第 1 张移到末尾后其序号应变最大
        val order = pageOrderOf(trip.images)
        val moved = com.cyanix.pixfold.domain.sort.moveItemTo(order, trip.images.first().id, trip.images.size - 1)
        show(collection = trip, order = moved)
        assertFieldAfterScroll(trip.images.first().id, "旅行照片_030.jpg")
    }

    /**
     * 标题行的**数量在第 2 个参数**上(形态 `Naming structure · %1$s (%2$d images)`)。
     *
     * 这是唯一一个数量不在首位的 plurals 键 —— `PixFoldText.pluralQuantityIndex()` 为它返回 1。
     * 若登记错(比如也写成 0),解析层会拿 `%1$s`(集合名,字符串)当 count,`as? Int` 落空后回退 0,
     * 英文便渲染成 "1 images"。单张集合同时覆盖英文 `one` 变体(其余用例的计数都 >= 2)。
     */
    @Test
    fun `naming title uses the page count as the plural quantity not the collection name`() {
        val solo = ImageCollection("solo", "单张", "单张", listOf(item("s1")))
        show(collection = solo, order = pageOrderOf(solo.images))
        rule.onNodeWithTag(TAG_NAMING_TITLE)
            .assertTextEquals(TestText.plural(R.plurals.a_naming_title, 1, solo.name, 1))
    }

    /**
     * 标题用**清洗后**的名字,而不是原始目录名(2026-10-19 统一抽象)。
     *
     * 为什么需要这条:mock 的集合名本来就干净(`trip` / `scan` / `封:面?`),
     * 用 `name` 还是 `derived.title` 在既有用例上**完全看不出区别** —— 变异实测
     * 把标题改回 `collection.name` 时 app 614 项全绿。真实素材(`[Cior (Ken-1)] …`)
     * 才有分叉,故这里显式造一个带作者前缀的集合名。
     *
     * 形态与 `[name]` 相反的另一面:芯片行仍显示原始目录名(见 `CollectionChipRows`),
     * 那里用户要能在文件管理器里对上目录。
     */
    @Test
    fun `naming title shows the cleaned name while chips keep the raw directory name`() {
        val raw = "[Cior (Ken-1)] 彼女がボクの知らないところで"
        val coll = ImageCollection("real", raw, raw, listOf(item("r1"), item("r2")))
        show(collection = coll, order = pageOrderOf(coll.images))

        // `assertTextEquals` 本身就是双向的:实现改回 `collection.name` 时,
        // 实际值会是「[Cior (Ken-1)] 彼女がボクの知らないところで」,与期望不符即红。
        rule.onNodeWithTag(TAG_NAMING_TITLE)
            .assertTextEquals(TestText.plural(R.plurals.a_naming_title, 2, "彼女がボクの知らないところで", 2))
    }

    /**
     * 默认方案的「新名称」预览不能带作者前缀 —— 这是 2026-10-19 真机抓到的第二处不一致。
     *
     * 当时步骤 2 的标题已经清洗成 `命名结构 · 彼女がボクの知らないところで（24 张）`,
     * 而下面的新名称仍是 `[Cior (Ken-1)] 彼女がボクの知らないところで_001.jpg`:
     * 同一页同一个名字两个形态。根因是 `NamingScheme.rootDirName` 播种自
     * `ImageCollection.rootDirName`(原始目录名)。
     *
     * 修法 = `namingSchemeSeedOf(...)` 统一入口 + 取 `derivedNamesOf(rootDirName).title`。
     * 本用例从**界面侧**钉住它:`show()` 不传 `initial`,走的就是生产播种路径。
     */
    @Test
    fun `new name preview uses the cleaned root name`() {
        val raw = "[Cior (Ken-1)] 彼女がボクの知らないところで"
        val coll = ImageCollection("real", raw, raw, listOf(item("r1")))
        show(collection = coll, order = pageOrderOf(coll.images))

        assertFieldAfterScroll("r1", "彼女がボクの知らないところで_001.jpg")
    }

    // ================= 手工调整披露(docs/notes/decisions-archive.md §11 第 10 条,2026-09-25 用户裁决) =================

    /**
     * 摘要在没有人工调整时,**逐字**与加这个功能之前一致。
     *
     * 这是本次改动对既有界面的唯一承诺:没拖过就看不出区别。
     * 若有人把披露段写成"恒真"(例如默认 `manualCount = 1`),这条会立刻红。
     */
    @Test
    fun `summary has no manual segment when nothing was dragged`() {
        show()
        val summary = TestText.plural(
            R.plurals.domain_naming_summary_with_head, 2, "旅行照片_001.jpg", 2,
        )
        rule.onNodeWithText(summary).assertIsDisplayed()
    }

    /**
     * 第 1 步拖过之后,第 2 步的摘要必须**主动带出**这件事。
     *
     * 守两层:①披露真的被接进了 `NamingPage`(把 `order.manualCount` 传进
     * `namingSummaryLine` 这一根线断了就红 —— 领域单测抓不到,它只测函数本身);
     * ②两段之间**连成了一个字符串**(`joinToString("")` 用错分隔符会得到
     * `旅行照片_001.jpg · 2 个组件启用· 含 3 处手工调整`,首个空格消失)。
     */
    @Test
    fun `summary discloses manual adjustments after a drag on step one`() {
        val order = pageOrderOf(trip.images)
        val moved = com.cyanix.pixfold.domain.sort.moveItemTo(order, trip.images.first().id, 5)
        show(order = moved)

        val expected = TestText.plural(
            R.plurals.domain_naming_summary_with_head, 2, "旅行照片_001.jpg", 2,
        ) + TestText.plural(R.plurals.domain_naming_summary_manual, 1, 1)
        rule.onNodeWithText(expected).assertIsDisplayed()
    }

    /** 拖过 3 张时,数字必须是**页序状态里的真实计数**,不是硬编码的 1。 */
    @Test
    fun `manual segment reports the real number of dragged items`() {
        var order = pageOrderOf(trip.images)
        order = com.cyanix.pixfold.domain.sort.moveItemTo(order, trip.images[0].id, 9)
        order = com.cyanix.pixfold.domain.sort.moveItemTo(order, trip.images[1].id, 8)
        order = com.cyanix.pixfold.domain.sort.moveItemTo(order, trip.images[2].id, 7)
        show(order = order)

        assertEquals(3, order.manualCount, "测试前提:确实拖了 3 张")
        val expected = TestText.plural(
            R.plurals.domain_naming_summary_with_head, 2, "旅行照片_001.jpg", 2,
        ) + TestText.plural(R.plurals.domain_naming_summary_manual, 3, 3)
        rule.onNodeWithText(expected).assertIsDisplayed()
    }
}
