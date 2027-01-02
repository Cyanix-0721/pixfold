package com.cyanix.pixfold.ui.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.cyanix.pixfold.R
import com.cyanix.pixfold.domain.bench.IDENTITY_META_FIELDS
import com.cyanix.pixfold.domain.bench.NUMBERING_META_FIELDS
import com.cyanix.pixfold.domain.bench.OUTPUT_META_FIELDS
import com.cyanix.pixfold.domain.bench.TagLibraryState
import com.cyanix.pixfold.domain.bench.acceptAllSuggestions
import com.cyanix.pixfold.domain.bench.addSavedTags
import com.cyanix.pixfold.domain.bench.hasAnyDeviatedSuggestion
import com.cyanix.pixfold.domain.bench.hasAnyDirSuggestion
import com.cyanix.pixfold.domain.bench.recordTagUsage
import com.cyanix.pixfold.domain.bench.removeRecentTag
import com.cyanix.pixfold.domain.bench.removeSavedTag
import com.cyanix.pixfold.domain.bench.toggleFavoriteTag
import com.cyanix.pixfold.domain.comic.applyDirMetaSuggestions
import com.cyanix.pixfold.domain.comic.defaultCbzName
import com.cyanix.pixfold.domain.comic.mergeAppendedTags
import com.cyanix.pixfold.domain.comic.setMetaValue
import com.cyanix.pixfold.domain.comic.unchangedFromSuggestion
import com.cyanix.pixfold.domain.comic.useSuggestion
import com.cyanix.pixfold.domain.library.LibraryState
import com.cyanix.pixfold.domain.library.batchApplyToLibrary
import com.cyanix.pixfold.domain.library.selectVolume
import com.cyanix.pixfold.domain.library.setVolumeIncluded
import com.cyanix.pixfold.domain.library.updateVolume
import com.cyanix.pixfold.domain.model.ComicVolume
import com.cyanix.pixfold.domain.model.LangChoice
import com.cyanix.pixfold.domain.model.MetaField
import com.cyanix.pixfold.domain.model.MetaValue
import com.cyanix.pixfold.domain.text.TextKey
import com.cyanix.pixfold.ui.bench.HairlineDivider
import com.cyanix.pixfold.ui.bench.QuietSection
import com.cyanix.pixfold.ui.bench.TagChipsEditor
import com.cyanix.pixfold.ui.bench.TagLibrarySheet
import com.cyanix.pixfold.ui.components.ChipRowTags
import com.cyanix.pixfold.ui.components.MetaActionButton
import com.cyanix.pixfold.ui.components.PageActionBar
import com.cyanix.pixfold.ui.components.PixFoldEmptyState
import com.cyanix.pixfold.ui.components.PixFoldSectionCard
import com.cyanix.pixfold.ui.components.PixFoldStatusPill
import com.cyanix.pixfold.ui.components.VolumeChipRows
import com.cyanix.pixfold.ui.text.textOf
import com.cyanix.pixfold.ui.theme.pixFoldSurfaceBorder
import com.cyanix.pixfold.ui.theme.pixFoldSafeDrawingInsets

/**
 * 字段编辑器的最大显示行数。
 *
 * 取 4 而不是无限:元数据字段是**短文本**(标题/作者/系列名),正常不超过两行;
 * 留 4 行给超长标题足够,同时挡住「粘贴一整篇文章把整页顶开」。
 * 超过这个高度后输入框内部纵向滚动 —— 纵向滚动**不影响**拖拽选择(手柄在
 * 视口内就能拖到视口内任意位置,纵向滚动条本身可拖),与单行的横向滚动不是一回事。
 */
private const val META_FIELD_MAX_LINES = 4

const val TAG_METADATA_PAGE = "metadata-page"
const val TAG_METADATA_LIST = "metadata-list"

/**
 * 1 级「系列」行(2026-10-19 起卷选择器分两级,见 [VolumeChipRows])。
 *
 * 与 2 级的 [TAG_VOLUME_SELECTOR] 分开:同一个界面里两行同时存在,
 * Compose 的 `onNodeWithTag` 在多节点匹配时会直接失败,两行**不能共用一个 tag**。
 */
const val TAG_VOLUME_SERIES_ROW = "metadata-volume-series-row"

/** 2 级「卷」行(单级时代它就是唯一的卷选择行,名字保持不变)。 */
const val TAG_VOLUME_SELECTOR = "metadata-volume-selector"

/** 1 级系列芯片。key 是 `series:` / `single:` 前缀化的分组键。 */
fun volumeGroupTag(key: String) = "metadata-volume-group-$key"

/** 1 级「全部 N 项」入口。 */
const val TAG_VOLUME_GROUP_ALL = "metadata-volume-group-all"

const val TAG_PENDING_ISSUES = "metadata-pending-issues"
const val TAG_BATCH_ROW = "metadata-batch-row"
const val TAG_BATCH_APPLY = "metadata-batch-apply"
const val TAG_BATCH_RESULT = "metadata-batch-result"
const val TAG_BATCH_FIELD = "metadata-batch-field"
const val TAG_BATCH_VALUE = "metadata-batch-value"
const val TAG_BATCH_FORCE = "metadata-batch-force"

/** 「下一步 打包计划」按钮(常驻底栏)。 */
const val TAG_METADATA_NEXT = "metadata-next"

/**
 * 「更新元数据」按钮(工作流 C 入口二,常驻底栏的第三槽)。
 *
 * 与 [TAG_METADATA_NEXT] 分开:两者在同一底栏同时存在,共用 tag 时
 * `onNodeWithTag` 多节点匹配直接失败 —— 且它们语义不同(一个是推进流程,
 * 一个是就地写盘终局)。
 */
const val TAG_METADATA_UPDATE = "metadata-update"

/**
 * 空工作区的显式空态(2026-10-19)。
 *
 * 真实 SAF 工作区可能**一卷都没有**:目录里没有任何图片,或所有图片都散在根目录
 * (按「每个直接含图片的目录 = 一个集合」的规则,根目录本身不构成卷)⇒ 上层传下来的
 * `volumes = emptyList()`。这条路径原先会在读取 `activeVolume` 时抛
 * `NoSuchElementException`(领域层 `volumes.first()`),整页崩掉。
 */
const val TAG_META_EMPTY = "library-meta-empty"

/** 元数据字段输入框(逐卷)。 */
fun metaFieldTag(field: MetaField) = "metadata-field-${field.name}"

/** 字段的"恢复建议值"按钮。 */
fun metaResetTag(field: MetaField) = "metadata-reset-${field.name}"

/** 字段的建议值 + 来源文本容器。 */
fun metaSuggestionTag(field: MetaField) = "metadata-suggestion-${field.name}"

/** 语言下拉框。 */
const val TAG_LANGUAGE_FIELD = "metadata-field-Language"

/** 步骤 2 切换到某卷的 chip。 */
fun volumeChipTag(id: String) = "metadata-volume-chip-$id"

