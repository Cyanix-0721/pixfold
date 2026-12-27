package com.cyanix.pixfold.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.cyanix.pixfold.R
import com.cyanix.pixfold.domain.task.abbreviateNotificationFileName
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.cyanix.pixfold.data.SharedImportsCacheStats
import com.cyanix.pixfold.domain.settings.AccentChoice
import com.cyanix.pixfold.domain.settings.PixFoldSettings
import com.cyanix.pixfold.domain.settings.ThemeMode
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
 * 设置页「存储」3 行磁盘缓存策略 × 双主题 + 横屏双栏离线出图套件（受 `-Dpixfold.preview.outDir` 门控）。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = PixFoldUiTestDefaults.QUALIFIER_ZH_PHONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SettingsShareCacheRenderTest {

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
            "Settings storage previews render only when ${LivePreviewConfig.PROP_OUT_DIR} is set",
            !System.getProperty(LivePreviewConfig.PROP_OUT_DIR).isNullOrBlank(),
        )
    }

    @Test
    fun render_settings_storage_default_populated() {
        val populated = SharedImportsCacheStats(
            fileCount = 3,
            totalBytes = (84.6 * 1024.0 * 1024.0).toLong(),
        )
        captureBothThemes(
            baseName = "settings_storage_default_populated",
            afterRender = {
                rule.onNodeWithTag(TAG_SETTINGS_CLEAR_SHARE_CACHE).performScrollTo()
                rule.waitForIdle()
            },
        ) { current ->
            SettingsScreen(
                settings = current,
                onChange = {},
                onBack = {},
                onOpenLicenses = {},
                contentInsets = WindowInsets(0, 0, 0, 0),
                shareCacheStats = populated,
                onClearShareCache = { populated },
            )
        }
    }

    @Test
    fun render_settings_storage_configured_empty() {
        captureBothThemes(
            baseName = "settings_storage_configured_empty",
            darkBase = pureBlackSettings.copy(
                cleanCacheOnLaunch = false,
                diskCacheLimitMb = 1024,
            ),
            lightBase = lightSettings.copy(
                cleanCacheOnLaunch = false,
                diskCacheLimitMb = 1024,
            ),
            afterRender = {
                rule.onNodeWithTag(TAG_SETTINGS_CLEAR_SHARE_CACHE).performScrollTo()
                rule.waitForIdle()
            },
        ) { current ->
            SettingsScreen(
                settings = current,
                onChange = {},
                onBack = {},
                onOpenLicenses = {},
                contentInsets = WindowInsets(0, 0, 0, 0),
                shareCacheStats = SharedImportsCacheStats(0, 0L),
                onClearShareCache = { SharedImportsCacheStats(0, 0L) },
            )
        }
    }

    @Test
    fun render_settings_storage_clear_dialog() {
        val populated = SharedImportsCacheStats(
            fileCount = 3,
            totalBytes = (84.6 * 1024.0 * 1024.0).toLong(),
        )
        captureBothThemes(
            baseName = "settings_storage_clear_dialog",
            afterRender = {
                rule.onNodeWithTag(TAG_SETTINGS_CLEAR_SHARE_CACHE).performScrollTo()
                rule.onNodeWithTag(TAG_SETTINGS_CLEAR_SHARE_CACHE).performClick()
                rule.waitForIdle()
            },
        ) { current ->
            SettingsScreen(
                settings = current,
                onChange = {},
                onBack = {},
                onOpenLicenses = {},
                contentInsets = WindowInsets(0, 0, 0, 0),
                shareCacheStats = populated,
                onClearShareCache = { populated },
            )
        }
    }

    @Test
    @Config(sdk = [36], qualifiers = "zh-rCN-w1024dp-h640dp-320dpi")
    fun render_settings_storage_landscape_two_pane() {
        val populated = SharedImportsCacheStats(
            fileCount = 3,
            totalBytes = (84.6 * 1024.0 * 1024.0).toLong(),
        )
        captureBothThemes(
            baseName = "settings_storage_landscape_two_pane",
            afterRender = {
                rule.onNodeWithTag(settingsCategoryTag(SettingsCategory.Storage)).performClick()
                rule.waitForIdle()
            },
        ) { current ->
            SettingsScreen(
                settings = current,
                onChange = {},
                onBack = {},
                onOpenLicenses = {},
                contentInsets = WindowInsets(0, 0, 0, 0),
                shareCacheStats = populated,
                onClearShareCache = { populated },
            )
        }
    }

    @Test
    fun render_settings_behavior_background_restricted() {
        captureBothThemes(
            baseName = "settings_behavior_background_restricted",
            afterRender = {
                rule.onNodeWithTag(TAG_SETTINGS_DONT_KILL_MY_APP).performScrollTo()
                rule.waitForIdle()
            },
        ) { current ->
            SettingsScreen(
                settings = current,
                onChange = {},
                onBack = {},
                onOpenLicenses = {},
                contentInsets = WindowInsets(0, 0, 0, 0),
                isBatteryOptimizationIgnored = false,
                onRequestBatteryOptimization = {},
                deviceManufacturer = "OnePlus",
            )
        }
    }

    @Test
    fun render_settings_behavior_background_ignored() {
        captureBothThemes(
            baseName = "settings_behavior_background_ignored",
            afterRender = {
                rule.onNodeWithTag(TAG_SETTINGS_DONT_KILL_MY_APP).performScrollTo()
                rule.waitForIdle()
            },
        ) { current ->
            SettingsScreen(
                settings = current,
                onChange = {},
                onBack = {},
                onOpenLicenses = {},
                contentInsets = WindowInsets(0, 0, 0, 0),
                isBatteryOptimizationIgnored = true,
                onRequestBatteryOptimization = {},
                deviceManufacturer = "OnePlus",
            )
        }
    }

    @Test
    @Config(sdk = [36], qualifiers = "zh-rCN-w1024dp-h640dp-320dpi")
    fun render_settings_behavior_landscape_two_pane() {
        captureBothThemes(
            baseName = "settings_behavior_landscape_two_pane",
            afterRender = {
                rule.onNodeWithTag(settingsCategoryTag(SettingsCategory.Behavior)).performClick()
                rule.waitForIdle()
            },
        ) { current ->
            SettingsScreen(
                settings = current,
                onChange = {},
                onBack = {},
                onOpenLicenses = {},
                contentInsets = WindowInsets(0, 0, 0, 0),
                isBatteryOptimizationIgnored = false,
                onRequestBatteryOptimization = {},
                deviceManufacturer = "OnePlus",
            )
        }
    }

    @Test
    fun render_notify_icon_cat_book_preview() {
        captureBothThemes(
            baseName = "notify_icon_cat_book_preview",
        ) { current ->
            val isDark = current.themeMode == ThemeMode.Dark
            val pageBg = if (isDark) Color(0xFF000000) else Color(0xFFF5F6FA)
            val cardBg = if (isDark) Color(0xFF1A1C22) else Color(0xFFFFFFFF)
            val fg = if (isDark) Color(0xFFFFFFFF) else Color(0xFF171A21)
            val subtle = if (isDark) Color(0xFF9EA5B5) else Color(0xFF5E6573)
            val barBg = if (isDark) Color(0xFF0F1115) else Color(0xFFE7EAF2)
            val barIconTint = if (isDark) Color.White else Color(0xFF181B22)
            val capsuleBg = Color(0xFF1B1E26)
            val accent = Color(0xFF7B93FF)

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(pageBg)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(
                    text = "通知栏图标预览 · 猫耳书剪影 (ic_pack_progress)",
                    style = MaterialTheme.typography.titleMedium,
                    color = fg,
                )

                // 1. 状态栏 + 流体云胶囊模拟
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(barBg)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text("状态栏 18dp / 胶囊 24dp", style = MaterialTheme.typography.labelMedium, color = subtle)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text("21:48", style = MaterialTheme.typography.labelLarge, color = barIconTint)
                            Icon(
                                painter = painterResource(R.drawable.ic_pack_progress),
                                contentDescription = null,
                                tint = barIconTint,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        Row(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(capsuleBg)
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_pack_progress),
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(20.dp),
                            )
                            Text("48%", style = MaterialTheme.typography.labelLarge, color = Color.White)
                        }
                        Text("5G  88%", style = MaterialTheme.typography.labelMedium, color = barIconTint)
                    }
                }

                // 2. 展开态 Live Update 进度通知卡片模拟
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = cardBg,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, subtle.copy(alpha = 0.2f), RoundedCornerShape(20.dp)),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                Text(
                                    text = "子産み島2&3_unzip (1).cbz",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = fg,
                                    maxLines = 1,
                                )
                                Text(
                                    text = "正在打包 · 写入页 456/1599 · 49%",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = subtle,
                                )
                            }
                            Icon(
                                painter = painterResource(R.drawable.ic_pack_progress),
                                contentDescription = null,
                                tint = if (isDark) Color.White else Color(0xFF3349B8),
                                modifier = Modifier.size(28.dp),
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(CircleShape)
                                .background(subtle.copy(alpha = 0.25f)),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(0.49f)
                                    .height(6.dp)
                                    .clip(CircleShape)
                                    .background(accent),
                            )
                        }
                    }
                }

                // 3. 放大核验行（24dp / 48dp / 96dp，深浅反差底块）
                Text("放大细节核验（原色 #FFFFFFFF on 深底 / 反色 on 浅底）", style = MaterialTheme.typography.labelMedium, color = subtle)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xFF14161B)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_pack_progress),
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                        Text("24dp", style = MaterialTheme.typography.labelSmall, color = subtle)
                    }
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(72.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color(0xFF14161B)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_pack_progress),
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(48.dp),
                            )
                        }
                        Text("48dp", style = MaterialTheme.typography.labelSmall, color = subtle)
                    }
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(116.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .background(Color(0xFF14161B)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_pack_progress),
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(96.dp),
                            )
                        }
                        Text("96dp 深底", style = MaterialTheme.typography.labelSmall, color = subtle)
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFFFFFFFF))
                            .border(1.dp, Color(0xFFD5DAE5), RoundedCornerShape(14.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_pack_progress),
                            contentDescription = null,
                            tint = Color(0xFF181B22),
                            modifier = Modifier.size(48.dp),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(116.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(Color(0xFFFFFFFF))
                            .border(1.dp, Color(0xFFD5DAE5), RoundedCornerShape(18.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_pack_progress),
                            contentDescription = null,
                            tint = Color(0xFF181B22),
                            modifier = Modifier.size(96.dp),
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("核验点：", style = MaterialTheme.typography.labelMedium, color = fg)
                        Text("• 双猫耳清晰无裁切\n• 书脊/页线/肉垫镂空均匀\n• 18/24dp 仍辨识度高", style = MaterialTheme.typography.bodySmall, color = subtle)
                    }
                }
            }
        }
    }

    @Test
    fun render_notify_batch_scheme_a_preview() {
        captureBothThemes(
            baseName = "notify_batch_scheme_a_preview",
        ) { current ->
            val isDark = current.themeMode == ThemeMode.Dark
            val pageBg = if (isDark) Color(0xFF000000) else Color(0xFFF5F6FA)
            val cardBg = if (isDark) Color(0xFF1A1C22) else Color(0xFFFFFFFF)
            val fg = if (isDark) Color(0xFFFFFFFF) else Color(0xFF171A21)
            val subtle = if (isDark) Color(0xFF9EA5B5) else Color(0xFF5E6573)
            val barBg = if (isDark) Color(0xFF0F1115) else Color(0xFFE7EAF2)
            val barIconTint = if (isDark) Color.White else Color(0xFF181B22)
            val accent = Color(0xFF7B93FF)
            val iconTint = if (isDark) Color.White else Color(0xFF3349B8)
            val cardBorder = subtle.copy(alpha = 0.2f)

            @Composable
            fun notifyCard(
                sectionLabel: String,
                title: String,
                body: String,
                progressFraction: Float? = null,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(sectionLabel, style = MaterialTheme.typography.labelSmall, color = subtle)
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = cardBg,
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, cardBorder, RoundedCornerShape(18.dp)),
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(9.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(3.dp),
                                ) {
                                    Text(
                                        text = title,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = fg,
                                        maxLines = 1,
                                    )
                                    Text(
                                        text = body,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = subtle,
                                        maxLines = 2,
                                    )
                                }
                                Icon(
                                    painter = painterResource(R.drawable.ic_pack_progress),
                                    contentDescription = null,
                                    tint = iconTint,
                                    modifier = Modifier.size(28.dp),
                                )
                            }
                            if (progressFraction != null) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(CircleShape)
                                        .background(subtle.copy(alpha = 0.25f)),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(progressFraction.coerceIn(0f, 1f))
                                            .height(6.dp)
                                            .clip(CircleShape)
                                            .background(accent),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(pageBg)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "批量场景 · 方案 A 流体云预览",
                    style = MaterialTheme.typography.titleMedium,
                    color = fg,
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(barBg)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("23:05", style = MaterialTheme.typography.labelLarge, color = barIconTint)
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color(0xFF1B1E26))
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_pack_progress),
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(20.dp),
                        )
                        Text("30%", style = MaterialTheme.typography.labelLarge, color = Color.White)
                    }
                    Text("5G  88%", style = MaterialTheme.typography.labelMedium, color = barIconTint)
                }

                notifyCard(
                    sectionLabel = "1. 批量打包 · 检查页（超长文件名中间省略）",
                    title = abbreviateNotificationFileName("[超长作者名称] 非常非常长的漫画系列合集 第02卷 (1).cbz"),
                    body = stringResource(R.string.pack_notify_checking_multi, 2, 5, 616, 1599, 22),
                    progressFraction = 0.22f,
                )

                notifyCard(
                    sectionLabel = "2. 批量打包 · 写入页（正常长度文件名）",
                    title = abbreviateNotificationFileName("子産み島2&3_unzip (1).cbz"),
                    body = stringResource(R.string.pack_notify_writing_multi, 2, 5, 456, 1599, 30),
                    progressFraction = 0.30f,
                )

                notifyCard(
                    sectionLabel = "3. 批量更新元数据（工作流 C）",
                    title = abbreviateNotificationFileName("[Cior] 彼女がボクの知らないところで 第02卷.cbz"),
                    body = stringResource(R.string.meta_update_notify_counts_pages, 2, 3, 720, 1599, 48),
                    progressFraction = 0.48f,
                )

                notifyCard(
                    sectionLabel = "4a. 完成通知 · 批量汇总",
                    title = stringResource(R.string.pack_notify_done),
                    body = stringResource(R.string.task_done_summary, "test2", 4, 1, 0),
                )

                notifyCard(
                    sectionLabel = "4b. 完成通知 · 单卷已保存对照",
                    title = stringResource(R.string.pack_notify_done),
                    body = stringResource(R.string.pack_notify_done_single, "子産み島2&3_unzip (1).cbz"),
                )
            }
        }
    }

    private fun captureBothThemes(
        baseName: String,
        darkBase: PixFoldSettings = pureBlackSettings,
        lightBase: PixFoldSettings = lightSettings,
        afterRender: () -> Unit = {},
        content: @Composable (PixFoldSettings) -> Unit,
    ) {
        var settings by mutableStateOf(darkBase)
        rule.setContent {
            PixFoldNativeTestHost(settings = settings) {
                content(settings)
            }
        }
        rule.waitForIdle()
        afterRender()
        rule.onRoot().captureRoboImage(
            filePath = LivePreviewConfig.snapshotPath("${baseName}_pure_black"),
        )

        settings = lightBase
        rule.waitForIdle()
        rule.onRoot().captureRoboImage(
            filePath = LivePreviewConfig.snapshotPath("${baseName}_light"),
        )
    }
}
