package io.github.magisk317.mipush.feature.main.subpage

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.magisk317.mipush.core.configuration.ConfigListItem
import io.github.magisk317.mipush.feature.ui.component.RefreshableLazyColumn
import io.github.magisk317.mipush.main.viewmodel.ConfigManagerViewModel
import io.github.magisk317.mipush.manager.R
import io.github.magisk317.mipush.utils.ConfigDefaults
import io.github.magisk317.uikit.preference.AppArrowItem
import io.github.magisk317.uikit.surface.MiuixListMessage
import io.github.magisk317.uikit.surface.MiuixListScaffold
import io.github.magisk317.uikit.surface.SearchOverlayState
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassBottomSheet
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassSegmentedTabRow
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.CloudFill
import top.yukonga.miuix.kmp.icon.symbol.Download
import top.yukonga.miuix.kmp.icon.symbol.Folder
import top.yukonga.miuix.kmp.icon.symbol.Import
import top.yukonga.miuix.kmp.icon.symbol.Photos
import top.yukonga.miuix.kmp.icon.symbol.Tune
import top.yukonga.miuix.kmp.symbol.Symbol
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun ConfigurationsMiuix(
    search: SearchOverlayState,
    state: ConfigManagerViewModel.UiState,
    viewModel: ConfigManagerViewModel,
    files: List<ConfigListItem>,
    listState: LazyListState,
    onBack: (() -> Unit)?,
    onOpenEditor: (String) -> Unit,
    onEditSource: () -> Unit,
    onChooseDirectory: () -> Unit,
    onImport: () -> Unit,
) {
    var showIcons by rememberSaveable { mutableStateOf(false) }
    var showSources by rememberSaveable { mutableStateOf(false) }
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val scope = rememberCoroutineScope()
    LaunchedEffect(showIcons) {
        if (showIcons) viewModel.ensureIconLibraryLoaded()
    }
    BackHandler(enabled = search.expanded, onBack = search::close)
    MiuixListScaffold(
        title = stringResource(R.string.main_configs),
        searchState = search,
        searchHint = stringResource(if (showIcons) R.string.icon_search_placeholder else R.string.config_search_placeholder),
        onCloseSearch = search::close,
        onDoubleTap = { scope.launch { listState.animateScrollToItem(0) } },
        onBack = onBack,
        menu = null,
        extraAction = {
            GlassIconButton(onClick = { showSources = true }) {
                Symbol(
                    symbol = MiuixIcons.Symbol.Tune,
                    contentDescription = stringResource(R.string.config_manage_miuix),
                    modifier = Modifier.size(28.dp),
                    tint = MiuixTheme.colorScheme.onSurface,
                )
            }
        },
        bottomContent = {
            ConfigTabs(
                labels = listOf(stringResource(R.string.config_files_miuix), stringResource(R.string.config_icons_miuix)),
                selected = if (showIcons) 1 else 0,
                onSelect = { index ->
                    showIcons = index == 1
                    listState.requestScrollToItem(0)
                },
                modifier = Modifier.padding(horizontal = 12.dp).padding(top = 6.dp, bottom = 12.dp),
            )
        },
    ) { topPadding ->
        RefreshableLazyColumn(
            doRefresh = { onRefreshed ->
                val reload = if (showIcons) {
                    viewModel.ensureIconLibraryLoaded(forceReload = true)
                } else {
                    viewModel.reloadConfigurations(showMessage = false)
                }
                reload.invokeOnCompletion { onRefreshed() }
            },
            isNeedMore = { false },
            doLoadMore = {},
            listState = listState,
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = topPadding,
                bottom = bottomInset + 12.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (showIcons) {
                iconPreviewMiuix(state, { viewModel.ensureIconLibraryLoaded() }, viewModel::requestIconBitmap)
            } else {
                if (state.isSyncing) item { Column { ConfigurationSyncProgress(state) } }
                if (state.isLoading && files.isEmpty()) {
                    item {
                        Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    }
                } else if (!state.remoteError.isNullOrBlank()) {
                    item {
                        val reason = state.remoteError.orEmpty()
                        val title = stringResource(R.string.config_remote_unavailable_miuix)
                        val summary = if (reason.startsWith("HTTP 429")) {
                            stringResource(R.string.config_rate_limit_miuix)
                        } else reason
                        if (files.isEmpty()) {
                            MiuixListMessage(title = title, summary = summary)
                        } else {
                            SmallTitle(text = stringResource(R.string.config_remote_error, summary))
                        }
                    }
                } else if (files.isEmpty()) {
                    item {
                        MiuixListMessage(
                            title = stringResource(R.string.config_empty_title),
                            summary = stringResource(if (state.query.isBlank()) R.string.config_empty_summary else R.string.list_no_matches_summary),
                        )
                    }
                }
                items(files, key = { it.path }) { file ->
                    ConfigListEntry(file) { onOpenEditor(file.path) }
                }
            }
        }
    }
    GlassBottomSheet(
        show = showSources,
        title = stringResource(R.string.config_manage_miuix),
        onDismissRequest = { showSources = false },
        backdrop = null,
        containerColor = MiuixTheme.colorScheme.surface,
    ) { padding ->
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(padding).padding(bottom = bottomInset + 12.dp),
        ) {
            ConfigSourcesMiuix(
                state = state,
                onEditSource = { showSources = false; onEditSource() },
                onUpdateIcons = { showSources = false; viewModel.updateIconResources() },
                onChooseDirectory = { showSources = false; onChooseDirectory() },
                onImport = { showSources = false; onImport() },
                onPull = { showSources = false; viewModel.pullRemote() },
            )
        }
    }
}

