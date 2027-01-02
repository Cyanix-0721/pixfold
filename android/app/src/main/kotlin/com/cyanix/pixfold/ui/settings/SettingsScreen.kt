package com.cyanix.pixfold.ui.settings

import android.content.Intent
import android.os.Build
import android.widget.Toast
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalToggleButton
import androidx.compose.material3.FilledTonalToggleButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.cyanix.pixfold.BuildConfig
import com.cyanix.pixfold.R
import com.cyanix.pixfold.data.BackupDecodeError
import com.cyanix.pixfold.data.SharedImportsCacheStats
import com.cyanix.pixfold.domain.settings.AccentChoice
import com.cyanix.pixfold.domain.settings.AppLanguage
import com.cyanix.pixfold.domain.settings.BackupPreviewSummary
import com.cyanix.pixfold.domain.settings.BackupRestoreMode
import com.cyanix.pixfold.domain.settings.ColorSpecVersion
import com.cyanix.pixfold.domain.settings.ColorStyle
import com.cyanix.pixfold.domain.settings.ConfigResetOptions
import com.cyanix.pixfold.domain.settings.DiskCacheLimitPresets
import com.cyanix.pixfold.domain.settings.PixFoldSettings
import com.cyanix.pixfold.domain.settings.ThemeMode
import com.cyanix.pixfold.domain.settings.dontKillMyAppUrlFor
import com.cyanix.pixfold.domain.settings.dontKillMyAppVendorLabel
import com.cyanix.pixfold.ui.bench.BookplateSegmentedSwitch
import com.cyanix.pixfold.ui.components.DialogBody
import com.cyanix.pixfold.ui.components.LANDSCAPE_MAX_COLUMNS
import com.cyanix.pixfold.ui.components.PORTRAIT_MAX_COLUMNS
import com.cyanix.pixfold.ui.components.PixFoldConfirmDialog
import com.cyanix.pixfold.ui.components.PixFoldDialog
import com.cyanix.pixfold.ui.components.PixFoldPaneNavItem
import com.cyanix.pixfold.ui.components.PixFoldResponsiveContainer
import com.cyanix.pixfold.ui.components.PixFoldSegmentedItem
import com.cyanix.pixfold.ui.components.PixFoldTopBar
import com.cyanix.pixfold.ui.components.PixFoldTwoPaneScaffold
import com.cyanix.pixfold.ui.components.TWO_PANE_MIN_WIDTH
import com.cyanix.pixfold.ui.components.adaptiveColumnCount
import com.cyanix.pixfold.ui.components.columnOptions
import com.cyanix.pixfold.ui.components.orientationWidth
import com.cyanix.pixfold.ui.components.twoPaneRightWidthOf
import com.cyanix.pixfold.ui.theme.AccentPresets
import com.cyanix.pixfold.ui.theme.ColorSchemes
import com.cyanix.pixfold.ui.theme.LocalIsPureBlack
import com.cyanix.pixfold.ui.theme.LocalThemeSeedArgb
import com.cyanix.pixfold.ui.theme.LocalThemeTransitionController
import com.cyanix.pixfold.ui.theme.LocalThemeTransitionSystemDark
import com.cyanix.pixfold.ui.theme.dangerActionButtonColors
import com.cyanix.pixfold.ui.theme.effectiveColorStyle
import com.cyanix.pixfold.ui.theme.pixFoldSurfaceBorder
import com.cyanix.pixfold.ui.theme.resolveSeedArgb
import com.cyanix.pixfold.ui.theme.supportedColorStyles
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import com.cyanix.pixfold.ui.theme.pixFoldSafeDrawingInsets

/**
 * M3 禁用态内容的不透明度(Material Design 规范值 38%)。
 * 用于禁用态设置行（如单一可选色彩风格或空缓存行）的置灰。
 */
private const val DISABLED_CONTENT_ALPHA = 0.38f
internal val PALETTE_DOT_DEFAULT_BORDER: Dp = 0.5.dp
internal val PALETTE_DOT_SELECTED_BORDER: Dp = 1.dp
internal const val PALETTE_DOT_DEFAULT_BORDER_ALPHA = 0.18f
internal const val PALETTE_DOT_SELECTED_BORDER_ALPHA = 0.55f
private val SETTINGS_ROW_PADDING = PaddingValues(horizontal = 16.dp, vertical = 14.dp)
internal val CHOICE_MENU_MIN_WIDTH = 112.dp
internal val CHOICE_MENU_MAX_WIDTH = 280.dp

// ---- 测试 tag(集中定义,便于测试与实现同步) ----
const val TAG_SETTINGS_PAGE = "settings-page"
const val TAG_SETTINGS_BACK = "settings-back"

/** 设置页双栏左侧分类导航（R8 安全 Int ordinal 序列化）。 */
enum class SettingsCategory {
    Appearance,
    Language,
    Behavior,
    Storage,
    About,
}

private val SettingsCategorySaver: Saver<SettingsCategory, Int> = Saver(
    save = { it.ordinal },
    restore = { ordinal -> SettingsCategory.entries.getOrElse(ordinal) { SettingsCategory.Appearance } },
)

fun settingsCategoryTag(category: SettingsCategory) = "settings-category-${category.name.lowercase()}"

/** 主题三态:相连切换组的三项。 */
fun themeOptionTag(mode: ThemeMode) = "settings-theme-${mode.name.lowercase()}"
const val TAG_SETTINGS_MONET = "settings-monet"
const val TAG_SETTINGS_ACCENT = "settings-accent"

/** 强调色行上的实时色块预览。 */
const val TAG_SETTINGS_ACCENT_SWATCH = "settings-accent-swatch"

/** 强调色选择弹窗中某一项的实时色块预览。 */
fun accentSwatchTag(choice: AccentChoice) = "settings-accent-swatch-${choice.name.lowercase()}"
const val TAG_SETTINGS_COLOR_STYLE = "settings-color-style"

/** 色彩风格行上的实时三色调色板预览。 */
const val TAG_SETTINGS_COLOR_STYLE_SWATCH = "settings-color-style-swatch"
const val TAG_SETTINGS_COLOR_SPEC = "settings-color-spec"
const val TAG_SETTINGS_PURE_BLACK = "settings-pure-black"
const val TAG_SETTINGS_IGNORE_CUTOUT = "settings-ignore-cutout"
const val TAG_SETTINGS_LANGUAGE = "settings-language"

