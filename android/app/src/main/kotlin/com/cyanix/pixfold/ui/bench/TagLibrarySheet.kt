package com.cyanix.pixfold.ui.bench

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cyanix.pixfold.R
import com.cyanix.pixfold.domain.bench.SavedTag
import com.cyanix.pixfold.domain.bench.TagLibraryState
import com.cyanix.pixfold.domain.bench.quickPickTags
import com.cyanix.pixfold.domain.comic.parseTagsInput
import com.cyanix.pixfold.ui.components.BottomUpSheet

const val TAG_TAG_LIBRARY_SHEET = "tag-library-sheet"
const val TAG_TAG_LIBRARY_INPUT = "tag-library-input"
const val TAG_TAG_LIBRARY_ADD = "tag-library-add"
const val TAG_TAG_LIBRARY_EMPTY = "tag-library-empty"

fun tagLibraryRowTag(name: String): String = "tag-library-row-$name"
fun tagLibraryFavTag(name: String): String = "tag-library-fav-$name"
fun tagLibraryDeleteTag(name: String): String = "tag-library-delete-$name"
fun tagLibraryPromoteTag(name: String): String = "tag-library-promote-$name"
fun tagLibraryRemoveRecentTag(name: String): String = "tag-library-remove-recent-$name"

/**
 * 常用标签库底部抽屉（跨工作区共享）：
 * 顶部支持逗号批量新增（不自动关闭抽屉），下方分「收藏 / 常用标签 / 最近使用（未入库）」三段。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun TagLibrarySheet(
    selectedTags: List<String>,
    libraryState: TagLibraryState,
    onToggleTag: (String) -> Unit,
    onAddSavedTags: (String) -> Unit,
    onRemoveSavedTag: (String) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onPromoteRecent: (String) -> Unit,
    onRemoveRecent: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var draftInput by remember { mutableStateOf("") }
    val selectedKeys = remember(selectedTags) {
        selectedTags.mapTo(HashSet()) { it.trim().lowercase() }
    }
    val favorites = remember(libraryState.savedTags) {
        libraryState.savedTags
            .filter { it.isFavorite }
            .sortedWith(
                compareByDescending<SavedTag> { it.lastUsedAtEpochMs }
                    .thenByDescending { it.createdAtEpochMs },
            )
    }
    val regularSaved = remember(libraryState.savedTags) {
        libraryState.savedTags
            .filterNot { it.isFavorite }
            .sortedWith(
                compareByDescending<SavedTag> { it.lastUsedAtEpochMs }
                    .thenByDescending { it.createdAtEpochMs },
            )
    }
    val recentTags = libraryState.recentTags
    val isEmpty = favorites.isEmpty() && regularSaved.isEmpty() && recentTags.isEmpty()
    val hasPendingAdd = remember(draftInput) { parseTagsInput(draftInput).isNotEmpty() }

    val submitAdd: () -> Unit = {
        val raw = draftInput.trim()
        if (raw.isNotEmpty()) {
            onAddSavedTags(raw)
            draftInput = ""
        }
    }

    BottomUpSheet(
        onDismissRequest = onDismiss,
        tag = TAG_TAG_LIBRARY_SHEET,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = stringResource(R.string.tag_library_title),
                style = MaterialTheme.typography.titleMediumEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(top = 2.dp),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = draftInput,
                    onValueChange = { draftInput = it.replace("\n", "").replace("\r", "") },
                    label = { Text(stringResource(R.string.tag_library_input_label)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { submitAdd() }),
                    modifier = Modifier
                        .weight(1f)
                        .testTag(TAG_TAG_LIBRARY_INPUT),
                )
                FilledTonalButton(
                    onClick = submitAdd,
                    enabled = hasPendingAdd,
                    shapes = ButtonDefaults.shapes(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag(TAG_TAG_LIBRARY_ADD),
                ) {
                    Text(
                        text = stringResource(R.string.tag_library_add_btn),
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }

            if (isEmpty) {
                Text(
                    text = stringResource(R.string.tag_library_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp)
                        .testTag(TAG_TAG_LIBRARY_EMPTY),
                )
            } else {
                if (favorites.isNotEmpty()) {
                    SavedTagSectionBlock(
                        title = stringResource(R.string.tag_library_section_favorites),
                        tags = favorites,
                        selectedKeys = selectedKeys,
                        onToggleTag = onToggleTag,
                        onToggleFavorite = onToggleFavorite,
                        onRemoveSavedTag = onRemoveSavedTag,
                    )
                }
                if (regularSaved.isNotEmpty()) {
                    SavedTagSectionBlock(
                        title = stringResource(R.string.tag_library_section_saved),
                        tags = regularSaved,
                        selectedKeys = selectedKeys,
                        onToggleTag = onToggleTag,
                        onToggleFavorite = onToggleFavorite,
                        onRemoveSavedTag = onRemoveSavedTag,
                    )
                }
                if (recentTags.isNotEmpty()) {
                    RecentTagSectionBlock(
                        title = stringResource(R.string.tag_library_section_recent),
                        tags = recentTags,
                        selectedKeys = selectedKeys,
                        onToggleTag = onToggleTag,
                        onPromoteRecent = onPromoteRecent,
                        onRemoveRecent = onRemoveRecent,
                    )
                }
            }

            Spacer(Modifier.height(8.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SavedTagSectionBlock(
    title: String,
    tags: List<SavedTag>,
    selectedKeys: Set<String>,
    onToggleTag: (String) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onRemoveSavedTag: (String) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLargeEmphasized,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp, bottom = 4.dp),
        )
        HairlineDivider()
        tags.forEachIndexed { idx, tag ->
            val isSelected = tag.name.trim().lowercase() in selectedKeys
            val favCd = stringResource(
                if (tag.isFavorite) R.string.tag_library_favorite_remove_cd else R.string.tag_library_favorite_add_cd,
                tag.name,
            )
            val deleteCd = stringResource(R.string.tag_library_delete_cd, tag.name)
            Surface(
                shape = MaterialTheme.shapes.small,
                color = if (isSelected) {
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                } else {
                    MaterialTheme.colorScheme.surface.copy(alpha = 0f)
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable(role = Role.Checkbox, onClick = { onToggleTag(tag.name) })
                        .padding(start = 6.dp)
                        .testTag(tagLibraryRowTag(tag.name))
                        .semantics { selected = isSelected },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    TagCheckSlot(isSelected = isSelected)
                    Text(
                        text = tag.name,
                        style = MaterialTheme.typography.bodyMediumEmphasized,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    TooltipBox(
                        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(
                            TooltipAnchorPosition.Below,
                        ),
                        tooltip = { PlainTooltip { Text(text = favCd) } },
                        state = rememberTooltipState(),
                    ) {
                        IconButton(
                            onClick = { onToggleFavorite(tag.name) },
                            modifier = Modifier
                                .testTag(tagLibraryFavTag(tag.name))
                                .semantics { contentDescription = favCd },
                        ) {
                            Icon(
                                painter = painterResource(
                                    if (tag.isFavorite) R.drawable.ic_star_filled else R.drawable.ic_star_outlined,
                                ),
                                contentDescription = null,
                                tint = if (tag.isFavorite) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                    TooltipBox(
                        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(
                            TooltipAnchorPosition.Below,
                        ),
                        tooltip = { PlainTooltip { Text(text = deleteCd) } },
                        state = rememberTooltipState(),
                    ) {
                        IconButton(
                            onClick = { onRemoveSavedTag(tag.name) },
                            modifier = Modifier
                                .testTag(tagLibraryDeleteTag(tag.name))
                                .semantics { contentDescription = deleteCd },
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_close),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
            if (idx < tags.lastIndex) {
                HairlineDivider()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RecentTagSectionBlock(
    title: String,
    tags: List<String>,
    selectedKeys: Set<String>,
    onToggleTag: (String) -> Unit,
    onPromoteRecent: (String) -> Unit,
    onRemoveRecent: (String) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLargeEmphasized,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp, bottom = 4.dp),
        )
        HairlineDivider()
        tags.forEachIndexed { idx, name ->
            val isSelected = name.trim().lowercase() in selectedKeys
            val promoteCd = stringResource(R.string.tag_library_promote_cd, name)
            val removeCd = stringResource(R.string.tag_library_remove_recent_cd, name)
            Surface(
                shape = MaterialTheme.shapes.small,
                color = if (isSelected) {
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                } else {
                    MaterialTheme.colorScheme.surface.copy(alpha = 0f)
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable(role = Role.Checkbox, onClick = { onToggleTag(name) })
                        .padding(start = 6.dp)
                        .testTag(tagLibraryRowTag(name))
                        .semantics { selected = isSelected },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    TagCheckSlot(isSelected = isSelected)
                    Text(
                        text = name,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    TooltipBox(
                        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(
                            TooltipAnchorPosition.Below,
                        ),
                        tooltip = { PlainTooltip { Text(text = promoteCd) } },
                        state = rememberTooltipState(),
                    ) {
                        IconButton(
                            onClick = { onPromoteRecent(name) },
                            modifier = Modifier
                                .testTag(tagLibraryPromoteTag(name))
                                .semantics { contentDescription = promoteCd },
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_add),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                    TooltipBox(
                        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(
                            TooltipAnchorPosition.Below,
                        ),
                        tooltip = { PlainTooltip { Text(text = removeCd) } },
                        state = rememberTooltipState(),
                    ) {
                        IconButton(
                            onClick = { onRemoveRecent(name) },
                            modifier = Modifier
                                .testTag(tagLibraryRemoveRecentTag(name))
                                .semantics { contentDescription = removeCd },
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_close),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
            if (idx < tags.lastIndex) {
                HairlineDivider()
            }
        }
    }
}

@Composable
private fun TagCheckSlot(isSelected: Boolean) {
    Box(
        modifier = Modifier.width(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (isSelected) {
            Icon(
                painter = painterResource(R.drawable.ic_check),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

/**
 * 复用的标签芯片编辑器（单本「信息」页与书架批量设置共用）：
 * 已选 `InputChip` 流 + 行内输入框（支持逗号分隔；不在打字途中清空以免触发 Android IME
 * `restartInput` 竞态吞字，通过 `+` / `ImeAction.Done` / 换行统一拆分提交）+ 快捷常用芯片推荐。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun TagChipsEditor(
    tags: List<String>,
    libraryState: TagLibraryState,
    onAddTags: (List<String>) -> Unit,
    onRemoveTag: (String) -> Unit,
    inputTag: String,
    addButtonTag: String,
    chipTag: (String) -> String,
    quickPickTag: (String) -> String,
    modifier: Modifier = Modifier,
    inputPlaceholderRes: Int = R.string.meta_tags_input_hint,
    resetKey: Any = Unit,
) {
    var draft by remember(resetKey) { mutableStateOf("") }
    val hasPendingDraft = remember(draft) { parseTagsInput(draft).isNotEmpty() }
    val quickPicks = remember(libraryState, tags) {
        quickPickTags(libraryState, excludeTags = tags)
    }
    val addCd = stringResource(R.string.meta_tags_add_cd)

    val commitDraft: () -> Unit = {
        val parsed = parseTagsInput(draft)
        if (parsed.isNotEmpty()) {
            onAddTags(parsed)
        }
        draft = ""
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (tags.isNotEmpty()) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                tags.forEach { tag ->
                    val removeCd = stringResource(R.string.meta_tags_remove_cd, tag)
                    InputChip(
                        selected = true,
                        onClick = { onRemoveTag(tag) },
                        label = {
                            Text(
                                text = tag,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        trailingIcon = {
                            Icon(
                                painter = painterResource(R.drawable.ic_close),
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        },
                        shape = CircleShape,
                        colors = InputChipDefaults.inputChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            selectedTrailingIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        ),
                        border = null,
                        modifier = Modifier
                            .testTag(chipTag(tag))
                            .semantics { contentDescription = removeCd },
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            OutlinedTextField(
                value = draft,
                onValueChange = { incoming ->
                    if (incoming.contains('\n') || incoming.contains('\r')) {
                        val parsed = parseTagsInput(incoming)
                        if (parsed.isNotEmpty()) {
                            onAddTags(parsed)
                        }
                        draft = ""
                    } else {
                        draft = incoming
                    }
                },
                placeholder = {
                    Text(
                        text = stringResource(inputPlaceholderRes),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { commitDraft() }),
                modifier = Modifier
                    .weight(1f)
                    .testTag(inputTag),
            )
            TooltipBox(
                positionProvider = TooltipDefaults.rememberTooltipPositionProvider(
                    TooltipAnchorPosition.Below,
                ),
                tooltip = { PlainTooltip { Text(text = addCd) } },
                state = rememberTooltipState(),
            ) {
                FilledTonalIconButton(
                    onClick = commitDraft,
                    enabled = hasPendingDraft,
                    shapes = IconButtonDefaults.shapes(),
                    modifier = Modifier
                        .size(48.dp)
                        .testTag(addButtonTag)
                        .semantics { contentDescription = addCd },
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_add),
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }

        if (quickPicks.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.meta_tags_quick_pick_label),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    quickPicks.forEach { tag ->
                        AssistChip(
                            onClick = { onAddTags(listOf(tag)) },
                            label = {
                                Text(
                                    text = tag,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    painter = painterResource(R.drawable.ic_add),
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                            },
                            shape = CircleShape,
                            modifier = Modifier.testTag(quickPickTag(tag)),
                        )
                    }
                }
            }
        }
    }
}
