@file:android.annotation.SuppressLint("LocalContextGetResourceValueCall")
@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package io.github.magisk317.mipush.feature.main.subpage

import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.magisk317.mipush.common.Constants
import io.github.magisk317.mipush.common.utils.Utils
import io.github.magisk317.mipush.feature.navigation.AppDestinations
import io.github.magisk317.mipush.feature.ui.theme.Theme
import io.github.magisk317.mipush.main.viewmodel.SettingsViewModel
import io.github.magisk317.mipush.main.viewmodel.SettingsViewModel.SectionId
import io.github.magisk317.mipush.manager.R
import io.github.magisk317.uikit.common.AppSnackbarHostState
import io.github.magisk317.uikit.scroll.ScrollChromeState
import io.github.magisk317.uikit.surface.SectionColumn
import io.github.magisk317.uikit.theme.UiKitStyle
import io.github.magisk317.uikit.theme.currentUiKitStyle
import io.github.magisk317.uikit.theme.spacing
import io.github.magisk317.xposed.logging.XLog
import io.github.magisk317.xposed.permission.PermissionBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.koin.compose.viewmodel.koinViewModel
import top.yukonga.miuix.kmp.utils.overScrollVertical

private val settingsPageLogger = XLog.tagged("SettingsPage")

@Composable
fun Settings(
    contentPadding: PaddingValues = PaddingValues(0.dp),
    viewModel: SettingsViewModel = koinViewModel(),
    onSectionChanged: (String?) -> Unit = {},
    onNavigateToConnectionStatus: () -> Unit = {},
    onNavigateToStatusBarIconSettings: () -> Unit = {},
    onNavigateToThemeSettings: () -> Unit = {},
    onNavigateToConfigurations: () -> Unit = {},
    onNavigateToCloudBackup: () -> Unit = {},
    onNavigateToSettingsDetail: (String) -> Unit = {},
    isActive: Boolean = true,
    scrollChromeState: ScrollChromeState? = null,
) {
    val snackbarHostState = remember { AppSnackbarHostState() }
    val scrollState = rememberScrollState()
    val scrollScope = rememberCoroutineScope()

    val body: @Composable (PaddingValues, Modifier) -> Unit = { listPadding, scrollModifier ->
        SettingsBody(
            listPadding = listPadding,
            scrollModifier = scrollModifier,
            scrollState = scrollState,
            contentPadding = contentPadding,
            viewModel = viewModel,
            onSectionChanged = onSectionChanged,
            onNavigateToConnectionStatus = onNavigateToConnectionStatus,
            onNavigateToStatusBarIconSettings = onNavigateToStatusBarIconSettings,
            onNavigateToThemeSettings = onNavigateToThemeSettings,
            onNavigateToConfigurations = onNavigateToConfigurations,
            onNavigateToCloudBackup = onNavigateToCloudBackup,
            onNavigateToSettingsDetail = onNavigateToSettingsDetail,
            isActive = isActive,
            snackbarHostState = snackbarHostState,
        )
    }

    when (currentUiKitStyle()) {
        UiKitStyle.Miuix -> SettingsMiuix(
            contentPadding = contentPadding,
            scrollState = scrollState,
            scrollScope = scrollScope,
            snackbarHostState = snackbarHostState,
            body = body,
        )

        UiKitStyle.Expressive -> SettingsMaterial(
            contentPadding = contentPadding,
            scrollChromeState = scrollChromeState,
            scrollState = scrollState,
            scrollScope = scrollScope,
            snackbarHostState = snackbarHostState,
            body = body,
        )
    }
}

