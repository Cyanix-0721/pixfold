package com.cyanix.pixfold.ui.bench

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.core.content.edit
import androidx.test.core.app.ApplicationProvider
import com.cyanix.pixfold.PixFoldApp
import com.cyanix.pixfold.R
import com.cyanix.pixfold.ReadyWorkspaceSource
import com.cyanix.pixfold.TestText
import com.cyanix.pixfold.data.SharedPrefsNamingTemplateStore
import com.cyanix.pixfold.domain.bench.DeliveryEndpoint
import com.cyanix.pixfold.domain.bench.InMemoryNamingTemplateStore
import com.cyanix.pixfold.domain.bench.TEMPLATE_ID_INDEX_3
import com.cyanix.pixfold.domain.bench.TEMPLATE_ID_ROOT_INDEX_2
import com.cyanix.pixfold.domain.bench.TEMPLATE_ID_ROOT_INDEX_3
import com.cyanix.pixfold.domain.bench.WorkbenchTab
import com.cyanix.pixfold.domain.bench.builtInNamingTemplates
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
import com.cyanix.pixfold.ui.organize.TAG_A_PLAN_CONFIRM
import com.cyanix.pixfold.ui.organize.TAG_A_PLAN_PAGE
import com.cyanix.pixfold.ui.plan.TAG_CONFIRM_OK
import com.cyanix.pixfold.ui.plan.TAG_REPORT_PAGE
import com.cyanix.pixfold.ui.plan.TAG_REPORT_UNDO
import com.cyanix.pixfold.ui.plan.TAG_REPORT_UNDO_MESSAGE
import com.cyanix.pixfold.ui.plan.TAG_UNDO_SCOPE_DIALOG
import com.cyanix.pixfold.ui.plan.TAG_UNDO_SCOPE_THIS_RUN
import com.cyanix.pixfold.ui.theme.PixFoldTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * S5 批量重命名规则台与命名模板 UI 交互测试。
 *
 * 刻意不加 `@GraphicsMode(NATIVE)`，避免先于 `CbzCodecContractTest` 污染原生库沙箱类加载器。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w361dp-h794dp-560dpi")
class S5RenameDeskTest {

    @get:Rule
    val rule = createComposeRule()

    @Test
    fun `zero state disables preview button and applying built-in template enables preview`() {
        val collections = s5TestCollections()
        val organize = organizeStateOf(collections)
        var naming by mutableStateOf(
            NamingState(
                scheme = NamingScheme(
                    rootDirName = "Series_01",
                    components = listOf(
                        NameComponent(NameComponentKind.RootDir, enabled = false),
                        NameComponent(NameComponentKind.ImageIndex, enabled = false),
                    ),
                ),
            ),
        )

        rule.setContent {
            PixFoldTheme {
                BatchRenameScreen(
                    allFolderCollections = collections,
                    initialCollectionIds = listOf(collections.first().id),
                    rootPath = "test",
                    organizeState = organize,
                    onOrganizeStateChange = {},
                    namingState = naming,
                    onNamingStateChange = { naming = it },
                    templateStore = InMemoryNamingTemplateStore(),
                    onBack = {},
                )
            }
        }
        rule.waitForIdle()

        rule.onNodeWithTag(TAG_RENAME_DESK_ZERO_STATE).assertIsDisplayed()
        rule.onNodeWithTag(TAG_RENAME_DESK_PREVIEW).assertIsNotEnabled()

        rule.onNodeWithTag(TAG_RENAME_DESK_TEMPLATES).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_TEMPLATE_SHEET).assertIsDisplayed()

        rule.onNodeWithTag(templateRowTag(TEMPLATE_ID_INDEX_3)).performClick()
        rule.waitForIdle()