/** 网格默认列数:竖屏 / 横屏两行(用户 2026-09-26 第二轮裁决「设置里竖屏横屏分出 2 个选项」)。 */
const val TAG_SETTINGS_COLUMNS_PORTRAIT = "settings-columns-portrait"
const val TAG_SETTINGS_COLUMNS_LANDSCAPE = "settings-columns-landscape"
const val TAG_SETTINGS_PREDICTIVE_BACK = "settings-predictive-back"
const val TAG_SETTINGS_REFRESH_RATE = "settings-refresh-rate"
const val TAG_SETTINGS_BATTERY_OPTIMIZATION = "settings-battery-optimization"
const val TAG_SETTINGS_DONT_KILL_MY_APP = "settings-dont-kill-my-app"
const val TAG_SETTINGS_DISK_CACHE_AUTO_CLEAN = "settings-disk-cache-auto-clean"
const val TAG_SETTINGS_DISK_CACHE_LIMIT = "settings-disk-cache-limit"
const val TAG_SETTINGS_CLEAR_SHARE_CACHE = "settings-clear-share-cache"
const val TAG_SETTINGS_CLEAR_SHARE_CACHE_DIALOG = "settings-clear-share-cache-dialog"
const val TAG_SETTINGS_CLEAR_SHARE_CACHE_CONFIRM = "settings-clear-share-cache-confirm"
const val TAG_SETTINGS_EXPORT_BACKUP = "settings-export-backup"
const val TAG_SETTINGS_IMPORT_BACKUP = "settings-import-backup"
const val TAG_SETTINGS_IMPORT_PREVIEW_DIALOG = "settings-import-preview-dialog"
const val TAG_SETTINGS_IMPORT_MODE_MERGE = "settings-import-mode-merge"
const val TAG_SETTINGS_IMPORT_MODE_OVERWRITE = "settings-import-mode-overwrite"
const val TAG_SETTINGS_IMPORT_CONFIRM = "settings-import-confirm"
const val TAG_SETTINGS_IMPORT_ERROR_DIALOG = "settings-import-error-dialog"
const val TAG_SETTINGS_VERSION = "settings-version"
const val TAG_SETTINGS_REPO = "settings-repo"
const val TAG_SETTINGS_RELEASE = "settings-release"
const val TAG_SETTINGS_AUTHOR = "settings-author"
const val TAG_SETTINGS_LICENSES = "settings-licenses"
const val TAG_SETTINGS_RESET = "settings-reset"
const val TAG_SETTINGS_RESET_DIALOG = "settings-reset-dialog"
const val TAG_SETTINGS_RESET_CLEAR_TEMPLATES = "settings-reset-clear-templates"
const val TAG_SETTINGS_RESET_CLEAR_TAGS = "settings-reset-clear-tags"
const val TAG_SETTINGS_RESET_CONFIRM = "settings-reset-confirm"

/** 通用选择对话框(选项行 i 用 [choiceOptionTag])。 */
const val TAG_CHOICE_DIALOG = "settings-choice-dialog"
fun choiceOptionTag(key: String) = "settings-choice-$key"

/** 选择菜单中当前选中项尾部的对勾图标。 */
const val TAG_CHOICE_SELECTED_CHECK = "settings-choice-selected-check"

/** 关于页链接(仓库 / 发布页 / 作者)。 */
private const val URL_REPO = "https://github.com/Cyanix-0721/pixfold"
private const val URL_RELEASES = "https://github.com/Cyanix-0721/pixfold/releases"
internal const val URL_AUTHOR = "https://github.com/Cyanix-0721"
private const val AUTHOR = "Cyanix-0721"

/**
 * 设置页（Material 3 Expressive 分组卡片布局）。
 *
 * **布局**:整页一个可滚动 [Column]（设置项数量有限且都需组合，
 * 不需要 LazyColumn 的惰性 —— 也让"改一项后立刻断言"的测试更直接）。
 *
 * 所有文案走**字符串资源**(中/英),不含硬编码文案 —— 见设置规格 §9。
 *
 * @param settings 当前设置(由上层持有,本页不自行持久化)。
 * @param onChange 设置变更回调;上层负责持久化。
 */