/** 2 级卷行「全部 N 卷」入口(2026-10-23 起是原地展开,不再是 sheet 打开器)。 */
const val TAG_VOLUME_ALL = "metadata-volume-all"

/** 分组信息页（S3）顶部「全部接受建议」按钮。 */
const val TAG_META_ACCEPT_ALL_SUGGESTIONS = "metadata-accept-all-suggestions"

/** 分组信息页（S3）顶部「按目录结构获取」按钮。 */
const val TAG_META_FROM_DIR = "metadata-from-dir"

/** 分组信息页（S3）四个安静分组容器。 */
const val TAG_META_GROUP_IDENTITY = "metadata-group-identity"
const val TAG_META_GROUP_NUMBERING = "metadata-group-numbering"
const val TAG_META_GROUP_TAGS = "metadata-group-tags"
const val TAG_META_GROUP_OUTPUT = "metadata-group-output"

/** 标签编辑控件 testTag。 */
const val TAG_META_TAGS_INPUT = "metadata-tags-input"
const val TAG_META_TAGS_ADD = "metadata-tags-add"
const val TAG_META_TAGS_LIBRARY = "metadata-tags-library"
fun metaTagChipTag(name: String) = "metadata-tag-chip-$name"
fun metaTagQuickPickTag(name: String) = "metadata-tag-quick-$name"

/** 分组信息页（S3）默认折叠的扩展字段开关与内容区。 */
const val TAG_META_EXTENDED_TOGGLE = "metadata-extended-toggle"
const val TAG_META_EXTENDED_CONTENT = "metadata-extended-content"

/**
 * 工作流 B · 步骤 2:逐卷元数据(验收第 11、12、13 项)。
 *
 * 数据流严格单向(与工作流 A 的 NamingPage 同构):**UI 只调用领域纯函数**,
 * 不在这里算默认名、不在这里判语言合不合法。
 *
 * 四件事必须在界面上可见,否则对应的验收项就是空谈:
 *  1. 每个字段的**建议值 + 来源**(建议 ≠ 事实,HANDBOOK §6.1);
 *  2. 每个字段的**逐字段"恢复建议值"**入口;
 *  3. 语言为 [LangChoice.Unset] 时的 `errorText: 语言默认未设置，需人工确认`;
 *  4. 批量设置的**实际生效卷数**(`已设置到 N 卷 (跳过 M 卷逐项例外)`),
 *     而不是笼统的"已应用" —— 批量设置最危险的失败模式就是"以为全改了"。
 *
 * 状态模式与 `NamingPage` 一致:**本地状态权威 + 变更上报**;
 * `state ?: local` 那种写法会让上层的值冻结就地编辑(P4 实测踩过)。
 */
