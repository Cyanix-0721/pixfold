package com.cyanix.pixfold.domain.organize

import com.cyanix.pixfold.domain.model.ImageCollection
import com.cyanix.pixfold.domain.model.SortField
import com.cyanix.pixfold.domain.model.SortKey
import com.cyanix.pixfold.domain.model.SortRule
import com.cyanix.pixfold.domain.model.SourceItem
import com.cyanix.pixfold.domain.sort.moveItemTo
import com.cyanix.pixfold.domain.sort.pageOrderOf
import com.cyanix.pixfold.domain.sort.togglePin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 图钉（固定层）在**批量改排序规则**时是否还在 —— 2026-12-05 真机反馈「图钉似乎没什么用」。
 *
 * 规格 §5.3：三层正交 —— 自动规则层 / 人工顺序层（applyRule 清空）/ **固定层（applyRule 保留）**。
 * 也就是说，钉住某张图后改排序规则，这张图必须**还在原位**；否则图钉就是个纯装饰，
 * 用户钉了等于没钉。
 *
 * 这条守的是**非独立（批次默认）集合**那一支：`applyRuleToCollection` 里对非独立集合
 * 走的是 `applyRule(pageOrderOf(col.images, nextBatch), nextBatch)` —— `pageOrderOf`
 * 新建的状态 `pinnedIds` 是空集，于是新规则一应用，图钉就整批蒸发。
 */
class PinnedSurvivesBatchRuleTest {

    private fun img(id: String, coll: String, base: String) = SourceItem(
        id = id, collectionId = coll, dir = "", baseName = base, ext = "jpg",
        sizeBytes = 1, modifiedEpochMillis = 0, createdEpochMillis = 0, seed = 1,
    )

    private fun collections(): List<ImageCollection> = listOf(
        ImageCollection("c1", "集合1", "集合1", listOf(img("a10", "c1", "p10"), img("a2", "c1", "p2"))),
        ImageCollection("c2", "集合2", "集合2", listOf(img("b10", "c2", "p10"), img("b2", "c2", "p2"))),
    )

    private val nameAsc = SortRule(listOf(SortKey(SortField.NaturalName, true)))
    private val nameDesc = SortRule(listOf(SortKey(SortField.NaturalName, false)))

    @Test
    fun `批量改排序规则后，钉住的图仍固定在原位、图钉标记仍在`() {
        val s0 = organizeStateOf(collections())
        // c1 默认自然序是 [a2, a10]；把 a10 拖到首位并钉住。
        val c1 = s0.orders.getValue("c1")
        assertEquals(listOf("a2", "a10"), c1.order.map { it.id }, "前置：默认自然序")
        val moved = moveItemTo(c1, "a10", 0)
        val pinned = togglePin(moved, "a10")
        assertTrue(pinned.isPinned("a10"), "前置：a10 已钉")
        val s1 = updatePageOrder(s0, "c1", pinned)

        // 改**批次**规则（作用于所有非独立集合，含 c1）—— 不是「本组独立」。
        val s2 = applyRuleToCollection(s1, "c1", nameDesc)

        assertTrue(
            s2.orders.getValue("c1").isPinned("a10"),
            "批量改规则后 a10 的图钉标记必须保留（规格 §5.3 固定层跨规则存活）",
        )
        assertEquals(
            listOf("a10", "a2"),
            s2.orders.getValue("c1").order.map { it.id },
            "a10 钉在首位，改规则后必须仍在首位",
        )
    }
}
