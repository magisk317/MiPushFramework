package io.github.magisk317.mipush.feature.main.subpage

import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.magisk317.mipush.feature.ui.theme.Theme
import io.github.magisk317.uikit.surface.navigation.StandalonePage
import io.github.magisk317.mipush.main.viewmodel.ConnectionStatusViewModel
import io.github.magisk317.mipush.main.viewmodel.ReconnectFeedback
import io.github.magisk317.mipush.manager.R
import io.github.magisk317.mipush.manager.application.ManagerConnectionSnapshot
import io.github.magisk317.mipush.common.BuildConfig
import io.github.magisk317.mipush.manager.connection.SystemUiHookLiveness
import io.github.magisk317.mipush.manager.connection.classifySystemUiHook
import io.github.magisk317.mipush.manager.connection.systemUiHookCommitIsStale
import io.github.magisk317.uikit.surface.AppIcon
import io.github.magisk317.uikit.surface.DetailSectionCard
import io.github.magisk317.uikit.surface.SectionColumn
import io.github.magisk317.uikit.surface.WorkspaceListItem
import io.github.magisk317.uikit.text.AppText
import io.github.magisk317.uikit.text.AppTextRole
import io.github.magisk317.uikit.theme.AppColorRole
import io.github.magisk317.uikit.theme.UiKitStyle
import io.github.magisk317.uikit.theme.appColor
import io.github.magisk317.uikit.theme.applyEdgeToEdge
import io.github.magisk317.uikit.theme.currentUiKitStyle
import io.github.magisk317.uikit.theme.spacing
import org.koin.androidx.viewmodel.ext.android.viewModel

private val ConnectedIndicatorColor = Color(0xFF4CAF50)
private val ConnectingIndicatorColor = Color(0xFFFFC107)
private val DisconnectedIndicatorColor = Color(0xFFF44336)

internal fun connectionStatusIndicatorColor(state: String?): Color = when (state) {
    "Connected" -> ConnectedIndicatorColor
    "Connecting" -> ConnectingIndicatorColor
    "Disconnected" -> DisconnectedIndicatorColor
    else -> Color.Gray
}

open class ConnectionStatusPage : AppCompatActivity() {
    private val viewModel: ConnectionStatusViewModel by viewModel()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyEdgeToEdge(this)
        setContent {
            Theme {
                StandalonePage {
                    ConnectionStatusContent(
                        viewModel = viewModel,
                        onBack = { finish() },
                    )
                }
            }
        }
    }
}

