package com.cyanix.pixfold.ui.bench

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import com.cyanix.pixfold.domain.bench.ActivityKind
import com.cyanix.pixfold.domain.bench.ActivityRecord
import com.cyanix.pixfold.domain.bench.createActivityRecord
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
 * S6 活动中心 3 场景 × 双主题离线出图套件（受 `-Dpixfold.preview.outDir` 门控）。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = PixFoldUiTestDefaults.QUALIFIER_ZH_PHONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class S6ActivityCenterRenderTest {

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
            "S6 previews render only when ${LivePreviewConfig.PROP_OUT_DIR} is set",
            !System.getProperty(LivePreviewConfig.PROP_OUT_DIR).isNullOrBlank(),
        )
    }

    @Test
    fun render_s6_activity_list() {
        val records = s6SampleRecords()
        captureBothThemes("s6_activity_list") {
            ActivityCenterScreen(
                records = records,
                onBack = {},
                onUndoRecord = { _, _ -> Msg(TextKey.UndoNothing) },
                onRetryFailed = { null },
            )
        }
    }

    @Test
    fun render_s6_activity_empty() {
        captureBothThemes("s6_activity_empty") {
            ActivityCenterScreen(
                records = emptyList(),
                onBack = {},
                onUndoRecord = { _, _ -> Msg(TextKey.UndoNothing) },
                onRetryFailed = { null },
            )
        }
    }

    @Test
    fun render_s6_activity_detail_retry() {
        val records = s6SampleRecords()
        val failedRecord = records.first { it.canRetryFailed }
        captureBothThemes("s6_activity_detail_retry") {
            ActivityCenterScreen(
                records = records,
                initialRecordId = failedRecord.id,
                onBack = {},
                onUndoRecord = { _, _ -> Msg(TextKey.UndoNothing) },
                onRetryFailed = { null },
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

private fun s6SampleRecords(): List<ActivityRecord> {
    val day2 = 1_797_700_000_000L
    val day1 = day2 - 86_400_000L
    return listOf(
        createActivityRecord(
            id = "s6-meta-fail",
            kind = ActivityKind.UpdateMetadata,
            timestampEpochMs = day2,
            workspaceName = "test",
            report = ExecutionReport(
                kind = ExecKind.Package,
                entries = listOf(
                    ExecEntry("v1", "[青水庵] 第01卷.cbz", ExecOutcome.Succeeded, createdPath = "[青水庵] 第01卷.cbz"),
                    ExecEntry("v2", "[青水庵] 第02卷.cbz", ExecOutcome.Succeeded, createdPath = "[青水庵] 第02卷.cbz"),
                    ExecEntry("v3", "[青水庵] 第03卷.cbz", ExecOutcome.Failed, reason = Msg(TextKey.OutcomeFailed)),
                ),
            ),
        ),
        createActivityRecord(
            id = "s6-rename-ok",
            kind = ActivityKind.Rename,
            timestampEpochMs = day2 - 1_200_000L,
            workspaceName = "test",
            report = ExecutionReport(
                kind = ExecKind.Rename,
                entries = (1..8).map { i ->
                    ExecEntry(
                        "r-$i",
                        "IMG_0$i.jpg",
                        ExecOutcome.Succeeded,
                        createdPath = "海辺の記録_00$i.jpg",
                        originalPath = "IMG_0$i.jpg",
                    )
                },
            ),
        ),
        createActivityRecord(
            id = "s6-pack-undone",
            kind = ActivityKind.Package,
            timestampEpochMs = day1,
            workspaceName = "manga",
            report = ExecutionReport(
                kind = ExecKind.Package,
                entries = listOf(
                    ExecEntry("p1", "Series_01.cbz", ExecOutcome.Succeeded, createdPath = "Series_01.cbz"),
                    ExecEntry("p2", "Series_02.cbz", ExecOutcome.Skipped, reason = Msg(TextKey.OutcomeSkipped)),
                ),
            ),
        ).copy(undoneCount = 1, undoneAtEpochMs = day1 + 600_000L),
    )
}
