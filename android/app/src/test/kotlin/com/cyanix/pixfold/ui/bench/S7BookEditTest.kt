package com.cyanix.pixfold.ui.bench

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.cyanix.pixfold.R
import com.cyanix.pixfold.TestText
import com.cyanix.pixfold.data.saf.SafPageBytes
import com.cyanix.pixfold.domain.bench.ActivityKind
import com.cyanix.pixfold.domain.bench.DeliveryEndpoint
import com.cyanix.pixfold.domain.bench.WorkbenchTab
import com.cyanix.pixfold.domain.comic.comicVolumesFrom
import com.cyanix.pixfold.domain.model.ImageCollection
import com.cyanix.pixfold.domain.model.NamingState
import com.cyanix.pixfold.domain.model.SourceItem
import com.cyanix.pixfold.domain.naming.namingSchemeSeedOf
import com.cyanix.pixfold.domain.organize.organizeStateOf
import com.cyanix.pixfold.domain.plan.ExecutionReport
import com.cyanix.pixfold.domain.source.ArchiveEntryInfo
import com.cyanix.pixfold.domain.source.ArchiveEntryUri
import com.cyanix.pixfold.domain.source.ArchiveIndexResult
import com.cyanix.pixfold.domain.source.probeCollection
import com.cyanix.pixfold.ui.plan.TAG_CONFIRM_OK
import com.cyanix.pixfold.ui.plan.TAG_PLAN_CONFIRM
import com.cyanix.pixfold.ui.theme.PixFoldTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * S7 改书（增删替换页、差异预览、重打包交付与归档字节流回退）UI 交互测试。
 *
 * 不加 `@GraphicsMode(NATIVE)`，避免污染同进程 classloader。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w361dp-h794dp-560dpi")
class S7BookEditTest {

    @get:Rule
    val rule = createComposeRule()

    @Test
    fun `edit mode selects pages and deletes them updating summary`() {
        val col = s7TestFolder()
        val volume = comicVolumesFrom(listOf(col), "test", { false }).single()

        rule.setContent {
            PixFoldTheme {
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
                    initialTab = WorkbenchTab.Pages,
                )
            }
        }
        rule.waitForIdle()