@Composable
fun ConnectionStatusContent(
    viewModel: ConnectionStatusViewModel,
    onBack: () -> Unit,
) {
    val snapshot by viewModel.snapshot.collectAsStateWithLifecycle()
    val currentTimeMs by viewModel.currentTimeMs.collectAsStateWithLifecycle()
    val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
    val isReconnecting by viewModel.isReconnecting.collectAsStateWithLifecycle()
    val context = LocalContext.current

    LaunchedEffect(Unit) {
        viewModel.startAutoRefresh()
    }
    LaunchedEffect(viewModel) {
        viewModel.reconnectFeedback.collect { feedback ->
            val message = when (feedback) {
                ReconnectFeedback.REQUESTED -> R.string.connection_status_reconnect_requested
                ReconnectFeedback.FAILED -> R.string.connection_status_reconnect_failed
            }
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }
    DisposableEffect(Unit) {
        onDispose { viewModel.stopAutoRefresh() }
    }
    LaunchedEffect(viewModel) {
        viewModel.systemUiRestartFeedback.collect { feedback ->
            val message = when (feedback) {
                ConnectionStatusViewModel.SystemUiRestartFeedback.RESTARTED ->
                    R.string.connection_status_systemui_restart_requested

                ConnectionStatusViewModel.SystemUiRestartFeedback.FAILED ->
                    R.string.connection_status_systemui_restart_failed
            }
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }

    val body: @Composable (PaddingValues, Modifier) -> Unit = { listPadding, scrollModifier ->
        ConnectionStatusBody(
            listPadding = listPadding,
            scrollModifier = scrollModifier,
            snapshot = snapshot,
            currentTimeMs = currentTimeMs,
            viewModel = viewModel,
        )
    }
    when (currentUiKitStyle()) {
        UiKitStyle.Miuix -> ConnectionStatusMiuix(
            onBack = onBack,
            isReconnecting = isReconnecting,
            isRefreshing = isRefreshing,
            onReconnect = viewModel::forceReconnect,
            onRefresh = viewModel::refresh,
            body = body,
        )

        UiKitStyle.Expressive -> ConnectionStatusMaterial(
            onBack = onBack,
            isReconnecting = isReconnecting,
            isRefreshing = isRefreshing,
            onReconnect = viewModel::forceReconnect,
            onRefresh = viewModel::refresh,
            body = body,
        )
    }
}

@Composable
private fun ConnectionStatusBody(
    listPadding: PaddingValues,
    scrollModifier: Modifier,
    snapshot: ManagerConnectionSnapshot?,
    currentTimeMs: Long,
    viewModel: ConnectionStatusViewModel,
) {
    val miuix = currentUiKitStyle() == UiKitStyle.Miuix
    val bottomInset = if (miuix) WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() else 0.dp
    SectionColumn(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .then(scrollModifier),
        contentPadding = PaddingValues(
            start = MaterialTheme.spacing.medium,
            top = listPadding.calculateTopPadding() + if (miuix) 12.dp else MaterialTheme.spacing.small,
            end = MaterialTheme.spacing.medium,
            bottom = bottomInset + MaterialTheme.spacing.large,
        ),
        verticalArrangement = Arrangement.spacedBy(if (miuix) 6.dp else MaterialTheme.spacing.medium),
    ) {
        val data = snapshot
        if (data == null) {
            AppText(
                text = stringResource(R.string.connection_status_loading),
                color = appColor(AppColorRole.OnSurface),
                role = AppTextRole.Body,
                modifier = Modifier.padding(top = MaterialTheme.spacing.large),
            )
        } else {
            if (!miuix) ConnectionStateHeader(data)
            ModuleHookSection(data, viewModel, currentTimeMs)
            XmppServerEditor { uiState, onEditHost ->
                ServerSection(
                    data = data,
                    onEditHost = onEditHost.takeIf {
                        uiState.isLoaded && !uiState.isSaving
                    },
                )
            }
            TimingSection(data, currentTimeMs)
            HeartbeatSection(data)
            RecoverySection(data)
            MessagesSection(data)
            ChannelsSection(data)
        }
    }
}

@Composable
private fun ConnectionStateHeader(data: ManagerConnectionSnapshot) {
    val stateLabel = when (data.connectionState) {
        "Connected" -> stringResource(R.string.connection_status_state_connected)
        "Connecting" -> stringResource(R.string.connection_status_state_connecting)
        "Disconnected" -> stringResource(R.string.connection_status_state_disconnected)
        else -> stringResource(R.string.connection_status_unknown)
    }
    val session = stringResource(R.string.connection_status_session_count, data.connectionSessionCount)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = MaterialTheme.spacing.small),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.medium),
    ) {
        val indicatorColor = connectionStatusIndicatorColor(data.connectionState)
        Box(
            modifier = Modifier
                .size(14.dp)
                .clip(CircleShape)
                .background(indicatorColor)
        )
        Column {
            AppText(
                text = stateLabel,
                role = AppTextRole.Subtitle,
                fontWeight = FontWeight.Bold,
                color = appColor(AppColorRole.OnSurface),
            )
            AppText(
                text = session,
                role = AppTextRole.BodySmall,
                color = appColor(AppColorRole.OnSurfaceVariant),
            )
        }
    }
}

/**
 * Xposed hook readiness. These two flags are the difference between MiPush owning notification
 * delivery through the system hooks and falling back to posting locally as XMSF, so they belong in
 * diagnostics rather than on the home card.
 */
