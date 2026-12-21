package io.github.magisk317.mipush.feature.main.subpage

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.magisk317.mipush.main.viewmodel.CloudBackupViewModel
import io.github.magisk317.mipush.manager.R
import io.github.magisk317.uikit.backup.BackupChoiceDialog
import io.github.magisk317.uikit.backup.BackupChoiceOption
import io.github.magisk317.uikit.backup.CloudBackupResultMessageEffect
import io.github.magisk317.uikit.backup.CloudBackupRestorePickerDialog
import io.github.magisk317.uikit.backup.R as BackupUiKitR
import io.github.magisk317.uikit.backup.WebDavConfigDialog
import io.github.magisk317.uikit.common.AppSnackbarHostState
import io.github.magisk317.uikit.foundation.LocalSnackbarHostState
import io.github.magisk317.uikit.preference.AppArrowItem
import io.github.magisk317.uikit.preference.SectionCard
import io.github.magisk317.uikit.surface.ConfirmActionDialog
import io.github.magisk317.uikit.surface.SectionColumn
import io.github.magisk317.uikit.theme.UiKitStyle
import io.github.magisk317.uikit.theme.currentUiKitStyle
import io.github.magisk317.xposed.backup.BackupPayloadSource
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.compose.koinInject
import io.github.magisk317.uikit.R as UiKitR

/**
 * Backup & restore settings page. Six-directives shape: the embedded cloud
 * panel is gone - the backup and restore rows each open a source chooser
 * (local file vs WebDAV cloud), the cloud restore list became a picker dialog
 * and the WebDAV configuration dialog opens straight from a not-yet-configured
 * cloud choice. Local files go through the [BackupPayloadSource] koin binding;
 * provider logic stays in [CloudBackupViewModel] and the shared model. Detail
 * rows carry no icons.
 */