@Composable
internal fun ConfigTabs(labels: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    GlassSegmentedTabRow(
        tabs = labels,
        selectedIndex = selected,
        onSelect = onSelect,
        modifier = modifier.fillMaxWidth(),
        backdrop = rememberLayerBackdrop(),
        surfaceAlpha = 0f,
    )
}

@Composable
private fun ConfigSourcesMiuix(
    state: ConfigManagerViewModel.UiState,
    onEditSource: () -> Unit,
    onUpdateIcons: () -> Unit,
    onChooseDirectory: () -> Unit,
    onImport: () -> Unit,
    onPull: () -> Unit,
) {
    val source = state.remoteSource
    val hasDirectory = !state.directoryUri.isNullOrBlank()
    Card(modifier = Modifier.fillMaxWidth()) {
        AppArrowItem(
            title = stringResource(R.string.config_remote_source_title),
            summary = if (source.accelerator.isBlank()) source.displayName else {
                stringResource(R.string.config_remote_source_with_accelerator_label, source.displayName, source.accelerator)
            },
            miuixIcon = MiuixIcons.Symbol.CloudFill,
            onClick = onEditSource,
        )
        AppArrowItem(
            title = stringResource(R.string.config_icon_source_title),
            summary = if (state.isUpdatingIcons) stringResource(R.string.config_icons_updating)
            else stringResource(R.string.config_icon_source_value, ConfigDefaults.ICON_REMOTE_REPOSITORY),
            miuixIcon = MiuixIcons.Symbol.Photos,
            onClick = onUpdateIcons,
        )
        AppArrowItem(
            title = stringResource(R.string.config_directory_title),
            summary = if (hasDirectory) state.directoryUri.orEmpty() else stringResource(R.string.config_directory_not_selected),
            miuixIcon = MiuixIcons.Symbol.Folder,
            onClick = onChooseDirectory,
        )
        AppArrowItem(
            title = stringResource(R.string.config_import_local),
            enabled = hasDirectory,
            miuixIcon = MiuixIcons.Symbol.Import,
            onClick = onImport,
        )
        AppArrowItem(
            title = stringResource(R.string.config_pull_remote),
            summary = stringResource(R.string.config_last_sync_label, state.lastSyncTime.asReadableTime()),
            enabled = hasDirectory && !state.isSyncing,
            miuixIcon = MiuixIcons.Symbol.Download,
            onClick = onPull,
        )
    }
}

private fun LazyListScope.iconPreviewMiuix(
    state: ConfigManagerViewModel.UiState,
    onLoadMore: () -> Unit,
    onLoadIcon: (String) -> Unit,
) {
    val query = state.query.trim()
    val entries = state.iconLibraryItems.filter {
        it.packageName.contains(query, ignoreCase = true) || it.label.contains(query, ignoreCase = true)
    }
    val loadFailed = !state.isIconLibraryLoading && state.iconLibraryError != null
    if (loadFailed) {
        item {
            MiuixListMessage(
                title = stringResource(R.string.icon_library_error_title),
                summary = stringResource(R.string.icon_library_error_summary),
            ) {
                TextButton(text = stringResource(R.string.icon_library_retry), onClick = onLoadMore)
            }
        }
    }
    for ((category, group) in entries.groupBy { it.category }) {
        item {
            val label = when (category) {
                "app" -> stringResource(R.string.main_apps)
                "game" -> stringResource(R.string.icon_category_games)
                "system" -> stringResource(R.string.pref_icon_pack_system_app_title)
                else -> category
            }
            SmallTitle(text = "$label  ${group.size}")
        }
        items(group, key = { it.packageName }) { entry ->
            if (entry.packageName !in state.iconBitmaps) {
                LaunchedEffect(entry.packageName) { onLoadIcon(entry.packageName) }
            }
            IconLibraryEntryRow(
                entry = entry,
                bitmap = state.iconBitmaps[entry.packageName],
                // The built-in ANIP bundle uses 1 as its version marker, not an update date.
                updatedAtLabel = if ((entry.updatedAt ?: 0L) > 1L) {
                    stringResource(R.string.icon_item_updated, formatIconUpdateTime(entry.updatedAt))
                } else "",
            )
        }
    }
    if (loadFailed) return
    item {
        when {
            state.isIconLibraryLoading ->
                Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            entries.isEmpty() -> {
                val catalogLoaded = state.iconLibraryNextOffset == null
                MiuixListMessage(
                    title = stringResource(
                        when {
                            query.isNotEmpty() -> R.string.app_list_no_matches
                            catalogLoaded -> R.string.icon_library_loaded_all
                            else -> R.string.icon_library_unavailable_title
                        },
                    ),
                    summary = stringResource(
                        when {
                            query.isNotEmpty() -> R.string.list_no_matches_summary
                            catalogLoaded -> R.string.icon_library_empty_summary
                            else -> R.string.icon_library_unavailable_summary
                        },
                    ),
                )
            }
            state.iconLibraryNextOffset != null ->
                TextButton(
                    text = stringResource(R.string.icon_library_load_more),
                    onClick = onLoadMore,
                    modifier = Modifier.fillMaxWidth(),
                )
            else -> SmallTitle(text = stringResource(R.string.icon_library_loaded_all))
        }
    }
}
