package com.cyanix.pixfold.ui.bench

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cyanix.pixfold.R
import com.cyanix.pixfold.domain.bench.CandidateDisposition
import com.cyanix.pixfold.domain.bench.CandidateKind
import com.cyanix.pixfold.domain.bench.TriageCandidate

@Composable
internal fun CandidateActionMenu(
    expanded: Boolean,
    candidate: TriageCandidate,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    onIgnore: () -> Unit,
    onRequestChangeKind: () -> Unit,
    onSplit: () -> Unit,
    onStartMerge: () -> Unit,
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        if (candidate.disposition == CandidateDisposition.Unconfirmed) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.triage_action_confirm)) },
                onClick = {
                    onDismiss()
                    onConfirm()
                },
            )
        }
        DropdownMenuItem(
            text = { Text(stringResource(R.string.triage_action_change_kind)) },
            onClick = {
                onDismiss()
                onRequestChangeKind()
            },
        )
        if (candidate.collectionIds.size >= 2) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.triage_action_split)) },
                onClick = {
                    onDismiss()
                    onSplit()
                },
            )
        }
        DropdownMenuItem(
            text = { Text(stringResource(R.string.triage_action_merge)) },
            onClick = {
                onDismiss()
                onStartMerge()
            },
        )
        if (candidate.disposition != CandidateDisposition.Ignored) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.triage_action_ignore)) },
                onClick = {
                    onDismiss()
                    onIgnore()
                },
            )
        }
    }
}

@Composable
internal fun ChangeCandidateKindDialog(
    candidate: TriageCandidate,
    onSelectKind: (CandidateKind) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(R.string.triage_action_change_kind),
                style = MaterialTheme.typography.titleLarge,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = candidate.displayName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.MiddleEllipsis,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                CandidateKind.entries.forEach { kind ->
                    val label = candidateKindLabel(kind)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clickable { onSelectKind(kind) }
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = label,
                            style = if (kind == candidate.kind) {
                                MaterialTheme.typography.bodyLargeEmphasized
                            } else {
                                MaterialTheme.typography.bodyLarge
                            },
                            color = if (kind == candidate.kind) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                        )
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.triage_merge_cancel))
            }
        },
    )
}

@Composable
private fun candidateKindLabel(kind: CandidateKind): String = when (kind) {
    CandidateKind.Series -> stringResource(R.string.triage_kind_series)
    CandidateKind.LooseImages -> stringResource(R.string.triage_kind_loose)
    CandidateKind.PackedCbz -> stringResource(R.string.triage_kind_cbz)
    CandidateKind.ZipArchive -> stringResource(R.string.triage_kind_zip)
    CandidateKind.Pending -> stringResource(R.string.triage_kind_pending)
}