@Composable
private fun ModuleHookSection(
    data: ManagerConnectionSnapshot,
    viewModel: ConnectionStatusViewModel,
    currentTimeMs: Long,
) {
    val active = stringResource(R.string.connection_status_module_hooked)
    val inactive = stringResource(R.string.connection_status_module_not_hooked)
    val miuix = currentUiKitStyle() == UiKitStyle.Miuix
    var showRestartDialog by remember { mutableStateOf(false) }
    DetailSectionCard(
        title = stringResource(if (miuix) R.string.connection_status_section_miuix else R.string.connection_status_section_module),
    ) {
        if (miuix) {
            MiuixConnectionRow(
                label = stringResource(R.string.connection_status_session),
                value = stringResource(data.connectionState.statusBadgeLabel()),
                summary = stringResource(R.string.connection_status_session_count, data.connectionSessionCount),
                onClick = null,
            )
        }
        InfoRow(
            label = stringResource(R.string.connection_status_module_notification_hook),
            value = if (data.moduleHooked) active else inactive,
            summary = stringResource(
                if (miuix) R.string.connection_status_module_notification_hook_summary_miuix
                else R.string.connection_status_module_notification_hook_summary,
            ),
        )
        InfoRow(
            label = stringResource(R.string.connection_status_module_identity_hook),
            value = if (data.identityHooked) active else inactive,
            summary = stringResource(
                if (miuix) R.string.connection_status_module_identity_hook_summary_miuix
                else R.string.connection_status_module_identity_hook_summary,
            ),
        )
        SystemUiHookRow(
            data = data,
            currentTimeMs = currentTimeMs,
            onRestart = { showRestartDialog = true },
        )
    }
    if (showRestartDialog) {
        AlertDialog(
            onDismissRequest = { showRestartDialog = false },
            title = {
                AppText(
                    text = stringResource(R.string.connection_status_systemui_restart_dialog_title),
                    role = AppTextRole.Subtitle,
                    color = appColor(AppColorRole.OnSurface),
                )
            },
            text = {
                AppText(
                    text = stringResource(R.string.connection_status_systemui_restart_dialog_text),
                    role = AppTextRole.Body,
                    color = appColor(AppColorRole.OnSurfaceVariant),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showRestartDialog = false
                        viewModel.restartSystemUi()
                    },
                ) {
                    AppText(
                        text = stringResource(R.string.connection_status_systemui_restart_dialog_confirm),
                        role = AppTextRole.Body,
                        color = appColor(AppColorRole.OnSurface),
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showRestartDialog = false }) {
                    AppText(
                        text = stringResource(R.string.connection_status_systemui_restart_dialog_cancel),
                        role = AppTextRole.Body,
                        color = appColor(AppColorRole.OnSurfaceVariant),
                    )
                }
            },
        )
    }
}

@Composable
private fun SystemUiHookRow(
    data: ManagerConnectionSnapshot,
    currentTimeMs: Long,
    onRestart: () -> Unit,
) {
    val liveness = classifySystemUiHook(data.systemUiHookSeenAtMs, currentTimeMs)
    val commitStale = systemUiHookCommitIsStale(data.systemUiHookGitCommit, BuildConfig.GIT_COMMIT)
    val value = when {
        liveness == SystemUiHookLiveness.NEVER ->
            stringResource(R.string.connection_status_systemui_hook_never)

        liveness == SystemUiHookLiveness.STALE || commitStale ->
            stringResource(R.string.connection_status_systemui_hook_stale)

        else -> stringResource(R.string.connection_status_systemui_hook_live)
    }
    val ageSeconds = if (data.systemUiHookSeenAtMs > 0L) {
        ((currentTimeMs - data.systemUiHookSeenAtMs) / 1000L).coerceAtLeast(0L)
    } else {
        0L
    }
    val summary = when {
        liveness == SystemUiHookLiveness.NEVER ->
            stringResource(R.string.connection_status_systemui_hook_summary_never)

        commitStale -> stringResource(
            R.string.connection_status_systemui_hook_summary_commit_stale,
            data.systemUiHookGitCommit,
        )

        liveness == SystemUiHookLiveness.STALE -> stringResource(
            R.string.connection_status_systemui_hook_summary_stale,
            ageSeconds,
            data.systemUiHookPid,
        )

        else -> stringResource(
            R.string.connection_status_systemui_hook_summary_live,
            ageSeconds,
            data.systemUiHookPid,
            data.systemUiHookGitCommit,
        )
    }
    InfoRow(
        label = stringResource(R.string.connection_status_systemui_hook),
        value = value,
        summary = summary,
        onClick = if (liveness == SystemUiHookLiveness.LIVE && !commitStale) null else onRestart,
    )
}

