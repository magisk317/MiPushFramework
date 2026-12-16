@file:android.annotation.SuppressLint("LocalContextGetResourceValueCall")

package io.github.magisk317.mipush.feature.main.subpage

import android.app.Activity
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.github.magisk317.mipush.manager.BuildConfig as ManagerBuildConfig
import io.github.magisk317.mipush.manager.di.ManagerUpdateSources
import io.github.magisk317.mipush.feature.main.MainActivityOperation
import io.github.magisk317.uikit.theme.spacing
import io.github.magisk317.mipush.main.viewmodel.OverviewViewModel
import io.github.magisk317.mipush.manager.R
import io.github.magisk317.mipush.manager.billing.BillingProvider
import io.github.magisk317.uikit.common.AppSnackbarHostState
import io.github.magisk317.uikit.common.showLatestSnackbar
import io.github.magisk317.uikit.surface.DonateDialog
import io.github.magisk317.uikit.surface.QRCodeDialog
import io.github.magisk317.uikit.platform.resolveAndroidDeviceDisplayName
import io.github.magisk317.uikit.surface.OverviewInfoItem
import io.github.magisk317.uikit.surface.OverviewValueState
import io.github.magisk317.uikit.surface.saveImageToGalleryAsync
import io.github.magisk317.uikit.surface.startAlipayPlatformDonate
import io.github.magisk317.uikit.theme.UiKitStyle
import io.github.magisk317.uikit.theme.currentUiKitStyle
import kotlinx.coroutines.launch
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import io.github.magisk317.uikit.text.AppText
import io.github.magisk317.uikit.text.AppTextRole

import io.github.magisk317.uikit.R as UiKitR
import io.github.magisk317.uikit.theme.AppColorRole
import io.github.magisk317.uikit.theme.appColor

/**
 * Style-independent render state for the Overview page (KernelSU `HomeUiState` model).
 */
internal data class OverviewUiState(
    val appStats: ApplicationStats,
    val runtimeVersionName: String?,
    val appVersionName: String?,
    /**
     * Raw runtime connection state (`ManagerProtocol.CONNECTION_STATE_*`). The Miuix status card is
     * driven by this rather than by the hook flag: hook state is a diagnostic detail and now lives
     * on the diagnostics page, while the home card answers "is push actually connected".
     */
    val connectionState: String? = null,
)

/**
 * Action callbacks assembled by the dispatcher, consumed verbatim by each style
 * implementation (KernelSU `HomeActions` model).
 */
internal class OverviewActions(
    val onConnectionStatusClick: () -> Unit,
    val onJoinTelegram: () -> Unit,
    val onJoinQqChannel: () -> Unit,
    val onSourceCode: () -> Unit,
    val onDonate: () -> Unit,
    val onStatusCardClick: () -> Unit = {},
    /** Tap the manager row: check and update the manager itself only. */
    val onManagerVersionClick: () -> Unit = {},
    /** Tap the runtime row: check and update the runtime only when direct delivery is available. */
    val onRuntimeVersionClick: () -> Unit = {},
)

/**
 * Maps an update-target hint to the inline state rendered inside the owning
 * version row's value slot. `null` leaves the row showing the plain version;
 * "update available" is the only state that keeps a persistent, badge-marked
 * value — the coordinator clears the terminal no-op states by itself.
 */
@Composable
private fun VersionRowHint.toValueState(): OverviewValueState? = when (this) {
    VersionRowHint.Hidden -> null
    VersionRowHint.Checking -> OverviewValueState(
        text = stringResource(R.string.version_hint_checking),
        colorRole = AppColorRole.OnSurfaceVariant,
    )
    VersionRowHint.UpToDate -> OverviewValueState(
        text = stringResource(R.string.version_hint_up_to_date),
        colorRole = AppColorRole.OnSurfaceVariant,
    )
    is VersionRowHint.Available -> OverviewValueState(
        text = stringResource(R.string.version_hint_available, latestVersionName),
        colorRole = AppColorRole.Primary,
        badge = true,
        badgeColorRole = AppColorRole.Primary,
    )
    is VersionRowHint.Updating -> OverviewValueState(
        text = stringResource(R.string.version_hint_updating, percent),
        colorRole = AppColorRole.Primary,
    )
    VersionRowHint.WaitingForSystemConfirmation,
    VersionRowHint.Installed -> OverviewValueState(
        text = stringResource(R.string.version_hint_up_to_date),
        colorRole = AppColorRole.OnSurfaceVariant,
    )
    is VersionRowHint.HandedOffTo -> OverviewValueState(
        text = stringResource(R.string.version_hint_handed_off, installerLabel),
        colorRole = AppColorRole.Primary,
    )
    is VersionRowHint.Failed -> OverviewValueState(
        text = stringResource(R.string.version_hint_failed, message),
        colorRole = AppColorRole.Error,
    )
    VersionRowHint.Unsupported -> OverviewValueState(
        text = stringResource(R.string.version_hint_unsupported),
        colorRole = AppColorRole.OnSurfaceVariant,
    )
}

