package com.cyanix.pixfold.ui.bench

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import com.cyanix.pixfold.domain.bench.CandidateDisposition
import com.cyanix.pixfold.domain.bench.CandidateKind
import com.cyanix.pixfold.domain.bench.TriageCandidate
import com.cyanix.pixfold.domain.bench.buildInitialBenchState
import com.cyanix.pixfold.domain.bench.buildShelfGroups
import com.cyanix.pixfold.domain.comic.comicVolumesFrom
import com.cyanix.pixfold.domain.library.LibraryState
import com.cyanix.pixfold.domain.model.ImageCollection
import com.cyanix.pixfold.domain.model.NamingScheme
import com.cyanix.pixfold.domain.model.NamingState
import com.cyanix.pixfold.domain.model.SourceItem
import com.cyanix.pixfold.domain.organize.organizeStateOf
import com.cyanix.pixfold.domain.plan.ConfirmFlowState
import com.cyanix.pixfold.domain.task.TaskProgress
import com.cyanix.pixfold.ui.PixFoldNativeTestHost
import com.cyanix.pixfold.ui.library.PackPreviewPage
import com.cyanix.pixfold.ui.organize.RenamePlanPage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 审计 P1 重组隔离与 SubcomposeLayout 移除回归测试。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "zh-rCN-w794dp-h361dp-560dpi")
class P1RecompositionIsolationTest {

    @get:Rule
    val rule = createComposeRule()

    private fun sampleCollection(id: String, name: String): ImageCollection = ImageCollection(
        id = id,
        name = name,
        rootDirName = name,
        seriesKey = "s",
        seriesName = "Series",
        images = listOf(
            SourceItem(
                id = "$id-1",
                collectionId = id,
                dir = "s/$id",
                baseName = "001",
                ext = "jpg",
                sizeBytes = 100L,
                modifiedEpochMillis = 1_734_500_000_000L,
                createdEpochMillis = null,
                seed = 1,
            ),
        ),
    )

    @Test
    fun `ShelfGridCard no longer nests BoxWithConstraints and keeps equal card widths`() {
        val sourceFile = File("src/main/kotlin/com/cyanix/pixfold/ui/bench/WorkspaceBenchShelfSection.kt")
        assertTrue(sourceFile.exists(), "Expected ${sourceFile.absolutePath}")
        val source = sourceFile.readText()
        val cardStart = source.indexOf("private fun ShelfGridCard(")
        assertTrue(cardStart >= 0, "ShelfGridCard declaration missing")
        val cardEnd = source.indexOf("\n@Composable", startIndex = cardStart + 1).let { if (it < 0) source.length else it }
        val cardBody = source.substring(cardStart, cardEnd)
        assertFalse("BoxWithConstraints" in cardBody, "ShelfGridCard must not nest BoxWithConstraints per card")

        val cols = listOf(sampleCollection("c1", "Vol 1"), sampleCollection("c2", "Vol 2"), sampleCollection("c3", "Vol 3"))
        val volumes = comicVolumesFrom(cols, "test") { false }.associateBy { it.id }
        val state = buildInitialBenchState("ws", cols).copy(
            candidates = listOf(
                TriageCandidate(
                    id = "s1",
                    displayName = "Series",
                    parentPath = "s",
                    kind = CandidateKind.Series,
                    collectionIds = listOf("c1", "c2", "c3"),
                    imageCount = 3,
                    volumeCount = 3,
                    isHighConfidence = true,
                    disposition = CandidateDisposition.Confirmed,
                ),
            ),
        )
        val groups = buildShelfGroups(state, cols, volumes)
        rule.setContent {
            PixFoldNativeTestHost {
                ShelfSectionContent(
                    collections = cols,
                    benchState = state,
                    shelfGroups = groups,
                    volumeByCollectionId = volumes,
                    probedByCollectionId = emptyMap(),
                    selectedShelfIds = emptySet(),
                    batchNoticeCount = null,
                    onDismissBatchNotice = {},
                    onToggleSelect = {},
                    onToggleSeries = {},
                    onBenchStateChange = {},
                    onOpenCollection = {},
                    onOpenCollectionRename = {},
                    onOpenCollectionPack = {},
                    columns = 3,
                )
            }
        }
        val b1 = rule.onNodeWithTag(shelfCardTag("c1")).assertIsDisplayed().getUnclippedBoundsInRoot()
        val b2 = rule.onNodeWithTag(shelfCardTag("c2")).assertIsDisplayed().getUnclippedBoundsInRoot()
        val b3 = rule.onNodeWithTag(shelfCardTag("c3")).assertIsDisplayed().getUnclippedBoundsInRoot()
        val w1 = (b1.right - b1.left).value
        val w2 = (b2.right - b2.left).value
        val w3 = (b3.right - b3.left).value
        assertTrue(abs(w1 - w2) <= 1f && abs(w2 - w3) <= 1f, "Cards must have equal widths: $w1, $w2, $w3")
    }

