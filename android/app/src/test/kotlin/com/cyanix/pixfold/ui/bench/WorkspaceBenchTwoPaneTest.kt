package com.cyanix.pixfold.ui.bench

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import com.cyanix.pixfold.domain.bench.BenchSection
import com.cyanix.pixfold.domain.bench.buildInitialBenchState
import com.cyanix.pixfold.domain.bench.confirmAllHighConfidence
import com.cyanix.pixfold.domain.bench.markRecentCollection
import com.cyanix.pixfold.domain.bench.switchSection
import com.cyanix.pixfold.domain.model.ImageCollection
import com.cyanix.pixfold.domain.model.SourceItem
import com.cyanix.pixfold.domain.source.ArchiveEntryInfo
import com.cyanix.pixfold.domain.source.ArchiveIndexProbe
import com.cyanix.pixfold.domain.source.ArchiveIndexResult
import com.cyanix.pixfold.domain.source.WorkspaceHandle
import com.cyanix.pixfold.domain.source.probeCollection
import com.cyanix.pixfold.ui.PixFoldNativeTestHost
import com.cyanix.pixfold.ui.components.TAG_TWO_PANE_LEFT
import com.cyanix.pixfold.ui.components.TAG_TWO_PANE_LEFT_FOOTER
import com.cyanix.pixfold.ui.components.TAG_TWO_PANE_RIGHT
import com.cyanix.pixfold.ui.workspace.WorkspaceState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "zh-rCN-w794dp-h361dp-560dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WorkspaceBenchTwoPaneTest {

    @get:Rule
    val rule = createComposeRule()

    private val handle = WorkspaceHandle(
        treeUri = "content://com.android.externalstorage.documents/tree/primary%3AComics%2Ftest",
        displayName = "test",
    )

    private fun sampleCollections(): List<ImageCollection> = (1..6).map { index ->
        ImageCollection(
            id = "col-$index",
            name = "图集 $index",
            rootDirName = "图集 $index",
            seriesKey = "series-a",
            seriesName = "海辺の記録",
            images = listOf(
                SourceItem(
                    id = "img-$index-1",
                    collectionId = "col-$index",
                    dir = "series-a/col-$index",
                    baseName = "001",
                    ext = "jpg",
                    sizeBytes = 1024L,
                    modifiedEpochMillis = 1_734_300_000_000L + index,
                    createdEpochMillis = null,
                    seed = index,
                ),
            ),
        )
    }

    @Test
    fun `triage landscape renders controls and confirm all in left pane`() {
        val collections = sampleCollections()
        var benchState by mutableStateOf(buildInitialBenchState(handle.treeUri, collections))

        rule.setContent {
            PixFoldNativeTestHost {
                WorkspaceBenchScreen(
                    workspaceState = WorkspaceState.Ready(handle, collections),
                    benchState = benchState,
                    onBenchStateChange = { benchState = it },
                    onPickWorkspace = {},
                    onOpenWorkspaceList = {},
                    onStartScan = {},
                    onOpenCollection = {},
                    onOpenActivity = {},
                    onOpenSettings = {},
                    contentInsets = WindowInsets(0),
                )
            }
        }

        val leftBounds = rule.onNodeWithTag(TAG_TWO_PANE_LEFT).assertIsDisplayed().getUnclippedBoundsInRoot()
        val rightBounds = rule.onNodeWithTag(TAG_TWO_PANE_RIGHT).assertIsDisplayed().getUnclippedBoundsInRoot()
        rule.onNodeWithTag(TAG_TWO_PANE_LEFT_FOOTER).assertIsDisplayed()
        val confirmBounds = rule.onNodeWithTag(TAG_TRIAGE_CONFIRM_ALL).assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue(confirmBounds.right <= leftBounds.right + 1.dp, "confirm all must stay in left pane")
        assertTrue(leftBounds.right <= rightBounds.left + 2.dp, "left pane must sit left of right pane")
    }

    @Test
    fun `shelf multi select moves batch actions into left pane with no right bottom bar`() {
        val collections = sampleCollections()
        var benchState by mutableStateOf(
            switchSection(
                confirmAllHighConfidence(buildInitialBenchState(handle.treeUri, collections)),
                BenchSection.Shelf,
            ),
        )

        rule.setContent {
            PixFoldNativeTestHost {
                WorkspaceBenchScreen(
                    workspaceState = WorkspaceState.Ready(handle, collections),
                    benchState = benchState,
                    onBenchStateChange = { benchState = it },
                    onPickWorkspace = {},
                    onOpenWorkspaceList = {},
                    onStartScan = {},
                    onOpenCollection = {},
                    onOpenActivity = {},
                    onOpenSettings = {},
                    initialSelectedShelfIds = setOf("col-1", "col-2"),
                    contentInsets = WindowInsets(0),
                )
            }
        }

        val leftBounds = rule.onNodeWithTag(TAG_TWO_PANE_LEFT).assertIsDisplayed().getUnclippedBoundsInRoot()
        val batchBounds = rule.onNodeWithTag(TAG_SHELF_BATCH_BAR).assertIsDisplayed().getUnclippedBoundsInRoot()
        val selBounds = rule.onNodeWithTag(TAG_SHELF_SELECTION_BAR).assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue(batchBounds.right <= leftBounds.right + 1.dp, "batch actions must live in left pane")
        assertTrue(selBounds.right <= leftBounds.right + 1.dp, "selection bar must live in left pane")
    }

    @Test
    fun `shelf selection survives state restoration`() {
        val restorationTester = StateRestorationTester(rule)
        val collections = sampleCollections()
        val shelfState = switchSection(
            confirmAllHighConfidence(buildInitialBenchState(handle.treeUri, collections)),
            BenchSection.Shelf,
        )

        restorationTester.setContent {
            PixFoldNativeTestHost {
                WorkspaceBenchScreen(
                    workspaceState = WorkspaceState.Ready(handle, collections),
                    benchState = shelfState,
                    onBenchStateChange = {},
                    onPickWorkspace = {},
                    onOpenWorkspaceList = {},
                    onStartScan = {},
                    onOpenCollection = {},
                    onOpenActivity = {},
                    onOpenSettings = {},
                    initialSelectedShelfIds = setOf("col-1", "col-3"),
                    contentInsets = WindowInsets(0),
                )
            }
        }

        rule.onNodeWithTag(TAG_SHELF_SELECTION_BAR).assertIsDisplayed()
        restorationTester.emulateSavedInstanceStateRestore()
        rule.onNodeWithTag(TAG_SHELF_SELECTION_BAR).assertIsDisplayed()
        rule.onNodeWithTag(TAG_SHELF_BATCH_BAR).assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "zh-rCN-w1024dp-h640dp-320dpi")
    fun `tablet shelf uses adaptive 5 columns and shows two panes`() {
        val collections = sampleCollections()
        val shelfState = switchSection(
            confirmAllHighConfidence(buildInitialBenchState(handle.treeUri, collections)),
            BenchSection.Shelf,
        )

        rule.setContent {
            PixFoldNativeTestHost {
                WorkspaceBenchScreen(
                    workspaceState = WorkspaceState.Ready(handle, collections),
                    benchState = shelfState,
                    onBenchStateChange = {},
                    onPickWorkspace = {},
                    onOpenWorkspaceList = {},
                    onStartScan = {},
                    onOpenCollection = {},
                    onOpenActivity = {},
                    onOpenSettings = {},
                    contentInsets = WindowInsets(0),
                )
            }
        }

        rule.onNodeWithTag(TAG_TWO_PANE_LEFT).assertIsDisplayed()
        rule.onNodeWithTag(TAG_TWO_PANE_RIGHT).assertIsDisplayed()
        val c1 = rule.onNodeWithTag(shelfCardTag("col-1")).getUnclippedBoundsInRoot()
        val c5 = rule.onNodeWithTag(shelfCardTag("col-5")).getUnclippedBoundsInRoot()
        assertTrue(c5.top == c1.top, "tablet 683dp right pane should fit 5 shelf cards on first row (c1=${c1.top}, c5=${c5.top})")
    }

    @Test
    fun `landscape idle top bar respects horizontal display cutout inset`() {
        rule.setContent {
            PixFoldNativeTestHost {
                WorkspaceBenchScreen(
                    workspaceState = WorkspaceState.Idle(handle),
                    benchState = buildInitialBenchState(handle.treeUri, emptyList()),
                    onBenchStateChange = {},
                    onPickWorkspace = {},
                    onOpenWorkspaceList = {},
                    onStartScan = {},
                    onOpenCollection = {},
                    onOpenActivity = {},
                    onOpenSettings = {},
                    contentInsets = WindowInsets(left = 40.dp, top = 40.dp),
                )
            }
        }

        val titleBounds = rule.onNodeWithText("PixFold").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue(
            titleBounds.left >= 52.dp,
            "横屏非双栏态 PixFold 标题应避开左侧 40dp 挖孔区（预期 ≥52dp），实际 left=${titleBounds.left}",
        )
    }

    @Test
    fun `landscape shelf continue last stacks title and meta so long title keeps full width`() {
        val longTitle = "青水庵 海辺の記録 特别総集編 完整收藏纪念版 第01巻 修订"
        val cbz = ImageCollection(
            id = "col-cbz",
            name = longTitle,
            rootDirName = longTitle,
            seriesKey = "series-a",
            seriesName = "海辺の記録",
            images = emptyList(),
            packedCbz = SourceItem(
                id = "col-cbz-item",
                collectionId = "col-cbz",
                dir = "",
                baseName = longTitle,
                ext = "cbz",
                sizeBytes = 2048L,
                modifiedEpochMillis = 1_734_500_000_000L,
                createdEpochMillis = null,
                seed = 99,
                uri = "content://test/col-cbz.cbz",
            ),
        )
        val collections = listOf(cbz)
        val probed = mapOf(
            cbz.id to probeCollection(
                cbz,
                ArchiveIndexProbe {
                    ArchiveIndexResult(
                        entries = (1..1599).map { ArchiveEntryInfo("${it.toString().padStart(4, '0')}.jpg", 100L) },
                        hasComicInfo = true,
                    )
                },
            ),
        )
        val benchState = markRecentCollection(
            switchSection(
                confirmAllHighConfidence(buildInitialBenchState(handle.treeUri, collections)),
                BenchSection.Shelf,
            ),
            cbz.id,
        )

        rule.setContent {
            PixFoldNativeTestHost {
                WorkspaceBenchScreen(
                    workspaceState = WorkspaceState.Ready(handle, collections),
                    benchState = benchState,
                    onBenchStateChange = {},
                    onPickWorkspace = {},
                    onOpenWorkspaceList = {},
                    onStartScan = {},
                    onOpenCollection = {},
                    onOpenActivity = {},
                    onOpenSettings = {},
                    probedByCollectionId = probed,
                    contentInsets = WindowInsets(0),
                )
            }
        }

        rule.onNodeWithTag(TAG_SHELF_CONTINUE_LAST).assertIsDisplayed()
        val titleBounds = rule.onNodeWithText(longTitle, useUnmergedTree = true)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val metaBounds = rule.onNodeWithText("CBZ · 1599 张", useUnmergedTree = true)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val titleWidth = titleBounds.right - titleBounds.left
        assertTrue(
            titleWidth >= 100.dp,
            "横屏左栏「继续上次」长书名应占满独立一行宽度（≥100dp），实际=$titleWidth",
        )
        assertTrue(
            metaBounds.top >= titleBounds.bottom - 1.dp,
            "元信息应堆叠在书名下方独立一行（meta.top=${metaBounds.top}, title.bottom=${titleBounds.bottom}）",
        )
    }
}
