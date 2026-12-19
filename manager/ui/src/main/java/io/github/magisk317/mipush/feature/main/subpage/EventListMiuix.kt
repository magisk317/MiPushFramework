package io.github.magisk317.mipush.feature.main.subpage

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
import androidx.compose.foundation.layout.heightIn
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
import io.github.magisk317.uikit.surface.MiuixListScaffold
import io.github.magisk317.uikit.surface.MiuixListTitleWeight
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassPopupItem
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun EventListMiuix(
    state: EventListUiState,
    onBack: (() -> Unit)?,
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
    val bottom = if (state.showSettings) contentBottomPadding else WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    Box(modifier = Modifier.fillMaxSize()) {
        MiuixListScaffold(
            onBack = onBack,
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

internal val MiuixEventRowPadding = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 8.dp)

@Composable
internal fun MiuixEventItem(
    item: EventInfoForDisplay,
    source: String,
    disabled: Boolean,
    denied: Boolean,
    onClick: () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    MiuixEventCard(
        packageName = item.packageName,
        title = item.title,
        time = formatActivityTime(item.receiveDate.time, stringResource(R.string.recent_activity_time_yesterday)),
        source = source,
        content = item.content,
        onClick = onClick,
    ) {
        if (disabled) {
            MiuixStatusTag(stringResource(R.string.notification_channels_disabled_badge), colors.errorContainer, colors.onErrorContainer)
        } else if (denied) {
            MiuixStatusTag(stringResource(R.string.recent_activity_filter_status_denied), colors.tertiaryContainer, colors.onTertiaryContainer)
        }
    }
}

@Composable
internal fun MiuixEventCard(
    packageName: String,
    title: String,
    time: String,
    source: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: String = "",
    badge: @Composable () -> Unit,
) {
    val colors = MiuixTheme.colorScheme
    Card(
        modifier = modifier.fillMaxWidth(),
        onClick = onClick,
        showIndication = true,
        insideMargin = PaddingValues(horizontal = 14.dp, vertical = 11.dp),
    ) {
        Row(modifier = Modifier.heightIn(min = 32.dp), verticalAlignment = Alignment.CenterVertically) {
            AppIconImage(packageName = packageName, modifier = Modifier.padding(end = 8.dp), size = 28.dp)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = title,
                        modifier = Modifier.padding(end = 8.dp),
                        style = MiuixTheme.textStyles.body2,
                        fontWeight = MiuixListTitleWeight,
                        color = colors.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = time,
                        color = colors.onSurfaceVariantActions,
                        style = MiuixTheme.textStyles.footnote2,
                    )
                }
                if (content.isNotBlank()) {
                    Text(
                        text = content,
                        fontSize = 12.sp,
                        color = colors.onSurfaceVariantSummary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    if (source.isNotBlank()) {
                        Text(
                            text = source,
                            modifier = Modifier.basicMarquee(),
                            style = MiuixTheme.textStyles.footnote2,
                            color = colors.onSurfaceVariantSummary,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                    badge()
                }
            }
            MiuixListChevron()
        }
    }
}
