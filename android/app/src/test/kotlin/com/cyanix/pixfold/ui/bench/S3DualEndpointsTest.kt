package com.cyanix.pixfold.ui.bench

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import com.cyanix.pixfold.R
import com.cyanix.pixfold.TestText
import com.cyanix.pixfold.domain.bench.DeliveryEndpoint
import com.cyanix.pixfold.domain.bench.ShareSourceInfo
import com.cyanix.pixfold.domain.bench.WorkbenchTab
import com.cyanix.pixfold.domain.comic.comicVolumesFrom
import com.cyanix.pixfold.domain.library.LibraryState
import com.cyanix.pixfold.domain.model.ImageCollection
import com.cyanix.pixfold.domain.model.LangChoice
import com.cyanix.pixfold.domain.model.MetaField
import com.cyanix.pixfold.domain.model.NameComponent
import com.cyanix.pixfold.domain.model.NameComponentKind
import com.cyanix.pixfold.domain.model.NamingScheme
import com.cyanix.pixfold.domain.model.NamingState
import com.cyanix.pixfold.domain.model.SourceItem
import com.cyanix.pixfold.domain.model.Suggestion
import com.cyanix.pixfold.domain.organize.organizeStateOf
import com.cyanix.pixfold.domain.plan.ExecEntry
import com.cyanix.pixfold.domain.plan.ExecKind
import com.cyanix.pixfold.domain.plan.ExecOutcome
import com.cyanix.pixfold.domain.plan.ExecutionReport
import com.cyanix.pixfold.domain.plan.RenameActions
import com.cyanix.pixfold.domain.plan.UndoActions
import com.cyanix.pixfold.domain.plan.VolumePackPlan
import com.cyanix.pixfold.domain.source.ArchiveEntryInfo
import com.cyanix.pixfold.domain.source.ArchiveIndexResult
import com.cyanix.pixfold.domain.source.probeCollection
import com.cyanix.pixfold.domain.task.CancellationToken
import com.cyanix.pixfold.domain.task.TaskProgress
import com.cyanix.pixfold.ui.library.MetadataPage
import com.cyanix.pixfold.ui.library.PackExecutorPort
import com.cyanix.pixfold.ui.library.PackUiOutcome
import com.cyanix.pixfold.ui.library.PackUiPreflight
import com.cyanix.pixfold.ui.library.TAG_METADATA_LIST
import com.cyanix.pixfold.ui.library.TAG_METADATA_PAGE
import com.cyanix.pixfold.ui.library.TAG_META_ACCEPT_ALL_SUGGESTIONS
import com.cyanix.pixfold.ui.library.TAG_META_EXTENDED_CONTENT
import com.cyanix.pixfold.ui.library.TAG_META_EXTENDED_TOGGLE
import com.cyanix.pixfold.ui.library.TAG_META_FROM_DIR
import com.cyanix.pixfold.ui.library.TAG_META_GROUP_IDENTITY
import com.cyanix.pixfold.ui.library.TAG_META_GROUP_NUMBERING
import com.cyanix.pixfold.ui.library.TAG_META_GROUP_OUTPUT
import com.cyanix.pixfold.ui.library.TAG_PACK_INCLUDED_COUNT
import com.cyanix.pixfold.ui.library.TAG_PACK_PENDING
import com.cyanix.pixfold.ui.library.TAG_PENDING_ISSUES
import com.cyanix.pixfold.ui.library.metaFieldTag
import com.cyanix.pixfold.ui.library.volumeIncludedTag
import com.cyanix.pixfold.ui.organize.TAG_A_PLAN_CONFIRM
import com.cyanix.pixfold.ui.organize.TAG_A_PLAN_PAGE
import com.cyanix.pixfold.ui.organize.TAG_GRID
import com.cyanix.pixfold.ui.organize.TAG_NAMING_PAGE
import com.cyanix.pixfold.ui.organize.TAG_NAMING_TITLE
import com.cyanix.pixfold.ui.organize.proposalFieldTag
import com.cyanix.pixfold.ui.organize.proposalResetTag
import com.cyanix.pixfold.ui.organize.proposalRowTag
import com.cyanix.pixfold.ui.plan.TAG_CONFIRM_OK
import com.cyanix.pixfold.ui.plan.TAG_PLAN_CONFIRM
import com.cyanix.pixfold.ui.plan.TAG_REPORT_PAGE
import com.cyanix.pixfold.ui.plan.TAG_REPORT_UNDO
import com.cyanix.pixfold.ui.theme.PixFoldTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * S3 双终点工作台与分组元数据信息页单测。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w361dp-h794dp-560dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class S3DualEndpointsTest {

    @get:Rule
    val rule = createComposeRule()

    @Test
    fun `folder endpoint header and summary never leak volume number or pending comicinfo issues`() {
        val folder = sampleFolder()
        val volume = comicVolumesFrom(listOf(folder), "MyWorkspace", { false }).single().copy(
            volume = 3,
            title = "",
            language = LangChoice.Unset,
        )
        assertTrue(volume.pendingIssues.isNotEmpty())
        val naming = NamingState(
            scheme = NamingScheme(
                rootDirName = "MyWorkspace",
                components = listOf(NameComponent(NameComponentKind.ImageIndex, enabled = true)),
                indexPadding = 3,
                sanitize = false,
            ),
            overrides = mapOf(
                "img-1" to "bad/name.jpg",
            ),
        )

        rule.setContent {
            PixFoldTheme {
                CollectionWorkbenchScreen(
                    collection = folder,
                    volume = volume,
                    rootPath = "MyWorkspace",
                    organizeState = organizeStateOf(listOf(folder)),
                    onOrganizeStateChange = {},
                    namingState = naming,
                    onNamingStateChange = {},
                    endpoint = DeliveryEndpoint.OrganizeToFolder,
                    onEndpointChange = {},
                    onVolumeChange = {},
                    onBack = {},
                    initialTab = WorkbenchTab.Delivery,
                )
            }
        }
        rule.waitForIdle()

        // 顶栏显示页数 + 原地整理 + 改名冲突，绝不泄露卷号或 CBZ 待确认项
        val expectedHeaderInplace = TestText.of(R.string.workbench_header_folder_inplace)
        val expectedHeaderConflict = TestText.plural(R.plurals.workbench_header_rename_conflicts, 1, 1)
        rule.onNode(
            hasText(expectedHeaderInplace, substring = true) and hasText(expectedHeaderConflict, substring = true),
        ).assertIsDisplayed()
        rule.onNode(hasText(TestText.of(R.string.shelf_volume_label, "03"), substring = true)).assertDoesNotExist()
        rule.onNode(
            hasText(
                TestText.plural(R.plurals.shelf_status_pending_issues, volume.pendingIssues.size, volume.pendingIssues.size),
                substring = true,
            ),
        ).assertDoesNotExist()

        // 摘要显示实时改名与冲突计数，并支持「生成预览 / 修改规则」切换
        rule.onNodeWithTag(TAG_WORKBENCH_FOLDER_SUMMARY).assertIsDisplayed()
        rule.onNode(
            hasText(TestText.of(R.string.workbench_folder_summary_counts, 1, 1), substring = true) and
                hasAnyAncestor(hasTestTag(TAG_WORKBENCH_FOLDER_SUMMARY)),
        ).assertIsDisplayed()
        rule.onNodeWithTag(TAG_NAMING_PAGE).assertIsDisplayed()

        rule.onNodeWithText(TestText.of(R.string.workbench_folder_generate_preview)).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_A_PLAN_PAGE).assertIsDisplayed()
        rule.onNodeWithText(TestText.of(R.string.workbench_folder_back_to_rules)).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_NAMING_PAGE).assertIsDisplayed()
    }

    @Test
    fun `share loose images and archive omit in-place label in header when organize to folder is guarded`() {
        val shareFolder = sampleFolder()
        val shareVolume = comicVolumesFrom(listOf(shareFolder), "MyWorkspace", { false }).single()
        var currentCollection by mutableStateOf(shareFolder)
        var currentVolume by mutableStateOf(shareVolume)
        var currentShareSource by mutableStateOf<ShareSourceInfo?>(ShareSourceInfo("MiXplorer"))

        rule.setContent {
            PixFoldTheme {
                CollectionWorkbenchScreen(
                    collection = currentCollection,
                    volume = currentVolume,
                    rootPath = "MyWorkspace",
                    organizeState = organizeStateOf(listOf(currentCollection)),
                    onOrganizeStateChange = {},
                    namingState = NamingState(NamingScheme(rootDirName = currentCollection.name)),
                    onNamingStateChange = {},
                    endpoint = DeliveryEndpoint.OrganizeToFolder,
                    onEndpointChange = {},
                    onVolumeChange = {},
                    onBack = {},
                    initialTab = WorkbenchTab.Delivery,
                    shareSource = currentShareSource,
                )
            }
        }
        rule.waitForIdle()

        val headerInplace = " · ${TestText.of(R.string.workbench_header_folder_inplace)}"
        rule.onNodeWithText(TestText.of(R.string.workbench_share_no_inplace_title)).assertIsDisplayed()
        rule.onNode(
            hasText(headerInplace, substring = true),
        ).assertDoesNotExist()

        // 切换到归档文件同样不应显示「原地整理」
        val archiveCol = sampleZip()
        val archiveVol = comicVolumesFrom(listOf(archiveCol), "MyWorkspace", { false }).single()
        rule.runOnIdle {
            currentShareSource = null
            currentCollection = archiveCol
            currentVolume = archiveVol
        }
        rule.waitForIdle()

        rule.onNodeWithText(TestText.of(R.string.workbench_archive_no_inplace_title)).assertIsDisplayed()
        rule.onNode(
            hasText(headerInplace, substring = true),
        ).assertDoesNotExist()
    }

    @Test
    fun `folder endpoint shows no changes text when filenames already match`() {
        val folder = ImageCollection(
            id = "col-clean",
            name = "Clean",
            rootDirName = "Clean",
            seriesKey = "",
            seriesName = "",
            images = listOf(
                imageItem("c-1", "col-clean", "Clean", "001", 1),
                imageItem("c-2", "col-clean", "Clean", "002", 2),
            ),
        )
        val naming = NamingState(
            scheme = NamingScheme(
                rootDirName = "Clean",
                components = listOf(NameComponent(NameComponentKind.ImageIndex, enabled = true)),
                indexPadding = 3,
            ),
        )

        rule.setContent {
            PixFoldTheme {
                CollectionWorkbenchScreen(
                    collection = folder,
                    volume = null,
                    rootPath = "MyWorkspace",
                    organizeState = organizeStateOf(listOf(folder)),
                    onOrganizeStateChange = {},
                    namingState = naming,
                    onNamingStateChange = {},
                    endpoint = DeliveryEndpoint.OrganizeToFolder,
                    onEndpointChange = {},
                    onVolumeChange = {},
                    onBack = {},
                    initialTab = WorkbenchTab.Delivery,
                )
            }
        }
        rule.waitForIdle()

        rule.onNodeWithText(TestText.of(R.string.workbench_folder_summary_no_changes)).assertIsDisplayed()
        rule.onNode(hasText(TestText.plural(R.plurals.workbench_header_rename_conflicts, 1, 1), substring = true))
            .assertDoesNotExist()
    }

    @Test
    fun `archive under organize to folder shows no inplace card and switches to cbz`() {
        val zip = sampleZip()
        val volume = comicVolumesFrom(listOf(zip), "MyWorkspace", { false }).single()
        val probed = probeCollection(zip) {
            ArchiveIndexResult(
                entries = listOf(ArchiveEntryInfo("001.jpg", 120L)),
                hasComicInfo = false,
            )
        }
        var currentEndpoint by mutableStateOf(DeliveryEndpoint.OrganizeToFolder)

        rule.setContent {
            PixFoldTheme {
                CollectionWorkbenchScreen(
                    collection = zip,
                    volume = volume,
                    rootPath = "MyWorkspace",
                    organizeState = organizeStateOf(listOf(zip)),
                    onOrganizeStateChange = {},
                    namingState = NamingState(NamingScheme(rootDirName = zip.name)),
                    onNamingStateChange = {},
                    endpoint = currentEndpoint,
                    onEndpointChange = { currentEndpoint = it },
                    onVolumeChange = {},
                    onBack = {},
                    probedSource = probed,
                    initialTab = WorkbenchTab.Delivery,
                )
            }
        }
        rule.waitForIdle()

        rule.onNodeWithTag(TAG_WORKBENCH_ARCHIVE_NO_INPLACE).assertIsDisplayed()
        rule.onNodeWithText(TestText.of(R.string.workbench_archive_no_inplace_title)).assertIsDisplayed()
        rule.onAllNodesWithTag(TAG_WORKBENCH_FOLDER_SUMMARY).assertCountEquals(0)
        rule.onAllNodesWithTag(TAG_NAMING_PAGE).assertCountEquals(0)

        rule.onNodeWithTag(TAG_WORKBENCH_ARCHIVE_SWITCH_TO_CBZ).performClick()
        rule.waitForIdle()

        assertEquals(DeliveryEndpoint.PackToCbz, currentEndpoint)
        rule.onAllNodesWithTag(TAG_WORKBENCH_ARCHIVE_NO_INPLACE).assertCountEquals(0)
        rule.onNodeWithTag(TAG_WORKBENCH_CBZ_SUMMARY).assertIsDisplayed()
    }

    @Test
    fun `folder terminal banner shows result count handles file manager failure and returns to editable pages`() {
        val folder = sampleFolder()
        val report = ExecutionReport(
            kind = ExecKind.Rename,
            entries = listOf(
                ExecEntry(
                    id = "img-1",
                    label = "001.jpg",
                    outcome = ExecOutcome.Succeeded,
                    createdPath = "001.jpg",
                    originalPath = "raw_a.jpg",
                ),
                ExecEntry(
                    id = "img-2",
                    label = "002.jpg",
                    outcome = ExecOutcome.Succeeded,
                    createdPath = "002.jpg",
                    originalPath = "raw_b.jpg",
                ),
            ),
        )
        var openResult = false
        var openCalls = 0

        rule.setContent {
            PixFoldTheme {
                CollectionWorkbenchScreen(
                    collection = folder,
                    volume = null,
                    rootPath = "ComicRoot",
                    organizeState = organizeStateOf(listOf(folder)),
                    onOrganizeStateChange = {},
                    namingState = NamingState(NamingScheme(rootDirName = folder.name)),
                    onNamingStateChange = {},
                    endpoint = DeliveryEndpoint.OrganizeToFolder,
                    onEndpointChange = {},
                    onVolumeChange = {},
                    onBack = {},
                    initialTab = WorkbenchTab.Delivery,
                    initialRenameReport = report,
                    onOpenInFileManager = {
                        openCalls++
                        openResult
                    },
                )
            }
        }
        rule.waitForIdle()

        rule.onNodeWithTag(TAG_WORKBENCH_FOLDER_RESULT_BANNER).assertIsDisplayed()
        rule.onNodeWithText(TestText.of(R.string.workbench_folder_result_title, 2, "ComicRoot")).assertIsDisplayed()
        rule.onNodeWithText(TestText.of(R.string.workbench_folder_result_unsealed_hint)).assertIsDisplayed()
        rule.onNodeWithTag(TAG_REPORT_PAGE).assertIsDisplayed()
        rule.onAllNodesWithTag(TAG_WORKBENCH_OPEN_FILE_MANAGER_ERROR).assertCountEquals(0)

        // 打开文件管理器返回 false -> 展示失败轻提示
        rule.onNodeWithTag(TAG_WORKBENCH_OPEN_FILE_MANAGER).performClick()
        rule.waitForIdle()
        assertEquals(1, openCalls)
        rule.onNodeWithTag(TAG_WORKBENCH_OPEN_FILE_MANAGER_ERROR).assertIsDisplayed()

        // 再次点击返回 true -> 清除失败提示
        openResult = true
        rule.onNodeWithTag(TAG_WORKBENCH_OPEN_FILE_MANAGER).performClick()
        rule.waitForIdle()
        assertEquals(2, openCalls)
        rule.onAllNodesWithTag(TAG_WORKBENCH_OPEN_FILE_MANAGER_ERROR).assertCountEquals(0)

        // 「回页面继续调整」切回 Pages 且仍为可编辑模式
        rule.onNodeWithTag(TAG_WORKBENCH_BACK_TO_PAGES).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_GRID).assertIsDisplayed()
        rule.onAllNodesWithTag(TAG_WORKBENCH_ARCHIVE_READONLY_HINT).assertCountEquals(0)
    }

    @Test
    fun `grouped metadata page renders three groups accept all dir suggestions and collapsible extended fields`() {
        val folder = sampleFolder()
        val base = comicVolumesFrom(listOf(folder), "MyWorkspace", { false }).single()
        val seedVolume = base.copy(
            titleSug = Suggestion("Suggested Title", "ComicInfo"),
            seriesSug = Suggestion("Suggested Series", "ComicInfo"),
            writerSug = Suggestion("Suggested Writer", "ComicInfo"),
            volumeSug = Suggestion(2, "dir"),
            langSug = Suggestion("ja", "ComicInfo"),
            dirTitleSug = Suggestion("Dir Title", "dir"),
            dirSeriesSug = Suggestion("Dir Series", "dir"),
            dirWriterSug = Suggestion("Dir Writer", "dir"),
            title = "Edited Title",
            series = "Edited Series",
            writer = "Edited Writer",
            volume = null,
            language = LangChoice.Unset,
            overridden = setOf(MetaField.Title, MetaField.Series, MetaField.Writer),
        )
        var libState by mutableStateOf(LibraryState("MyWorkspace", listOf(seedVolume), seedVolume.id))

        rule.setContent {
            PixFoldTheme {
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

        // 隐藏多卷复选框卡片，展示待确认摘要 + 全部接受建议 + 按目录结构获取
        rule.onAllNodesWithTag(volumeIncludedTag(seedVolume.id)).assertCountEquals(0)
        rule.onNodeWithTag(TAG_PENDING_ISSUES).assertIsDisplayed()
        rule.onNodeWithTag(TAG_META_ACCEPT_ALL_SUGGESTIONS).assertIsEnabled()
        rule.onNodeWithTag(TAG_META_FROM_DIR).assertIsDisplayed()

        // 核实三个安静分组及字段归属
        rule.onNodeWithTag(TAG_METADATA_LIST).performScrollToNode(hasTestTag(TAG_META_GROUP_IDENTITY))
        rule.onNode(
            hasTestTag(metaFieldTag(MetaField.Title)) and hasAnyAncestor(hasTestTag(TAG_META_GROUP_IDENTITY)),
        ).assertExists()
        rule.onNode(
            hasTestTag(metaFieldTag(MetaField.Series)) and hasAnyAncestor(hasTestTag(TAG_META_GROUP_IDENTITY)),
        ).assertExists()
        rule.onNode(
            hasTestTag(metaFieldTag(MetaField.Writer)) and hasAnyAncestor(hasTestTag(TAG_META_GROUP_IDENTITY)),
        ).assertExists()

        rule.onNodeWithTag(TAG_METADATA_LIST).performScrollToNode(hasTestTag(TAG_META_GROUP_NUMBERING))
        rule.onNode(
            hasTestTag(metaFieldTag(MetaField.Volume)) and hasAnyAncestor(hasTestTag(TAG_META_GROUP_NUMBERING)),
        ).assertExists()
        rule.onNode(
            hasTestTag(metaFieldTag(MetaField.Language)) and hasAnyAncestor(hasTestTag(TAG_META_GROUP_NUMBERING)),
        ).assertExists()

        rule.onNodeWithTag(TAG_METADATA_LIST).performScrollToNode(hasTestTag(TAG_META_GROUP_OUTPUT))
        rule.onNode(
            hasTestTag(metaFieldTag(MetaField.CbzName)) and hasAnyAncestor(hasTestTag(TAG_META_GROUP_OUTPUT)),
        ).assertExists()
        rule.onNode(
            hasTestTag(metaFieldTag(MetaField.OutputDir)) and hasAnyAncestor(hasTestTag(TAG_META_GROUP_OUTPUT)),
        ).assertExists()

        // 扩展字段默认折叠，可展开并收起
        rule.onNodeWithTag(TAG_METADATA_LIST).performScrollToNode(hasTestTag(TAG_META_EXTENDED_TOGGLE))
        rule.onAllNodesWithTag(TAG_META_EXTENDED_CONTENT).assertCountEquals(0)
        rule.onNodeWithTag(TAG_META_EXTENDED_TOGGLE).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_METADATA_LIST).performScrollToNode(hasTestTag(TAG_META_EXTENDED_CONTENT))
        rule.onNodeWithTag(TAG_META_EXTENDED_CONTENT).assertIsDisplayed()
        rule.onNodeWithTag(TAG_META_EXTENDED_TOGGLE).performClick()
        rule.waitForIdle()
        rule.onAllNodesWithTag(TAG_META_EXTENDED_CONTENT).assertCountEquals(0)

        // 点击「按目录结构获取」写入目录推导建议
        rule.onNodeWithTag(TAG_METADATA_LIST).performScrollToNode(hasTestTag(TAG_META_FROM_DIR))
        rule.onNodeWithTag(TAG_META_FROM_DIR).performClick()
        rule.waitForIdle()
        assertEquals("Dir Title", libState.activeVolume.title)
        assertEquals("Dir Series", libState.activeVolume.series)
        assertEquals("Dir Writer", libState.activeVolume.writer)

        // 点击「全部接受建议」恢复建议值并禁用该按钮
        rule.onNodeWithTag(TAG_META_ACCEPT_ALL_SUGGESTIONS).performClick()
        rule.waitForIdle()
        assertEquals("Suggested Title", libState.activeVolume.title)
        assertEquals("Suggested Series", libState.activeVolume.series)
        assertEquals("Suggested Writer", libState.activeVolume.writer)
        assertEquals(2, libState.activeVolume.volume)
        assertTrue(libState.activeVolume.overridden.isEmpty())
        rule.onNodeWithTag(TAG_META_ACCEPT_ALL_SUGGESTIONS).assertIsNotEnabled()
    }

    @Test
    fun `grouped metadata page hides from dir action when volume has no dir suggestions`() {
        val folder = sampleFolder()
        val volume = comicVolumesFrom(listOf(folder), "MyWorkspace", { false }).single().copy(
            dirTitleSug = Suggestion(null, ""),
            dirSeriesSug = Suggestion(null, ""),
            dirWriterSug = Suggestion(null, ""),
        )
        val libState = LibraryState("MyWorkspace", listOf(volume), volume.id)

        rule.setContent {
            PixFoldTheme {
                MetadataPage(
                    libraryState = libState,
                    onLibraryChange = {},
                    showVolumeSelector = false,
                    showBatchSection = false,
                    groupedLayout = true,
                )
            }
        }
        rule.waitForIdle()

        rule.onAllNodesWithTag(TAG_META_FROM_DIR).assertCountEquals(0)
    }

    @Test
    fun `cbz delivery summary shows target path meta changes conflict pending and navigates to info`() {
        val folder = sampleFolder()
        val volume = comicVolumesFrom(listOf(folder), "MyWorkspace", { false }).single().copy(
            titleSug = Suggestion("SugTitle", "dir"),
            title = "CustomTitle",
            seriesSug = Suggestion("SugSeries", "dir"),
            series = "CustomSeries",
            volume = null,
            outputDir = "OutDir",
            cbzFileName = "MyBook.cbz",
            outputExists = true,
        )

        rule.setContent {
            PixFoldTheme {
                CollectionWorkbenchScreen(
                    collection = folder,
                    volume = volume,
                    rootPath = "MyWorkspace",
                    organizeState = organizeStateOf(listOf(folder)),
                    onOrganizeStateChange = {},
                    namingState = NamingState(NamingScheme(rootDirName = folder.name)),
                    onNamingStateChange = {},
                    endpoint = DeliveryEndpoint.PackToCbz,
                    onEndpointChange = {},
                    onVolumeChange = {},
                    onBack = {},
                    initialTab = WorkbenchTab.Delivery,
                )
            }
        }
        rule.waitForIdle()

        rule.onNodeWithTag(TAG_WORKBENCH_CBZ_SUMMARY).assertIsDisplayed()
        rule.onNode(hasText(TestText.of(R.string.workbench_cbz_summary_target, "OutDir/MyBook.cbz"), substring = true))
            .assertIsDisplayed()
        rule.onNode(hasText(TestText.plural(R.plurals.workbench_cbz_summary_meta_changes, 2, 2), substring = true))
            .assertIsDisplayed()
        rule.onNodeWithText(TestText.of(R.string.workbench_cbz_summary_conflict)).assertIsDisplayed()
        rule.onNode(
            hasText(
                TestText.plural(
                    R.plurals.workbench_cbz_summary_pending,
                    volume.pendingIssues.size,
                    volume.pendingIssues.size,
                ),
                substring = true,
            ),
        ).assertIsDisplayed()

        rule.onNodeWithTag(TAG_WORKBENCH_CBZ_GO_INFO).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_METADATA_PAGE).assertIsDisplayed()
        rule.onNodeWithTag(TAG_META_GROUP_IDENTITY).assertIsDisplayed()
    }

    @Test
    fun `cbz delivery summary shows default metadata hint when unchanged and notifies workspace mutation on pack done`() {
        val folder = sampleFolder()
        val volume = comicVolumesFrom(listOf(folder), "MyWorkspace", { false }).single()
        var mutatedCount = 0
        val fakeExecutor = object : PackExecutorPort {
            override suspend fun execute(
                plans: List<VolumePackPlan>,
                token: CancellationToken,
                onProgress: (TaskProgress) -> Unit,
                onPageWritten: (Int, Int, Int) -> Unit,
                onPageChecked: (Int, Int, Int) -> Unit,
            ): PackUiOutcome = PackUiOutcome.Done(
                ExecutionReport(
                    kind = ExecKind.Package,
                    entries = listOf(
                        ExecEntry(
                            id = volume.id,
                            label = volume.cbzFileName,
                            outcome = ExecOutcome.Succeeded,
                            createdPath = volume.cbzFileName,
                            uri = "content://test/out.cbz",
                        ),
                    ),
                ),
            )

            override suspend fun preflight(plans: List<VolumePackPlan>): PackUiPreflight =
                PackUiPreflight.Unavailable("test")
        }

        rule.setContent {
            PixFoldTheme {
                CollectionWorkbenchScreen(
                    collection = folder,
                    volume = volume,
                    rootPath = "MyWorkspace",
                    organizeState = organizeStateOf(listOf(folder)),
                    onOrganizeStateChange = {},
                    namingState = NamingState(NamingScheme(rootDirName = folder.name)),
                    onNamingStateChange = {},
                    endpoint = DeliveryEndpoint.PackToCbz,
                    onEndpointChange = {},
                    onVolumeChange = {},
                    onBack = {},
                    initialTab = WorkbenchTab.Delivery,
                    packExecutor = fakeExecutor,
                    onWorkspaceMutated = { mutatedCount++ },
                )
            }
        }
        rule.waitForIdle()

        rule.onNode(
            hasText(TestText.of(R.string.workbench_cbz_summary_meta_default), substring = true),
        ).assertIsDisplayed()

        rule.onNodeWithTag(TAG_PLAN_CONFIRM).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_CONFIRM_OK).performClick()
        rule.waitUntil(timeoutMillis = 3_000) { mutatedCount == 1 }
        rule.onNodeWithTag(TAG_REPORT_PAGE).assertIsDisplayed()
        assertEquals(1, mutatedCount)
    }

    @Test
    fun `real rename execution and undo notify workspace mutation`() {
        val folder = ImageCollection(
            id = "col-mut",
            name = "MutFolder",
            rootDirName = "MutFolder",
            seriesKey = "",
            seriesName = "",
            images = listOf(
                imageItem("m-1", "col-mut", "MutFolder", "raw_a", 1).copy(uri = "content://test/raw_a.jpg"),
            ),
        )
        val naming = NamingState(
            scheme = NamingScheme(
                rootDirName = "MutFolder",
                components = listOf(NameComponent(NameComponentKind.ImageIndex, enabled = true)),
                indexPadding = 3,
            ),
        )
        var mutatedCount = 0

        rule.setContent {
            PixFoldTheme {
                CollectionWorkbenchScreen(
                    collection = folder,
                    volume = null,
                    rootPath = "MyWorkspace",
                    organizeState = organizeStateOf(listOf(folder)),
                    onOrganizeStateChange = {},
                    namingState = naming,
                    onNamingStateChange = {},
                    endpoint = DeliveryEndpoint.OrganizeToFolder,
                    onEndpointChange = {},
                    onVolumeChange = {},
                    onBack = {},
                    initialTab = WorkbenchTab.Delivery,
                    renameActions = RenameActions { _, newName -> "content://test/$newName" },
                    undoActions = object : UndoActions {
                        override fun delete(uri: String): Boolean = true
                        override fun rename(uri: String, newName: String): Boolean = true
                    },
                    onWorkspaceMutated = { mutatedCount++ },
                )
            }
        }
        rule.waitForIdle()

        rule.onNodeWithTag(TAG_WORKBENCH_FOLDER_PLAN).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_A_PLAN_CONFIRM).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_CONFIRM_OK).performClick()
        rule.waitUntil(timeoutMillis = 3_000) { mutatedCount == 1 }
        rule.onNodeWithTag(TAG_WORKBENCH_FOLDER_RESULT_BANNER).assertIsDisplayed()

        rule.onNodeWithTag(TAG_REPORT_UNDO).performClick()
        rule.waitUntil(timeoutMillis = 3_000) { mutatedCount == 2 }
        assertEquals(2, mutatedCount)
    }

    @Test
    fun `folder summary card collapses body by default and toggles expansion on click`() {
        val folder = sampleFolder()
        val naming = NamingState(NamingScheme(rootDirName = folder.name))

        rule.setContent {
            PixFoldTheme {
                CollectionWorkbenchScreen(
                    collection = folder,
                    volume = null,
                    rootPath = "MyWorkspace",
                    organizeState = organizeStateOf(listOf(folder)),
                    onOrganizeStateChange = {},
                    namingState = naming,
                    onNamingStateChange = {},
                    endpoint = DeliveryEndpoint.OrganizeToFolder,
                    onEndpointChange = {},
                    onVolumeChange = {},
                    onBack = {},
                    initialTab = WorkbenchTab.Delivery,
                )
            }
        }
        rule.waitForIdle()

        val titleText = TestText.of(R.string.workbench_inplace_output_title)
        val bodyText = TestText.of(R.string.workbench_inplace_output_body)
        rule.onNodeWithTag(TAG_WORKBENCH_FOLDER_SUMMARY).assertIsDisplayed()
        rule.onNodeWithText(titleText).assertIsDisplayed()
        rule.onNodeWithText(bodyText).assertDoesNotExist()

        rule.onNodeWithText(titleText).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(bodyText).assertIsDisplayed()

        rule.onNodeWithText(titleText).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(bodyText).assertDoesNotExist()
    }

    @Test
    fun `folder delivery compact rows expand inline editor on tap with single-row exclusivity and hide duplicate title`() {
        val folder = sampleFolder()
        var naming by mutableStateOf(NamingState(NamingScheme(rootDirName = folder.name)))

        rule.setContent {
            PixFoldTheme {
                CollectionWorkbenchScreen(
                    collection = folder,
                    volume = null,
                    rootPath = "MyWorkspace",
                    organizeState = organizeStateOf(listOf(folder)),
                    onOrganizeStateChange = {},
                    namingState = naming,
                    onNamingStateChange = { naming = it },
                    endpoint = DeliveryEndpoint.OrganizeToFolder,
                    onEndpointChange = {},
                    onVolumeChange = {},
                    onBack = {},
                    initialTab = WorkbenchTab.Delivery,
                )
            }
        }
        rule.waitForIdle()

        // 嵌入态隐藏重复标题，且行默认收起为紧凑双行预览
        rule.onAllNodesWithTag(TAG_NAMING_TITLE).assertCountEquals(0)
        rule.onAllNodesWithTag(proposalFieldTag("img-1")).assertCountEquals(0)
        rule.onAllNodesWithTag(proposalFieldTag("img-2")).assertCountEquals(0)
        rule.onNodeWithTag(proposalRowTag("img-1")).assertIsDisplayed()

        // 点击第 1 行展开编辑框，修改后可恢复建议值
        rule.onNodeWithTag(proposalRowTag("img-1")).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(proposalFieldTag("img-1")).assertIsDisplayed()
        rule.onAllNodesWithTag(proposalFieldTag("img-2")).assertCountEquals(0)

        rule.onNodeWithTag(proposalFieldTag("img-1")).performTextReplacement("custom_001.jpg")
        rule.waitForIdle()
        assertEquals("custom_001.jpg", naming.overrides["img-1"])
        rule.onNodeWithTag(proposalResetTag("img-1")).assertIsEnabled()

        rule.onNodeWithTag(proposalResetTag("img-1")).performClick()
        rule.waitForIdle()
        assertEquals(null, naming.overrides["img-1"])

        // 点击第 2 行时自动收起第 1 行，保持单行展开互斥
        rule.onNodeWithTag(proposalRowTag("img-2")).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(proposalFieldTag("img-2")).assertIsDisplayed()
        rule.onAllNodesWithTag(proposalFieldTag("img-1")).assertCountEquals(0)
    }

    @Test
    fun `cbz delivery merges summary card hides pack header duplicate and omits volume mark when volume is null`() {
        val displayTitle = "[青水庵] 海辺の記録 第01巻"
        val folder = ImageCollection(
            id = "s3-col-cbz",
            name = displayTitle,
            rootDirName = displayTitle,
            seriesKey = "青水庵/海辺の記録",
            seriesName = "[青水庵] 海辺の記録",
            images = listOf(
                imageItem("c-img-1", "s3-col-cbz", "青水庵/海辺の記録/01", "IMG_001", 1),
                imageItem("c-img-2", "s3-col-cbz", "青水庵/海辺の記録/01", "IMG_002", 2),
            ),
        )
        val volume = comicVolumesFrom(listOf(folder), "MyWorkspace", { true }).single().copy(
            volume = null,
            language = LangChoice.Ja,
            outputExists = true,
        )
        assertTrue(volume.pendingIssues.isNotEmpty())

        rule.setContent {
            PixFoldTheme {
                CollectionWorkbenchScreen(
                    collection = folder,
                    volume = volume,
                    rootPath = "MyWorkspace",
                    organizeState = organizeStateOf(listOf(folder)),
                    onOrganizeStateChange = {},
                    namingState = NamingState(NamingScheme(rootDirName = folder.name)),
                    onNamingStateChange = {},
                    endpoint = DeliveryEndpoint.PackToCbz,
                    onEndpointChange = {},
                    onVolumeChange = {},
                    onBack = {},
                    initialTab = WorkbenchTab.Delivery,
                )
            }
        }
        rule.waitForIdle()

        // 顶栏不再在 volume == null 时错误回退为「卷 01」，而正常展示待确认计数
        rule.onNode(hasText(TestText.of(R.string.shelf_volume_label, "01"), substring = true)).assertDoesNotExist()
        rule.onNode(
            hasText(
                TestText.plural(R.plurals.shelf_status_pending_issues, volume.pendingIssues.size, volume.pendingIssues.size),
                substring = true,
            ) and !hasTestTag(TAG_PACK_PENDING),
        ).assertIsDisplayed()

        // 合并后的 CBZ 摘要卡展示可读图集名（而非内部 ID）、LanguageISO 与单一待确认提示
        rule.onNodeWithTag(TAG_WORKBENCH_CBZ_SUMMARY).assertIsDisplayed()
        rule.onNode(
            hasText(displayTitle) and hasAnyAncestor(hasTestTag(TAG_WORKBENCH_CBZ_SUMMARY)),
        ).assertIsDisplayed()
        rule.onNode(hasText("s3-col-cbz", substring = true)).assertDoesNotExist()
        rule.onNode(
            hasText(TestText.of(R.string.pack_language_iso, "ja"), substring = true) and
                hasAnyAncestor(hasTestTag(TAG_WORKBENCH_CBZ_SUMMARY)),
        ).assertIsDisplayed()

        val expectedPending = TestText.plural(
            R.plurals.workbench_cbz_summary_pending,
            volume.pendingIssues.size,
            volume.pendingIssues.size,
        )
        val expectedVolumeMissing = TestText.of(R.string.domain_pending_volume)
        rule.onNode(
            hasTestTag(TAG_PACK_PENDING) and
                hasText(expectedPending, substring = true) and
                hasText(expectedVolumeMissing, substring = true),
        ).assertIsDisplayed()

        // 重复的 PackHeader 胶囊已移除
        rule.onAllNodesWithTag(TAG_PACK_INCLUDED_COUNT).assertCountEquals(0)
    }

    @Test
    fun `grouped metadata displays updated section titles and equal action buttons`() {
        val folder = sampleFolder()
        val base = comicVolumesFrom(listOf(folder), "MyWorkspace", { false }).single()
        val seedVolume = base.copy(
            titleSug = Suggestion("Suggested Title", "ComicInfo"),
            dirTitleSug = Suggestion("Dir Title", "dir"),
            title = "Edited Title",
            overridden = setOf(MetaField.Title),
        )
        var libState by mutableStateOf(LibraryState("MyWorkspace", listOf(seedVolume), seedVolume.id))

        rule.setContent {
            PixFoldTheme {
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

        rule.onNodeWithTag(TAG_META_ACCEPT_ALL_SUGGESTIONS).assertIsDisplayed().assertIsEnabled()
        rule.onNodeWithTag(TAG_META_FROM_DIR).assertIsDisplayed().assertIsEnabled()

        rule.onNodeWithTag(TAG_METADATA_LIST).performScrollToNode(hasTestTag(TAG_META_GROUP_IDENTITY))
        rule.onNode(
            hasText(TestText.of(R.string.workbench_meta_group_identity)) and
                hasAnyAncestor(hasTestTag(TAG_META_GROUP_IDENTITY)),
        ).assertIsDisplayed()

        rule.onNodeWithTag(TAG_METADATA_LIST).performScrollToNode(hasTestTag(TAG_META_GROUP_NUMBERING))
        rule.onNode(
            hasText(TestText.of(R.string.workbench_meta_group_numbering)) and
                hasAnyAncestor(hasTestTag(TAG_META_GROUP_NUMBERING)),
        ).assertIsDisplayed()

        rule.onNodeWithTag(TAG_METADATA_LIST).performScrollToNode(hasTestTag(TAG_META_GROUP_OUTPUT))
        rule.onNode(
            hasText(TestText.of(R.string.workbench_meta_group_output)) and
                hasAnyAncestor(hasTestTag(TAG_META_GROUP_OUTPUT)),
        ).assertIsDisplayed()

        rule.onNodeWithTag(TAG_METADATA_LIST).performScrollToNode(hasTestTag(TAG_META_FROM_DIR))
        rule.onNodeWithTag(TAG_META_FROM_DIR).performClick()
        rule.waitForIdle()
        assertEquals("Dir Title", libState.activeVolume.title)

        rule.onNodeWithTag(TAG_META_ACCEPT_ALL_SUGGESTIONS).performClick()
        rule.waitForIdle()
        assertEquals("Suggested Title", libState.activeVolume.title)
    }
}

private fun imageItem(id: String, collectionId: String, dir: String, baseName: String, seed: Int): SourceItem =
    SourceItem(
        id = id,
        collectionId = collectionId,
        dir = dir,
        baseName = baseName,
        ext = "jpg",
        sizeBytes = 1024L,
        modifiedEpochMillis = 1_700_000_000_000L + seed,
        createdEpochMillis = null,
        seed = seed,
    )

private fun sampleFolder(): ImageCollection = ImageCollection(
    id = "col-s3",
    name = "SampleFolder",
    rootDirName = "SampleFolder",
    seriesKey = "",
    seriesName = "",
    images = listOf(
        imageItem("img-1", "col-s3", "SampleFolder", "raw_a", 1),
        imageItem("img-2", "col-s3", "SampleFolder", "raw_b", 2),
    ),
)

private fun sampleZip(): ImageCollection = ImageCollection(
    id = "col-zip-s3",
    name = "ArchiveBook",
    rootDirName = "ArchiveBook",
    seriesKey = "",
    seriesName = "",
    images = emptyList(),
    sourceZip = SourceItem(
        id = "zip-s3",
        collectionId = "col-zip-s3",
        dir = "",
        baseName = "ArchiveBook",
        ext = "zip",
        sizeBytes = 10_000L,
        modifiedEpochMillis = 1_700_000_000_003L,
        createdEpochMillis = null,
        seed = 3,
        uri = "content://test/archive-book.zip",
    ),
)