        rule.onNodeWithTag(TAG_BOOK_EDIT_TOGGLE).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_BOOK_EDIT_GRID).assertIsDisplayed()

        rule.onNodeWithTag(bookEditPageTag("p-1")).performClick()
        rule.onNodeWithTag(bookEditPageTag("p-2")).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_BOOK_EDIT_DELETE).assertIsEnabled().performClick()
        rule.waitForIdle()

        rule.onAllNodesWithTag(bookEditPageTag("p-1")).assertCountEquals(0)
        rule.onAllNodesWithTag(bookEditPageTag("p-2")).assertCountEquals(0)
        rule.onNodeWithTag(bookEditPageTag("p-3")).assertIsDisplayed()
        rule.onNodeWithText(TestText.of(R.string.book_edit_summary_line, 2, 0, 0, 2)).assertIsDisplayed()
    }

    @Test
    fun `replace preview switches mode, applies replacement, and changed only filter narrows grid`() {
        val col = s7TestFolder()
        val volume = comicVolumesFrom(listOf(col), "test", { false }).single()
        val hdReplacements = listOf(
            SourceItem("hd-2", col.id, "", "HD_002", "png", 8000L, 1_734_700_000_000L, null, 20),
            SourceItem("hd-1", col.id, "", "HD_001", "png", 8000L, 1_734_700_000_001L, null, 21),
        )

        rule.setContent {
            PixFoldTheme {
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
                    initialTab = WorkbenchTab.Pages,
                    initialBookEditMode = true,
                    onPickExternalImages = { onPicked -> onPicked(hdReplacements) },
                )
            }
        }
        rule.waitForIdle()

        rule.onNodeWithTag(bookEditPageTag("p-1")).performClick()
        rule.onNodeWithTag(bookEditPageTag("p-2")).performClick()
        rule.onNodeWithTag(TAG_BOOK_EDIT_REPLACE).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_BOOK_REPLACE_SHEET).assertIsDisplayed()

        // 按尾号匹配：p-1 -> HD_001、p-2 -> HD_002
        rule.onNodeWithTag(TAG_BOOK_REPLACE_MODE_NUMBER).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_BOOK_REPLACE_CONFIRM).assertIsEnabled().performClick()
        rule.waitForIdle()

        rule.onNodeWithText(TestText.of(R.string.book_edit_summary_line, 4, 0, 2, 0)).assertIsDisplayed()
        rule.onNodeWithTag(TAG_BOOK_EDIT_FILTER_CHANGED).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(bookEditPageTag("hd-1")).assertIsDisplayed()
        rule.onNodeWithTag(bookEditPageTag("hd-2")).assertIsDisplayed()
        rule.onAllNodesWithTag(bookEditPageTag("p-3")).assertCountEquals(0)
    }

    @Test
    fun `add pages sheet shows renumber hint and appends page with added badge`() {
        val col = s7TestFolder()
        val volume = comicVolumesFrom(listOf(col), "test", { false }).single()
        val extra = listOf(
            SourceItem("add-1", col.id, "", "page_005", "jpg", 5000L, 1_734_800_000_000L, null, 30),
        )

        rule.setContent {
            PixFoldTheme {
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
                    initialTab = WorkbenchTab.Pages,
                    initialBookEditMode = true,
                    onPickExternalImages = { onPicked -> onPicked(extra) },
                )
            }
        }
        rule.waitForIdle()

        rule.onNodeWithTag(TAG_BOOK_EDIT_ADD).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_BOOK_ADD_SHEET).assertIsDisplayed()
        rule.onNodeWithText(TestText.of(R.string.book_edit_add_renumber_hint)).assertIsDisplayed()
        rule.onNodeWithTag(TAG_BOOK_ADD_NAME).performClick()
        rule.onNodeWithTag(TAG_BOOK_ADD_CONFIRM).performClick()
        rule.waitForIdle()

        rule.onNodeWithTag(bookEditPageTag("add-1")).assertIsDisplayed()
        rule.onNodeWithText(TestText.of(R.string.book_edit_summary_line, 5, 1, 0, 0)).assertIsDisplayed()
    }

    @Test
    fun `archive cbz edits pages and jumps to delivery showing diff summary`() {
        val cbz = s7TestCbz()
        val probed = probeCollection(cbz) {
            ArchiveIndexResult(
                entries = listOf(
                    ArchiveEntryInfo("001.jpg", 100_000L),
                    ArchiveEntryInfo("002.jpg", 100_000L),
                ),
                hasComicInfo = true,
            )
        }
        val volume = comicVolumesFrom(listOf(cbz), "test", { true }).single()
        var endpoint by mutableStateOf(DeliveryEndpoint.PackToCbz)
        val extra = listOf(
            SourceItem("add-cbz", cbz.id, "", "003", "jpg", 100_000L, 1_734_800_000_000L, null, 40),
        )

        rule.setContent {
            PixFoldTheme {
                CollectionWorkbenchScreen(
                    collection = cbz,
                    volume = volume,
                    rootPath = "test",
                    organizeState = organizeStateOf(listOf(cbz)),
                    onOrganizeStateChange = {},
                    namingState = NamingState(namingSchemeSeedOf(listOf(cbz))),
                    onNamingStateChange = {},
                    endpoint = endpoint,
                    onEndpointChange = { endpoint = it },
                    onVolumeChange = {},
                    onBack = {},
                    initialTab = WorkbenchTab.Pages,
                    probedSource = probed,
                    onPickExternalImages = { onPicked -> onPicked(extra) },
                )
            }
        }
        rule.waitForIdle()

        rule.onNodeWithTag(TAG_BOOK_EDIT_TOGGLE).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_BOOK_EDIT_ADD).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_BOOK_ADD_CONFIRM).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_BOOK_EDIT_GO_DELIVERY).performClick()
        rule.waitForIdle()

        rule.onNodeWithTag(TAG_WORKBENCH_BOOK_DIFF_SUMMARY).assertIsDisplayed()
        rule.onNodeWithText(TestText.of(R.string.book_edit_delivery_diff, 3, 1, 0, 0)).assertIsDisplayed()
    }

    @Test
    fun `repacking after deleting all pages records failed package activity`() {
        val col = s7TestFolder().copy(images = s7TestFolder().images.take(1))
        val volume = comicVolumesFrom(listOf(col), "test", { false }).single()
        var recordedKind: ActivityKind? = null
        var recordedReport: ExecutionReport? = null

        rule.setContent {
            PixFoldTheme {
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
                    initialTab = WorkbenchTab.Pages,
                    initialBookEditMode = true,
                    onActivityRecorded = { kind, report ->
                        recordedKind = kind
                        recordedReport = report
                    },
                )
            }
        }
        rule.waitForIdle()

        // 删除全部 1 页 → 跳交付 → 执行打包（应失败 1 项，证明 effectiveVolume 已生效！）
        rule.onNodeWithTag(bookEditPageTag("p-1")).performClick()
        rule.onNodeWithTag(TAG_BOOK_EDIT_DELETE).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_BOOK_EDIT_GO_DELIVERY).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_PLAN_CONFIRM).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_CONFIRM_OK).performClick()
        rule.waitForIdle()

        assertEquals(ActivityKind.Package, recordedKind)
        assertTrue((recordedReport?.failedCount ?: 0) >= 1)
    }

    @Test
    fun `saf page bytes returns null cleanly for unreadable archive entry uri`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val pageBytes = SafPageBytes(context)
        val missingUri = ArchiveEntryUri.encode("content://missing/book.cbz", "001.jpg")
        assertNull(pageBytes.bytesOf(missingUri))
        assertNull(pageBytes.openStream(missingUri))
    }
}

private fun s7TestFolder(): ImageCollection = ImageCollection(
    id = "s7-t-1",
    name = "Book_01",
    rootDirName = "Book_01",
    seriesKey = "",
    seriesName = "",
    images = (1..4).map { idx ->
        SourceItem(
            id = "p-$idx",
            collectionId = "s7-t-1",
            dir = "Book_01",
            baseName = "page_${idx.toString().padStart(3, '0')}",
            ext = "jpg",
            sizeBytes = 2048L,
            modifiedEpochMillis = 1_734_600_000_000L + idx,
            createdEpochMillis = null,
            seed = idx,
        )
    },
)

private fun s7TestCbz(): ImageCollection = ImageCollection(
    id = "s7-cbz-1",
    name = "Packed_01",
    rootDirName = "Packed_01",
    seriesKey = "",
    seriesName = "",
    images = emptyList(),
    packedCbz = SourceItem(
        id = "s7-cbz-file",
        collectionId = "s7-cbz-1",
        dir = "",
        baseName = "Packed_01",
        ext = "cbz",
        sizeBytes = 4096L,
        modifiedEpochMillis = 1_734_600_000_000L,
        createdEpochMillis = null,
        seed = 9,
        uri = "content://test/packed_01.cbz",
    ),
)
