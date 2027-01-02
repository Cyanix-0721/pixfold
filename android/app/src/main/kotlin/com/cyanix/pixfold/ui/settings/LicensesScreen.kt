package com.cyanix.pixfold.ui.settings

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cyanix.pixfold.R
import com.cyanix.pixfold.ui.components.PixFoldConfirmDialog
import com.cyanix.pixfold.ui.components.PixFoldResponsiveContainer
import com.cyanix.pixfold.ui.components.PixFoldSegmentedItem
import com.cyanix.pixfold.ui.components.PixFoldStatusPill
import com.cyanix.pixfold.ui.components.PixFoldTopBar
import com.cyanix.pixfold.ui.components.PixFoldTwoPaneScaffold
import com.cyanix.pixfold.ui.theme.pixFoldSurfaceBorder
import com.mikepenz.aboutlibraries.Libs
import com.mikepenz.aboutlibraries.entity.Library
import com.mikepenz.aboutlibraries.ui.compose.m3.LibrariesContainer
import com.mikepenz.aboutlibraries.ui.compose.produceLibraries
import com.cyanix.pixfold.ui.theme.pixFoldSafeDrawingInsets

const val TAG_LICENSES_PAGE = "licenses-page"
const val TAG_LICENSES_BACK = "licenses-back"
const val TAG_LICENSES_OWN = "licenses-own"
const val TAG_LICENSES_ICONS = "licenses-icons"
const val TAG_LICENSES_LIST = "licenses-list"
const val TAG_LICENSES_DIALOG = "licenses-dialog"
const val TAG_LICENSES_DIALOG_CONFIRM = "licenses-dialog-confirm"

/** 许可更正说明(见下方"为什么需要它")。 */
const val TAG_LICENSES_CORRECTION = "licenses-correction"

/** 静态页头行 38dp 圆形图标徽章。 */
const val TAG_LICENSES_OWN_ICON = "licenses-own-icon"
const val TAG_LICENSES_CORRECTION_ICON = "licenses-correction-icon"
const val TAG_LICENSES_ICONS_ICON = "licenses-icons-icon"

/** 第三方组件区标题旁的已加载库数量胶囊。 */
const val TAG_LICENSES_THIRD_PARTY_COUNT = "licenses-third-party-count"

/** 第三方组件行尾的版本号胶囊。 */
const val TAG_LICENSES_VERSION_PILL = "licenses-version-pill"

/** 本项目自身的许可(MIT)—— 与仓库根 `LICENSE` 一致。 */
private const val OWN_LICENSE_NAME = "MIT License"
private const val OWN_COPYRIGHT = "Copyright (c) 2026 Cyanix-0721"
internal const val URL_OWN_LICENSE = "https://github.com/Cyanix-0721/pixfold/blob/main/LICENSE"

/** 图标几何数据的手写说明与仓库链接(它们不在依赖图中,AboutLibraries 收集不到)。 */
private const val ICONS_DESC = "Apache-2.0 · github.com/google/material-design-icons"
internal const val URL_MATERIAL_ICONS = "https://github.com/google/material-design-icons"

private data class PendingLicenseLink(
    val title: String,
    val url: String,
)

/**
 * 解析开源组件可用于外部浏览器跳转的 URL（优先 `website`，其次 `scm.url`，再回退 `license.url`）。
 * 仅接受 `http://` / `https://` 协议，忽略 `scm:git:` 等非网页链接。
 */
internal fun resolveLibraryUrl(library: Library): String? {
    val candidates = sequence {
        yield(library.website)
        yield(library.scm?.url)
        library.licenses.forEach { yield(it.url) }
    }
    return candidates
        .mapNotNull { raw -> raw?.trim()?.takeIf { it.isNotEmpty() } }
        .firstOrNull { url ->
            url.startsWith("http://", ignoreCase = true) ||
                url.startsWith("https://", ignoreCase = true)
        }
}

/**
 * 开源许可页（Material 3 Expressive 顶栏 + 分段列表项）。
 *
 * **两块内容**:
 *  1. **本项目**(MIT) + 许可更正说明 —— 手写，位于 `LibrariesContainer` 的 `header` 槽；
 *  2. **第三方组件** —— 由 [LibrariesContainer] 从 `aboutlibraries` Gradle 插件
 *     生成的 `res/raw/aboutlibraries.json` 自动渲染为 [PixFoldSegmentedItem]。
 *
 * 点击含有效网页链接的条目时弹出简洁确认框询问是否在外部浏览器中打开，不展示长篇许可正文。
 */
