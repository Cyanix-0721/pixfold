package com.cyanix.pixfold.domain.model

import com.cyanix.pixfold.domain.text.TextKey

/**
 * 排序键。
 *
 * 枚举声明顺序 = UI 下拉顺序(HANDBOOK §4 排序键定位,2026-09-10 用户定序),不得重排。
 *
 * [textKey] 指向 app 侧资源表的键 —— 领域层不持有译文,故语言不会在建计划时被冻住。
 */
enum class SortField(val textKey: TextKey) {
    NaturalName(TextKey.SortNaturalName),
    FileName(TextKey.SortFileName),
    DirName(TextKey.SortDirName),
    Modified(TextKey.SortModified),
    Created(TextKey.SortCreated),
    Size(TextKey.SortSize),
}

data class SortKey(val field: SortField, val ascending: Boolean)

/**
 * keys.size 必须 >= 1（至少 1 级）。级数**不设硬上限**（2026-12-10 用户裁决「不限，软上限」）。
 *
 * 实际受可用排序字段数自然约束：可用的排序键只有 6 个，多到超过 6 级也无新字段可用。
 *
 * `require` 的消息是**开发者诊断**(面向日志与堆栈),不是用户可见文案,故保持中文常量。
 */
data class SortRule(val keys: List<SortKey>) {
    init {
        require(keys.isNotEmpty()) { "排序规则至少需要 1 级" }
    }
}

fun defaultRule(): SortRule = SortRule(
    listOf(SortKey(SortField.DirName, true), SortKey(SortField.NaturalName, true)),
)