@Composable
fun Overview(
    contentPadding: PaddingValues = PaddingValues(0.dp),
    isActive: Boolean = true,
    onNavigateToConnectionStatus: () -> Unit = {},
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val overviewViewModel: OverviewViewModel = koinViewModel()
    val billingProvider: BillingProvider = koinInject()
    val updateCoordinator: VersionUpdateCoordinator = koinInject()
    val mainActivityOperation = MainActivityOperation(context)
    var showDonateDialog by remember { mutableStateOf(false) }
    var showQRCodeDialog by remember { mutableStateOf<Pair<Int, String>?>(null) }
    val snackbarHostState = remember { AppSnackbarHostState() }
    val scope = rememberCoroutineScope()
    val appStats by overviewViewModel.stats.collectAsState()
    val runtimeVersionName by overviewViewModel.runtimeVersionName.collectAsState()
    val connectionStatusViewModel: io.github.magisk317.mipush.main.viewmodel.ConnectionStatusViewModel =
        koinViewModel()
    val connectionSnapshot by connectionStatusViewModel.snapshot.collectAsState()
    // Per-row update hints: each version row reports its own target (manager vs
    // runtime), so a stale runtime never masks a fresh manager build.
    val managerVersionHint by updateCoordinator.managerHint.collectAsState()
    val runtimeVersionHint by updateCoordinator.runtimeHint.collectAsState()
    // Diagnostics owns its own refresh while it covers the pager.
    LifecycleResumeEffect(connectionStatusViewModel) {
        connectionStatusViewModel.startAutoRefresh()
        onPauseOrDispose { connectionStatusViewModel.stopAutoRefresh() }
    }
    var hasLoadedStats by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(isActive) {
        if (!isActive || hasLoadedStats) return@LaunchedEffect
        // Let the pager settle and draw its first frame before doing page IO/state work.
        withFrameNanos { }
        overviewViewModel.loadStats()
        hasLoadedStats = true
    }

    val packageInfo = remember { context.packageManager.getPackageInfo(context.packageName, 0) }

    val state = OverviewUiState(
        appStats = appStats,
        runtimeVersionName = runtimeVersionName,
        appVersionName = packageInfo.versionName,
        connectionState = connectionSnapshot?.connectionState,
    )
    val actions = OverviewActions(
        onConnectionStatusClick = onNavigateToConnectionStatus,
        onJoinTelegram = { mainActivityOperation.gotoTelegramGroup() },
        onJoinQqChannel = { mainActivityOperation.gotoQqChannel() },
        onSourceCode = { mainActivityOperation.gotoGitLabProjectPage() },
        onDonate = { showDonateDialog = true },
        onStatusCardClick = onNavigateToConnectionStatus,
        onManagerVersionClick = {
            scope.launch {
                if (!ManagerBuildConfig.HAS_BILLING && ManagerUpdateSources.isCiOrDebugBuild) {
                    updateCoordinator.checkAndShowPaired()
                } else {
                    updateCoordinator.checkAndUpdateManager()
                }
            }
        },
        onRuntimeVersionClick = {
            if (updateCoordinator.canUpdateRuntimeInApp) {
                scope.launch {
                    if (!ManagerBuildConfig.HAS_BILLING && ManagerUpdateSources.isCiOrDebugBuild) {
                        updateCoordinator.checkAndShowPaired()
                    } else {
                        updateCoordinator.checkAndUpdateRuntime()
                    }
                }
            }
        },
    )

    when (currentUiKitStyle()) {
        UiKitStyle.Miuix -> OverviewMiuix(
            state = state,
            actions = actions,
            contentPadding = contentPadding,
            snackbarHostState = snackbarHostState,
            managerValueState = managerVersionHint.toValueState(),
            runtimeValueState = runtimeVersionHint.toValueState(),
        )

        UiKitStyle.Expressive -> OverviewMaterial(
            state = state,
            actions = actions,
            contentPadding = contentPadding,
            snackbarHostState = snackbarHostState,
            managerValueState = managerVersionHint.toValueState(),
            runtimeValueState = runtimeVersionHint.toValueState(),
        )
    }

    if (showDonateDialog) {
        DonateDialog(
            onDismiss = { showDonateDialog = false },
            onAlipay = {
                showDonateDialog = false
                Toast.makeText(
                    context,
                    UiKitR.string.alipay_platform_opening,
                    Toast.LENGTH_SHORT,
                ).show()
                scope.launch {
                    val error = startAlipayPlatformDonate(context)
                    if (error != null) {
                        Toast.makeText(context, error, Toast.LENGTH_SHORT).show()
                        showQRCodeDialog = UiKitR.drawable.alipay to "alipay"
                    }
                }
            },
            onWechat = {
                showDonateDialog = false
                showQRCodeDialog = UiKitR.drawable.wx to "wechat"
            },
            showPlayDonations = billingProvider.supportsPlayDonations,
            onDonate099 = { activity?.let { billingProvider.launchDonation(it, "donate_099") } },
            onDonate200 = { activity?.let { billingProvider.launchDonation(it, "donate_200") } },
            onDonate999 = { activity?.let { billingProvider.launchDonation(it, "donate_999") } },
            onDonate1999 = { activity?.let { billingProvider.launchDonation(it, "donate_1999") } },
        )
    }

    showQRCodeDialog?.let { (resId, type) ->
        QRCodeDialog(
            resId = resId,
            type = type,
            onDismiss = { showQRCodeDialog = null },
            onSave = {
                scope.launch {
                    saveImageToGalleryAsync(context, resId, "${type}_qrcode")
                        .forEach { message ->
                            snackbarHostState.showLatestSnackbar(message)
                        }
                }
            },
        )
    }
}

