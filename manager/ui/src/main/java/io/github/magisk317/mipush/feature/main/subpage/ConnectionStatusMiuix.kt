package io.github.magisk317.mipush.feature.main.subpage

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.magisk317.mipush.manager.R
import io.github.magisk317.uikit.surface.PageScaffoldMiuix
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.icon.symbol.Reset
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.symbol.Symbol
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun ConnectionStatusMiuix(
    onBack: () -> Unit,
    isReconnecting: Boolean,
    isRefreshing: Boolean,
    onReconnect: () -> Unit,
    onRefresh: () -> Unit,
    body: @Composable (PaddingValues, Modifier) -> Unit,
) {
    PageScaffoldMiuix(
        title = stringResource(R.string.connection_status_title),
        onBack = onBack,
        actions = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ConnectionAction(
                    MiuixIcons.Symbol.Reset,
                    stringResource(R.string.connection_status_force_reconnect),
                    isReconnecting,
                    onReconnect,
                )
                ConnectionAction(
                    MiuixIcons.Symbol.Refresh,
                    stringResource(R.string.connection_status_refresh),
                    isRefreshing,
                    onRefresh,
                )
            }
        },
        content = body,
    )
}

@Composable
private fun ConnectionAction(icon: VariableSymbol, label: String, busy: Boolean, onClick: () -> Unit) {
    if (busy) {
        Box(Modifier.size(GlassTopAppBarDefaults.ButtonSize), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(size = 20.dp, strokeWidth = 2.dp)
        }
    } else {
        GlassIconButton(onClick = onClick) {
            Symbol(icon, label, Modifier.size(28.dp), tint = MiuixTheme.colorScheme.onBackground)
        }
    }
}

@Composable
internal fun MiuixConnectionRow(label: String, value: String, summary: String, onClick: (() -> Unit)?) {
    val endValue: @Composable RowScope.() -> Unit = {
        Text(
            text = value,
            modifier = Modifier.widthIn(max = 144.dp),
            style = MiuixTheme.textStyles.body2,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            textAlign = TextAlign.End,
        )
    }
    if (onClick == null) {
        BasicComponent(title = label, summary = summary, endActions = endValue)
    } else {
        ArrowPreference(title = label, summary = summary, endActions = endValue, onClick = onClick)
    }
}