@Composable
private fun ServerSection(
    data: ManagerConnectionSnapshot,
    onEditHost: (() -> Unit)?,
) {
    val na = stringResource(R.string.connection_status_not_available)
    DetailSectionCard(title = stringResource(R.string.connection_status_section_server)) {
        InfoRow(
            label = stringResource(R.string.connection_status_host),
            value = data.serverHost ?: na,
            summary = stringResource(R.string.connection_status_host_summary),
            onClick = onEditHost,
        )
        InfoRow(
            label = stringResource(R.string.connection_status_ip),
            value = data.serverIp ?: na,
            summary = stringResource(R.string.connection_status_ip_summary),
        )
    }
}

@Composable
private fun TimingSection(data: ManagerConnectionSnapshot, currentTimeMs: Long) {
    val na = stringResource(R.string.connection_status_not_available)
    DetailSectionCard(title = stringResource(R.string.connection_status_section_timing)) {
        InfoRow(
            label = stringResource(R.string.connection_status_connected_at),
            value = formatTimestamp(data.connectedAtMs, na),
            summary = stringResource(R.string.connection_status_connected_at_summary),
        )
        if (data.connectedAtMs > 0 && data.connectionState == "Connected") {
            val durationMs = currentTimeMs - data.connectedAtMs
            InfoRow(
                label = stringResource(R.string.connection_status_session_duration),
                value = formatDuration(durationMs),
                summary = stringResource(R.string.connection_status_session_duration_summary),
            )
        }
    }
}

@Composable
private fun HeartbeatSection(data: ManagerConnectionSnapshot) {
    DetailSectionCard(title = stringResource(R.string.connection_status_section_heartbeat)) {
        InfoRow(
            label = stringResource(R.string.connection_status_keepalive_interval),
            value = "${data.keepAliveIntervalMs / 1000}s",
            summary = stringResource(R.string.connection_status_keepalive_interval_summary),
        )
        InfoRow(
            label = stringResource(R.string.connection_status_ping_interval),
            value = "${data.pingIntervalMs / 1000}s",
            summary = stringResource(R.string.connection_status_ping_interval_summary),
        )
        InfoRow(
            label = stringResource(R.string.connection_status_timer),
            value = data.timerClassName?.substringAfterLast('.') ?: stringResource(R.string.connection_status_unknown),
            summary = stringResource(R.string.connection_status_timer_summary),
        )
        InfoRow(
            label = stringResource(R.string.connection_status_exact_alarm),
            value = stringResource(
                if (data.exactAlarmAvailable) R.string.connection_status_available
                else R.string.connection_status_unavailable,
            ),
            summary = stringResource(R.string.connection_status_exact_alarm_summary),
        )
        InfoRow(
            label = stringResource(R.string.connection_status_alarm_mode),
            value = data.alarmMode ?: stringResource(R.string.connection_status_unknown),
            summary = data.alarmFallbackReason ?: stringResource(R.string.connection_status_alarm_mode_summary),
        )
        InfoRow(
            label = stringResource(R.string.connection_status_alarm_alive),
            value = stringResource(
                if (data.alarmAlive) R.string.connection_status_active
                else R.string.connection_status_inactive,
            ),
            summary = stringResource(R.string.connection_status_alarm_alive_summary),
        )
        InfoRow(
            label = stringResource(R.string.connection_status_next_timer),
            value = formatTimestamp(data.nextTimerAtMs, stringResource(R.string.connection_status_unknown)),
            summary = stringResource(R.string.connection_status_next_timer_summary),
        )
        InfoRow(
            label = stringResource(R.string.connection_status_last_timer_callback),
            value = formatTimestamp(data.lastTimerCallbackAtMs, stringResource(R.string.connection_status_unknown)),
            summary = stringResource(
                R.string.connection_status_timer_callback_delay,
                data.lastTimerCallbackDelayMs,
            ),
        )
        InfoRow(
            label = stringResource(R.string.connection_status_doze_whitelist),
            value = stringResource(
                if (data.deviceIdleWhitelistXmsf) R.string.connection_status_enabled
                else R.string.connection_status_disabled,
            ),
            summary = stringResource(
                R.string.connection_status_doze_whitelist_summary,
                data.checkedPackageName,
            ),
        )
        InfoRow(
            label = stringResource(R.string.connection_status_device_idle),
            value = stringResource(
                if (data.deviceIdle) R.string.connection_status_active
                else R.string.connection_status_inactive,
            ),
            summary = stringResource(R.string.connection_status_device_idle_summary),
        )
    }
}

