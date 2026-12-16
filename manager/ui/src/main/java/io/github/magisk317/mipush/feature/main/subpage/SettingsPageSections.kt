@file:android.annotation.SuppressLint("LocalContextGetResourceValueCall")
@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
package io.github.magisk317.mipush.feature.main.subpage
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.magisk317.mipush.common.ACTION_PREF_CHANGED
import io.github.magisk317.mipush.common.BuildConfig
import io.github.magisk317.mipush.feature.ui.theme.Theme
import io.github.magisk317.mipush.feature.wizard.RequestPermissionPage
import io.github.magisk317.mipush.main.viewmodel.SettingsViewModel
import io.github.magisk317.mipush.manager.R
import io.github.magisk317.mipush.manager.di.ManagerUpdateSources
import io.github.magisk317.mipush.manager.remote.RUNTIME_UNAVAILABLE_MARKER
import io.github.magisk317.mipush.manager.xmsfdelivery.XmsfLatestCheck
import io.github.magisk317.uikit.common.AppSnackbarDuration
import io.github.magisk317.uikit.common.AppSnackbarHostState
import io.github.magisk317.uikit.preference.NonNegativeIntegerInputDialog
import io.github.magisk317.uikit.preference.RuntimeLogDiagnosticsCallbacks
import io.github.magisk317.uikit.preference.RuntimeLogDiagnosticsItem
import io.github.magisk317.uikit.preference.RuntimeLogDiagnosticsItems
import io.github.magisk317.uikit.preference.RuntimeLogDiagnosticsLabels
import io.github.magisk317.uikit.preference.RuntimeLogDiagnosticsLayout
import io.github.magisk317.uikit.preference.RuntimeLogDiagnosticsState
import io.github.magisk317.uikit.preference.RuntimeLogShareEntryMode
import io.github.magisk317.uikit.preference.SectionCard
import io.github.magisk317.uikit.preference.SettingsChoiceRow
import io.github.magisk317.uikit.surface.AppAlertDialog
import io.github.magisk317.uikit.surface.AppDialogTitle
import io.github.magisk317.uikit.surface.AppTextButton
import io.github.magisk317.uikit.surface.AppTextField
import io.github.magisk317.uikit.surface.ConfirmActionDialog
import io.github.magisk317.uikit.surface.DialogAction
import io.github.magisk317.uikit.surface.DialogActionRow
import io.github.magisk317.uikit.surface.DialogActionStyle
import io.github.magisk317.uikit.text.AppText
import io.github.magisk317.uikit.theme.UiKitStyle
import io.github.magisk317.uikit.theme.currentUiKitStyle
import io.github.magisk317.uikit.theme.spacing
import io.github.magisk317.uikit.update.UpdateCheckResult
import io.github.magisk317.xposed.logging.MagiskLogPolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.compose.koinInject
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.AppRecording
import top.yukonga.miuix.kmp.icon.symbol.BackupData
import top.yukonga.miuix.kmp.icon.symbol.ConnectionSpeed
import top.yukonga.miuix.kmp.icon.symbol.ControlCenter
import top.yukonga.miuix.kmp.icon.symbol.Folder
import top.yukonga.miuix.kmp.icon.symbol.MagicClone
import top.yukonga.miuix.kmp.icon.symbol.Messages
import top.yukonga.miuix.kmp.icon.symbol.MobileNetwork
import top.yukonga.miuix.kmp.icon.symbol.NewWindow
import top.yukonga.miuix.kmp.icon.symbol.NotificationReminders
import top.yukonga.miuix.kmp.icon.symbol.Notifications
import top.yukonga.miuix.kmp.icon.symbol.NotificationsStatusBar
import top.yukonga.miuix.kmp.icon.symbol.PrivacySecurity
import top.yukonga.miuix.kmp.icon.symbol.SmallWindow
import top.yukonga.miuix.kmp.icon.symbol.SystemUpdate
import top.yukonga.miuix.kmp.icon.symbol.Theme
import top.yukonga.miuix.kmp.icon.symbol.ThemeCategories
import top.yukonga.miuix.kmp.icon.symbol.Timer
import top.yukonga.miuix.kmp.icon.symbol.Update
import top.yukonga.miuix.kmp.icon.symbol.Wifi63Bars
import java.util.Locale
import io.github.magisk317.mipush.manager.BuildConfig as ManagerBuildConfig
import io.github.magisk317.uikit.preference.AppArrowItem as SettingsItem
import io.github.magisk317.uikit.preference.StateSwitchItem as SettingsSwitchItem
import io.github.magisk317.uikit.update.R as UiKitUpdateR