@Composable
internal fun OverviewInfoRows(
    state: OverviewUiState,
    actions: OverviewActions,
    managerValueState: OverviewValueState?,
    runtimeValueState: OverviewValueState?,
    managerIcon: ImageVector,
    runtimeIcon: ImageVector,
    deviceIcon: ImageVector,
    androidIcon: ImageVector,
) {
    val unknown = stringResource(UiKitR.string.unknown)
    OverviewInfoItem(
        icon = managerIcon,
        label = stringResource(UiKitR.string.uikit_manager_version),
        value = managerValueState?.text ?: state.appVersionName ?: unknown,
        hasBadge = managerValueState?.badge == true,
        valueColorRole = managerValueState?.colorRole,
        badgeColorRole = managerValueState?.badgeColorRole,
        onClick = actions.onManagerVersionClick,
    )
    OverviewInfoItem(
        icon = runtimeIcon,
        label = stringResource(UiKitR.string.uikit_runtime_version),
        value = runtimeValueState?.text ?: state.runtimeVersionName ?: unknown,
        hasBadge = runtimeValueState?.badge == true,
        valueColorRole = runtimeValueState?.colorRole,
        badgeColorRole = runtimeValueState?.badgeColorRole,
        onClick = actions.onRuntimeVersionClick,
    )
    OverviewInfoItem(
        icon = deviceIcon,
        label = stringResource(R.string.overview_device_model),
        value = remember { deviceModelName(Build.MANUFACTURER, resolveAndroidDeviceDisplayName()) },
    )
    OverviewInfoItem(
        icon = androidIcon,
        label = stringResource(UiKitR.string.uikit_android_version),
        value = stringResource(R.string.overview_android_version_api, Build.VERSION.RELEASE, Build.VERSION.SDK_INT),
    )
}

