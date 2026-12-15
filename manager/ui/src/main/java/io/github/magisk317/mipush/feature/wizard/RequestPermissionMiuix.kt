package io.github.magisk317.mipush.feature.wizard

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.magisk317.mipush.feature.wizard.permission.AccessibilityPermissionInfo
import io.github.magisk317.mipush.feature.wizard.permission.AlertWindowPermissionInfo
import io.github.magisk317.mipush.feature.wizard.permission.LiveUpdatePermissionInfo
import io.github.magisk317.mipush.feature.wizard.permission.NotificationPermissionInfo
import io.github.magisk317.mipush.feature.wizard.permission.PermissionInfo
import io.github.magisk317.mipush.feature.wizard.permission.RequestIgnoreBatteryOptimizationsPermissionInfo
import io.github.magisk317.mipush.feature.wizard.permission.UsageStatsPermissionInfo
import io.github.magisk317.mipush.manager.R
import io.github.magisk317.uikit.onboarding.OnboardingItemState
import io.github.magisk317.uikit.surface.PageScaffoldMiuix
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Battery
import top.yukonga.miuix.kmp.icon.symbol.DigitalStatistics
import top.yukonga.miuix.kmp.icon.symbol.Key
import top.yukonga.miuix.kmp.icon.symbol.MyServices
import top.yukonga.miuix.kmp.icon.symbol.NotificationReminders
import top.yukonga.miuix.kmp.icon.symbol.Notifications
import top.yukonga.miuix.kmp.icon.symbol.Privacy
import top.yukonga.miuix.kmp.icon.symbol.SmallWindow
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.symbol.Symbol
import top.yukonga.miuix.kmp.symbol.SymbolWeights
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun RequestPermissionMiuix(
    onBack: (() -> Unit)?,
    onGrantAll: () -> Unit,
    grantEnabled: Boolean,
    onDone: () -> Unit,
    body: @Composable (PaddingValues, Modifier) -> Unit,
) {
    Column(Modifier.fillMaxSize().background(MiuixTheme.colorScheme.surface)) {
        Box(Modifier.weight(1f)) {
            PageScaffoldMiuix(
                title = stringResource(R.string.settings_permission_check),
                onBack = onBack,
                content = body,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(
                text = stringResource(R.string.wizard_action_grant_all),
                modifier = Modifier.weight(1f),
                enabled = grantEnabled,
                onClick = onGrantAll,
            )
            TextButton(
                text = stringResource(if (onBack != null) R.string.wizard_action_done_miuix else R.string.wizard_action_enter_app),
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.textButtonColorsPrimary(),
                onClick = onDone,
            )
        }
    }
}

@Composable
internal fun PermissionInfo.miuixSummary(): String = when (this) {
    is UsageStatsPermissionInfo -> stringResource(R.string.wizard_title_stats_permission_text_miuix)
    is AccessibilityPermissionInfo -> stringResource(R.string.wizard_title_accessibility_text_miuix)
    is RequestIgnoreBatteryOptimizationsPermissionInfo -> stringResource(R.string.wizard_title_ignore_battery_optimizations_text_miuix)
    is AlertWindowPermissionInfo -> stringResource(R.string.wizard_title_alert_window_text_miuix)
    is NotificationPermissionInfo -> stringResource(R.string.wizard_title_notification_text_miuix)
    is LiveUpdatePermissionInfo -> stringResource(R.string.wizard_title_live_update_text_miuix)
    else -> permissionDescription
}

@Composable
internal fun MiuixPermissionRow(
    label: String,
    summary: String,
    status: String,
    state: OnboardingItemState,
    info: PermissionInfo? = null,
    onClick: () -> Unit,
) {
    val start: @Composable () -> Unit = {
        Symbol(
            symbol = when (info) {
                is UsageStatsPermissionInfo -> MiuixIcons.Symbol.DigitalStatistics
                is AccessibilityPermissionInfo -> MiuixIcons.Symbol.MyServices
                is RequestIgnoreBatteryOptimizationsPermissionInfo -> MiuixIcons.Symbol.Battery
                is AlertWindowPermissionInfo -> MiuixIcons.Symbol.SmallWindow
                is NotificationPermissionInfo -> MiuixIcons.Symbol.Notifications
                is LiveUpdatePermissionInfo -> MiuixIcons.Symbol.NotificationReminders
                null -> MiuixIcons.Symbol.Key
                else -> MiuixIcons.Symbol.Privacy
            },
            contentDescription = null,
            modifier = Modifier.padding(end = 6.dp).size(24.dp),
            weight = SymbolWeights.Medium,
            tint = MiuixTheme.colorScheme.onSurface,
        )
    }
    if (state == OnboardingItemState.Outstanding) {
        ArrowPreference(
            title = label,
            summary = summary,
            startAction = start,
            endActions = { Text(status, color = MiuixTheme.colorScheme.onSurfaceVariantSummary, style = MiuixTheme.textStyles.body2) },
            onClick = onClick,
        )
    } else {
        BasicComponent(
            title = label,
            summary = summary,
            startAction = start,
            endActions = {
                if (state == OnboardingItemState.Pending) {
                    CircularProgressIndicator(size = 20.dp, strokeWidth = 2.dp)
                } else {
                    Text(status, color = MiuixTheme.colorScheme.primary, style = MiuixTheme.textStyles.body2)
                }
            },
        )
    }
}
