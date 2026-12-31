package com.cyanix.pixfold.ui.bench

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import com.cyanix.pixfold.domain.bench.BatchMetaDraft
import com.cyanix.pixfold.domain.bench.BatchMetaTagsMode
import com.cyanix.pixfold.domain.bench.DeliveryEndpoint
import com.cyanix.pixfold.domain.bench.SavedTag
import com.cyanix.pixfold.domain.bench.TagLibraryState
import com.cyanix.pixfold.domain.bench.WorkbenchTab
import com.cyanix.pixfold.domain.comic.comicVolumesFrom
import com.cyanix.pixfold.domain.library.libraryStateOf
import com.cyanix.pixfold.domain.model.ComicVolume
import com.cyanix.pixfold.domain.model.ImageCollection
import com.cyanix.pixfold.domain.model.NamingState
import com.cyanix.pixfold.domain.model.PreservedXmlElement
import com.cyanix.pixfold.domain.model.SourceItem
import com.cyanix.pixfold.domain.model.Suggestion
import com.cyanix.pixfold.domain.naming.namingSchemeSeedOf
import com.cyanix.pixfold.domain.organize.organizeStateOf
import com.cyanix.pixfold.domain.settings.AccentChoice
import com.cyanix.pixfold.domain.settings.PixFoldSettings
import com.cyanix.pixfold.domain.settings.ThemeMode
import com.cyanix.pixfold.ui.LivePreviewConfig
import com.cyanix.pixfold.ui.PixFoldNativeTestHost
import com.cyanix.pixfold.ui.PixFoldUiTestDefaults
import com.cyanix.pixfold.ui.library.MetadataPage
import com.cyanix.pixfold.ui.library.TAG_METADATA_LIST
import com.cyanix.pixfold.ui.library.TAG_META_EXTENDED_CONTENT
import com.cyanix.pixfold.ui.library.TAG_META_EXTENDED_TOGGLE
import com.cyanix.pixfold.ui.library.TAG_META_GROUP_TAGS
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assume
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * r14 图片格式、`<Tags>` / `<PageCount>` 元数据与常用标签库离线双主题预览套件
 * （受 `-Dpixfold.preview.outDir` 门控，不污染既有黄金图）。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = PixFoldUiTestDefaults.QUALIFIER_ZH_PHONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class R14FormatAndMetaRenderTest {

    @get:Rule
    val rule = createComposeRule()

    private val pureBlackSettings = PixFoldSettings(
        themeMode = ThemeMode.Dark,
        accent = AccentChoice.Default,
        pureBlack = true,
    )

    private val lightSettings = PixFoldSettings(
        themeMode = ThemeMode.Light,
        accent = AccentChoice.Default,
        pureBlack = false,
    )

    @Before
    fun requirePreviewOutDir() {
        Assume.assumeTrue(
            "R14 previews render only when ${LivePreviewConfig.PROP_OUT_DIR} is set",
            !System.getProperty(LivePreviewConfig.PROP_OUT_DIR).isNullOrBlank(),
        )
    }

    @Test
    fun render_r14_info_tags_card() {
        val volume = sampleTaggedVolume()
        val libraryState = sampleTagLibraryState()
        val state = libraryStateOf(rootPath = "test", volumes = listOf(volume))
        captureBothThemes(
            baseName = "r14_info_tags_card",
            setup = {
                rule.onNodeWithTag(TAG_METADATA_LIST)
                    .performScrollToNode(hasTestTag(TAG_META_EXTENDED_TOGGLE))
                rule.onNodeWithTag(TAG_META_EXTENDED_TOGGLE).performClick()
                rule.waitForIdle()
                rule.onNodeWithTag(TAG_METADATA_LIST)
                    .performScrollToNode(hasTestTag(TAG_META_GROUP_TAGS))
                rule.waitForIdle()
            },
        ) {
            MetadataPage(
                libraryState = state,
                onLibraryChange = {},
                showVolumeSelector = false,
                showBatchSection = false,
                groupedLayout = true,
                tagLibraryState = libraryState,
                onTagLibraryChange = {},
            )
        }
    }

    @Test
    fun render_r14_extended_fields() {
        val volume = sampleTaggedVolume()
        val libraryState = sampleTagLibraryState()
        val state = libraryStateOf(rootPath = "test", volumes = listOf(volume))
        captureBothThemes(
            baseName = "r14_extended_fields",
            setup = {
                rule.onNodeWithTag(TAG_METADATA_LIST)
                    .performScrollToNode(hasTestTag(TAG_META_EXTENDED_TOGGLE))
                rule.onNodeWithTag(TAG_META_EXTENDED_TOGGLE).performClick()
                rule.waitForIdle()
                rule.onNodeWithTag(TAG_METADATA_LIST)
                    .performScrollToNode(hasTestTag(TAG_META_EXTENDED_CONTENT))
                rule.waitForIdle()
            },
        ) {
            MetadataPage(
                libraryState = state,
                onLibraryChange = {},
                showVolumeSelector = false,
                showBatchSection = false,
                groupedLayout = true,
                tagLibraryState = libraryState,
                onTagLibraryChange = {},
            )
        }
    }

    @Test
    fun render_r14_tag_library_sheet() {
        val libraryState = sampleTagLibraryState()
        captureBothThemes(
            baseName = "r14_tag_library_sheet",
            captureTag = TAG_TAG_LIBRARY_SHEET,
        ) {
            TagLibrarySheet(
                selectedTags = listOf("全彩", "短篇"),
                libraryState = libraryState,
                onToggleTag = {},
                onAddSavedTags = {},
                onRemoveSavedTag = {},
                onToggleFavorite = {},
                onPromoteRecent = {},
                onRemoveRecent = {},
                onDismiss = {},
            )
        }
    }

    @Test
    fun render_r14_batch_meta_tags() {
        val v1 = sampleTaggedVolume()
        val v2 = v1.copy(id = "r14-vol-2", title = "第二卷")
        val libraryState = sampleTagLibraryState()
        val draft = BatchMetaDraft(
            tags = listOf("全彩", "单行本"),
            tagsMode = BatchMetaTagsMode.Append,
        )
        captureBothThemes(
            baseName = "r14_batch_meta_tags",
            setup = {
                rule.onNodeWithTag(TAG_BATCH_META_TAGS_SECTION).performScrollTo()
                rule.waitForIdle()
            },
        ) {
            BatchMetaEditPanel(
                selectedVolumes = listOf(v1, v2),
                initialDraft = draft,
                tagLibraryState = libraryState,
                onTagLibraryChange = {},
                onApply = { _, _ -> },
                onDismiss = {},
            )
        }
    }

    @Test
    @Config(sdk = [36], qualifiers = "zh-rCN-w794dp-h361dp-560dpi")
    fun render_r14_landscape_info_tags() {
        val (col, volume) = sampleCollectionAndVolume()
        val libraryState = sampleTagLibraryState()
        captureBothThemes(
            baseName = "r14_landscape_info_tags",
            setup = {
                rule.onNodeWithTag(TAG_METADATA_LIST)
                    .performScrollToNode(hasTestTag(TAG_META_GROUP_TAGS))
                rule.waitForIdle()
            },
        ) {
            CollectionWorkbenchScreen(
                collection = col,
                volume = volume,
                rootPath = "test",
                organizeState = organizeStateOf(listOf(col)),
                onOrganizeStateChange = {},
                namingState = NamingState(namingSchemeSeedOf(listOf(col))),
                onNamingStateChange = {},
                endpoint = DeliveryEndpoint.PackToCbz,
                onEndpointChange = {},
                onVolumeChange = {},
                onBack = {},
                initialTab = WorkbenchTab.Info,
                tagLibraryState = libraryState,
                onTagLibraryChange = {},
                contentInsets = WindowInsets(left = 40.dp, top = 40.dp),
            )
        }
    }

    private fun sampleCollectionAndVolume(): Pair<ImageCollection, ComicVolume> {
        val pages = (1..24).map { idx ->
            SourceItem(
                id = "r14-p-$idx",
                collectionId = "r14-vol-1",
                dir = "Series_01",
                baseName = "page_${idx.toString().padStart(3, '0')}",
                ext = "jpg",
                sizeBytes = 2048L,
                modifiedEpochMillis = 1_734_600_000_000L + idx,
                createdEpochMillis = null,
                seed = idx,
            )
        }
        val col = ImageCollection("r14-vol-1", "第01卷", "Series_01", pages)
        val base = comicVolumesFrom(listOf(col), "test", { false }).single()
        val volume = base.copy(
            title = "示例作品 第01卷",
            series = "示例系列",
            writer = "示例作者",
            volume = 1,
            cbzFileName = "示例作品 第01卷.cbz",
            tagsSug = Suggestion(listOf("全彩", "原包标签"), "ComicInfo.xml"),
            tags = listOf("全彩", "短篇"),
            extraComicInfoElements = listOf(
                PreservedXmlElement("summary", "<Summary>保留简介</Summary>"),
                PreservedXmlElement("pages", "<Pages><Page Image=\"0\" Type=\"FrontCover\" /></Pages>"),
            ),
            sourcePageCount = 24,
            comicInfoProbed = true,
        )
        return col to volume
    }

    private fun sampleTaggedVolume(): ComicVolume = sampleCollectionAndVolume().second

    private fun sampleTagLibraryState(): TagLibraryState = TagLibraryState(
        savedTags = listOf(
            SavedTag("全彩", isFavorite = true, lastUsedAtEpochMs = 5_000L, createdAtEpochMs = 1_000L),
            SavedTag("无修", isFavorite = true, lastUsedAtEpochMs = 4_000L, createdAtEpochMs = 1_000L),
            SavedTag("单行本", isFavorite = false, lastUsedAtEpochMs = 3_500L, createdAtEpochMs = 1_000L),
            SavedTag("汉化", isFavorite = false, lastUsedAtEpochMs = 3_000L, createdAtEpochMs = 1_000L),
            SavedTag("合集", isFavorite = false, lastUsedAtEpochMs = 2_000L, createdAtEpochMs = 1_000L),
        ),
        recentTags = listOf("短篇", "番外"),
    )

    private fun captureBothThemes(
        baseName: String,
        captureTag: String? = null,
        setup: () -> Unit = {},
        content: @Composable (PixFoldSettings) -> Unit,
    ) {
        var settings by mutableStateOf(pureBlackSettings)
        rule.setContent {
            PixFoldNativeTestHost(settings = settings) {
                content(settings)
            }
        }
        rule.waitForIdle()
        setup()
        if (captureTag != null) {
            rule.onNodeWithTag(captureTag).captureRoboImage(
                filePath = LivePreviewConfig.snapshotPath("${baseName}_pure_black"),
            )
        } else {
            rule.onRoot().captureRoboImage(
                filePath = LivePreviewConfig.snapshotPath("${baseName}_pure_black"),
            )
        }

        settings = lightSettings
        rule.waitForIdle()
        if (captureTag != null) {
            rule.onNodeWithTag(captureTag).captureRoboImage(
                filePath = LivePreviewConfig.snapshotPath("${baseName}_light"),
            )
        } else {
            rule.onRoot().captureRoboImage(
                filePath = LivePreviewConfig.snapshotPath("${baseName}_light"),
            )
        }
    }
}
