package com.cyanix.pixfold.ui.bench

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import com.cyanix.pixfold.domain.bench.DeliveryEndpoint
import com.cyanix.pixfold.domain.bench.InMemoryNamingTemplateStore
import com.cyanix.pixfold.domain.bench.WorkbenchTab
import com.cyanix.pixfold.domain.bench.createUserNamingTemplate
import com.cyanix.pixfold.domain.comic.comicVolumesFrom
import com.cyanix.pixfold.domain.model.ImageCollection
import com.cyanix.pixfold.domain.model.NameComponent
import com.cyanix.pixfold.domain.model.NameComponentKind
import com.cyanix.pixfold.domain.model.NamingScheme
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
 * S5 批量改名规则台与命名模板 4 场景 × 双主题离线出图套件（受 `-Dpixfold.preview.outDir` 门控）。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = PixFoldUiTestDefaults.QUALIFIER_ZH_PHONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class S5RenameDeskRenderTest {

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
            "S5 previews render only when ${LivePreviewConfig.PROP_OUT_DIR} is set",
            !System.getProperty(LivePreviewConfig.PROP_OUT_DIR).isNullOrBlank(),
        )
    }

    @Test
    fun render_s5_rename_desk_single() {
        val collections = s5SampleCollections()
        val organize = organizeStateOf(collections)
        val naming = NamingState(namingSchemeSeedOf(collections))
        val store = s5SampleTemplateStore()

        captureBothThemes(baseName = "s5_rename_desk_single") {
            BatchRenameScreen(
                allFolderCollections = collections,
                initialCollectionIds = listOf(collections.first().id),
                rootPath = "test",
                organizeState = organize,
                onOrganizeStateChange = {},
                namingState = naming,
                onNamingStateChange = {},
                templateStore = store,
                onBack = {},
            )
        }
    }

    @Test
    fun render_s5_rename_desk_zero_state() {
        val collections = s5SampleCollections()
        val organize = organizeStateOf(collections)
        val emptyNaming = NamingState(
            scheme = NamingScheme(
                rootDirName = "海辺の記録",
                components = listOf(
                    NameComponent(NameComponentKind.RootDir, enabled = false),
                    NameComponent(NameComponentKind.ImageIndex, enabled = false),
                ),
            ),
        )

        captureBothThemes(baseName = "s5_rename_desk_zero_state") {
            BatchRenameScreen(
                allFolderCollections = collections,
                initialCollectionIds = listOf(collections.first().id),
                rootPath = "test",
                organizeState = organize,
                onOrganizeStateChange = {},
                namingState = emptyNaming,
                onNamingStateChange = {},
                templateStore = s5SampleTemplateStore(),
                onBack = {},
            )
        }
    }

    @Test
    fun render_s5_naming_templates_sheet() {
        val collections = s5SampleCollections()
        val organize = organizeStateOf(collections)
        val naming = NamingState(namingSchemeSeedOf(collections))
        val store = s5SampleTemplateStore()

        captureBothThemes(
            baseName = "s5_naming_templates_sheet",
            captureTag = TAG_TEMPLATE_SHEET,
        ) {
            BatchRenameScreen(
                allFolderCollections = collections,
                initialCollectionIds = listOf(collections.first().id),
                rootPath = "test",
                organizeState = organize,
                onOrganizeStateChange = {},
                namingState = naming,
                onNamingStateChange = {},
                templateStore = store,
                initialTemplateSheetOpen = true,
                onBack = {},
            )
        }
    }

    @Test
    fun render_s5_workbench_folder_with_templates() {
        val col = s5SampleCollections().first()
        val volume = comicVolumesFrom(listOf(col), "test", { false }).single()
        val organize = organizeStateOf(listOf(col))
        val naming = NamingState(namingSchemeSeedOf(listOf(col)))

        captureBothThemes(baseName = "s5_workbench_folder_with_templates") {
            CollectionWorkbenchScreen(
                collection = col,
                volume = volume,
                rootPath = "test",
                organizeState = organize,
                onOrganizeStateChange = {},
                namingState = naming,
                onNamingStateChange = {},
                endpoint = DeliveryEndpoint.OrganizeToFolder,
                onEndpointChange = {},
                onVolumeChange = {},
                onBack = {},
                initialTab = WorkbenchTab.Delivery,
                namingTemplateStore = s5SampleTemplateStore(),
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

private fun s5SampleTemplateStore(): InMemoryNamingTemplateStore {
    val fav = createUserNamingTemplate(
        id = "user-fav-1",
        name = "漫画标准（两位）",
        scheme = NamingScheme(
            rootDirName = "",
            components = listOf(
                NameComponent(NameComponentKind.RootDir),
                NameComponent(NameComponentKind.ImageIndex),
            ),
            indexPadding = 2,
        ),
        nowEpochMs = 1_734_600_900_000L,
        isFavorite = true,
    )
    val recent = createUserNamingTemplate(
        id = "user-rec-1",
        name = "纯序号保留原名",
        scheme = NamingScheme(
            rootDirName = "",
            components = listOf(
                NameComponent(NameComponentKind.ImageIndex),
                NameComponent(NameComponentKind.OrigName),
            ),
            indexPadding = 3,
        ),
        nowEpochMs = 1_734_600_800_000L,
        isFavorite = false,
    )
    return InMemoryNamingTemplateStore(listOf(fav, recent))
}

private fun s5SampleCollections(): List<ImageCollection> = listOf(
    ImageCollection(
        id = "s5-col-1",
        name = "[青水庵] 海辺の記録 第01巻",
        rootDirName = "[青水庵] 海辺の記録 第01巻",
        seriesKey = "青水庵/海辺の記録",
        seriesName = "[青水庵] 海辺の記録",
        images = (1..8).map { idx ->
            SourceItem(
                id = "s5-1-$idx",
                collectionId = "s5-col-1",
                dir = "海辺の記録 第01巻",
                baseName = "IMG_2026_${idx.toString().padStart(2, '0')}",
                ext = "jpg",
                sizeBytes = 250_000L,
                modifiedEpochMillis = 1_734_600_000_000L + idx * 1_000L,
                createdEpochMillis = null,
                seed = idx,
            )
        },
    ),
    ImageCollection(
        id = "s5-col-2",
        name = "[青水庵] 海辺の記録 第02巻",
        rootDirName = "[青水庵] 海辺の記録 第02巻",
        seriesKey = "青水庵/海辺の記録",
        seriesName = "[青水庵] 海辺の記録",
        images = (1..4).map { idx ->
            SourceItem(
                id = "s5-2-$idx",
                collectionId = "s5-col-2",
                dir = "海辺の記録 第02巻",
                baseName = "RAW_${idx.toString().padStart(3, '0')}",
                ext = "png",
                sizeBytes = 320_000L,
                modifiedEpochMillis = 1_734_601_000_000L + idx * 1_000L,
                createdEpochMillis = null,
                seed = 100 + idx,
            )
        },
    ),
)
