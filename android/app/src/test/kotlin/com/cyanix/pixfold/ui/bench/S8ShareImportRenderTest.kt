package com.cyanix.pixfold.ui.bench

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import com.cyanix.pixfold.data.ShareStagingProgress
import com.cyanix.pixfold.domain.bench.DeliveryEndpoint
import com.cyanix.pixfold.domain.bench.ShareImportPlan
import com.cyanix.pixfold.domain.bench.SharedIncomingItem
import com.cyanix.pixfold.domain.bench.WorkbenchTab
import com.cyanix.pixfold.domain.bench.buildShareImportPlan
import com.cyanix.pixfold.domain.comic.comicVolumesFrom
import com.cyanix.pixfold.domain.model.NamingState
import com.cyanix.pixfold.domain.naming.namingSchemeSeedOf
import com.cyanix.pixfold.domain.organize.organizeStateOf
import com.cyanix.pixfold.domain.settings.AccentChoice
import com.cyanix.pixfold.domain.settings.PixFoldSettings
import com.cyanix.pixfold.domain.settings.ThemeMode
import com.cyanix.pixfold.domain.source.ArchiveEntryInfo
import com.cyanix.pixfold.domain.source.ArchiveIndexProbe
import com.cyanix.pixfold.domain.source.ArchiveIndexResult
import com.cyanix.pixfold.domain.source.probeCollection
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
 * S8 分享入口 3 场景 × 双主题离线出图套件（受 `-Dpixfold.preview.outDir` 门控）。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = PixFoldUiTestDefaults.QUALIFIER_ZH_PHONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class S8ShareImportRenderTest {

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
            "S8 previews render only when ${LivePreviewConfig.PROP_OUT_DIR} is set",
            !System.getProperty(LivePreviewConfig.PROP_OUT_DIR).isNullOrBlank(),
        )
    }

    @Test
    fun render_s8_share_direct_cbz() {
        val plan = buildShareImportPlan(
            items = listOf(
                SharedIncomingItem(
                    uri = "file:///cache/shared/umibe_01.cbz",
                    displayName = "海辺の記録 第01巻.cbz",
                    mimeType = "application/vnd.comicbook+zip",
                    sizeBytes = 42_500_000L,
                ),
            ),
            sourceAppLabel = "QQ",
            batchId = "preview1",
        ) as ShareImportPlan.DirectArchiveWorkbench
        val col = plan.collection
        val probed = probeCollection(col, sampleArchiveProbe(8, hasComicInfo = true))
        val volume = comicVolumesFrom(listOf(col), "", { false }).single()

        captureBothThemes("s8_share_direct_cbz") {
            CollectionWorkbenchScreen(
                collection = col,
                volume = volume,
                rootPath = "",
                organizeState = organizeStateOf(listOf(col)),
                onOrganizeStateChange = {},
                namingState = NamingState(namingSchemeSeedOf(listOf(col))),
                onNamingStateChange = {},
                endpoint = DeliveryEndpoint.PackToCbz,
                onEndpointChange = {},
                onVolumeChange = {},
                onBack = {},
                initialTab = WorkbenchTab.Pages,
                probedSource = probed,
                shareSource = plan.source,
                saveDestinationName = null,
                onPickSaveDestination = {},
            )
        }
    }

    @Test
    fun render_s8_share_multi_books() {
        val plan = buildShareImportPlan(
            items = listOf(
                SharedIncomingItem("file:///cache/s/1.cbz", "海辺の記録 第01巻.cbz", "application/vnd.comicbook+zip", 42_500_000L),
                SharedIncomingItem("file:///cache/s/2.cbz", "海辺の記録 第02巻.cbz", "*/*", 38_100_000L),
                SharedIncomingItem("file:///cache/s/3.zip", "番外 スケッチ集.zip", "application/zip", 15_200_000L),
            ),
            sourceAppLabel = "微信",
            batchId = "preview2",
        ) as ShareImportPlan.MultiArchivePicker
        val probedMap = mapOf(
            plan.collections[0].id to probeCollection(plan.collections[0], sampleArchiveProbe(24, true)),
            plan.collections[1].id to probeCollection(plan.collections[1], sampleArchiveProbe(18, false)),
            plan.collections[2].id to probeCollection(plan.collections[2], sampleArchiveProbe(12, false)),
        )

        captureBothThemes("s8_share_multi_books") {
            ShareLandingScreen(
                plan = plan,
                probedByCollectionId = probedMap,
                saveDestinationName = "Comics",
                onPickSaveDestination = {},
                onOpenCollection = {},
                onBackToHome = {},
            )
        }
    }

    @Test
    fun render_s8_share_loose_images() {
        val items = (1..6).map { idx ->
            val pad = idx.toString().padStart(3, '0')
            SharedIncomingItem(
                uri = "file:///cache/s/img_$pad.jpg",
                displayName = "IMG_2026_$pad.jpg",
                mimeType = "image/jpeg",
                sizeBytes = 640_000L + idx * 10_000L,
            )
        }
        val plan = buildShareImportPlan(
            items = items,
            sourceAppLabel = "相册",
            batchId = "preview3",
            looseCollectionName = "分享散图",
        ) as ShareImportPlan.LooseImagesWorkbench
        val col = plan.collection
        val volume = comicVolumesFrom(listOf(col), "", { false }).single()

        captureBothThemes("s8_share_loose_images") {
            CollectionWorkbenchScreen(
                collection = col,
                volume = volume,
                rootPath = "",
                organizeState = organizeStateOf(listOf(col)),
                onOrganizeStateChange = {},
                namingState = NamingState(namingSchemeSeedOf(listOf(col))),
                onNamingStateChange = {},
                endpoint = DeliveryEndpoint.OrganizeToFolder,
                onEndpointChange = {},
                onVolumeChange = {},
                onBack = {},
                initialTab = WorkbenchTab.Pages,
                shareSource = plan.source,
                saveDestinationName = null,
                onPickSaveDestination = {},
            )
        }
    }

    @Test
    fun render_s8_share_progress_determinate() {
        val progress = ShareStagingProgress(
            sourceAppLabel = "MiXplorer",
            currentFileIndex = 1,
            totalFiles = 1,
            currentFileName = "海辺の記録 第01巻.cbz",
            copiedBytes = 1_954_210_000L,
            totalBytes = 5_078_975_334L,
        )
        captureDialogBothThemes("s8_share_progress_determinate") {
            ShareImportProgressDialog(
                progress = progress,
                cancelling = false,
                onCancel = {},
            )
        }
    }

    @Test
    fun render_s8_share_progress_indeterminate() {
        val progress = ShareStagingProgress(
            sourceAppLabel = "QQ",
            currentFileIndex = 2,
            totalFiles = 5,
            currentFileName = "IMG_2026_02.jpg",
            copiedBytes = 134_217_728L,
            totalBytes = 0L,
        )
        captureDialogBothThemes("s8_share_progress_indeterminate") {
            ShareImportProgressDialog(
                progress = progress,
                cancelling = false,
                onCancel = {},
            )
        }
    }

    private fun captureDialogBothThemes(
        baseName: String,
        content: @Composable () -> Unit,
    ) {
        var settings by mutableStateOf(pureBlackSettings)
        rule.setContent {
            PixFoldNativeTestHost(settings = settings) {
                content()
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_SHARE_PROGRESS_DIALOG).captureRoboImage(
            filePath = LivePreviewConfig.snapshotPath("${baseName}_pure_black"),
        )

        settings = lightSettings
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_SHARE_PROGRESS_DIALOG).captureRoboImage(
            filePath = LivePreviewConfig.snapshotPath("${baseName}_light"),
        )
    }

    private fun sampleArchiveProbe(pageCount: Int, hasComicInfo: Boolean): ArchiveIndexProbe = ArchiveIndexProbe {
        val entries = (1..pageCount).map { idx ->
            val pad = idx.toString().padStart(3, '0')
            ArchiveEntryInfo(entryPath = "$pad.jpg", uncompressedSizeBytes = 256_000L)
        }
        ArchiveIndexResult(entries = entries, hasComicInfo = hasComicInfo)
    }

    private fun captureBothThemes(
        baseName: String,
        content: @Composable () -> Unit,
    ) {
        var settings by mutableStateOf(pureBlackSettings)
        rule.setContent {
            PixFoldNativeTestHost(settings = settings) {
                content()
            }
        }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage(
            filePath = LivePreviewConfig.snapshotPath("${baseName}_pure_black"),
        )

        settings = lightSettings
        rule.waitForIdle()
        rule.onRoot().captureRoboImage(
            filePath = LivePreviewConfig.snapshotPath("${baseName}_light"),
        )
    }
}