@Composable
fun MetadataPage(
    libraryState: LibraryState,
    onLibraryChange: (LibraryState) -> Unit,
    modifier: Modifier = Modifier,
    contentInsets: WindowInsets = pixFoldSafeDrawingInsets(),
    onNext: (() -> Unit)? = null,
    onBack: (() -> Unit)? = null,
    /**
     * 用户点底栏「更新元数据」（工作流 C，2026-10-26 规格 §8.2）。
     *
     * `null` = **不渲染这个入口**（默认值，既有测试零改动）。
     * 只在当前卷 `outputExists == true` 时出现，与库页入口同一条判据。
     */
       onUpdateMeta: ((ComicVolume) -> Unit)? = null,
    /** 卷芯片瀑布流展开态（与打包页共享，见 `LibrarySteps`）。 */
    waterfallExpanded: Boolean? = null,
    onWaterfallExpandedChange: ((Boolean) -> Unit)? = null,
    /** 是否显示顶部两级卷切换芯片行；图集工作台单卷嵌入时传 false。 */
    showVolumeSelector: Boolean = true,
    /** 是否显示底部批量设置区；图集工作台单卷嵌入时传 false。 */
    showBatchSection: Boolean = true,
    /** 是否启用 S3 三分组信息页布局（隐藏多卷 VolumeHeader 复选框卡片，增设顶部动作条与折叠扩展字段）。 */
    groupedLayout: Boolean = false,
    /** 是否在分组信息页内联渲染快捷动作条；双栏下移至左栏时传 false。 */
    showQuickActionBar: Boolean = true,
    /** 可选的表单区最大宽度（双栏宽屏下居中限宽如 `640.dp`）。 */
    maxContentWidth: Dp = Dp.Unspecified,
    /** 跨工作区常用标签库状态与写入回调。 */
    tagLibraryState: TagLibraryState = TagLibraryState(),
    onTagLibraryChange: (TagLibraryState) -> Unit = {},
) {
    // **必须带 key**(2026-10-22 修)。
    //
    // 无参 `remember` 只会在首次组合时用 `libraryState` 播种,之后上层把新状态传下来
    // (例如页签行的「按目录结构获取」改了当前卷的字段)时,本地副本仍是旧的 ⇒
    // **输入框看起来毫无反应**。这与 D2a 那轮「热切换工作区后白屏」是同一个成因:
    // 上层给新状态、下层 remember 不重新播种。
    //
    // 带 key 不会丢本地编辑:每次编辑都经 `update` 同步回上层,上层始终是最新的。
    var state by remember(libraryState) { mutableStateOf(libraryState) }
    fun update(next: LibraryState) {
        state = next
        onLibraryChange(next)
    }

    // 空工作区必须**先于**任何 `activeVolume` 读取判定(2026-10-19)。
    // 真实 SAF 扫描可能一卷都不产生:目录里没有图片,或图片全散在根目录(根目录本身不成卷)。
    // 此时 `LibraryState.activeVolume` 落到 `volumes.first()`,直接抛
    // `NoSuchElementException: List is empty.` —— 整页崩在组合期。
    // 领域层的那个定义由别的分支负责,这里只在 UI 层做防护:不读空列表、给出可见空态。
    val empty = libraryState.volumes.isEmpty()
    if (empty) {
        // 空态**不渲染「下一步」**:没有卷可编辑,推进过去只会把空列表继续传下去。
        // 但「返回」必须保留 —— 用户唯一的出路是退回去换一个目录。
        MetadataEmptyState(
            modifier = modifier,
            contentInsets = contentInsets,
            onBack = onBack,
        )
        return
    }

    val volume = state.activeVolume
    // 批量结果存**计数**而非成品文案 —— 成品文案要在组合里用 stringResource 解析,
    // 而回调不是 @Composable 上下文,取不到资源。按 rootPath 隔离，换工作区不留旧提示。
    var batchApplied by remember(libraryState.rootPath) { mutableStateOf<Pair<Int, Int>?>(null) }
    var extendedExpanded by remember(volume.id) { mutableStateOf(false) }
    var tagLibrarySheetOpen by remember(volume.id) { mutableStateOf(false) }

    val applyTags: (List<String>) -> Unit = { nextTags ->
        update(updateVolume(state, setMetaValue(volume, MetaField.Tags, MetaValue.Tags(nextTags))))
    }
    val addTagsAndRecord: (List<String>) -> Unit = { toAdd ->
        if (toAdd.isNotEmpty()) {
            applyTags(mergeAppendedTags(volume.tags, toAdd))
            onTagLibraryChange(recordTagUsage(tagLibraryState, toAdd))
        }
    }
    val removeVolumeTag: (String) -> Unit = { target ->
        applyTags(volume.tags.filterNot { it.equals(target, ignoreCase = true) })
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(contentInsets)
            .testTag(TAG_METADATA_PAGE),
    ) {
        // 2026-10-18 真机实测(P2):卷切换芯片原先作为 LazyColumn 的第一个 item,
        // 一次全屏 swipe 后 5 个芯片全部滚出视口(dump 内 content-desc 以「卷 」开头的
        // 节点数为 0)⇒ 换卷必须先回顶;且换卷后列表内容重建、滚动位置回到顶部,
        // 构成「换卷 → 回顶 → 再滚回原字段」的来回。
        // 故移出 LazyColumn 常驻于其上方 —— 结构与本步骤 3 的卷选择器一致
        // (`PackPreviewPage.kt` 的 FlowRow 也在 LazyColumn 之外)。
        // 附带效果:切卷时 LazyColumn 的 item key 全部不变,LazyListState 得以保留滚动位置。
        //
        // 2026-10-19 用户要求「打包漫画的元数据步骤也改下支持刚才的双层芯片选取」⇒
        // 由单级 [VolumeChipRow] 换成两级 [VolumeChipRows]。**2 级卷芯片与单本 1 级芯片
        // 沿用原来的 `volumeChipTag`** —— 既有 20 余处测试按它点卷,语义没变。
        if (showVolumeSelector) {
            VolumeChipRows(
                volumes = state.volumes,
                activeId = state.activeVolume.id,
                onSelect = { update(selectVolume(state, it)) },
                topTags = ChipRowTags(
                    selectorTag = TAG_VOLUME_SERIES_ROW,
                    chipTag = ::volumeGroupTag,
                    allEntryTag = TAG_VOLUME_GROUP_ALL,
                ),
                childTags = ChipRowTags(
                    selectorTag = TAG_VOLUME_SELECTOR,
                    chipTag = ::volumeChipTag,
                    allEntryTag = TAG_VOLUME_ALL,
                ),
                singleTopChipTag = ::volumeChipTag,
                topChipDescription = { group ->
                    if (group.isSeries) {
                        stringResource(R.string.meta_series_cd, group.name)
                    } else {
                        stringResource(R.string.meta_volume_chip_cd, group.members.first().id)
                    }
                },
                topChipLabel = { group ->
                    // 系列芯片显示组名 + 卷数;单本芯片显示卷标题(与 2 级行同一文案,
                    // 因为单本只有自己一卷,再标「1 卷」是噪声)。
                    if (group.isSeries) {
                        stringResource(R.string.meta_series_chip, group.name, group.members.size)
                    } else {
                        group.name
                    }
                },
                topAllEntryText = { n -> pluralStringResource(R.plurals.volume_group_all, n, n) },
                childChipDescription = { v -> stringResource(R.string.meta_volume_chip_cd, v.id) },
                childChipLabel = { v -> v.title.ifEmpty { v.id } },
                childAllEntryText = { n -> pluralStringResource(R.plurals.volume_all, n, n) },
                waterfallExpanded = waterfallExpanded,
                onWaterfallExpandedChange = onWaterfallExpandedChange,
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentAlignment = if (maxContentWidth != Dp.Unspecified) Alignment.TopCenter else Alignment.TopStart,
        ) {
            LazyColumn(
                modifier = Modifier
                    .then(if (maxContentWidth != Dp.Unspecified) Modifier.widthIn(max = maxContentWidth) else Modifier)
                    .fillMaxWidth()
                    .testTag(TAG_METADATA_LIST),
                contentPadding = PaddingValues(vertical = 4.dp),
            ) {
                if (groupedLayout) {
                    if (showQuickActionBar) {
                        item(key = "grouped-header") {
                            GroupedMetadataActionBar(
                                volume = volume,
                                onAcceptAll = {
                                    update(updateVolume(state, acceptAllSuggestions(volume)))
                                },
                                onApplyDirSuggestions = {
                                    update(updateVolume(state, applyDirMetaSuggestions(volume)))
                                },
                            )
                        }
                    }

                item(key = "group-identity") {
                    MetadataFieldGroupCard(
                        title = stringResource(R.string.workbench_meta_group_identity),
                        fields = IDENTITY_META_FIELDS,
                        volume = volume,
                        groupTag = TAG_META_GROUP_IDENTITY,
                        onVolumeUpdate = { updated -> update(updateVolume(state, updated)) },
                        tagLibraryState = tagLibraryState,
                        onAddTags = addTagsAndRecord,
                        onRemoveTag = removeVolumeTag,
                        onOpenTagLibrary = { tagLibrarySheetOpen = true },
                    )
                }

                item(key = "group-numbering") {
                    MetadataFieldGroupCard(
                        title = stringResource(R.string.workbench_meta_group_numbering),
                        fields = NUMBERING_META_FIELDS,
                        volume = volume,
                        groupTag = TAG_META_GROUP_NUMBERING,
                        onVolumeUpdate = { updated -> update(updateVolume(state, updated)) },
                        tagLibraryState = tagLibraryState,
                        onAddTags = addTagsAndRecord,
                        onRemoveTag = removeVolumeTag,
                        onOpenTagLibrary = { tagLibrarySheetOpen = true },
                    )
                }

                item(key = "group-tags") {
                    QuietSection(
                        modifier = Modifier
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                            .testTag(TAG_META_GROUP_TAGS),
                        contentPadding = PaddingValues(14.dp),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            TagsFieldHeader(
                                title = stringResource(R.string.workbench_meta_group_tags),
                                volume = volume,
                                onOpenLibrary = { tagLibrarySheetOpen = true },
                                onReset = { update(updateVolume(state, useSuggestion(volume, MetaField.Tags))) },
                            )
                            HairlineDivider()
                            TagsFieldBody(
                                volume = volume,
                                tagLibraryState = tagLibraryState,
                                onAddTags = addTagsAndRecord,
                                onRemoveTag = removeVolumeTag,
                            )
                        }
                    }
                }

                item(key = "group-output") {
                    MetadataFieldGroupCard(
                        title = stringResource(R.string.workbench_meta_group_output),
                        fields = OUTPUT_META_FIELDS,
                        volume = volume,
                        groupTag = TAG_META_GROUP_OUTPUT,
                        onVolumeUpdate = { updated -> update(updateVolume(state, updated)) },
                        tagLibraryState = tagLibraryState,
                        onAddTags = addTagsAndRecord,
                        onRemoveTag = removeVolumeTag,
                        onOpenTagLibrary = { tagLibrarySheetOpen = true },
                    )
                }

                item(key = "extended-fields") {
                    ExtendedFieldsSection(
                        volume = volume,
                        expanded = extendedExpanded,
                        onToggle = { extendedExpanded = !extendedExpanded },
                    )
                }
            } else {
                item(key = "volume-header") {
                    VolumeHeader(
                        volume = volume,
                        onToggleIncluded = { checked ->
                            update(setVolumeIncluded(state, volume.id, checked))
                        },
                    )
                }

                item(key = "fields") {
                    PixFoldSectionCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        contentPadding = PaddingValues(12.dp),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            TextFieldRow(
                                field = MetaField.Title,
                                value = volume.title,
                                volume = volume,
                                suggestionText = suggestionValue(volume.titleSug.value, volume.titleSug.source),
                                onValue = { update(updateVolume(state, setMetaValue(volume, MetaField.Title, MetaValue.Text(it)))) },
                                onReset = { update(updateVolume(state, useSuggestion(volume, MetaField.Title))) },
                            )
                            TextFieldRow(
                                field = MetaField.Series,
                                value = volume.series,
                                volume = volume,
                                suggestionText = suggestionValue(volume.seriesSug.value, volume.seriesSug.source),
                                onValue = { update(updateVolume(state, setMetaValue(volume, MetaField.Series, MetaValue.Text(it)))) },
                                onReset = { update(updateVolume(state, useSuggestion(volume, MetaField.Series))) },
                            )
                            TextFieldRow(
                                field = MetaField.Writer,
                                value = volume.writer,
                                volume = volume,
                                suggestionText = suggestionValue(volume.writerSug.value, volume.writerSug.source),
                                // 「按目录结构获取」已上移到**页签行**右侧(作用于当前卷全部字段,
                                // 不只作者) —— 用户 2026-10-22 裁决。本行只留「恢复建议值」。
                                onValue = { update(updateVolume(state, setMetaValue(volume, MetaField.Writer, MetaValue.Text(it)))) },
                                onReset = { update(updateVolume(state, useSuggestion(volume, MetaField.Writer))) },
                            )
                            VolumeNumberRow(
                                volume = volume,
                                onValue = { update(updateVolume(state, setMetaValue(volume, MetaField.Volume, MetaValue.Number(it)))) },
                                onReset = { update(updateVolume(state, useSuggestion(volume, MetaField.Volume))) },
                            )
                            LanguageRow(
                                volume = volume,
                                onChoice = { choice ->
                                    update(
                                        updateVolume(
                                            state,
                                            setMetaValue(
                                                volume,
                                                MetaField.Language,
                                                MetaValue.Language(choice),
                                            ),
                                        ),
                                    )
                                },
                                onReset = { update(updateVolume(state, useSuggestion(volume, MetaField.Language))) },
                            )
                            TagsFieldRow(
                                volume = volume,
                                tagLibraryState = tagLibraryState,
                                onAddTags = addTagsAndRecord,
                                onRemoveTag = removeVolumeTag,
                                onOpenLibrary = { tagLibrarySheetOpen = true },
                                onReset = { update(updateVolume(state, useSuggestion(volume, MetaField.Tags))) },
                            )
                            TextFieldRow(
                                field = MetaField.CbzName,
                                value = volume.cbzFileName,
                                volume = volume,
                                suggestionText = stringResource(
                                    R.string.meta_cbz_name_hint,
                                    defaultCbzName(volume),
                                ),
                                onValue = { update(updateVolume(state, setMetaValue(volume, MetaField.CbzName, MetaValue.Text(it)))) },
                                onReset = { update(updateVolume(state, useSuggestion(volume, MetaField.CbzName))) },
                            )
                            TextFieldRow(
                                field = MetaField.OutputDir,
                                value = volume.outputDir,
                                volume = volume,
                                suggestionText = stringResource(
                                    R.string.meta_output_dir_hint,
                                    volume.outputDirSug,
                                ),
                                onValue = { update(updateVolume(state, setMetaValue(volume, MetaField.OutputDir, MetaValue.Text(it)))) },
                                onReset = { update(updateVolume(state, useSuggestion(volume, MetaField.OutputDir))) },
                            )
                        }
                    }
                }
            }

            if (showBatchSection) {
                item(key = "batch") {
                    BatchSection(
                        applied = batchApplied,
                        onApply = { field, value, force ->
                            val (next, result) = batchApplyToLibrary(state, field, value, force)
                            update(next)
                            batchApplied = result.appliedCount to result.skippedCount
                        },
                    )
                }
            }
        }
        }

        // 底栏:左 = 返回上一步,右 = 下一步 打包计划(用户 2026-09-25 指定)。
        // 任一回调为 null 时不渲染底栏 —— 测试直接组合本页,底栏凭空出现会改变可视区域。
        // 第三槽「更新元数据」的判据：当前卷在磁盘上真有归档。
        val updateCb = onUpdateMeta?.takeIf { volume.outputExists }
        if (onBack != null || onNext != null || updateCb != null) {
            val back = onBack
            val next = onNext
            val backCd = stringResource(R.string.b_step_back_cd)
            val nextCd = stringResource(R.string.meta_next_cd)
            PageActionBar(
                leading = {
                    if (back != null) {
                        FilledTonalButton(
                            onClick = back,
                            shapes = ButtonDefaults.shapes(),
                            contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
                            modifier = Modifier
                                .testTag(TAG_B_STEP_BACK)
                                .semantics { contentDescription = backCd },
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_arrow_back),
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.b_step_back))
                        }
                    }
                },
                trailing = {
                    if (next != null) {
                        Button(
                            onClick = next,
                            shapes = ButtonDefaults.shapes(),
                            modifier = Modifier
                                .testTag(TAG_METADATA_NEXT)
                                .semantics { contentDescription = nextCd },
                        ) { Text(stringResource(R.string.meta_next)) }
                    }
                },
                // 工作流 C 入口二：走 extraContent 槽位（按钮行**下方**的整行按钮），
                // 而不是塞进 leading/trailing —— 那两个槽位的语义分别是「退回类」与
                // 「推进流程」，就地更新是**另一种终局**，挤进去会让人以为它也能推进。
                extraContent = {
                    if (updateCb != null) {
                        FilledTonalButton(
                            onClick = { updateCb(volume) },
                            shapes = ButtonDefaults.shapes(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag(TAG_METADATA_UPDATE),
                        ) { Text(stringResource(R.string.update_meta_action)) }
                    }
                },
            )
        }
    }

    if (tagLibrarySheetOpen) {
        TagLibrarySheet(
            selectedTags = volume.tags,
            libraryState = tagLibraryState,
            onToggleTag = { name ->
                val alreadySelected = volume.tags.any { it.equals(name, ignoreCase = true) }
                if (alreadySelected) {
                    removeVolumeTag(name)
                } else {
                    addTagsAndRecord(listOf(name))
                }
            },
            onAddSavedTags = { raw -> onTagLibraryChange(addSavedTags(tagLibraryState, raw)) },
            onRemoveSavedTag = { name -> onTagLibraryChange(removeSavedTag(tagLibraryState, name)) },
            onToggleFavorite = { name -> onTagLibraryChange(toggleFavoriteTag(tagLibraryState, name)) },
            onPromoteRecent = { name -> onTagLibraryChange(addSavedTags(tagLibraryState, listOf(name))) },
            onRemoveRecent = { name -> onTagLibraryChange(removeRecentTag(tagLibraryState, name)) },
            onDismiss = { tagLibrarySheetOpen = false },
        )
    }
}

