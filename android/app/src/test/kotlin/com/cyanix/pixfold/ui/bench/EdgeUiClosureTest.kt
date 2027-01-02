package com.cyanix.pixfold.ui.bench

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.cyanix.pixfold.domain.bench.buildInitialBenchState
import com.cyanix.pixfold.domain.comic.comicVolumesFrom
import com.cyanix.pixfold.domain.model.ImageCollection
import com.cyanix.pixfold.domain.model.LangChoice
import com.cyanix.pixfold.domain.model.PreservedXmlElement
import com.cyanix.pixfold.domain.model.SourceItem
import com.cyanix.pixfold.domain.settings.AccentChoice
import com.cyanix.pixfold.domain.settings.PixFoldSettings
import com.cyanix.pixfold.domain.settings.ThemeMode
import com.cyanix.pixfold.domain.source.WorkspaceEntry
import com.cyanix.pixfold.domain.source.WorkspaceHandle
import com.cyanix.pixfold.domain.source.WorkspaceListing
import com.cyanix.pixfold.ui.PixFoldNativeTestHost
import com.cyanix.pixfold.ui.PixFoldUiTestDefaults
import com.cyanix.pixfold.ui.assertAccessibleTargets
import com.cyanix.pixfold.ui.assertAllNodesFitViewport
import com.cyanix.pixfold.ui.workspace.WorkspaceState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals

internal fun sampleRecentWorkspaces(): List<WorkspaceListing> = listOf(
    WorkspaceListing(
        entry = WorkspaceEntry(
            handle = WorkspaceHandle(
                treeUri = "content://com.android.externalstorage.documents/tree/primary%3AComics%2Ftest",
                displayName = "test",
            ),
            pinned = true,
        ),
        granted = true,
    ),
    WorkspaceListing(
        entry = WorkspaceEntry(
            handle = WorkspaceHandle(
                treeUri = "content://com.android.externalstorage.documents/tree/primary%3AComics%2Farchive_old",
                displayName = "archive_old",
            ),
            pinned = false,
        ),
        granted = false,
    ),
)

internal fun sampleEdgeXmlCollectionAndVolume(): Pair<ImageCollection, com.cyanix.pixfold.domain.model.ComicVolume> {
    val pages = (1..3).map { idx ->
        SourceItem(
            id = "edge-p$idx",
            collectionId = "edge-col",
            dir = "edge",
            baseName = "00$idx",
            ext = "jpg",
            sizeBytes = 100_000L,
            modifiedEpochMillis = 1_000L,
            createdEpochMillis = 1_000L,
            seed = idx,
        )
    }
    val collection = ImageCollection(
        id = "edge-col",
        name = "[青水庵] 長いタイトルのテスト収録版 特別編 第01巻",
        rootDirName = "edge",
        images = pages,
        seriesKey = "edge",
        seriesName = "長いタイトルのテスト収録版",
    )
    val volume = comicVolumesFrom(
        collections = listOf(collection),
        rootDisplayName = "test",
        outputExists = { false },
    ).single().copy(
        title = "長いタイトルのテスト収録版 特別編 第01巻",
        series = "長いタイトルのテスト収録版",
        writer = "青水庵",
        volume = 1,
        language = LangChoice.Ja,
        tags = listOf("全彩", "单行本", "限定特典", "汉化"),
        extraComicInfoElements = listOf(
            PreservedXmlElement("summary", "<Summary>保存済みの紹介文テキスト</Summary>"),
            PreservedXmlElement("web", "<Web>https://example.com/book/01</Web>"),
            PreservedXmlElement("pages", "<Pages><Page Image=\"0\" Type=\"FrontCover\" /></Pages>"),
        ),
        sourcePageCount = 3,
        comicInfoProbed = true,
    )
    return collection to volume
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = PixFoldUiTestDefaults.QUALIFIER_ZH_PHONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class EdgeUiClosureTest {

    @get:Rule
    val rule = createComposeRule()

    private val lightSettings = PixFoldSettings(
        themeMode = ThemeMode.Light,
        accent = AccentChoice.Default,
        pureBlack = false,
    )

    @Test
    fun `empty workspace hides tabs, routes ungranted recent to reauth, and passes 1_3x a11y`() {
        val recent = sampleRecentWorkspaces()
        val picked = mutableListOf<String>()
        val scanned = mutableListOf<String>()

        rule.setContent {
            PixFoldNativeTestHost(settings = lightSettings, fontScale = 1.3f) {
                WorkspaceBenchScreen(
                    workspaceState = WorkspaceState.None,
                    benchState = buildInitialBenchState(null, emptyList()),
                    onBenchStateChange = {},
                    onPickWorkspace = { picked += "pick" },
                    onOpenWorkspaceList = {},
                    onStartScan = { scanned += it.displayName },
                    onOpenCollection = {},
                    onOpenActivity = {},
                    onOpenSettings = {},
                    recentWorkspaces = recent,
                    contentInsets = WindowInsets(0, 0, 0, 0),
                )
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_BENCH_TAB_TRIAGE).assertDoesNotExist()
        rule.onNodeWithTag(TAG_BENCH_TAB_SHELF).assertDoesNotExist()
        rule.onNodeWithTag(TAG_BENCH_PICK_FOLDER).assertIsDisplayed()

        assertAllNodesFitViewport(rule)
        assertAccessibleTargets(rule)

        // 点击未授权最近工作区 -> 走重授权（onPickWorkspace），绝不直接 onStartScan
        rule.onNodeWithTag(recentWorkspaceTag(recent[1].entry.handle.treeUri)).performClick()
        rule.waitForIdle()
        assertEquals(listOf("pick"), picked)
        assertEquals(emptyList(), scanned)

        // 点击已授权最近工作区 -> 直接触发 onStartScan
        rule.onNodeWithTag(recentWorkspaceTag(recent[0].entry.handle.treeUri)).performClick()
        rule.waitForIdle()
        assertEquals(listOf("pick"), picked)
        assertEquals(listOf("test"), scanned)
    }
}