@Composable
private fun RecoverySection(data: ManagerConnectionSnapshot) {
    val na = stringResource(R.string.connection_status_unknown)
    DetailSectionCard(title = stringResource(R.string.connection_status_section_recovery)) {
        InfoRow(
            label = stringResource(R.string.connection_status_last_disconnect_reason),
            value = data.lastDisconnectReason?.let(::formatDisconnectReason) ?: na,
            summary = stringResource(R.string.connection_status_last_disconnect_reason_summary),
        )
        InfoRow(
            label = stringResource(R.string.connection_status_last_ping),
            value = formatTimestamp(data.lastPingSentAtMs, na),
            summary = stringResource(R.string.connection_status_last_ping_summary),
        )
        InfoRow(
            label = stringResource(R.string.connection_status_last_read_alive),
            value = formatTimestamp(data.lastReadAliveAtMs, na),
            summary = stringResource(R.string.connection_status_last_read_alive_summary),
        )
        InfoRow(
            label = stringResource(R.string.connection_status_last_timeout),
            value = formatTimestamp(data.lastPingTimeoutAtMs, na),
            summary = stringResource(R.string.connection_status_last_timeout_summary),
        )
        InfoRow(
            label = stringResource(R.string.connection_status_reconnect_started),
            value = formatTimestamp(data.lastReconnectStartedAtMs, na),
            summary = stringResource(R.string.connection_status_reconnect_started_summary),
        )
        InfoRow(
            label = stringResource(R.string.connection_status_reconnect_latency),
            value = if (data.lastReconnectLatencyMs > 0) {
                formatDuration(data.lastReconnectLatencyMs)
            } else {
                na
            },
            summary = stringResource(R.string.connection_status_reconnect_latency_summary),
        )
        InfoRow(
            label = stringResource(R.string.connection_status_disconnect_to_reconnect),
            value = data.lastDisconnectToReconnectLatencyMs.takeIf { it > 0L }
                ?.let(::formatDuration) ?: na,
            summary = stringResource(R.string.connection_status_disconnect_to_reconnect_summary),
        )
        InfoRow(
            label = stringResource(R.string.connection_status_reconnect_to_connected),
            value = data.lastReconnectToConnectedLatencyMs.takeIf { it > 0L }
                ?.let(::formatDuration) ?: na,
            summary = stringResource(R.string.connection_status_reconnect_to_connected_summary),
        )
    }
}

private fun formatDisconnectReason(reason: Int): String = when (reason) {
    DISCONNECT_REASON_PING_TIMEOUT -> "PING_TIMEOUT ($DISCONNECT_REASON_PING_TIMEOUT)"
    DISCONNECT_REASON_READ_ERROR -> "READ_ERROR ($DISCONNECT_REASON_READ_ERROR)"
    else -> reason.toString()
}