/**
 * 空工作区时的整页替代内容。
 *
 * 与 `OrganizeSteps` 的 `EmptyWorkspace`、`SortAndPreviewPage` 的 `a_sort_empty` 空态
 * 同一立场:**状态错配必须可见,白屏/崩溃是最坏的失败模式**。
 *
 * 结构刻意与正常态同构(外层 `Column` 撑满 + 内边距 + `PageActionBar` 在列表之外),
 * 这样返回按钮落在与正常态完全相同的位置 —— 用户在两种状态下不用重新找它。
 * 「下一步」不渲染:没有卷可编辑,推进没有意义。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun MetadataEmptyState(
    modifier: Modifier,
    contentInsets: WindowInsets,
    onBack: (() -> Unit)?,
) {
    val raw = stringResource(R.string.b_meta_empty)
    val title = raw.substringBefore('\n')
    val subtitle = raw.substringAfter('\n', "")
    Column(
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(contentInsets)
            .testTag(TAG_METADATA_PAGE),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentAlignment = Alignment.Center,
        ) {
            PixFoldEmptyState(
                polygon = MaterialShapes.SoftBurst,
                iconRes = R.drawable.ic_edit_note,
                title = title,
                subtitle = subtitle,
                modifier = Modifier.testTag(TAG_META_EMPTY),
            )
        }

        // 底栏只保留返回槽位。渲染条件与正常态同形(`onBack != null` 才出现),
        // 这样「直接组合本页的测试」不会凭空多出一条底栏、改变可用区域。
        if (onBack != null) {
            val backCd = stringResource(R.string.b_step_back_cd)
            PageActionBar(
                leading = {
                    FilledTonalButton(
                        onClick = onBack,
                        shapes = ButtonDefaults.shapes(),
                        contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
                        modifier = Modifier
                            .testTag(TAG_B_STEP_BACK)
                            .semantics { contentDescription = backCd },
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_arrow_back),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.b_step_back))
                    }
                },
            )
        }
    }
}

/**
 * 卷头:目录 + 页数 + 待确认项 + "参与打包"开关。
 *
 * **为什么编辑页也要有 included 开关**:批量设置只作用于勾选的卷(验收第 13 项的语义边界),
 * 若这个开关只在步骤 1 存在,用户在步骤 2 改批量时无法就地调整作用范围。
 */
