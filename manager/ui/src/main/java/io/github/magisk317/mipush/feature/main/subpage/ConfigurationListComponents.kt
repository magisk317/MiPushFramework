@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package io.github.magisk317.mipush.feature.main.subpage

import io.github.magisk317.mipush.core.configuration.ConfigSyncStatus
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.magisk317.mipush.core.configuration.ConfigListItem
import io.github.magisk317.mipush.main.viewmodel.ConfigManagerViewModel
import io.github.magisk317.mipush.main.viewmodel.IconLibraryEntry
import io.github.magisk317.mipush.manager.R
import io.github.magisk317.mipush.utils.ConfigDefaults
import io.github.magisk317.uikit.preference.AppArrowItem
import io.github.magisk317.uikit.surface.AppCard
import io.github.magisk317.uikit.surface.AppCircularProgressIndicator
import io.github.magisk317.uikit.surface.AppIcon
import io.github.magisk317.uikit.surface.AppLinearProgressIndicator
import io.github.magisk317.uikit.surface.AppPrimaryButton
import io.github.magisk317.uikit.surface.AppSecondaryButton
import io.github.magisk317.uikit.surface.WorkspaceListItem
import io.github.magisk317.uikit.surface.WorkspaceSearchField
import io.github.magisk317.uikit.text.AppText
import io.github.magisk317.uikit.text.AppTextRole
import io.github.magisk317.uikit.theme.AppColorRole
import io.github.magisk317.uikit.theme.AppShapeRole
import io.github.magisk317.uikit.theme.UiKitStyle
import io.github.magisk317.uikit.theme.appColor
import io.github.magisk317.uikit.theme.appShape
import io.github.magisk317.uikit.theme.currentUiKitStyle
import io.github.magisk317.uikit.theme.spacing
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.File
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal fun LazyListScope.configListHeader(
    uiState: ConfigManagerViewModel.UiState,
    onClickRemoteSource: () -> Unit,
    onUpdateIcons: () -> Unit,
    onChooseDirectory: () -> Unit,
    onImportLocal: () -> Unit,
    onPullRemote: () -> Unit,
    onReload: () -> Unit,
    onQueryChange: (String) -> Unit,
) {
    item {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small),
        ) {
            SettingLinkCard(
                title = stringResource(R.string.config_remote_source_title) +
                    stringResource(R.string.config_remote_source_config_suffix),
                value = if (uiState.remoteSource.accelerator.isBlank()) {
                    stringResource(R.string.config_remote_source_label, uiState.remoteSource.displayName)
                } else {
                    stringResource(
                        R.string.config_remote_source_with_accelerator_label,
                        uiState.remoteSource.displayName,
                        uiState.remoteSource.accelerator,
                    )
                },
                onClick = onClickRemoteSource,
            )
            SettingLinkCard(
                title = stringResource(R.string.config_icon_source_title),
                value = if (uiState.isUpdatingIcons) {
                    stringResource(R.string.config_icons_updating)
                } else {
                    stringResource(
                        R.string.config_icon_source_value,
                        ConfigDefaults.ICON_REMOTE_REPOSITORY,
                    )
                },
                onClick = onUpdateIcons,
            )
            val directoryUri = uiState.directoryUri
            SettingLinkCard(
                title = stringResource(R.string.config_directory_title),
                value = if (directoryUri.isNullOrBlank()) {
                    stringResource(R.string.config_directory_not_selected)
                } else {
                    stringResource(R.string.config_directory_label, directoryUri)
                },
                onClick = onChooseDirectory,
            )
            AppText(
                text = stringResource(
                    R.string.config_last_sync_label,
                    uiState.lastSyncTime.asReadableTime(),
                ),
                role = AppTextRole.BodySmall,
                color = appColor(AppColorRole.OnSurfaceVariant),
            )

            WorkspaceSearchField(
                query = uiState.query,
                placeholder = stringResource(R.string.config_search_placeholder),
                onValueChange = onQueryChange,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small),
            ) {
                AppPrimaryButton(
                    text = stringResource(R.string.config_choose_directory),
                    onClick = onChooseDirectory,
                    modifier = Modifier.weight(1f),
                )
                AppSecondaryButton(
                    text = stringResource(R.string.config_import_local),
                    onClick = onImportLocal,
                    enabled = !uiState.directoryUri.isNullOrBlank(),
                    modifier = Modifier.weight(1f),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small),
            ) {
                AppSecondaryButton(
                    text = stringResource(R.string.config_pull_remote),
                    onClick = onPullRemote,
                    enabled = !uiState.directoryUri.isNullOrBlank() && !uiState.isSyncing,
                    modifier = Modifier.weight(1f),
                )
                AppSecondaryButton(
                    text = stringResource(R.string.config_reload),
                    onClick = onReload,
                    modifier = Modifier.weight(1f),
                )
            }

            ConfigurationSyncProgress(uiState)

            uiState.remoteError?.takeIf { it.isNotBlank() }?.let { error ->
                AppText(
                    text = stringResource(R.string.config_remote_error, error),
                    role = AppTextRole.BodySmall,
                    color = appColor(AppColorRole.Error),
                )
            }
        }
    }
}

