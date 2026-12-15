package com.cyanix.pixfold.domain.comic

import com.cyanix.pixfold.domain.model.ComicVolume

/**
 * 读「已打包 CBZ 卷的图片张数」—— 平台端口（2026-12-16）。
 *
 * 为什么要单独一个端口：已打包卷的 pages 为空（没有散图可数），张数要从 .cbz 的
 * **中央目录**里数出来 —— 不是解压整包（4.7 GiB 的包也不能读一遍）。
 *
 * 返回 `null` = 读不到（包坏了 / 不是 zip / provider 打不开）⇒ 调用方保持「未探到」，
 * **不要**塞 0 —— 「不知道」与「0 张」是两件事。
 */
fun interface PackedPageCountProbe {
    fun pageCountOf(volume: ComicVolume): Int?
}

/**
 * 把 [PackedPageCountProbe] 读到的张数填进 [ComicVolume.packedPageCount]。
 *
 * 只对「没有散图的卷」问（`pages.isEmpty()`）—— 散图卷的张数已由 pageOrder 得出。
 */
fun applyPackedPageCounts(
    volumes: List<ComicVolume>,
    probe: PackedPageCountProbe,
): List<ComicVolume> = volumes.map { volume ->
    if (volume.packedPageCount != null || volume.pages.isNotEmpty()) return@map volume
    val count = probe.pageCountOf(volume) ?: return@map volume
    volume.copy(packedPageCount = count)
}