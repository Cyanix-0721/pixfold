package com.cyanix.pixfold.ui.bench

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cyanix.pixfold.R
import com.cyanix.pixfold.domain.bench.ShareImportPlan
import com.cyanix.pixfold.domain.bench.ShareSourceInfo
import com.cyanix.pixfold.domain.model.ImageCollection
import com.cyanix.pixfold.domain.source.ProbedSource
import com.cyanix.pixfold.ui.components.PixFoldResponsiveContainer
import com.cyanix.pixfold.ui.components.PixFoldSectionCard
import com.cyanix.pixfold.ui.components.PixFoldSegmentedItem
import com.cyanix.pixfold.ui.components.PixFoldTwoPaneScaffold
import com.cyanix.pixfold.ui.theme.pixFoldSafeDrawingInsets

const val TAG_SHARE_BANNER = "share-banner"
const val TAG_SHARE_PICK_SAVE_DIR = "share-pick-save-dir"
const val TAG_SHARE_LANDING_ROOT = "share-landing-root"
const val TAG_SHARE_MULTI_LIST = "share-multi-list"
const val TAG_SHARE_UNSUPPORTED = "share-unsupported"
const val TAG_SHARE_OPEN_HOME = "share-open-home"

fun shareBookRowTag(collectionId: String): String = "share-book-row-$collectionId"

/**
 * 分享来源顶部只读提示条（S8，规格 §4.7 / §4.9）。
 */
@Composable
fun ShareSourceBanner(
    source: ShareSourceInfo,
    saveDestinationName: String?,
    onPickSaveDestination: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val originText = if (!source.sourceAppLabel.isNullOrBlank()) {
        stringResource(R.string.share_banner_from_app, source.sourceAppLabel.orEmpty())
    } else {
        stringResource(R.string.share_banner_unknown_source)
    }
    val destinationText = if (!saveDestinationName.isNullOrBlank()) {
        stringResource(R.string.share_banner_save_dir_selected, saveDestinationName)
    } else {
        stringResource(R.string.share_banner_save_dir_needed)
    }

    QuietSection(
        modifier = modifier
            .fillMaxWidth()
            .testTag(TAG_SHARE_BANNER),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_folder_open),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = originText,
                    style = MaterialTheme.typography.labelLargeEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = destinationText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (source.ignoredCount > 0) {
                        Text(
                            text = stringResource(R.string.share_banner_ignored_count, source.ignoredCount),
                            style = MaterialTheme.typography.bodySmall.withTnum(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (onPickSaveDestination != null) {
                    TextButton(
                        onClick = onPickSaveDestination,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag(TAG_SHARE_PICK_SAVE_DIR),
                    ) {
                        Text(
                            text = stringResource(
                                if (saveDestinationName.isNullOrBlank()) {
                                    R.string.share_pick_save_dir
                                } else {
                                    R.string.share_change_save_dir
                                },
                            ),
                        )
                    }
                }
            }
        }
    }
}