@Composable
internal fun ConfigurationSyncProgress(uiState: ConfigManagerViewModel.UiState) {
    if (uiState.isSyncing && uiState.syncTotal > 0) {
        AppLinearProgressIndicator(
            progress = uiState.syncCurrent.toFloat() / uiState.syncTotal.toFloat(),
            modifier = Modifier.fillMaxWidth(),
        )
        AppText(
            text = stringResource(
                R.string.config_sync_progress,
                uiState.syncCurrent,
                uiState.syncTotal,
                uiState.syncPath ?: "",
            ),
            role = AppTextRole.BodySmall,
            color = appColor(AppColorRole.OnSurfaceVariant),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun ConfigListEntry(
    item: ConfigListItem,
    onClick: () -> Unit,
) {
    val (primaryTitle, secondarySubtitle) = remember(item.displayName, item.path) {
        val rawName = item.displayName.removeSuffix(".json")
        val delimiterIndex = rawName.indexOf('_')
        if (delimiterIndex != -1) {
            val prefix = rawName.substring(0, delimiterIndex)
            val suffix = rawName.substring(delimiterIndex + 1)
            // If prefix starts with digit (e.g., 0_基础配置_工具 -> prefix: 0, suffix: 基础配置_工具)
            if (prefix.all { it.isDigit() }) {
                val nextDelimiter = suffix.indexOf('_')
                if (nextDelimiter != -1) {
                    val category = suffix.substring(0, nextDelimiter)
                    val detail = suffix.substring(nextDelimiter + 1)
                    detail to category
                } else {
                    suffix to prefix
                }
            } else {
                suffix to prefix
            }
        } else {
            rawName to item.path
        }
    }

    if (currentUiKitStyle() == UiKitStyle.Miuix) {
        val category = secondarySubtitle.takeUnless { it == item.path || it.all(Char::isDigit) }
        val update = item.local?.lastModified?.takeIf { it > 0L }?.asReadableTime()
            ?: item.remote?.updatedAt.asReadableRemoteTime()
        AppCard(modifier = Modifier.fillMaxWidth()) {
            AppArrowItem(
                title = primaryTitle,
                summary = listOfNotNull(category, update?.substringBefore(' ')).joinToString(" · "),
                miuixIcon = MiuixIcons.Symbol.File,
                trailingContent = {
                    AppText(
                        text = statusLabel(item.status),
                        role = AppTextRole.BodySmall,
                        color = if (item.status == ConfigSyncStatus.INVALID_LOCAL) {
                            appColor(AppColorRole.Error)
                        } else {
                            MiuixTheme.colorScheme.onSurfaceVariantSummary
                        },
                    )
                },
                onClick = onClick,
            )
        }
        return
    }

    val updateTimes = buildString {
        append(
            stringResource(
                R.string.config_item_local,
                item.local?.lastModified.asReadableTime(),
            )
        )
        append('\n')
        append(
            stringResource(
                R.string.config_item_remote,
                item.remote?.updatedAt.asReadableRemoteTime()
                    ?: stringResource(R.string.config_item_remote_missing),
            )
        )
    }

    WorkspaceListItem(
        modifier = Modifier.fillMaxWidth(),
        onClick = onClick,
        leadingContent = {
            AppIcon(
                imageVector = statusIcon(item.status),
                contentDescription = null,
                tint = statusColor(item.status),
            )
        },
        trailingContent = { StatusBadge(item.status) },
    ) {
        AppText(
            text = primaryTitle,
            role = AppTextRole.Subtitle,
            color = appColor(AppColorRole.OnSurface),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        AppText(
            text = secondarySubtitle,
            role = AppTextRole.BodySmall,
            color = appColor(AppColorRole.OnSurfaceVariant),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        AppText(
            text = updateTimes,
            role = AppTextRole.BodySmall,
            color = appColor(AppColorRole.OnSurfaceVariant),
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun SettingLinkCard(
    title: String,
    value: String,
    onClick: () -> Unit,
) {
    AppArrowItem(
        title = title,
        summary = value,
        onClick = onClick,
    )
}

/**
 * One ANIP icon library entry, rendered with the same [WorkspaceListItem] shell used by the
 * configuration list: icon on the left, label / package name / update time on the right.
 */
@Composable
internal fun IconLibraryEntryRow(
    entry: IconLibraryEntry,
    bitmap: ImageBitmap?,
    updatedAtLabel: String,
    modifier: Modifier = Modifier,
) {
    val icon: @Composable () -> Unit = {
        Box(
            modifier = Modifier.size(ICON_ITEM_SIZE),
            contentAlignment = Alignment.Center,
        ) {
            if (bitmap != null) {
                Image(
                    bitmap = bitmap,
                    contentDescription = entry.label,
                    modifier = Modifier.size(ICON_ITEM_SIZE),
                    colorFilter = if (currentUiKitStyle() == UiKitStyle.Miuix) {
                        ColorFilter.tint(MiuixTheme.colorScheme.onSurface)
                    } else null,
                )
            } else {
                AppCircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                )
            }
        }
    }
    if (currentUiKitStyle() == UiKitStyle.Miuix) {
        AppCard(modifier = modifier.fillMaxWidth()) {
            BasicComponent(
                title = entry.label.ifBlank { entry.packageName },
                summary = buildList {
                    if (entry.label.isNotBlank()) add(entry.packageName)
                    if (updatedAtLabel.isNotBlank()) add(updatedAtLabel)
                    if (entry.overlay) add(stringResource(R.string.icon_item_overlay))
                }.joinToString("\n").ifBlank { null },
                startAction = { Box(Modifier.padding(end = 12.dp)) { icon() } },
            )
        }
        return
    }

    WorkspaceListItem(
        modifier = modifier.fillMaxWidth(),
        onClick = {},
        leadingContent = icon,
        trailingContent = {
            if (entry.overlay) {
                AppText(
                    text = stringResource(R.string.icon_item_overlay),
                    role = AppTextRole.Footnote,
                    color = appColor(AppColorRole.OnSurfaceVariant),
                )
            }
        },
    ) {
        AppText(
            text = entry.label.ifBlank { entry.packageName },
            role = AppTextRole.Subtitle,
            color = appColor(AppColorRole.OnSurface),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        AppText(
            text = entry.packageName,
            role = AppTextRole.BodySmall,
            color = appColor(AppColorRole.OnSurfaceVariant),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        AppText(
            text = updatedAtLabel,
            role = AppTextRole.BodySmall,
            color = appColor(AppColorRole.OnSurfaceVariant),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

internal fun formatIconUpdateTime(epochMillis: Long?): String {
    if (epochMillis == null || epochMillis <= 0L) return "--"
    return SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(epochMillis))
}

/**
 * Sticky header shown above each icon-library category (app / game / system) when the list is
 * flattened into the page-level LazyColumn.
 */
@Composable
internal fun CategoryHeader(
    label: String,
    count: Int,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle)
            .padding(
                start = MaterialTheme.spacing.medium,
                end = MaterialTheme.spacing.medium,
                top = MaterialTheme.spacing.small,
                bottom = MaterialTheme.spacing.small,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small),
    ) {
        Box(
            modifier = Modifier
                .size(width = 3.dp, height = 16.dp)
                .background(appColor(AppColorRole.Primary), appShape(AppShapeRole.Small)),
        )
        AppText(
            text = label,
            role = AppTextRole.Footnote,
            color = appColor(AppColorRole.Primary),
        )
        AppText(
            text = count.toString(),
            role = AppTextRole.Footnote,
            color = appColor(AppColorRole.OnSurfaceVariant),
        )
        Spacer(Modifier.weight(1f))
        AppIcon(
            imageVector = if (expanded) {
                Icons.Filled.KeyboardArrowUp
            } else {
                Icons.Filled.KeyboardArrowDown
            },
            contentDescription = null,
            tint = appColor(AppColorRole.OnSurfaceVariant),
        )
    }
}

/** Maps the wire category key to a localized label; falls back to the raw key. */
internal fun iconCategoryLabel(category: String): String = when (category) {
    "app" -> "应用"
    "game" -> "游戏"
    "system" -> "系统"
    else -> category
}

private val ICON_ITEM_SIZE = 40.dp
