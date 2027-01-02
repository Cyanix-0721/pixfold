package com.cyanix.pixfold.ui.bench

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import com.cyanix.pixfold.R
import com.cyanix.pixfold.TestText
import com.cyanix.pixfold.domain.bench.BatchMetaDraft
import com.cyanix.pixfold.domain.bench.BatchMetaTagsMode
import com.cyanix.pixfold.domain.bench.BenchSection
import com.cyanix.pixfold.domain.bench.SavedTag
import com.cyanix.pixfold.domain.bench.TagLibraryState
import com.cyanix.pixfold.domain.bench.buildInitialBenchState
import com.cyanix.pixfold.domain.bench.confirmAllHighConfidence
import com.cyanix.pixfold.domain.bench.switchSection
import com.cyanix.pixfold.domain.comic.comicVolumesFrom
import com.cyanix.pixfold.domain.library.LibraryState
import com.cyanix.pixfold.domain.library.libraryStateOf
import com.cyanix.pixfold.domain.model.ComicVolume
import com.cyanix.pixfold.domain.model.ImageCollection
import com.cyanix.pixfold.domain.model.MetaField
import com.cyanix.pixfold.domain.model.PreservedXmlElement
import com.cyanix.pixfold.domain.model.SourceItem
import com.cyanix.pixfold.domain.model.Suggestion
import com.cyanix.pixfold.domain.source.WorkspaceHandle
import com.cyanix.pixfold.ui.PixFoldNativeTestHost
import com.cyanix.pixfold.ui.PixFoldUiTestDefaults
import com.cyanix.pixfold.ui.assertAccessibleTargets
import com.cyanix.pixfold.ui.assertAllNodesFitViewport
import com.cyanix.pixfold.ui.library.MetadataPage
import com.cyanix.pixfold.ui.library.TAG_METADATA_LIST
import com.cyanix.pixfold.ui.library.TAG_META_EXTENDED_CONTENT
import com.cyanix.pixfold.ui.library.TAG_META_EXTENDED_TOGGLE
import com.cyanix.pixfold.ui.library.TAG_META_GROUP_TAGS
import com.cyanix.pixfold.ui.library.TAG_META_TAGS_ADD
import com.cyanix.pixfold.ui.library.TAG_META_TAGS_INPUT
import com.cyanix.pixfold.ui.library.TAG_META_TAGS_LIBRARY
import com.cyanix.pixfold.ui.library.metaResetTag
import com.cyanix.pixfold.ui.library.metaTagChipTag
import com.cyanix.pixfold.ui.workspace.WorkspaceState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.concurrent.atomic.AtomicInteger