@Composable
internal fun SettingsSectionCard(
    title: String,
    summary: String,
    expanded: Boolean,
    onExpandedChange: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    SectionCard(
        title = title,
        summary = summary,
        accordionMode = true,
        sectionExpanded = expanded,
        onExpandedChange = onExpandedChange,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = MaterialTheme.spacing.small),
            verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small),
        ) {
            content()
        }
    }
}

@Composable
internal fun rememberSwitchFeedback(snackbarHostState: AppSnackbarHostState): (String, Boolean, Boolean) -> Unit {
    val scope = rememberCoroutineScope()
    val enabledTemplate = stringResource(R.string.settings_switch_enabled_feedback)
    val disabledTemplate = stringResource(R.string.settings_switch_disabled_feedback)
    val failedTemplate = stringResource(R.string.settings_runtime_preference_update_failed)
    return remember(snackbarHostState, scope, enabledTemplate, disabledTemplate, failedTemplate) {
        { title, enabled, success ->
            val template = when {
                !success -> failedTemplate
                enabled -> enabledTemplate
                else -> disabledTemplate
            }
            scope.launch {
                snackbarHostState.currentSnackbarData?.dismiss()
                snackbarHostState.showSnackbar(
                    message = String.format(Locale.getDefault(), template, title),
                    duration = AppSnackbarDuration.Short,
                )
            }
        }
    }
}

@Composable
internal fun ConnectionItems(
    onNavigateToConnectionStatus: () -> Unit,
    onCheckPermissions: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val miuix = currentUiKitStyle() == UiKitStyle.Miuix

    SettingsItem(
        miuixIcon = MiuixIcons.Symbol.ConnectionSpeed,
        title = stringResource(R.string.settings_connection_status),
        summary = if (miuix) "" else stringResource(R.string.settings_connection_status_summary),
    ) {
        onNavigateToConnectionStatus()
    }

    SettingsItem(
        miuixIcon = MiuixIcons.Symbol.PrivacySecurity,
        title = stringResource(R.string.settings_permission_check),
        summary = if (miuix) "" else stringResource(R.string.settings_permission_check_summary),
    ) {
        onCheckPermissions?.invoke() ?: context.startActivity(
            Intent(context, RequestPermissionPage::class.java)
                .putExtra(RequestPermissionPage.EXTRA_RECHECK_ONLY, true),
        )
    }
}

@Composable
internal fun UiKitStylePreference(viewModel: SettingsViewModel) {
    val style = currentUiKitStyle()
    val options = listOf(stringResource(R.string.ui_kit_style_expressive), stringResource(R.string.ui_kit_style_miuix))
    SettingsChoiceRow(
        title = stringResource(R.string.pref_ui_kit_style_title),
        summary = if (style == UiKitStyle.Miuix) stringResource(R.string.pref_ui_kit_style_summary) else options[style.value],
        miuixIcon = MiuixIcons.Symbol.ThemeCategories,
        options = options,
        selectedIndex = style.value,
        onSelect = viewModel::setUiKitStyle,
    )
}

@Composable
internal fun ThemeSettingsItem(onNavigateToThemeSettings: () -> Unit) {
    val isMiuix = currentUiKitStyle() == UiKitStyle.Miuix
    SettingsItem(
        miuixIcon = MiuixIcons.Symbol.Theme,
        title = stringResource(R.string.pref_choose_theme_title),
        summary = stringResource(if (isMiuix) R.string.pref_theme_details_summary_miuix else R.string.pref_theme_details_summary),
        onClick = onNavigateToThemeSettings,
    )
}

@Composable
internal fun NotificationIconsItem(onNavigateToStatusBarIconSettings: () -> Unit) {
    val isMiuix = currentUiKitStyle() == UiKitStyle.Miuix
    SettingsItem(
        miuixIcon = MiuixIcons.Symbol.NotificationsStatusBar,
        title = stringResource(R.string.pref_color_status_bar_icon_title),
        summary = stringResource(if (isMiuix) R.string.pref_color_status_bar_icon_summary_miuix else R.string.pref_color_status_bar_icon_summary),
        onClick = onNavigateToStatusBarIconSettings,
    )
}