@Composable
private fun VolumeHeader(volume: ComicVolume, onToggleIncluded: (Boolean) -> Unit) {
    // 语义文案与非 composable lambda 里的文案先取出(`textOf` 是 @Composable)。
    val includeCd = stringResource(R.string.meta_include_cd, volume.id)
    val statusText = pluralStringResource(
        R.plurals.meta_volume_status,
        volume.pageCount,
        volume.pageCount,
        volume.overridden.size,
    )
    val conflictText = stringResource(
        R.string.meta_output_conflict,
        "${volume.outputDir}/${volume.cbzFileName}",
    )
    // 待确认项是**领域层给的 Msg 列表**(不能预先拼成字符串:语言要在渲染时才定),
    // `map` 必须内联 —— `joinToString` 的 transform 是普通 lambda,里面不能调 @Composable。
    val issuesText = volume.pendingIssues.map { textOf(it) }.joinToString(" / ")

    PixFoldSectionCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        contentPadding = PaddingValues(14.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = volume.dirPath,
                style = MaterialTheme.typography.titleMediumEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (volume.series.isNotEmpty()) {
                PixFoldStatusPill(
                    text = volume.series,
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = pixFoldSurfaceBorder(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(end = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(
                        checked = volume.included,
                        onCheckedChange = onToggleIncluded,
                        modifier = Modifier
                            .testTag(volumeIncludedTag(volume.id))
                            .semantics { contentDescription = includeCd },
                    )
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .weight(1f)
                            .padding(vertical = 8.dp),
                    )
                }
            }
            if (volume.outputExists) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.errorContainer,
                    border = pixFoldSurfaceBorder(),
                ) {
                    Text(
                        text = conflictText,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }
            if (volume.pendingIssues.isNotEmpty()) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    border = pixFoldSurfaceBorder(),
                ) {
                    Text(
                        text = stringResource(R.string.meta_pending_prefix) + issuesText,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                            .testTag(TAG_PENDING_ISSUES),
                    )
                }
            }
        }
    }
}

/**
 * 「建议：值（来源）」里的**值部分**：来源为空时只给值、不套一对空括号；
 * 值为 null/空白时用「无」占位（2026-12-07 用户：建议为「无」时不要后面跟空的 ()）。
 */
@Composable
private fun suggestionValue(value: String?, source: String): String {
    val shown = value?.takeIf { it.isNotBlank() } ?: stringResource(R.string.meta_no_value)
    return if (source.isBlank()) {
        shown
    } else {
        stringResource(R.string.meta_suggestion_with_source, shown, source)
    }
}

/**
 * 单个文本字段:标签 + 输入框 + 建议来源 + 恢复建议值。
 *
 * 建议文本**始终可见**(验收第 11 项:建议值带来源),而不是只在悬停/展开时才出现 ——
 * 手机上"悬停"根本不存在。
 */
