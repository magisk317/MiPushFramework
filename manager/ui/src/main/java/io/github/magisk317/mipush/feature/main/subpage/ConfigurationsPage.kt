@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package io.github.magisk317.mipush.feature.main.subpage

import io.github.magisk317.uikit.surface.rememberSearchOverlayState
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import io.github.magisk317.uikit.surface.AppDialogTitle
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.imePadding
import top.yukonga.miuix.kmp.basic.SmallTitle
import android.content.Intent
import androidx.compose.runtime.snapshotFlow
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import android.os.Bundle
import androidx.activity.compose.setContent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collect
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowUpward
import io.github.magisk317.uikit.surface.AppFloatingActionButton
import io.github.magisk317.uikit.surface.AppAlertDialog
import io.github.magisk317.uikit.surface.WorkspaceFilterPill
import io.github.magisk317.uikit.surface.AppPrimaryButton
import io.github.magisk317.uikit.surface.AppSecondaryButton
import io.github.magisk317.uikit.surface.AppSurface
import io.github.magisk317.uikit.surface.AppCircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import io.github.magisk317.uikit.surface.AppTextButton
import io.github.magisk317.uikit.surface.AppTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.magisk317.mipush.manager.R
import io.github.magisk317.uikit.surface.WorkspaceEmptyState
import io.github.magisk317.uikit.scroll.ScrollChromeState
import io.github.magisk317.uikit.scroll.ReportLazyListScrollToChrome
import io.github.magisk317.uikit.theme.spacing
import io.github.magisk317.mipush.main.viewmodel.ConfigEditorViewModel
import io.github.magisk317.mipush.main.viewmodel.ConfigManagerViewModel
import io.github.magisk317.mipush.core.configuration.ConfigContentSource
import io.github.magisk317.mipush.utils.ConfigDefaults
import io.github.magisk317.mipush.feature.navigation.StandalonePage
import io.github.magisk317.uikit.theme.applyEdgeToEdge
import io.github.magisk317.uikit.theme.UiKitStyle
import io.github.magisk317.uikit.theme.currentUiKitStyle
import org.koin.compose.viewmodel.koinViewModel
import io.github.magisk317.uikit.text.AppText
import io.github.magisk317.uikit.text.AppTextRole
import io.github.magisk317.uikit.text.appTextStyle
import io.github.magisk317.uikit.theme.AppColorRole
import io.github.magisk317.uikit.theme.appColor
import io.github.magisk317.uikit.theme.AppShapeRole
import io.github.magisk317.uikit.theme.appShape

class ConfigurationsPage : AppCompatActivity() {
    companion object {
        const val EXTRA_INITIAL_QUERY = "extra_initial_query"
        const val EXTRA_INITIAL_PATH = "extra_initial_path"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyEdgeToEdge(this)
        val initialQuery = intent.getStringExtra(EXTRA_INITIAL_QUERY).orEmpty()
        val initialPath = intent.getStringExtra(EXTRA_INITIAL_PATH)
        setContent {
            StandalonePage(
                initialChild = initialPath,
                child = { path, back -> ConfigurationEditor(path, back) },
            ) { openEditor ->
                if (openEditor != null) {
                    Configurations(initialQuery = initialQuery, onOpenEditor = openEditor, onBack = ::finish)
                } else {
                    ConfigurationsPageContent(initialQuery, initialPath, ::finish)
                }
            }
        }
    }
}

@Composable
private fun ConfigurationsPageContent(
    initialQuery: String,
    initialPath: String?,
    onFinish: () -> Unit,
) {
    var editingPath by rememberSaveable { mutableStateOf(initialPath) }

    androidx.activity.compose.BackHandler {
        if (editingPath != null) {
            editingPath = null
        } else {
            onFinish()
        }
    }

    val path = editingPath
    if (path == null) {
        Configurations(
            initialQuery = initialQuery,
            isActive = true,
            onOpenEditor = { editingPath = it },
            onBack = onFinish,
        )
    } else {
        ConfigurationEditor(
            path = path,
            onBack = { editingPath = null },
        )
    }
}