@Composable
fun SettingsScreen(
    settings: PixFoldSettings,
    onChange: (PixFoldSettings) -> Unit,
    onBack: () -> Unit,
    onOpenLicenses: () -> Unit,
    modifier: Modifier = Modifier,
    contentInsets: WindowInsets = pixFoldSafeDrawingInsets(),
    versionName: String = BuildConfig.VERSION_NAME,
    versionCode: Int = BuildConfig.VERSION_CODE,
    isDevBuild: Boolean = BuildConfig.DEBUG,
    supportedRefreshRates: List<Int> = rememberSupportedRefreshRates(),
    shareCacheStats: SharedImportsCacheStats = SharedImportsCacheStats(0, 0L),
    onClearShareCache: (suspend () -> SharedImportsCacheStats)? = null,
    isBatteryOptimizationIgnored: Boolean? = null,
    onRequestBatteryOptimization: (() -> Unit)? = null,
    deviceManufacturer: String = Build.MANUFACTURER.orEmpty(),
    customTemplateCount: Int = 0,
    savedTagCount: Int = 0,
    recentTagCount: Int = 0,
    onExportBackup: (() -> Unit)? = null,
    onImportBackup: (() -> Unit)? = null,
    importPreview: BackupPreviewSummary? = null,
    importError: BackupDecodeError? = null,
    onConfirmImportBackup: ((BackupRestoreMode) -> Unit)? = null,
    onDismissImportPreview: () -> Unit = {},
    onDismissImportError: () -> Unit = {},
    onResetWithOptions: ((ConfigResetOptions) -> Unit)? = null,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val openFailedMessage = stringResource(R.string.settings_open_failed)
    var liveBatteryIgnored by remember(context) {
        mutableStateOf(isIgnoringBatteryOptimizations(context))
    }
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                liveBatteryIgnored = isIgnoringBatteryOptimizations(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val effectiveBatteryIgnored = isBatteryOptimizationIgnored ?: liveBatteryIgnored
    // `stringResource` 不能在 `semantics {}` 里调用(非 @Composable lambda),先取出。
    val backCd = stringResource(R.string.common_back)
    val isDark = when (settings.themeMode) {
        ThemeMode.System -> LocalThemeTransitionSystemDark.current ?: isSystemInDarkTheme()
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
    }
    val providedSeed = LocalThemeSeedArgb.current
    val seedArgb = remember(providedSeed, settings.monetEnabled, settings.accent, isDark, context) {
        providedSeed ?: resolveSeedArgb(context, settings, isDark)
    }

    var selectedCategory by rememberSaveable(stateSaver = SettingsCategorySaver) {
        mutableStateOf(SettingsCategory.Appearance)
    }
    val coroutineScope = rememberCoroutineScope()
    var currentCacheStats by remember(shareCacheStats) { mutableStateOf(shareCacheStats) }
    var clearingShareCache by remember { mutableStateOf(false) }
    var clearedFeedback by remember { mutableStateOf<SharedImportsCacheStats?>(null) }
    var showClearShareCacheDialog by remember { mutableStateOf(false) }
    var showResetDialog by remember { mutableStateOf(false) }
    var resetClearTemplates by remember(showResetDialog) { mutableStateOf(false) }
    var resetClearTags by remember(showResetDialog) { mutableStateOf(false) }
    var selectedImportMode by remember(importPreview) { mutableStateOf(BackupRestoreMode.MergeKeep) }
    LaunchedEffect(shareCacheStats) {
        if (!shareCacheStats.isEmpty) {
            clearedFeedback = null
        }
    }
    val cacheEnabled = !currentCacheStats.isEmpty && !clearingShareCache && onClearShareCache != null
    val cacheDescription = when {
        clearingShareCache -> stringResource(R.string.settings_clear_share_cache_clearing)
        clearedFeedback != null -> {
            val freed = requireNotNull(clearedFeedback)
            val filesText = pluralStringResource(
                R.plurals.settings_share_cache_files,
                freed.fileCount,
                freed.fileCount,
            )
            stringResource(
                R.string.settings_clear_share_cache_done,
                filesText,
                formatShareCacheBytes(freed.totalBytes),
            )
        }
        currentCacheStats.isEmpty -> stringResource(R.string.settings_clear_share_cache_empty)
        else -> {
            val filesText = pluralStringResource(
                R.plurals.settings_share_cache_files,
                currentCacheStats.fileCount,
                currentCacheStats.fileCount,
            )
            stringResource(
                R.string.settings_clear_share_cache_desc,
                filesText,
                formatShareCacheBytes(currentCacheStats.totalBytes),
            )
        }
    }
    val resetLabel = stringResource(R.string.settings_reset)

    val appearanceSection: @Composable (Boolean) -> Unit = { showHeader ->
        val supportedStyles = settings.colorSpec.supportedColorStyles()
        val effectiveStyle = settings.colorSpec.effectiveColorStyle(settings.colorStyle)
        if (showHeader) SectionHeader(stringResource(R.string.settings_section_appearance), first = true)
        ThemeModeToggleGroup(
            current = settings.themeMode,
            onSelect = { onChange(settings.copy(themeMode = it)) },
        )
        SegmentedGroup {
            SwitchRow(
                label = stringResource(R.string.settings_monet),
                description = stringResource(R.string.settings_monet_desc),
                iconRes = R.drawable.ic_auto_awesome,
                iconTone = SettingIconTone.Appearance,
                checked = settings.monetEnabled,
                tag = TAG_SETTINGS_MONET,
                shapes = ListItemDefaults.segmentedShapes(index = 0, count = 6),
                recordThemeTransitionOrigin = true,
                // 走 withMonet 而不是 copy(accent=...) —— 由模型统一维护
                // "开 Monet 即强调色跟随系统"的不变式(见 PixFoldSettings)。
                onCheckedChange = { onChange(settings.withMonet(it)) },
            )
            ChoiceRow(
                label = stringResource(R.string.settings_accent),
                current = stringResource(accentLabel(settings.accent)),
                iconRes = R.drawable.ic_palette,
                iconTone = SettingIconTone.Appearance,
                tag = TAG_SETTINGS_ACCENT,
                shapes = ListItemDefaults.segmentedShapes(index = 1, count = 6),
                options = AccentChoice.entries.map { it to stringResource(accentLabel(it)) },
                recordThemeTransitionOrigin = true,
                onSelect = { onChange(settings.withAccent(it)) },
                trailingPreview = {
                    AccentSwatch(
                        choice = settings.accent,
                        modifier = Modifier.testTag(TAG_SETTINGS_ACCENT_SWATCH),
                    )
                },
                optionLeading = { choice, _ ->
                    AccentSwatch(
                        choice = choice,
                        modifier = Modifier.testTag(accentSwatchTag(choice)),
                    )
                },
            )
            ChoiceRow(
                label = stringResource(R.string.settings_color_spec),
                current = stringResource(colorSpecLabel(settings.colorSpec)),
                iconRes = R.drawable.ic_layers,
                iconTone = SettingIconTone.Appearance,
                tag = TAG_SETTINGS_COLOR_SPEC,
                shapes = ListItemDefaults.segmentedShapes(index = 2, count = 6),
                options = ColorSpecVersion.entries.map { it to stringResource(colorSpecLabel(it)) },
                recordThemeTransitionOrigin = true,
                onSelect = { nextSpec ->
                    onChange(
                        settings.copy(
                            colorSpec = nextSpec,
                            colorStyle = nextSpec.effectiveColorStyle(settings.colorStyle),
                        ),
                    )
                },
                optionLeading = { spec, isSelected ->
                    PaletteDotsPreview(
                        seedArgb = seedArgb,
                        dark = isDark,
                        style = spec.effectiveColorStyle(settings.colorStyle),
                        spec = spec,
                        onSelectedPill = isSelected,
                    )
                },
                enabled = true,
            )
            ChoiceRow(
                label = stringResource(R.string.settings_color_style),
                current = stringResource(colorStyleLabel(effectiveStyle)),
                iconRes = R.drawable.ic_tune,
                iconTone = SettingIconTone.Appearance,
                tag = TAG_SETTINGS_COLOR_STYLE,
                shapes = ListItemDefaults.segmentedShapes(index = 3, count = 6),
                options = supportedStyles.map { it to stringResource(colorStyleLabel(it)) },
                recordThemeTransitionOrigin = true,
                onSelect = { onChange(settings.copy(colorStyle = it)) },
                trailingPreview = {
                    PaletteDotsPreview(
                        seedArgb = seedArgb,
                        dark = isDark,
                        style = effectiveStyle,
                        spec = settings.colorSpec,
                        enabled = supportedStyles.size > 1,
                        modifier = Modifier.testTag(TAG_SETTINGS_COLOR_STYLE_SWATCH),
                    )
                },
                optionLeading = { style, isSelected ->
                    PaletteDotsPreview(
                        seedArgb = seedArgb,
                        dark = isDark,
                        style = style,
                        spec = settings.colorSpec,
                        onSelectedPill = isSelected,
                    )
                },
                enabled = supportedStyles.size > 1,
            )
            SwitchRow(
                label = stringResource(R.string.settings_pure_black),
                description = stringResource(R.string.settings_pure_black_desc),
                iconRes = R.drawable.ic_invert_colors,
                iconTone = SettingIconTone.Appearance,
                checked = settings.pureBlack,
                tag = TAG_SETTINGS_PURE_BLACK,
                shapes = ListItemDefaults.segmentedShapes(index = 4, count = 6),
                recordThemeTransitionOrigin = true,
                onCheckedChange = { onChange(settings.copy(pureBlack = it)) },
            )
            SwitchRow(
                label = stringResource(R.string.settings_ignore_cutout),
                description = stringResource(R.string.settings_ignore_cutout_desc),
                iconRes = R.drawable.ic_fullscreen,
                iconTone = SettingIconTone.Appearance,
                checked = settings.ignoreDisplayCutout,
                tag = TAG_SETTINGS_IGNORE_CUTOUT,
                shapes = ListItemDefaults.segmentedShapes(index = 5, count = 6),
                onCheckedChange = { onChange(settings.copy(ignoreDisplayCutout = it)) },
            )
        }
    }

    val languageSection: @Composable (Boolean) -> Unit = { showHeader ->
        if (showHeader) SectionHeader(stringResource(R.string.settings_section_language))
        SegmentedGroup {
            ChoiceRow(
                label = stringResource(R.string.settings_language),
                current = stringResource(languageLabel(settings.language)),
                iconRes = R.drawable.ic_translate,
                iconTone = SettingIconTone.Language,
                tag = TAG_SETTINGS_LANGUAGE,
                shapes = ListItemDefaults.segmentedShapes(index = 0, count = 1),
                options = AppLanguage.entries.map { it to stringResource(languageLabel(it)) },
                onSelect = { onChange(settings.copy(language = it)) },
            )
        }
    }

    val behaviorSection: @Composable (Boolean) -> Unit = { showHeader ->
        if (showHeader) SectionHeader(stringResource(R.string.settings_section_behavior))
        SegmentedGroup {
            DefaultColumnsRow(
                label = stringResource(R.string.settings_columns_portrait),
                iconRes = R.drawable.ic_stay_current_portrait,
                iconTone = SettingIconTone.Behavior,
                tag = TAG_SETTINGS_COLUMNS_PORTRAIT,
                shapes = ListItemDefaults.segmentedShapes(index = 0, count = 2),
                current = settings.portraitDefaultColumns,
                portrait = true,
                onSelect = { onChange(settings.copy(portraitDefaultColumns = it)) },
            )
            DefaultColumnsRow(
                label = stringResource(R.string.settings_columns_landscape),
                iconRes = R.drawable.ic_stay_current_landscape,
                iconTone = SettingIconTone.Behavior,
                tag = TAG_SETTINGS_COLUMNS_LANDSCAPE,
                shapes = ListItemDefaults.segmentedShapes(index = 1, count = 2),
                current = settings.landscapeDefaultColumns,
                portrait = false,
                onSelect = { onChange(settings.copy(landscapeDefaultColumns = it)) },
            )
        }
        Note(stringResource(R.string.settings_columns_note))
        SegmentedGroup {
            SwitchRow(
                label = stringResource(R.string.settings_predictive_back),
                description = stringResource(R.string.settings_predictive_back_desc),
                iconRes = R.drawable.ic_dynamic_feed,
                iconTone = SettingIconTone.Behavior,
                checked = settings.predictiveBackAnimation,
                tag = TAG_SETTINGS_PREDICTIVE_BACK,
                shapes = ListItemDefaults.segmentedShapes(index = 0, count = 4),
                onCheckedChange = { onChange(settings.copy(predictiveBackAnimation = it)) },
            )
            val preferredHz = settings.preferredRefreshRateHz
            val refreshCurrent = when {
                preferredHz != null ->
                    stringResource(R.string.settings_refresh_rate_hz, preferredHz)
                supportedRefreshRates.size == 1 ->
                    stringResource(R.string.settings_refresh_rate_system_current, supportedRefreshRates.first())
                else -> stringResource(R.string.settings_refresh_rate_system)
            }
            val refreshOptions: List<Pair<Int?, String>> =
                listOf<Pair<Int?, String>>(null to stringResource(R.string.settings_refresh_rate_system)) +
                    supportedRefreshRates.map { hz ->
                        hz to stringResource(R.string.settings_refresh_rate_hz, hz)
                    }
            ChoiceRow(
                label = stringResource(R.string.settings_refresh_rate),
                current = refreshCurrent,
                iconRes = R.drawable.ic_speed,
                iconTone = SettingIconTone.Behavior,
                tag = TAG_SETTINGS_REFRESH_RATE,
                shapes = ListItemDefaults.segmentedShapes(index = 1, count = 4),
                options = refreshOptions,
                enabled = supportedRefreshRates.size > 1 || preferredHz != null,
                onSelect = { onChange(settings.copy(preferredRefreshRateHz = it)) },
            )
            ActionRow(
                label = stringResource(R.string.settings_battery_optimization),
                description = stringResource(
                    if (effectiveBatteryIgnored) {
                        R.string.settings_battery_optimization_ignored
                    } else {
                        R.string.settings_battery_optimization_restricted
                    },
                ),
                iconRes = R.drawable.ic_bolt,
                iconTone = SettingIconTone.Behavior,
                tag = TAG_SETTINGS_BATTERY_OPTIMIZATION,
                shapes = ListItemDefaults.segmentedShapes(index = 2, count = 4),
                onClick = {
                    if (onRequestBatteryOptimization != null) {
                        onRequestBatteryOptimization()
                    } else {
                        openBatteryOptimizationRequest(context, openFailedMessage)
                    }
                },
            )
            val vendorLabel = remember(deviceManufacturer) { dontKillMyAppVendorLabel(deviceManufacturer) }
            val dkmaUrl = remember(deviceManufacturer) { dontKillMyAppUrlFor(deviceManufacturer) }
            ActionRow(
                label = stringResource(R.string.settings_dont_kill_my_app),
                description = if (vendorLabel != null) {
                    stringResource(R.string.settings_dont_kill_my_app_vendor_desc, vendorLabel)
                } else {
                    stringResource(R.string.settings_dont_kill_my_app_generic_desc)
                },
                iconRes = R.drawable.ic_open_in_new,
                iconTone = SettingIconTone.Behavior,
                tag = TAG_SETTINGS_DONT_KILL_MY_APP,
                shapes = ListItemDefaults.segmentedShapes(index = 3, count = 4),
                onClick = { openExternalUrl(context, dkmaUrl, openFailedMessage) },
            )
        }
    }

    val storageSection: @Composable (Boolean) -> Unit = { showHeader ->
        if (showHeader) SectionHeader(stringResource(R.string.settings_section_storage))
        SegmentedGroup {
            SwitchRow(
                label = stringResource(R.string.settings_disk_cache_auto_clean),
                description = stringResource(R.string.settings_disk_cache_auto_clean_desc),
                iconRes = R.drawable.ic_history,
                iconTone = SettingIconTone.Behavior,
                checked = settings.cleanCacheOnLaunch,
                tag = TAG_SETTINGS_DISK_CACHE_AUTO_CLEAN,
                shapes = ListItemDefaults.segmentedShapes(index = 0, count = 3),
                onCheckedChange = { onChange(settings.copy(cleanCacheOnLaunch = it)) },
            )
            ChoiceRow(
                label = stringResource(R.string.settings_disk_cache_limit),
                current = diskCacheLimitLabel(settings.diskCacheLimitMb),
                iconRes = R.drawable.ic_layers,
                iconTone = SettingIconTone.Behavior,
                tag = TAG_SETTINGS_DISK_CACHE_LIMIT,
                shapes = ListItemDefaults.segmentedShapes(index = 1, count = 3),
                options = DiskCacheLimitPresets.optionsMb.map { mb ->
                    mb to diskCacheLimitLabel(mb)
                },
                onSelect = { onChange(settings.copy(diskCacheLimitMb = it)) },
            )
            ActionRow(
                label = stringResource(R.string.settings_clear_share_cache),
                description = cacheDescription,
                iconRes = R.drawable.ic_folder_open,
                iconTone = SettingIconTone.Behavior,
                tag = TAG_SETTINGS_CLEAR_SHARE_CACHE,
                shapes = ListItemDefaults.segmentedShapes(index = 2, count = 3),
                enabled = cacheEnabled,
                onClick = { showClearShareCacheDialog = true },
            )
        }
        Spacer(Modifier.height(16.dp))
        SegmentedGroup {
            ActionRow(
                label = stringResource(R.string.settings_export_backup),
                description = stringResource(
                    R.string.settings_export_backup_desc,
                    customTemplateCount,
                    savedTagCount,
                ),
                iconRes = R.drawable.ic_upload,
                iconTone = SettingIconTone.Behavior,
                tag = TAG_SETTINGS_EXPORT_BACKUP,
                shapes = ListItemDefaults.segmentedShapes(index = 0, count = 3),
                enabled = onExportBackup != null,
                onClick = { onExportBackup?.invoke() },
            )
            ActionRow(
                label = stringResource(R.string.settings_import_backup),
                description = stringResource(R.string.settings_import_backup_desc),
                iconRes = R.drawable.ic_download,
                iconTone = SettingIconTone.Behavior,
                tag = TAG_SETTINGS_IMPORT_BACKUP,
                shapes = ListItemDefaults.segmentedShapes(index = 1, count = 3),
                enabled = onImportBackup != null,
                onClick = { onImportBackup?.invoke() },
            )
            ActionRow(
                label = resetLabel,
                description = stringResource(R.string.settings_reset_desc),
                iconRes = R.drawable.ic_restart_alt,
                iconTone = SettingIconTone.Danger,
                tag = TAG_SETTINGS_RESET,
                shapes = ListItemDefaults.segmentedShapes(index = 2, count = 3),
                onClick = { showResetDialog = true },
            )
        }
    }

    val aboutSection: @Composable (Boolean) -> Unit = { showHeader ->
        if (showHeader) SectionHeader(stringResource(R.string.settings_section_about))
        SegmentedGroup {
            val versionValue = if (isDevBuild) {
                "$versionName ($versionCode) · ${stringResource(R.string.settings_dev_suffix)}"
            } else {
                "$versionName ($versionCode)"
            }
            InfoRow(
                label = stringResource(R.string.settings_version),
                value = versionValue,
                iconRes = R.drawable.ic_info,
                iconTone = SettingIconTone.About,
                tag = TAG_SETTINGS_VERSION,
                shapes = ListItemDefaults.segmentedShapes(index = 0, count = 5),
            )
            ActionRow(
                label = stringResource(R.string.settings_repo),
                description = stringResource(R.string.settings_repo_desc),
                iconRes = R.drawable.ic_code,
                iconTone = SettingIconTone.About,
                tag = TAG_SETTINGS_REPO,
                shapes = ListItemDefaults.segmentedShapes(index = 1, count = 5),
                onClick = { openExternalUrl(context, URL_REPO, openFailedMessage) },
            )
            ActionRow(
                label = stringResource(R.string.settings_release),
                description = stringResource(R.string.settings_release_desc),
                iconRes = R.drawable.ic_new_releases,
                iconTone = SettingIconTone.About,
                tag = TAG_SETTINGS_RELEASE,
                shapes = ListItemDefaults.segmentedShapes(index = 2, count = 5),
                onClick = { openExternalUrl(context, URL_RELEASES, openFailedMessage) },
            )
            ActionRow(
                label = stringResource(R.string.settings_author),
                description = AUTHOR,
                iconRes = R.drawable.ic_person,
                iconTone = SettingIconTone.About,
                tag = TAG_SETTINGS_AUTHOR,
                shapes = ListItemDefaults.segmentedShapes(index = 3, count = 5),
                onClick = { openExternalUrl(context, URL_AUTHOR, openFailedMessage) },
            )
            ActionRow(
                label = stringResource(R.string.settings_licenses),
                description = stringResource(R.string.settings_licenses_desc),
                iconRes = R.drawable.ic_description,
                iconTone = SettingIconTone.About,
                tag = TAG_SETTINGS_LICENSES,
                shapes = ListItemDefaults.segmentedShapes(index = 4, count = 5),
                onClick = onOpenLicenses,
            )
        }
        Spacer(Modifier.height(24.dp))
    }

    PixFoldResponsiveContainer(
        modifier = modifier
            .fillMaxSize()
            .testTag(TAG_SETTINGS_PAGE),
        contentInsets = contentInsets,
    ) { layout ->
        if (layout.isTwoPane) {
            PixFoldTwoPaneScaffold(
                contentInsets = contentInsets,
                header = {
                    PixFoldTopBar(
                        title = stringResource(R.string.settings_title),
                        onBack = onBack,
                        backTag = TAG_SETTINGS_BACK,
                        backCd = backCd,
                        windowInsets = WindowInsets(0, 0, 0, 0),
                    )
                },
                leftBody = {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        SettingsCategory.entries.forEach { cat ->
                            PixFoldPaneNavItem(
                                label = stringResource(settingsCategoryLabel(cat)),
                                selected = selectedCategory == cat,
                                onClick = { selectedCategory = cat },
                                iconRes = settingsCategoryIcon(cat),
                                testTag = settingsCategoryTag(cat),
                            )
                        }
                    }
                },
                rightContent = { _, _ ->
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.TopCenter,
                    ) {
                        Column(
                            modifier = Modifier
                                .widthIn(max = 640.dp)
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 20.dp, vertical = 12.dp),
                        ) {
                            when (selectedCategory) {
                                SettingsCategory.Appearance -> appearanceSection(false)
                                SettingsCategory.Language -> languageSection(false)
                                SettingsCategory.Behavior -> behaviorSection(false)
                                SettingsCategory.Storage -> storageSection(false)
                                SettingsCategory.About -> aboutSection(false)
                            }
                            Spacer(Modifier.height(16.dp))
                        }
                    }
                },
            )
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(contentInsets),
            ) {
                PixFoldTopBar(
                    title = stringResource(R.string.settings_title),
                    onBack = onBack,
                    backTag = TAG_SETTINGS_BACK,
                    backCd = backCd,
                    windowInsets = WindowInsets(0, 0, 0, 0),
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp),
                ) {
                    appearanceSection(true)
                    languageSection(true)
                    behaviorSection(true)
                    storageSection(true)
                    aboutSection(true)
                }
            }
        }
    }

    if (showClearShareCacheDialog && onClearShareCache != null) {
        PixFoldConfirmDialog(
            onDismissRequest = { showClearShareCacheDialog = false },
            title = stringResource(R.string.settings_clear_share_cache_title),
            body = stringResource(R.string.settings_clear_share_cache_body),
            confirmText = stringResource(R.string.settings_clear_share_cache_confirm),
            onConfirm = {
                showClearShareCacheDialog = false
                if (!clearingShareCache) {
                    clearingShareCache = true
                    coroutineScope.launch {
                        val freed = try {
                            onClearShareCache()
                        } finally {
                            clearingShareCache = false
                        }
                        clearedFeedback = freed
                        currentCacheStats = SharedImportsCacheStats(
                            fileCount = (currentCacheStats.fileCount - freed.fileCount).coerceAtLeast(0),
                            totalBytes = (currentCacheStats.totalBytes - freed.totalBytes).coerceAtLeast(0L),
                        )
                    }
                }
            },
            dismissText = stringResource(R.string.settings_reset_cancel),
            isDangerous = true,
            confirmTag = TAG_SETTINGS_CLEAR_SHARE_CACHE_CONFIRM,
            modifier = Modifier.testTag(TAG_SETTINGS_CLEAR_SHARE_CACHE_DIALOG),
        )
    }

    if (showResetDialog) {
        val canClearTemplates = customTemplateCount > 0
        val canClearTags = savedTagCount > 0 || recentTagCount > 0
        PixFoldDialog(
            onDismissRequest = { showResetDialog = false },
            title = stringResource(R.string.settings_reset_title),
            modifier = Modifier.testTag(TAG_SETTINGS_RESET_DIALOG),
            confirmButton = {
                Button(
                    onClick = {
                        showResetDialog = false
                        // 默认全部重置应用设置（含语言与两向默认列数），仅在显式勾选时清空模板或标签库。
                        onChange(PixFoldSettings())
                        onResetWithOptions?.invoke(
                            ConfigResetOptions(
                                clearCustomTemplates = resetClearTemplates && canClearTemplates,
                                clearTagLibrary = resetClearTags && canClearTags,
                            ),
                        )
                    },
                    shapes = ButtonDefaults.shapes(),
                    colors = dangerActionButtonColors(),
                    modifier = Modifier.testTag(TAG_SETTINGS_RESET_CONFIRM),
                ) {
                    Text(text = stringResource(R.string.settings_reset_confirm))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showResetDialog = false },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(text = stringResource(R.string.settings_reset_cancel))
                }
            },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DialogBody(stringResource(R.string.settings_reset_body))
                ResetOptionCheckboxRow(
                    label = stringResource(R.string.settings_reset_clear_templates, customTemplateCount),
                    checked = resetClearTemplates && canClearTemplates,
                    enabled = canClearTemplates,
                    tag = TAG_SETTINGS_RESET_CLEAR_TEMPLATES,
                    onCheckedChange = { resetClearTemplates = it },
                )
                ResetOptionCheckboxRow(
                    label = stringResource(R.string.settings_reset_clear_tags, savedTagCount),
                    checked = resetClearTags && canClearTags,
                    enabled = canClearTags,
                    tag = TAG_SETTINGS_RESET_CLEAR_TAGS,
                    onCheckedChange = { resetClearTags = it },
                )
            }
        }
    }

    if (importPreview != null) {
        val formattedDate = remember(importPreview.exportedAtEpochMs) {
            if (importPreview.exportedAtEpochMs > 0L) {
                DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
                    .format(Date(importPreview.exportedAtEpochMs))
            } else {
                "—"
            }
        }
        PixFoldDialog(
            onDismissRequest = onDismissImportPreview,
            title = stringResource(R.string.settings_import_preview_title),
            modifier = Modifier.testTag(TAG_SETTINGS_IMPORT_PREVIEW_DIALOG),
            confirmButton = {
                Button(
                    onClick = { onConfirmImportBackup?.invoke(selectedImportMode) },
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.testTag(TAG_SETTINGS_IMPORT_CONFIRM),
                ) {
                    Text(text = stringResource(R.string.settings_import_confirm))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = onDismissImportPreview,
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(text = stringResource(R.string.settings_reset_cancel))
                }
            },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.settings_import_preview_meta, formattedDate),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (importPreview.appVersionName.isNotBlank()) {
                    Text(
                        text = stringResource(R.string.settings_import_preview_version, importPreview.appVersionName),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    text = stringResource(
                        R.string.settings_import_preview_counts,
                        importPreview.templateCount,
                        importPreview.savedTagCount,
                        importPreview.recentTagCount,
                    ),
                    style = MaterialTheme.typography.bodyMediumEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                BookplateSegmentedSwitch(
                    options = listOf(
                        stringResource(R.string.settings_import_mode_merge),
                        stringResource(R.string.settings_import_mode_overwrite),
                    ),
                    selectedIndex = if (selectedImportMode == BackupRestoreMode.MergeKeep) 0 else 1,
                    onSelect = { idx ->
                        selectedImportMode = if (idx == 0) {
                            BackupRestoreMode.MergeKeep
                        } else {
                            BackupRestoreMode.OverwriteAll
                        }
                    },
                    optionTags = listOf(TAG_SETTINGS_IMPORT_MODE_MERGE, TAG_SETTINGS_IMPORT_MODE_OVERWRITE),
                )
                Text(
                    text = stringResource(R.string.settings_import_preview_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    if (importError != null) {
        PixFoldConfirmDialog(
            onDismissRequest = onDismissImportError,
            title = stringResource(R.string.settings_import_error_title),
            body = stringResource(importErrorMessageRes(importError)),
            confirmText = stringResource(android.R.string.ok),
            onConfirm = onDismissImportError,
            modifier = Modifier.testTag(TAG_SETTINGS_IMPORT_ERROR_DIALOG),
        )
    }
}

@Composable
private fun ResetOptionCheckboxRow(
    label: String,
    checked: Boolean,
    enabled: Boolean,
    tag: String,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(
                enabled = enabled,
                role = Role.Checkbox,
                onClick = { onCheckedChange(!checked) },
            )
            .semantics(mergeDescendants = true) {
                toggleableState = ToggleableState(checked)
            }
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = null,
            enabled = enabled,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = if (enabled) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onSurface.copy(alpha = DISABLED_CONTENT_ALPHA)
            },
            modifier = Modifier.weight(1f),
        )
    }
}

private fun importErrorMessageRes(error: BackupDecodeError): Int = when (error) {
    BackupDecodeError.TooLarge -> R.string.settings_import_error_too_large
    BackupDecodeError.InvalidJson -> R.string.settings_import_error_invalid_json
    BackupDecodeError.UnsupportedSchema -> R.string.settings_import_error_unsupported_schema
    BackupDecodeError.InvalidStructure -> R.string.settings_import_error_invalid_structure
    BackupDecodeError.ReadFailed -> R.string.settings_import_error_read_failed
}

private fun settingsCategoryLabel(category: SettingsCategory): Int = when (category) {
    SettingsCategory.Appearance -> R.string.settings_section_appearance
    SettingsCategory.Language -> R.string.settings_section_language
    SettingsCategory.Behavior -> R.string.settings_section_behavior
    SettingsCategory.Storage -> R.string.settings_section_storage
    SettingsCategory.About -> R.string.settings_section_about
}

@DrawableRes
private fun settingsCategoryIcon(category: SettingsCategory): Int = when (category) {
    SettingsCategory.Appearance -> R.drawable.ic_palette
    SettingsCategory.Language -> R.drawable.ic_translate
    SettingsCategory.Behavior -> R.drawable.ic_tune
    SettingsCategory.Storage -> R.drawable.ic_folder_open
    SettingsCategory.About -> R.drawable.ic_info
}

// ---------------- 组件 ----------------

private enum class SettingIconTone {
    Appearance,
    Language,
    Behavior,
    About,
    Danger,
}

@Composable
private fun SettingLeadingIcon(
    @DrawableRes iconRes: Int,
    tone: SettingIconTone,
    enabled: Boolean = true,
) {
    val scheme = MaterialTheme.colorScheme
    val (baseContainer, baseContent) = when (tone) {
        SettingIconTone.Appearance -> scheme.primaryContainer to scheme.onPrimaryContainer
        SettingIconTone.Language -> scheme.tertiaryContainer to scheme.onTertiaryContainer
        SettingIconTone.Behavior -> scheme.secondaryContainer to scheme.onSecondaryContainer
        SettingIconTone.About -> {
            val container = if (LocalIsPureBlack.current) {
                scheme.surfaceVariant
            } else {
                scheme.surfaceContainerHigh
            }
            container to scheme.onSurfaceVariant
        }
        SettingIconTone.Danger -> scheme.errorContainer to scheme.onErrorContainer
    }
    val containerColor = if (enabled) baseContainer else baseContainer.copy(alpha = DISABLED_CONTENT_ALPHA)
    val contentColor = if (enabled) baseContent else baseContent.copy(alpha = DISABLED_CONTENT_ALPHA)

    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(containerColor),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun SectionHeader(text: String, first: Boolean = false) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmallEmphasized,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(
            start = 12.dp,
            top = if (first) 10.dp else 24.dp,
            bottom = 10.dp,
        ),
    )
}