@Composable
private fun TextFieldRow(
    field: MetaField,
    value: String,
    volume: ComicVolume,
    suggestionText: String,
    onValue: (String) -> Unit,
    onReset: () -> Unit,
    extraHint: String? = null,
    extraAction: (@Composable () -> Unit)? = null,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        // 字段名来自领域枚举的 textKey(不是成品字符串);`testTag` 用 `field.name` 保持语言无关。
        val fieldLabel = textOf(field.textKey)
        val resetCd = stringResource(R.string.meta_reset_cd, fieldLabel)
        // **空值就在这一格标红**(2026-10-22 用户原话:「我说的不是顶部的待确认,
        // 而是卷号那样空值的红色警告」)。判据来自 `volume.pendingIssueOf(field)`,
        // 与页头汇总共用同一份映射 —— 两处各写一份的话迟早出现
        // 「页头说标题缺失、标题框却不标红」这种用户看得见的分歧。
        val pending = volume.pendingIssueOf(field)
        val pendingText = pending?.let { textOf(it) }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            OutlinedTextField(
                value = value,
                // **不用 `singleLine = true`**:单行输入框在文本超宽时只能横向滚动,
                // 而 Compose 的拖拽选择手柄拖动时**不会**驱动这个横向滚动 ——
                // 用户把光标拖到输入框右边缘就再也拖不动,视口外的那半截文字只能靠
                // 输入法的左右移动键够到(用户 2026-10-20 报告的就是这个现象)。
                //
                // 改成多行软换行后,长文本折行显示、每个字符都落在视口内,
                // 拖拽手柄自然能拖到任意位置。换行符本身仍然禁止(见 onValueChange),
                // 因为文件名/元数据里出现换行会破坏 `<Title>` 这类单值标签。
                onValueChange = { onValue(it.replace("\n", "").replace("\r", "")) },
                label = { Text(fieldLabel) },
                maxLines = META_FIELD_MAX_LINES,
                isError = pending != null,
                supportingText = pendingText?.let { text -> { Text(text) } },
                modifier = Modifier
                    .weight(1f)
                    .testTag(metaFieldTag(field)),
            )
            extraAction?.invoke()
            MetaActionButton(
                icon = ImageVector.vectorResource(R.drawable.ic_undo),
                description = resetCd,
                onClick = onReset,
                tag = metaResetTag(field),
                enabled = !unchangedFromSuggestion(volume, field),
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.meta_suggestion_prefix, suggestionText),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .padding(start = 4.dp)
                .testTag(metaSuggestionTag(field)),
        )
        if (extraHint != null) {
            Text(
                text = extraHint,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp),
            )
        }
    }
}

/** Number 字段:只接受数字(空 = 不设置)。 */
@Composable
private fun VolumeNumberRow(
    volume: ComicVolume,
    onValue: (Int?) -> Unit,
    onReset: () -> Unit,
) {
    val suggested = volume.volumeSug.value
    // 卷号字段名与「卷号缺失」提示都来自领域键 —— 后者原是 `PENDING_VOLUME` 常量,
    // 已并入 `TextKey.PendingVolume`(领域不再导出成品字符串)。
    val volumeLabel = textOf(MetaField.Volume.textKey)
    val pendingVolume = textOf(TextKey.PendingVolume)
    val resetCd = stringResource(R.string.meta_reset_cd, volumeLabel)
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            OutlinedTextField(
                value = volume.volume?.toString().orEmpty(),
                onValueChange = { text ->
                    val digits = text.filter { it.isDigit() }
                    // 退格到空 = 明确"没有卷号"(待确认项随之出现)；
                    // 超出 Int 上限的粘贴溢出直接忽略，避免把原本合法的卷号误清空为 null。
                    if (digits.isEmpty()) {
                        onValue(null)
                    } else {
                        digits.toIntOrNull()?.let(onValue)
                    }
                },
                label = { Text(volumeLabel) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                isError = volume.volume == null,
                supportingText = if (volume.volume == null) {
                    { Text(pendingVolume) }
                } else {
                    null
                },
                modifier = Modifier
                    .weight(1f)
                    .testTag(metaFieldTag(MetaField.Volume)),
            )
            MetaActionButton(
                icon = ImageVector.vectorResource(R.drawable.ic_undo),
                description = resetCd,
                onClick = onReset,
                tag = metaResetTag(MetaField.Volume),
                enabled = !unchangedFromSuggestion(volume, MetaField.Volume),
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = stringResource(
                R.string.meta_suggestion_prefix,
                suggestionValue(suggested?.toString(), volume.volumeSug.source),
            ),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .padding(start = 4.dp)
                .testTag(metaSuggestionTag(MetaField.Volume)),
        )
    }
}

/**
 * 语言字段(验收第 12 项):默认「未设置（需确认）」必须人工确认,支持逐卷不同,
 * 且"不写入标签"是**独立选项**。
 *
 * `Unset` 时用 `isError` + `supportingText` 明确提示 —— 语言不是可以放心自动推断的字段
 * (HANDBOOK §4 工作流 B 原文)。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LanguageRow(
    volume: ComicVolume,
    onChoice: (LangChoice) -> Unit,
    onReset: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val languageLabel = textOf(MetaField.Language.textKey)
    // 「恢复建议值 LanguageISO」里的 LanguageISO 是 ComicInfo.xml 的**标签名**,不翻译,
    // 故这里刻意用 `domain_meta_field_language`(`translatable="false"`)而非界面语言。
    val resetCd = stringResource(R.string.meta_reset_cd, languageLabel)
    val currentLabel = textOf(volume.language.textKey)

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            ExposedDropdownMenuBox(
                expanded = expanded,
                onExpandedChange = { expanded = it },
                modifier = Modifier.weight(1f),
            ) {
                OutlinedTextField(
                    value = currentLabel,
                    onValueChange = {},
                    readOnly = true,
                    label = { Text(languageLabel) },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                    modifier = Modifier
                        .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                        .fillMaxWidth()
                        .testTag(TAG_LANGUAGE_FIELD),
                )
                ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    LangChoice.entries.forEach { choice ->
                        DropdownMenuItem(
                            text = { Text(textOf(choice.textKey)) },
                            onClick = {
                                onChoice(choice)
                                expanded = false
                            },
                        )
                    }
                }
            }
            MetaActionButton(
                icon = ImageVector.vectorResource(R.drawable.ic_undo),
                description = resetCd,
                onClick = onReset,
                tag = metaResetTag(MetaField.Language),
                enabled = !unchangedFromSuggestion(volume, MetaField.Language),
            )
        }

        Spacer(Modifier.height(4.dp))
        Text(
            text = stringResource(
                R.string.meta_suggestion_prefix,
                suggestionValue(volume.langSug.value, volume.langSug.source),
            ),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .padding(start = 4.dp)
                .testTag(metaSuggestionTag(MetaField.Language)),
        )
    }
}

/**
 * 批量设置区(验收第 13 项)。
 *
 * **必须显示实际生效数量**:批量设置会跳过被人工改过的字段(逐项例外),
 * 若只提示"已应用",用户要到计划页才会发现有的卷没变。
 * `强制覆盖逐项例外` 开关给需要"全改"的场景一个显式出口(默认关闭)。
 */