internal fun deviceModelName(manufacturer: String, model: String): String =
    if (model.startsWith("$manufacturer ", ignoreCase = true) || model.equals(manufacturer, ignoreCase = true)) {
        model
    } else {
        "$manufacturer $model"
    }

@Composable
internal fun ConnectionStatusIndicator(state: String, onClick: () -> Unit) {
    val indicatorColor = connectionStatusIndicatorColor(state)

    Row(
        modifier = Modifier
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .padding(end = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .background(indicatorColor, CircleShape)
        )
        AppText(
            text = state,
            role = AppTextRole.Footnote,
            color = appColor(AppColorRole.OnSurfaceVariant),
        )
    }
}

@Composable
internal fun AppStatsDonutSection(
    appStats: ApplicationStats,
) {
    val activeSliceColor = appColor(AppColorRole.Primary)
    val inactiveSliceColor = appColor(AppColorRole.PrimaryContainer)
    val outerSlices = listOf(
        DonutSlice(
            label = stringResource(R.string.overview_chart_integrated_label),
            value = appStats.usingMiPush,
            total = max(appStats.total, 0),
            color = activeSliceColor,
        ),
        DonutSlice(
            label = stringResource(R.string.overview_chart_not_integrated_label),
            value = appStats.notUsingMiPush,
            total = max(appStats.total, 0),
            color = inactiveSliceColor,
        ),
    )
    val innerSlices = listOf(
        DonutSlice(
            label = stringResource(R.string.overview_chart_registered_label),
            value = appStats.registered,
            total = max(appStats.usingMiPush, 0),
            color = activeSliceColor,
        ),
        DonutSlice(
            label = stringResource(R.string.overview_chart_unregistered_label),
            value = appStats.notRegistered,
            total = max(appStats.usingMiPush, 0),
            color = inactiveSliceColor,
        ),
    )

    Column(
        modifier = Modifier.padding(
            start = MaterialTheme.spacing.large,
            top = MaterialTheme.spacing.large,
            end = MaterialTheme.spacing.large,
            bottom = MaterialTheme.spacing.large,
        ),
        verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.large),
    ) {
        BoxWithConstraints(
            modifier = Modifier.fillMaxWidth(),
        ) {
            val chartSpacing = MaterialTheme.spacing.medium
            val panelWidth = (maxWidth - chartSpacing) / 2
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(chartSpacing),
                verticalAlignment = Alignment.Top,
            ) {
                OverviewChartPanel(
                    modifier = Modifier.width(panelWidth),
                    title = stringResource(R.string.overview_chart_outer_title),
                    slices = outerSlices,
                )
                OverviewChartPanel(
                    modifier = Modifier.width(panelWidth),
                    title = stringResource(R.string.overview_chart_inner_title),
                    slices = innerSlices,
                )
            }
        }
    }
}

private data class DonutSlice(
    val label: String,
    val value: Int,
    val total: Int,
    val color: Color,
)

@Composable
private fun OverviewChartPanel(
    modifier: Modifier = Modifier,
    title: String,
    slices: List<DonutSlice>,
) {
    var selectedIndex by remember(title) { mutableIntStateOf(0) }
    val selectedSlice = slices.getOrNull(selectedIndex) ?: slices.first()
    val selectedPercent = selectedSlice.percent()

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.medium),
    ) {
        AppText(
            text = title,
            role = AppTextRole.Subtitle,
            color = appColor(AppColorRole.OnSurface),
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f),
            contentAlignment = Alignment.Center,
        ) {
            DonutChart(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(10.dp),
                slices = slices,
                stroke = 18.dp,
                onSliceTap = { tappedIndex -> selectedIndex = tappedIndex },
            )
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                AppText(
                    text = selectedSlice.label,
                    role = AppTextRole.Body,
                    color = appColor(AppColorRole.OnSurfaceVariant),
                    textAlign = TextAlign.Center,
                )
                AppText(
                    text = "${selectedSlice.value}  $selectedPercent%",
                    role = AppTextRole.Title,
                    fontWeight = FontWeight.Bold,
                    color = appColor(AppColorRole.OnSurface),
                    textAlign = TextAlign.Center,
                )
            }
        }
        OverviewLegendBlock(
            slices = slices,
            selectedIndex = selectedIndex,
            onSelect = { selectedIndex = it },
        )
    }
}

