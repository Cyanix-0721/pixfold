package com.cyanix.pixfold.ui.bench

import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.cyanix.pixfold.R
import com.cyanix.pixfold.domain.model.SourceItem
import com.cyanix.pixfold.domain.settings.AccentChoice
import com.cyanix.pixfold.domain.settings.PixFoldSettings
import com.cyanix.pixfold.domain.settings.ThemeMode
import com.cyanix.pixfold.ui.PixFoldNativeTestHost
import com.cyanix.pixfold.ui.PixFoldUiTestDefaults
import com.cyanix.pixfold.ui.assertAccessibleTargets
import com.cyanix.pixfold.ui.assertAllNodesFitViewport
import com.cyanix.pixfold.ui.components.TAG_ITEM_THUMB
import com.cyanix.pixfold.ui.components.pixFoldSharedBounds
import com.cyanix.pixfold.ui.components.pixFoldSharedElement
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = PixFoldUiTestDefaults.QUALIFIER_ZH_PHONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BookplateTokensTest {

    @get:Rule
    val rule = createComposeRule()

    private val pureBlackSettings = PixFoldSettings(
        themeMode = ThemeMode.Dark,
        accent = AccentChoice.Default,
        pureBlack = true,
    )

    private val sampleItem = SourceItem(
        id = "img-1",
        collectionId = "col-1",
        dir = "series",
        baseName = "001",
        ext = "jpg",
        sizeBytes = 204_800L,
        modifiedEpochMillis = 1_700_000_000_000L,
        createdEpochMillis = null,
        seed = 7,
        uri = null,
    )

    @Test
    fun truncateMiddle_preserves_head_and_tail_and_handles_edge_cases() {
        assertEquals("短标题", truncateMiddle("短标题", maxChars = 10))
        assertEquals("abcdefghij", truncateMiddle("abcdefghij", maxChars = 10))
        assertEquals("abcdef", truncateMiddle("abcdef", maxChars = 1))

        val truncated = truncateMiddle("ようこそシャイニーソープ283", maxChars = 11)
        assertEquals(11, truncated.length)
        assertTrue(truncated.startsWith("ようこそシ"))
        assertTrue(truncated.contains('…'))
        assertTrue(truncated.endsWith("ープ283"))
    }

    @Test
    fun truncateMiddleVisual_handles_cjk_mixed_and_ascii_with_single_ellipsis() {
        assertEquals("download-2024", truncateMiddleVisual("download-2024", maxVisualUnits = 94))
        val cjk = truncateMiddleVisual("お気に入りのスケッチ集", maxVisualUnits = 94)
        assertEquals(1, cjk.count { it == '…' })
        assertTrue(cjk.startsWith("お気"))
        assertTrue(cjk.endsWith("ッチ集") || cjk.endsWith("チ集"))
        val mixed = truncateMiddleVisual("[青水庵] 海辺の記録 番外", maxVisualUnits = 94)
        assertEquals(1, mixed.count { it == '…' })
        assertTrue(mixed.startsWith("[青水庵"))
        assertTrue(mixed.endsWith("番外"))
    }

    @OptIn(ExperimentalSharedTransitionApi::class)
    @Test
    fun sharedElementModifiers_do_not_throw_without_nav_host_scope() {
        rule.setContent {
            PixFoldNativeTestHost(settings = pureBlackSettings) {
                SharedTransitionLayout {
                    Column {
                        Box(Modifier.pixFoldSharedElement(this@SharedTransitionLayout, "k1")) {
                            Text("shared-element-ok")
                        }
                        Box(Modifier.pixFoldSharedBounds(this@SharedTransitionLayout, "k2")) {
                            Text("shared-bounds-ok")
                        }
                    }
                }
            }
        }
        rule.onNodeWithText("shared-element-ok").assertIsDisplayed()
        rule.onNodeWithText("shared-bounds-ok").assertIsDisplayed()
    }

    @Test
    fun withTnum_enables_tabular_numerals() {
        val style = androidx.compose.ui.text.TextStyle().withTnum()
        assertEquals("tnum", style.fontFeatureSettings)
    }

    @Test
    fun bookplateCover_mini_hides_all_corner_badges() {
        rule.setContent {
            PixFoldNativeTestHost(settings = pureBlackSettings) {
                BookplateCover(
                    title = "子産み島",
                    coverWidth = 40.dp,
                    coverItem = sampleItem,
                    sourceBadge = "CBZ",
                    volumeMark = "01",
                )
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag(TAG_ITEM_THUMB).assertIsDisplayed()
        rule.onAllNodesWithText("CBZ").assertCountEquals(0)
        rule.onAllNodesWithText("01").assertCountEquals(0)
    }

    @Test
    fun bookplateCover_compact_shows_only_single_badge_when_both_given() {
        rule.setContent {
            PixFoldNativeTestHost(settings = pureBlackSettings) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    BookplateCover(
                        title = "子産み島",
                        coverWidth = 72.dp,
                        coverItem = sampleItem,
                        sourceBadge = "CBZ",
                        volumeMark = "01",
                    )
                    BookplateCover(
                        title = "番外",
                        coverWidth = 72.dp,
                        coverItem = sampleItem.copy(id = "img-2"),
                        sourceBadge = null,
                        volumeMark = "02",
                    )
                }
            }
        }
        rule.waitForIdle()
        rule.onNodeWithText("CBZ").assertIsDisplayed()
        rule.onAllNodesWithText("01").assertCountEquals(0)
        rule.onNodeWithText("02").assertIsDisplayed()
    }

    @Test
    fun bookplateCover_shelfMedium_separates_sourceBadge_and_volumeMark_diagonally() {
        rule.setContent {
            PixFoldNativeTestHost(settings = pureBlackSettings) {
                BookplateCover(
                    title = "ようこそシャイニーソープ283",
                    coverWidth = 110.dp,
                    coverItem = sampleItem,
                    sourceBadge = "CBZ",
                    volumeMark = "01",
                )
            }
        }
        rule.waitForIdle()
        val badge = rule.onNodeWithText("CBZ")
        val volume = rule.onNodeWithText("01")
        badge.assertIsDisplayed()
        volume.assertIsDisplayed()

        val badgeBounds = badge.getUnclippedBoundsInRoot()
        val volumeBounds = volume.getUnclippedBoundsInRoot()
        assertTrue(
            badgeBounds.right <= volumeBounds.left || badgeBounds.bottom <= volumeBounds.top,
            "来源微标 $badgeBounds 与右下卷号 $volumeBounds 不得重叠",
        )
        assertTrue(
            badgeBounds.top < volumeBounds.top && badgeBounds.left < volumeBounds.left,
            "来源微标应在左上、卷号应在右下: badge=$badgeBounds volume=$volumeBounds",
        )
    }

    @Test
    fun bookplateCover_large_procedural_renders_title_and_volume_without_overlap() {
        rule.setContent {
            PixFoldNativeTestHost(settings = pureBlackSettings) {
                BookplateCover(
                    title = "ようこそシャイニーソープ283",
                    coverWidth = 156.dp,
                    coverItem = null,
                    sourceBadge = "ZIP",
                    volumeMark = "03",
                )
            }
        }
        rule.waitForIdle()
        val badge = rule.onNodeWithText("ZIP")
        val title = rule.onNodeWithText(truncateMiddle("ようこそシャイニーソープ283", maxChars = 10))
        val volume = rule.onNodeWithText("03")
        badge.assertIsDisplayed()
        title.assertIsDisplayed()
        volume.assertIsDisplayed()

        val badgeBounds = badge.getUnclippedBoundsInRoot()
        val titleBounds = title.getUnclippedBoundsInRoot()
        val volumeBounds = volume.getUnclippedBoundsInRoot()
        assertTrue(
            badgeBounds.bottom <= titleBounds.top,
            "大封面来源微标 $badgeBounds 不得遮挡标题 $titleBounds",
        )
        assertTrue(
            titleBounds.bottom <= volumeBounds.top,
            "大封面标题 $titleBounds 不得遮挡卷号 $volumeBounds",
        )
    }

    @Test
    fun bookplatePrimitives_and_activityCenter_meet_a11y_and_viewport() {
        var fontScale by mutableFloatStateOf(1.0f)
        var backClicks = 0
        var activityBackClicks = 0
        rule.setContent {
            PixFoldNativeTestHost(settings = pureBlackSettings, fontScale = fontScale) {
                var selectedIndex by remember { mutableIntStateOf(0) }
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    BookplateTopBar(
                        title = "工作区",
                        onBack = { backClicks++ },
                        actions = {
                            IconButton(onClick = {}) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_history),
                                    contentDescription = "活动",
                                )
                            }
                        },
                    )
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        BookplateSegmentedSwitch(
                            options = listOf("待整理 (4)", "书架 (15)"),
                            selectedIndex = selectedIndex,
                            onSelect = { selectedIndex = it },
                            optionTags = listOf("seg-triage", "seg-shelf"),
                        )
                        QuietSection {
                            Text("内容行", style = MaterialTheme.typography.bodyMedium)
                        }
                        HairlineDivider()
                    }
                    ActivityCenterScreen(
                        records = emptyList(),
                        onBack = { activityBackClicks++ },
                        onUndoRecord = { _, _ -> error("unused") },
                        onRetryFailed = { null },
                        contentInsets = WindowInsets(0),
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        listOf(1.0f, 1.3f).forEach { scale ->
            fontScale = scale
            rule.waitForIdle()
            assertAllNodesFitViewport(rule)
            assertAccessibleTargets(rule)
        }

        rule.onNodeWithTag("seg-triage").assertIsSelected()
        rule.onNodeWithTag("seg-shelf").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("seg-shelf").assertIsSelected()

        rule.onNodeWithTag(TAG_ACTIVITY_EMPTY).assertIsDisplayed()
        rule.onNodeWithContentDescription("活动").assertIsDisplayed()
        assertEquals(0, backClicks)
        assertEquals(0, activityBackClicks)
    }

    @Test
    fun bookplateTopBar_back_button_invokes_callback() {
        var backClicks = 0
        rule.setContent {
            PixFoldNativeTestHost(settings = pureBlackSettings) {
                BookplateTopBar(title = "活动", onBack = { backClicks++ })
            }
        }
        rule.waitForIdle()
        rule.onNodeWithContentDescription("返回").performClick()
        rule.waitForIdle()
        assertEquals(1, backClicks)
    }

    @Test
    fun stringsBench_en_and_zh_keep_matching_keys_and_placeholders() {
        val enFile = appFile("src/main/res/values/strings_bench.xml")
        val zhFile = appFile("src/main/res/values-zh/strings_bench.xml")
        assertTrue(enFile.exists(), "缺少英文资源: ${enFile.path}")
        assertTrue(zhFile.exists(), "缺少中文资源: ${zhFile.path}")

        val en = parseBenchResources(enFile)
        val zh = parseBenchResources(zhFile)

        val translatableEnStrings = en.strings.filterValues { it.translatable }.mapValues { it.value.text }
        val nonTranslatableEnKeys = en.strings.filterValues { !it.translatable }.keys
        assertEquals(
            translatableEnStrings.keys.sorted(),
            zh.strings.keys.sorted(),
            "strings_bench.xml 中英 string 键集合必须一致（translatable=false 除外）",
        )
        nonTranslatableEnKeys.forEach { key ->
            assertFalse(key in zh.strings, "translatable=false 的键 $key 不应出现在 values-zh/strings_bench.xml")
        }
        translatableEnStrings.forEach { (key, enText) ->
            val zhText = zh.strings.getValue(key).text
            assertEquals(
                placeholdersOf(enText),
                placeholdersOf(zhText),
                "string[$key] 中英占位符编号/类型/顺序必须逐位一致",
            )
        }

        assertEquals(
            en.plurals.keys.sorted(),
            zh.plurals.keys.sorted(),
            "strings_bench.xml 中英 plurals 键集合必须一致",
        )
        en.plurals.forEach { (key, enItems) ->
            val zhItems = zh.plurals.getValue(key)
            val enOne = requireNotNull(enItems["one"]) { "plurals[$key] 英文缺少 one 档" }
            val enOther = requireNotNull(enItems["other"]) { "plurals[$key] 英文缺少 other 档" }
            val zhOther = requireNotNull(zhItems["other"]) { "plurals[$key] 中文缺少 other 档" }
            assertEquals(placeholdersOf(enOther), placeholdersOf(enOne), "plurals[$key] EN one/other 占位符不一致")
            assertEquals(placeholdersOf(enOther), placeholdersOf(zhOther), "plurals[$key] EN/ZH 占位符不一致")
        }
    }

    @Test
    fun bookplateSources_avoid_hardcoded_roundedCornerShape() {
        val benchDir = appFile("src/main/kotlin/com/cyanix/pixfold/ui/bench")
        assertTrue(benchDir.isDirectory, "目录不存在: ${benchDir.path}")
        val files = benchDir.listFiles { f -> f.isFile && f.extension == "kt" }?.sortedBy { it.name }.orEmpty()
        assertTrue(files.size >= 9, "ui/bench 文件数量异常: ${files.size}")
        files.forEach { file ->
            val content = file.readText()
            assertFalse(
                content.contains("RoundedCornerShape("),
                "${file.name} 不应硬编码 RoundedCornerShape(...)",
            )
        }
    }

    private data class StringEntry(val text: String, val translatable: Boolean)
    private data class ParsedResources(
        val strings: Map<String, StringEntry>,
        val plurals: Map<String, Map<String, String>>,
    )

    private fun parseBenchResources(file: File): ParsedResources {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val strings = mutableMapOf<String, StringEntry>()
        val plurals = mutableMapOf<String, Map<String, String>>()
        val children = doc.documentElement.childNodes
        for (i in 0 until children.length) {
            val node = children.item(i) as? Element ?: continue
            val name = node.getAttribute("name")
            when (node.tagName) {
                "string" -> {
                    val translatable = node.getAttribute("translatable") != "false"
                    strings[name] = StringEntry(node.textContent, translatable)
                }
                "plurals" -> {
                    val items = mutableMapOf<String, String>()
                    val itemNodes = node.getElementsByTagName("item")
                    for (j in 0 until itemNodes.length) {
                        val item = itemNodes.item(j) as Element
                        items[item.getAttribute("quantity")] = item.textContent
                    }
                    plurals[name] = items
                }
            }
        }
        return ParsedResources(strings, plurals)
    }

    private fun placeholdersOf(text: String): List<String> =
        PLACEHOLDER_REGEX.findAll(text).map { it.value }.toList()

    private fun appFile(relative: String): File {
        val direct = File(relative)
        if (direct.exists()) return direct
        val fromRepo = File("android/app/$relative")
        return if (fromRepo.exists()) fromRepo else direct
    }

    private companion object {
        val PLACEHOLDER_REGEX = Regex("""%\d+\$[sd]""")
    }
}
