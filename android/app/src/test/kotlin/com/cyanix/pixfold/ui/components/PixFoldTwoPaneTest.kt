package com.cyanix.pixfold.ui.components

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material3.Text
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import com.cyanix.pixfold.ui.theme.PixFoldTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "zh-rCN-w794dp-h361dp-560dpi")
class PixFoldTwoPaneTest {

    @get:Rule
    val rule = createComposeRule()

    @Test
    fun `portrait phone stays single pane`() {
        val metrics = computePixFoldLayoutMetrics(availableWidth = 361.dp, availableHeight = 794.dp)
        assertFalse(metrics.isTwoPane)
        assertFalse(metrics.isCompactHeight)
        assertEquals(0.dp, metrics.leftPaneWidth)
        assertEquals(361.dp, metrics.rightPaneWidth)
    }

    @Test
    fun `just below 600dp stays single pane and at 600dp enters two pane`() {
        val narrow = computePixFoldLayoutMetrics(availableWidth = 599.dp, availableHeight = 400.dp)
        assertFalse(narrow.isTwoPane)

        val wide = computePixFoldLayoutMetrics(availableWidth = 600.dp, availableHeight = 400.dp)
        assertTrue(wide.isTwoPane)
        assertTrue(wide.isCompactHeight)
        assertEquals(248.dp, wide.leftPaneWidth)
        assertEquals(351.dp, wide.rightPaneWidth)
    }

    @Test
    fun `landscape phone 742x320 computes compact height and left right widths`() {
        val metrics = computePixFoldLayoutMetrics(availableWidth = 742.dp, availableHeight = 320.dp)
        assertTrue(metrics.isTwoPane)
        assertTrue(metrics.isCompactHeight)
        assertTrue(abs(metrics.leftPaneWidth.value - 252.28f) <= 1f, "left=${metrics.leftPaneWidth}")
        assertTrue(abs(metrics.rightPaneWidth.value - 488.72f) <= 1f, "right=${metrics.rightPaneWidth}")
    }

    @Test
    fun `tablet 1024x640 computes non compact height with 340dp left cap`() {
        val metrics = computePixFoldLayoutMetrics(availableWidth = 1024.dp, availableHeight = 640.dp)
        assertTrue(metrics.isTwoPane)
        assertFalse(metrics.isCompactHeight)
        assertEquals(340.dp, metrics.leftPaneWidth)
        assertEquals(683.dp, metrics.rightPaneWidth)
    }

    @Test
    fun `twoPaneRightWidthOf matches layout formula`() {
        assertEquals(400.dp, twoPaneRightWidthOf(400.dp))
        assertEquals(1659.dp, twoPaneRightWidthOf(2000.dp))
        assertEquals(683.dp, twoPaneRightWidthOf(1024.dp))
    }

    @Test
    fun `adaptiveShelfColumnCount clamps between 3 and 7`() {
        assertEquals(3, adaptiveShelfColumnCount(200.dp))
        assertEquals(3, adaptiveShelfColumnCount(489.dp))
        assertEquals(5, adaptiveShelfColumnCount(683.dp))
        assertEquals(7, adaptiveShelfColumnCount(1200.dp))
    }

    @Test
    fun `compact height pins leftFooter when IME hidden`() {
        rule.setContent {
            PixFoldTheme {
                PixFoldTwoPaneScaffold(
                    contentInsets = WindowInsets(0),
                    imeVisibleOverride = false,
                    header = { Text("Header") },
                    leftBody = { Text("Body") },
                    leftFooter = { Text("ConfirmAction") },
                    rightContent = { _, _ -> Text("RightContent") },
                )
            }
        }
        rule.onNodeWithTag(TAG_TWO_PANE_LEFT).assertIsDisplayed()
        rule.onNodeWithTag(TAG_TWO_PANE_RIGHT).assertIsDisplayed()
        rule.onNodeWithTag(TAG_TWO_PANE_LEFT_FOOTER).assertIsDisplayed()
        rule.onNodeWithText("ConfirmAction").assertIsDisplayed()
    }

    @Test
    fun `compact height unpins leftFooter into scrollable body when IME visible`() {
        rule.setContent {
            PixFoldTheme {
                PixFoldTwoPaneScaffold(
                    contentInsets = WindowInsets(0),
                    imeVisibleOverride = true,
                    header = { Text("Header") },
                    leftBody = { Text("BodyInput") },
                    leftFooter = { Text("ConfirmAction") },
                    rightContent = { _, _ -> Text("RightContent") },
                )
            }
        }
        rule.onNodeWithTag(TAG_TWO_PANE_LEFT).assertIsDisplayed()
        rule.onNodeWithTag(TAG_TWO_PANE_RIGHT).assertIsDisplayed()
        assertEquals(
            0,
            rule.onAllNodesWithTag(TAG_TWO_PANE_LEFT_FOOTER).fetchSemanticsNodes().size,
            "pinned leftFooter slot should be unpinned when compact height + IME visible",
        )
        rule.onNodeWithText("ConfirmAction").assertExists()
    }
}
