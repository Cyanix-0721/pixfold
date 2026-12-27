package com.cyanix.pixfold.ui.bench

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.cyanix.pixfold.BatchCbzUpdateSessionController
import com.cyanix.pixfold.R
import com.cyanix.pixfold.TestText
import com.cyanix.pixfold.domain.bench.BatchMetaDraft
import com.cyanix.pixfold.domain.bench.buildBatchCbzUpdateSheet
import com.cyanix.pixfold.domain.comic.comicVolumesFrom
import com.cyanix.pixfold.domain.model.ComicVolume
import com.cyanix.pixfold.domain.model.ImageCollection
import com.cyanix.pixfold.domain.model.MetaField
import com.cyanix.pixfold.domain.model.SourceItem
import com.cyanix.pixfold.domain.pack.CbzMetaUpdateOutcome
import com.cyanix.pixfold.domain.pack.CbzMetaUpdatePlan
import com.cyanix.pixfold.domain.pack.CbzMetaUpdater
import com.cyanix.pixfold.domain.pack.UpdatePreflight
import com.cyanix.pixfold.domain.source.ArchiveEntryInfo
import com.cyanix.pixfold.domain.source.ArchiveIndexResult
import com.cyanix.pixfold.domain.source.probeCollection
import com.cyanix.pixfold.ui.PixFoldNativeTestHost
import com.cyanix.pixfold.ui.components.TAG_TWO_PANE_LEFT
import com.cyanix.pixfold.ui.components.TAG_TWO_PANE_LEFT_FOOTER
import com.cyanix.pixfold.ui.components.TAG_TWO_PANE_RIGHT
import com.cyanix.pixfold.ui.plan.TAG_PLAN_CONFIRM
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "zh-rCN-w794dp-h361dp-560dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ShelfBatchTwoPaneTest {

    @get:Rule
    val rule = createComposeRule()

    private fun sampleFolderVolume(id: String, name: String): ComicVolume {
        val col = ImageCollection(
            id = id,
            name = name,
            rootDirName = name,
            seriesKey = "测试系列",
            seriesName = "测试系列",
            images = (1..4).map { i ->
                SourceItem(
                    id = "$id-p$i",
                    collectionId = id,
                    dir = name,
                    baseName = i.toString().padStart(3, '0'),
                    ext = "jpg",
                    sizeBytes = 1024L,
                    modifiedEpochMillis = 1_734_300_000_000L + i,
                    createdEpochMillis = null,
                    seed = i,
                )
            },
        )
        return comicVolumesFrom(listOf(col), "test") { false }.single()
    }

    private fun sampleCbzCollection(id: String, name: String): ImageCollection = ImageCollection(
        id = id,
        name = name,
        rootDirName = "",
        seriesKey = "测试系列",
        seriesName = "测试系列",
        images = emptyList(),
        packedCbz = SourceItem(
            id = "$id-cbz",
            collectionId = id,
            dir = "",
            baseName = name,
            ext = "cbz",
            sizeBytes = 4096L,
            modifiedEpochMillis = 1_734_300_000_000L,
            createdEpochMillis = null,
            seed = 1,
        ),
    )

    @Test
    fun `batch meta edit shows live revision pane and unpins footer when compact ime visible`() {
        val vols = listOf(
            sampleFolderVolume("m1", "第01卷"),
            sampleFolderVolume("m2", "第02卷"),
        )
        var imeVisible by mutableStateOf(false)
        rule.setContent {
            PixFoldNativeTestHost {
                BatchMetaEditPanel(
                    selectedVolumes = vols,
                    initialDraft = BatchMetaDraft(series = "新系列名"),
                    onApply = { _, _ -> },
                    onDismiss = {},
                    contentInsets = WindowInsets(0),
                    imeVisibleOverride = imeVisible,
                )
            }
        }

        // 双栏同屏：左栏表单 + 左栏固定底栏 + 右栏实时修订单同时可见
        rule.onNodeWithTag(TAG_TWO_PANE_LEFT).assertIsDisplayed()
        rule.onNodeWithTag(TAG_TWO_PANE_RIGHT).assertIsDisplayed()
        rule.onNodeWithTag(TAG_BATCH_META_SERIES).assertIsDisplayed()
        rule.onNodeWithTag(TAG_BATCH_META_REVISION_LIST).assertIsDisplayed()
        rule.onNodeWithTag(TAG_TWO_PANE_LEFT_FOOTER).assertIsDisplayed()

        // 矮横屏弹起 IME 时解固 leftFooter，释放输入框可视高度
        imeVisible = true
        rule.waitForIdle()
        rule.onAllNodesWithTag(TAG_TWO_PANE_LEFT_FOOTER).assertCountEquals(0)
        val seriesBounds = rule.onNodeWithTag(TAG_BATCH_META_SERIES).assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue(seriesBounds.bottom - seriesBounds.top >= 40.dp, "series field must remain visible and usable with IME")
    }

    @Test
    fun `batch cbz update session controller survives ui disposal and recomposition`() {
        val col1 = sampleCbzCollection("c1", "测试卷01")
        val col2 = sampleCbzCollection("c2", "测试卷02")
        val volumes = comicVolumesFrom(listOf(col1, col2), "test") { false }.mapIndexed { idx, v ->
            v.copy(
                series = "新系列",
                volume = idx + 1,
            )
        }
        val probed = mapOf(
            col1.id to probeCollection(col1) {
                ArchiveIndexResult(
                    entries = listOf(ArchiveEntryInfo("001.jpg", 100L)),
                    hasComicInfo = true,
                )
            },
            col2.id to probeCollection(col2) {
                ArchiveIndexResult(
                    entries = listOf(ArchiveEntryInfo("001.jpg", 100L)),
                    hasComicInfo = true,
                )
            },
        )
        val firstStarted = CountDownLatch(1)
        val releaseFirst = CountDownLatch(1)
        val calls = AtomicInteger(0)
        val fakeUpdater = object : CbzMetaUpdater {
            override fun targetExists(volume: ComicVolume): Boolean = true
            override fun preflight(plan: CbzMetaUpdatePlan, volume: ComicVolume): UpdatePreflight =
                UpdatePreflight.Unknown

            override fun update(
                plan: CbzMetaUpdatePlan,
                volume: ComicVolume,
                shouldStop: () -> Boolean,
                onProgress: (Int, Int) -> Unit,
            ): CbzMetaUpdateOutcome {
                val n = calls.incrementAndGet()
                if (n == 1) {
                    firstStarted.countDown()
                    releaseFirst.await(5, TimeUnit.SECONDS)
                }
                return CbzMetaUpdateOutcome.Updated(entryCount = 2, xmlBytes = 128)
            }
        }

        val sessionScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val controller = BatchCbzUpdateSessionController(scope = sessionScope, ioDispatcher = Dispatchers.IO)
        var showPanel by mutableStateOf(true)
        try {
            rule.setContent {
                PixFoldNativeTestHost {
                    if (showPanel) {
                        BatchCbzUpdatePanel(
                            selectedVolumes = volumes,
                            probedById = probed,
                            metaUpdater = fakeUpdater,
                            sessionController = controller,
                            onDismiss = {},
                            contentInsets = WindowInsets(0),
                        )
                    }
                }
            }

            val sheet = buildBatchCbzUpdateSheet(volumes, probed)
            assertEquals(2, sheet.entries.size)
            rule.onNodeWithTag(TAG_BATCH_CBZ_CONFIRM).performClick()
            assertTrue(firstStarted.await(5, TimeUnit.SECONDS), "first update must start")

            // 模拟旋转重建：卸载旧 UI，任务仍须继续
            showPanel = false
            rule.waitForIdle()
            assertTrue(controller.running, "controller must stay running after UI disposal")

            // 放行并重新挂载新 UI，最终结果应直接呈现
            releaseFirst.countDown()
            showPanel = true
            rule.waitUntil(timeoutMillis = 5_000) {
                org.robolectric.shadows.ShadowLooper.idleMainLooper()
                !controller.running && controller.finishedOnce
            }
            rule.waitForIdle()
            assertEquals(2, calls.get())
            rule.onAllNodesWithText(TestText.of(R.string.batch_cbz_update_result_summary, 2, 0))
                .fetchSemanticsNodes()
                .let { assertTrue(it.isNotEmpty(), "reattached UI must show completed summary 2/0") }
            rule.onNodeWithTag(TAG_BATCH_CBZ_DONE).assertIsDisplayed()
        } finally {
            controller.close()
            sessionScope.cancel()
        }
    }

    @Test
    fun `batch pack renders two pane with single confirm action in left footer`() {
        val vols = listOf(
            sampleFolderVolume("p1", "打包卷01"),
            sampleFolderVolume("p2", "打包卷02"),
        )
        rule.setContent {
            PixFoldNativeTestHost {
                BatchPackScreen(
                    volumes = vols,
                    rootPath = "test",
                    packExecutor = null,
                    onVolumesChange = {},
                    onWorkspaceMutated = {},
                    onBack = {},
                    contentInsets = WindowInsets(0),
                )
            }
        }

        val left = rule.onNodeWithTag(TAG_TWO_PANE_LEFT).assertIsDisplayed().getUnclippedBoundsInRoot()
        rule.onNodeWithTag(TAG_TWO_PANE_RIGHT).assertIsDisplayed()
        val confirmNodes = rule.onAllNodesWithTag(TAG_PLAN_CONFIRM).fetchSemanticsNodes()
        assertEquals(1, confirmNodes.size, "two-pane BatchPackScreen must have exactly one confirm button")
        val confirmBounds = rule.onNodeWithTag(TAG_PLAN_CONFIRM).assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue(confirmBounds.right <= left.right + 1.dp, "confirm button must sit inside left pane footer")
    }
}
