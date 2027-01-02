package com.cyanix.pixfold.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.cyanix.pixfold.R

const val TAG_SCROLL_TO_TOP = "scroll-to-top"

/**
 * "回到顶部"按钮(W2,用户 2026-09-17 提出)。
 *
 * 需求:网格或列表**产生下滑**时,在**底部右下角**实时显示;回到顶部后隐藏。
 *
 * 位置取**右下角**而非底部正中:拇指易达,且避开底部系统手势条与页面主操作。
 * 箭头使用官方 Material Symbols Rounded 矢量资源 `ic_arrow_upward`（零三方依赖）。
 *
 * 由调用方决定可见性(用滚动状态判断),本组件只负责外观与点击;
 * [visible] 入场采用 M3E 轻弹性缩放淡入，退场采用利落的 120ms 缩放淡出。
 */
@Composable
fun ScrollToTopButton(
    visible: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier) {
        // `stringResource` 不能在 `semantics {}` 内调用,提到组件顶层取出。
        val scrollToTopCd = stringResource(R.string.common_scroll_to_top)
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(tween(150)) + scaleIn(
                initialScale = 0.82f,
                animationSpec = spring(
                    dampingRatio = 0.72f,
                    stiffness = Spring.StiffnessMedium,
                ),
            ),
            exit = fadeOut(tween(120)) + scaleOut(
                targetScale = 0.82f,
                animationSpec = tween(120),
            ),
        ) {
            FilledTonalIconButton(
                onClick = onClick,
                shapes = IconButtonDefaults.shapes(),
                modifier = Modifier
                    .padding(16.dp)
                    .size(48.dp) // M3 触控下限
                    .testTag(TAG_SCROLL_TO_TOP)
                    .semantics { contentDescription = scrollToTopCd },
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                ),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_arrow_upward),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}
