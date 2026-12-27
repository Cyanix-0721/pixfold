package com.cyanix.pixfold.ui.bench

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.cyanix.pixfold.R
import com.cyanix.pixfold.TestText
import com.cyanix.pixfold.domain.bench.ActivityKind
import com.cyanix.pixfold.domain.bench.ActivityRecord
import com.cyanix.pixfold.domain.bench.ShareImportPlan
import com.cyanix.pixfold.domain.bench.SharedIncomingItem
import com.cyanix.pixfold.domain.bench.buildShareImportPlan
import com.cyanix.pixfold.domain.bench.createActivityRecord
import com.cyanix.pixfold.domain.plan.ExecEntry
import com.cyanix.pixfold.domain.plan.ExecKind
import com.cyanix.pixfold.domain.plan.ExecOutcome
import com.cyanix.pixfold.domain.plan.ExecutionReport
import com.cyanix.pixfold.domain.settings.PixFoldSettings
import com.cyanix.pixfold.domain.text.Msg
import com.cyanix.pixfold.domain.text.TextKey
import com.cyanix.pixfold.ui.PixFoldNativeTestHost
import com.cyanix.pixfold.ui.components.TAG_TWO_PANE_LEFT
import com.cyanix.pixfold.ui.components.TAG_TWO_PANE_RIGHT
import com.cyanix.pixfold.ui.settings.LicensesScreen
import com.cyanix.pixfold.ui.settings.SettingsCategory
import com.cyanix.pixfold.ui.settings.SettingsScreen
import com.cyanix.pixfold.ui.settings.TAG_LICENSES_LIST
import com.cyanix.pixfold.ui.settings.TAG_LICENSES_OWN
import com.cyanix.pixfold.ui.settings.TAG_SETTINGS_COLUMNS_LANDSCAPE
import com.cyanix.pixfold.ui.settings.TAG_SETTINGS_LANGUAGE
import com.cyanix.pixfold.ui.settings.TAG_SETTINGS_LICENSES
import com.cyanix.pixfold.ui.settings.TAG_SETTINGS_MONET
import com.cyanix.pixfold.ui.settings.settingsCategoryTag
import com.mikepenz.aboutlibraries.Libs
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "zh-rCN-w794dp-h361dp-560dpi")
class ActivitySettingsShareTwoPaneTest {

    @get:Rule
    val rule = createComposeRule()

    private fun sampleRenameRecord(id: String, name: String, ts: Long): ActivityRecord =
        createActivityRecord(
            id = id,
            kind = ActivityKind.Rename,
            timestampEpochMs = ts,
            workspaceName = "test",
            report = ExecutionReport(
                kind = ExecKind.Rename,
                entries = listOf(
                    ExecEntry(
                        id = "$id-e1",
                        label = "$name/old.jpg",
                        outcome = ExecOutcome.Succeeded,
                        createdPath = "$name/001.jpg",
                        originalPath = "$name/old.jpg",
                    ),
                ),
            ),
        )

    private fun sampleMetaFailRecord(id: String, name: String, ts: Long): ActivityRecord =
        createActivityRecord(
            id = id,
            kind = ActivityKind.UpdateMetadata,
            timestampEpochMs = ts,
            workspaceName = "test",
            report = ExecutionReport(
                kind = ExecKind.Package,
                entries = listOf(
                    ExecEntry(
                        id = "$id-e1",
                        label = "$name.cbz",
                        outcome = ExecOutcome.Failed,
                        reason = Msg(TextKey.OutcomeFailed),
                    ),
                ),
            ),
        )

    @Test
    fun `activity center auto selects first filtered item and survives state restoration`() {
        val tester = StateRestorationTester(rule)
        val first = sampleRenameRecord("r-rename", "重命名成功卷", 1_734_300_100_000L)
        val failed = sampleMetaFailRecord("r-fail", "更新失败卷", 1_734_300_000_000L)
        tester.setContent {
            PixFoldNativeTestHost {
                ActivityCenterScreen(
                    records = listOf(first, failed),
                    onBack = {},
                    onUndoRecord = { _, _ -> Msg(TextKey.UndoNothing) },
                    onRetryFailed = { null },
                    contentInsets = WindowInsets(0),
                )
            }
        }

        rule.onNodeWithTag(TAG_TWO_PANE_LEFT).assertIsDisplayed()
        rule.onNodeWithTag(TAG_TWO_PANE_RIGHT).assertIsDisplayed()
        rule.onNodeWithTag(TAG_ACTIVITY_DETAIL_ROOT).assertIsDisplayed()
        rule.onNodeWithText("重命名成功卷/old.jpg").assertIsDisplayed()

        // 切到「失败」筛选后，当前选中项 r-rename 被过滤掉，右栏应自动回退到 r-fail
        rule.onNodeWithTag(TAG_ACTIVITY_FILTER_FAILED).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_ACTIVITY_RETRY_FAILED).assertIsDisplayed()