@Composable
private fun BatchSection(
    applied: Pair<Int, Int>?,
    onApply: (MetaField, MetaValue, Boolean) -> Unit,
) {
    var field by remember { mutableStateOf(MetaField.Series) }
    var text by remember { mutableStateOf("") }
    var force by remember { mutableStateOf(false) }

    // 计数 → 文案在**组合里**解析(回调里取不到 stringResource,故状态只存计数)。
    val message = applied?.let { (count, skipped) ->
        if (skipped > 0) {
            pluralStringResource(R.plurals.meta_batch_applied_skipped, count, count, skipped)
        } else {
            pluralStringResource(R.plurals.meta_batch_applied, count, count)
        }
    }
    val valueLabel = stringResource(R.string.meta_batch_value_label)
    val applyCd = stringResource(R.string.meta_batch_apply_cd)
    val forceCd = stringResource(R.string.meta_batch_force_cd)

    PixFoldSectionCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .testTag(TAG_BATCH_ROW),
        contentPadding = PaddingValues(14.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.meta_batch_title),
                style = MaterialTheme.typography.titleMediumEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
            )
            // 批量字段芯片行:同样改 FlowRow(3 个字段在 361dp 下本就会挤到边缘,
            // 与卷切换行/集合行同源缺陷)。
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                // 只开放文本类字段给批量(Number/Language 的取值形态不同,留给逐卷编辑器,
                // 避免把"批量语言"做成能一键把整库设成同一个语言的静默覆盖入口)
                listOf(MetaField.Series, MetaField.Writer, MetaField.OutputDir).forEach { f ->
                    val fLabel = textOf(f.textKey)
                    val fCd = stringResource(R.string.meta_batch_field_cd, fLabel)
                    FilterChip(
                        selected = field == f,
                        onClick = { field = f },
                        label = { Text(fLabel) },
                        modifier = Modifier
                            .testTag("$TAG_BATCH_FIELD-${f.name}")
                            .semantics { contentDescription = fCd },
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                OutlinedTextField(
                    value = text,
                    // 与字段编辑器同因:单行横向滚动下拖拽手柄够不到视口外的字符
                    onValueChange = { text = it.replace("\n", "").replace("\r", "") },
                    label = { Text(valueLabel) },
                    maxLines = META_FIELD_MAX_LINES,
                    modifier = Modifier
                        .weight(1f)
                        .testTag(TAG_BATCH_VALUE),
                )
                FilledTonalButton(
                    onClick = { onApply(field, MetaValue.Text(text), force) },
                    shapes = ButtonDefaults.shapes(),
                    enabled = text.isNotEmpty(),
                    modifier = Modifier
                        .testTag(TAG_BATCH_APPLY)
                        .semantics { contentDescription = applyCd },
                ) { Text(stringResource(R.string.meta_batch_apply)) }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                FilterChip(
                    selected = force,
                    onClick = { force = !force },
                    label = {
                        Text(
                            stringResource(
                                if (force) R.string.meta_batch_force_on else R.string.meta_batch_force_off,
                            ),
                        )
                    },
                    modifier = Modifier
                        .testTag(TAG_BATCH_FORCE)
                        .semantics { contentDescription = forceCd },
                )
            }
            if (message != null) {
                PixFoldStatusPill(
                    text = message,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.testTag(TAG_BATCH_RESULT),
                )
            }
        }
    }
}

/**
 * S3 分组信息页顶部轻量动作条：待确认摘要 +「全部接受建议」+ 按需出现的「按目录结构获取」。
 */