@Composable
private fun SegmentedGroup(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
        content = content,
    )
}

@Composable
private fun Note(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 14.dp),
    )
}

/**
 * 主题三态相连切换组（M3E Connected Toggle Group）。
 *
 * 使用 `Row(spacedBy(ConnectedSpaceBetween))` + 等权 `weight(1f)` + `IntrinsicSize.Min`，
 * 避免 `ButtonGroup` 在 361dp × 1.3x 字号下折叠进溢出菜单；英文 "Follow system" 在 1.3x
 * 下允许两行居中换行，三颗按钮始终等高且满足 `>= 48.dp` 触控高度。
 */
@Composable
private fun ThemeModeToggleGroup(
    current: ThemeMode,
    onSelect: (ThemeMode) -> Unit,
) {
    val modes = ThemeMode.entries
    val groupCd = stringResource(R.string.settings_theme_mode)
    val transitionController = LocalThemeTransitionController.current
    val colors = FilledTonalToggleButtonDefaults.colors(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        checkedContainerColor = MaterialTheme.colorScheme.primaryContainer,
        checkedContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .padding(bottom = 14.dp)
            .semantics { contentDescription = groupCd },
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
    ) {
        modes.forEachIndexed { index, mode ->
            val checked = current == mode
            val label = stringResource(themeModeLabel(mode))
            var buttonCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
            val shapes = when (index) {
                0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                modes.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
            }
            FilledTonalToggleButton(
                checked = checked,
                onCheckedChange = {
                    transitionController?.recordOriginFrom(buttonCoords)
                    onSelect(mode)
                },
                shapes = shapes,
                colors = colors,
                border = if (!checked) pixFoldSurfaceBorder() else null,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .heightIn(min = 60.dp)
                    .onGloballyPositioned { buttonCoords = it }
                    .testTag(themeOptionTag(mode)),
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        painter = painterResource(themeModeIcon(mode, checked = checked)),
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = label,
                        style = if (checked) {
                            MaterialTheme.typography.labelLargeEmphasized
                        } else {
                            MaterialTheme.typography.labelLarge
                        },
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** 24dp `Cookie9Sided` 有机形状强调色实时色块。 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun AccentSwatch(
    choice: AccentChoice,
    modifier: Modifier = Modifier,
) {
    val swatchColor = if (choice == AccentChoice.System) {
        MaterialTheme.colorScheme.primary
    } else {
        AccentPresets.seedOf(choice)
    }
    val shape = MaterialShapes.Cookie9Sided.toShape()
    Box(
        modifier = modifier
            .size(24.dp)
            .clip(shape)
            .background(swatchColor)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape),
    )
}

@Composable
private fun SwitchRow(
    label: String,
    description: String,
    @DrawableRes iconRes: Int,
    iconTone: SettingIconTone,
    checked: Boolean,
    tag: String,
    shapes: ListItemShapes,
    onCheckedChange: (Boolean) -> Unit,
    recordThemeTransitionOrigin: Boolean = false,
) {
    val transitionController = LocalThemeTransitionController.current
    var rowCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }

    PixFoldSegmentedItem(
        onClick = {
            if (recordThemeTransitionOrigin) {
                transitionController?.recordOriginFrom(rowCoords)
            }
            onCheckedChange(!checked)
        },
        shapes = shapes,
        contentPadding = SETTINGS_ROW_PADDING,
        modifier = Modifier
            .fillMaxWidth()
            .onGloballyPositioned { rowCoords = it }
            .testTag(tag)
            .semantics {
                contentDescription = label
                role = Role.Switch
                toggleableState = ToggleableState(checked)
            },
        leadingContent = {
            SettingLeadingIcon(iconRes = iconRes, tone = iconTone)
        },
        supportingContent = {
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        trailingContent = {
            // onCheckedChange = null 交由整行统一承载点击与无障碍语义，避免 TalkBack 报重复节点。
            Switch(
                checked = checked,
                onCheckedChange = null,
                thumbContent = if (checked) {
                    {
                        Icon(
                            painter = painterResource(R.drawable.ic_check),
                            contentDescription = null,
                            modifier = Modifier.size(SwitchDefaults.IconSize),
                        )
                    }
                } else {
                    null
                },
            )
        },
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

/**
 * 多选一:点击从行尾弹出右侧 M3E 悬浮下拉菜单选择。
 *
 * `enabled = false` 时**整行置灰且不可点开** —— 用于如实反映"该设置在当前组合下无效"。
 */
@Composable
private fun <T> ChoiceRow(
    label: String,
    current: String,
    @DrawableRes iconRes: Int,
    iconTone: SettingIconTone,
    tag: String,
    shapes: ListItemShapes,
    options: List<Pair<T, String>>,
    onSelect: (T) -> Unit,
    enabled: Boolean = true,
    recordThemeTransitionOrigin: Boolean = false,
    trailingPreview: (@Composable () -> Unit)? = null,
    optionLeading: (@Composable (option: T, isSelected: Boolean) -> Unit)? = null,
) {
    var open by remember { mutableStateOf(false) }
    val transitionController = LocalThemeTransitionController.current
    var rowCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }

    val labelColor = if (enabled) {
        MaterialTheme.colorScheme.onSurface
    } else {
        MaterialTheme.colorScheme.onSurface.copy(alpha = DISABLED_CONTENT_ALPHA)
    }
    val valueColor = if (enabled) {
        MaterialTheme.colorScheme.onSurfaceVariant
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = DISABLED_CONTENT_ALPHA)
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .onGloballyPositioned { rowCoords = it },
    ) {
        PixFoldSegmentedItem(
            onClick = { open = true },
            shapes = shapes,
            enabled = enabled,
            contentPadding = SETTINGS_ROW_PADDING,
            modifier = Modifier
                .fillMaxWidth()
                .testTag(tag)
                .semantics { contentDescription = label },
            leadingContent = {
                SettingLeadingIcon(
                    iconRes = iconRes,
                    tone = iconTone,
                    enabled = enabled,
                )
            },
            supportingContent = {
                Text(
                    text = current,
                    style = MaterialTheme.typography.bodyMedium,
                    color = valueColor,
                )
            },
            trailingContent = {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (trailingPreview != null) {
                        trailingPreview()
                    }
                    Icon(
                        painter = painterResource(R.drawable.ic_chevron_right),
                        contentDescription = null,
                        tint = valueColor,
                        modifier = Modifier.size(20.dp),
                    )
                }
            },
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleMedium,
                color = labelColor,
            )
        }

        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .size(0.dp),
        ) {
            val isPureBlack = LocalIsPureBlack.current
            DropdownMenu(
                expanded = open && enabled,
                onDismissRequest = { open = false },
                offset = DpOffset(x = 0.dp, y = 4.dp),
                shape = MaterialTheme.shapes.largeIncreased,
                containerColor = choiceMenuContainerColor(),
                tonalElevation = if (isPureBlack) 0.dp else 6.dp,
                shadowElevation = 8.dp,
                border = pixFoldSurfaceBorder(),
                modifier = Modifier
                    .widthIn(min = CHOICE_MENU_MIN_WIDTH, max = CHOICE_MENU_MAX_WIDTH)
                    .testTag(TAG_CHOICE_DIALOG),
            ) {
                SettingsChoiceMenuOptions(
                    options = options,
                    current = current,
                    tag = tag,
                    onSelect = { selectedValue ->
                        open = false
                        if (recordThemeTransitionOrigin) {
                            transitionController?.recordOriginFrom(rowCoords)
                        }
                        onSelect(selectedValue)
                    },
                    optionLeading = optionLeading,
                )
            }
        }
    }
}

