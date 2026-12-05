package com.cyanix.pixfold.ui.components

import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation3.ui.LocalNavAnimatedContentScope

/**
 * 可复用的「共享元素」修饰符(2026-12-05):让两端(如缩略图 ↔ 全屏大图)以同一 [key]
 * 在导航切换时做 hero 缩放过渡。封装 Compose 官方 `SharedTransitionLayout` 所需的
 * scope 获取与 opt-in,调用方只需挂 `.pixFoldSharedElement("key")`。
 *
 * 前提:调用处处于 `SharedTransitionLayout { NavDisplay(...) }` 之内,并把
 * `SharedTransitionLayout` 的 receiver([sharedScope])传下来;Nav3 通过
 * `LocalNavAnimatedContentScope` 提供 AnimatedContentScope。缺任一则退化为无操作。
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.pixFoldSharedElement(
    sharedScope: SharedTransitionScope,
    key: Any,
): Modifier {
    val anim = LocalNavAnimatedContentScope.current ?: return this
    return with(sharedScope) {
        this@pixFoldSharedElement.sharedElement(
            sharedContentState = rememberSharedContentState(key = key),
            animatedVisibilityScope = anim,
        )
    }
}