        // 模拟旋转重建：筛选与回退选中态均保活
        tester.emulateSavedInstanceStateRestore()
        rule.onNodeWithTag(TAG_ACTIVITY_RETRY_FAILED).assertIsDisplayed()
    }

    @Test
    fun `settings two pane switches categories and preserves selection across restore`() {
        val tester = StateRestorationTester(rule)
        tester.setContent {
            PixFoldNativeTestHost {
                SettingsScreen(
                    settings = PixFoldSettings(),
                    onChange = {},
                    onBack = {},
                    onOpenLicenses = {},
                    contentInsets = WindowInsets(0),
                )
            }
        }

        rule.onNodeWithTag(TAG_TWO_PANE_LEFT).assertIsDisplayed()
        rule.onNodeWithTag(TAG_TWO_PANE_RIGHT).assertIsDisplayed()
        rule.onNodeWithTag(TAG_SETTINGS_MONET).assertIsDisplayed()

        rule.onNodeWithTag(settingsCategoryTag(SettingsCategory.Language)).performClick()
        rule.onNodeWithTag(TAG_SETTINGS_LANGUAGE).assertIsDisplayed()
        assertEquals(0, rule.onAllNodesWithTag(TAG_SETTINGS_MONET).fetchSemanticsNodes().size)

        rule.onNodeWithTag(settingsCategoryTag(SettingsCategory.Behavior)).performClick()
        rule.onNodeWithTag(TAG_SETTINGS_COLUMNS_LANDSCAPE).assertIsDisplayed()

        tester.emulateSavedInstanceStateRestore()
        rule.onNodeWithTag(TAG_SETTINGS_COLUMNS_LANDSCAPE).assertIsDisplayed()

        rule.onNodeWithTag(settingsCategoryTag(SettingsCategory.About)).performClick()
        rule.onNodeWithTag(TAG_SETTINGS_LICENSES).assertIsDisplayed()
    }

    @Test
    fun `licenses screen shows header info in left pane and single column list in right pane`() {
        val emptyLibs = Libs(
            libraries = emptyList(),
            licenses = emptySet(),
        )
        rule.setContent {
            PixFoldNativeTestHost {
                LicensesScreen(
                    onBack = {},
                    librariesOverride = emptyLibs,
                    contentInsets = WindowInsets(0),
                )
            }
        }

        rule.onNodeWithTag(TAG_TWO_PANE_LEFT).assertIsDisplayed()
        rule.onNodeWithTag(TAG_TWO_PANE_RIGHT).assertIsDisplayed()
        rule.onNodeWithTag(TAG_LICENSES_OWN).assertIsDisplayed()
        rule.onNodeWithTag(TAG_LICENSES_LIST).assertIsDisplayed()
    }

    @Test
    fun `share landing renders two pane with multi archive list in right pane`() {
        val plan = buildShareImportPlan(
            items = listOf(
                SharedIncomingItem("file:///cache/book_1.cbz", "漫画第一卷.cbz", "application/zip", 1024L),
                SharedIncomingItem("file:///cache/book_2.cbz", "漫画第二卷.cbz", "application/zip", 2048L),
            ),
            sourceAppLabel = "QQ",
            batchId = "tp-s8",
        )
        assertTrue(plan is ShareImportPlan.MultiArchivePicker)
        rule.setContent {
            PixFoldNativeTestHost {
                ShareLandingScreen(
                    plan = plan,
                    probedByCollectionId = emptyMap(),
                    saveDestinationName = null,
                    onPickSaveDestination = {},
                    onOpenCollection = {},
                    onBackToHome = {},
                    contentInsets = WindowInsets(0),
                )
            }
        }

        rule.onNodeWithTag(TAG_TWO_PANE_LEFT).assertIsDisplayed()
        rule.onNodeWithTag(TAG_TWO_PANE_RIGHT).assertIsDisplayed()
        rule.onNodeWithTag(TAG_SHARE_BANNER).assertIsDisplayed()
        rule.onNodeWithTag(TAG_SHARE_MULTI_LIST).assertIsDisplayed()
        rule.onNodeWithText(TestText.of(R.string.share_landing_open_home)).assertIsDisplayed()
    }
}