@Composable
internal fun choiceMenuContainerColor(): Color = MaterialTheme.colorScheme.surfaceContainerHigh

@Composable
internal fun PaletteDotsPreview(
    seedArgb: Int,
    dark: Boolean,
    style: ColorStyle,
    spec: ColorSpecVersion,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onSelectedPill: Boolean = false,
) {
    val dots = remember(seedArgb, dark, style, spec) {
        val scheme = ColorSchemes.fromSeed(
            seedArgb = seedArgb,
            dark = dark,
            style = style,
            spec = spec,
        )
        listOf(scheme.primary, scheme.secondary, scheme.tertiary)
    }
    val borderWidth = if (onSelectedPill) PALETTE_DOT_SELECTED_BORDER else PALETTE_DOT_DEFAULT_BORDER
    val borderColor = if (onSelectedPill) {
        MaterialTheme.colorScheme.onPrimaryFixed.copy(alpha = PALETTE_DOT_SELECTED_BORDER_ALPHA)
    } else {
        MaterialTheme.colorScheme.onSurface.copy(alpha = PALETTE_DOT_DEFAULT_BORDER_ALPHA)
    }
    Row(
        modifier = modifier.alpha(if (enabled) 1f else DISABLED_CONTENT_ALPHA),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        dots.forEach { dotColor ->
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(dotColor)
                    .border(
                        width = borderWidth,
                        color = borderColor,
                        shape = CircleShape,
                    ),
            )
        }
    }
}

