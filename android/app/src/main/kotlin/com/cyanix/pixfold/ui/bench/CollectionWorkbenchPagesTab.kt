package com.cyanix.pixfold.ui.bench

import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cyanix.pixfold.R
import com.cyanix.pixfold.domain.bench.BookEditDraft
import com.cyanix.pixfold.domain.bench.applyDeletePages
import com.cyanix.pixfold.domain.bench.initialBookEditDraft
import com.cyanix.pixfold.domain.model.ImageCollection
import com.cyanix.pixfold.domain.model.SourceItem
import com.cyanix.pixfold.domain.organize.OrganizeState
import com.cyanix.pixfold.domain.sort.PageOrderState
import com.cyanix.pixfold.domain.source.ProbedSource
import com.cyanix.pixfold.ui.organize.SortAndPreviewPage
import com.cyanix.pixfold.ui.organize.ViewMode

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalSharedTransitionApi::class)
@Composable
internal fun ColumnScope.WorkbenchPagesTabContent(
    collection: ImageCollection,
    probedSource: ProbedSource?,
    isProbingArchive: Boolean,
    archiveReadOnlyCollection: ImageCollection?,
    archiveOrganizeState: OrganizeState?,
    organizeState: OrganizeState,
    onOrganizeStateChange: (OrganizeState) -> Unit,
    pageOrderState: PageOrderState,
    bookEditMode: Boolean,
    onBookEditModeChange: (Boolean) -> Unit,
    bookEditDraft: BookEditDraft,
    onBookEditDraftChange: (BookEditDraft) -> Unit,
    bookEditSelectedIds: Set<String>,
    onBookEditSelectedIdsChange: (Set<String>) -> Unit,
    baseBookPages: List<SourceItem>,
    resetEpoch: Int,
    initialSortMode: ViewMode,
    onSortModeChange: (ViewMode) -> Unit,
    portraitDefaultColumns: Int?,
    landscapeDefaultColumns: Int?,
    sharedScope: SharedTransitionScope,
    onRequestAddPages: () -> Unit,
    onRequestReplacePages: () -> Unit,
    onOpenPreview: (Int) -> Unit,
    onOpenInfoTab: () -> Unit,
    onOpenDeliveryTab: () -> Unit,
    onGoToDeliveryPack: () -> Unit,
) {
    if (bookEditMode && (!collection.isArchive || probedSource != null)) {
        BookEditPagesPanel(
            draft = bookEditDraft,
            selectedIds = bookEditSelectedIds,
            onSelectedIdsChange = onBookEditSelectedIdsChange,
            onRequestAdd = onRequestAddPages,
            onRequestReplace = onRequestReplacePages,
            onDeleteSelected = {
                onBookEditDraftChange(applyDeletePages(bookEditDraft, bookEditSelectedIds))
                onBookEditSelectedIdsChange(emptySet())
            },
            onResetEdits = {
                onBookEditDraftChange(initialBookEditDraft(baseBookPages))
                onBookEditSelectedIdsChange(emptySet())
            },
            onExitEdit = { onBookEditModeChange(false) },
            onGoToDelivery = onGoToDeliveryPack,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        )
    } else if (collection.isArchive) {
        when {
            isProbingArchive && probedSource == null -> {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 16.dp)
                        .testTag(TAG_WORKBENCH_ARCHIVE_LOADING),
                ) {
                    QuietSection {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            LoadingIndicator(modifier = Modifier.size(20.dp))
                            Text(
                                text = stringResource(R.string.workbench_archive_loading),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            probedSource != null && archiveReadOnlyCollection != null && archiveOrganizeState != null -> {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.workbench_archive_readonly_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag(TAG_WORKBENCH_ARCHIVE_READONLY_HINT),
                        )
                        TextButton(
                            onClick = { onBookEditModeChange(true) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag(TAG_BOOK_EDIT_TOGGLE),
                        ) {
                            Text(stringResource(R.string.book_edit_enter))
                        }
                        if (probedSource.isMissingComicInfo) {
                            QuietSection(
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                modifier = Modifier.testTag(TAG_WORKBENCH_MISSING_COMICINFO_BANNER),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = stringResource(R.string.workbench_missing_comicinfo_banner),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.weight(1f),
                                    )
                                    TextButton(
                                        onClick = onOpenInfoTab,
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                        modifier = Modifier.testTag(TAG_WORKBENCH_GO_FILL_METADATA),
                                    ) {
                                        Text(
                                            text = stringResource(R.string.workbench_go_fill_metadata),
                                            style = MaterialTheme.typography.labelLargeEmphasized,
                                            maxLines = 1,
                                            softWrap = false,
                                        )
                                    }
                                }
                            }
                        }
                    }
                    SortAndPreviewPage(
                        collections = listOf(archiveReadOnlyCollection),
                        initialMode = initialSortMode,
                        contentInsets = WindowInsets(0),
                        onOpenPreview = onOpenPreview,
                        initialCollectionId = archiveReadOnlyCollection.id,
                        externalState = archiveOrganizeState,
                        onStateChange = {},
                        portraitDefaultColumns = 4,
                        landscapeDefaultColumns = landscapeDefaultColumns,
                        onModeChange = onSortModeChange,
                        sharedScope = sharedScope,
                        readOnly = true,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    )
                }
            }

            else -> {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 16.dp)
                        .testTag(TAG_WORKBENCH_ARCHIVE_EMPTY),
                ) {
                    QuietSection {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                text = stringResource(R.string.workbench_archive_empty_title),
                                style = MaterialTheme.typography.titleMediumEmphasized,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = stringResource(R.string.workbench_archive_empty_body),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TextButton(onClick = onOpenInfoTab) {
                                    Text(stringResource(R.string.workbench_tab_info))
                                }
                                TextButton(onClick = onOpenDeliveryTab) {
                                    Text(stringResource(R.string.workbench_tab_delivery))
                                }
                            }
                        }
                    }
                }
            }
        }
    } else {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    onClick = { onBookEditModeChange(true) },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag(TAG_BOOK_EDIT_TOGGLE),
                ) {
                    Text(stringResource(R.string.book_edit_enter))
                }
                if (bookEditDraft.hasChanges) {
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = stringResource(
                            R.string.book_edit_delivery_diff,
                            bookEditDraft.workingPages.size,
                            bookEditDraft.addedCount,
                            bookEditDraft.replacedCount,
                            bookEditDraft.deletedCount,
                        ),
                        style = MaterialTheme.typography.labelSmall.withTnum(),
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            key(resetEpoch) {
                SortAndPreviewPage(
                    collections = listOf(collection),
                    initialMode = initialSortMode,
                    contentInsets = WindowInsets(0),
                    onOpenPreview = onOpenPreview,
                    initialCollectionId = collection.id,
                    externalState = organizeState,
                    onStateChange = { updated ->
                        val merged = organizeState.copy(
                            orders = organizeState.orders + (collection.id to (updated.orders[collection.id] ?: pageOrderState)),
                            batchRule = updated.batchRule,
                            customRuleCollections = if (collection.id in updated.customRuleCollections) {
                                organizeState.customRuleCollections + collection.id
                            } else {
                                organizeState.customRuleCollections - collection.id
                            },
                        )
                        onOrganizeStateChange(merged)
                    },
                    portraitDefaultColumns = portraitDefaultColumns,
                    landscapeDefaultColumns = landscapeDefaultColumns,
                    onModeChange = onSortModeChange,
                    sharedScope = sharedScope,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                )
            }
        }
    }
}
