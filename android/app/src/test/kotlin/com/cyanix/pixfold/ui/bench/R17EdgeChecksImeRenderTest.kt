package com.cyanix.pixfold.ui.bench

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollToNode
import com.cyanix.pixfold.domain.bench.DeliveryEndpoint
import com.cyanix.pixfold.domain.bench.WorkbenchTab
import com.cyanix.pixfold.domain.model.NamingState
import com.cyanix.pixfold.domain.naming.namingSchemeSeedOf
import com.cyanix.pixfold.domain.organize.organizeStateOf
import com.cyanix.pixfold.domain.settings.AccentChoice
import com.cyanix.pixfold.domain.settings.PixFoldSettings
import com.cyanix.pixfold.domain.settings.ThemeMode
import com.cyanix.pixfold.ui.LivePreviewConfig
import com.cyanix.pixfold.ui.PixFoldNativeTestHost
import com.cyanix.pixfold.ui.library.TAG_PACK_LIST
import com.cyanix.pixfold.ui.library.TAG_XML_PREVIEW
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assume
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "zh-rCN-w361dp-h360dp-560dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class R17EdgeChecksImeRenderTest {

    @get:Rule
    val rule = createComposeRule()

    private val pureBlackSettings = PixFoldSettings(ThemeMode.Dark, AccentChoice.Default, pureBlack = true)

    @Before
    fun requirePreviewOutDir() {
        Assume.assumeTrue(
            "R17 previews render only when ${LivePreviewConfig.PROP_OUT_DIR} is set",
            !System.getProperty(LivePreviewConfig.PROP_OUT_DIR).isNullOrBlank(),
        )
    }

    @Test
    fun render_r17_edge_xml_13x_ime() {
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
        rule.onRoot().captureRoboImage(LivePreviewConfig.snapshotPath("r17_edge_xml_13x_ime_pureBlack"))
    }
}