@Composable
internal fun <T> SettingsChoiceMenuOptions(
    options: List<Pair<T, String>>,
    current: String,
    tag: String,
    onSelect: (T) -> Unit,
    optionLeading: (@Composable (option: T, isSelected: Boolean) -> Unit)? = null,
) {
    options.forEachIndexed { index, (value, text) ->
        val isSelected = text == current
        Surface(
            onClick = { onSelect(value) },
            shape = MaterialTheme.shapes.large,
            color = if (isSelected) {
                MaterialTheme.colorScheme.primaryFixed
            } else {
                Color.Transparent
            },
            contentColor = if (isSelected) {
                MaterialTheme.colorScheme.onPrimaryFixed
            } else {
                MaterialTheme.colorScheme.onSurface
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 1.dp)
                .testTag(choiceOptionTag("$tag-$index"))
                .semantics {
                    selected = isSelected
                    contentDescription = text
                },
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (optionLeading != null) {
                    optionLeading(value, isSelected)
                }
                Text(
                    text = text,
                    style = if (isSelected) {
                        MaterialTheme.typography.titleSmallEmphasized
                    } else {
                        MaterialTheme.typography.bodyLarge
                    },
                    modifier = Modifier.weight(1f),
                )
                if (isSelected) {
                    Icon(
                        painter = painterResource(R.drawable.ic_check),
                        contentDescription = null,
                        modifier = Modifier
                            .size(18.dp)
                            .testTag(TAG_CHOICE_SELECTED_CHECK),
                    )
                }
            }
        }
    }
}

