package io.github.magisk317.mipush.feature.main.subpage

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.magisk317.mipush.manager.R
import io.github.magisk317.mipush.manager.application.ManagerApplication
import io.github.magisk317.uikit.surface.AppIconImage
import io.github.magisk317.uikit.surface.MiuixListScaffold
import io.github.magisk317.uikit.surface.MiuixListTitleWeight
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassPopupItem
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun ApplicationListMiuix(
    state: ApplicationListUiState,
    actions: ApplicationListActions,
    onShowSystemAppsChange: (Boolean) -> Unit,
    listState: LazyListState,
    scrollScope: CoroutineScope,
    contentBottomPadding: Dp,
    body: @Composable (PaddingValues, AppRowStyle) -> Unit,
) {
    MiuixListScaffold(
        title = applicationFilterLabel(state.filterMode) ?: stringResource(R.string.main_apps),
        searchState = state.searchState,
        onCloseSearch = actions.onCloseSearch,
        menu = { dismiss ->
            GlassPopupItem(
                text = stringResource(R.string.action_show_system_apps),
                selected = state.showSystemApps,
                onClick = {
                    onShowSystemAppsChange(!state.showSystemApps)
                    dismiss()
                },
            )
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                thickness = 1.5.dp,
            )
            Column(
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AppCount(stringResource(R.string.app_list_stats_total), state.stats.total)
                AppCount(stringResource(R.string.app_list_stats_integrated), state.stats.usingMiPush)
                AppCount(stringResource(R.string.app_list_stats_registered), state.stats.registered)
            }
        },
        onDoubleTap = { scrollScope.launch { listState.animateScrollToItem(0) } },
    ) { topPadding ->
        body(
            PaddingValues(top = topPadding, bottom = contentBottomPadding + 28.dp),
            MiuixRowStyle,
        )
    }
}

@Composable
private fun AppCount(label: String, count: Int) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            modifier = Modifier.weight(1f),
            style = MiuixTheme.textStyles.body2,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
        Text(
            text = count.toString(),
            style = MiuixTheme.textStyles.body2,
            fontWeight = FontWeight.Medium,
            color = MiuixTheme.colorScheme.onSurface,
        )
    }
}

private val MiuixRowStyle = AppRowStyle(divider = false) { content ->
    Box(
        modifier = Modifier
            .padding(horizontal = 12.dp)
            .padding(bottom = 12.dp),
    ) {
        content()
    }
}

@Composable
internal fun MiuixApplicationItem(
    item: ManagerApplication,
    info: AppInfoForDisplay,
    statusColor: Color,
    activityLabel: String,
    onClick: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    MiuixAppCard(item.appName, item.packageName, onClick = onClick) {
        if (!item.existServices) {
            MiuixStatusTag(stringResource(R.string.mipush_services_not_found), colors.errorContainer, colors.onErrorContainer)
        }
        MiuixStatusTag(stringResource(info.registrationState.first), statusColor.copy(alpha = 0.14f), statusColor)
        if (info.isZygiskEnabled == true) {
            MiuixStatusTag("Zygisk", colors.tertiaryContainer, colors.onTertiaryContainer)
        }
        MiuixStatusTag(activityLabel, colors.secondaryContainer, colors.onSurfaceVariantSummary)
    }
}

@Composable
internal fun MiuixAppCard(
    name: String,
    packageName: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    tags: @Composable ColumnScope.() -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    Card(
        modifier = modifier.fillMaxWidth(),
        onClick = onClick,
        showIndication = true,
        insideMargin = PaddingValues(start = 10.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppIconImage(packageName = packageName, modifier = Modifier.padding(end = 10.dp), size = 48.dp)
            Column(Modifier.weight(1f)) {
                Text(
                    text = name,
                    modifier = Modifier.basicMarquee(),
                    fontWeight = MiuixListTitleWeight,
                    color = colors.onSurface,
                    maxLines = 1,
                    softWrap = false,
                )
                Text(
                    text = packageName,
                    modifier = Modifier.basicMarquee(),
                    fontWeight = MiuixListTitleWeight,
                    fontSize = 12.sp,
                    color = colors.onSurfaceVariantSummary,
                    maxLines = 1,
                    softWrap = false,
                )
            }
            Column(
                modifier = Modifier.padding(start = 16.dp),
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(4.dp),
                content = tags,
            )
            MiuixListChevron()
        }
    }
}

@Composable
internal fun MiuixListChevron() {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Image(
        imageVector = remember { MiuixIcons.Symbol.ChevronForward.toImageVector() },
        contentDescription = null,
        modifier = Modifier.padding(start = 8.dp).size(width = 10.dp, height = 16.dp).scale(if (rtl) -1f else 1f, 1f),
        colorFilter = ColorFilter.tint(MiuixTheme.colorScheme.onSurfaceVariantActions),
    )
}

private val StatusTagWeight = FontWeight(750)

@Composable
internal fun MiuixStatusTag(text: String, background: Color, foreground: Color) {
    Text(
        text = text,
        modifier = Modifier.background(background, RoundedCornerShape(6.dp)).padding(horizontal = 4.dp, vertical = 2.dp),
        color = foreground,
        fontSize = 9.sp,
        fontWeight = StatusTagWeight,
        maxLines = 1,
        softWrap = false,
    )
}
