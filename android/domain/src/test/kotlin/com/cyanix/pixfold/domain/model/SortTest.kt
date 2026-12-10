package com.cyanix.pixfold.domain.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/**
 * 排序规则的构造约束(规格 §5.1:1–4 级)。
 *
 * `SortRule` 的两条 `require` 此前**没有任何 `assertFailsWith` 断言**
 * (领域测试里的 `assertFailsWith` 只出现在 `pack/`、`plan/` 几个文件),
 * `MAX_LEVELS` 的引用计数是 0 —— 于是"把上限放宽到 5 级"与
 * "把非空判定改成恒真"两个变异体都存活了。这里把边界两侧都钉住。
 */
class SortTest {

    private fun key(field: SortField = SortField.NaturalName) = SortKey(field, true)

    @Test
    fun `a rule needs at least one level`() {
        // 空规则会让排序退化成"没有依据",UI 的下拉也不允许清空最后一级
        assertFailsWith<IllegalArgumentException>("空排序规则必须被拒绝") {
            SortRule(emptyList())
        }
        assertEquals(1, SortRule(listOf(key())).keys.size)
    }

    @Test
    fun `a rule accepts any number of levels`() {
        // 2026-12-10 用户裁决：取消 4 级硬上限，改为不限（软上限，至少 1 级）。
        assertEquals(6, SortRule(List(6) { key() }).keys.size, "6 级必须被接受")
        assertEquals(20, SortRule(List(20) { key() }).keys.size, "20 级也必须被接受")
    }

    @Test
    fun `each level keeps its own field and direction`() {
        val rule = SortRule(
            listOf(
                SortKey(SortField.DirName, true),
                SortKey(SortField.NaturalName, false),
            ),
        )
        assertEquals(SortField.DirName, rule.keys[0].field)
        assertEquals(true, rule.keys[0].ascending)
        assertEquals(SortField.NaturalName, rule.keys[1].field)
        assertEquals(false, rule.keys[1].ascending, "每级各有各的方向,不得互相串")
    }

    @Test
    fun `the default rule is dir ascending then natural name ascending`() {
        // 默认规则的级序与方向是"打开工作区就能看到的顺序",属于可见行为
        assertEquals(
            listOf(
                SortKey(SortField.DirName, true),
                SortKey(SortField.NaturalName, true),
            ),
            defaultRule().keys,
        )
    }
}