@Composable
fun LicensesScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    contentInsets: WindowInsets = pixFoldSafeDrawingInsets(),
    librariesOverride: Libs? = null,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val thanksText = stringResource(R.string.licenses_thanks)
    val ownTitle = stringResource(R.string.licenses_own)
    val thirdPartyTitle = stringResource(R.string.licenses_third_party)
    val correctionTitle = stringResource(R.string.licenses_correction_title)
    val correctionBody = stringResource(R.string.licenses_correction_body)
    val openFailedMessage = stringResource(R.string.settings_open_failed)
    val ownLicenseLine = "$OWN_LICENSE_NAME · $OWN_COPYRIGHT"
    val backLabel = stringResource(R.string.settings_back)

    val librariesJson = remember(librariesOverride) {
        if (librariesOverride != null) {
            null
        } else {
            runCatching {
                resources.openRawResource(R.raw.aboutlibraries)
                    .bufferedReader()
                    .use { it.readText() }
            }.getOrNull()
        }
    }
    val producedLibraries by produceLibraries(librariesJson.orEmpty())
    val libraries = librariesOverride ?: producedLibraries
    val totalLibraries = libraries?.libraries?.size ?: 0

    var pendingLink by remember { mutableStateOf<PendingLicenseLink?>(null) }

    PixFoldResponsiveContainer(
        modifier = modifier
            .fillMaxSize()
            .testTag(TAG_LICENSES_PAGE),
        contentInsets = contentInsets,
    ) { layout ->
        if (layout.isTwoPane) {
            PixFoldTwoPaneScaffold(
                contentInsets = contentInsets,
                header = {
                    PixFoldTopBar(
                        title = stringResource(R.string.licenses_title),
                        onBack = onBack,
                        backTag = TAG_LICENSES_BACK,
                        backCd = backLabel,
                        windowInsets = WindowInsets(0, 0, 0, 0),
                    )
                },
                leftBody = {
                    Box(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                        LicensesHeader(
                            thanks = thanksText,
                            ownTitle = ownTitle,
                            ownLicense = ownLicenseLine,
                            thirdPartyTitle = thirdPartyTitle,
                            totalLibraries = totalLibraries,
                            correctionTitle = correctionTitle,
                            correctionBody = correctionBody,
                            iconsDesc = ICONS_DESC,
                            onOpenOwnLicense = {
                                pendingLink = PendingLicenseLink(title = "PixFold", url = URL_OWN_LICENSE)
                            },
                            onOpenIcons = {
                                pendingLink = PendingLicenseLink(title = "Material Symbols", url = URL_MATERIAL_ICONS)
                            },
                        )
                    }
                },
                rightContent = { _, _ ->
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.TopCenter,
                    ) {
                        LibrariesContainer(
                            libraries = libraries,
                            modifier = Modifier
                                .widthIn(max = 680.dp)
                                .fillMaxSize()
                                .testTag(TAG_LICENSES_LIST),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                            divider = { Spacer(Modifier.height(ListItemDefaults.SegmentedGap)) },
                            onLibraryClick = { lib ->
                                resolveLibraryUrl(lib)?.let { url ->
                                    pendingLink = PendingLicenseLink(title = lib.name, url = url)
                                }
                                true
                            },
                            libraryRow = { index, library, _, _, _ ->
                                val targetUrl = remember(library) { resolveLibraryUrl(library) }
                                ThirdPartyLicenseRow(
                                    library = library,
                                    index = index,
                                    totalCount = totalLibraries.coerceAtLeast(index + 1),
                                    onClick = targetUrl?.let { url ->
                                        { pendingLink = PendingLicenseLink(title = library.name, url = url) }
                                    },
                                )
                            },
                        )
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
                    title = stringResource(R.string.licenses_title),
                    onBack = onBack,
                    backTag = TAG_LICENSES_BACK,
                    backCd = backLabel,
                    windowInsets = WindowInsets(0, 0, 0, 0),
                )

                // ⚠️ **不能**把 LibrariesContainer 放进 Column(verticalScroll):
                // 它自身是 LazyColumn，嵌套会给它无界高度导致运行时崩溃。
                LibrariesContainer(
                    libraries = libraries,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .testTag(TAG_LICENSES_LIST),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    divider = { Spacer(Modifier.height(ListItemDefaults.SegmentedGap)) },
                    onLibraryClick = { lib ->
                        resolveLibraryUrl(lib)?.let { url ->
                            pendingLink = PendingLicenseLink(title = lib.name, url = url)
                        }
                        true
                    },
                    header = {
                        item {
                            LicensesHeader(
                                thanks = thanksText,
                                ownTitle = ownTitle,
                                ownLicense = ownLicenseLine,
                                thirdPartyTitle = thirdPartyTitle,
                                totalLibraries = totalLibraries,
                                correctionTitle = correctionTitle,
                                correctionBody = correctionBody,
                                iconsDesc = ICONS_DESC,
                                onOpenOwnLicense = {
                                    pendingLink = PendingLicenseLink(title = "PixFold", url = URL_OWN_LICENSE)
                                },
                                onOpenIcons = {
                                    pendingLink = PendingLicenseLink(title = "Material Symbols", url = URL_MATERIAL_ICONS)
                                },
                            )
                        }
                    },
                    libraryRow = { index, library, _, _, _ ->
                        val targetUrl = remember(library) { resolveLibraryUrl(library) }
                        ThirdPartyLicenseRow(
                            library = library,
                            index = index,
                            totalCount = totalLibraries.coerceAtLeast(index + 1),
                            onClick = targetUrl?.let { url ->
                                { pendingLink = PendingLicenseLink(title = library.name, url = url) }
                            },
                        )
                    },
                )
            }
        }
    }

    pendingLink?.let { link ->
        PixFoldConfirmDialog(
            onDismissRequest = { pendingLink = null },
            title = link.title,
            body = stringResource(R.string.licenses_open_link_body, link.url),
            confirmText = stringResource(R.string.licenses_open_link_confirm),
            dismissText = stringResource(R.string.licenses_open_link_cancel),
            confirmTag = TAG_LICENSES_DIALOG_CONFIRM,
            modifier = Modifier.testTag(TAG_LICENSES_DIALOG),
            onConfirm = {
                pendingLink = null
                openExternalUrl(context, link.url, openFailedMessage)
            },
        )
    }
}