@Composable
fun Configurations(
    initialQuery: String = "",
    contentPadding: PaddingValues = PaddingValues(0.dp),
    refreshSignal: Int = 0,
    isActive: Boolean = true,
    onOpenEditor: (String) -> Unit,
    onBack: (() -> Unit)? = null,
    viewModel: ConfigManagerViewModel = koinViewModel(),
    scrollChromeState: ScrollChromeState? = null,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val miuix = currentUiKitStyle() == UiKitStyle.Miuix
    var editingRemoteSourceType by rememberSaveable { mutableStateOf<String?>(null) }
    var remoteRepositoryDraft by rememberSaveable { mutableStateOf("") }
    var remoteBranchDraft by rememberSaveable { mutableStateOf("") }
    var remoteAcceleratorDraft by rememberSaveable { mutableStateOf("") }

    var showImportDialog by rememberSaveable { mutableStateOf(false) }
    var pendingImportIsIcon by rememberSaveable { mutableStateOf(false) }
    val openDirectoryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
            viewModel.updateConfigurationDirectory(uri)
        }
    }
    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.importDocuments(uris, pendingImportIsIcon)
        }
    }

    val listState = rememberLazyListState()
    val search = if (miuix) rememberSearchOverlayState(initialQuery) { listState.requestScrollToItem(0) } else null
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    LaunchedEffect(Unit) {
        if (initialQuery.isEmpty() && search?.expanded != true) {
            focusManager.clearFocus()
        }
    }
    LaunchedEffect(isActive, initialQuery, search?.query) {
        if (isActive) viewModel.setQuery(search?.query ?: initialQuery)
    }
    var handledRefreshSignal by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(isActive, refreshSignal) {
        if (!isActive) return@LaunchedEffect
        if (refreshSignal > handledRefreshSignal) {
            viewModel.refresh()
            handledRefreshSignal = refreshSignal
        }
    }
    LaunchedEffect(uiState.message) {
        val message = uiState.message ?: return@LaunchedEffect
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        viewModel.clearMessage()
    }
    LaunchedEffect(editingRemoteSourceType, uiState.remoteSource) {
        if (editingRemoteSourceType == "config") {
            remoteRepositoryDraft = uiState.remoteSource.repository
            remoteBranchDraft = uiState.remoteSource.branch
            remoteAcceleratorDraft = uiState.remoteSource.accelerator
        }
    }

    val filteredItems by remember(uiState.items, uiState.query) {
        derivedStateOf {
            val query = uiState.query.trim()
            if (query.isEmpty()) {
                uiState.items
            } else {
                uiState.items.filter { item ->
                    item.path.contains(query, ignoreCase = true) ||
                        item.displayName.contains(query, ignoreCase = true)
                }
            }
        }
    }

    if (editingRemoteSourceType != null) {
        RemoteSourceDialog(
            repository = remoteRepositoryDraft,
            branch = remoteBranchDraft,
            accelerator = remoteAcceleratorDraft,
            defaultRepository = ConfigDefaults.REMOTE_REPOSITORY,
            defaultBranch = ConfigDefaults.REMOTE_BRANCH,
            onRepositoryChange = { remoteRepositoryDraft = it },
            onBranchChange = { remoteBranchDraft = it },
            onAcceleratorChange = { remoteAcceleratorDraft = it },
            onDismiss = { editingRemoteSourceType = null },
            onResetDefault = {
                remoteRepositoryDraft = ConfigDefaults.REMOTE_REPOSITORY
                remoteBranchDraft = ConfigDefaults.REMOTE_BRANCH
                remoteAcceleratorDraft = ConfigDefaults.REMOTE_ACCELERATOR
            },
            onConfirm = {
                viewModel.updateRemoteSource(
                    remoteRepositoryDraft,
                    remoteBranchDraft,
                    remoteAcceleratorDraft,
                )
                editingRemoteSourceType = null
            },
        )
    }

    if (showImportDialog) {
        AppAlertDialog(
            onDismissRequest = { showImportDialog = false },
            title = { AppDialogTitle(stringResource(R.string.config_import_dialog_title)) },
            text = { AppText(stringResource(R.string.config_import_dialog_message)) },
            confirmButton = {
                AppPrimaryButton(
                    text = stringResource(R.string.config_import_configuration),
                    onClick = {
                        showImportDialog = false
                        pendingImportIsIcon = false
                        importLauncher.launch(arrayOf("application/json", "*/*"))
                    },
                )
            },
            dismissButton = {
                AppSecondaryButton(
                    text = stringResource(R.string.config_import_icons),
                    onClick = {
                        showImportDialog = false
                        pendingImportIsIcon = true
                        importLauncher.launch(arrayOf("application/json", "*/*"))
                    },
                )
            }
        )
    }

    if (search != null) {
        ConfigurationsMiuix(
            search = search,
            state = uiState,
            viewModel = viewModel,
            files = filteredItems.filterNot { it.path.startsWith("icon/") },
            listState = listState,
            onBack = onBack,
            onOpenEditor = onOpenEditor,
            onEditSource = { editingRemoteSourceType = "config" },
            onChooseDirectory = { openDirectoryLauncher.launch(null) },
            onImport = { showImportDialog = true },
        )
        return
    }

    var configPreviewExpanded by rememberSaveable { mutableStateOf(true) }
    var iconPreviewExpanded by rememberSaveable { mutableStateOf(true) }
    // Icon categories default collapsed: only headers compose on page entry, which keeps
    // the section card light and defers bitmap requests until a category is opened.
    var iconAppExpanded by rememberSaveable { mutableStateOf(false) }
    var iconGameExpanded by rememberSaveable { mutableStateOf(false) }
    var iconSystemExpanded by rememberSaveable { mutableStateOf(false) }
    val scrollScope = rememberCoroutineScope()
    ReportLazyListScrollToChrome(listState, scrollChromeState)
    val body: @Composable (PaddingValues, Modifier) -> Unit = { listPadding, scrollModifier ->
        Box(modifier = Modifier.fillMaxSize()) {
        LaunchedEffect(iconPreviewExpanded) {
            if (iconPreviewExpanded) viewModel.ensureIconLibraryLoaded()
        }
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .then(scrollModifier),
            state = listState,
            contentPadding = PaddingValues(
                start = MaterialTheme.spacing.medium,
                end = MaterialTheme.spacing.medium,
                top = listPadding.calculateTopPadding() + 8.dp,
                bottom = contentPadding.calculateBottomPadding() + MaterialTheme.spacing.large,
            ),
            verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small),
        ) {
            configListHeader(
                uiState = uiState,
                onClickRemoteSource = { editingRemoteSourceType = "config" },
                onUpdateIcons = viewModel::updateIconResources,
                onChooseDirectory = { openDirectoryLauncher.launch(null) },
                onImportLocal = { showImportDialog = true },
                onPullRemote = viewModel::pullRemote,
                onReload = { viewModel.reloadConfigurations() },
                onQueryChange = viewModel::setQuery,
            )

            if (filteredItems.isEmpty() && !uiState.isLoading) {
                item {
                    WorkspaceEmptyState(
                        title = stringResource(R.string.config_empty_title),
                        summary = stringResource(R.string.config_empty_summary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 280.dp),
                    )
                }
            } else {
                val categoryItems = filteredItems.filter { !it.path.startsWith("icon/") }

                item {
                    SettingsSectionCard(
                        title = stringResource(R.string.config_preview_title),
                        summary = stringResource(R.string.config_preview_summary),
                        expanded = configPreviewExpanded,
                        onExpandedChange = {
                            configPreviewExpanded = !configPreviewExpanded
                        },
                    ) {
                        if (categoryItems.isEmpty()) {
                            WorkspaceEmptyState(
                                title = stringResource(R.string.config_empty_title),
                                summary = stringResource(R.string.config_empty_summary),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 180.dp),
                            )
                        } else {
                            categoryItems.forEach { configItem ->
                                ConfigListEntry(
                                    item = configItem,
                                    onClick = { onOpenEditor(configItem.path) },
                                )
                            }
                        }
                    }
                }

                // Icon preview uses the same section-card shell as the configuration list so
                // styling and the accordion expand animation match in both MD and Miuix styles.
                val libraryQuery = uiState.query.trim()
                val libraryItems = if (libraryQuery.isEmpty()) {
                    uiState.iconLibraryItems
                } else {
                    uiState.iconLibraryItems.filter { entry ->
                        entry.packageName.contains(libraryQuery, ignoreCase = true) ||
                            entry.label.contains(libraryQuery, ignoreCase = true)
                    }
                }
                item {
                    SettingsSectionCard(
                        title = stringResource(R.string.icon_preview_title),
                        summary = "",
                        expanded = iconPreviewExpanded,
                        onExpandedChange = { iconPreviewExpanded = !iconPreviewExpanded },
                    ) {
                        when {
                            uiState.iconLibraryItems.isEmpty() && uiState.iconLibraryError != null -> {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(MaterialTheme.spacing.medium),
                                ) {
                                    WorkspaceEmptyState(
                                        title = stringResource(R.string.icon_library_error_title),
                                        summary = stringResource(R.string.icon_library_error_summary),
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    uiState.iconLibraryError?.let { trace ->
                                        AppText(
                                            text = trace,
                                            role = AppTextRole.BodySmall,
                                            color = appColor(AppColorRole.OnSurfaceVariant),
                                            modifier = Modifier.padding(top = MaterialTheme.spacing.small),
                                        )
                                    }
                                    AppTextButton(
                                        text = stringResource(R.string.icon_library_retry),
                                        onClick = { viewModel.ensureIconLibraryLoaded() },
                                    )
                                }
                            }
                            uiState.iconLibraryItems.isEmpty() && uiState.isIconLibraryLoading -> {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 120.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    AppCircularProgressIndicator()
                                }
                            }
                            uiState.iconLibraryItems.isEmpty() -> {
                                WorkspaceEmptyState(
                                    title = stringResource(
                                        if (uiState.iconLibraryNextOffset == null) {
                                            R.string.icon_library_loaded_all
                                        } else {
                                            R.string.icon_library_unavailable_title
                                        },
                                    ),
                                    summary = stringResource(
                                        if (uiState.iconLibraryNextOffset == null) {
                                            R.string.icon_library_empty_summary
                                        } else {
                                            R.string.icon_library_unavailable_summary
                                        },
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 180.dp),
                                )
                            }
                            else -> {
                                if (libraryItems.isEmpty()) {
                                    WorkspaceEmptyState(
                                        title = stringResource(R.string.config_empty_title),
                                        summary = stringResource(R.string.config_empty_summary),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 180.dp),
                                    )
                                } else {
                                    for (category in listOf("app", "game", "system")) {
                                        val entries = libraryItems.filter { it.category == category }
                                        if (entries.isEmpty()) continue
                                        val expanded = when (category) {
                                            "app" -> iconAppExpanded
                                            "game" -> iconGameExpanded
                                            else -> iconSystemExpanded
                                        }
                                        CategoryHeader(
                                            label = iconCategoryLabel(category),
                                            count = entries.size,
                                            expanded = expanded,
                                            onToggle = {
                                                when (category) {
                                                    "app" -> iconAppExpanded = !iconAppExpanded
                                                    "game" -> iconGameExpanded = !iconGameExpanded
                                                    else -> iconSystemExpanded = !iconSystemExpanded
                                                }
                                            },
                                        )
                                        if (expanded) {
                                            entries.forEach { entry ->
                                                val bitmap = uiState.iconBitmaps[entry.packageName]
                                                LaunchedEffect(entry.packageName) {
                                                    viewModel.requestIconBitmap(entry.packageName)
                                                }
                                                IconLibraryEntryRow(
                                                    entry = entry,
                                                    bitmap = bitmap,
                                                    updatedAtLabel = stringResource(
                                                        R.string.icon_item_updated,
                                                        formatIconUpdateTime(entry.updatedAt),
                                                    ),
                                                )
                                            }
                                        }
                                    }
                                    when {
                                        uiState.isIconLibraryLoading -> Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = MaterialTheme.spacing.small),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            AppCircularProgressIndicator(
                                                modifier = Modifier.size(20.dp),
                                                strokeWidth = 2.dp,
                                            )
                                        }
                                        uiState.iconLibraryNextOffset != null ->
                                            AppSecondaryButton(
                                                text = stringResource(R.string.icon_library_load_more),
                                                onClick = { viewModel.ensureIconLibraryLoaded() },
                                                modifier = Modifier.fillMaxWidth(),
                                            )
                                        else -> AppText(
                                            text = stringResource(R.string.icon_library_loaded_all),
                                            role = AppTextRole.BodySmall,
                                            color = appColor(AppColorRole.OnSurfaceVariant),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = MaterialTheme.spacing.small),
                                            textAlign = TextAlign.Center,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

            }
        }
        var fabVisible by remember { mutableStateOf(false) }
        LaunchedEffect(listState) {
            var previousIndex = 0
            var previousOffset = 0
            snapshotFlow { listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset }
                .collect { (index, offset) ->
                    val atTop = index == 0 && offset < 80
                    val scrollingDown = if (index != previousIndex) index > previousIndex else offset > previousOffset
                    fabVisible = if (atTop) false else !scrollingDown
                    previousIndex = index
                    previousOffset = offset
                }
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(MaterialTheme.spacing.medium)
                .navigationBarsPadding(),
            contentAlignment = Alignment.BottomEnd,
        ) {
            if (fabVisible) {
                AppFloatingActionButton(
                    onClick = { scrollScope.launch { listState.scrollToItem(0) } },
                    imageVector = Icons.Filled.ArrowUpward,
                    contentDescription = "置顶",
                )
            }
        }
    }
    }

    ConfigurationsMaterial(
        onBack = onBack,
        contentPadding = contentPadding,
        scrollChromeState = scrollChromeState,
        listState = listState,
        scrollScope = scrollScope,
        body = body,
    )
}

