package com.cyanix.pixfold.ui.bench

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.runtime.saveable.SaverScope
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import com.cyanix.pixfold.domain.bench.DeliveryEndpoint
import com.cyanix.pixfold.domain.bench.WorkbenchTab
import com.cyanix.pixfold.domain.bench.initialBookEditDraft
import com.cyanix.pixfold.domain.comic.comicVolumesFrom
import com.cyanix.pixfold.domain.model.ImageCollection
import com.cyanix.pixfold.domain.model.NamingState
import com.cyanix.pixfold.domain.model.SourceItem
import com.cyanix.pixfold.domain.naming.namingSchemeSeedOf
import com.cyanix.pixfold.domain.organize.organizeStateOf
import com.cyanix.pixfold.domain.source.ArchiveEntryInfo
import com.cyanix.pixfold.domain.source.ArchiveIndexProbe
import com.cyanix.pixfold.domain.source.ArchiveIndexResult
import com.cyanix.pixfold.domain.source.probeCollection
import com.cyanix.pixfold.ui.PixFoldNativeTestHost
import com.cyanix.pixfold.ui.components.TAG_GRID_CARD
import com.cyanix.pixfold.ui.components.TAG_TWO_PANE_LEFT
import com.cyanix.pixfold.ui.components.TAG_TWO_PANE_LEFT_FOOTER
import com.cyanix.pixfold.ui.components.TAG_TWO_PANE_RIGHT
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "zh-rCN-w794dp-h361dp-560dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WorkbenchAndRenameTwoPaneTest {

    @get:Rule
    val rule = createComposeRule()

    private fun sampleCollection(): ImageCollection = ImageCollection(
        id = "wb-1",
        name = "海辺の記録 第01巻",
        rootDirName = "海辺の記録 第01巻",
        seriesKey = "海辺の記録",
        seriesName = "海辺の記録",
        images = (1..8).map { i ->
            SourceItem(
                id = "wb-img-$i",
                collectionId = "wb-1",
                dir = "海辺の記録/01",
                baseName = i.toString().padStart(3, '0'),
                ext = "jpg",
                sizeBytes = 1024L,
                modifiedEpochMillis = 1_734_300_000_000L + i,
                createdEpochMillis = null,
                seed = i,
            )
        },
    )

    @Test
    fun `compact height landscape puts workbench tabs on a single horizontal row`() {
        val col = sampleCollection()
        val vol = comicVolumesFrom(listOf(col), "test") { false }.single()
        rule.setContent {
            PixFoldNativeTestHost {
                CollectionWorkbenchScreen(
                    collection = col,
                    volume = vol,
                    rootPath = "test",
                    organizeState = organizeStateOf(listOf(col)),
                    onOrganizeStateChange = {},
                    namingState = NamingState(namingSchemeSeedOf(listOf(col))),
                    onNamingStateChange = {},
                    endpoint = DeliveryEndpoint.PackToCbz,
                    onEndpointChange = {},
                    onVolumeChange = {},
                    onBack = {},
                    contentInsets = WindowInsets(0),
                )
            }
        }

        val pages = rule.onNodeWithTag(TAG_WORKBENCH_TAB_PAGES).assertIsDisplayed().getUnclippedBoundsInRoot()
        val info = rule.onNodeWithTag(TAG_WORKBENCH_TAB_INFO).assertIsDisplayed().getUnclippedBoundsInRoot()
        val delivery = rule.onNodeWithTag(TAG_WORKBENCH_TAB_DELIVERY).assertIsDisplayed().getUnclippedBoundsInRoot()
        assertEquals(pages.top, info.top, "compact height tabs must sit horizontally")
        assertEquals(info.top, delivery.top, "compact height tabs must sit horizontally")
    }

    @Test
    @Config(qualifiers = "zh-rCN-w1024dp-h640dp-320dpi")
    fun `tablet stacks workbench tabs vertically in left pane`() {
        val col = sampleCollection()
        val vol = comicVolumesFrom(listOf(col), "test") { false }.single()
        rule.setContent {
            PixFoldNativeTestHost {
                CollectionWorkbenchScreen(
                    collection = col,
                    volume = vol,
                    rootPath = "test",
                    organizeState = organizeStateOf(listOf(col)),
                    onOrganizeStateChange = {},
                    namingState = NamingState(namingSchemeSeedOf(listOf(col))),
                    onNamingStateChange = {},
                    endpoint = DeliveryEndpoint.PackToCbz,
                    onEndpointChange = {},
                    onVolumeChange = {},
                    onBack = {},
                    contentInsets = WindowInsets(0),
                )
            }
        }

        val pages = rule.onNodeWithTag(TAG_WORKBENCH_TAB_PAGES).assertIsDisplayed().getUnclippedBoundsInRoot()
        val info = rule.onNodeWithTag(TAG_WORKBENCH_TAB_INFO).assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue(info.top > pages.top, "tablet must render vertical nav items")
    }

    @Test
    fun `workbench activeTab survives state restoration`() {
        val tester = StateRestorationTester(rule)
        val col = sampleCollection()
        val vol = comicVolumesFrom(listOf(col), "test") { false }.single()
        tester.setContent {
            PixFoldNativeTestHost {
                CollectionWorkbenchScreen(
                    collection = col,
                    volume = vol,
                    rootPath = "test",
                    organizeState = organizeStateOf(listOf(col)),
                    onOrganizeStateChange = {},
                    namingState = NamingState(namingSchemeSeedOf(listOf(col))),
                    onNamingStateChange = {},
                    endpoint = DeliveryEndpoint.PackToCbz,
                    onEndpointChange = {},
                    onVolumeChange = {},
                    onBack = {},
                    initialTab = WorkbenchTab.Pages,
                    contentInsets = WindowInsets(0),
                )
            }
        }

        rule.onNodeWithTag(TAG_WORKBENCH_TAB_DELIVERY).performClick()
        rule.onNodeWithTag(TAG_WORKBENCH_CBZ_SUMMARY).assertIsDisplayed()
        tester.emulateSavedInstanceStateRestore()
        rule.onNodeWithTag(TAG_WORKBENCH_CBZ_SUMMARY).assertIsDisplayed()
    }

    @Test
    fun `image preview takes full viewport outside two pane`() {
        val col = sampleCollection()
        val vol = comicVolumesFrom(listOf(col), "test") { false }.single()
        rule.setContent {
            PixFoldNativeTestHost {
                CollectionWorkbenchScreen(
                    collection = col,
                    volume = vol,
                    rootPath = "test",
                    organizeState = organizeStateOf(listOf(col)),
                    onOrganizeStateChange = {},
                    namingState = NamingState(namingSchemeSeedOf(listOf(col))),
                    onNamingStateChange = {},
                    endpoint = DeliveryEndpoint.PackToCbz,
                    onEndpointChange = {},
                    onVolumeChange = {},
                    onBack = {},
                    contentInsets = WindowInsets(0),
                )
            }
        }

        rule.onAllNodesWithTag(TAG_GRID_CARD)[0].performClick()
        rule.waitForIdle()
        assertEquals(0, rule.onAllNodes(androidx.compose.ui.test.hasTestTag(TAG_TWO_PANE_LEFT)).fetchSemanticsNodes().size)
    }

    @Test
    fun `batch rename pins preview button in left footer without right bottom bar`() {
        val col = sampleCollection()
        rule.setContent {
            PixFoldNativeTestHost {
                BatchRenameScreen(
                    allFolderCollections = listOf(col),
                    initialCollectionIds = listOf(col.id),
                    rootPath = "test",
                    organizeState = organizeStateOf(listOf(col)),
                    onOrganizeStateChange = {},
                    namingState = NamingState(namingSchemeSeedOf(listOf(col))),
                    onNamingStateChange = {},
                    onBack = {},
                    contentInsets = WindowInsets(0),
                )
            }
        }

        val leftBounds = rule.onNodeWithTag(TAG_TWO_PANE_LEFT).assertIsDisplayed().getUnclippedBoundsInRoot()
        rule.onNodeWithTag(TAG_TWO_PANE_RIGHT).assertIsDisplayed()
        rule.onNodeWithTag(TAG_TWO_PANE_LEFT_FOOTER).assertIsDisplayed()
        val previewBounds = rule.onNodeWithTag(TAG_RENAME_DESK_PREVIEW).assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue(previewBounds.right <= leftBounds.right + 1.dp, "preview button must be pinned in left footer")
    }

    @Test
    fun `BookEditPickActionSaver round trips ordinal without Java serialization and clamps invalid values`() {
        val scope = SaverScope { true }
        with(BookEditPickActionSaver) {
            assertEquals(-1, scope.save(null))
            assertEquals(0, scope.save(BookEditPickAction.Add))
            assertEquals(1, scope.save(BookEditPickAction.Replace))

            assertEquals(null, restore(-1))
            assertEquals(BookEditPickAction.Add, restore(0))
            assertEquals(BookEditPickAction.Replace, restore(1))
            assertEquals(null, restore(99))
        }
    }

    @Test
    fun `landscape narrow batch rename separates 4-digit count from title without overflow`() {
        val hugeCol = ImageCollection(
            id = "wb-2666",
            name = "长目录合集",
            rootDirName = "长目录合集",
            seriesKey = "s-huge",
            seriesName = "长目录合集",
            images = (1..2666).map { i ->
                SourceItem(
                    id = "huge-$i",
                    collectionId = "wb-2666",
                    dir = "长目录合集",
                    baseName = i.toString().padStart(4, '0'),
                    ext = "jpg",
                    sizeBytes = 1024L,
                    modifiedEpochMillis = 1_734_300_000_000L + i,
                    createdEpochMillis = null,
                    seed = i,
                )
            },
        )
        rule.setContent {
            PixFoldNativeTestHost {
                BatchRenameScreen(
                    allFolderCollections = listOf(hugeCol),
                    initialCollectionIds = listOf(hugeCol.id),
                    rootPath = "test",
                    organizeState = organizeStateOf(listOf(hugeCol)),
                    onOrganizeStateChange = {},
                    namingState = NamingState(namingSchemeSeedOf(listOf(hugeCol))),
                    onNamingStateChange = {},
                    onBack = {},
                    contentInsets = WindowInsets(0),
                )
            }
        }
        rule.waitForIdle()

        val leftBounds = rule.onNodeWithTag(TAG_TWO_PANE_LEFT).assertIsDisplayed().getUnclippedBoundsInRoot()
        val titleNode = rule.onNodeWithText("批量重命名").assertIsDisplayed()
        val titleLayouts = mutableListOf<TextLayoutResult>()
        titleNode.fetchSemanticsNode().config.forEach { (key, value) ->
            if (key.name == "GetTextLayoutResult") {
                @Suppress("UNCHECKED_CAST")
                val action = value as androidx.compose.ui.semantics.AccessibilityAction<(MutableList<TextLayoutResult>) -> Boolean>
                val _ = action.action?.invoke(titleLayouts)
            }
        }
        assertTrue(
            titleLayouts.isNotEmpty() && !titleLayouts.first().hasVisualOverflow,
            "窄左栏顶栏标题「批量重命名」不应视觉溢出",
        )
        val countNode = rule.onNodeWithText("2666 张").assertIsDisplayed()
        val countBounds = countNode.getUnclippedBoundsInRoot()
        assertTrue(countBounds.right <= leftBounds.right + 1.dp, "张数摘要应位于左栏内: $countBounds vs $leftBounds")
        val countLayouts = mutableListOf<TextLayoutResult>()
        countNode.fetchSemanticsNode().config.forEach { (key, value) ->
            if (key.name == "GetTextLayoutResult") {
                @Suppress("UNCHECKED_CAST")
                val action = value as androidx.compose.ui.semantics.AccessibilityAction<(MutableList<TextLayoutResult>) -> Boolean>
                val _ = action.action?.invoke(countLayouts)
            }
        }
        val countLayout = countLayouts.firstOrNull()
        assertTrue(
            countLayout != null && countLayout.lineCount == 1 && countBounds.right <= leftBounds.right + 1.dp,
            "次行张数「2666 张」应单行完整展示在左栏内",
        )
        assertTrue(
            countLayout.getLineRight(0) <= countLayout.size.width + 1f ||
                countLayout.getLineEnd(0) == "2666 张".length,
            "次行张数「2666 张」不应发生截断 (lineRight=${countLayout.getLineRight(0)}, width=${countLayout.size.width}, end=${countLayout.getLineEnd(0)}, overflowW=${countLayout.didOverflowWidth})",
        )
    }

    @Test
    fun `landscape s7 book edit keeps replace and delete buttons fully unclipped above footer`() {
        val archive = ImageCollection(
            id = "cbz-1599",
            name = "测试归档 1599 页",
            rootDirName = "测试归档 1599 页",
            seriesKey = "s-cbz",
            seriesName = "测试归档",
            images = emptyList(),
            packedCbz = SourceItem(
                id = "cbz-1599-item",
                collectionId = "cbz-1599",
                dir = "",
                baseName = "测试归档 1599 页",
                ext = "cbz",
                sizeBytes = 4096L,
                modifiedEpochMillis = 1_734_500_000_000L,
                createdEpochMillis = null,
                seed = 1599,
                uri = "content://test/cbz-1599.cbz",
            ),
        )
        val probed = probeCollection(
            archive,
            ArchiveIndexProbe {
                ArchiveIndexResult(
                    entries = (1..1599).map { ArchiveEntryInfo("${it.toString().padStart(4, '0')}.jpg", 100L) },
                    hasComicInfo = true,
                )
            },
        )
        val vol = comicVolumesFrom(listOf(archive), "test") { false }.single()
        rule.setContent {
            PixFoldNativeTestHost {
                CollectionWorkbenchScreen(
                    collection = archive,
                    volume = vol,
                    rootPath = "test",
                    organizeState = organizeStateOf(listOf(archive)),
                    onOrganizeStateChange = {},
                    namingState = NamingState(namingSchemeSeedOf(listOf(archive))),
                    onNamingStateChange = {},
                    endpoint = DeliveryEndpoint.PackToCbz,
                    onEndpointChange = {},
                    onVolumeChange = {},
                    onBack = {},
                    probedSource = probed,
                    initialTab = WorkbenchTab.Pages,
                    initialBookEditMode = true,
                    initialBookEditDraft = initialBookEditDraft(probed.entries),
                    contentInsets = WindowInsets(left = 40.dp, top = 40.dp),
                )
            }
        }
        rule.waitForIdle()

        rule.onNodeWithText("共 1599 张 · +0 增 · 0 替 · -0 删").assertIsDisplayed()
        val footerBounds = rule.onNodeWithTag(TAG_TWO_PANE_LEFT_FOOTER).assertIsDisplayed().getUnclippedBoundsInRoot()
        val addBounds = rule.onNodeWithTag(TAG_BOOK_EDIT_ADD).assertIsDisplayed().getUnclippedBoundsInRoot()
        val replaceBounds = rule.onNodeWithTag(TAG_BOOK_EDIT_REPLACE).assertIsDisplayed().getUnclippedBoundsInRoot()
        val deleteBounds = rule.onNodeWithTag(TAG_BOOK_EDIT_DELETE).assertIsDisplayed().getUnclippedBoundsInRoot()
        val addHeight = addBounds.bottom - addBounds.top
        val replaceHeight = replaceBounds.bottom - replaceBounds.top
        val deleteHeight = deleteBounds.bottom - deleteBounds.top
        assertTrue(addHeight >= 48.dp, "添加页面按钮高度应 ≥48dp，实际=$addHeight")
        assertTrue(replaceHeight >= 48.dp, "替换所选按钮高度应 ≥48dp，实际=$replaceHeight")
        assertTrue(deleteHeight >= 48.dp, "删除所选按钮高度应 ≥48dp，实际=$deleteHeight")
        assertTrue(
            replaceBounds.bottom <= footerBounds.top + 1.dp,
            "S7 次行按钮底缘不应被 leftFooter 裁切（replace.bottom=${replaceBounds.bottom}, footer.top=${footerBounds.top}）",
        )
    }
}
