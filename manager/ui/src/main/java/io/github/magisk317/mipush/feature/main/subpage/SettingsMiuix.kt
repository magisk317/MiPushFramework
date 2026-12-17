package io.github.magisk317.mipush.feature.main.subpage

import androidx.annotation.StringRes
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.magisk317.mipush.feature.navigation.AppDestinations
import io.github.magisk317.mipush.main.viewmodel.SettingsViewModel
import io.github.magisk317.mipush.manager.R
import io.github.magisk317.uikit.common.AppSnackbarHost
import io.github.magisk317.uikit.common.AppSnackbarHostState
import io.github.magisk317.uikit.preference.AppArrowItem
import io.github.magisk317.uikit.surface.DoubleTapToTopOverlay
import io.github.magisk317.uikit.surface.PageScaffoldMiuix
import io.github.magisk317.uikit.surface.SectionColumn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ControlCenter
import top.yukonga.miuix.kmp.icon.symbol.Notifications
import top.yukonga.miuix.kmp.icon.symbol.SystemUpdate

@Composable
internal fun SettingsMiuix(
    contentPadding: PaddingValues,
    scrollState: ScrollState,
    scrollScope: CoroutineScope,
    snackbarHostState: AppSnackbarHostState,
    title: String = stringResource(R.string.main_settings),
    onBack: (() -> Unit)? = null,
    body: @Composable (PaddingValues, Modifier) -> Unit,
) {
    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    Box(modifier = Modifier.fillMaxSize()) {
        PageScaffoldMiuix(
            title = title,
            onBack = onBack,
            snackbarHost = {
                AppSnackbarHost(
                    hostState = snackbarHostState,
                    bottomPadding = contentPadding.calculateBottomPadding() + 16.dp,
                )
            },
            content = body,
        )
        DoubleTapToTopOverlay(
            onDoubleTap = { scrollScope.launch { scrollState.animateScrollTo(0) } },
            modifier = Modifier
                .padding(start = 72.dp, top = topInset, end = 112.dp)
                .fillMaxWidth()
                .height(64.dp),
        )
    }
}

internal enum class SettingsDetail(@StringRes val title: Int) {
    Notifications(R.string.settings_notifications_miuix),
    Integrations(R.string.settings_home_integrations_title),
    LogsAndUpdates(R.string.settings_log_updates_miuix),
    ;

    val route = AppDestinations.Settings.ROUTE + "/" + name
}

@Composable
internal fun SettingsMenuMiuix(
    onNavigateToThemeSettings: () -> Unit,
    onNavigateToConnectionStatus: () -> Unit,
    onNavigateToConfigurations: () -> Unit,
    onNavigateToCloudBackup: () -> Unit,
    onNavigateToSettingsDetail: (String) -> Unit,
) {
    Card(Modifier.fillMaxWidth()) {
        ThemeSettingsItem(onNavigateToThemeSettings)
        AppArrowItem(
            title = stringResource(SettingsDetail.Notifications.title),
            summary = stringResource(R.string.settings_notifications_summary_miuix),
            miuixIcon = MiuixIcons.Symbol.Notifications,
            onClick = { onNavigateToSettingsDetail(SettingsDetail.Notifications.route) },
        )
    }
    Card(Modifier.fillMaxWidth()) {
        ConnectionItems(onNavigateToConnectionStatus) {
            onNavigateToSettingsDetail(AppDestinations.PermissionCheck.ROUTE)
        }
        AppArrowItem(
            title = stringResource(SettingsDetail.Integrations.title),
            summary = stringResource(R.string.settings_integration_summary_miuix),
            miuixIcon = MiuixIcons.Symbol.ControlCenter,
            onClick = { onNavigateToSettingsDetail(SettingsDetail.Integrations.route) },
        )
    }
    Card(Modifier.fillMaxWidth()) {
        ConfigurationItem(onNavigateToConfigurations)
        CloudBackupBlock(onNavigateToCloudBackup)
        AppArrowItem(
            title = stringResource(SettingsDetail.LogsAndUpdates.title),
            miuixIcon = MiuixIcons.Symbol.SystemUpdate,
            onClick = { onNavigateToSettingsDetail(SettingsDetail.LogsAndUpdates.route) },
        )
    }
}

@Composable
internal fun SettingsDetailMiuix(
    detail: SettingsDetail,
    onBack: () -> Unit,
    onNavigateToStatusBarIconSettings: () -> Unit,
    viewModel: SettingsViewModel,
) {
    val scroll = rememberScrollState()
    val snackbar = remember { AppSnackbarHostState() }
    val insets = WindowInsets.navigationBars.asPaddingValues()
    SettingsMiuix(
        title = stringResource(detail.title),
        onBack = onBack,
        contentPadding = insets,
        scrollState = scroll,
        scrollScope = rememberCoroutineScope(),
        snackbarHostState = snackbar,
    ) { padding, scrollModifier ->
        SectionColumn(
            modifier = Modifier.fillMaxSize().verticalScroll(scroll).then(scrollModifier),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = padding.calculateTopPadding() + 12.dp,
                bottom = insets.calculateBottomPadding() + 12.dp,
            ),
        ) {
            when (detail) {
                SettingsDetail.Notifications -> {
                    Card(Modifier.fillMaxWidth()) { NotificationIconsItem(onNavigateToStatusBarIconSettings) }
                    Card(Modifier.fillMaxWidth()) { NotificationsBlock(viewModel, snackbar) }
                }
                SettingsDetail.Integrations -> {
                    LaunchedEffect(viewModel) { viewModel.refreshDualAppFromRuntime() }
                    Card(Modifier.fillMaxWidth()) { SetXMPPServer() }
                    Card(Modifier.fillMaxWidth()) { KeepAliveBlock(viewModel, snackbar) }
                    Card(Modifier.fillMaxWidth()) {
                        FreezeBlock(viewModel, snackbar)
                        DualAppItem(viewModel, snackbar)
                    }
                }
                SettingsDetail.LogsAndUpdates -> {
                    Card(Modifier.fillMaxWidth()) { DiagnosticsBlock(viewModel, snackbar) }
                }
            }
        }
    }
}