/**
 * 许可页的**静态页头**(致谢 + 本项目 + 许可更正 + 第三方小节标题)。
 *
 * 水平内边距由外层 `LibrariesContainer(contentPadding = PaddingValues(horizontal = 16.dp))`
 * 统一提供，确保页头与第三方分段列表项左右边界逐像素对齐。
 */
@Composable
private fun LicensesHeader(
    thanks: String,
    ownTitle: String,
    ownLicense: String,
    thirdPartyTitle: String,
    totalLibraries: Int,
    correctionTitle: String,
    correctionBody: String,
    iconsDesc: String,
    onOpenOwnLicense: () -> Unit,
    onOpenIcons: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = thanks,
            style = MaterialTheme.typography.bodyMedium,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp, bottom = 12.dp),
        )
        Text(
            text = ownTitle,
            style = MaterialTheme.typography.titleSmallEmphasized,
            color = scheme.primary,
            modifier = Modifier.padding(start = 12.dp, bottom = 6.dp),
        )
        PixFoldSegmentedItem(
            onClick = onOpenOwnLicense,
            shapes = ListItemDefaults.segmentedShapes(index = 0, count = 1),
            modifier = Modifier
                .fillMaxWidth()
                .testTag(TAG_LICENSES_OWN),
            leadingContent = {
                LicensesLeadingIcon(
                    iconRes = R.drawable.ic_auto_stories,
                    containerColor = scheme.primaryContainer,
                    contentColor = scheme.onPrimaryContainer,
                    modifier = Modifier.testTag(TAG_LICENSES_OWN_ICON),
                )
            },
            supportingContent = {
                Text(
                    text = ownLicense,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
            },
            trailingContent = { LicensesRowChevron() },
        ) {
            Text(
                text = "PixFold",
                style = MaterialTheme.typography.titleSmallEmphasized,
                color = scheme.onSurface,
            )
        }

        // ---- 许可更正与图标几何声明 ----
        Text(
            text = correctionTitle,
            style = MaterialTheme.typography.titleSmallEmphasized,
            color = scheme.primary,
            modifier = Modifier.padding(start = 12.dp, top = 16.dp, bottom = 6.dp),
        )
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
        ) {
            PixFoldSegmentedItem(
                shapes = ListItemDefaults.segmentedShapes(index = 0, count = 2),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(TAG_LICENSES_CORRECTION),
                leadingContent = {
                    LicensesLeadingIcon(
                        iconRes = R.drawable.ic_info,
                        containerColor = scheme.secondaryContainer,
                        contentColor = scheme.onSecondaryContainer,
                        modifier = Modifier.testTag(TAG_LICENSES_CORRECTION_ICON),
                    )
                },
            ) {
                Text(
                    text = correctionBody,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
            }
            PixFoldSegmentedItem(
                onClick = onOpenIcons,
                shapes = ListItemDefaults.segmentedShapes(index = 1, count = 2),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(TAG_LICENSES_ICONS),
                leadingContent = {
                    LicensesLeadingIcon(
                        iconRes = R.drawable.ic_palette,
                        containerColor = scheme.tertiaryContainer,
                        contentColor = scheme.onTertiaryContainer,
                        modifier = Modifier.testTag(TAG_LICENSES_ICONS_ICON),
                    )
                },
                supportingContent = {
                    Text(
                        text = iconsDesc,
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                },
                trailingContent = { LicensesRowChevron() },
            ) {
                Text(
                    text = "Material Symbols",
                    style = MaterialTheme.typography.titleSmallEmphasized,
                    color = scheme.onSurface,
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, top = 16.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = thirdPartyTitle,
                style = MaterialTheme.typography.titleSmallEmphasized,
                color = scheme.primary,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (totalLibraries > 0) {
                PixFoldStatusPill(
                    text = pluralStringResource(
                        R.plurals.licenses_third_party_count,
                        totalLibraries,
                        totalLibraries,
                    ),
                    containerColor = scheme.primaryContainer,
                    contentColor = scheme.onPrimaryContainer,
                    modifier = Modifier.testTag(TAG_LICENSES_THIRD_PARTY_COUNT),
                )
            }
        }
    }
}

@Composable
private fun LicensesLeadingIcon(
    @DrawableRes iconRes: Int,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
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
private fun LicensesRowChevron() {
    Icon(
        painter = painterResource(R.drawable.ic_chevron_right),
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(18.dp),
    )
}

@Composable
private fun ThirdPartyLicenseRow(
    library: Library,
    index: Int,
    totalCount: Int,
    onClick: (() -> Unit)?,
) {
    val authorText = remember(library) {
        library.developers.mapNotNull { it.name?.takeIf(String::isNotBlank) }
            .joinToString(", ")
            .ifBlank { library.organization?.name.orEmpty() }
    }
    val version = library.artifactVersion?.takeIf { it.isNotBlank() }
    val licenseNames = remember(library) {
        library.licenses.map { it.name }.filter { it.isNotBlank() }
    }
    val shapes = ListItemDefaults.segmentedShapes(index = index, count = totalCount)
    val supporting: (@Composable () -> Unit)? = if (authorText.isNotBlank() || licenseNames.isNotEmpty()) {
        {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (authorText.isNotBlank()) {
                    Text(
                        text = authorText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (licenseNames.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        licenseNames.forEach { licenseName ->
                            PixFoldStatusPill(
                                text = licenseName,
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                        }
                    }
                }
            }
        }
    } else {
        null
    }
    val trailing: (@Composable () -> Unit)? = if (version != null || onClick != null) {
        {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (version != null) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        border = pixFoldSurfaceBorder(),
                        modifier = Modifier.testTag(TAG_LICENSES_VERSION_PILL),
                    ) {
                        Text(
                            text = version,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFeatureSettings = "tnum",
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                }
                if (onClick != null) {
                    LicensesRowChevron()
                }
            }
        }
    } else {
        null
    }
    val titleContent: @Composable () -> Unit = {
        Text(
            text = library.name,
            style = MaterialTheme.typography.titleSmallEmphasized,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }

    if (onClick != null) {
        PixFoldSegmentedItem(
            onClick = onClick,
            shapes = shapes,
            modifier = Modifier.fillMaxWidth(),
            supportingContent = supporting,
            trailingContent = trailing,
            content = titleContent,
        )
    } else {
        PixFoldSegmentedItem(
            shapes = shapes,
            modifier = Modifier.fillMaxWidth(),
            supportingContent = supporting,
            trailingContent = trailing,
            content = titleContent,
        )
    }
}
