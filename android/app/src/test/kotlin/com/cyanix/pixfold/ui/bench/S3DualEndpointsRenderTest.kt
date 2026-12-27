package com.cyanix.pixfold.ui.bench

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import com.cyanix.pixfold.domain.bench.DeliveryEndpoint
import com.cyanix.pixfold.domain.bench.WorkbenchTab
import com.cyanix.pixfold.domain.comic.comicVolumesFrom
import com.cyanix.pixfold.domain.comic.setMetaValue
import com.cyanix.pixfold.domain.model.ImageCollection
import com.cyanix.pixfold.domain.model.LangChoice
import com.cyanix.pixfold.domain.model.MetaField
import com.cyanix.pixfold.domain.model.MetaValue
import com.cyanix.pixfold.domain.model.NamingScheme
import com.cyanix.pixfold.domain.model.NamingState
import com.cyanix.pixfold.domain.model.SourceItem
import com.cyanix.pixfold.domain.model.Suggestion
import com.cyanix.pixfold.domain.organize.organizeStateOf
import com.cyanix.pixfold.domain.plan.ExecEntry
import com.cyanix.pixfold.domain.plan.ExecKind
import com.cyanix.pixfold.domain.plan.ExecOutcome
import com.cyanix.pixfold.domain.plan.ExecutionReport
import com.cyanix.pixfold.domain.settings.AccentChoice
import com.cyanix.pixfold.domain.settings.PixFoldSettings
import com.cyanix.pixfold.domain.settings.ThemeMode
import com.cyanix.pixfold.domain.text.Msg
import com.cyanix.pixfold.domain.text.TextKey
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
 * S3 双终点彻底拆分出图套件（受 `-Dpixfold.preview.outDir` 门控）。
 *
 * 未显式传入 `-Dpixfold.preview.outDir` 时全部跳过，避免污染 `src/test/snapshots/` 黄金图基线。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = PixFoldUiTestDefaults.QUALIFIER_ZH_PHONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class S3DualEndpointsRenderTest {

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
            "S3 previews render only when ${LivePreviewConfig.PROP_OUT_DIR} is set",
            !System.getProperty(LivePreviewConfig.PROP_OUT_DIR).isNullOrBlank(),
        )
    }

    @Test
    fun render_s3_workbench_info_grouped() {
        val collection = s3FolderCollection()
        val base = comicVolumesFrom(
            collections = listOf(collection),
            rootDisplayName = "test",
            outputExists = { false },
        ).single().copy(
            dirTitleSug = Suggestion("海辺の記録 第01巻", "目录名"),
            dirSeriesSug = Suggestion("海辺の記録", "父目录"),
            dirWriterSug = Suggestion("青水庵", "目录前缀"),
            language = LangChoice.Ja,
            volume = null,
        )
        val volume = setMetaValue(base, MetaField.Title, MetaValue.Text("海辺の記録（修正版）"))

        captureBothThemes(baseName = "s3_workbench_info_grouped") {
            CollectionWorkbenchScreen(
                collection = collection,
                volume = volume,
                rootPath = "test",
                organizeState = organizeStateOf(listOf(collection)),
                onOrganizeStateChange = {},
                namingState = NamingState(scheme = NamingScheme(rootDirName = collection.name)),
                onNamingStateChange = {},
                endpoint = DeliveryEndpoint.PackToCbz,
                onEndpointChange = {},
                onVolumeChange = {},
                onBack = {},
                initialTab = WorkbenchTab.Info,
            )
        }
    }

    @Test
    fun render_s3_workbench_delivery_folder() {
        val collection = s3FolderCollection()
        val volume = comicVolumesFrom(
            collections = listOf(collection),
            rootDisplayName = "test",
            outputExists = { false },
        ).single().copy(language = LangChoice.Ja, volume = 1)
        val conflictId = collection.images[1].id
        val firstFinalName = "${collection.name}_001.jpg"
        val namingState = NamingState(
            scheme = NamingScheme(rootDirName = collection.name),
            overrides = mapOf(conflictId to firstFinalName),
        )

        captureBothThemes(baseName = "s3_workbench_delivery_folder") {
            CollectionWorkbenchScreen(
                collection = collection,
                volume = volume,
                rootPath = "test",
                organizeState = organizeStateOf(listOf(collection)),
                onOrganizeStateChange = {},
                namingState = namingState,
                onNamingStateChange = {},
                endpoint = DeliveryEndpoint.OrganizeToFolder,
                onEndpointChange = {},
                onVolumeChange = {},
                onBack = {},
                initialTab = WorkbenchTab.Delivery,
            )
        }
    }

    @Test
    fun render_s3_workbench_delivery_folder_done() {
        val collection = s3FolderCollection()
        val volume = comicVolumesFrom(
            collections = listOf(collection),
            rootDisplayName = "test",
            outputExists = { false },
        ).single().copy(language = LangChoice.Ja, volume = 1)
        val report = ExecutionReport(
            entries = buildList {
                for (i in 1..6) {
                    val idx = i.toString().padStart(3, '0')
                    add(
                        ExecEntry(
                            id = "s3-img-$i",
                            label = "IMG_$idx.jpg",
                            outcome = ExecOutcome.Succeeded,
                            createdPath = "[青水庵] 海辺の記録 第01巻_$idx.jpg",
                            originalPath = "IMG_$idx.jpg",
                        ),
                    )
                }
                add(
                    ExecEntry(
                        id = "s3-img-7",
                        label = "IMG_007.jpg",
                        outcome = ExecOutcome.Skipped,
                        reason = Msg(TextKey.WarnDuplicate),
                    ),
                )
                add(
                    ExecEntry(
                        id = "s3-img-8",
                        label = "IMG_008.jpg",
                        outcome = ExecOutcome.Failed,
                        reason = Msg(TextKey.OutcomeFailed),
                    ),
                )
            },
            kind = ExecKind.Rename,
        )

        captureBothThemes(baseName = "s3_workbench_delivery_folder_done") {
            CollectionWorkbenchScreen(
                collection = collection,
                volume = volume,
                rootPath = "test",
                organizeState = organizeStateOf(listOf(collection)),
                onOrganizeStateChange = {},
                namingState = NamingState(scheme = NamingScheme(rootDirName = collection.name)),
                onNamingStateChange = {},
                endpoint = DeliveryEndpoint.OrganizeToFolder,
                onEndpointChange = {},
                onVolumeChange = {},
                onBack = {},
                initialTab = WorkbenchTab.Delivery,
                onOpenInFileManager = { true },
                initialRenameReport = report,
            )
        }
    }

    @Test
    fun render_s3_workbench_delivery_cbz() {
        val collection = s3FolderCollection()
        val base = comicVolumesFrom(
            collections = listOf(collection),
            rootDisplayName = "test",
            outputExists = { true },
        ).single().copy(
            volume = null,
            outputExists = true,
        )
        val withTitle = setMetaValue(base, MetaField.Title, MetaValue.Text("海辺の記録 改訂版"))
        val volume = setMetaValue(withTitle, MetaField.Language, MetaValue.Language(LangChoice.Ja))

        captureBothThemes(baseName = "s3_workbench_delivery_cbz") {
            CollectionWorkbenchScreen(
                collection = collection,
                volume = volume,
                rootPath = "test",
                organizeState = organizeStateOf(listOf(collection)),
                onOrganizeStateChange = {},
                namingState = NamingState(scheme = NamingScheme(rootDirName = collection.name)),
                onNamingStateChange = {},
                endpoint = DeliveryEndpoint.PackToCbz,
                onEndpointChange = {},
                onVolumeChange = {},
                onBack = {},
                initialTab = WorkbenchTab.Delivery,
            )
        }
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

private fun s3FolderCollection(): ImageCollection {
    val id = "s3-col-01"
    val images = (1..8).map { index ->
        val num = index.toString().padStart(3, '0')
        SourceItem(
            id = "s3-img-$index",
            collectionId = id,
            dir = "青水庵/海辺の記録/01",
            baseName = "IMG_$num",
            ext = "jpg",
            sizeBytes = 240_000L + index * 1_024L,
            modifiedEpochMillis = 1_734_500_000_000L + index * 60_000L,
            createdEpochMillis = null,
            seed = 800 + index,
        )
    }
    return ImageCollection(
        id = id,
        name = "[青水庵] 海辺の記録 第01巻",
        rootDirName = "[青水庵] 海辺の記録 第01巻",
        seriesKey = "青水庵/海辺の記録",
        seriesName = "[青水庵] 海辺の記録",
        images = images,
    )
}