/**
 * 某一屏幕方向的**默认网格列数**设置项。
 */
@Composable
private fun DefaultColumnsRow(
    label: String,
    @DrawableRes iconRes: Int,
    iconTone: SettingIconTone,
    tag: String,
    shapes: ListItemShapes,
    current: Int?,
    portrait: Boolean,
    onSelect: (Int?) -> Unit,
) {
    val rawWidth = orientationWidth(LocalConfiguration.current, portrait)
    val adaptiveWidth = if (!portrait && rawWidth >= TWO_PANE_MIN_WIDTH) {
        twoPaneRightWidthOf(rawWidth)
    } else {
        rawWidth
    }
    val adaptive = adaptiveColumnCount(adaptiveWidth)
    val adaptiveText = stringResource(R.string.settings_columns_adaptive_value, adaptive)
    val maxColumns = if (portrait) PORTRAIT_MAX_COLUMNS else LANDSCAPE_MAX_COLUMNS
    val numbers = columnOptions(maxColumns, current ?: adaptive)
    val numberTexts = numbers.map { stringResource(R.string.a_cols_cd, it) }

    ChoiceRow(
        label = label,
        current = if (current == null) adaptiveText else stringResource(R.string.a_cols_cd, current),
        iconRes = iconRes,
        iconTone = iconTone,
        tag = tag,
        shapes = shapes,
        options = listOf<Pair<Int?, String>>(null to adaptiveText) +
            numbers.mapIndexed { index, n -> n to numberTexts[index] },
        onSelect = onSelect,
    )
}