@Composable
internal fun CloudBackupBlock(
    onNavigateToCloudBackup: () -> Unit,
) {
    SettingsItem(
        miuixIcon = MiuixIcons.Symbol.BackupData,
        title = stringResource(R.string.cloud_backup_title),
        summary = if (currentUiKitStyle() == UiKitStyle.Miuix) "" else stringResource(R.string.cloud_backup_summary),
        onClick = { onNavigateToCloudBackup() },
    )
}

@Composable
internal fun DualAppItem(viewModel: SettingsViewModel, snackbarHostState: AppSnackbarHostState) {
    val scope = rememberCoroutineScope()
    val dualAppEnabled = viewModel.dualAppEnabled.collectAsStateWithLifecycle().value ?: return
    val dualAppProcessing by viewModel.dualAppProcessing.collectAsStateWithLifecycle()

    SettingsSwitchItem(
        miuixIcon = MiuixIcons.Symbol.MagicClone,
        title = stringResource(R.string.settings_dual_app_title),
        summary = stringResource(
            if (viewModel.canManageDualApp) {
                R.string.settings_dual_app_summary
            } else {
                R.string.settings_dual_app_primary_user_only_summary
            },
        ),
        checked = dualAppEnabled,
        enabled = viewModel.canManageDualApp && !dualAppProcessing,
    ) { enabled ->
        viewModel.setDualAppEnabled(enabled) { _, message ->
            scope.launch {
                snackbarHostState.showSnackbar(message)
            }
        }
    }
}

@Composable
internal fun ConfigurationItem(onNavigateToConfigurations: () -> Unit) {
    SettingsItem(
        miuixIcon = MiuixIcons.Symbol.Folder,
        title = stringResource(R.string.settings_configurations_management_title),
        summary = if (currentUiKitStyle() == UiKitStyle.Miuix) "" else stringResource(R.string.settings_configurations_entry_summary),
        onClick = onNavigateToConfigurations,
    )
}

