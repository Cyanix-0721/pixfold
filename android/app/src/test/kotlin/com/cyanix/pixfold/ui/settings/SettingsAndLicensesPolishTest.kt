package com.cyanix.pixfold.ui.settings

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.test.captureToImage
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import com.cyanix.pixfold.R
import com.cyanix.pixfold.TestText
import com.cyanix.pixfold.domain.settings.AccentChoice
import com.cyanix.pixfold.domain.settings.ColorSpecVersion
import com.cyanix.pixfold.domain.settings.ColorStyle
import com.cyanix.pixfold.domain.settings.PixFoldSettings
import com.cyanix.pixfold.domain.settings.ThemeMode
import com.cyanix.pixfold.ui.PixFoldNativeTestHost
import com.cyanix.pixfold.ui.PixFoldUiTestDefaults
import com.cyanix.pixfold.ui.assertAccessibleTargets
import com.cyanix.pixfold.ui.assertAllNodesFitViewport
import com.cyanix.pixfold.ui.theme.supportedColorStyles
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
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Round 2 D4a M3E 打磨专项守卫（设置页 + 开源许可页，`@GraphicsMode(NATIVE)`）。
 *
 * 覆盖四项交付：
 * 1. `settings_pure_black_desc` 在 `361dp @ 1.0x` 中文下严格单行、无孤字折行；`TAG_SETTINGS_LICENSES` 带副标题与「关于」区节奏一致；
 * 2. `TAG_SETTINGS_COLOR_STYLE` 行尾展示实时三色调色板预览；下拉菜单选中项尾部展示 `18dp` 对勾图标；
 * 3. `LicensesScreen` 静态页头行配 `38dp` 圆形图标徽章、第三方区标题旁展示计数胶囊、第三方行版本号包裹胶囊；
 * 4. 设置页与开源许可页在 `361dp @ 1.0x / 1.3x` 中英双语下均通过视口与无障碍触控校验。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = PixFoldUiTestDefaults.QUALIFIER_ZH_PHONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SettingsAndLicensesPolishTest {

    @get:Rule
    val rule = createComposeRule()

    private fun sampleLibraries(): Libs {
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
        val libs = listOf(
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
                uniqueId = "org.example:no-version-lib",
                artifactVersion = null,
                name = "Versionless Utility",
                description = null,
                website = null,
                developers = emptyList(),
                organization = null,
                scm = null,
                licenses = setOf(mit),
                funding = emptySet(),
                tag = null,
                targets = emptySet(),
            ),
        )
        return Libs(libraries = libs, licenses = setOf(apache, mit))
    }

    // ================= 1. settings_pure_black_desc 单行无孤字 + 开源许可副标题 =================

    @Test
    fun `settingsScreen pure black description renders on a single line at 361dp in zh-rCN`() {
        rule.setContent {
            PixFoldNativeTestHost(
                settings = PixFoldSettings(
                    themeMode = ThemeMode.Light,
                    accent = AccentChoice.Default,
                ),
                fontScale = 1.0f,
            ) {
                SettingsScreen(
                    settings = PixFoldSettings(
                        themeMode = ThemeMode.Light,
                        accent = AccentChoice.Default,
                    ),
                    onChange = {},
                    onBack = {},
                    onOpenLicenses = {},
                    contentInsets = WindowInsets(0, 0, 0, 0),
                )
            }
        }
        rule.waitForIdle()

        rule.onNodeWithTag(TAG_SETTINGS_PURE_BLACK).performScrollTo()
        rule.waitForIdle()

        val descText = TestText.of(R.string.settings_pure_black_desc)
        val descNode = rule.onNodeWithText(descText, useUnmergedTree = true)
        descNode.assertIsDisplayed()

        val layouts = mutableListOf<TextLayoutResult>()
        val _ = descNode.fetchSemanticsNode()
            .config[SemanticsActions.GetTextLayoutResult]
            .action
            ?.invoke(layouts)
        val layout = layouts.firstOrNull()
        assertTrue(layout != null, "应能读取 settings_pure_black_desc 的 TextLayoutResult")
        assertEquals(
            1,
            layout.lineCount,
            "361dp @ 1.0x 中文下 settings_pure_black_desc 应保持单行、无孤字折行（实际 lineCount=${layout.lineCount}, text=\"$descText\"）",
        )

        assertAllNodesFitViewport(rule)
        assertAccessibleTargets(rule)
    }

    @Test
    fun `settingsScreen ignore cutout description stays single line at 361dp in zh`() {
        rule.setContent {
            PixFoldNativeTestHost(
                settings = PixFoldSettings(
                    themeMode = ThemeMode.Light,
                    accent = AccentChoice.Default,
                ),
                fontScale = 1.0f,
            ) {
                SettingsScreen(
                    settings = PixFoldSettings(
                        themeMode = ThemeMode.Light,
                        accent = AccentChoice.Default,
                    ),
                    onChange = {},
                    onBack = {},
                    onOpenLicenses = {},
                    contentInsets = WindowInsets(0, 0, 0, 0),
                )
            }
        }
        rule.waitForIdle()

        rule.onNodeWithTag(TAG_SETTINGS_IGNORE_CUTOUT).performScrollTo()
        rule.waitForIdle()

        val descText = TestText.of(R.string.settings_ignore_cutout_desc)
        val descNode = rule.onNodeWithText(descText, useUnmergedTree = true)
        descNode.assertIsDisplayed()

        val layouts = mutableListOf<TextLayoutResult>()
        val _ = descNode.fetchSemanticsNode()
            .config[SemanticsActions.GetTextLayoutResult]
            .action
            ?.invoke(layouts)
        val layout = layouts.firstOrNull()
        assertTrue(layout != null, "应能读取 settings_ignore_cutout_desc 的 TextLayoutResult")
        assertEquals(
            1,
            layout.lineCount,
            "361dp @ 1.0x 中文下 settings_ignore_cutout_desc 应保持单行（实际 lineCount=${layout.lineCount}, text=\"$descText\"）",
        )

        assertAllNodesFitViewport(rule)
        assertAccessibleTargets(rule)
    }

    @Test
    @Config(sdk = [36], qualifiers = PixFoldUiTestDefaults.QUALIFIER_EN_PHONE)
    fun `settingsScreen pure black description wraps cleanly without orphan word at 361dp in en`() {
        rule.setContent {
            PixFoldNativeTestHost(
                settings = PixFoldSettings(
                    themeMode = ThemeMode.Light,
                    accent = AccentChoice.Default,
                ),
                fontScale = 1.0f,
            ) {
                SettingsScreen(
                    settings = PixFoldSettings(
                        themeMode = ThemeMode.Light,
                        accent = AccentChoice.Default,
                    ),
                    onChange = {},
                    onBack = {},
                    onOpenLicenses = {},
                    contentInsets = WindowInsets(0, 0, 0, 0),
                )
            }
        }
        rule.waitForIdle()

        rule.onNodeWithTag(TAG_SETTINGS_PURE_BLACK).performScrollTo()
        rule.waitForIdle()

        val descText = TestText.of(R.string.settings_pure_black_desc)
        val descNode = rule.onNodeWithText(descText, useUnmergedTree = true)
        descNode.assertIsDisplayed()

        val layouts = mutableListOf<TextLayoutResult>()
        val _ = descNode.fetchSemanticsNode()
            .config[SemanticsActions.GetTextLayoutResult]
            .action
            ?.invoke(layouts)
        val layout = layouts.firstOrNull()
        assertTrue(layout != null, "应能读取英文 settings_pure_black_desc 的 TextLayoutResult")
        assertTrue(
            layout.lineCount <= 2,
            "361dp @ 1.0x 英文下 settings_pure_black_desc 不应超过 2 行，实测 lineCount=${layout.lineCount}",
        )
        if (layout.lineCount > 1) {
            val lastLine = descText.substring(
                layout.getLineStart(layout.lineCount - 1),
                layout.getLineEnd(layout.lineCount - 1),
            ).trim()
            assertTrue(
                lastLine.contains(" "),
                "英文 settings_pure_black_desc 末行不应出现孤立单词，实测 lastLine=\"$lastLine\"",
            )
        }
        assertAllNodesFitViewport(rule)
        assertAccessibleTargets(rule)
    }

    @Test
    fun `settingsScreen licenses row shows subtitle for uniform about section rhythm`() {
        rule.setContent {
            PixFoldNativeTestHost {
                SettingsScreen(
                    settings = PixFoldSettings(),
                    onChange = {},
                    onBack = {},
                    onOpenLicenses = {},
                    contentInsets = WindowInsets(0, 0, 0, 0),
                )
            }
        }
        rule.waitForIdle()

        val licensesNode = rule.onNodeWithTag(TAG_SETTINGS_LICENSES)
        licensesNode.performScrollTo()
        rule.waitForIdle()
        licensesNode.assertIsDisplayed()

        val texts = licensesNode.fetchSemanticsNode()
            .config[SemanticsProperties.Text]
            .map { it.text }
            .filter { it.isNotBlank() }
        val expectedDesc = TestText.of(R.string.settings_licenses_desc)
        assertTrue(
            texts.size >= 2,
            "「关于」区开源许可行应具备主标题 + 副标题双行节奏，实测 texts=$texts",
        )
        assertTrue(
            texts.contains(expectedDesc),
            "开源许可行应展示副标题「$expectedDesc」，实测 texts=$texts",
        )
    }

    @Test
    @Config(sdk = [36], qualifiers = PixFoldUiTestDefaults.QUALIFIER_EN_PHONE)
    fun `settingsScreen licenses row shows English subtitle`() {
        rule.setContent {
            PixFoldNativeTestHost {
                SettingsScreen(
                    settings = PixFoldSettings(),
                    onChange = {},
                    onBack = {},
                    onOpenLicenses = {},
                    contentInsets = WindowInsets(0, 0, 0, 0),
                )
            }
        }
        rule.waitForIdle()

        val licensesNode = rule.onNodeWithTag(TAG_SETTINGS_LICENSES)
        licensesNode.performScrollTo()
        rule.waitForIdle()
        licensesNode.assertIsDisplayed()

        val expectedDesc = TestText.of(R.string.settings_licenses_desc)
        val texts = licensesNode.fetchSemanticsNode()
            .config[SemanticsProperties.Text]
            .map { it.text }
        assertTrue(
            texts.contains(expectedDesc),
            "English licenses row should display subtitle \"$expectedDesc\", actual=$texts",
        )
    }

    // ================= 2. ColorStyle 实时三色预览 + 下拉选中项尾部对勾 =================

    @Test
    fun `settingsScreen color style row shows live swatch and choice menu marks selected option with check`() {
        var latest = PixFoldSettings(
            themeMode = ThemeMode.Dark,
            accent = AccentChoice.Default,
            colorStyle = ColorStyle.TonalSpot,
            colorSpec = ColorSpecVersion.V2025,
        )
        rule.setContent {
            var current by remember { mutableStateOf(latest) }
            PixFoldNativeTestHost(settings = current) {
                SettingsScreen(
                    settings = current,
                    onChange = { current = it; latest = it },
                    onBack = {},
                    onOpenLicenses = {},
                    contentInsets = WindowInsets(0, 0, 0, 0),
                )
            }
        }
        rule.waitForIdle()

        rule.onNodeWithTag(TAG_SETTINGS_COLOR_STYLE).performScrollTo()
        rule.waitForIdle()

        val styleSwatch = rule.onNodeWithTag(TAG_SETTINGS_COLOR_STYLE_SWATCH, useUnmergedTree = true)
        styleSwatch.assertIsDisplayed()
        val swatchBounds = styleSwatch.getUnclippedBoundsInRoot()
        assertTrue(
            (swatchBounds.right - swatchBounds.left).value >= 34f,
            "三色圆点预览宽度应 >= 34dp（3×10dp + 2×4dp），实测 ${(swatchBounds.right - swatchBounds.left).value}dp",
        )

        // 打开色彩风格下拉菜单，校验默认选中项（index = 0）尾部带 18dp 对勾
        rule.onNodeWithTag(TAG_SETTINGS_COLOR_STYLE).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_CHOICE_DIALOG).assertExists()

        val checks = rule.onAllNodesWithTag(TAG_CHOICE_SELECTED_CHECK, useUnmergedTree = true)
            .fetchSemanticsNodes()
        assertEquals(1, checks.size, "展开的选择菜单中应恰好只有 1 个选中项带尾部对勾图标")

        val selectedOptionTag = choiceOptionTag("$TAG_SETTINGS_COLOR_STYLE-0")
        val checkNode = rule.onNode(
            hasTestTag(TAG_CHOICE_SELECTED_CHECK) and hasAnyAncestor(hasTestTag(selectedOptionTag)),
            useUnmergedTree = true,
        )
        checkNode.assertIsDisplayed()
        val checkBounds = checkNode.getUnclippedBoundsInRoot()
        assertEquals(18f, (checkBounds.right - checkBounds.left).value, 0.5f)
        assertEquals(18f, (checkBounds.bottom - checkBounds.top).value, 0.5f)

        val optionTextBounds = rule.onNode(
            hasText(TestText.of(R.string.style_tonal_spot)) and hasAnyAncestor(hasTestTag(selectedOptionTag)),
            useUnmergedTree = true,
        ).getUnclippedBoundsInRoot()
        assertTrue(
            checkBounds.left >= optionTextBounds.right - 0.5.dp,
            "选中对勾图标应位于选项文本右侧（check.left=${checkBounds.left}, text.right=${optionTextBounds.right}）",
        )

        assertAllNodesFitViewport(rule)
        assertAccessibleTargets(rule)

        // 切到 Expressive 再展开，对勾应跟随迁移到 Expressive（V2025 下 index = 2）
        val expressiveIndex = ColorSpecVersion.V2025.supportedColorStyles().indexOf(ColorStyle.Expressive)
        rule.onNodeWithTag(choiceOptionTag("$TAG_SETTINGS_COLOR_STYLE-$expressiveIndex")).performClick()
        rule.waitForIdle()
        assertEquals(ColorStyle.Expressive, latest.colorStyle)

        rule.onNodeWithTag(TAG_SETTINGS_COLOR_STYLE).performClick()
        rule.waitForIdle()
        val expressiveOptionTag = choiceOptionTag("$TAG_SETTINGS_COLOR_STYLE-$expressiveIndex")
        rule.onNode(
            hasTestTag(TAG_CHOICE_SELECTED_CHECK) and hasAnyAncestor(hasTestTag(expressiveOptionTag)),
            useUnmergedTree = true,
        ).assertIsDisplayed()
        assertAllNodesFitViewport(rule)
        assertAccessibleTargets(rule)

        // 关闭色彩风格菜单后再测试无前置预览项的语言菜单，同样尾部展示 18dp 对勾
        rule.onNodeWithTag(choiceOptionTag("$TAG_SETTINGS_COLOR_STYLE-$expressiveIndex")).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_SETTINGS_LANGUAGE).performScrollTo()
        rule.onNodeWithTag(TAG_SETTINGS_LANGUAGE).performClick()
        rule.waitForIdle()
        val langSelectedTag = choiceOptionTag("$TAG_SETTINGS_LANGUAGE-0")
        rule.onNode(
            hasTestTag(TAG_CHOICE_SELECTED_CHECK) and hasAnyAncestor(hasTestTag(langSelectedTag)),
            useUnmergedTree = true,
        ).assertIsDisplayed()
        assertAllNodesFitViewport(rule)
        assertAccessibleTargets(rule)
    }

    // ================= 3. LicensesScreen 38dp 图标徽章 + 第三方计数胶囊 + 版本号胶囊 =================

    @Test
    fun `licensesScreen renders 38dp header icon badges, third-party count pill, and version pills`() {
        val sampleLibs = sampleLibraries()
        rule.setContent {
            PixFoldNativeTestHost(
                settings = PixFoldSettings(
                    themeMode = ThemeMode.Dark,
                    accent = AccentChoice.Default,
                    pureBlack = true,
                ),
            ) {
                LicensesScreen(
                    onBack = {},
                    contentInsets = WindowInsets(0, 0, 0, 0),
                    librariesOverride = sampleLibs,
                )
            }
        }
        rule.waitForIdle()

        listOf(
            TAG_LICENSES_OWN_ICON,
            TAG_LICENSES_CORRECTION_ICON,
            TAG_LICENSES_ICONS_ICON,
        ).forEach { iconTag ->
            val iconNode = rule.onNodeWithTag(iconTag, useUnmergedTree = true)
            iconNode.assertIsDisplayed()
            val bounds = iconNode.getUnclippedBoundsInRoot()
            assertEquals(38f, (bounds.right - bounds.left).value, 0.5f, "$iconTag 宽度应为 38dp")
            assertEquals(38f, (bounds.bottom - bounds.top).value, 0.5f, "$iconTag 高度应为 38dp")
        }

        val expectedCountText = TestText.plural(R.plurals.licenses_third_party_count, 3, 3)
        rule.onNodeWithTag(TAG_LICENSES_THIRD_PARTY_COUNT, useUnmergedTree = true).assertIsDisplayed()
        rule.onNode(
            hasText(expectedCountText) and hasAnyAncestor(hasTestTag(TAG_LICENSES_THIRD_PARTY_COUNT)),
            useUnmergedTree = true,
        ).assertIsDisplayed()

        rule.onNodeWithTag(TAG_LICENSES_LIST).performScrollToNode(hasText("Compose Material 3"))
        rule.waitForIdle()
        val versionPill = rule.onNode(
            hasTestTag(TAG_LICENSES_VERSION_PILL) and hasAnyDescendant(hasText("1.5.0-rc01")),
            useUnmergedTree = true,
        )
        val versionText = rule.onNode(
            hasText("1.5.0-rc01") and hasAnyAncestor(hasTestTag(TAG_LICENSES_VERSION_PILL)),
            useUnmergedTree = true,
        )
        versionPill.assertIsDisplayed()
        versionText.assertIsDisplayed()
        val pillBounds = versionPill.getUnclippedBoundsInRoot()
        val textBounds = versionText.getUnclippedBoundsInRoot()
        val horizontalPaddingDp = (pillBounds.right - pillBounds.left).value - (textBounds.right - textBounds.left).value
        assertTrue(
            horizontalPaddingDp >= 15f,
            "版本号胶囊应具备左右各 8dp 内边距（总计约 16dp），实测 ${horizontalPaddingDp}dp",
        )
        val verticalPaddingDp = (pillBounds.bottom - pillBounds.top).value - (textBounds.bottom - textBounds.top).value
        assertTrue(
            verticalPaddingDp >= 3.5f,
            "版本号胶囊应具备上下各 2dp 内边距（总计约 4dp），实测 ${verticalPaddingDp}dp",
        )

        assertAllNodesFitViewport(rule)
        assertAccessibleTargets(rule)
    }

    @Test
    fun `licensesScreen hides third-party count pill when no libraries are loaded`() {
        rule.setContent {
            PixFoldNativeTestHost {
                LicensesScreen(
                    onBack = {},
                    contentInsets = WindowInsets(0, 0, 0, 0),
                    librariesOverride = Libs(libraries = emptyList(), licenses = emptySet()),
                )
            }
        }
        rule.waitForIdle()

        rule.onNodeWithTag(TAG_LICENSES_THIRD_PARTY_COUNT, useUnmergedTree = true).assertDoesNotExist()
        assertAllNodesFitViewport(rule)
        assertAccessibleTargets(rule)
    }

    @Test
    fun `licensesScreen shows real aboutlibraries count pill and fits 361dp once loaded`() {
        rule.setContent {
            PixFoldNativeTestHost(
                settings = PixFoldSettings(
                    themeMode = ThemeMode.Light,
                    accent = AccentChoice.Default,
                ),
            ) {
                LicensesScreen(
                    onBack = {},
                    contentInsets = WindowInsets(0, 0, 0, 0),
                )
            }
        }
        rule.waitForIdle()
        rule.waitUntil(timeoutMillis = 5_000L) {
            val info = rule.onNodeWithTag(TAG_LICENSES_LIST)
                .fetchSemanticsNode()
                .config
                .getOrNull(SemanticsProperties.CollectionInfo)
            (info?.rowCount ?: 0) > 1
        }
        rule.onNodeWithTag(TAG_LICENSES_THIRD_PARTY_COUNT, useUnmergedTree = true).assertIsDisplayed()
        assertAllNodesFitViewport(rule)
        assertAccessibleTargets(rule)
    }

    // ================= 4. 361dp @ 1.3f 中英双语全页与展开态视口/无障碍守卫 =================

    @Test
    fun `settingsScreen fits 361dp at 1_3x with open menu and licenses subtitle in zh-rCN`() {
        verifySettingsAtLargeFont()
    }

    @Test
    @Config(sdk = [36], qualifiers = PixFoldUiTestDefaults.QUALIFIER_EN_PHONE)
    fun `settingsScreen fits 361dp at 1_3x with open menu and licenses subtitle in en`() {
        verifySettingsAtLargeFont()
    }

    private fun verifySettingsAtLargeFont() {
        val initial = PixFoldSettings(
            themeMode = ThemeMode.Dark,
            accent = AccentChoice.Default,
            colorStyle = ColorStyle.Expressive,
            colorSpec = ColorSpecVersion.V2025,
            pureBlack = true,
        )
        rule.setContent {
            var current by remember { mutableStateOf(initial) }
            PixFoldNativeTestHost(settings = current, fontScale = 1.3f) {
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
        assertAllNodesFitViewport(rule)
        assertAccessibleTargets(rule)

        rule.onNodeWithTag(TAG_SETTINGS_COLOR_STYLE).performScrollTo()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_SETTINGS_COLOR_STYLE_SWATCH, useUnmergedTree = true).assertIsDisplayed()

        // 打开含最长选项文本的色彩标准菜单，校验 1.3x 字号下带对勾不溢出 361dp
        rule.onNodeWithTag(TAG_SETTINGS_COLOR_SPEC).performScrollTo()
        rule.onNodeWithTag(TAG_SETTINGS_COLOR_SPEC).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_CHOICE_DIALOG).assertExists()
        assertAllNodesFitViewport(rule)
        assertAccessibleTargets(rule)

        // 关闭菜单并滚到底部检验「关于」与开源许可副标题
        rule.onNodeWithTag(choiceOptionTag("$TAG_SETTINGS_COLOR_SPEC-1")).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_SETTINGS_LICENSES).performScrollTo()
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_SETTINGS_LICENSES).assertIsDisplayed()
        assertAllNodesFitViewport(rule)
        assertAccessibleTargets(rule)
    }

    @Test
    fun `licensesScreen fits 361dp at 1_3x with accessible targets in zh-rCN`() {
        verifyLicensesAtLargeFont()
    }

    @Test
    @Config(sdk = [36], qualifiers = PixFoldUiTestDefaults.QUALIFIER_EN_PHONE)
    fun `licensesScreen fits 361dp at 1_3x with accessible targets in en`() {
        verifyLicensesAtLargeFont()
    }

    private fun verifyLicensesAtLargeFont() {
        val sampleLibs = sampleLibraries()
        rule.setContent {
            PixFoldNativeTestHost(
                settings = PixFoldSettings(
                    themeMode = ThemeMode.Dark,
                    accent = AccentChoice.Default,
                    pureBlack = true,
                ),
                fontScale = 1.3f,
            ) {
                LicensesScreen(
                    onBack = {},
                    contentInsets = WindowInsets(0, 0, 0, 0),
                    librariesOverride = sampleLibs,
                )
            }
        }
        rule.waitForIdle()

        rule.onNodeWithTag(TAG_LICENSES_THIRD_PARTY_COUNT, useUnmergedTree = true).assertIsDisplayed()
        assertAllNodesFitViewport(rule)
        assertAccessibleTargets(rule)

        rule.onNodeWithTag(TAG_LICENSES_LIST).performScrollToNode(hasText("Material Color Utilities"))
        rule.waitForIdle()
        rule.onNodeWithText("Material Color Utilities").assertIsDisplayed()
        assertAllNodesFitViewport(rule)
        assertAccessibleTargets(rule)
    }

    // ================= 5. r21 PaletteDotsPreview 选中描边与禁用态置灰 =================

    @Test
    fun `selected choice menu option outlines palette dots with 1dp onPrimaryFixed border`() {
        val settings = PixFoldSettings(
            themeMode = ThemeMode.Dark,
            accent = AccentChoice.Pink,
            colorStyle = ColorStyle.TonalSpot,
            colorSpec = ColorSpecVersion.V2025,
            pureBlack = true,
        )
        rule.setContent {
            PixFoldNativeTestHost(settings = settings) {
                SettingsScreen(
                    settings = settings,
                    onChange = {},
                    onBack = {},
                    onOpenLicenses = {},
                    contentInsets = WindowInsets(0, 0, 0, 0),
                )
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_SETTINGS_COLOR_STYLE).performScrollTo()
        rule.onNodeWithTag(TAG_SETTINGS_COLOR_STYLE).performClick()
        rule.waitForIdle()

        val selectedBitmap = rule
            .onNodeWithTag(choiceOptionTag("$TAG_SETTINGS_COLOR_STYLE-0"))
            .captureToImage()
            .asAndroidBitmap()

        // 仅采样选中胶囊左侧三色圆点所在中心带（避开圆角外背景与右侧文字/对勾）。
        val xStart = (selectedBitmap.width * 0.04f).toInt()
        val xEnd = (selectedBitmap.width * 0.30f).toInt()
        val yStart = (selectedBitmap.height * 0.25f).toInt()
        val yEnd = (selectedBitmap.height * 0.75f).toInt()
        var darkRingPixels = 0
        for (y in yStart until yEnd) {
            for (x in xStart until xEnd) {
                if (Color(selectedBitmap.getPixel(x, y)).luminance() < 0.45f) {
                    darkRingPixels++
                }
            }
        }
        assertTrue(
            darkRingPixels >= 100,
            "选中胶囊内三色圆点应渲染 1dp 深色描边环（luminance < 0.45f），实测仅 $darkRingPixels px",
        )
    }

    @Test
    fun `spec 2026 cmf disabled color style row dims trailing palette dots to 0_38 alpha`() {
        var current by mutableStateOf(
            PixFoldSettings(
                themeMode = ThemeMode.Dark,
                accent = AccentChoice.Pink,
                colorStyle = ColorStyle.TonalSpot,
                colorSpec = ColorSpecVersion.V2025,
                pureBlack = true,
            ),
        )
        rule.setContent {
            PixFoldNativeTestHost(settings = current) {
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
        rule.onNodeWithTag(TAG_SETTINGS_COLOR_STYLE).performScrollTo()
        rule.waitForIdle()

        val enabledPeakLum = maxLuminance(
            rule.onNodeWithTag(TAG_SETTINGS_COLOR_STYLE_SWATCH, useUnmergedTree = true)
                .captureToImage()
                .asAndroidBitmap(),
        )

        current = current.copy(colorSpec = ColorSpecVersion.V2026, colorStyle = ColorStyle.Cmf)
        rule.waitForIdle()
        val disabledPeakLum = maxLuminance(
            rule.onNodeWithTag(TAG_SETTINGS_COLOR_STYLE_SWATCH, useUnmergedTree = true)
                .captureToImage()
                .asAndroidBitmap(),
        )

        assertTrue(
            enabledPeakLum >= 0.55f,
            "启用态三色圆点应保持高亮（期望 >= 0.55f，实测 $enabledPeakLum）",
        )
        assertTrue(
            disabledPeakLum <= 0.35f,
            "禁用态（SPEC_2026 + CMF）三色圆点应降至 0.38f 透明度（期望 <= 0.35f，实测 $disabledPeakLum）",
        )
        assertTrue(
            disabledPeakLum < enabledPeakLum * 0.45f,
            "禁用态亮度应显著低于启用态（enabled=$enabledPeakLum, disabled=$disabledPeakLum）",
        )
    }

    private fun maxLuminance(bitmap: android.graphics.Bitmap): Float {
        var maxLum = 0f
        for (y in 0 until bitmap.height) {
            for (x in 0 until bitmap.width) {
                val lum = Color(bitmap.getPixel(x, y)).luminance()
                if (lum > maxLum) maxLum = lum
            }
        }
        return maxLum
    }
}