@Composable
fun BackupRestorePage(
    viewModel: CloudBackupViewModel,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val actions = viewModel.actions
    val snackbarHostState = remember { AppSnackbarHostState() }
    val scrollState = rememberScrollState()
    var webDavDialogOpen by rememberSaveable { mutableStateOf(false) }
    var backupChoiceOpen by rememberSaveable { mutableStateOf(false) }
    var restoreChoiceOpen by rememberSaveable { mutableStateOf(false) }
    var restorePickerOpen by rememberSaveable { mutableStateOf(false) }
    var pendingRestoreId by remember { mutableStateOf<String?>(null) }
    // Uri implementations are Serializable, so the default saver persists the pick.
    var pendingLocalRestoreUri by rememberSaveable { mutableStateOf<Uri?>(null) }

    val payloadSource: BackupPayloadSource = koinInject()
    val backupSavedMessage = stringResource(R.string.local_backup_saved)
    val backupFailedTemplate = stringResource(R.string.local_backup_failed)
    val restoreAppliedMessage = stringResource(R.string.local_restore_applied)
    val restoreFailedTemplate = stringResource(R.string.local_restore_failed)

    fun report(message: String) {
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(message)
        }
    }

    fun runCloudBackupOrConfigure() {
        if (state.selectedProviderReady) {
            actions.onUploadNow()
        } else {
            webDavDialogOpen = true
        }
    }

    fun runCloudRestoreOrConfigure() {
        if (state.selectedProviderReady) {
            actions.onRefreshBackups()
            restorePickerOpen = true
        } else {
            webDavDialogOpen = true
        }
    }

    val localBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { destination ->
        if (destination == null) return@rememberLauncherForActivityResult
        scope.launch {
            val outcome = runCatching {
                withContext(Dispatchers.IO) {
                    val archive = payloadSource.produceBackup(context)
                    try {
                        context.contentResolver.openOutputStream(destination)?.use { output ->
                            archive.inputStream().use { input -> input.copyTo(output) }
                        } ?: error("backup destination unavailable")
                    } finally {
                        archive.delete()
                    }
                }
            }
            report(
                outcome.fold(
                    onSuccess = { backupSavedMessage },
                    onFailure = {
                        String.format(Locale.getDefault(), backupFailedTemplate, it.message ?: it.javaClass.simpleName)
                    },
                ),
            )
        }
    }

    val localRestoreLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { source ->
        if (source == null) return@rememberLauncherForActivityResult
        // An import overwrites the manager preference plane, so the pick goes
        // through a confirm dialog before anything is applied.
        pendingLocalRestoreUri = source
    }

    fun runLocalRestore(uri: Uri) {
        scope.launch {
            val outcome = runCatching {
                withContext(Dispatchers.IO) {
                    val staged = File.createTempFile("MiPush-Restore-", ".json", context.cacheDir)
                    try {
                        context.contentResolver.openInputStream(uri)?.use { input ->
                            staged.outputStream().use { output -> input.copyTo(output) }
                        } ?: error("backup file unreadable")
                        payloadSource.applyRestore(context, staged)
                    } finally {
                        staged.delete()
                    }
                }
            }
            report(
                outcome.fold(
                    onSuccess = { restoreAppliedMessage },
                    onFailure = {
                        String.format(Locale.getDefault(), restoreFailedTemplate, it.message ?: it.javaClass.simpleName)
                    },
                ),
            )
        }
    }

    val body: @Composable (PaddingValues, Modifier) -> Unit = { listPadding, scrollModifier ->
        SectionColumn(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .then(scrollModifier),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = listPadding.calculateTopPadding() + 12.dp,
                bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 12.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SectionCard {
                AppArrowItem(
                    title = stringResource(id = UiKitR.string.pref_backup_title),
                    summary = stringResource(id = R.string.local_backup_summary),
                    onClick = { backupChoiceOpen = true },
                )
                AppArrowItem(
                    title = stringResource(id = UiKitR.string.pref_restore_title),
                    summary = stringResource(id = R.string.local_restore_summary),
                    onClick = { restoreChoiceOpen = true },
                )
            }
        }
    }

    CompositionLocalProvider(LocalSnackbarHostState provides snackbarHostState) {
        when (currentUiKitStyle()) {
            UiKitStyle.Miuix -> BackupRestoreMiuix(
                onBack = onBack,
                snackbarHostState = snackbarHostState,
                body = body,
            )

            UiKitStyle.Expressive -> BackupRestoreMaterial(
                onBack = onBack,
                snackbarHostState = snackbarHostState,
                body = body,
            )
        }

        // The merged page lost the panel that used to surface cloud results.
        CloudBackupResultMessageEffect(state = state, actions = actions)

        if (backupChoiceOpen) {
            BackupChoiceDialog(
                title = stringResource(id = BackupUiKitR.string.uikit_backup_choice_backup_title),
                options = listOf(
                    BackupChoiceOption(
                        label = stringResource(id = BackupUiKitR.string.uikit_backup_choice_local_backup),
                    ) {
                        backupChoiceOpen = false
                        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                        localBackupLauncher.launch("MiPush-Backup-$timestamp.json")
                    },
                    BackupChoiceOption(
                        label = stringResource(id = BackupUiKitR.string.uikit_backup_choice_cloud_backup),
                    ) {
                        backupChoiceOpen = false
                        runCloudBackupOrConfigure()
                    },
                ),
                onDismiss = { backupChoiceOpen = false },
            )
        }

        if (restoreChoiceOpen) {
            BackupChoiceDialog(
                title = stringResource(id = BackupUiKitR.string.uikit_backup_choice_restore_title),
                options = listOf(
                    BackupChoiceOption(
                        label = stringResource(id = BackupUiKitR.string.uikit_backup_choice_local_restore),
                    ) {
                        restoreChoiceOpen = false
                        localRestoreLauncher.launch(arrayOf("application/json"))
                    },
                    BackupChoiceOption(
                        label = stringResource(id = BackupUiKitR.string.uikit_backup_choice_cloud_restore),
                    ) {
                        restoreChoiceOpen = false
                        runCloudRestoreOrConfigure()
                    },
                ),
                onDismiss = { restoreChoiceOpen = false },
            )
        }

        if (restorePickerOpen) {
            CloudBackupRestorePickerDialog(
                backups = state.backups,
                busy = state.busy,
                message = state.listMessage,
                onRestore = { backupId ->
                    restorePickerOpen = false
                    pendingRestoreId = backupId
                },
                onDismiss = { restorePickerOpen = false },
            )
        }

        if (webDavDialogOpen) {
            WebDavConfigDialog(
                initial = state.webDavConfig,
                busy = state.busy,
                onSave = { config ->
                    if (actions.onSaveWebDavConfig(config)) {
                        webDavDialogOpen = false
                    }
                },
                onTestConnection = actions.onTestWebDavConnection,
                onDismiss = { webDavDialogOpen = false },
            )
        }
    }

    pendingRestoreId?.let { backupId ->
        ConfirmActionDialog(
            title = stringResource(R.string.cloud_backup_restore_confirm_title),
            message = stringResource(R.string.cloud_backup_restore_confirm_message),
            confirmText = stringResource(R.string.cloud_backup_restore_confirm_action),
            onDismissRequest = { pendingRestoreId = null },
            onConfirm = {
                pendingRestoreId = null
                viewModel.restoreBackup(backupId)
            },
        )
    }

    pendingLocalRestoreUri?.let { uri ->
        ConfirmActionDialog(
            title = stringResource(R.string.local_restore_confirm_title),
            message = stringResource(R.string.local_restore_confirm_message),
            confirmText = stringResource(R.string.local_restore_confirm_action),
            cancelText = stringResource(android.R.string.cancel),
            onDismissRequest = { pendingLocalRestoreUri = null },
            onConfirm = {
                pendingLocalRestoreUri = null
                runLocalRestore(uri)
            },
        )
    }
}
