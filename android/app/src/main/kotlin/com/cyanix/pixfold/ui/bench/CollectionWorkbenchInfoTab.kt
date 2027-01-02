package com.cyanix.pixfold.ui.bench

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.cyanix.pixfold.R
import com.cyanix.pixfold.domain.bench.DeliveryEndpoint
import com.cyanix.pixfold.domain.bench.TagLibraryState
import com.cyanix.pixfold.domain.bench.acceptAllSuggestions
import com.cyanix.pixfold.domain.comic.applyDirMetaSuggestions
import com.cyanix.pixfold.domain.library.LibraryState
import com.cyanix.pixfold.domain.model.ComicVolume
import com.cyanix.pixfold.ui.library.GroupedMetadataActionBar
import com.cyanix.pixfold.ui.library.MetadataPage

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ColumnScope.WorkbenchInfoTabContent(
    endpoint: DeliveryEndpoint,
    scopedLibraryState: LibraryState,
    onEmitVolumeEdit: (ComicVolume) -> Unit,
    onSwitchToCbz: () -> Unit,
    tagLibraryState: TagLibraryState = TagLibraryState(),
    onTagLibraryChange: (TagLibraryState) -> Unit = {},
) {
    if (endpoint == DeliveryEndpoint.PackToCbz) {
        MetadataPage(
            libraryState = scopedLibraryState,
            onLibraryChange = { next ->
                next.volumes.firstOrNull()?.let(onEmitVolumeEdit)
            },
            contentInsets = WindowInsets(0),
            showVolumeSelector = false,
            showBatchSection = false,
            groupedLayout = true,
            tagLibraryState = tagLibraryState,
            onTagLibraryChange = onTagLibraryChange,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        )
    } else {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 16.dp),
        ) {
            QuietSection {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = stringResource(R.string.workbench_no_metadata_title),
                        style = MaterialTheme.typography.titleMediumEmphasized,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.workbench_no_metadata_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(4.dp))
                    Button(
                        onClick = onSwitchToCbz,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag(TAG_WORKBENCH_SWITCH_TO_CBZ),
                    ) {
                        Text(
                            text = stringResource(R.string.workbench_switch_to_cbz),
                            style = MaterialTheme.typography.labelLargeEmphasized,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun WorkbenchInfoTwoPaneLeftControls(
    endpoint: DeliveryEndpoint,
    scopedLibraryState: LibraryState,
    onEmitVolumeEdit: (ComicVolume) -> Unit,
) {
    val volume = scopedLibraryState.volumes.firstOrNull()
    if (endpoint == DeliveryEndpoint.PackToCbz && volume != null) {
        GroupedMetadataActionBar(
            volume = volume,
            onAcceptAll = { onEmitVolumeEdit(acceptAllSuggestions(volume)) },
            onApplyDirSuggestions = { onEmitVolumeEdit(applyDirMetaSuggestions(volume)) },
            modifier = Modifier.padding(horizontal = 0.dp),
        )
    } else {
        Text(
            text = stringResource(R.string.workbench_no_metadata_title),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun WorkbenchInfoTwoPaneRightContent(
    endpoint: DeliveryEndpoint,
    scopedLibraryState: LibraryState,
    onEmitVolumeEdit: (ComicVolume) -> Unit,
    onSwitchToCbz: () -> Unit,
    tagLibraryState: TagLibraryState = TagLibraryState(),
    onTagLibraryChange: (TagLibraryState) -> Unit = {},
) {
    if (endpoint == DeliveryEndpoint.PackToCbz) {
        MetadataPage(
            libraryState = scopedLibraryState,
            onLibraryChange = { next ->
                next.volumes.firstOrNull()?.let(onEmitVolumeEdit)
            },
            contentInsets = WindowInsets(0),
            showVolumeSelector = false,
            showBatchSection = false,
            groupedLayout = true,
            showQuickActionBar = false,
            maxContentWidth = 640.dp,
            tagLibraryState = tagLibraryState,
            onTagLibraryChange = onTagLibraryChange,
            modifier = Modifier.fillMaxSize(),
        )
    } else {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 16.dp),
            contentAlignment = Alignment.TopCenter,
        ) {
            QuietSection(modifier = Modifier.widthIn(max = 560.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = stringResource(R.string.workbench_no_metadata_title),
                        style = MaterialTheme.typography.titleMediumEmphasized,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.workbench_no_metadata_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(4.dp))
                    Button(
                        onClick = onSwitchToCbz,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag(TAG_WORKBENCH_SWITCH_TO_CBZ),
                    ) {
                        Text(
                            text = stringResource(R.string.workbench_switch_to_cbz),
                            style = MaterialTheme.typography.labelLargeEmphasized,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}
