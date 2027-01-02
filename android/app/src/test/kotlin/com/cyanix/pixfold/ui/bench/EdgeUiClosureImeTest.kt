package com.cyanix.pixfold.ui.bench

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import com.cyanix.pixfold.domain.bench.DeliveryEndpoint
import com.cyanix.pixfold.domain.bench.WorkbenchTab
import com.cyanix.pixfold.domain.model.NamingState
import com.cyanix.pixfold.domain.naming.namingSchemeSeedOf
import com.cyanix.pixfold.domain.organize.organizeStateOf
import com.cyanix.pixfold.domain.settings.AccentChoice
import com.cyanix.pixfold.domain.settings.PixFoldSettings
import com.cyanix.pixfold.domain.settings.ThemeMode
import com.cyanix.pixfold.ui.PixFoldNativeTestHost
import com.cyanix.pixfold.ui.assertAccessibleTargets
import com.cyanix.pixfold.ui.assertAllNodesFitViewport
import com.cyanix.pixfold.ui.library.TAG_PACK_LIST
import com.cyanix.pixfold.ui.library.TAG_XML_PREVIEW
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "zh-rCN-w361dp-h360dp-560dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class EdgeUiClosureImeTest {

    @get:Rule
    val rule = createComposeRule()

    private val pureBlackSettings = PixFoldSettings(
        themeMode = ThemeMode.Dark,
        accent = AccentChoice.Default,
        pureBlack = true,
    )

    @Test
    fun `delivery ComicInfo xml card stays scrollable unclipped and accessible at 1_3x under 360dp IME height`() {
        val (collection, volume) = sampleEdgeXmlCollectionAndVolume()
        rule.setContent {
            PixFoldNativeTestHost(settings = pureBlackSettings, fontScale = 1.3f) {
                CollectionWorkbenchScreen(
                    collection = collection,
                    volume = volume,
                    rootPath = "test",
                    organizeState = organizeStateOf(listOf(collection)),
                    onOrganizeStateChange = {},
                    namingState = NamingState(scheme = namingSchemeSeedOf(listOf(collection))),
                    onNamingStateChange = {},
                    endpoint = DeliveryEndpoint.PackToCbz,
                    onEndpointChange = {},
                    onVolumeChange = {},
                    onBack = {},
                    initialTab = WorkbenchTab.Delivery,
                    contentInsets = WindowInsets(0, 0, 0, 0),
                )
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_PACK_LIST).performScrollToNode(hasTestTag(TAG_XML_PREVIEW))
        rule.waitForIdle()

        val xmlNode = rule.onNodeWithTag(TAG_XML_PREVIEW)
        xmlNode.assertIsDisplayed()
        val xmlText = xmlNode.fetchSemanticsNode().config[SemanticsProperties.Text]
            .joinToString("\n") { it.text }
        assertTrue(xmlText.contains("<Tags>"), "XML 预览应含 <Tags>")
        assertTrue(xmlText.contains("<PageCount>3</PageCount>"), "XML 预览应含 <PageCount>3</PageCount>")
        assertTrue(xmlText.contains("<Summary>"), "XML 预览应无损保留 <Summary>")

        assertAllNodesFitViewport(rule, maxWidthDp = 361.dp)
        assertAccessibleTargets(rule)
    }
}