@Composable
private fun DonutChart(
    modifier: Modifier = Modifier,
    slices: List<DonutSlice>,
    stroke: Dp,
    onSliceTap: (Int) -> Unit,
) {
    val baseTrackColor = appColor(AppColorRole.SurfaceContainerHigh)
    val density = LocalDensity.current
    val strokePx = with(density) { stroke.toPx() }
    var chartSize by remember { mutableStateOf(IntSize.Zero) }

    Canvas(
        modifier = modifier
            .onSizeChanged { chartSize = it }
            .pointerInput(slices, chartSize, strokePx) {
                detectTapGestures { tapOffset ->
                    resolveSliceIndexForTap(
                        tapOffset = tapOffset,
                        chartSize = chartSize,
                        strokePx = strokePx,
                        slices = slices,
                    )?.let(onSliceTap)
                }
            },
    ) {
        val diameter = size.minDimension
        val topLeft = Offset(
            (size.width - diameter) / 2f,
            (size.height - diameter) / 2f,
        )
        val arcSize = Size(diameter, diameter)

        drawArc(
            color = baseTrackColor,
            startAngle = -90f,
            sweepAngle = 360f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokePx, cap = StrokeCap.Round),
        )

        drawSlices(
            slices = slices,
            diameter = diameter,
            topLeft = topLeft,
            arcSize = arcSize,
            stroke = strokePx,
        )
    }
}

private fun resolveSliceIndexForTap(
    tapOffset: Offset,
    chartSize: IntSize,
    strokePx: Float,
    slices: List<DonutSlice>,
): Int? {
    if (chartSize == IntSize.Zero || slices.isEmpty()) return null
    val width = chartSize.width.toFloat()
    val height = chartSize.height.toFloat()
    val centerX = width / 2f
    val centerY = height / 2f
    val radius = minOf(width, height) / 2f
    val distance = hypot(tapOffset.x - centerX, tapOffset.y - centerY)
    val innerRadius = radius - strokePx
    if (distance < innerRadius || distance > radius) return null

    val angle = ((Math.toDegrees(atan2((tapOffset.y - centerY).toDouble(), (tapOffset.x - centerX).toDouble())) + 90.0) + 360.0) % 360.0
    var currentSweepStart = 0.0
    slices.forEachIndexed { index, slice ->
        if (slice.total <= 0 || slice.value <= 0) return@forEachIndexed
        val sweep = 360.0 * slice.value.toDouble() / slice.total.toDouble()
        if (angle >= currentSweepStart && angle < currentSweepStart + sweep) {
            return index
        }
        currentSweepStart += sweep
    }
    return null
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawSlices(
    slices: List<DonutSlice>,
    diameter: Float,
    topLeft: Offset,
    arcSize: Size,
    stroke: Float,
) {
    if (diameter <= 0f) return
    var startAngle = -90f
    slices.forEach { slice ->
        if (slice.total <= 0 || slice.value <= 0) return@forEach
        val sweep = 360f * (slice.value.toFloat() / slice.total.toFloat())
        drawArc(
            color = slice.color,
            startAngle = startAngle,
            sweepAngle = sweep,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = stroke, cap = StrokeCap.Round),
        )
        startAngle += sweep
    }
}

@Composable
private fun OverviewLegendBlock(
    slices: List<DonutSlice>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        slices.forEachIndexed { index, slice ->
            OverviewLegendItem(
                slice = slice,
                selected = selectedIndex == index,
                onClick = { onSelect(index) },
            )
        }
    }
}

@Composable
private fun OverviewLegendItem(
    slice: DonutSlice,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .size(12.dp)
                .background(slice.color, CircleShape),
        )
        AppText(
            text = slice.label,
            role = AppTextRole.Body,
            color = if (selected) {
                appColor(AppColorRole.OnSurface)
            } else {
                appColor(AppColorRole.OnSurfaceVariant)
            },
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            modifier = Modifier.padding(start = 12.dp),
        )
    }
}

private fun DonutSlice.percent(): Int {
    val safeTotal = max(total, 0)
    if (safeTotal == 0) return 0
    return value * 100 / safeTotal
}