        rule.onAllNodesWithTag(TAG_RENAME_DESK_ZERO_STATE).assertCountEquals(0)
        rule.onNodeWithTag(TAG_RENAME_DESK_PREVIEW).assertIsEnabled()
        assertTrue(
            naming.scheme.components.any { it.kind == NameComponentKind.ImageIndex && it.enabled },
            "套用内置模板后应启用 ImageIndex 组件",
        )
        assertEquals(3, naming.scheme.indexPadding)
    }

    @Test
    fun `scope switch updates row count and overrides survive template apply and reset`() {
        val collections = s5TestCollections()
        val firstCol = collections.first()
        val firstImageId = firstCol.images.first().id
        val organize = organizeStateOf(collections)
        var naming by mutableStateOf(
            NamingState(
                scheme = namingSchemeSeedOf(collections),
                overrides = mapOf(firstImageId to "CUSTOM_01.jpg"),
            ),
        )

        rule.setContent {
            PixFoldTheme {
                BatchRenameScreen(
                    allFolderCollections = collections,
                    initialCollectionIds = listOf(firstCol.id),
                    rootPath = "test",
                    organizeState = organize,
                    onOrganizeStateChange = {},
                    namingState = naming,
                    onNamingStateChange = { naming = it },
                    templateStore = InMemoryNamingTemplateStore(),
                    onBack = {},
                )
            }
        }
        rule.waitForIdle()

        rule.onNodeWithTag(TAG_RENAME_DESK_SCOPE)
            .assertTextContains(TestText.of(R.string.rename_desk_scope_single, 3), substring = true)

        // 切换到全部 2 组（共 5 张）
        rule.onNodeWithTag(TAG_RENAME_DESK_SCOPE).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(TestText.of(R.string.rename_desk_scope_multi, 2, 5)).performClick()
        rule.waitForIdle()
        rule.onNode(
            hasText("5", substring = true) and
                hasAnyAncestor(hasTestTag(TAG_RENAME_DESK_STATUS)),
        ).assertIsDisplayed()

        // 套用两位序号模板后，逐项覆盖保留且重置按钮启用
        rule.onNodeWithTag(TAG_RENAME_DESK_TEMPLATES).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(templateRowTag(TEMPLATE_ID_ROOT_INDEX_2)).performClick()
        rule.waitForIdle()
        assertEquals("CUSTOM_01.jpg", naming.overrides[firstImageId])
        assertEquals(2, naming.scheme.indexPadding)
        rule.onNodeWithTag(TAG_RENAME_DESK_RESET).assertIsEnabled()

        // 重置规则后，逐项覆盖依然保留且重置按钮恢复禁用
        rule.onNodeWithTag(TAG_RENAME_DESK_RESET).performClick()
        rule.waitForIdle()
        assertEquals("CUSTOM_01.jpg", naming.overrides[firstImageId])
        assertEquals(3, naming.scheme.indexPadding)
        rule.onNodeWithTag(TAG_RENAME_DESK_RESET).assertIsNotEnabled()
    }

    @Test
    fun `template sheet saves rule without rootDirName, toggles favorite, and deletes custom template`() {
        val collections = s5TestCollections()
        val organize = organizeStateOf(collections)
        val store = InMemoryNamingTemplateStore()
        var naming by mutableStateOf(
            NamingState(
                scheme = NamingScheme(
                    rootDirName = "SecretDir",
                    components = listOf(
                        NameComponent(NameComponentKind.RootDir),
                        NameComponent(NameComponentKind.ImageIndex),
                    ),
                    indexPadding = 2,
                ),
            ),
        )

        rule.setContent {
            PixFoldTheme {
                BatchRenameScreen(
                    allFolderCollections = collections,
                    initialCollectionIds = listOf(collections.first().id),
                    rootPath = "test",
                    organizeState = organize,
                    onOrganizeStateChange = {},
                    namingState = naming,
                    onNamingStateChange = { naming = it },
                    templateStore = store,
                    onBack = {},
                )
            }
        }
        rule.waitForIdle()

        rule.onNodeWithTag(TAG_RENAME_DESK_TEMPLATES).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_TEMPLATE_SAVE_CURRENT).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_TEMPLATE_SAVE_INPUT).performTextReplacement("My 2D Rule")
        rule.onNodeWithTag(TAG_TEMPLATE_SAVE_CONFIRM).performClick()
        rule.waitForIdle()

        val saved = store.loadUserTemplates().single()
        assertEquals("My 2D Rule", saved.name)
        assertEquals("", saved.scheme.rootDirName)
        assertEquals(2, saved.scheme.indexPadding)

        rule.onNodeWithTag(templateFavTag(saved.id)).performClick()
        rule.waitForIdle()
        assertTrue(store.loadUserTemplates().single().isFavorite)

        rule.onNodeWithTag(templateDeleteTag(saved.id)).performClick()
        rule.waitForIdle()
        assertTrue(store.loadUserTemplates().isEmpty())
    }

    @Test
    fun `preview changes enters rename plan, executes mock rename, and supports undo`() {
        val collections = listOf(s5TestCollections().first())
        val organize = organizeStateOf(collections)
        var naming by mutableStateOf(NamingState(namingSchemeSeedOf(collections)))

        rule.setContent {
            PixFoldTheme {
                BatchRenameScreen(
                    allFolderCollections = collections,
                    initialCollectionIds = listOf(collections.first().id),
                    rootPath = "test",
                    organizeState = organize,
                    onOrganizeStateChange = {},
                    namingState = naming,
                    onNamingStateChange = { naming = it },
                    templateStore = InMemoryNamingTemplateStore(),
                    onBack = {},
                )
            }
        }
        rule.waitForIdle()

        // 进入计划页并返回规则台
        rule.onNodeWithTag(TAG_RENAME_DESK_PREVIEW).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_A_PLAN_PAGE).assertIsDisplayed()
        rule.onNodeWithText(TestText.of(R.string.rename_desk_back_to_desk)).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_RENAME_DESK_LIST).assertIsDisplayed()

        // 再次进入并执行模拟改名，核对结果页与撤销
        rule.onNodeWithTag(TAG_RENAME_DESK_PREVIEW).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_A_PLAN_CONFIRM).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_CONFIRM_OK).performClick()
        rule.waitForIdle()

        rule.onNodeWithTag(TAG_REPORT_PAGE).assertIsDisplayed()
        rule.onNodeWithText(TestText.of(R.string.workbench_open_in_file_manager)).assertIsDisplayed()

        rule.onNodeWithTag(TAG_REPORT_UNDO).performClick()
        rule.waitForIdle()
        if (rule.onAllNodesWithTag(TAG_UNDO_SCOPE_DIALOG).fetchSemanticsNodes().isNotEmpty()) {
            rule.onNodeWithTag(TAG_UNDO_SCOPE_THIS_RUN).performClick()
            rule.waitForIdle()
        }
        rule.onNodeWithTag(TAG_REPORT_UNDO_MESSAGE).assertIsDisplayed()
    }

    @Test
    fun `workbench folder delivery toolbar applies template and resets rule`() {
        val col = s5TestCollections().first()
        val volume = comicVolumesFrom(listOf(col), "test", { false }).single()
        var organize by mutableStateOf(organizeStateOf(listOf(col)))
        var naming by mutableStateOf(NamingState(namingSchemeSeedOf(listOf(col))))

        rule.setContent {
            PixFoldTheme {
                CollectionWorkbenchScreen(
                    collection = col,
                    volume = volume,
                    rootPath = "test",
                    organizeState = organize,
                    onOrganizeStateChange = { organize = it },
                    namingState = naming,
                    onNamingStateChange = { naming = it },
                    endpoint = DeliveryEndpoint.OrganizeToFolder,
                    onEndpointChange = {},
                    onVolumeChange = {},
                    onBack = {},
                    initialTab = WorkbenchTab.Delivery,
                    namingTemplateStore = InMemoryNamingTemplateStore(),
                )
            }
        }
        rule.waitForIdle()

        rule.onNodeWithTag(TAG_RENAME_DESK_SORT).assertIsDisplayed()
        rule.onNodeWithTag(TAG_RENAME_DESK_TEMPLATES).assertIsDisplayed()
        rule.onNodeWithTag(TAG_RENAME_DESK_RESET).assertIsDisplayed()

        rule.onNodeWithTag(TAG_RENAME_DESK_TEMPLATES).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(templateRowTag(TEMPLATE_ID_ROOT_INDEX_2)).performClick()
        rule.waitForIdle()
        assertEquals(2, naming.scheme.indexPadding)
        rule.onNodeWithTag(TAG_RENAME_DESK_RESET).assertIsEnabled()

        rule.onNodeWithTag(TAG_RENAME_DESK_RESET).performClick()
        rule.waitForIdle()
        assertEquals(3, naming.scheme.indexPadding)
    }

    @Test
    fun `pixfold app routes from shelf single menu and multi select overflow to batch rename desk and shared prefs store roundtrips`() {
        // Part A: SharedPreferences 持久化剥离 rootDirName、过滤内置模板、损坏 JSON 容错
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("pixfold_naming_templates", Context.MODE_PRIVATE)
        prefs.edit(commit = true) { clear() }

        val store = SharedPrefsNamingTemplateStore(context)
        val builtIn = builtInNamingTemplates().first { it.id == TEMPLATE_ID_ROOT_INDEX_3 }
        val custom = createUserNamingTemplate(
            id = "user-sp-1",
            name = "Custom SP",
            scheme = NamingScheme(
                rootDirName = "LeakDir",
                components = listOf(
                    NameComponent(NameComponentKind.RootDir),
                    NameComponent(NameComponentKind.ImageIndex),
                ),
                indexPadding = 2,
            ),
            nowEpochMs = 1_734_600_900_000L,
            isFavorite = true,
        )
        store.saveUserTemplates(listOf(builtIn, custom))
        val loaded = store.loadUserTemplates()
        assertEquals(1, loaded.size)
        assertEquals("Custom SP", loaded.single().name)
        assertEquals("", loaded.single().scheme.rootDirName)
        assertEquals(true, loaded.single().isFavorite)

        prefs.edit(commit = true) { putString("templates_v1", "{corrupt") }
        assertTrue(store.loadUserTemplates().isEmpty())

        // Part B: 书架单卡菜单与多选溢出菜单两条路径均直达批量重命名规则台
        val collections = s5TestCollections()
        val source = ReadyWorkspaceSource(collections = collections)
        rule.setContent {
            PixFoldApp(
                workspaceSource = source,
                namingTemplateStore = InMemoryNamingTemplateStore(),
            )
        }
        rule.waitForIdle()

        rule.onNodeWithTag(TAG_TRIAGE_CONFIRM_ALL).performClick()
        rule.waitForIdle()

        // 单卡菜单进入 -> 返回
        rule.onNodeWithTag(shelfCardMenuTag(collections[0].id)).performClick()
        rule.waitForIdle()
        rule.onNodeWithText(TestText.of(R.string.shelf_menu_rename)).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_RENAME_DESK_ROOT).assertIsDisplayed()
        rule.onAllNodesWithContentDescription(TestText.of(R.string.common_back))[0].performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_BENCH_ROOT).assertIsDisplayed()

        // 多选溢出菜单进入 -> 返回
        rule.onNodeWithTag(shelfCardTag(collections[0].id)).performTouchInput { longClick() }
        rule.waitForIdle()
        rule.onNodeWithTag(shelfCardTag(collections[1].id)).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_SHELF_BATCH_MORE).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_SHELF_BATCH_RENAME).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_RENAME_DESK_ROOT).assertIsDisplayed()
        rule.onAllNodesWithContentDescription(TestText.of(R.string.common_back))[0].performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_BENCH_ROOT).assertIsDisplayed()
    }
}

private fun s5TestCollections(): List<ImageCollection> = listOf(
    s5TestFolder("s5-t-1", "Series_01", "Author/Series", "Series", 3),
    s5TestFolder("s5-t-2", "Series_02", "Author/Series", "Series", 2),
)

private fun s5TestFolder(
    id: String,
    name: String,
    seriesKey: String,
    seriesName: String,
    pageCount: Int,
): ImageCollection = ImageCollection(
    id = id,
    name = name,
    rootDirName = name,
    seriesKey = seriesKey,
    seriesName = seriesName,
    images = (1..pageCount).map { idx ->
        SourceItem(
            id = "$id-$idx",
            collectionId = id,
            dir = "$seriesKey/$name",
            baseName = "IMG_${idx.toString().padStart(2, '0')}",
            ext = "jpg",
            sizeBytes = 1024L,
            modifiedEpochMillis = 1_734_600_000_000L + idx * 1_000L,
            createdEpochMillis = null,
            seed = id.hashCode() + idx,
        )
    },
)
