package io.github.magisk317.mipush.feature.main.subpage

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.magisk317.mipush.manager.R
import io.github.magisk317.mipush.manager.api.ManagerProtocol
import io.github.magisk317.uikit.R as UiKitR
import io.github.magisk317.uikit.common.AppSnackbarHost
import io.github.magisk317.uikit.common.AppSnackbarHostState
import io.github.magisk317.uikit.surface.MiuixStatusCheckCard
import io.github.magisk317.uikit.surface.OverviewValueState
import io.github.magisk317.uikit.surface.PageScaffoldMiuix
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Favorites
import top.yukonga.miuix.kmp.icon.symbol.Link
import top.yukonga.miuix.kmp.icon.symbol.Messages
import top.yukonga.miuix.kmp.icon.symbol.MyDevice
import top.yukonga.miuix.kmp.icon.symbol.Notifications
import top.yukonga.miuix.kmp.icon.symbol.Processor
import top.yukonga.miuix.kmp.icon.symbol.Send
import top.yukonga.miuix.kmp.icon.symbol.Tags
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.symbol.Symbol
import top.yukonga.miuix.kmp.symbol.SymbolWeights
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun OverviewMiuix(
    state: OverviewUiState,
    actions: OverviewActions,
    contentPadding: PaddingValues,
    snackbarHostState: AppSnackbarHostState,
    managerValueState: OverviewValueState? = null,
    runtimeValueState: OverviewValueState? = null,
) {
    val scrollState = rememberScrollState()
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val unknown = stringResource(UiKitR.string.unknown)
    val runtimeVersion = state.runtimeVersionName ?: unknown
    val connected = state.connectionState == ManagerProtocol.CONNECTION_STATE_CONNECTED

    PageScaffoldMiuix(
        title = stringResource(R.string.app_name),
        snackbarHost = {
            AppSnackbarHost(
                hostState = snackbarHostState,
                bottomPadding = contentPadding.calculateBottomPadding() + 16.dp,
            )
        },
    ) { listPadding, scrollModifier ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .then(scrollModifier)
                .padding(
                    start = 12.dp,
                    top = listPadding.calculateTopPadding() + 12.dp,
                    end = 12.dp,
                    bottom = maxOf(contentPadding.calculateBottomPadding(), bottomInset) + 16.dp,
                ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            MiuixStatusCheckCard(
                passed = connected,
                title = stringResource(
                    if (connected) {
                        R.string.overview_status_working
                    } else {
                        R.string.overview_status_not_connected
                    },
                ),
                badge = runtimeVersion,
                summary = stringResource(state.connectionState.statusBadgeLabel()),
                onClick = actions.onStatusCardClick,
            )

            Card(modifier = Modifier.fillMaxWidth()) {
                OverviewInfoRows(
                    state, actions, managerValueState, runtimeValueState,
                    managerIcon = MiuixIcons.Symbol.Tags.overviewIcon(),
                    runtimeIcon = MiuixIcons.Symbol.Notifications.overviewIcon(),
                    deviceIcon = MiuixIcons.Symbol.MyDevice.overviewIcon(),
                    androidIcon = MiuixIcons.Symbol.Processor.overviewIcon(),
                )
            }

            Card(modifier = Modifier.fillMaxWidth()) {
                MiuixActionRow(
                    icon = MiuixIcons.Symbol.Send,
                    label = UiKitR.string.uikit_pref_join_telegram_group_title,
                    summary = UiKitR.string.uikit_pref_join_telegram_group_summary,
                    onClick = actions.onJoinTelegram,
                )
                MiuixActionRow(
                    icon = MiuixIcons.Symbol.Messages,
                    label = UiKitR.string.uikit_pref_join_qq_channel_title,
                    summary = UiKitR.string.uikit_pref_join_qq_channel_summary,
                    onClick = actions.onJoinQqChannel,
                )
                MiuixActionRow(
                    icon = MiuixIcons.Symbol.Link,
                    label = UiKitR.string.uikit_pref_source_code_title,
                    summary = UiKitR.string.uikit_pref_source_code_summary,
                    onClick = actions.onSourceCode,
                )
                MiuixActionRow(
                    icon = MiuixIcons.Symbol.Favorites,
                    label = UiKitR.string.uikit_pref_donate_by_alipay_title,
                    summary = UiKitR.string.uikit_dialog_donate_summary,
                    onClick = actions.onDonate,
                )
            }
        }
    }
}

@StringRes
internal fun String?.statusBadgeLabel(): Int = when (this) {
    ManagerProtocol.CONNECTION_STATE_IDLE -> R.string.connection_status_state_idle
    ManagerProtocol.CONNECTION_STATE_DISCONNECTING -> R.string.connection_status_state_disconnecting
    ManagerProtocol.CONNECTION_STATE_CONNECTED -> R.string.connection_status_state_connected
    ManagerProtocol.CONNECTION_STATE_CONNECTING -> R.string.connection_status_state_connecting
    ManagerProtocol.CONNECTION_STATE_DISCONNECTED -> R.string.connection_status_state_disconnected
    else -> R.string.connection_status_unknown
}

@Composable
private fun VariableSymbol.overviewIcon() = remember(this) { toImageVector(SymbolWeights.Medium) }

@Composable
private fun MiuixActionRow(
    icon: VariableSymbol,
    @StringRes label: Int,
    @StringRes summary: Int,
    onClick: () -> Unit,
) {
    ArrowPreference(
        title = stringResource(label),
        summary = stringResource(summary),
        startAction = {
            Symbol(
                symbol = icon,
                contentDescription = null,
                modifier = Modifier.size(24.dp),
                weight = SymbolWeights.Medium,
                tint = MiuixTheme.colorScheme.onSurface,
            )
        },
        onClick = onClick,
    )
}