/**
 * 分享入口落地页（S8）：承载「收到 N 本」多归档选择列表与不支持载荷引导。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ShareLandingScreen(
    plan: ShareImportPlan,
    probedByCollectionId: Map<String, ProbedSource>,
    saveDestinationName: String?,
    onPickSaveDestination: () -> Unit,
    onOpenCollection: (String) -> Unit,
    onBackToHome: () -> Unit,
    modifier: Modifier = Modifier,
    contentInsets: WindowInsets = pixFoldSafeDrawingInsets(),
) {
    val topTitle = when (plan) {
        is ShareImportPlan.MultiArchivePicker ->
            stringResource(R.string.share_landing_multi_title, plan.collections.size)
        is ShareImportPlan.UnsupportedPayload ->
            stringResource(R.string.share_landing_unsupported_title)
        is ShareImportPlan.DirectArchiveWorkbench -> plan.collection.name
        is ShareImportPlan.LooseImagesWorkbench -> plan.collection.name
    }

    PixFoldResponsiveContainer(
        modifier = modifier
            .fillMaxSize()
            .testTag(TAG_SHARE_LANDING_ROOT),
        contentInsets = contentInsets,
    ) { layout ->
        if (layout.isTwoPane) {
            PixFoldTwoPaneScaffold(
                contentInsets = contentInsets,
                header = {
                    BookplateTopBar(
                        title = topTitle,
                        onBack = onBackToHome,
                    )
                },
                leftBody = {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        when (plan) {
                            is ShareImportPlan.MultiArchivePicker -> {
                                ShareSourceBanner(
                                    source = plan.source,
                                    saveDestinationName = saveDestinationName,
                                    onPickSaveDestination = onPickSaveDestination,
                                )
                                Text(
                                    text = stringResource(R.string.share_landing_multi_hint),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            is ShareImportPlan.UnsupportedPayload -> {
                                Text(
                                    text = stringResource(
                                        R.string.share_landing_unsupported_body,
                                        plan.rejectedCount,
                                    ),
                                    style = MaterialTheme.typography.bodySmall.withTnum(),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            is ShareImportPlan.DirectArchiveWorkbench -> {
                                Text(
                                    text = plan.collection.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 2,
                                    overflow = TextOverflow.MiddleEllipsis,
                                )
                            }
                            is ShareImportPlan.LooseImagesWorkbench -> {
                                Text(
                                    text = plan.collection.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 2,
                                    overflow = TextOverflow.MiddleEllipsis,
                                )
                            }
                        }
                    }
                },
                leftFooter = {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        when (plan) {
                            is ShareImportPlan.UnsupportedPayload -> {
                                Button(
                                    onClick = onBackToHome,
                                    shapes = ButtonDefaults.shapes(),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag(TAG_SHARE_OPEN_HOME),
                                ) {
                                    Text(stringResource(R.string.share_landing_open_home))
                                }
                            }
                            is ShareImportPlan.MultiArchivePicker -> {
                                FilledTonalButton(
                                    onClick = onBackToHome,
                                    shapes = ButtonDefaults.shapes(),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag(TAG_SHARE_OPEN_HOME),
                                ) {
                                    Text(stringResource(R.string.share_landing_open_home))
                                }
                            }
                            is ShareImportPlan.DirectArchiveWorkbench -> {
                                Button(
                                    onClick = { onOpenCollection(plan.collection.id) },
                                    shapes = ButtonDefaults.shapes(),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp),
                                ) {
                                    Text(
                                        text = plan.collection.name,
                                        maxLines = 1,
                                        overflow = TextOverflow.MiddleEllipsis,
                                    )
                                }
                            }
                            is ShareImportPlan.LooseImagesWorkbench -> {
                                Button(
                                    onClick = { onOpenCollection(plan.collection.id) },
                                    shapes = ButtonDefaults.shapes(),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp),
                                ) {
                                    Text(
                                        text = plan.collection.name,
                                        maxLines = 1,
                                        overflow = TextOverflow.MiddleEllipsis,
                                    )
                                }
                            }
                        }
                    }
                },
                rightContent = { _, _ ->
                    when (plan) {
                        is ShareImportPlan.MultiArchivePicker -> {
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .testTag(TAG_SHARE_MULTI_LIST),
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                            ) {
                                itemsIndexed(
                                    items = plan.collections,
                                    key = { _, col -> col.id },
                                ) { index, collection ->
                                    SharedArchiveRow(
                                        collection = collection,
                                        probed = probedByCollectionId[collection.id],
                                        index = index,
                                        count = plan.collections.size,
                                        onClick = { onOpenCollection(collection.id) },
                                    )
                                    if (index < plan.collections.lastIndex) {
                                        Spacer(Modifier.height(ListItemDefaults.SegmentedGap))
                                    }
                                }
                            }
                        }
                        is ShareImportPlan.UnsupportedPayload -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(24.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                PixFoldSectionCard(
                                    modifier = Modifier
                                        .widthIn(max = 560.dp)
                                        .fillMaxWidth()
                                        .testTag(TAG_SHARE_UNSUPPORTED),
                                ) {
                                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Text(
                                            text = stringResource(R.string.share_landing_unsupported_title),
                                            style = MaterialTheme.typography.titleMediumEmphasized,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                        Text(
                                            text = stringResource(
                                                R.string.share_landing_unsupported_body,
                                                plan.rejectedCount,
                                            ),
                                            style = MaterialTheme.typography.bodyMedium.withTnum(),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                        is ShareImportPlan.DirectArchiveWorkbench -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(24.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                PixFoldSectionCard(
                                    modifier = Modifier
                                        .widthIn(max = 560.dp)
                                        .fillMaxWidth(),
                                ) {
                                    Text(
                                        text = plan.collection.name,
                                        style = MaterialTheme.typography.titleMediumEmphasized,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                        }
                        is ShareImportPlan.LooseImagesWorkbench -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(24.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                PixFoldSectionCard(
                                    modifier = Modifier
                                        .widthIn(max = 560.dp)
                                        .fillMaxWidth(),
                                ) {
                                    Text(
                                        text = plan.collection.name,
                                        style = MaterialTheme.typography.titleMediumEmphasized,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                        }
                    }
                },
            )
        } else {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.surface,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(contentInsets),
                ) {
                    BookplateTopBar(
                        title = topTitle,
                        onBack = onBackToHome,
                    )

                    when (plan) {
                        is ShareImportPlan.MultiArchivePicker -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 4.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                ShareSourceBanner(
                                    source = plan.source,
                                    saveDestinationName = saveDestinationName,
                                    onPickSaveDestination = onPickSaveDestination,
                                )
                                Text(
                                    text = stringResource(R.string.share_landing_multi_hint),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                                    .testTag(TAG_SHARE_MULTI_LIST),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            ) {
                                itemsIndexed(
                                    items = plan.collections,
                                    key = { _, col -> col.id },
                                ) { index, collection ->
                                    SharedArchiveRow(
                                        collection = collection,
                                        probed = probedByCollectionId[collection.id],
                                        index = index,
                                        count = plan.collections.size,
                                        onClick = { onOpenCollection(collection.id) },
                                    )
                                    if (index < plan.collections.lastIndex) {
                                        Spacer(Modifier.height(ListItemDefaults.SegmentedGap))
                                    }
                                }
                            }
                        }

                        is ShareImportPlan.UnsupportedPayload -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                PixFoldSectionCard(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag(TAG_SHARE_UNSUPPORTED),
                                ) {
                                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Text(
                                            text = stringResource(R.string.share_landing_unsupported_title),
                                            style = MaterialTheme.typography.titleMediumEmphasized,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                        Text(
                                            text = stringResource(
                                                R.string.share_landing_unsupported_body,
                                                plan.rejectedCount,
                                            ),
                                            style = MaterialTheme.typography.bodyMedium.withTnum(),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        Button(
                                            onClick = onBackToHome,
                                            shapes = ButtonDefaults.shapes(),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 48.dp)
                                                .testTag(TAG_SHARE_OPEN_HOME),
                                        ) {
                                            Text(stringResource(R.string.share_landing_open_home))
                                        }
                                    }
                                }
                            }
                        }

                        is ShareImportPlan.DirectArchiveWorkbench -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                            ) {
                                FilledTonalButton(
                                    onClick = { onOpenCollection(plan.collection.id) },
                                    shapes = ButtonDefaults.shapes(),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp),
                                ) {
                                    Text(
                                        text = plan.collection.name,
                                        maxLines = 1,
                                        overflow = TextOverflow.MiddleEllipsis,
                                    )
                                }
                            }
                        }

                        is ShareImportPlan.LooseImagesWorkbench -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                            ) {
                                FilledTonalButton(
                                    onClick = { onOpenCollection(plan.collection.id) },
                                    shapes = ButtonDefaults.shapes(),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp),
                                ) {
                                    Text(
                                        text = plan.collection.name,
                                        maxLines = 1,
                                        overflow = TextOverflow.MiddleEllipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SharedArchiveRow(
    collection: ImageCollection,
    probed: ProbedSource?,
    index: Int,
    count: Int,
    onClick: () -> Unit,
) {
    val badge = stringResource(
        if (collection.isPackedCbz) R.string.bench_source_cbz else R.string.bench_source_zip,
    )
    val sizeText = formatShareBytesCompact(collection.archiveItem?.sizeBytes ?: 0L)
    val pageCount = probed?.pageCount
    val subtitle = if (pageCount != null && !probed.probeFailed) {
        stringResource(R.string.share_landing_book_pages, badge, pageCount)
    } else {
        stringResource(R.string.share_landing_book_subtitle, badge, sizeText)
    }

    PixFoldSegmentedItem(
        onClick = onClick,
        shapes = ListItemDefaults.segmentedShapes(index = index, count = count),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(shareBookRowTag(collection.id)),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            BookplateCover(
                title = collection.name,
                coverWidth = 44.dp,
                coverItem = probed?.coverItem,
                sourceBadge = badge,
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = collection.name,
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.MiddleEllipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall.withTnum(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                painter = painterResource(R.drawable.ic_chevron_right),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

internal fun formatShareBytesCompact(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(java.util.Locale.US, "%.0f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024.0) return String.format(java.util.Locale.US, "%.1f MB", mb)
    return String.format(java.util.Locale.US, "%.2f GB", mb / 1024.0)
}