@Composable
private fun SettingsBody(
    listPadding: PaddingValues,
    scrollModifier: Modifier,
    scrollState: androidx.compose.foundation.ScrollState,
    contentPadding: PaddingValues,
    viewModel: SettingsViewModel,
    onSectionChanged: (String?) -> Unit,
    onNavigateToConnectionStatus: () -> Unit,
    onNavigateToStatusBarIconSettings: () -> Unit,
    onNavigateToThemeSettings: () -> Unit,
    onNavigateToConfigurations: () -> Unit,
    onNavigateToCloudBackup: () -> Unit,
    onNavigateToSettingsDetail: (String) -> Unit,
    isActive: Boolean,
    snackbarHostState: AppSnackbarHostState,
) {
    val title = stringResource(R.string.main_settings)
    val miuix = currentUiKitStyle() == UiKitStyle.Miuix
    var hasLoadedRuntimeState by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(title) {
        onSectionChanged(title)
    }
    LaunchedEffect(isActive) {
        if (miuix || !isActive || hasLoadedRuntimeState) return@LaunchedEffect
        // Settings state is not part of the tab transition; defer the runtime binder read.
        withFrameNanos { }
        viewModel.refreshDualAppFromRuntime()
        hasLoadedRuntimeState = true
    }

    SectionColumn(
        modifier = Modifier
            .fillMaxSize()
            // The settings menu is shorter than the viewport, so the scrollable never reaches a
            // bound and the theme's MiuixOverscrollFactory never receives a leftover delta: the
            // page feels dead to a drag. overScrollVertical drives the same spring from the raw
            // drag instead, which is miuix's documented remedy for content that fits. It must stay
            // ahead of verticalScroll because the modifier owns the drag gesture once it can move.
            .then(if (miuix) Modifier.overScrollVertical() else Modifier)
            .verticalScroll(scrollState)
            .then(scrollModifier),
        contentPadding = PaddingValues(
            start = MaterialTheme.spacing.medium,
            top = listPadding.calculateTopPadding() + if (miuix) MaterialTheme.spacing.medium else MaterialTheme.spacing.small,
            end = MaterialTheme.spacing.medium,
            bottom = contentPadding.calculateBottomPadding() + MaterialTheme.spacing.large,
        ),
        verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.medium),
    ) {
        if (miuix) {
            SettingsMenuMiuix(
                onNavigateToThemeSettings = onNavigateToThemeSettings,
                onNavigateToConnectionStatus = onNavigateToConnectionStatus,
                onNavigateToConfigurations = onNavigateToConfigurations,
                onNavigateToCloudBackup = onNavigateToCloudBackup,
                onNavigateToSettingsDetail = onNavigateToSettingsDetail,
            )
            return@SectionColumn
        }
        val expanded by viewModel.sectionExpanded.collectAsStateWithLifecycle()
        @Composable
        fun Group(
            id: SectionId,
            @StringRes title: Int,
            @StringRes summary: Int,
            content: @Composable ColumnScope.() -> Unit,
        ) {
            SettingsSectionCard(
                title = stringResource(title),
                summary = stringResource(summary),
                expanded = expanded[id],
                onExpandedChange = { viewModel.toggleSection(id) },
                content = content,
            )
        }

        Group(SectionId.APPEARANCE, R.string.settings_home_appearance_title, R.string.settings_home_appearance_summary) {
            ThemeSettingsItem(onNavigateToThemeSettings)
            NotificationIconsItem(onNavigateToStatusBarIconSettings)
        }

        Group(SectionId.SERVICE, R.string.settings_home_service_title, R.string.settings_home_service_summary) {
            SetXMPPServer()
            ConnectionItems(onNavigateToConnectionStatus) {
                onNavigateToSettingsDetail(AppDestinations.PermissionCheck.ROUTE)
            }
        }

        Group(SectionId.NOTIFICATIONS, R.string.settings_home_notifications_title, R.string.settings_home_notifications_summary) {
            NotificationsBlock(viewModel, snackbarHostState)
        }

        Group(SectionId.INTEGRATIONS, R.string.settings_home_integrations_title, R.string.settings_home_integrations_summary) {
            KeepAliveBlock(viewModel, snackbarHostState)
            FreezeBlock(viewModel, snackbarHostState)
            DualAppItem(viewModel, snackbarHostState)
            ConfigurationItem(onNavigateToConfigurations)
        }

        Group(SectionId.DIAGNOSTICS, R.string.settings_home_services_title, R.string.settings_home_services_summary) {
            DiagnosticsBlock(viewModel, snackbarHostState)
        }

        Group(SectionId.BACKUP, R.string.settings_home_backup_title, R.string.settings_home_backup_summary) {
            CloudBackupBlock(onNavigateToCloudBackup)
        }
    }
}

@Composable
fun SettingsPagePreview() {
    Utils.context = LocalContext.current
    Theme {
        Settings(PaddingValues(0.dp))
    }
}

internal suspend fun toggleAccessibilityServiceViaRoot(context: android.content.Context, enable: Boolean): Boolean {
    return withContext(Dispatchers.IO) {
        val component = ComponentName(
            Constants.SERVICE_APP_NAME,
            Constants.KEEPALIVE_ACCESSIBILITY_SERVICE_CLASS,
        ).flattenToString()
        val currentServices = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        )
        // An empty list means the service is already in the requested state, so no su round trip.
        val commands = PermissionBridge.accessibilityCommands(currentServices, component, enable)
        commands.isEmpty() || PermissionBridge.runRoot(commands, timeoutMillis = ROOT_TOGGLE_TIMEOUT_MILLIS) { message ->
            settingsPageLogger.w("keepalive accessibility toggle: $message")
        }
    }
}

/** Root on some devices waits on a Magisk prompt; cap the wait so the toggle cannot hang the UI. */
private const val ROOT_TOGGLE_TIMEOUT_MILLIS = 8_000L
