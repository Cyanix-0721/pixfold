package com.cyanix.pixfold.ui.bench

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import com.cyanix.pixfold.domain.bench.AddPagePlacement
import com.cyanix.pixfold.domain.bench.DeliveryEndpoint
import com.cyanix.pixfold.domain.bench.ReplaceMatchMode
import com.cyanix.pixfold.domain.bench.WorkbenchTab
import com.cyanix.pixfold.domain.bench.applyAddPages
import com.cyanix.pixfold.domain.bench.applyDeletePages
import com.cyanix.pixfold.domain.bench.applyReplacePairs
import com.cyanix.pixfold.domain.bench.buildReplacePairs
import com.cyanix.pixfold.domain.bench.initialBookEditDraft
import com.cyanix.pixfold.domain.comic.comicVolumesFrom
import com.cyanix.pixfold.domain.model.ImageCollection
import com.cyanix.pixfold.domain.model.NamingState
import com.cyanix.pixfold.domain.model.SourceItem
import com.cyanix.pixfold.domain.naming.namingSchemeSeedOf
import com.cyanix.pixfold.domain.organize.organizeStateOf
import com.cyanix.pixfold.domain.settings.AccentChoice
import com.cyanix.pixfold.domain.settings.PixFoldSettings
import com.cyanix.pixfold.domain.settings.ThemeMode
import com.cyanix.pixfold.ui.LivePreviewConfig
import com.cyanix.pixfold.ui.PixFoldNativeTestHost
import com.cyanix.pixfold.ui.PixFoldUiTestDefaults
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
 * S7 改书 3 场景 × 双主题离线出图套件（受 `-Dpixfold.preview.outDir` 门控）。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = PixFoldUiTestDefaults.QUALIFIER_ZH_PHONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class S7BookEditRenderTest {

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
            "S7 previews render only when ${LivePreviewConfig.PROP_OUT_DIR} is set",
            !System.getProperty(LivePreviewConfig.PROP_OUT_DIR).isNullOrBlank(),
        )
    }

    @Test
    fun render_s7_book_edit_grid() {
        val col = s7SampleCollection()
        val volume = comicVolumesFrom(listOf(col), "test", { false }).single()
        val draft = s7SampleEditedDraft(col.images)

        captureBothThemes("s7_book_edit_grid") {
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
                initialBookEditDraft = draft,
            )
        }
    }

    @Test
    fun render_s7_book_replace_preview() {
        val col = s7SampleCollection()
        val targets = col.images.take(3).withIndex().toList()
        val replacements = listOf(
            s7PickedItem("hd-1", "HD_page_001", 101),
            s7PickedItem("hd-2", "HD_page_002", 102),
        )

        captureBothThemes(
            baseName = "s7_book_replace_preview",
            captureTag = TAG_BOOK_REPLACE_SHEET,
        ) {
            ReplacePagesSheet(
                targets = targets,
                replacements = replacements,
                onConfirm = {},
                onDismiss = {},
            )
        }
    }

    @Test
    fun render_s7_book_delivery_diff() {
        val col = s7SampleCollection()
        val volume = comicVolumesFrom(listOf(col), "test", { false }).single()
        val draft = s7SampleEditedDraft(col.images)

        captureBothThemes("s7_book_delivery_diff") {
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
                initialTab = WorkbenchTab.Delivery,
                initialBookEditDraft = draft,
            )
        }
    }

    private fun captureBothThemes(
        baseName: String,
        captureTag: String? = null,
        content: @Composable () -> Unit,
    ) {
        var settings by mutableStateOf(pureBlackSettings)
        rule.setContent {
            PixFoldNativeTestHost(settings = settings) {
                content()
            }
        }
        rule.waitForIdle()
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

private fun s7SampleCollection(): ImageCollection = ImageCollection(
    id = "s7-col-1",
    name = "[青水庵] 海辺の記録 第01巻",
    rootDirName = "[青水庵] 海辺の記録 第01巻",
    seriesKey = "青水庵/海辺の記録",
    seriesName = "[青水庵] 海辺の記録",
    images = (1..8).map { idx ->
        SourceItem(
            id = "s7-p-$idx",
            collectionId = "s7-col-1",
            dir = "海辺の記録 第01巻",
            baseName = "page_${idx.toString().padStart(3, '0')}",
            ext = "jpg",
            sizeBytes = 240_000L,
            modifiedEpochMillis = 1_734_600_000_000L + idx * 1_000L,
            createdEpochMillis = null,
            seed = idx,
        )
    },
)

private fun s7PickedItem(id: String, name: String, seed: Int): SourceItem = SourceItem(
    id = id,
    collectionId = "s7-col-1",
    dir = "",
    baseName = name,
    ext = "png",
    sizeBytes = 900_000L,
    modifiedEpochMillis = 1_734_700_000_000L + seed,
    createdEpochMillis = null,
    seed = seed,
)

private fun s7SampleEditedDraft(pages: List<SourceItem>) =
    applyDeletePages(
        applyAddPages(
            applyReplacePairs(
                initialBookEditDraft(pages),
                buildReplacePairs(
                    targets = listOf(IndexedValue(1, pages[1])),
                    replacements = listOf(s7PickedItem("hd-2", "HD_002", 202)),
                    mode = ReplaceMatchMode.ByPageOrder,
                ),
            ),
            newItems = listOf(s7PickedItem("extra-1", "Bonus_009", 303)),
            placement = AddPagePlacement.AtEnd,
        ),
        targetPageIds = setOf(pages.last().id),
    )
