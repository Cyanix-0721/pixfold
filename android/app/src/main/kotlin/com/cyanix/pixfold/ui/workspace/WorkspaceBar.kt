package com.cyanix.pixfold.ui.workspace

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cyanix.pixfold.R
import com.cyanix.pixfold.ui.theme.pixFoldSurfaceBorder

/** 工作区状态条的根节点。 */
const val TAG_WORKSPACE_BAR = "workspace-bar"

/** 条上的动作按钮（选择 / 切换工作区）。 */
const val TAG_WORKSPACE_ACTION = "workspace-action"

/** 扫描中（[WorkspaceState.Loading]）前置 M3E 加载指示器。 */
const val TAG_WORKSPACE_LOADING = "workspace-loading"

/**
 * 工作区状态条（D2a）—— 常驻在工作流 A 的页签行**上方**，以及首页两张大卡**下方**的从属紧凑条。
 *
 * ## 为什么长在这里，而不是首页加第三张卡
 *
 * HANDBOOK §4「工作区选取与入口分层」（2026-10-15 用户裁决）把三条渠道分了三层落点：
 * 应用内选目录 → **工作流内部**；外部分享 → Activity 级入口；恢复上次授权 → 首页**从属层**。
 * 理由原文是「Workspace 是**范围**，两个工作流是**任务**，层级不同」，摆成三张等权卡会误导用户。
 *
 * 所以这里**不是**第 4 个步骤页签（那会打破 3 步线性流程，并牵动 `organizeStepIndex()` /
 * `goToOrganizeStep()` / `popWorkflowStep()` 与 ~30 条导航测试）；它是一行**从属紧凑胶囊**，
 * 视觉体量明显小于首页两张大卡。
 *
 * ## 状态到文案的映射
 *
 * | 状态 | 左侧文字 | 右侧按钮 |
 * | --- | --- | --- |
 * | [WorkspaceState.None] | 未选择工作区 | 选择文件夹 |
 * | [WorkspaceState.Loading] | 正在扫描文件夹… | （无，扫描中不给动作，左侧显示 M3E [LoadingIndicator]） |
 * | [WorkspaceState.Ready] | 当前工作区：{名字} + 目录/图片计数摘要 | 切换工作区（打开列表） |
 * | [WorkspaceState.Denied] | 授权已失效，请重新选择 | 选择文件夹 |
 * | [WorkspaceState.Failed] | 无法读取该文件夹 | 选择文件夹 |
 *
 * **无授权时也显示「未选择工作区」而不是整条隐藏**：用户需要知道当前没有可用目录，
 * 而不是面对一个说不清为什么空着的界面。文案见 `workspace_demo_note`。
 *
 * 状态由调用方持有（本组件无状态），符合本项目「本地状态权威 + 初值取自上层 +
 * 每次变更上报」的约定。
 *
 * @param state 当前工作区状态。
 * @param onPick 用户要求选择/更换目录。**非 Ready 状态共用这一个回调** ——
 *   重选在 SAF 层面是同一个动作（再走一次 `ACTION_OPEN_DOCUMENT_TREE`），
 *   拆成两个回调只会让调用方多写一个无意义的转接。
 * @param onOpenList 用户要求查看已授权的工作区列表。**[WorkspaceState.Ready] 与
 *   [WorkspaceState.Idle] 会接到它** —— 两者都知道当前目录，列表里也有别的记录可选；
 *   其余状态下列表为空或全是失效项，点进去只会让人更困惑，那些状态的整条点击仍走 [onPick]。
 */
