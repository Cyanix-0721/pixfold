package com.cyanix.pixfold.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.cyanix.pixfold.domain.library.libraryStateOf
import com.cyanix.pixfold.domain.mock.MockData
import com.cyanix.pixfold.domain.mock.MockDataB
import com.cyanix.pixfold.domain.model.NamingScheme
import com.cyanix.pixfold.domain.model.NamingState
import com.cyanix.pixfold.domain.naming.setOverride
import com.cyanix.pixfold.domain.plan.ConfirmFlowState
import com.cyanix.pixfold.domain.plan.OutputConflictPolicy
import com.cyanix.pixfold.domain.plan.buildPackagePlans
import com.cyanix.pixfold.domain.plan.executePackagePlans
import com.cyanix.pixfold.domain.sort.pageOrderOf
import com.cyanix.pixfold.domain.settings.AccentChoice
import com.cyanix.pixfold.domain.settings.ColorSpecVersion
import com.cyanix.pixfold.domain.settings.ColorStyle
import com.cyanix.pixfold.domain.settings.PixFoldSettings
import com.cyanix.pixfold.domain.settings.ThemeMode
import com.cyanix.pixfold.domain.source.WorkspaceEntry
import com.cyanix.pixfold.domain.source.WorkspaceHandle
import com.cyanix.pixfold.domain.source.WorkspaceListing
import com.cyanix.pixfold.domain.task.TaskProgress
import com.cyanix.pixfold.ui.components.ChipRowTags
import com.cyanix.pixfold.ui.components.LocalChipMaxHeight
import com.cyanix.pixfold.ui.components.DialogBlurController
import com.cyanix.pixfold.ui.components.DialogBlurHost
import com.cyanix.pixfold.ui.components.PackProgressDialog
import com.cyanix.pixfold.ui.components.SingleSelectChipRow
import com.cyanix.pixfold.ui.components.TAG_PACK_PROGRESS_DIALOG
import com.cyanix.pixfold.ui.components.TwoLevelChipRows
import com.cyanix.pixfold.ui.components.TwoLevelGroup
import com.cyanix.pixfold.ui.library.CbzUpdateProgressDialog
import com.cyanix.pixfold.ui.library.LibraryPage
import com.cyanix.pixfold.ui.library.MetadataPage
import com.cyanix.pixfold.ui.library.PackPreviewPage
import com.cyanix.pixfold.ui.library.TAG_UPDATE_PROGRESS_DIALOG
import com.cyanix.pixfold.ui.organize.NamingPage
import com.cyanix.pixfold.ui.organize.RenamePlanPage
import com.cyanix.pixfold.ui.organize.SortAndPreviewPage
import com.cyanix.pixfold.ui.organize.TAG_RULE_SUMMARY_TOGGLE
import com.cyanix.pixfold.ui.organize.TAG_SCHEME_TOGGLE
import com.cyanix.pixfold.ui.plan.ExecutionReportPage
import com.cyanix.pixfold.ui.plan.TAG_REPORT_UNDO
import com.cyanix.pixfold.ui.plan.TAG_UNDO_SCOPE_DIALOG
import com.cyanix.pixfold.ui.preview.ImagePreview
import com.cyanix.pixfold.ui.preview.PreviewRename
import com.cyanix.pixfold.ui.settings.LicensesScreen
import com.cyanix.pixfold.ui.settings.SettingsScreen
import com.cyanix.pixfold.ui.workspace.TAG_WORKSPACE_DIALOG
import com.cyanix.pixfold.ui.workspace.WorkspaceListDialog
import com.cyanix.pixfold.ui.workspace.WorkspaceState
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.mikepenz.aboutlibraries.Libs
import com.mikepenz.aboutlibraries.entity.Developer
import com.mikepenz.aboutlibraries.entity.Library
import com.mikepenz.aboutlibraries.entity.License
import com.mikepenz.aboutlibraries.entity.Scm
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 无 ADB Phase 2：基于 Roborazzi `1.79.0` + Robolectric `@GraphicsMode(NATIVE)` 的纯 JVM 视觉回归黄金图套件。
 *
 * 几何与语言限定符统一对齐真机 PJX110（`zh-rCN-w361dp-h794dp-560dpi`），
 * 比较容差设为 `changeThreshold = 0.01f`（1% 像素容差）以吸收跨环境 FreeType/Skia 亚像素抗锯齿差异，
 * 同时对纯黑卡片描边丢失、M3 2021 vs M3E 2025 色彩规范回退、底栏危险按钮变色等真实回归保持高杀伤力。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = PixFoldUiTestDefaults.QUALIFIER_ZH_PHONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class VisualRegressionSnapshotTest {

    @get:Rule(order = Int.MIN_VALUE)
    val previewFilterRule = PreviewFilterRule()

    @get:Rule
    val rule = createComposeRule()

    private val roborazziOptions = RoborazziOptions(
        compareOptions = RoborazziOptions.CompareOptions(
            changeThreshold = 0.01f,
        ),
    )

    private fun snapshotPath(name: String): String =
        LivePreviewConfig.snapshotPath(name)

    private val readyWorkspace = WorkspaceState.Ready(
        handle = WorkspaceHandle(
            treeUri = "content://com.cyanix.pixfold.test/tree/comics",
            displayName = "漫画书库工作区 (PixFold)",
        ),
        collections = MockData.workspaceA.collections,
    )

    // ================= a) HomeScreen: Light / Dark / PureBlack =================

    @Test
    fun homeScreen_light() {
        renderHomeScreen(
            PixFoldSettings(
                themeMode = ThemeMode.Light,
                accent = AccentChoice.Default,
                pureBlack = false,
            ),
        )
        rule.onRoot().captureRoboImage(
            filePath = snapshotPath("home_light"),
            roborazziOptions = roborazziOptions,
        )
    }

    @Test
    fun homeScreen_dark() {
        renderHomeScreen(
            PixFoldSettings(
                themeMode = ThemeMode.Dark,
                accent = AccentChoice.Default,
                pureBlack = false,
            ),
        )
        rule.onRoot().captureRoboImage(
            filePath = snapshotPath("home_dark"),
            roborazziOptions = roborazziOptions,
        )
    }

    @Test
    fun homeScreen_pureBlack() {
        renderHomeScreen(
            PixFoldSettings(
                themeMode = ThemeMode.Dark,
                accent = AccentChoice.Default,
                pureBlack = true,
            ),
        )
        rule.onRoot().captureRoboImage(
            filePath = snapshotPath("home_pure_black"),
            roborazziOptions = roborazziOptions,
        )
        // 单独锁定纯黑模式首张大卡局部黄金图：整屏 1263×2779px 中 1dp 描边仅占 ~0.71% 面积，
        // 裁剪至单卡（1151×308px）后 1dp outlineVariant 描边占比达 ~3.52%（> 1% 容差阈值），
        // 确保移除或弱化纯黑卡片描边时必然触发视觉回归失败。
        rule.onNodeWithText("整理图片").captureToImage().asAndroidBitmap().captureRoboImage(
            filePath = snapshotPath("home_pure_black_card"),
            roborazziOptions = roborazziOptions,
        )
    }

    private fun renderHomeScreen(settings: PixFoldSettings) {
        rule.setContent {
            PixFoldNativeTestHost(settings = settings) {
                HomeScreen(
                    onOpenOrganize = {},
                    onOpenLibrary = {},
                    onOpenSettings = {},
                    contentInsets = WindowInsets(0, 0, 0, 0),
                    workspaceState = readyWorkspace,
                    onPickWorkspace = {},
                    onOpenWorkspaceList = {},
                )
            }
        }
        rule.waitForIdle()
    }

    // ================= b) Chips: Collapsed / Expanded / TwoLevel Popup =================

    private val chipItems = listOf(
        "短名",
        "超长中文系列名称测试用于验证原生排版宽度",
        "Very Long English Comic Volume Title For Native Layout",
        "第01卷",
        "另一个超长日文与中文混合作品名合集测试第02卷",
        "Short",
        "中长标题测试第03卷",
        "Series Alpha Vol 04",
        "番外篇合集特别收录第05卷",
        "Standalone Extra 06",
        "长标题第七卷归档预览样本",
        "Final Volume 08",
    )

    @Test
    fun chips_singleSelect_collapsedAndExpanded() {
        rule.setContent {
            PixFoldNativeTestHost {
                Box(modifier = Modifier.fillMaxSize().padding(top = 12.dp)) {
                    SingleSelectChipRow(
                        items = chipItems,
                        activeId = chipItems.first(),
                        idOf = { it },
                        onSelect = {},
                        selectorTag = TAG_CHIP_ROW,
                        chipTag = { id -> "chip-$id" },
                        allEntryTag = TAG_CHIP_ALL,
                        chipDescription = { it },
                        allEntryText = { n -> "全部 $n 项" },
                        chipLabel = { it },
                    )
                }
            }
        }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage(
            filePath = snapshotPath("chips_single_select_collapsed"),
            roborazziOptions = roborazziOptions,
        )

        rule.onNodeWithTag(TAG_CHIP_ALL).performClick()
        rule.waitForIdle()
        rule.onRoot().captureRoboImage(
            filePath = snapshotPath("chips_single_select_expanded"),
            roborazziOptions = roborazziOptions,
        )
    }

    @OptIn(ExperimentalRoborazziApi::class)
    @Test
    fun chips_twoLevel_seriesPopupOpen() {
        renderTwoLevelPopup(
            settings = PixFoldSettings(
                themeMode = ThemeMode.Light,
                accent = AccentChoice.Default,
                pureBlack = false,
            ),
            screenName = "chips_two_level_popup_screen",
            windowName = "chips_two_level_popup_window",
        )
    }

    @OptIn(ExperimentalRoborazziApi::class)
    @Test
    fun chips_twoLevel_seriesPopupOpen_dark() {
        renderTwoLevelPopup(
            settings = PixFoldSettings(
                themeMode = ThemeMode.Dark,
                accent = AccentChoice.Default,
                pureBlack = false,
            ),
            screenName = "chips_two_level_popup_screen_dark",
            windowName = "chips_two_level_popup_window_dark",
        )
    }

    @OptIn(ExperimentalRoborazziApi::class)
    @Test
    fun chips_twoLevel_seriesPopupOpen_pureBlack() {
        renderTwoLevelPopup(
            settings = PixFoldSettings(
                themeMode = ThemeMode.Dark,
                accent = AccentChoice.Default,
                pureBlack = true,
            ),
            screenName = "chips_two_level_popup_screen_pure_black",
            windowName = "chips_two_level_popup_window_pure_black",
        )
    }

    @OptIn(ExperimentalRoborazziApi::class)
    private fun renderTwoLevelPopup(
        settings: PixFoldSettings,
        screenName: String,
        windowName: String,
    ) {
        val groups = listOf(
            TwoLevelGroup(
                key = "series:long-cn",
                name = "超长中文系列名称测试用于验证两级浮层排布",
                isSeries = true,
                members = listOf(
                    "第01卷 初遇篇",
                    "第02卷 超长副标题测试用来验证浮层内芯片自动换行",
                    "第03卷 English Subtitle Edition",
                    "第04卷 完结篇",
                ),
            ),
            TwoLevelGroup(
                key = "single:short",
                name = "单本短名",
                isSeries = false,
                members = listOf("单本短名"),
            ),
            TwoLevelGroup(
                key = "series:en",
                name = "Long English Anthology Series Collection",
                isSeries = true,
                members = listOf(
                    "Volume 01 Extended Cut",
                    "Volume 02 Bonus Chapters",
                ),
            ),
        )
        rule.setContent {
            PixFoldNativeTestHost(settings = settings) {
                // 真实页面里 [WaterfallChipSection] 会下发「到页面底栏为止」的可用高度;
                // 不给的话 1 级行回退到 222dp 护栏,1 级芯片 + 插入框必然超出、其它芯片被裁。
                CompositionLocalProvider(LocalChipMaxHeight provides 700.dp) {
                    // 2026-12-08:向上展开没有「向下占位」,但要 show 出框向上升起的形态,
                    // 需要 series 芯片上方有空间。留出足量顶部空白模拟真实页面里系列行下方、
                    // 上方是预览/其它控件的情形。
                    Box(modifier = Modifier.fillMaxSize().padding(top = 12.dp)) {
                        TwoLevelChipRows(
                        groups = groups,
                        activeItemId = groups.first().members.first(),
                        idOf = { it },
                        onSelect = {},
                        topTags = ChipRowTags(
                            selectorTag = TAG_TOP_ROW,
                            chipTag = { key -> "top-$key" },
                            allEntryTag = TAG_TOP_ALL,
                        ),
                        childTags = ChipRowTags(
                            selectorTag = TAG_CHILD_ROW,
                            chipTag = { id -> "child-$id" },
                            allEntryTag = TAG_CHILD_ALL,
                        ),
                        singleTopChipTag = { id -> "single-$id" },
                        topChipDescription = { it.name },
                        topChipLabel = { it.name },
                        topAllEntryText = { n -> "全部 $n 项" },
                        childChipDescription = { it },
                        childChipLabel = { it },
                            childAllEntryText = { n -> "全部 $n 卷" },
                        )
                    }
                }
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag("top-${groups.first().key}").performClick()
        rule.waitForIdle()

        // 整屏（1 级行 + 内联框）与框内 2 级行的裁剪位图。
        // 2026-12-08：二级从 Popup 浮层改内联框后不再有独立窗口，原来的 `onNode(isPopup())`
        // 找不到节点；改截框内的 2 级行。
        captureScreenRoboImage(
            filePath = snapshotPath(screenName),
            roborazziOptions = roborazziOptions,
        )
        rule.onNodeWithTag(TAG_CHILD_ROW).captureToImage().asAndroidBitmap().captureRoboImage(
            filePath = snapshotPath(windowName),
            roborazziOptions = roborazziOptions,
        )
    }

    // ================= c) Bottom Bar (Workflow / Plan & Report): Light / Dark =================

    @Test
    fun bottomBar_workflowAndReport_light() {
        renderReportWithBottomBar(
            PixFoldSettings(
                themeMode = ThemeMode.Light,
                accent = AccentChoice.Default,
                pureBlack = false,
            ),
        )
        rule.onRoot().captureRoboImage(
            filePath = snapshotPath("bottom_bar_plan_light"),
            roborazziOptions = roborazziOptions,
        )
    }

    @Test
    fun bottomBar_workflowAndReport_dark() {
        renderReportWithBottomBar(
            PixFoldSettings(
                themeMode = ThemeMode.Dark,
                accent = AccentChoice.Default,
                pureBlack = false,
            ),
        )
        rule.onRoot().captureRoboImage(
            filePath = snapshotPath("bottom_bar_plan_dark"),
            roborazziOptions = roborazziOptions,
        )
    }

    private fun renderReportWithBottomBar(settings: PixFoldSettings) {
        val op102 = MockDataB.library.volumes.first { it.id == "op-102" }
        val report = executePackagePlans(
            buildPackagePlans(listOf(op102), conflictPolicy = OutputConflictPolicy.Overwrite),
        )
        rule.setContent {
            PixFoldNativeTestHost(settings = settings) {
                ExecutionReportPage(
                    report = report,
                    undoMessage = null,
                    onUndoScope = {},
                    onDone = {},
                    contentInsets = WindowInsets(0, 0, 0, 0),
                )
            }
        }
        rule.waitForIdle()
    }

    // ================= d) SettingsScreen: M3 2021 vs M3E 2025 Color Spec =================

    @Test
    fun settingsScreen_colorSpec2021() {
        renderSettingsScreen(
            PixFoldSettings(
                themeMode = ThemeMode.Dark,
                accent = AccentChoice.Default,
                colorStyle = ColorStyle.Expressive,
                colorSpec = ColorSpecVersion.V2021,
                pureBlack = false,
            ),
        )
        rule.onRoot().captureRoboImage(
            filePath = snapshotPath("settings_color_spec_2021"),
            roborazziOptions = roborazziOptions,
        )
    }

    @Test
    fun settingsScreen_colorSpec2025() {
        renderSettingsScreen(
            PixFoldSettings(
                themeMode = ThemeMode.Dark,
                accent = AccentChoice.Default,
                colorStyle = ColorStyle.Expressive,
                colorSpec = ColorSpecVersion.V2025,
                pureBlack = false,
            ),
        )
        rule.onRoot().captureRoboImage(
            filePath = snapshotPath("settings_color_spec_2025"),
            roborazziOptions = roborazziOptions,
        )
    }

    @Test
    fun settingsScreen_light() {
        renderSettingsScreen(
            PixFoldSettings(
                themeMode = ThemeMode.Light,
                accent = AccentChoice.Default,
                colorStyle = ColorStyle.Expressive,
                colorSpec = ColorSpecVersion.V2025,
                pureBlack = false,
            ),
        )
        rule.onRoot().captureRoboImage(
            filePath = snapshotPath("settings_light"),
            roborazziOptions = roborazziOptions,
        )
    }

    @Test
    fun settingsScreen_pureBlack() {
        renderSettingsScreen(
            PixFoldSettings(
                themeMode = ThemeMode.Dark,
                accent = AccentChoice.Default,
                colorStyle = ColorStyle.Expressive,
                colorSpec = ColorSpecVersion.V2025,
                pureBlack = true,
            ),
        )
        rule.onRoot().captureRoboImage(
            filePath = snapshotPath("settings_pure_black"),
            roborazziOptions = roborazziOptions,
        )
    }

    @Test
    fun licensesPage_dark() {
        val apache = License(
            name = "Apache-2.0",
            url = "https://www.apache.org/licenses/LICENSE-2.0",
            year = null,
            spdxId = "Apache-2.0",
            licenseContent = null,
            hash = "apache-2.0",
        )
        val mit = License(
            name = "MIT",
            url = "https://opensource.org/licenses/MIT",
            year = null,
            spdxId = "MIT",
            licenseContent = null,
            hash = "mit",
        )
        val mockLibs = Libs(
            libraries = listOf(
                Library(
                    uniqueId = "androidx.compose.material3:material3",
                    artifactVersion = "1.5.0-rc01",
                    name = "Compose Material 3",
                    description = null,
                    website = "https://developer.android.com/jetpack/androidx/releases/compose-material3",
                    developers = listOf(Developer(name = "The Android Open Source Project", organisationUrl = null)),
                    organization = null,
                    scm = Scm(connection = null, developerConnection = null, url = "https://cs.android.com"),
                    licenses = setOf(apache),
                    funding = emptySet(),
                    tag = null,
                    targets = emptySet(),
                ),
                Library(
                    uniqueId = "com.materialkolor:material-color-utilities",
                    artifactVersion = "2.1.20",
                    name = "Material Color Utilities",
                    description = null,
                    website = "https://github.com/jordond/material-kolor",
                    developers = listOf(Developer(name = "Jordon de Hoog", organisationUrl = null)),
                    organization = null,
                    scm = null,
                    licenses = setOf(apache, mit),
                    funding = emptySet(),
                    tag = null,
                    targets = emptySet(),
                ),
                Library(
                    uniqueId = "io.coil-kt.coil3:coil-compose",
                    artifactVersion = "3.4.0",
                    name = "Coil Compose",
                    description = null,
                    website = "https://coil-kt.github.io/coil/",
                    developers = listOf(Developer(name = "Coil Contributors", organisationUrl = null)),
                    organization = null,
                    scm = null,
                    licenses = setOf(apache),
                    funding = emptySet(),
                    tag = null,
                    targets = emptySet(),
                ),
                Library(
                    uniqueId = "org.jetbrains.kotlinx:kotlinx-coroutines-android",
                    artifactVersion = "1.10.2",
                    name = "Kotlinx Coroutines",
                    description = null,
                    website = "https://github.com/Kotlin/kotlinx.coroutines",
                    developers = listOf(Developer(name = "JetBrains Team", organisationUrl = null)),
                    organization = null,
                    scm = null,
                    licenses = setOf(apache),
                    funding = emptySet(),
                    tag = null,
                    targets = emptySet(),
                ),
            ),
            licenses = setOf(apache, mit),
        )
        rule.setContent {
            PixFoldNativeTestHost(
                settings = PixFoldSettings(
                    themeMode = ThemeMode.Dark,
                    accent = AccentChoice.Default,
                    pureBlack = false,
                ),
            ) {
                LicensesScreen(
                    onBack = {},
                    contentInsets = WindowInsets(0, 0, 0, 0),
                    librariesOverride = mockLibs,
                )
            }
        }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage(
            filePath = snapshotPath("licenses_page_dark"),
            roborazziOptions = roborazziOptions,
        )
    }

    @Test
    fun workspaceListDialog_dark() {
        val listings = listOf(
            WorkspaceListing(
                entry = WorkspaceEntry(
                    handle = WorkspaceHandle(
                        treeUri = "content://com.cyanix.pixfold.test/tree/comics",
                        displayName = "漫画书库工作区",
                    ),
                    pinned = true,
                ),
                granted = true,
            ),
            WorkspaceListing(
                entry = WorkspaceEntry(
                    handle = WorkspaceHandle(
                        treeUri = "content://com.cyanix.pixfold.test/tree/photos",
                        displayName = "旅行照片整理",
                    ),
                    pinned = false,
                ),
                granted = true,
            ),
            WorkspaceListing(
                entry = WorkspaceEntry(
                    handle = WorkspaceHandle(
                        treeUri = "content://com.cyanix.pixfold.test/tree/archive",
                        displayName = "旧版归档目录",
                    ),
                    pinned = false,
                ),
                granted = false,
            ),
        )
        rule.setContent {
            PixFoldNativeTestHost(
                settings = PixFoldSettings(
                    themeMode = ThemeMode.Dark,
                    accent = AccentChoice.Default,
                    pureBlack = false,
                ),
            ) {
                WorkspaceListDialog(
                    listings = listings,
                    currentTreeUri = "content://com.cyanix.pixfold.test/tree/comics",
                    onDismiss = {},
                    onOpen = {},
                    onRemove = {},
                    onTogglePin = {},
                    onMove = { _, _ -> },
                    onAdd = {},
                )
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_WORKSPACE_DIALOG).captureRoboImage(
            filePath = snapshotPath("workspace_list_dialog_dark"),
            roborazziOptions = roborazziOptions,
        )
    }

    private fun renderSettingsScreen(settings: PixFoldSettings) {
        rule.setContent {
            PixFoldNativeTestHost(settings = settings) {
                var current by remember { mutableStateOf(settings) }
                SettingsScreen(
                    settings = current,
                    onChange = { current = it },
                    onBack = {},
                    onOpenLicenses = {},
                    contentInsets = WindowInsets(0, 0, 0, 0),
                )
            }
        }
        rule.waitForIdle()
    }

    // ================= e) Key Dialog (PixFoldDialog / Undo Scope Dialog): Dark / PureBlack =================

    @Test
    fun undoScopeDialog_dark() {
        renderAndOpenUndoScopeDialog(
            PixFoldSettings(
                themeMode = ThemeMode.Dark,
                accent = AccentChoice.Default,
                pureBlack = false,
            ),
        )
        rule.onNodeWithTag(TAG_UNDO_SCOPE_DIALOG).captureRoboImage(
            filePath = snapshotPath("dialog_undo_scope_dark"),
            roborazziOptions = roborazziOptions,
        )
    }

    @Test
    fun undoScopeDialog_pureBlack() {
        renderAndOpenUndoScopeDialog(
            PixFoldSettings(
                themeMode = ThemeMode.Dark,
                accent = AccentChoice.Default,
                pureBlack = true,
            ),
        )
        rule.onNodeWithTag(TAG_UNDO_SCOPE_DIALOG).captureRoboImage(
            filePath = snapshotPath("dialog_undo_scope_pure_black"),
            roborazziOptions = roborazziOptions,
        )
    }

    private fun renderAndOpenUndoScopeDialog(settings: PixFoldSettings) {
        val op102 = MockDataB.library.volumes.first { it.id == "op-102" }
        val report = executePackagePlans(
            buildPackagePlans(listOf(op102), conflictPolicy = OutputConflictPolicy.Overwrite),
        )
        rule.setContent {
            PixFoldNativeTestHost(settings = settings) {
                ExecutionReportPage(
                    report = report,
                    undoMessage = null,
                    onUndoScope = {},
                    onDone = {},
                    contentInsets = WindowInsets(0, 0, 0, 0),
                )
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_REPORT_UNDO).performClick()
        rule.waitForIdle()
    }

    // ================= f) Workflow A / B / C & Wavy Progress (Slice U3) =================

    @Test
    fun sortPage_dark() {
        renderSortPageDark(expandRuleEditor = false)
        rule.onRoot().captureRoboImage(
            filePath = snapshotPath("sort_page_dark"),
            roborazziOptions = roborazziOptions,
        )
    }

    @OptIn(ExperimentalRoborazziApi::class)
    @Test
    fun sortPageExpanded_dark() {
        renderSortPageDark(expandRuleEditor = true)
        // 展开态现在是独立 Dialog 窗口(底部上滑面板):需截整屏才能拍到背景模糊+面板。
        captureScreenRoboImage(
            filePath = snapshotPath("sort_page_expanded_dark"),
            roborazziOptions = roborazziOptions,
        )
    }

    private fun renderSortPageDark(expandRuleEditor: Boolean) {
        rule.setContent {
            PixFoldNativeTestHost(
                settings = PixFoldSettings(
                    themeMode = ThemeMode.Dark,
                    accent = AccentChoice.Default,
                    pureBlack = false,
                ),
            ) {
                // 包一层模糊宿主：弹窗打开时背景才会虚化（与真实 PixFoldApp 一致）。
                val blur = remember { DialogBlurController() }
                DialogBlurHost(controller = blur) {
                    SortAndPreviewPage(
                        collections = MockData.workspaceA.collections,
                        contentInsets = WindowInsets(0, 0, 0, 0),
                        onNext = {},
                    )
                }
            }
        }
        rule.waitForIdle()
        if (expandRuleEditor) {
            rule.onNodeWithTag(TAG_RULE_SUMMARY_TOGGLE).performClick()
            rule.waitForIdle()
        }
    }

    @Test
    fun namingPage_dark() {
        renderNamingPageDark(expandEditor = false)
        rule.onRoot().captureRoboImage(
            filePath = snapshotPath("naming_page_dark"),
            roborazziOptions = roborazziOptions,
        )
    }

    @OptIn(ExperimentalRoborazziApi::class)
    @Test
    fun namingPage_expanded_dark() {
        renderNamingPageDark(expandEditor = true)
        // 展开态现在是独立 Dialog 窗口:需截整屏才能拍到背景模糊+面板。
        captureScreenRoboImage(
            filePath = snapshotPath("naming_page_expanded_dark"),
            roborazziOptions = roborazziOptions,
        )
    }

    private fun renderNamingPageDark(expandEditor: Boolean) {
        val collections = MockData.workspaceA.collections
        val trip = collections.first { it.id == "trip" }
        val order = pageOrderOf(trip.images)
        val initial = setOverride(
            NamingState(NamingScheme(rootDirName = trip.rootDirName)),
            trip.images.first().id,
            "旅行照片_封面.jpg",
        )
        rule.setContent {
            PixFoldNativeTestHost(
                settings = PixFoldSettings(
                    themeMode = ThemeMode.Dark,
                    accent = AccentChoice.Default,
                    pureBlack = false,
                ),
            ) {
                val blur = remember { DialogBlurController() }
                DialogBlurHost(controller = blur) {
                    NamingPage(
                        collection = trip,
                        order = order,
                        collections = collections,
                        initialState = initial,
                        contentInsets = WindowInsets(0, 0, 0, 0),
                        onBack = {},
                        onNext = {},
                    )
                }
            }
        }
        rule.waitForIdle()
        if (expandEditor) {
            rule.onNodeWithTag(TAG_SCHEME_TOGGLE).performClick()
            rule.waitForIdle()
        }
    }

    @Test
    fun libraryPage_dark() {
        val base = MockDataB.library
        val volumes = base.volumes.mapIndexed { idx, v ->
            if (idx == 0) v.copy(outputExists = true) else v
        }
        rule.setContent {
            PixFoldNativeTestHost(
                settings = PixFoldSettings(
                    themeMode = ThemeMode.Dark,
                    accent = AccentChoice.Default,
                    pureBlack = false,
                ),
            ) {
                var state by remember { mutableStateOf(libraryStateOf(base.rootPath, volumes)) }
                LibraryPage(
                    state = state,
                    onStateChange = { state = it },
                    contentInsets = WindowInsets(0, 0, 0, 0),
                    onNext = {},
                    onUpdateMeta = {},
                )
            }
        }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage(
            filePath = snapshotPath("library_page_dark"),
            roborazziOptions = roborazziOptions,
        )
    }

    @Test
    fun metadataPage_light() {
        val base = MockDataB.library
        val volumes = base.volumes.mapIndexed { idx, v ->
            if (idx == 0) v.copy(outputExists = true) else v
        }
        rule.setContent {
            PixFoldNativeTestHost(
                settings = PixFoldSettings(
                    themeMode = ThemeMode.Light,
                    accent = AccentChoice.Default,
                    pureBlack = false,
                ),
            ) {
                var state by remember { mutableStateOf(libraryStateOf(base.rootPath, volumes)) }
                MetadataPage(
                    libraryState = state,
                    onLibraryChange = { state = it },
                    contentInsets = WindowInsets(0, 0, 0, 0),
                    onBack = {},
                    onNext = {},
                    onUpdateMeta = {},
                )
            }
        }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage(
            filePath = snapshotPath("metadata_page_light"),
            roborazziOptions = roborazziOptions,
        )
    }

    @Test
    fun packPreview_dark() {
        val base = MockDataB.library
        rule.setContent {
            PixFoldNativeTestHost(
                settings = PixFoldSettings(
                    themeMode = ThemeMode.Dark,
                    accent = AccentChoice.Default,
                    pureBlack = false,
                ),
            ) {
                var state by remember { mutableStateOf(libraryStateOf(base.rootPath, base.volumes)) }
                PackPreviewPage(
                    libraryState = state,
                    onLibraryChange = { state = it },
                    contentInsets = WindowInsets(0, 0, 0, 0),
                    showPlanSection = true,
                    onBack = {},
                )
            }
        }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage(
            filePath = snapshotPath("pack_preview_dark"),
            roborazziOptions = roborazziOptions,
        )
    }

    @Test
    fun packProgressDialog_dark() {
        rule.setContent {
            PixFoldNativeTestHost(
                settings = PixFoldSettings(
                    themeMode = ThemeMode.Dark,
                    accent = AccentChoice.Default,
                    pureBlack = false,
                ),
            ) {
                PackProgressDialog(
                    progress = TaskProgress(total = 4, done = 1, failed = 0, skipped = 0),
                    pageDone = 62,
                    pageTotal = 100,
                    volumeLabel = "[Cior (Ken-1)] 彼女がボクの知らないところで",
                    onCancel = {},
                )
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_PACK_PROGRESS_DIALOG).captureRoboImage(
            filePath = snapshotPath("pack_progress_dialog_dark"),
            roborazziOptions = roborazziOptions,
        )
    }

    @Test
    fun cbzUpdateProgressDialog_dark() {
        rule.setContent {
            PixFoldNativeTestHost(
                settings = PixFoldSettings(
                    themeMode = ThemeMode.Dark,
                    accent = AccentChoice.Default,
                    pureBlack = false,
                ),
            ) {
                CbzUpdateProgressDialog(
                    done = 18,
                    total = 42,
                    cancelling = false,
                    volumeName = "[Cior (Ken-1)] 彼女がボクの知らないところで 第01卷.cbz",
                    onCancel = {},
                )
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_UPDATE_PROGRESS_DIALOG).captureRoboImage(
            filePath = snapshotPath("cbz_update_progress_dark"),
            roborazziOptions = roborazziOptions,
        )
    }

    // ================= g) Plan, Execution Report & ImagePreview Floating Toolbar (Slice U4) =================

    @Test
    fun renamePlan_dark() {
        val misc = MockData.workspaceA.collections.filter { it.id == "misc" }
        val naming = NamingState(NamingScheme(rootDirName = "杂图"))
            .let { setOverride(it, "misc-2", "dup.jpg") }
            .let { setOverride(it, "misc-3", "dup.jpg") }
        rule.setContent {
            PixFoldNativeTestHost(
                settings = PixFoldSettings(
                    themeMode = ThemeMode.Dark,
                    accent = AccentChoice.Default,
                    pureBlack = false,
                ),
            ) {
                RenamePlanPage(
                    collections = misc,
                    orders = emptyMap(),
                    namingState = naming,
                    cleanEmptyDirs = false,
                    onCleanEmptyDirsChange = {},
                    flow = ConfirmFlowState(),
                    onStartConfirm = {},
                    onConfirmStep = {},
                    onCancelConfirm = {},
                    onExecute = {},
                    contentInsets = WindowInsets(0, 0, 0, 0),
                    onBack = {},
                )
            }
        }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage(
            filePath = snapshotPath("rename_plan_dark"),
            roborazziOptions = roborazziOptions,
        )
    }

    @Test
    fun executionReport_dark() {
        val library = MockDataB.library
        val aot1 = library.volumes.first { it.id == "aot-1" }
        val op102 = library.volumes.first { it.id == "op-102" }
        val noPages = aot1.copy(pageOrder = aot1.pageOrder.copy(order = emptyList()))
        val report = executePackagePlans(
            buildPackagePlans(
                listOf(library.volumes[1], op102, noPages),
                conflictPolicy = OutputConflictPolicy.Skip,
            ),
        )
        rule.setContent {
            PixFoldNativeTestHost(
                settings = PixFoldSettings(
                    themeMode = ThemeMode.Dark,
                    accent = AccentChoice.Default,
                    pureBlack = false,
                ),
            ) {
                ExecutionReportPage(
                    report = report,
                    undoMessage = null,
                    onUndoScope = {},
                    onDone = {},
                    contentInsets = WindowInsets(0, 0, 0, 0),
                )
            }
        }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage(
            filePath = snapshotPath("execution_report_dark"),
            roborazziOptions = roborazziOptions,
        )
    }

    @Test
    fun imagePreview_dark() {
        val images = MockData.workspaceA.collections.first().images.take(5)
        rule.setContent {
            PixFoldNativeTestHost(
                settings = PixFoldSettings(
                    themeMode = ThemeMode.Dark,
                    accent = AccentChoice.Default,
                    pureBlack = false,
                ),
            ) {
                ImagePreview(
                    items = images,
                    initialIndex = 1,
                    onClose = {},
                    rename = PreviewRename(
                        overrides = emptyMap(),
                        finalNameOf = { it.fileName },
                        onRename = { _, _ -> },
                    ),
                )
            }
        }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage(
            filePath = snapshotPath("image_preview_dark"),
            roborazziOptions = roborazziOptions,
        )
    }

    private companion object {
        const val TAG_CHIP_ROW = "snapshot-chip-row"
        const val TAG_CHIP_ALL = "snapshot-chip-all"
        const val TAG_TOP_ROW = "snapshot-two-level-top"
        const val TAG_TOP_ALL = "snapshot-two-level-top-all"
        const val TAG_CHILD_ROW = "snapshot-two-level-child"
        const val TAG_CHILD_ALL = "snapshot-two-level-child-all"
    }
}
