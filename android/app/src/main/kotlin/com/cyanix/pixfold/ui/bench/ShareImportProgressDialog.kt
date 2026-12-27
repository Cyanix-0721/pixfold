package com.cyanix.pixfold.ui.bench

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cyanix.pixfold.R
import com.cyanix.pixfold.data.ShareStagingProgress
import com.cyanix.pixfold.ui.components.PixFoldDialogShell

const val TAG_SHARE_PROGRESS_DIALOG = "share-progress-dialog"
const val TAG_SHARE_PROGRESS_WAVY = "share-progress-wavy"
const val TAG_SHARE_PROGRESS_LOADING = "share-progress-loading"
const val TAG_SHARE_PROGRESS_BYTES = "share-progress-bytes"
const val TAG_SHARE_PROGRESS_CANCEL = "share-progress-cancel"

/**
 * 外部分享暂存期间的 M3E 模态进度弹窗（S8 / #r6-2）。
 *
 * 复用 [PixFoldDialogShell] 自动接入 `DialogBlurHost`（12dp 背景模糊与压暗）：
 * - 已知总字节数（`fraction != null`）：`96dp` 波浪圆环 + 百分比 + `已复制 / 总大小`；
 * - 未知总字节数（`fraction == null`）：`88dp` `ContainedLoadingIndicator`（不叠字）+ 已复制字节数。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ShareImportProgressDialog(
    progress: ShareStagingProgress,
    cancelling: Boolean,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val stroke = remember(density) {
        Stroke(width = with(density) { 4.dp.toPx() }, cap = StrokeCap.Round)
    }
    val trackStroke = remember(density) {
        Stroke(width = with(density) { 3.dp.toPx() }, cap = StrokeCap.Round)
    }
    val fraction = progress.fraction
    val sourceLabel = progress.sourceAppLabel?.takeIf { it.isNotBlank() }
    val metaLine = when {
        sourceLabel != null && progress.totalFiles > 1 -> stringResource(
            R.string.share_progress_from_app_multi,
            sourceLabel,
            progress.currentFileIndex,
            progress.totalFiles,
        )
        sourceLabel != null -> stringResource(
            R.string.share_progress_from_app,
            sourceLabel,
        )
        progress.totalFiles > 1 -> stringResource(
            R.string.share_progress_file_index,
            progress.currentFileIndex,
            progress.totalFiles,
        )
        else -> null
    }

    PixFoldDialogShell(
        onDismissRequest = { /* 模态：点外部不关，只能等待完成或主动取消 */ },
        modifier = modifier,
        tag = TAG_SHARE_PROGRESS_DIALOG,
        dismissOnOutside = false,
        title = {
            Text(
                text = stringResource(
                    if (cancelling) R.string.share_progress_cancelling else R.string.share_progress_title,
                ),
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
            )
        },
        buttons = {
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                FilledTonalButton(
                    onClick = onCancel,
                    shapes = ButtonDefaults.shapes(),
                    enabled = !cancelling,
                    modifier = Modifier
                        .widthIn(min = 120.dp)
                        .heightIn(min = 48.dp)
                        .testTag(TAG_SHARE_PROGRESS_CANCEL),
                ) {
                    Text(stringResource(R.string.common_cancel))
                }
            }
        },
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            if (fraction != null) {
                Box(contentAlignment = Alignment.Center) {
                    CircularWavyProgressIndicator(
                        progress = { fraction },
                        modifier = Modifier
                            .size(96.dp)
                            .testTag(TAG_SHARE_PROGRESS_WAVY),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        stroke = stroke,
                        trackStroke = trackStroke,
                        wavelength = 16.dp,
                    )
                    Text(
                        text = "${(fraction * 100f).toInt().coerceIn(0, 100)}%",
                        style = MaterialTheme.typography.titleMediumEmphasized.withTnum(),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                Spacer(Modifier.height(12.dp))
                val displayedCopied = progress.copiedBytes.coerceIn(0L, progress.totalBytes)
                Text(
                    text = "${formatShareBytesCompact(displayedCopied)} / ${formatShareBytesCompact(progress.totalBytes)}",
                    style = MaterialTheme.typography.labelLargeEmphasized.withTnum(),
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.testTag(TAG_SHARE_PROGRESS_BYTES),
                )
            } else {
                // 大小未知时用 M3E ContainedLoadingIndicator，不在几何本体上叠字。
                ContainedLoadingIndicator(
                    modifier = Modifier
                        .size(88.dp)
                        .testTag(TAG_SHARE_PROGRESS_LOADING),
                )
                if (progress.copiedBytes > 0L) {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = stringResource(
                            R.string.share_progress_copied_only,
                            formatShareBytesCompact(progress.copiedBytes),
                        ),
                        style = MaterialTheme.typography.labelLargeEmphasized.withTnum(),
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.testTag(TAG_SHARE_PROGRESS_BYTES),
                    )
                }
            }
            if (metaLine != null || progress.currentFileName.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
            }
            if (metaLine != null) {
                Text(
                    text = metaLine,
                    style = MaterialTheme.typography.bodySmall.withTnum(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (progress.currentFileName.isNotBlank()) {
                if (metaLine != null) {
                    Spacer(Modifier.height(2.dp))
                }
                Text(
                    text = progress.currentFileName,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    style = MaterialTheme.typography.bodySmall.copy(lineBreak = LineBreak.Heading),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.MiddleEllipsis,
                )
            }
        }
    }
}