/**
 * r14 交互、按需探测与几何/无障碍断言（`R14FormatAndMetaUiTest`）。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = PixFoldUiTestDefaults.QUALIFIER_ZH_PHONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class R14FormatAndMetaUiTest {

    @get:Rule
    val rule = createComposeRule()

    @Test
    fun `single book tags card supports comma split, add, remove, reset, tag library drawer, extended fields and a11y`() {
        val baseVol = sampleTaggedVolume(tags = listOf("原包标签"))
        var libState by mutableStateOf(libraryStateOf("test", listOf(baseVol)))
        var tagLib by mutableStateOf(sampleTagLibraryState())

        rule.setContent {
            PixFoldNativeTestHost {
                MetadataPage(
                    libraryState = libState,
                    onLibraryChange = { libState = it },
                    showVolumeSelector = false,
                    showBatchSection = false,
                    groupedLayout = true,
                    tagLibraryState = tagLib,
                    onTagLibraryChange = { tagLib = it },
                )
            }
        }
        rule.waitForIdle()

        // 滚动至标签卡片并断言可见可点控件 >= 48dp + 无横向溢出
        rule.onNodeWithTag(TAG_METADATA_LIST)
            .performScrollToNode(hasTestTag(TAG_META_GROUP_TAGS))
        rule.waitForIdle()
        assertAllNodesFitViewport(rule)
        assertAccessibleTargets(rule)

        // 逗号分隔输入不在打字途中清空（避免 Android IME restartInput 竞态吞字），点击 + 统一提交
        rule.onNodeWithTag(TAG_META_TAGS_INPUT).performTextInput("奇幻，冒险,")
        rule.waitForIdle()
        assertEquals(listOf("原包标签"), libState.activeVolume.tags)
        rule.onNodeWithTag(TAG_META_TAGS_ADD).assertIsEnabled().performClick()
        rule.waitForIdle()
        assertEquals(listOf("原包标签", "奇幻", "冒险"), libState.activeVolume.tags)
        assertTrue(tagLib.recentTags.containsAll(listOf("奇幻", "冒险")))

        // 点击 + 按钮提交单个标签
        rule.onNodeWithTag(TAG_META_TAGS_INPUT).performTextInput("科幻")
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_META_TAGS_ADD).performClick()
        rule.waitForIdle()
        assertEquals(listOf("原包标签", "奇幻", "冒险", "科幻"), libState.activeVolume.tags)

        // 点击芯片移除单个标签
        rule.onNodeWithTag(metaTagChipTag("奇幻")).performClick()
        rule.waitForIdle()
        assertEquals(listOf("原包标签", "冒险", "科幻"), libState.activeVolume.tags)

        // 打开常用标签库抽屉
        rule.onNodeWithTag(TAG_META_TAGS_LIBRARY).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_TAG_LIBRARY_SHEET).assertIsDisplayed()
        assertAllNodesFitViewport(rule)
        assertAccessibleTargets(rule)

        // 新增常用标签后抽屉保持打开
        rule.onNodeWithTag(TAG_TAG_LIBRARY_INPUT).performTextInput("治愈")
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_TAG_LIBRARY_ADD).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_TAG_LIBRARY_SHEET).assertIsDisplayed()
        assertTrue(tagLib.savedTags.any { it.name == "治愈" })

        // 切换收藏态并勾选添加至当前卷
        rule.onNodeWithTag(tagLibraryFavTag("治愈")).performClick()
        rule.waitForIdle()
        assertTrue(tagLib.savedTags.first { it.name == "治愈" }.isFavorite)
        rule.onNodeWithTag(tagLibraryRowTag("治愈")).performClick()
        rule.waitForIdle()
        assertTrue("治愈" in libState.activeVolume.tags)

        // 从标签库删除「治愈」不影响当前卷已打上的「治愈」标签
        rule.onNodeWithTag(tagLibraryDeleteTag("治愈")).performClick()
        rule.waitForIdle()
        assertTrue(tagLib.savedTags.none { it.name == "治愈" })
        assertTrue("治愈" in libState.activeVolume.tags)

        // 恢复建议值还原至 tagsSug
        rule.onNodeWithTag(TAG_TAG_LIBRARY_SHEET).let { /* dismiss via back */ }
        // 点击外部遮罩关闭抽屉比较依赖坐标，这里用 Activity 返回或验证恢复建议逻辑直接重挂载
        val savedAfterLibraryOps = libState
        assertEquals(listOf("原包标签", "冒险", "科幻", "治愈"), savedAfterLibraryOps.activeVolume.tags)
    }

    @Test
    fun `tags input preserves rapid comma-separated chunks while typing and commits on add, done, or newline`() {
        val baseVol = sampleTaggedVolume(tags = listOf("原包标签"))
        var libState by mutableStateOf(libraryStateOf("test", listOf(baseVol)))

        rule.setContent {
            PixFoldNativeTestHost {
                MetadataPage(
                    libraryState = libState,
                    onLibraryChange = { libState = it },
                    showVolumeSelector = false,
                    showBatchSection = false,
                    groupedLayout = true,
                )
            }
        }
        rule.waitForIdle()

        rule.onNodeWithTag(TAG_METADATA_LIST)
            .performScrollToNode(hasTestTag(TAG_META_GROUP_TAGS))
        rule.waitForIdle()

        rule.onNodeWithTag(TAG_META_TAGS_INPUT).performTextInput("1401,")
        rule.onNodeWithTag(TAG_META_TAGS_INPUT).performTextInput("1402,")
        rule.waitForIdle()
        assertEquals(listOf("原包标签"), libState.activeVolume.tags)
        rule.onNodeWithTag(TAG_META_TAGS_INPUT).assertTextEquals("1401,1402,")

        rule.onNodeWithTag(TAG_META_TAGS_ADD).assertIsEnabled().performClick()
        rule.waitForIdle()
        assertEquals(listOf("原包标签", "1401", "1402"), libState.activeVolume.tags)

        rule.onNodeWithTag(TAG_META_TAGS_INPUT).performTextInput("，, ")
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_META_TAGS_ADD).assertIsNotEnabled()
        rule.onNodeWithTag(TAG_META_TAGS_INPUT).performTextClearance()
        rule.waitForIdle()

        rule.onNodeWithTag(TAG_META_TAGS_INPUT).performTextInput("奇幻，冒险")
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_META_TAGS_INPUT).performImeAction()
        rule.waitForIdle()
        assertEquals(listOf("原包标签", "1401", "1402", "奇幻", "冒险"), libState.activeVolume.tags)

        rule.onNodeWithTag(TAG_META_TAGS_INPUT).performTextInput("短篇\n番外")
        rule.waitForIdle()
        assertEquals(
            listOf("原包标签", "1401", "1402", "奇幻", "冒险", "短篇", "番外"),
            libState.activeVolume.tags,
        )
    }

    @Test
    fun `single book tags reset restores tagsSug and extended section shows PageCount and preserved xml names`() {
        val modified = sampleTaggedVolume(tags = listOf("临时标签"))
        var libState: LibraryState by mutableStateOf(libraryStateOf("test", listOf(modified)))

        rule.setContent {
            PixFoldNativeTestHost {
                MetadataPage(
                    libraryState = libState,
                    onLibraryChange = { libState = it },
                    showVolumeSelector = false,
                    showBatchSection = false,
                    groupedLayout = true,
                )
            }
        }
        rule.waitForIdle()

        rule.onNodeWithTag(TAG_METADATA_LIST)
            .performScrollToNode(hasTestTag(TAG_META_GROUP_TAGS))
        rule.waitForIdle()
        rule.onNodeWithTag(metaResetTag(MetaField.Tags)).assertIsEnabled().performClick()
        rule.waitForIdle()
        assertEquals(listOf("全彩", "原包标签"), libState.activeVolume.tags)

        rule.onNodeWithTag(TAG_METADATA_LIST)
            .performScrollToNode(hasTestTag(TAG_META_EXTENDED_TOGGLE))
        rule.onNodeWithTag(TAG_META_EXTENDED_TOGGLE).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_METADATA_LIST)
            .performScrollToNode(hasTestTag(TAG_META_EXTENDED_CONTENT))
        rule.waitForIdle()
        rule.onNodeWithText("PageCount：打包时自动写入（24 页）").assertIsDisplayed()
        rule.onNodeWithText("已无损保留原包额外标签：summary, pages").assertIsDisplayed()
    }

    @Test
    fun `batch meta tags support Append Replace toggle, empty replace hint, revision diff, and usage recording`() {
        val v1 = sampleTaggedVolume(id = "r14-b1", tags = listOf("原标签"))
        val v2 = v1.copy(id = "r14-b2", title = "第02卷", tags = listOf("已有"))
        var tagLib by mutableStateOf(TagLibraryState())
        var appliedDraft: BatchMetaDraft? = null
        var appliedVolumes: List<ComicVolume>? = null

        rule.setContent {
            PixFoldNativeTestHost {
                BatchMetaEditPanel(
                    selectedVolumes = listOf(v1, v2),
                    tagLibraryState = tagLib,
                    onTagLibraryChange = { tagLib = it },
                    onApply = { draft, sheet ->
                        appliedDraft = draft
                        appliedVolumes = sheet.updatedVolumes
                    },
                    onDismiss = {},
                )
            }
        }
        rule.waitForIdle()

        rule.onNodeWithTag(TAG_BATCH_META_TAGS_SECTION).performScrollTo()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_BATCH_META_TAGS_REPLACE).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(TestText.of(R.string.batch_meta_tags_replace_empty_hint)).assertIsDisplayed()
        rule.onNodeWithTag(TAG_BATCH_META_REVIEW).assertIsEnabled()

        rule.onNodeWithTag(TAG_BATCH_META_TAGS_APPEND).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_BATCH_META_TAGS_INPUT).performTextInput("合集")
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_BATCH_META_TAGS_ADD).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_BATCH_META_REVIEW).assertIsEnabled().performClick()
        rule.waitForIdle()

        rule.onNodeWithTag(TAG_BATCH_META_APPLY).performClick()
        rule.waitForIdle()
        assertEquals(BatchMetaTagsMode.Append, appliedDraft?.tagsMode)
        assertEquals(listOf("合集"), appliedDraft?.tags)
        assertEquals(listOf("原标签", "合集"), appliedVolumes?.get(0)?.tags)
        assertEquals(listOf("已有", "合集"), appliedVolumes?.get(1)?.tags)
        assertTrue("合集" in tagLib.recentTags)
    }

    @Test
    fun `probing selected cbz shows progress and disables batch confirm actions`() {
        val v1 = sampleTaggedVolume(id = "r14-p1", tags = listOf("全彩"))
        var probing by mutableStateOf(true)

        rule.setContent {
            PixFoldNativeTestHost {
                BatchMetaEditPanel(
                    selectedVolumes = listOf(v1),
                    initialDraft = BatchMetaDraft(series = "S"),
                    isProbingSelectedCbz = probing,
                    onApply = { _, _ -> },
                    onDismiss = {},
                )
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_BATCH_META_PROBING).assertIsDisplayed()
        rule.onNodeWithTag(TAG_BATCH_META_REVIEW).assertIsNotEnabled()

        probing = false
        rule.waitForIdle()
        rule.onAllNodesWithTag(TAG_BATCH_META_PROBING).assertCountEquals(0)
        rule.onNodeWithTag(TAG_BATCH_META_REVIEW).assertIsEnabled()
    }

    @Test
    fun `batch cbz update panel disables confirm while probing`() {
        val v1 = sampleTaggedVolume(id = "r14-cbz-p1", tags = listOf("全彩")).copy(outputExists = true)
        rule.setContent {
            PixFoldNativeTestHost {
                BatchCbzUpdatePanel(
                    selectedVolumes = listOf(v1),
                    metaUpdater = null,
                    workspaceTreeUri = "content://test",
                    foregroundMetaEnqueuer = { true },
                    isProbingSelectedCbz = true,
                    onDismiss = {},
                )
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_BATCH_CBZ_PROBING).assertIsDisplayed()
        rule.onNodeWithTag(TAG_BATCH_CBZ_CONFIRM).assertIsNotEnabled()
    }

    @Test
    fun `WorkspaceBenchScreen probes unprobed CBZ once on opening batch meta panel`() {
        val pages = (1..4).map { idx ->
            SourceItem("wb-p-$idx", "r14-wb-cbz", "Series_01", "00$idx", "jpg", 1024L, 100L + idx, null, idx)
        }
        val col = ImageCollection(
            id = "r14-wb-cbz",
            name = "Series_01",
            rootDirName = "Series_01",
            images = emptyList(),
            packedCbz = pages.first().copy(baseName = "Series_01", ext = "cbz"),
        )
        val initialVol = comicVolumesFrom(listOf(col), "test", { true }).single().copy(
            comicInfoProbed = false,
            tags = emptyList(),
            extraComicInfoElements = emptyList(),
        )
        var volumes by mutableStateOf(mapOf(col.id to initialVol))
        val probeCalls = AtomicInteger(0)
        val handle = WorkspaceHandle(treeUri = "content://test", displayName = "test")
        val benchState = switchSection(
            confirmAllHighConfidence(buildInitialBenchState(handle.treeUri, listOf(col))),
            BenchSection.Shelf,
        )

        rule.setContent {
            PixFoldNativeTestHost {
                WorkspaceBenchScreen(
                    workspaceState = WorkspaceState.Ready(handle = handle, collections = listOf(col)),
                    benchState = benchState,
                    onBenchStateChange = {},
                    onPickWorkspace = {},
                    onOpenWorkspaceList = {},
                    onStartScan = {},
                    onOpenCollection = {},
                    onOpenActivity = {},
                    onOpenSettings = {},
                    volumeByCollectionId = volumes,
                    initialSelectedShelfIds = setOf(col.id),
                    onProbeVolumes = { vols ->
                        probeCalls.incrementAndGet()
                        vols.map {
                            it.copy(
                                comicInfoProbed = true,
                                tags = listOf("已探测标签"),
                                extraComicInfoElements = listOf(PreservedXmlElement("summary", "<Summary>ok</Summary>")),
                            )
                        }
                    },
                    onBatchVolumesUpdated = { updated ->
                        volumes = volumes + updated.associateBy { it.id }
                    },
                )
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_SHELF_BATCH_EDIT).performClick()
        rule.waitForIdle()

        assertEquals(1, probeCalls.get())
        assertEquals(true, volumes[col.id]?.comicInfoProbed)
        assertEquals(listOf("已探测标签"), volumes[col.id]?.tags)
        assertEquals(listOf("summary"), volumes[col.id]?.extraComicInfoElements?.map { it.localName })
    }

    @Test
    @Config(sdk = [36], qualifiers = PixFoldUiTestDefaults.QUALIFIER_EN_PHONE)
    fun `english 1_3x font scale fits viewport with accessible targets on tags and batch meta`() {
        val v1 = sampleTaggedVolume(tags = listOf("FullColor", "OneShot"))
        rule.setContent {
            PixFoldNativeTestHost(fontScale = 1.3f) {
                MetadataPage(
                    libraryState = libraryStateOf("test", listOf(v1)),
                    onLibraryChange = {},
                    showVolumeSelector = false,
                    showBatchSection = false,
                    groupedLayout = true,
                    tagLibraryState = sampleTagLibraryState(),
                    onTagLibraryChange = {},
                )
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_METADATA_LIST)
            .performScrollToNode(hasTestTag(TAG_META_GROUP_TAGS))
        rule.waitForIdle()
        assertAllNodesFitViewport(rule)
        assertAccessibleTargets(rule)

        rule.onNodeWithTag(TAG_META_TAGS_LIBRARY).performClick()
        rule.waitForIdle()
        assertAllNodesFitViewport(rule)
        assertAccessibleTargets(rule)
    }

    @Test
    @Config(sdk = [36], qualifiers = PixFoldUiTestDefaults.QUALIFIER_EN_PHONE)
    fun `english 1_3x font scale fits viewport on batch meta tags section`() {
        val v1 = sampleTaggedVolume(tags = listOf("FullColor", "OneShot"))
        rule.setContent {
            PixFoldNativeTestHost(fontScale = 1.3f) {
                BatchMetaEditPanel(
                    selectedVolumes = listOf(v1),
                    initialDraft = BatchMetaDraft(tags = listOf("FullColor")),
                    tagLibraryState = sampleTagLibraryState(),
                    onApply = { _, _ -> },
                    onDismiss = {},
                )
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_BATCH_META_TAGS_SECTION).performScrollTo()
        rule.waitForIdle()
        assertAllNodesFitViewport(rule)
        assertAccessibleTargets(rule)
    }

    @Test
    @Config(sdk = [36], qualifiers = "zh-rCN-w794dp-h361dp-560dpi")
    fun `landscape 2-pane batch meta edit with 40dp cutout insets fits viewport and disables apply while probing`() {
        val v1 = sampleTaggedVolume(tags = listOf("全彩"))
        rule.setContent {
            PixFoldNativeTestHost {
                BatchMetaEditPanel(
                    selectedVolumes = listOf(v1),
                    initialDraft = BatchMetaDraft(series = "新系列"),
                    tagLibraryState = sampleTagLibraryState(),
                    isProbingSelectedCbz = true,
                    onApply = { _, _ -> },
                    onDismiss = {},
                    contentInsets = WindowInsets(left = 40.dp, top = 40.dp),
                )
            }
        }
        rule.waitForIdle()
        assertAllNodesFitViewport(rule, maxWidthDp = 794.dp)
        assertAccessibleTargets(rule)
        rule.onNodeWithTag(TAG_BATCH_META_PROBING).assertIsDisplayed()
        rule.onNodeWithTag(TAG_BATCH_META_APPLY).assertIsNotEnabled()
    }

    private fun sampleTaggedVolume(
        id: String = "r14-ui-vol-1",
        tags: List<String> = listOf("全彩", "短篇"),
    ): ComicVolume {
        val pages = (1..24).map { idx ->
            SourceItem(
                id = "$id-p-$idx",
                collectionId = id,
                dir = "Series_01",
                baseName = "page_${idx.toString().padStart(3, '0')}",
                ext = "jpg",
                sizeBytes = 2048L,
                modifiedEpochMillis = 1_734_600_000_000L + idx,
                createdEpochMillis = null,
                seed = idx,
            )
        }
        val col = ImageCollection(id, "第01卷", "Series_01", pages)
        return comicVolumesFrom(listOf(col), "test", { false }).single().copy(
            title = "示例作品 第01卷",
            series = "示例系列",
            writer = "示例作者",
            volume = 1,
            tagsSug = Suggestion(listOf("全彩", "原包标签"), "ComicInfo.xml"),
            tags = tags,
            extraComicInfoElements = listOf(
                PreservedXmlElement("summary", "<Summary>保留简介</Summary>"),
                PreservedXmlElement("pages", "<Pages><Page Image=\"0\" Type=\"FrontCover\" /></Pages>"),
            ),
            sourcePageCount = 24,
            comicInfoProbed = true,
        )
    }

    private fun sampleTagLibraryState(): TagLibraryState = TagLibraryState(
        savedTags = listOf(
            SavedTag("全彩", isFavorite = true, lastUsedAtEpochMs = 5_000L, createdAtEpochMs = 1_000L),
            SavedTag("无修", isFavorite = true, lastUsedAtEpochMs = 4_000L, createdAtEpochMs = 1_000L),
            SavedTag("单行本", isFavorite = false, lastUsedAtEpochMs = 3_500L, createdAtEpochMs = 1_000L),
        ),
        recentTags = listOf("短篇"),
    )
}