@Composable
internal fun NotificationsBlock(viewModel: SettingsViewModel, snackbarHostState: AppSnackbarHostState) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val islandEnabled by viewModel.islandEnabled.collectAsStateWithLifecycle()
    val islandTimeout by viewModel.islandTimeout.collectAsStateWithLifecycle()
    val islandFirstFloat by viewModel.islandFirstFloat.collectAsStateWithLifecycle()
    val islandEnableFloat by viewModel.islandEnableFloat.collectAsStateWithLifecycle()
    val islandShowNotification by viewModel.islandShowNotification.collectAsStateWithLifecycle()
    val islandShowOriginalNotification by viewModel.islandShowOriginalNotification.collectAsStateWithLifecycle()
    val islandFocusNotification by viewModel.islandFocusNotification.collectAsStateWithLifecycle()
    val showSwitchFeedback = rememberSwitchFeedback(snackbarHostState)
    var showIslandTimeoutDialog by remember { mutableStateOf(false) }
    val islandTimeoutState = remember(islandTimeout) { TextFieldState(islandTimeout.toString()) }
    val islandTimeoutError = stringResource(R.string.pref_island_timeout_error)

    val islandEnabledTitle = stringResource(R.string.pref_island_enabled_title)
    SettingsSwitchItem(
        miuixIcon = MiuixIcons.Symbol.ControlCenter,
        title = islandEnabledTitle,
        summary = stringResource(R.string.pref_island_enabled_summary),
        checked = islandEnabled,
    ) { enabled ->
        viewModel.setIslandEnabled(enabled) { success ->
            if (success) notifyPrefChanged(context)
            showSwitchFeedback(islandEnabledTitle, enabled, success)
        }
    }

    SettingsItem(
        miuixIcon = MiuixIcons.Symbol.Timer,
        title = stringResource(R.string.pref_island_timeout_title),
        summary = pluralStringResource(
            R.plurals.pref_island_timeout_summary,
            islandTimeout,
            islandTimeout,
        ),
        enabled = islandEnabled,
    ) {
        islandTimeoutState.setTextAndPlaceCursorAtEnd(islandTimeout.toString())
        showIslandTimeoutDialog = true
    }

    val islandFirstFloatTitle = stringResource(R.string.pref_island_first_float_title)
    SettingsSwitchItem(
        miuixIcon = MiuixIcons.Symbol.NewWindow,
        title = islandFirstFloatTitle,
        summary = stringResource(R.string.pref_island_first_float_summary),
        checked = islandFirstFloat,
        enabled = islandEnabled,
    ) { enabled ->
        viewModel.setIslandFirstFloat(enabled) { success ->
            if (success) notifyPrefChanged(context)
            showSwitchFeedback(islandFirstFloatTitle, enabled, success)
        }
    }

    val islandEnableFloatTitle = stringResource(R.string.pref_island_enable_float_title)
    SettingsSwitchItem(
        miuixIcon = MiuixIcons.Symbol.SmallWindow,
        title = islandEnableFloatTitle,
        summary = stringResource(R.string.pref_island_enable_float_summary),
        checked = islandEnableFloat,
        enabled = islandEnabled,
    ) { enabled ->
        viewModel.setIslandEnableFloat(enabled) { success ->
            if (success) notifyPrefChanged(context)
            showSwitchFeedback(islandEnableFloatTitle, enabled, success)
        }
    }

    val islandShowNotificationTitle = stringResource(R.string.pref_island_show_notification_title)
    SettingsSwitchItem(
        miuixIcon = MiuixIcons.Symbol.Notifications,
        title = islandShowNotificationTitle,
        summary = stringResource(R.string.pref_island_show_notification_summary),
        checked = islandShowNotification,
        enabled = islandEnabled,
    ) { enabled ->
        viewModel.setIslandShowNotification(enabled) { success ->
            if (success) notifyPrefChanged(context)
            showSwitchFeedback(islandShowNotificationTitle, enabled, success)
        }
    }

    val islandShowOriginalNotificationTitle = stringResource(R.string.pref_island_show_original_notification_title)
    SettingsSwitchItem(
        miuixIcon = MiuixIcons.Symbol.Messages,
        title = islandShowOriginalNotificationTitle,
        summary = stringResource(R.string.pref_island_show_original_notification_summary),
        // Reflect the effective value: when the dynamic island is disabled the original is always
        // shown (no proxy can take over), so the toggle reads as enabled/on instead of a misleading
        // greyed-off state. See the island-disabled convergence in IslandOptionsSnapshotReader.merge.
        checked = !islandEnabled || islandShowOriginalNotification,
        enabled = islandEnabled,
    ) { enabled ->
        viewModel.setIslandShowOriginalNotification(enabled) { success ->
            if (success) notifyPrefChanged(context)
            showSwitchFeedback(islandShowOriginalNotificationTitle, enabled, success)
        }
    }

    val islandFocusNotificationTitle = stringResource(R.string.pref_island_focus_notif_title)
    SettingsSwitchItem(
        miuixIcon = MiuixIcons.Symbol.NotificationReminders,
        title = islandFocusNotificationTitle,
        summary = stringResource(R.string.pref_island_focus_notif_summary),
        checked = islandFocusNotification,
        enabled = islandEnabled,
    ) { enabled ->
        viewModel.setIslandFocusNotification(enabled) { success ->
            if (success) notifyPrefChanged(context)
            showSwitchFeedback(islandFocusNotificationTitle, enabled, success)
        }
    }

    if (showIslandTimeoutDialog) {
        val confirm: () -> Unit = {
            val days = islandTimeoutState.text.toString().toIntOrNull()
            if (days == null || days < 1) {
                scope.launch {
                    snackbarHostState.showSnackbar(islandTimeoutError)
                }
            } else {
                viewModel.setIslandTimeout(days) { success ->
                    if (success) notifyPrefChanged(context)
                    showSwitchFeedback(
                        context.getString(R.string.pref_island_timeout_title),
                        true,
                        success,
                    )
                }
                showIslandTimeoutDialog = false
            }
        }
        AppAlertDialog(
            onDismissRequest = { showIslandTimeoutDialog = false },
            title = { AppDialogTitle(stringResource(R.string.pref_island_timeout_title)) },
            text = {
                AppTextField(
                    state = islandTimeoutState,
                    supportingText = { AppText(stringResource(R.string.pref_island_timeout_hint)) },
                    singleLine = true,
                )
            },
            confirmButton = {
                if (currentUiKitStyle() == UiKitStyle.Miuix) {
                    DialogActionRow(
                        actions = listOf(
                            DialogAction(
                                label = stringResource(android.R.string.cancel),
                                onClick = { showIslandTimeoutDialog = false },
                                style = DialogActionStyle.Secondary,
                            ),
                            DialogAction(label = stringResource(android.R.string.ok), onClick = confirm),
                        ),
                    )
                } else {
                    AppTextButton(text = stringResource(android.R.string.ok), onClick = confirm)
                }
            },
            dismissButton = {
                if (currentUiKitStyle() == UiKitStyle.Expressive) {
                    AppTextButton(
                        text = stringResource(android.R.string.cancel),
                        onClick = { showIslandTimeoutDialog = false },
                    )
                }
            },
        )
    }
}

