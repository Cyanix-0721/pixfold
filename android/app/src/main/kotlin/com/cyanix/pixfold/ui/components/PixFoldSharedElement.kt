package com.cyanix.pixfold.ui.components

import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.EnterTransition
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

/**
 * 可复用的「共享容器边界」修饰符(2026-12-05):与 [pixFoldSharedElement] 类似,但用于
 * **两端内容不同**的容器变换(如首页卡片 ↔ 整页工作流),靠 Compose `sharedBounds`
 * 在两态之间做展开/收回。两端挂同一 [key]。
 *
 * `resizeMode = RemeasureToBounds`:容器从卡片↔整页变换时**按目标约束重新测量内容**,
 * 而不是把内容按 `FillBounds` 拉伸填满目标 bounds —— 后者会把文字横向拉宽(用户
 * 2026-11-15 明确禁止)。
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.pixFoldSharedBounds(
    sharedScope: SharedTransitionScope,
    key: Any,
): Modifier {
    val anim = LocalNavAnimatedContentScope.current ?: return this
    return with(sharedScope) {
        this@pixFoldSharedBounds.sharedBounds(
            sharedContentState = rememberSharedContentState(key = key),
            animatedVisibilityScope = anim,
            // 进入方向不再叠加 shared 内容自身的 fadeIn —— 外层 pushTransition 的
            // fadeIn 已负责整页淡入,这里再 fade 一次等于同一段透明度跑两层,徒增合成成本。
            // 退出方向保留默认 fadeOut(返回时提供淡出)。
            enter = EnterTransition.None,
            resizeMode = SharedTransitionScope.ResizeMode.RemeasureToBounds,
        )
    }
}
