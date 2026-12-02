package com.cyanix.pixfold.ui.library

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import com.cyanix.pixfold.R
import com.cyanix.pixfold.TestText
import com.cyanix.pixfold.domain.library.libraryStateOf
import com.cyanix.pixfold.domain.mock.MockDataB
import com.cyanix.pixfold.domain.model.MetaField
import com.cyanix.pixfold.domain.settings.AccentChoice
import com.cyanix.pixfold.domain.settings.PixFoldSettings
import com.cyanix.pixfold.domain.settings.ThemeMode
import com.cyanix.pixfold.ui.PixFoldNativeTestHost
import com.cyanix.pixfold.ui.PixFoldUiTestDefaults
import com.cyanix.pixfold.ui.assertAccessibleTargets
import com.cyanix.pixfold.ui.assertAllNodesFitViewport
import com.cyanix.pixfold.ui.components.MetaActionButton
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * 工作流 B（漫画库 / 元数据 / 打包预览）M3E 视觉打磨守卫（`@GraphicsMode(NATIVE)`）。
 *
 * 覆盖四项交付：
 * 1. `MetaActionButton` 禁用态透明背景与启用态色调填充的像素级对照；
 * 2. `highlightComicInfoXml` 逐字保真与 M3 语义配色分桶；
 * 3. `LibraryPage` / `MetadataPage` / `PackPreviewPage` 在 `361dp × 794dp`、`fontScale = 1.3f`
 *    且中英文双语下的视口边界、48dp 无障碍触控、向量返回按钮、胶囊与代码卡契约。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = PixFoldUiTestDefaults.QUALIFIER_ZH_PHONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LibraryUiPolishTest {

    @get:Rule
    val rule = createComposeRule()

    private fun px(value: Dp): Int = with(rule.density) { value.toPx() }.toInt()

    private fun channelDistance(a: Int, b: Int): Int =
        abs(AndroidColor.red(a) - AndroidColor.red(b)) +
            abs(AndroidColor.green(a) - AndroidColor.green(b)) +
            abs(AndroidColor.blue(a) - AndroidColor.blue(b))

    private fun centerY(bounds: DpRect): Dp = (bounds.top + bounds.bottom) / 2

    private fun centerX(bounds: DpRect): Dp = (bounds.left + bounds.right) / 2

    private fun styleCovering(annotated: AnnotatedString, token: String): SpanStyle? {
        val start = annotated.text.indexOf(token)
        if (start < 0) return null
        val end = start + token.length
        return annotated.spanStyles.firstOrNull { span ->
            span.start <= start && span.end >= end
        }?.item
    }

    // ================= 1. MetaActionButton 禁用态透明 / 启用态色调填充 =================

    @Test
    fun `metaActionButton disabled container matches background while enabled has visible tonal fill in light`() {
        verifyMetaActionButtonContainers(ThemeMode.Light)
    }

    @Test
    fun `metaActionButton disabled container matches background while enabled has visible tonal fill in dark`() {
        verifyMetaActionButtonContainers(ThemeMode.Dark)
    }

    private fun verifyMetaActionButtonContainers(themeMode: ThemeMode) {
        rule.setContent {
            PixFoldNativeTestHost(
                settings = PixFoldSettings(
                    themeMode = themeMode,
                    accent = AccentChoice.Default,
                    pureBlack = false,
                ),
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    MetaActionButton(
                        icon = ImageVector.vectorResource(R.drawable.ic_undo),
                        description = "disabled-action",
                        onClick = {},
                        tag = TAG_META_DISABLED,
                        enabled = false,
                    )
                    MetaActionButton(
                        icon = ImageVector.vectorResource(R.drawable.ic_undo),
                        description = "enabled-action",
                        onClick = {},
                        tag = TAG_META_ENABLED,
                        enabled = true,
                    )
                }
            }
        }
        rule.waitForIdle()

        val bmp = rule.onRoot().captureToImage().asAndroidBitmap()
        val disabledBounds = rule.onNodeWithTag(TAG_META_DISABLED).getBoundsInRoot()
        val enabledBounds = rule.onNodeWithTag(TAG_META_ENABLED).getBoundsInRoot()

        // 采样按钮右侧空白背景（距离按钮右缘 12dp）
        val bgColor = bmp.getPixel(px(disabledBounds.right + 12.dp), px(centerY(disabledBounds)))
        // 40dp 容器圆半径 20dp，24dp 图标半宽 12dp；距中心 16dp 落在纯容器填充环内、避开图标笔画
        val disabledContainer = bmp.getPixel(px(centerX(disabledBounds) - 16.dp), px(centerY(disabledBounds)))
        val enabledContainer = bmp.getPixel(px(centerX(enabledBounds) - 16.dp), px(centerY(enabledBounds)))

        val disabledDist = channelDistance(disabledContainer, bgColor)
        val enabledDist = channelDistance(enabledContainer, bgColor)

        assertTrue(
            disabledDist <= 2,
            "$themeMode 禁用态 MetaActionButton 容器应透明（与背景色一致），实测 dist=$disabledDist",
        )
        assertTrue(
            enabledDist >= 12,
            "$themeMode 启用态 MetaActionButton 容器应有清晰色调填充，实测 dist=$enabledDist",
        )
    }

    // ================= 2. highlightComicInfoXml 逐字保真 + M3 语义分色 =================

    @Test
    fun `highlightComicInfoXml preserves exact text and assigns distinct M3 semantic styles`() {
        var scheme: ColorScheme? = null
        rule.setContent {
            PixFoldNativeTestHost(
                settings = PixFoldSettings(themeMode = ThemeMode.Dark, accent = AccentChoice.Default),
            ) {
                scheme = MaterialTheme.colorScheme
            }
        }
        rule.waitForIdle()
        val resolved = requireNotNull(scheme)

        val xml = buildString {
            appendLine("""<?xml version="1.0" encoding="utf-8"?>""")
            appendLine("""<ComicInfo xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance" xmlns:xsd="http://www.w3.org/2001/XMLSchema">""")
            appendLine("""  <Title>进击的巨人</Title>""")
            appendLine("""  <Writer>[作者]谏山创</Writer>""")
            appendLine("""  <LanguageISO />""")
            append("""</ComicInfo>""")
        }

        val highlighted = highlightComicInfoXml(xml, resolved)

        assertEquals(xml, highlighted.text, "语法高亮不得增删或改写任何 XML 字符")

        val declStyle = assertNotNull(
            styleCovering(highlighted, """<?xml version="1.0" encoding="utf-8"?>"""),
            "XML 声明应具备 SpanStyle",
        )
        assertEquals(resolved.onSurfaceVariant, declStyle.color, "XML 声明应使用 onSurfaceVariant")

        val openTagStyle = assertNotNull(
            styleCovering(highlighted, "<ComicInfo"),
            "开始标签应具备 SpanStyle",
        )
        assertEquals(resolved.primary, openTagStyle.color, "标签名应使用 primary")
        assertEquals(FontWeight.SemiBold, openTagStyle.fontWeight, "标签名应使用 SemiBold")

        val closeTagStyle = assertNotNull(
            styleCovering(highlighted, "</Title"),
            "闭合标签应具备 SpanStyle",
        )
        assertEquals(resolved.primary, closeTagStyle.color, "闭合标签应使用 primary")
        assertEquals(FontWeight.SemiBold, closeTagStyle.fontWeight, "闭合标签应使用 SemiBold")

        val selfCloseStyle = assertNotNull(
            styleCovering(highlighted, "/>"),
            "自闭合结束符应具备 SpanStyle",
        )
        assertEquals(resolved.primary, selfCloseStyle.color, "自闭合符号应使用 primary")
        assertEquals(FontWeight.SemiBold, selfCloseStyle.fontWeight, "自闭合符号应使用 SemiBold")

        val attrNameStyle = assertNotNull(
            styleCovering(highlighted, "xmlns:xsi"),
            "属性名应具备 SpanStyle",
        )
        assertEquals(resolved.tertiary, attrNameStyle.color, "属性名应使用 tertiary")

        val attrValueStyle = assertNotNull(
            styleCovering(highlighted, """"http://www.w3.org/2001/XMLSchema-instance""""),
            "属性值应具备 SpanStyle",
        )
        assertEquals(resolved.secondary, attrValueStyle.color, "带引号的属性值应使用 secondary")

        val textStyle = assertNotNull(
            styleCovering(highlighted, "进击的巨人"),
            "元素正文应具备 SpanStyle",
        )
        assertEquals(resolved.onSurface, textStyle.color, "元素正文应使用 onSurface")

        val distinctColors = setOf(
            declStyle.color,
            openTagStyle.color,
            attrNameStyle.color,
            attrValueStyle.color,
            textStyle.color,
        )
        assertEquals(5, distinctColors.size, "五类 XML 语法元素应映射到互不相同的语义色")
    }

    @Test
    fun `highlightComicInfoXml preserves malformed and empty input without crashing`() {
        var scheme: ColorScheme? = null
        rule.setContent {
            PixFoldNativeTestHost {
                scheme = MaterialTheme.colorScheme
            }
        }
        rule.waitForIdle()
        val resolved = requireNotNull(scheme)

        listOf(
            "",
            "plain text",
            "<Unclosed attr='val'",
            "<!-- comment --><A b=\"1\"/>",
            "<?xml unclosed",
        ).forEach { sample ->
            assertEquals(sample, highlightComicInfoXml(sample, resolved).text)
        }
    }

    // ================= 3. LibraryPage 361dp × 1.3x 双语 + 胶囊契约 =================

    @Test
    fun `libraryPage fits 361dp at 1_3x with accessible targets and clean current pill in zh-rCN`() {
        verifyLibraryPageAtLargeFont(expectedCurrentText = "当前")
    }

    @Test
    @Config(sdk = [36], qualifiers = PixFoldUiTestDefaults.QUALIFIER_EN_PHONE)
    fun `libraryPage fits 361dp at 1_3x with accessible targets and clean current pill in en`() {
        verifyLibraryPageAtLargeFont(expectedCurrentText = "Current")
    }

    private fun verifyLibraryPageAtLargeFont(expectedCurrentText: String) {
        val base = MockDataB.library
        val volumes = base.volumes.mapIndexed { idx, v ->
            if (idx == 0) v.copy(outputExists = true) else v
        }
        rule.setContent {
            PixFoldNativeTestHost(
                settings = PixFoldSettings(themeMode = ThemeMode.Dark, accent = AccentChoice.Default),
                fontScale = 1.3f,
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

        val currentLabel = TestText.of(R.string.lib_volume_current)
        assertEquals(expectedCurrentText, currentLabel, "当前卷胶囊文案不应再带前置中点或空格")
        assertFalse(currentLabel.contains("·"), "lib_volume_current 不得含字面中点")

        rule.onNodeWithText(TestText.of(R.string.lib_root, base.rootPath)).assertIsDisplayed()
        rule.onNodeWithTag(TAG_LIBRARY_SUMMARY).assertIsDisplayed()
        rule.onNodeWithText(currentLabel).assertIsDisplayed()

        assertAllNodesFitViewport(rule)
        assertAccessibleTargets(rule)
    }

    // ================= 4. MetadataPage 361dp × 1.3x 双语 + 呼吸感 + 矢量返回 =================

    @Test
    fun `metadataPage fits 361dp at 1_3x with field breathing room and clean back label in zh-rCN`() {
        verifyMetadataPageAtLargeFont()
    }

    @Test
    @Config(sdk = [36], qualifiers = PixFoldUiTestDefaults.QUALIFIER_EN_PHONE)
    fun `metadataPage fits 361dp at 1_3x with field breathing room and clean back label in en`() {
        verifyMetadataPageAtLargeFont()
    }

    private fun verifyMetadataPageAtLargeFont() {
        val base = MockDataB.library
        val volumes = base.volumes.mapIndexed { idx, v ->
            if (idx == 0) v.copy(outputExists = true) else v
        }
        rule.setContent {
            PixFoldNativeTestHost(fontScale = 1.3f) {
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

        val backText = TestText.of(R.string.b_step_back)
        assertFalse(backText.contains("←"), "b_step_back 不得再含字面箭头「←」：$backText")
        assertTrue(backText.isNotBlank(), "b_step_back 不得为空")
        rule.onNodeWithTag(TAG_B_STEP_BACK).assertIsDisplayed()

        // 建议行与输入框之间须留出垂直呼吸空隙与 4dp 左缩进
        val titleFieldBounds = rule.onNodeWithTag(metaFieldTag(MetaField.Title)).getUnclippedBoundsInRoot()
        val titleSuggestionBounds = rule.onNodeWithTag(metaSuggestionTag(MetaField.Title)).getUnclippedBoundsInRoot()
        val verticalGapDp = (titleSuggestionBounds.top - titleFieldBounds.bottom).value
        val startIndentDp = (titleSuggestionBounds.left - titleFieldBounds.left).value
        assertTrue(
            verticalGapDp >= 3.5f,
            "建议行应与输入框底边保持 >= 4dp 间距，实测 ${verticalGapDp}dp",
        )
        assertTrue(
            startIndentDp >= 3.5f,
            "建议行应具备 4dp 左内边距缩进，实测 ${startIndentDp}dp",
        )

        assertAllNodesFitViewport(rule)
        assertAccessibleTargets(rule)
    }

    // ================= 5. PackPreviewPage 361dp × 1.3x 双语 + 代码卡 + 胶囊统一 =================

    @Test
    fun `packPreviewPage fits 361dp at 1_3x with highlighted xml code card and clean back label in zh-rCN`() {
        verifyPackPreviewPageAtLargeFont()
    }

    @Test
    @Config(sdk = [36], qualifiers = PixFoldUiTestDefaults.QUALIFIER_EN_PHONE)
    fun `packPreviewPage fits 361dp at 1_3x with highlighted xml code card and clean back label in en`() {
        verifyPackPreviewPageAtLargeFont()
    }

    private fun verifyPackPreviewPageAtLargeFont() {
        val base = MockDataB.library
        rule.setContent {
            PixFoldNativeTestHost(
                settings = PixFoldSettings(themeMode = ThemeMode.Dark, accent = AccentChoice.Default),
                fontScale = 1.3f,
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

        val backText = TestText.of(R.string.b_step_back)
        assertFalse(backText.contains("←"), "b_step_back 不得再含字面箭头「←」：$backText")
        rule.onNodeWithTag(TAG_B_STEP_BACK).assertIsDisplayed()
        rule.onNodeWithTag(TAG_PACK_INCLUDED_COUNT).assertIsDisplayed()

        assertAllNodesFitViewport(rule)
        assertAccessibleTargets(rule)

        rule.onNodeWithTag(TAG_PACK_LIST).performScrollToNode(hasTestTag(TAG_XML_PREVIEW))
        rule.waitForIdle()
        val xmlHeaderTitle = TestText.of(R.string.pack_xml_title)
        assertTrue(xmlHeaderTitle.contains("ComicInfo.xml"), "XML 代码卡标题应包含 ComicInfo.xml：$xmlHeaderTitle")
        rule.onNodeWithText(xmlHeaderTitle).assertIsDisplayed()
        rule.onNodeWithText("UTF-8").assertIsDisplayed()

        val xmlText = rule.onNodeWithTag(TAG_XML_PREVIEW)
            .fetchSemanticsNode()
            .config[SemanticsProperties.Text]
            .first()
        assertTrue(xmlText.text.contains("<ComicInfo"), "XML 预览文本必须保留完整内容")
        assertTrue(xmlText.spanStyles.isNotEmpty(), "XML 预览节点必须应用语法高亮 SpanStyle")

        assertAllNodesFitViewport(rule)
        assertAccessibleTargets(rule)
    }

    private companion object {
        const val TAG_META_DISABLED = "test-meta-action-disabled"
        const val TAG_META_ENABLED = "test-meta-action-enabled"
    }
}