private const val DISCONNECT_REASON_PING_TIMEOUT = 22
private const val DISCONNECT_REASON_READ_ERROR = 9

@Composable
private fun MessagesSection(data: ManagerConnectionSnapshot) {
    DetailSectionCard(title = stringResource(R.string.connection_status_section_messages)) {
        InfoRow(
            label = stringResource(R.string.connection_status_downstream),
            value = "${data.downstreamMessageCount}",
            summary = stringResource(R.string.connection_status_downstream_summary),
        )
        InfoRow(
            label = stringResource(R.string.connection_status_delivered),
            value = "${data.deliveredToAppCount}",
            summary = stringResource(R.string.connection_status_delivered_summary),
        )
        InfoRow(
            label = stringResource(R.string.connection_status_duplicates),
            value = "${data.duplicateMessageCount}",
            summary = stringResource(R.string.connection_status_duplicates_summary),
        )
        InfoRow(
            label = stringResource(R.string.connection_status_acks),
            value = "${data.ackMessageCount}",
            summary = stringResource(R.string.connection_status_acks_summary),
        )
    }
}

@Composable
private fun ChannelsSection(data: ManagerConnectionSnapshot) {
    DetailSectionCard(title = stringResource(R.string.connection_status_section_channels)) {
        InfoRow(
            label = stringResource(R.string.connection_status_framework_registered),
            value = if (data.frameworkRegistered) "✓" else "✗",
            summary = stringResource(R.string.connection_status_framework_registered_summary),
        )
        InfoRow(
            label = stringResource(R.string.connection_status_registered_packages),
            value = "${data.registeredPackageCount}",
            summary = stringResource(R.string.connection_status_registered_packages_summary),
        )
        InfoRow(
            label = stringResource(R.string.connection_status_tracked_channels),
            value = "${data.trackedChannelCount}",
            summary = stringResource(R.string.connection_status_tracked_channels_summary),
        )
        InfoRow(
            label = stringResource(R.string.connection_status_bound_channels),
            value = "${data.boundChannelCount}",
            summary = stringResource(R.string.connection_status_bound_channels_summary),
        )
    }
}

@Composable
private fun InfoRow(
    label: String,
    value: String,
    summary: String,
    onClick: (() -> Unit)? = null,
) {
    if (currentUiKitStyle() == UiKitStyle.Miuix) {
        MiuixConnectionRow(label, value, summary, onClick)
        return
    }
    WorkspaceListItem(
        supportingContent = {
            AppText(
                text = summary,
                role = AppTextRole.BodySmall,
                color = appColor(AppColorRole.OnSurfaceVariant),
            )
        },
        trailingContent = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small),
            ) {
                AppText(
                    text = value,
                    role = AppTextRole.Body,
                    fontWeight = FontWeight.Medium,
                    color = appColor(AppColorRole.OnSurface),
                )
                if (onClick != null) {
                    AppIcon(
                        imageVector = Icons.Default.Edit,
                        contentDescription = stringResource(R.string.settings_XMPP_server),
                        modifier = Modifier.size(18.dp),
                        tint = appColor(AppColorRole.Primary),
                    )
                }
            }
        },
        modifier = if (onClick == null) Modifier else Modifier.clickable(onClick = onClick),
    ) {
        AppText(
            text = label,
            role = AppTextRole.Body,
            color = appColor(AppColorRole.Outline),
        )
    }
}

private fun formatTimestamp(ms: Long, fallback: String): String {
    if (ms <= 0L) return fallback
    val sdf = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.getDefault())
    return sdf.format(java.util.Date(ms))
}

private fun formatDuration(ms: Long): String {
    if (ms < 0) return "—"
    val totalSec = ms / 1000
    val hours = totalSec / 3600
    val minutes = (totalSec % 3600) / 60
    val seconds = totalSec % 60
    return when {
        hours > 0 -> "${hours}h ${minutes}m ${seconds}s"
        minutes > 0 -> "${minutes}m ${seconds}s"
        else -> "${seconds}s"
    }
}
