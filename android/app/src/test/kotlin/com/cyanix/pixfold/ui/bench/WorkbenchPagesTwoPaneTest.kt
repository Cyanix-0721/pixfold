package com.cyanix.pixfold.ui.bench

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.cyanix.pixfold.domain.model.ImageCollection
import com.cyanix.pixfold.domain.model.SourceItem
import com.cyanix.pixfold.domain.organize.organizeStateOf
import com.cyanix.pixfold.domain.source.ProbedRole
import com.cyanix.pixfold.domain.source.ProbedSource
import com.cyanix.pixfold.domain.source.ProbedSourceKind
import com.cyanix.pixfold.ui.PixFoldNativeTestHost
import com.cyanix.pixfold.ui.components.TAG_GRID_CARD
import com.cyanix.pixfold.ui.components.adaptiveColumnCount
import com.cyanix.pixfold.ui.organize.SortAndPreviewPage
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
class WorkbenchPagesTwoPaneTest {

    @get:Rule
    val rule = createComposeRule()

    private fun sampleCollection(count: Int = 12): ImageCollection {
        val items = (1..count).map { i ->
            SourceItem(
                id = "p-$i",
                collectionId = "c-1",
                dir = "test",
                baseName = i.toString().padStart(3, '0'),
                ext = "jpg",
                sizeBytes = 1024L,
                modifiedEpochMillis = 1_734_300_000_000L + i,
                createdEpochMillis = null,
                seed = i,
            )
        }
        return ImageCollection(
            id = "c-1",
            name = "测试图集",
            rootDirName = "测试图集",
            seriesKey = "",
            seriesName = "",
            images = items,
        )
    }

    private fun sortedCardBounds() = rule.onAllNodesWithTag(TAG_GRID_CARD)
        .fetchSemanticsNodes()
        .map { it.boundsInRoot }
        .sortedWith(compareBy({ it.top }, { it.left }))

    @Test
    fun `landscapeDefaultColumns beats adaptive width in two pane`() {
        val col = sampleCollection(10)
        rule.setContent {
            PixFoldNativeTestHost {
                Box(modifier = Modifier.width(489.dp).fillMaxHeight()) {
                    SortAndPreviewPage(
                        collections = listOf(col),
                        contentInsets = WindowInsets(0),
                        externalState = organizeStateOf(listOf(col)),
                        landscapeDefaultColumns = 3,
                        availableGridWidthDp = 489.dp,
                        showInlineControls = false,
                    )
                }
            }
        }

        val cards = sortedCardBounds()
        assertTrue(cards.size >= 4, "expected >=4 visible cards, got ${cards.size}")
        assertEquals(cards[0].top, cards[2].top, 1f, "items 1..3 share row 0")
        assertTrue(cards[3].top > cards[0].top + 1f, "landscapeDefaultColumns=3 must wrap item 4 to row 1")
    }

    @Test
    fun `unset setting uses availableGridWidthDp instead of full screen width`() {
        val col = sampleCollection(12)
        val rightWidth = 489.dp
        val expectedCols = adaptiveColumnCount(rightWidth)
        rule.setContent {
            PixFoldNativeTestHost {
                SortAndPreviewPage(
                    collections = listOf(col),
                    contentInsets = WindowInsets(0),
                    externalState = organizeStateOf(listOf(col)),
                    availableGridWidthDp = rightWidth,
                )
            }
        }

        // First row should hold exactly expectedCols items (not full-screen 794dp count)
        val cards = sortedCardBounds()
        assertTrue(cards.size > expectedCols, "expected >$expectedCols cards, got ${cards.size}")
        assertEquals(cards[0].top, cards[expectedCols - 1].top, 1f, "item $expectedCols stays on row 0 (expectedCols=$expectedCols)")
        assertTrue(cards[expectedCols].top > cards[0].top + 1f, "item ${expectedCols + 1} wraps to row 1 (expectedCols=$expectedCols)")
    }

    @Test
    @Config(qualifiers = "zh-rCN-w1024dp-h640dp-320dpi")
    fun `tablet archive pages are not locked to hardcoded 4 columns`() {
        val col = sampleCollection(12).copy(
            packedCbz = SourceItem(
                id = "arch-1",
                collectionId = "c-1",
                dir = "",
                baseName = "测试归档",
                ext = "cbz",
                sizeBytes = 2048L,
                modifiedEpochMillis = 1_734_300_000_000L,
                createdEpochMillis = null,
                seed = 99,
            ),
        )
        val probed = ProbedSource(
            collectionId = col.id,
            sourceKind = ProbedSourceKind.Cbz,
            role = ProbedRole.Collection,
            entries = col.images,
            coverItem = col.images.first(),
            pageCount = col.images.size,
            hasComicInfo = true,
            probeFailed = false,
        )
        val expectedCols = adaptiveColumnCount(683.dp)
        assertTrue(expectedCols > 4, "sanity: 683dp should yield >4 columns, got $expectedCols")

        rule.setContent {
            PixFoldNativeTestHost {
                CollectionWorkbenchScreen(
                    collection = col,
                    volume = null,
                    rootPath = "test",
                    organizeState = organizeStateOf(listOf(col)),
                    onOrganizeStateChange = {},
                    namingState = com.cyanix.pixfold.domain.model.NamingState(
                        com.cyanix.pixfold.domain.naming.namingSchemeSeedOf(listOf(col)),
                    ),
                    onNamingStateChange = {},
                    endpoint = com.cyanix.pixfold.domain.bench.DeliveryEndpoint.PackToCbz,
                    onEndpointChange = {},
                    onVolumeChange = {},
                    onBack = {},
                    probedSource = probed,
                    portraitDefaultColumns = 4,
                    contentInsets = WindowInsets(0),
                )
            }
        }

        // Fifth item must sit on the first row instead of wrapping after hardcoded 4
        val cards = sortedCardBounds()
        assertTrue(cards.size >= 5, "expected >=5 visible cards, got ${cards.size}")
        assertEquals(cards[0].top, cards[4].top, 1f, "tablet archive right pane must not lock to 4 columns")
    }
}