@Composable
private fun InfoRow(
    label: String,
    value: String,
    @DrawableRes iconRes: Int,
    iconTone: SettingIconTone,
    tag: String,
    shapes: ListItemShapes,
) {
    PixFoldSegmentedItem(
        shapes = shapes,
        contentPadding = SETTINGS_ROW_PADDING,
        modifier = Modifier
            .fillMaxWidth()
            .testTag(tag)
            .semantics { contentDescription = label },
        leadingContent = {
            SettingLeadingIcon(iconRes = iconRes, tone = iconTone)
        },
        supportingContent = {
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun ActionRow(
    label: String,
    description: String?,
    @DrawableRes iconRes: Int,
    iconTone: SettingIconTone,
    tag: String,
    shapes: ListItemShapes,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    val labelColor = if (enabled) {
        MaterialTheme.colorScheme.onSurface
    } else {
        MaterialTheme.colorScheme.onSurface.copy(alpha = DISABLED_CONTENT_ALPHA)
    }
    val valueColor = if (enabled) {
        MaterialTheme.colorScheme.onSurfaceVariant
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = DISABLED_CONTENT_ALPHA)
    }
    PixFoldSegmentedItem(
        onClick = onClick,
        shapes = shapes,
        enabled = enabled,
        contentPadding = SETTINGS_ROW_PADDING,
        modifier = Modifier
            .fillMaxWidth()
            .testTag(tag)
            .semantics { contentDescription = label },
        leadingContent = {
            SettingLeadingIcon(
                iconRes = iconRes,
                tone = iconTone,
                enabled = enabled,
            )
        },
        supportingContent = description?.let { desc ->
            {
                Text(
                    text = desc,
                    style = MaterialTheme.typography.bodySmall,
                    color = valueColor,
                )
            }
        },
        trailingContent = {
            Icon(
                painter = painterResource(R.drawable.ic_chevron_right),
                contentDescription = null,
                tint = valueColor,
                modifier = Modifier.size(20.dp),
            )
        },
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium,
            color = labelColor,
        )
    }
}

private fun formatShareCacheBytes(bytes: Long): String {
    val safe = bytes.coerceAtLeast(0L)
    return when {
        safe < 1024L -> "$safe B"
        safe < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", safe / 1024.0)
        safe < 1024L * 1024L * 1024L -> String.format(Locale.US, "%.1f MB", safe / (1024.0 * 1024.0))
        else -> String.format(Locale.US, "%.2f GB", safe / (1024.0 * 1024.0 * 1024.0))
    }
}

/**
 * 打开外部链接。
 *
 * **必须处理"无可用应用"**:部分设备/精简系统没有浏览器,
 * `startActivity` 会抛 [android.content.ActivityNotFoundException] ——
 * 不处理就是崩溃。这里捕获后提示并降级(设置页不宜弹出阻塞式错误)。
 */
internal fun openExternalUrl(context: android.content.Context, url: String, failedMessage: String) {
    runCatching {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, url.toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }.onFailure {
        Toast.makeText(context, failedMessage, Toast.LENGTH_SHORT).show()
    }
}

// ---------------- 枚举 -> 文案 / 图标(集中在一处,避免散落) ----------------

private fun themeModeIcon(mode: ThemeMode, checked: Boolean): Int = when (mode) {
    ThemeMode.System -> R.drawable.ic_contrast
    ThemeMode.Light -> if (checked) R.drawable.ic_light_mode_filled else R.drawable.ic_light_mode
    ThemeMode.Dark -> if (checked) R.drawable.ic_dark_mode_filled else R.drawable.ic_dark_mode
}

private fun themeModeLabel(mode: ThemeMode): Int = when (mode) {
    ThemeMode.System -> R.string.settings_theme_system
    ThemeMode.Light -> R.string.settings_theme_light
    ThemeMode.Dark -> R.string.settings_theme_dark
}

private fun accentLabel(choice: AccentChoice): Int = when (choice) {
    AccentChoice.System -> R.string.settings_theme_system
    AccentChoice.Default -> R.string.accent_default
    AccentChoice.Blue -> R.string.accent_blue
    AccentChoice.Green -> R.string.accent_green
    AccentChoice.Purple -> R.string.accent_purple
    AccentChoice.Orange -> R.string.accent_orange
    AccentChoice.Pink -> R.string.accent_pink
}

internal fun colorStyleLabel(style: ColorStyle): Int = when (style) {
    ColorStyle.TonalSpot -> R.string.style_tonal_spot
    ColorStyle.Vibrant -> R.string.style_vibrant
    ColorStyle.Expressive -> R.string.style_expressive
    ColorStyle.Neutral -> R.string.style_neutral
    ColorStyle.Monochrome -> R.string.style_monochrome
    ColorStyle.Fidelity -> R.string.style_fidelity
    ColorStyle.Content -> R.string.style_content
    ColorStyle.Rainbow -> R.string.style_rainbow
    ColorStyle.FruitSalad -> R.string.style_fruit_salad
    ColorStyle.Cmf -> R.string.style_cmf
}

private fun colorSpecLabel(spec: ColorSpecVersion): Int = when (spec) {
    ColorSpecVersion.V2021 -> R.string.spec_2021
    ColorSpecVersion.V2025 -> R.string.spec_2025
    ColorSpecVersion.V2026 -> R.string.spec_2026
}

private fun languageLabel(language: AppLanguage): Int = when (language) {
    AppLanguage.System -> R.string.settings_theme_system
    AppLanguage.Chinese -> R.string.language_chinese
    AppLanguage.English -> R.string.language_english
}

@Composable
private fun diskCacheLimitLabel(limitMb: Int?): String = when {
    limitMb == null -> stringResource(R.string.cache_limit_unlimited)
    limitMb >= 1024 && limitMb % 1024 == 0 -> stringResource(R.string.cache_limit_gb, limitMb / 1024)
    else -> stringResource(R.string.cache_limit_mb, limitMb)
}
