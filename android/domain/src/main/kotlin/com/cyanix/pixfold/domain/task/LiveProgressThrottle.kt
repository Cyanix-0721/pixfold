package com.cyanix.pixfold.domain.task

/**
 * 单卷打包内部的两阶段枚举（#r10-4）。
 */
enum class PackStepStage {
    Checking,
    Writing,
}

/**
 * 将「已完成项数 + 当前项内部步骤进度」合成为连续的 `0f..1f` 比例。
 *
 * 供前台服务 Live Update 胶囊与进度条使用：单卷千页任务在整卷完成前也能平滑推进百分比，
 * 避免胶囊长期停在 `0%`。
 */
fun computeContinuousFraction(
    processedItems: Int,
    totalItems: Int,
    currentStepDone: Int?,
    currentStepTotal: Int?,
): Float {
    val t = totalItems.coerceAtLeast(0)
    if (t == 0) return 1f
    val base = processedItems.coerceIn(0, t).toFloat()
    val stepFraction = if (currentStepDone != null && currentStepTotal != null && currentStepTotal > 0) {
        (currentStepDone.toFloat() / currentStepTotal.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    return ((base + stepFraction) / t.toFloat()).coerceIn(0f, 1f)
}

/**
 * 将单卷「检查页 + 写入页」合成为单调递增的 `0f..1f` 比例（#r10-4）：
 * - [PackStepStage.Checking] 映射到 `[0, checkingWeight]`（默认 `0%..30%`）；
 * - [PackStepStage.Writing] 映射到 `[checkingWeight, 1]`（默认 `30%..100%`）；
 * 避免检查结束切写入时百分比从 `90%` 回落到 `9%`。
 */
fun computeTwoPhaseVolumeFraction(
    processedItems: Int,
    totalItems: Int,
    stage: PackStepStage,
    stepDone: Int,
    stepTotal: Int,
    checkingWeight: Float = 0.30f,
): Float {
    val t = totalItems.coerceAtLeast(0)
    if (t == 0) return 1f
    val w = checkingWeight.coerceIn(0.05f, 0.95f)
    val ratio = if (stepTotal > 0) {
        (stepDone.toFloat() / stepTotal.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    val volumeFraction = when (stage) {
        PackStepStage.Checking -> w * ratio
        PackStepStage.Writing -> w + (1f - w) * ratio
    }
    val base = processedItems.coerceIn(0, t).toFloat()
    return ((base + volumeFraction) / t.toFloat()).coerceIn(0f, 1f)
}

/**
 * 判断一次连续进度更新是否需要刷新系统 Live Update 通知。
 *
 * 触发判据：
 * 1. 首次刷新（`lastFraction == null`）；
 * 2. 达到完成态（`nextFraction >= 1f && lastFraction < 1f`）；
 * 3. 进度发生回退/重置（`nextFraction < lastFraction`）；
 * 4. 增量达到 [minDeltaFraction]（默认 `2%`）；
 * 5. 距上次刷新达到 [minIntervalMillis]（默认 `250ms`）。
 */
fun shouldEmitLiveNotification(
    lastFraction: Float?,
    nextFraction: Float,
    lastEmitAtMillis: Long,
    nowMillis: Long,
    minIntervalMillis: Long = 250L,
    minDeltaFraction: Float = 0.02f,
): Boolean {
    if (lastFraction == null) return true
    if (nextFraction >= 1f && lastFraction < 1f) return true
    if (nextFraction < lastFraction) return true
    if (nextFraction - lastFraction >= minDeltaFraction) return true
    return nowMillis - lastEmitAtMillis >= minIntervalMillis
}

/**
 * 通知大字标题的按显示宽度加权中间省略：全角/中日韩字符计 `2`、半角字符计 `1`，
 * 避免全角书名在单行标题内挤掉末尾的卷号或 `.cbz` 扩展名。
 */
fun abbreviateNotificationFileName(raw: String, maxWidth: Int = 26): String {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return ""
    val limit = maxWidth.coerceAtLeast(10)
    var totalWidth = 0
    for (ch in trimmed) {
        totalWidth += charDisplayWidth(ch)
    }
    if (totalWidth <= limit) return trimmed

    val tailBudget = minOf(8, limit / 3).coerceAtLeast(4)
    val tailBuilder = StringBuilder()
    var tailWidth = 0
    for (i in trimmed.lastIndex downTo 0) {
        val ch = trimmed[i]
        val w = charDisplayWidth(ch)
        if (tailWidth + w > tailBudget && tailBuilder.isNotEmpty()) break
        tailBuilder.append(ch)
        tailWidth += w
    }
    val tail = tailBuilder.reverse().toString().trimStart()
    var actualTailWidth = 0
    for (ch in tail) {
        actualTailWidth += charDisplayWidth(ch)
    }

    val headBudget = (limit - actualTailWidth - 1).coerceAtLeast(2)
    val headBuilder = StringBuilder()
    var headWidth = 0
    for (ch in trimmed) {
        val w = charDisplayWidth(ch)
        if (headWidth + w > headBudget && headBuilder.isNotEmpty()) break
        headBuilder.append(ch)
        headWidth += w
    }
    val head = headBuilder.toString().trimEnd()
    return "$head…$tail"
}

private fun charDisplayWidth(ch: Char): Int {
    val code = ch.code
    val isWide = code in 0x1100..0x115F ||
        code in 0x2E80..0x303E ||
        code in 0x3041..0x33FF ||
        code in 0x3400..0x4DBF ||
        code in 0x4E00..0xA4CF ||
        code in 0xAC00..0xD7A3 ||
        code in 0xF900..0xFAFF ||
        code in 0xFE10..0xFE19 ||
        code in 0xFE30..0xFE6F ||
        code in 0xFF01..0xFF60 ||
        code in 0xFFE0..0xFFE6
    return if (isWide) 2 else 1
}

/**
 * 将「已完成项数」转换为面向用户展示的 1-based 当前项序号（空批返回 `0`）。
 */
fun currentVolumeIndexOneBased(doneVolumes: Int, totalVolumes: Int): Int {
    val total = totalVolumes.coerceAtLeast(0)
    if (total == 0) return 0
    return (doneVolumes.coerceAtLeast(0) + 1).coerceIn(1, total)
}
