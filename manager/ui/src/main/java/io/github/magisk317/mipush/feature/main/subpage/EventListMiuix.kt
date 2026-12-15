package io.github.magisk317.mipush.feature.main.subpage

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.magisk317.mipush.manager.R
import io.github.magisk317.uikit.common.AppSnackbarHostState
import io.github.magisk317.uikit.surface.AppIconImage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassPopupItem
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun EventListMiuix(
    state: EventListUiState,
    showAllEvents: Boolean,
    groupByApp: Boolean,
    eventRetentionDays: Int,
    onShowAllEventsChange: (Boolean) -> Unit,
    onGroupByAppChange: (Boolean) -> Unit,
    onRetention: () -> Unit,
    onCleanup: () -> Unit,
    actions: EventListActions,
    snackbarHostState: AppSnackbarHostState,
    listState: LazyListState,
    scrollScope: CoroutineScope,
    contentBottomPadding: Dp,
    body: @Composable (PaddingValues) -> Unit,
) {
    val activity = LocalActivity.current
    val bottom = if (state.showSettings) contentBottomPadding else WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    Box(modifier = Modifier.fillMaxSize()) {
        MiuixListScaffold(
            onBack = if (state.showSettings) null else activity?.let { it::finish },
            title = state.heroTitle,
            searchState = state.searchState,
            onCloseSearch = actions.onCloseSearch,
            menu = if (!state.showSettings) null else { dismiss ->
                GlassPopupItem(
                    text = stringResource(R.string.settings_show_all_events),
                    selected = showAllEvents,
                    onClick = { onShowAllEventsChange(!showAllEvents) },
                )
                GlassPopupItem(
                    text = stringResource(R.string.recent_activity_action_group_by_app),
                    selected = groupByApp,
                    onClick = { onGroupByAppChange(!groupByApp) },
                )
                GlassPopupItem(
                    text = stringResource(R.string.recent_activity_action_retention),
                    summary = pluralStringResource(R.plurals.event_retention_summary, eventRetentionDays, eventRetentionDays),
                    onClick = {
                        dismiss()
                        onRetention()
                    },
                )
                GlassPopupItem(
                    text = stringResource(R.string.event_cleanup_title),
                    onClick = {
                        dismiss()
                        onCleanup()
                    },
                )
            },
            onDoubleTap = { scrollScope.launch { listState.animateScrollToItem(0) } },
        ) { topPadding ->
            body(PaddingValues(top = topPadding, bottom = bottom + 28.dp))
        }
        EventTabSnackbarHost(
            snackbarHostState = snackbarHostState,
            contentBottomPadding = bottom,
        )
    }
}

@Composable
internal fun MiuixEventItem(
    item: EventInfoForDisplay,
    source: String,
    disabled: Boolean,
    denied: Boolean,
    onClick: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    Card(
        modifier = Modifier.fillMaxWidth(),
        onClick = onClick,
        showIndication = true,
        insideMargin = PaddingValues(start = 10.dp, top = 16.dp, end = 16.dp, bottom = 16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppIconImage(packageName = item.packageName, modifier = Modifier.padding(end = 10.dp), size = 48.dp)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = item.title,
                        modifier = Modifier.padding(end = 10.dp).basicMarquee(),
                        fontWeight = MiuixListTitleWeight,
                        color = colors.onSurface,
                        maxLines = 1,
                        softWrap = false,
                    )
                    Text(
                        text = formatActivityTime(item.receiveDate.time, stringResource(R.string.recent_activity_time_yesterday)),
                        color = colors.onSurfaceVariantActions,
                        fontSize = 12.sp,
                        fontWeight = MiuixListTitleWeight,
                    )
                }
                if (item.content.isNotBlank()) {
                    Text(
                        text = item.content,
                        fontSize = 12.sp,
                        color = colors.onSurfaceVariantSummary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = source,
                    modifier = Modifier.basicMarquee(),
                    fontSize = 12.sp,
                    fontWeight = MiuixListTitleWeight,
                    color = colors.onSurfaceVariantSummary,
                    maxLines = 1,
                    softWrap = false,
                )
                if (disabled) {
                    MiuixStatusTag(stringResource(R.string.notification_channels_disabled_badge), colors.errorContainer, colors.onErrorContainer)
                } else if (denied) {
                    MiuixStatusTag(stringResource(R.string.recent_activity_filter_status_denied), colors.tertiaryContainer, colors.onTertiaryContainer)
                }
            }
            MiuixListChevron()
        }
    }
}