@Composable
internal fun GroupedMetadataActionBar(
    volume: ComicVolume,
    onAcceptAll: () -> Unit,
    onApplyDirSuggestions: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val hasDeviations = hasAnyDeviatedSuggestion(volume)
    val hasDirHints = hasAnyDirSuggestion(volume)
    val issuesText = volume.pendingIssues.map { textOf(it) }.joinToString(" / ")

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (volume.pendingIssues.isNotEmpty()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.tertiaryContainer,
                border = pixFoldSurfaceBorder(),
            ) {
                Text(
                    text = stringResource(R.string.meta_pending_prefix) + issuesText,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier = Modifier
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .testTag(TAG_PENDING_ISSUES),
                )
            }
        }

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            FilledTonalButton(
                onClick = onAcceptAll,
                enabled = hasDeviations,
                shapes = ButtonDefaults.shapes(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag(TAG_META_ACCEPT_ALL_SUGGESTIONS),
            ) {
                Text(
                    text = stringResource(R.string.workbench_meta_accept_all_suggestions),
                    maxLines = 1,
                    softWrap = false,
                )
            }
            if (hasDirHints) {
                FilledTonalButton(
                    onClick = onApplyDirSuggestions,
                    shapes = ButtonDefaults.shapes(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag(TAG_META_FROM_DIR),
                ) {
                    Text(
                        text = stringResource(R.string.workbench_meta_from_dir),
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
    }
}

/**
 * S3 安静分组卡片：单层 [QuietSection] + 标题 + 组内 [HairlineDivider] 分隔的字段行。
 */
@Composable
private fun MetadataFieldGroupCard(
    title: String,
    fields: List<MetaField>,
    volume: ComicVolume,
    groupTag: String,
    onVolumeUpdate: (ComicVolume) -> Unit,
    tagLibraryState: TagLibraryState,
    onAddTags: (List<String>) -> Unit,
    onRemoveTag: (String) -> Unit,
    onOpenTagLibrary: () -> Unit,
) {
    QuietSection(
        modifier = Modifier
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .testTag(groupTag),
        contentPadding = PaddingValues(14.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmallEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
            )
            HairlineDivider()
            fields.forEachIndexed { index, field ->
                if (index > 0) {
                    Spacer(Modifier.height(2.dp))
                }
                MetaFieldEditorRow(
                    field = field,
                    volume = volume,
                    onVolumeUpdate = onVolumeUpdate,
                    tagLibraryState = tagLibraryState,
                    onAddTags = onAddTags,
                    onRemoveTag = onRemoveTag,
                    onOpenTagLibrary = onOpenTagLibrary,
                )
            }
        }
    }
}

@Composable
private fun MetaFieldEditorRow(
    field: MetaField,
    volume: ComicVolume,
    onVolumeUpdate: (ComicVolume) -> Unit,
    tagLibraryState: TagLibraryState,
    onAddTags: (List<String>) -> Unit,
    onRemoveTag: (String) -> Unit,
    onOpenTagLibrary: () -> Unit,
) {
    when (field) {
        MetaField.Title -> TextFieldRow(
            field = MetaField.Title,
            value = volume.title,
            volume = volume,
            suggestionText = suggestionValue(volume.titleSug.value, volume.titleSug.source),
            onValue = { onVolumeUpdate(setMetaValue(volume, MetaField.Title, MetaValue.Text(it))) },
            onReset = { onVolumeUpdate(useSuggestion(volume, MetaField.Title)) },
        )

        MetaField.Series -> TextFieldRow(
            field = MetaField.Series,
            value = volume.series,
            volume = volume,
            suggestionText = suggestionValue(volume.seriesSug.value, volume.seriesSug.source),
            onValue = { onVolumeUpdate(setMetaValue(volume, MetaField.Series, MetaValue.Text(it))) },
            onReset = { onVolumeUpdate(useSuggestion(volume, MetaField.Series)) },
        )

        MetaField.Writer -> TextFieldRow(
            field = MetaField.Writer,
            value = volume.writer,
            volume = volume,
            suggestionText = suggestionValue(volume.writerSug.value, volume.writerSug.source),
            onValue = { onVolumeUpdate(setMetaValue(volume, MetaField.Writer, MetaValue.Text(it))) },
            onReset = { onVolumeUpdate(useSuggestion(volume, MetaField.Writer)) },
        )

        MetaField.Volume -> VolumeNumberRow(
            volume = volume,
            onValue = { onVolumeUpdate(setMetaValue(volume, MetaField.Volume, MetaValue.Number(it))) },
            onReset = { onVolumeUpdate(useSuggestion(volume, MetaField.Volume)) },
        )

        MetaField.Language -> LanguageRow(
            volume = volume,
            onChoice = { choice ->
                onVolumeUpdate(setMetaValue(volume, MetaField.Language, MetaValue.Language(choice)))
            },
            onReset = { onVolumeUpdate(useSuggestion(volume, MetaField.Language)) },
        )

        MetaField.CbzName -> TextFieldRow(
            field = MetaField.CbzName,
            value = volume.cbzFileName,
            volume = volume,
            suggestionText = stringResource(R.string.meta_cbz_name_hint, defaultCbzName(volume)),
            onValue = { onVolumeUpdate(setMetaValue(volume, MetaField.CbzName, MetaValue.Text(it))) },
            onReset = { onVolumeUpdate(useSuggestion(volume, MetaField.CbzName)) },
        )

        MetaField.OutputDir -> TextFieldRow(
            field = MetaField.OutputDir,
            value = volume.outputDir,
            volume = volume,
            suggestionText = stringResource(R.string.meta_output_dir_hint, volume.outputDirSug),
            onValue = { onVolumeUpdate(setMetaValue(volume, MetaField.OutputDir, MetaValue.Text(it))) },
            onReset = { onVolumeUpdate(useSuggestion(volume, MetaField.OutputDir)) },
        )

        MetaField.Tags -> TagsFieldRow(
            volume = volume,
            tagLibraryState = tagLibraryState,
            onAddTags = onAddTags,
            onRemoveTag = onRemoveTag,
            onOpenLibrary = onOpenTagLibrary,
            onReset = { onVolumeUpdate(useSuggestion(volume, MetaField.Tags)) },
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun TagsFieldHeader(
    title: String,
    volume: ComicVolume,
    onOpenLibrary: () -> Unit,
    onReset: () -> Unit,
) {
    val fieldLabel = textOf(MetaField.Tags.textKey)
    val resetCd = stringResource(R.string.meta_reset_cd, fieldLabel)
    val libraryCd = stringResource(R.string.meta_tags_library_cd)
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmallEmphasized,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        FilledTonalButton(
            onClick = onOpenLibrary,
            shapes = ButtonDefaults.shapes(),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            modifier = Modifier
                .heightIn(min = 48.dp)
                .testTag(TAG_META_TAGS_LIBRARY)
                .semantics { contentDescription = libraryCd },
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_bookmarks),
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = stringResource(R.string.meta_tags_library_btn),
                maxLines = 1,
                softWrap = false,
            )
        }
        MetaActionButton(
            icon = ImageVector.vectorResource(R.drawable.ic_undo),
            description = resetCd,
            onClick = onReset,
            tag = metaResetTag(MetaField.Tags),
            enabled = !unchangedFromSuggestion(volume, MetaField.Tags),
        )
    }
}

@Composable
private fun TagsFieldBody(
    volume: ComicVolume,
    tagLibraryState: TagLibraryState,
    onAddTags: (List<String>) -> Unit,
    onRemoveTag: (String) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        TagChipsEditor(
            tags = volume.tags,
            libraryState = tagLibraryState,
            onAddTags = onAddTags,
            onRemoveTag = onRemoveTag,
            inputTag = TAG_META_TAGS_INPUT,
            addButtonTag = TAG_META_TAGS_ADD,
            chipTag = ::metaTagChipTag,
            quickPickTag = ::metaTagQuickPickTag,
            resetKey = volume.id,
        )
        Text(
            text = stringResource(
                R.string.meta_suggestion_prefix,
                suggestionValue(
                    volume.tagsSug.value?.joinToString(", ")?.ifBlank { null },
                    volume.tagsSug.source,
                ),
            ),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .padding(start = 4.dp)
                .testTag(metaSuggestionTag(MetaField.Tags)),
        )
    }
}

@Composable
private fun TagsFieldRow(
    volume: ComicVolume,
    tagLibraryState: TagLibraryState,
    onAddTags: (List<String>) -> Unit,
    onRemoveTag: (String) -> Unit,
    onOpenLibrary: () -> Unit,
    onReset: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        TagsFieldHeader(
            title = stringResource(R.string.meta_tags_label),
            volume = volume,
            onOpenLibrary = onOpenLibrary,
            onReset = onReset,
        )
        TagsFieldBody(
            volume = volume,
            tagLibraryState = tagLibraryState,
            onAddTags = onAddTags,
            onRemoveTag = onRemoveTag,
        )
    }
}

/**
 * S3 默认折叠的扩展字段说明行（如实交代写入范围、自动 PageCount 与已保留原包标签清单）。
 */
@Composable
private fun ExtendedFieldsSection(
    volume: ComicVolume,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    QuietSection(
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
        contentPadding = PaddingValues(0.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clickable(role = Role.Button, onClick = onToggle)
                .padding(horizontal = 14.dp, vertical = 12.dp)
                .testTag(TAG_META_EXTENDED_TOGGLE),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.workbench_meta_extended_title),
                style = MaterialTheme.typography.titleSmallEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Icon(
                painter = painterResource(R.drawable.ic_chevron_right),
                contentDescription = null,
                tint = if (expanded) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier
                    .size(20.dp)
                    .rotate(if (expanded) 90f else 0f),
            )
        }
        if (expanded) {
            HairlineDivider(modifier = Modifier.padding(horizontal = 14.dp))
            val srcPageCount = volume.sourcePageCount
            val pageCountLine = when {
                volume.pageCount > 0 -> stringResource(
                    R.string.workbench_meta_extended_pagecount_auto,
                    volume.pageCount,
                )
                srcPageCount != null && srcPageCount > 0 -> stringResource(
                    R.string.workbench_meta_extended_pagecount_source,
                    srcPageCount,
                )
                else -> stringResource(R.string.workbench_meta_extended_pagecount_none)
            }
            val preservedNames = remember(volume.extraComicInfoElements) {
                volume.extraComicInfoElements.map { it.localName }.distinct()
            }
            val preservedLine = if (preservedNames.isNotEmpty()) {
                stringResource(
                    R.string.workbench_meta_extended_preserved_tags,
                    preservedNames.joinToString(", "),
                )
            } else {
                stringResource(R.string.workbench_meta_extended_no_preserved)
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp)
                    .testTag(TAG_META_EXTENDED_CONTENT),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = stringResource(R.string.workbench_meta_extended_summary),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = pageCountLine,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = preservedLine,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