@Composable
fun ConfigurationEditor(
    path: String,
    onBack: () -> Unit,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    viewModel: ConfigEditorViewModel = koinViewModel(),
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val miuix = currentUiKitStyle() == UiKitStyle.Miuix
    val headerScrollState = rememberScrollState()
    val editorListState = rememberLazyListState()

    LaunchedEffect(path) {
        viewModel.load(path)
    }
    LaunchedEffect(uiState.message) {
        val message = uiState.message ?: return@LaunchedEffect
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        viewModel.clearMessage()
    }

    val selectedContent = when (uiState.selectedSource) {
        ConfigContentSource.LOCAL -> uiState.localContent ?: uiState.remoteContent
        ConfigContentSource.REMOTE -> uiState.remoteContent ?: uiState.localContent
    }

    val body: @Composable (PaddingValues, Modifier) -> Unit = { listPadding, scrollModifier ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = listPadding.calculateTopPadding())
                .windowInsetsPadding(WindowInsets.safeDrawing.only(androidx.compose.foundation.layout.WindowInsetsSides.Horizontal))
                .padding(bottom = contentPadding.calculateBottomPadding()),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = MaterialTheme.spacing.medium),
                verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small),
            ) {
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .then(scrollModifier),
                    state = editorListState,
                    verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small),
                ) {
                    if (miuix) {
                        item { EditorSourcesMiuix(uiState, viewModel::selectSource) }
                    } else {
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(headerScrollState),
                                horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small),
                            ) {
                                WorkspaceFilterPill(
                                    selected = uiState.selectedSource == ConfigContentSource.LOCAL,
                                    onClick = { viewModel.selectSource(ConfigContentSource.LOCAL) },
                                    enabled = uiState.hasLocal,
                                    label = stringResource(R.string.config_source_local),
                                )
                                WorkspaceFilterPill(
                                    selected = uiState.selectedSource == ConfigContentSource.REMOTE,
                                    onClick = { viewModel.selectSource(ConfigContentSource.REMOTE) },
                                    enabled = uiState.hasRemote,
                                    label = stringResource(R.string.config_source_remote),
                                )
                                WorkspaceFilterPill(
                                    selected = false,
                                    onClick = {},
                                    enabled = false,
                                    label = statusLabel(currentEditorStatus(uiState)),
                                )
                            }
                        }
                        item {
                            AppText(
                                text = stringResource(
                                    R.string.config_editor_meta,
                                    uiState.localMeta?.lastModified.asReadableTime(),
                                    uiState.remoteMeta?.updatedAt.asReadableRemoteTime()
                                        ?: stringResource(R.string.config_time_unknown),
                                ),
                                role = AppTextRole.BodySmall,
                                color = appColor(AppColorRole.OnSurfaceVariant),
                            )
                        }
                    }
                    uiState.remoteError?.takeIf { it.isNotBlank() }?.let { error ->
                        item {
                            AppText(
                                text = stringResource(R.string.config_remote_error, error),
                                role = AppTextRole.BodySmall,
                                color = appColor(AppColorRole.Error),
                            )
                        }
                    }
                    uiState.validationError?.takeIf { it.isNotBlank() }?.let { error ->
                        item {
                            AppText(
                                text = error,
                                role = AppTextRole.BodySmall,
                                color = appColor(AppColorRole.Error),
                            )
                        }
                    }
                    item {
                        if (uiState.isEditing) {
                            // State-based field: re-seed when editing opens, stream edits to the VM.
                            val draftState = remember { TextFieldState(uiState.draft) }
                            LaunchedEffect(uiState.isEditing) {
                                if (uiState.isEditing) draftState.setTextAndPlaceCursorAtEnd(uiState.draft)
                            }
                            LaunchedEffect(draftState) {
                                snapshotFlow { draftState.text }.collect { viewModel.updateDraft(it.toString()) }
                            }
                            AppTextField(
                                state = draftState,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 420.dp),
                                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None),
                                textStyle = appTextStyle(AppTextRole.BodySmall).copy(fontFamily = FontFamily.Monospace),
                            )
                        } else {
                            AppSurface(
                                modifier = Modifier.fillMaxWidth(),
                                color = appColor(AppColorRole.SurfaceContainerLow),
                                tonalElevation = 0.dp,
                                shape = appShape(AppShapeRole.Large),
                            ) {
                                if (miuix && selectedContent == null && uiState.isLoading) {
                                    Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                                        CircularProgressIndicator()
                                    }
                                } else if (selectedContent == null) {
                                    WorkspaceEmptyState(
                                        title = stringResource(R.string.config_editor_empty_title),
                                        summary = stringResource(R.string.config_editor_empty_summary),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 360.dp),
                                    )
                                } else {
                                    CodePreview(
                                        text = selectedContent.displayText,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(MaterialTheme.spacing.medium),
                                    )
                                }
                            }
                        }
                    }
                    item {
                        Spacer(modifier = Modifier.heightIn(min = 4.dp))
                    }
                }
                if (miuix && !uiState.hasDirectory) {
                    SmallTitle(
                        text = stringResource(R.string.config_read_only_miuix),
                        modifier = Modifier.fillMaxWidth().navigationBarsPadding(),
                    )
                } else {
                    FlowRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(if (miuix) Modifier.imePadding().padding(vertical = 8.dp) else Modifier)
                            .navigationBarsPadding(),
                        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small),
                        verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small),
                    ) {
                        val buttonModifier = if (miuix) Modifier.weight(1f) else Modifier
                        if (uiState.isEditing) {
                            AppSecondaryButton(
                                modifier = buttonModifier,
                                text = stringResource(android.R.string.cancel),
                                onClick = viewModel::cancelEdit,
                            )
                            AppPrimaryButton(
                                modifier = buttonModifier,
                                text = stringResource(android.R.string.ok),
                                onClick = viewModel::save,
                                enabled = uiState.hasDirectory && !uiState.isSaving,
                            )
                        } else {
                            AppPrimaryButton(
                                modifier = buttonModifier,
                                text = stringResource(R.string.config_edit),
                                onClick = viewModel::beginEdit,
                                enabled = uiState.hasDirectory && (uiState.hasLocal || uiState.hasRemote),
                            )
                            AppSecondaryButton(
                                modifier = buttonModifier,
                                text = stringResource(R.string.config_reset_remote),
                                onClick = viewModel::resetToRemote,
                                enabled = uiState.hasDirectory && uiState.hasRemote && !uiState.isSaving,
                            )
                        }
                    }
                }
            }
        }
    }

    when (currentUiKitStyle()) {
        UiKitStyle.Miuix -> ConfigurationEditorMiuix(
            path = path,
            onBack = onBack,
            body = body,
        )

        UiKitStyle.Expressive -> ConfigurationEditorMaterial(
            path = path,
            onBack = onBack,
            body = body,
        )
    }
}