    @Test
    fun `PackPreviewPage progress ticks read progressProvider only inside dialog leaf`() {
        val col = sampleCollection("p1", "Vol 1")
        val vol = comicVolumesFrom(listOf(col), "test") { false }.single()
        val progressState = mutableStateOf<TaskProgress?>(TaskProgress(done = 0, total = 10))
        var providerReads = 0

        rule.setContent {
            PixFoldNativeTestHost {
                PackPreviewPage(
                    libraryState = LibraryState(rootPath = "test", volumes = listOf(vol), activeVolumeId = vol.id),
                    onLibraryChange = {},
                    contentInsets = WindowInsets(0),
                    showPlanSection = true,
                    executing = true,
                    showProgressDialog = true,
                    progressProvider = {
                        providerReads++
                        progressState.value
                    },
                    topHeaderContent = { Text("header") },
                )
            }
        }
        rule.waitForIdle()
        val baseline = providerReads

        for (step in 1..5) {
            rule.runOnIdle { progressState.value = TaskProgress(done = step, total = 10) }
            rule.waitForIdle()
        }
        assertEquals(
            baseline + 5,
            providerReads,
            "PackPreviewPage must invoke progressProvider once per tick (leaf only), not at root",
        )
    }

    @Test
    fun `RenamePlanPage progress ticks read progressProvider only inside progress bar leaf`() {
        val col = sampleCollection("r1", "Vol 1")
        val organize = organizeStateOf(listOf(col))
        val progressState = mutableStateOf<TaskProgress?>(TaskProgress(done = 0, total = 10))
        var providerReads = 0

        rule.setContent {
            PixFoldNativeTestHost {
                RenamePlanPage(
                    collections = listOf(col),
                    orders = organize.orders,
                    namingState = NamingState(NamingScheme(rootDirName = col.name)),
                    cleanEmptyDirs = false,
                    onCleanEmptyDirsChange = {},
                    flow = ConfirmFlowState(),
                    onStartConfirm = {},
                    onConfirmStep = {},
                    onCancelConfirm = {},
                    onExecute = {},
                    contentInsets = WindowInsets(0),
                    executing = true,
                    progressProvider = {
                        providerReads++
                        progressState.value
                    },
                    topHeaderContent = { Text("header") },
                )
            }
        }
        rule.waitForIdle()
        val baseline = providerReads

        for (step in 1..5) {
            rule.runOnIdle { progressState.value = TaskProgress(done = step, total = 10) }
            rule.waitForIdle()
        }
        assertEquals(
            baseline + 5,
            providerReads,
            "RenamePlanPage must invoke progressProvider once per tick (leaf only), not at root",
        )
    }

    @Test
    fun `BatchMetaEditPanel two pane updates revision synchronously and toggles card expansion`() {
        val cols = listOf(sampleCollection("m1", "Vol 1"), sampleCollection("m2", "Vol 2"))
        val volumes = comicVolumesFrom(cols, "test") { false }
        rule.setContent {
            PixFoldNativeTestHost {
                BatchMetaEditPanel(
                    selectedVolumes = volumes,
                    onApply = { _, _ -> },
                    onDismiss = {},
                    contentInsets = WindowInsets(0),
                )
            }
        }
        rule.onNodeWithTag(TAG_BATCH_META_SERIES).performTextInput("NewSeries")
        rule.waitForIdle()
        val v1Id = volumes.first().id
        rule.onNodeWithTag(batchMetaRevisionRowsTag(v1Id)).assertIsDisplayed()
        rule.onNodeWithTag(batchMetaRevisionToggleTag(v1Id)).performClick()
        rule.waitForIdle()
        assertEquals(
            0,
            rule.onAllNodes(androidx.compose.ui.test.hasTestTag(batchMetaRevisionRowsTag(v1Id))).fetchSemanticsNodes().size,
        )
        rule.onNodeWithTag(batchMetaRevisionToggleTag(v1Id)).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(batchMetaRevisionRowsTag(v1Id)).assertIsDisplayed()
    }
}