@Composable
fun WorkspaceBar(
    state: WorkspaceState,
    onPick: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenList: () -> Unit = {},
    /** 顶 inset（状态栏那格）归这条时由调用方传入；默认 0 = 不吃（如首页用法）。 */
    topInset: WindowInsets = WindowInsets(0, 0, 0, 0),
) {
    // Ready 与 Idle 都知道当前目录，也都该能打开工作区列表；其余态列表为空或
    // 全是失效项，点进去只会让人更困惑，直接给系统选择器 —— 那是它们唯一的出路。
    val rowAction = when (state) {
        is WorkspaceState.Ready, is WorkspaceState.Idle -> onOpenList
        else -> onPick
    }

    // 文案在组合上下文里解析：semantics{} 的 lambda 不是 @Composable。
    val actionLabel: String
    val actionCd: String
    val statusText: String
    val statusCd: String?
    val summaryText: String?
    when (state) {
        WorkspaceState.None -> {
            actionLabel = stringResource(R.string.workspace_pick)
            actionCd = stringResource(R.string.workspace_pick_cd)
            statusText = stringResource(R.string.workspace_demo_note)
            statusCd = null
            summaryText = null
        }
        WorkspaceState.Loading -> {
            actionLabel = ""
            actionCd = ""
            statusText = stringResource(R.string.workspace_loading)
            statusCd = null
            summaryText = null
        }
        is WorkspaceState.Idle -> {
            // 还没扫，但目录名是已知的；展示成和 Ready 一样的「当前工作区」，
            // 别让懒启动看起来像「没选过目录」。
            actionLabel = stringResource(R.string.workspace_button)
            actionCd = stringResource(R.string.workspace_button_cd)
            statusText = stringResource(R.string.workspace_current, state.handle.displayName)
            statusCd = stringResource(R.string.workspace_current_cd, state.handle.displayName)
            summaryText = null
        }
        is WorkspaceState.Ready -> {
            actionLabel = stringResource(R.string.workspace_button)
            actionCd = stringResource(R.string.workspace_button_cd)
            statusText = stringResource(R.string.workspace_current, state.handle.displayName)
            statusCd = stringResource(R.string.workspace_current_cd, state.handle.displayName)
            summaryText = if (state.collections.isEmpty()) {
                stringResource(R.string.workspace_empty)
            } else {
                // 已打包 CBZ 卷（packedCbz ≠ null）不计入「文件夹 / 图片」计数。
                val loose = state.collections.filterNot { it.isPackedCbz }
                val folderCount = loose.size
                val imageCount = loose.sumOf { it.images.size }
                val folders = pluralStringResource(
                    R.plurals.workspace_summary_folders,
                    folderCount,
                    folderCount,
                )
                val images = pluralStringResource(
                    R.plurals.workspace_summary_images,
                    imageCount,
                    imageCount,
                )
                "$folders · $images"
            }
        }
        is WorkspaceState.Denied -> {
            actionLabel = stringResource(R.string.workspace_pick)
            actionCd = stringResource(R.string.workspace_pick_cd)
            // 带上目录名：「哪个目录失效了」对用户是有用信息，否则不知道该重选哪个。
            // 重试过仍失败时换一种措辞 —— 「一次没试就放弃」与「尽力了」是两种信号，
            // 如实告知能避免用户以为应用轻易放弃了（见 D2b 退出条件 ③）。
            val name = state.handle?.takeIf { it.displayName.isNotEmpty() }?.displayName
            statusText = when {
                name == null -> stringResource(R.string.workspace_denied_generic)
                state.autoRetried > 0 -> stringResource(R.string.workspace_denied_retried, name)
                else -> stringResource(R.string.workspace_denied, name)
            }
            statusCd = null
            summaryText = null
        }
        is WorkspaceState.Failed -> {
            actionLabel = stringResource(R.string.workspace_pick)
            actionCd = stringResource(R.string.workspace_pick_cd)
            statusText = stringResource(R.string.workspace_failed)
            statusCd = null
            summaryText = null
        }
    }

    val isError = state is WorkspaceState.Denied || state is WorkspaceState.Failed
    val isActive = state is WorkspaceState.Ready || state is WorkspaceState.Idle
    val shape = MaterialTheme.shapes.large
    val iconBadgeContainer = when {
        isError -> MaterialTheme.colorScheme.errorContainer
        isActive -> MaterialTheme.colorScheme.primaryContainer
        else -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
    }
    val iconBadgeTint = when {
        isError -> MaterialTheme.colorScheme.onErrorContainer
        isActive -> MaterialTheme.colorScheme.onPrimaryContainer
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            // 触控目标 ≥48dp（AGENTS.md §2.7）。Loading 态不渲染右侧按钮，
            // 由本容器自行兜底最小高度，避免退化成单行文本高度。
            .heightIn(min = 48.dp)
            .testTag(TAG_WORKSPACE_BAR)
            .clip(shape)
            .clickable(onClick = rowAction)
            // 必须合并：不合并时读屏把状态文案与整条可点区念成重复节点。
            .semantics(mergeDescendants = true) {},
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = pixFoldSurfaceBorder(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(topInset)
                .padding(start = 12.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (state is WorkspaceState.Loading) {
                WorkspaceLoadingIndicator()
            } else {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(iconBadgeContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_folder_open),
                        contentDescription = null,
                        tint = iconBadgeTint,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    color = if (isError) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    // 长目录名不换行：这一行是**从属信息**，撑高会把页签行推走。
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = if (statusCd != null) {
                        Modifier.semantics { contentDescription = statusCd }
                    } else {
                        Modifier
                    },
                )
                if (summaryText != null) {
                    Text(
                        text = summaryText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            // 扫描中不给按钮：此时再点一次会并发两个扫描，且用户没有可做的决定。
            if (actionLabel.isNotEmpty()) {
                FilledTonalButton(
                    onClick = rowAction,
                    shapes = ButtonDefaults.shapes(),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    modifier = Modifier
                        .testTag(TAG_WORKSPACE_ACTION)
                        .semantics { contentDescription = actionCd },
                ) {
                    Text(
                        text = actionLabel,
                        style = MaterialTheme.typography.labelLargeEmphasized,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun WorkspaceLoadingIndicator() {
    LoadingIndicator(
        modifier = Modifier
            .size(24.dp)
            .testTag(TAG_WORKSPACE_LOADING),
    )
}