internal fun notifyPrefChanged(context: Context) {
    context.sendBroadcast(Intent(ACTION_PREF_CHANGED))
}

internal val allowsLogExport: Boolean
    get() = MagiskLogPolicy.current().allowsLogExport

@Composable
internal fun DiagnosticsBlock(viewModel: SettingsViewModel, snackbarHostState: AppSnackbarHostState) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val analyticsEnabled by viewModel.analyticsEnabled.collectAsStateWithLifecycle()
    val autoUpdateOnStart by viewModel.autoUpdateOnStart.collectAsStateWithLifecycle()
    val autoUpdateWifiOnly by viewModel.autoUpdateWifiOnly.collectAsStateWithLifecycle()
    val trackCiBuilds by viewModel.trackCiBuilds.collectAsStateWithLifecycle()
    val runtimeLogRetentionDays by viewModel.runtimeLogRetentionDays.collectAsStateWithLifecycle()
    val showSwitchFeedback = rememberSwitchFeedback(snackbarHostState)
    var showClearConfirmDialog by remember { mutableStateOf(false) }
    var showRuntimeLogRetentionDialog by remember { mutableStateOf(false) }
    val runtimeLogExportFailedTemplate = stringResource(R.string.runtime_log_export_failed)
    val runtimeLogSavedMessage = stringResource(R.string.runtime_log_saved)
    val runtimeLogSavedLocalOnlyMessage = stringResource(R.string.runtime_log_saved_local_only)
    val runtimeLogClearedMessage = stringResource(R.string.runtime_log_cleared)
    val runtimeLogClearPartialFailedTemplate = stringResource(R.string.runtime_log_clear_partial_failed)
    val runtimeLogRetentionDaysError = stringResource(R.string.settings_runtime_log_retention_days_error)

    fun formatMessage(template: String, vararg args: Any?): String {
        return String.format(Locale.getDefault(), template, *args)
    }

    val saveRuntimeLogLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip"),
    ) { destination ->
        if (destination == null) return@rememberLauncherForActivityResult
        Toast.makeText(context, R.string.runtime_log_exporting, Toast.LENGTH_SHORT).show()
        viewModel.saveRuntimeLogBundle(context, destination) { result ->
            val message = when {
                !result.success -> formatMessage(runtimeLogExportFailedTemplate, result.details)
                result.details.contains(RUNTIME_UNAVAILABLE_MARKER) -> runtimeLogSavedLocalOnlyMessage
                else -> runtimeLogSavedMessage
            }
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        }
    }

    fun saveRuntimeLogBundle() {
        scope.launch {
            // Fail fast instead of letting the foreground export run to completion:
            // the bundle pulls /data/adb/lspd/log, which a non-root device cannot read.
            // The manager-local fallback bundle reads only app-owned files, so an unreachable
            // runtime must stay exportable even without root.
            if (!viewModel.hasExportRootAccess() && !viewModel.exportFallsBackToLocalBundle()) {
                snackbarHostState.showSnackbar(
                    context.getString(
                        io.github.magisk317.uikit.R.string.uikit_log_export_need_root,
                    ),
                )
                return@launch
            }
            val timestamp = java.text.SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US)
                .format(java.util.Date())
            saveRuntimeLogLauncher.launch("mipush_logs_$timestamp.zip")
        }
    }

    fun clearRuntimeLogFolders() {
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                viewModel.clearRuntimeLogFolders(context)
            }
            snackbarHostState.showSnackbar(
                if (result.success) {
                    runtimeLogClearedMessage
                } else {
                    formatMessage(runtimeLogClearPartialFailedTemplate, result.details)
                },
            )
        }
    }

    val analyticsTitle = stringResource(R.string.settings_enable_analytics)
    RuntimeLogDiagnosticsItems(
        labels = RuntimeLogDiagnosticsLabels(
            shareLogTitle = stringResource(R.string.settings_get_log),
            shareLogSummary = stringResource(R.string.settings_get_log_summary),
            retentionTitle = stringResource(R.string.settings_runtime_log_retention_days),
            retentionSummary = pluralStringResource(
                R.plurals.settings_runtime_log_retention_days_summary,
                runtimeLogRetentionDays,
                runtimeLogRetentionDays,
            ),
            clearLogTitle = stringResource(R.string.runtime_log_clear_confirm_title),
            clearLogSummary = stringResource(R.string.runtime_log_clear_summary),
        ),
        state = RuntimeLogDiagnosticsState(
            analyticsEnabled = analyticsEnabled,
        ),
        callbacks = RuntimeLogDiagnosticsCallbacks(
            onShareLog = if (allowsLogExport) {
                { saveRuntimeLogBundle() }
            } else {
                {}
            },
            onRetentionClick = if (allowsLogExport) {
                { showRuntimeLogRetentionDialog = true }
            } else {
                {}
            },
            onClearLogClick = if (allowsLogExport) {
                { showClearConfirmDialog = true }
            } else {
                {}
            },
            onAnalyticsEnabledChange = if (!BuildConfig.DEBUG && !BuildConfig.IS_CI_BUILD) {
                { enabled ->
                    viewModel.setAnalyticsEnabled(enabled) { success ->
                        if (success) notifyPrefChanged(context)
                        showSwitchFeedback(analyticsTitle, enabled, success)
                    }
                }
            } else null,
        ),
        layout = RuntimeLogDiagnosticsLayout(
            shareEntryMode = RuntimeLogShareEntryMode.SEPARATE_ITEM,
            itemOrder = if (allowsLogExport) {
                listOf(
                    RuntimeLogDiagnosticsItem.SHARE_LOG,
                    RuntimeLogDiagnosticsItem.RETENTION,
                    RuntimeLogDiagnosticsItem.CLEAR_LOG,
                    RuntimeLogDiagnosticsItem.ANALYTICS,
                )
            } else {
                listOf(RuntimeLogDiagnosticsItem.ANALYTICS)
            },
        ),
        enabled = allowsLogExport,
    )

    if (!BuildConfig.DEBUG && !BuildConfig.IS_CI_BUILD && !ManagerBuildConfig.HAS_BILLING) {
        val autoUpdateOnStartTitle = stringResource(UiKitUpdateR.string.uikit_update_auto_check_on_start)
        SettingsSwitchItem(
            miuixIcon = MiuixIcons.Symbol.Update,
            title = autoUpdateOnStartTitle,
            summary = stringResource(R.string.pref_auto_update_on_start_summary),
            checked = autoUpdateOnStart,
        ) { enabled ->
            viewModel.setAutoUpdateOnStart(enabled) { success ->
                if (success) notifyPrefChanged(context)
                showSwitchFeedback(autoUpdateOnStartTitle, enabled, success)
            }
        }

        val autoUpdateWifiOnlyTitle = stringResource(UiKitUpdateR.string.uikit_update_auto_check_wifi_only)
        SettingsSwitchItem(
            miuixIcon = MiuixIcons.Symbol.Wifi63Bars,
            title = autoUpdateWifiOnlyTitle,
            summary = stringResource(R.string.pref_auto_update_wifi_only_summary),
            checked = autoUpdateWifiOnly,
            enabled = autoUpdateOnStart,
        ) { enabled ->
            viewModel.setAutoUpdateWifiOnly(enabled) { success ->
                if (success) notifyPrefChanged(context)
                showSwitchFeedback(autoUpdateWifiOnlyTitle, enabled, success)
            }
        }
    }

    val updateCoordinator = koinInject<VersionUpdateCoordinator>()
    if (!BuildConfig.DEBUG && !BuildConfig.IS_CI_BUILD) {
        val trackCiTitle = stringResource(R.string.settings_track_ci_builds_title)
        SettingsSwitchItem(
            miuixIcon = MiuixIcons.Symbol.AppRecording,
            title = trackCiTitle,
            summary = stringResource(R.string.settings_track_ci_builds_summary),
            checked = trackCiBuilds,
        ) { enabled ->
            viewModel.setTrackCiBuilds(enabled) { success ->
                if (success) notifyPrefChanged(context)
                showSwitchFeedback(trackCiTitle, enabled, success)
            }
        }
    }
    val checkReportChecking = stringResource(R.string.settings_check_report_checking)
    val checkReportManagerUpToDate = stringResource(R.string.settings_check_report_manager_up_to_date)
    val checkReportManagerAvailable = stringResource(R.string.settings_check_report_manager_available)
    val checkReportManagerFailed = stringResource(R.string.settings_check_report_manager_failed)
    val checkReportRuntimeUpToDate = stringResource(R.string.settings_check_report_runtime_up_to_date)
    val checkReportRuntimeAvailable = stringResource(R.string.settings_check_report_runtime_available)
    val checkReportRuntimeUnsupported = stringResource(R.string.settings_check_report_runtime_unsupported)
    val checkReportRuntimeFailed = stringResource(R.string.settings_check_report_runtime_failed)
    SettingsItem(
        miuixIcon = MiuixIcons.Symbol.SystemUpdate,
        title = stringResource(R.string.check_update_title),
        summary = stringResource(R.string.check_update_summary),
    ) {
        scope.launch {
            // Probe both targets; CI/debug builds surface the one paired OTA
            // dialog, while release builds retain the existing report path.
            snackbarHostState.showSnackbar(checkReportChecking)
            val report = if (!ManagerBuildConfig.HAS_BILLING && ManagerUpdateSources.isCiOrDebugBuild) {
                updateCoordinator.checkAndShowPaired()
            } else {
                val legacyReport = updateCoordinator.checkBoth()
                launch { updateCoordinator.installAvailable(legacyReport) }
                legacyReport
            }
            if (report == null) {
                snackbarHostState.showSnackbar("No update available")
                return@launch
            }
            val managerLine = when (val manager = report.manager) {
                is UpdateCheckResult.Available -> checkReportManagerAvailable.format(manager.manifest.versionName)
                is UpdateCheckResult.UpToDate -> checkReportManagerUpToDate
                is UpdateCheckResult.Failed -> checkReportManagerFailed
            }
            val runtimeLine = when (val runtime = report.runtime) {
                is XmsfLatestCheck.Available -> checkReportRuntimeAvailable.format(runtime.latest.versionName)
                is XmsfLatestCheck.UpToDate -> checkReportRuntimeUpToDate
                is XmsfLatestCheck.Unsupported -> checkReportRuntimeUnsupported
                is XmsfLatestCheck.Failed -> checkReportRuntimeFailed
            }
            snackbarHostState.showSnackbar("$managerLine\n$runtimeLine")
        }
    }

    if (showClearConfirmDialog) {
        ConfirmActionDialog(
            title = stringResource(R.string.runtime_log_clear_confirm_title),
            message = stringResource(R.string.runtime_log_clear_confirm_message),
            confirmText = stringResource(R.string.action_clear),
            cancelText = stringResource(android.R.string.cancel),
            onDismissRequest = { showClearConfirmDialog = false },
            onConfirm = {
                showClearConfirmDialog = false
                clearRuntimeLogFolders()
            },
        )
    }

    if (showRuntimeLogRetentionDialog) {
        NonNegativeIntegerInputDialog(
            title = stringResource(R.string.settings_runtime_log_retention_days),
            initialValue = runtimeLogRetentionDays,
            errorText = runtimeLogRetentionDaysError,
            onDismiss = { showRuntimeLogRetentionDialog = false },
            minimumValue = 1,
            supportingText = stringResource(R.string.settings_runtime_log_retention_days_hint),
        ) { days ->
            viewModel.setRuntimeLogRetentionDays(days) { success ->
                if (success) {
                    showRuntimeLogRetentionDialog = false
                } else {
                    showSwitchFeedback(
                        context.getString(R.string.settings_runtime_log_retention_days),
                        true,
                        false,
                    )
                }
            }
        }
    }
}

@Composable
internal fun SetXMPPServer() {
    XmppServerEditor { uiState, onEdit ->
        SettingsItem(
            miuixIcon = MiuixIcons.Symbol.MobileNetwork,
            title = stringResource(R.string.settings_XMPP_server),
            summary = when {
                uiState.loadFailed -> stringResource(R.string.settings_XMPP_server_load_failed)
                else -> uiState.configuredServer?.takeIf(String::isNotBlank)
                    ?: stringResource(R.string.settings_XMPP_server_summary)
            },
            enabled = uiState.isLoaded && !uiState.isSaving,
            onClick = onEdit,
        )
    }
}
