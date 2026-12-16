package io.github.magisk317.mipush.feature.main

import android.content.Intent
import android.os.Build
import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.rounded.Article
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Cottage
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState
import io.github.magisk317.mipush.feature.main.subpage.ApplicationList
import io.github.magisk317.mipush.feature.main.subpage.ConfigurationsPage
import io.github.magisk317.mipush.feature.main.subpage.ConnectionStatusPage
import io.github.magisk317.mipush.feature.main.subpage.EventList
import io.github.magisk317.mipush.feature.main.subpage.Overview
import io.github.magisk317.mipush.feature.main.subpage.Settings
import io.github.magisk317.mipush.feature.navigation.AppDestinations
import io.github.magisk317.mipush.feature.navigation.AppNavHostContent
import io.github.magisk317.mipush.feature.navigation.MiuixAppNavHost
import io.github.magisk317.mipush.feature.navigation.NavigationInputKind
import io.github.magisk317.mipush.feature.navigation.PageActivationCoordinator
import io.github.magisk317.mipush.feature.navigation.TopLevelPage
import io.github.magisk317.mipush.feature.navigation.TopLevelRoutePagerSynchronizer
import io.github.magisk317.mipush.feature.navigation.navigateDetail
import io.github.magisk317.mipush.feature.navigation.navigateTopLevel
import io.github.magisk317.mipush.feature.navigation.rememberAppGraph
import io.github.magisk317.mipush.manager.R
import io.github.magisk317.mipush.manager.telemetry.PagePerformanceHandle
import io.github.magisk317.mipush.manager.telemetry.TransitionInputKind
import io.github.magisk317.mipush.manager.telemetry.TransitionPerformanceRecorder
import io.github.magisk317.uikit.pager.MainPagerState
import io.github.magisk317.uikit.pager.rememberMainPagerState
import io.github.magisk317.uikit.surface.AppIcon
import io.github.magisk317.uikit.surface.DialogAction
import io.github.magisk317.uikit.surface.DialogActionRow
import io.github.magisk317.uikit.surface.MAIN_TAB_DOUBLE_TAP_REFRESH_WINDOW_MS
import io.github.magisk317.uikit.surface.MainTabScaffold
import io.github.magisk317.uikit.surface.MainTabSpec
import io.github.magisk317.uikit.surface.PagerTabScaffold
import io.github.magisk317.uikit.surface.rememberIsCompactWidth
import io.github.magisk317.uikit.surface.rememberMainChromeController
import io.github.magisk317.uikit.text.AppText
import io.github.magisk317.uikit.text.AppTextRole
import io.github.magisk317.uikit.theme.AppColorRole
import io.github.magisk317.uikit.theme.UiKitStyle
import io.github.magisk317.uikit.theme.appColor
import io.github.magisk317.uikit.theme.currentUiKitStyle
import io.github.magisk317.xposed.logging.XLog
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassNavigationBar
import top.yukonga.miuix.kmp.glass.GlassNavigationItem
import top.yukonga.miuix.kmp.basic.Scaffold as MiuixScaffold

private val navLog = XLog.tagged("NavDiag")

private const val MAIN_CHROME_ANIMATION_MILLIS = 160

internal fun shouldKeepMainChromeVisible(route: String?): Boolean {
    return route?.startsWith(AppDestinations.Overview.ROUTE) == true ||
        route?.startsWith(AppDestinations.Settings.ROUTE) == true
}

internal fun resolveTabIndex(destination: NavDestination?): Int {
    val route = destination?.route ?: return 0
    return when {
        route.startsWith(AppDestinations.Overview.ROUTE) -> 0
        route.startsWith(AppDestinations.AppsList.ROUTE) ||
            route.startsWith(AppDestinations.AppDetails.ROUTE) -> 1
        route.startsWith(AppDestinations.EventsList.ROUTE) ||
            route.startsWith(AppDestinations.EventDetails.ROUTE) -> 2
        route.startsWith(AppDestinations.Settings.ROUTE) ||
            route.startsWith(AppDestinations.ConnectionStatus.ROUTE) ||
            route.startsWith(AppDestinations.StatusBarIconSettings.ROUTE) -> 3
        else -> 0
    }
}

internal fun shouldShowCompactBottomBar(destination: NavDestination?): Boolean {
    val route = destination?.route ?: return true
    return route.startsWith(AppDestinations.Overview.ROUTE) ||
        route.startsWith(AppDestinations.AppsList.ROUTE) ||
        route.startsWith(AppDestinations.EventsList.ROUTE) ||
        route.startsWith(AppDestinations.Settings.ROUTE)
}

@Composable
internal fun MainWindow(content: @Composable () -> Unit) {
    // Activity-level dialogs and page popups share this root host.
    if (currentUiKitStyle() == UiKitStyle.Miuix) {
        MiuixScaffold(modifier = Modifier.fillMaxSize(), containerColor = Color.Transparent) { content() }
    } else {
        Box(Modifier.fillMaxSize()) { content() }
    }
}

@Composable
fun MainScreen(
    navController: NavHostController,
    startDestination: String,
    floatingBottomBar: Boolean,
) {
    val context = LocalContext.current
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val isCompact = rememberIsCompactWidth()

    val settingsViewModel: io.github.magisk317.mipush.main.viewmodel.SettingsViewModel =
        org.koin.androidx.compose.koinViewModel()
    val bottomBarBlur by settingsViewModel.navigationBottomBarBlur.collectAsStateWithLifecycle()
    val bottomBarBackdrop by settingsViewModel.navigationBottomBarBackdrop.collectAsStateWithLifecycle()
    var eventRefreshTrigger by rememberSaveable { mutableIntStateOf(0) }
    var appRefreshTrigger by rememberSaveable { mutableIntStateOf(0) }
    var aboutDialogContent by remember { mutableStateOf<String?>(null) }

    val miuix = currentUiKitStyle() == UiKitStyle.Miuix
    val tabs = mainTabs(miuix)
    val tabRoutes = remember { TopLevelPage.entries.map { it.route } }

    fun triggerRefreshForRoute(route: String) {
        when (route) {
            AppDestinations.Overview.ROUTE -> Unit
            AppDestinations.EventsList.ROUTE -> eventRefreshTrigger++
            AppDestinations.AppsList.ROUTE -> appRefreshTrigger++
        }
    }

    // When a style change remounts the pager, the controller already has a destination
    // before currentBackStackEntryAsState emits its first value.
    val currentDestination = navBackStackEntry?.destination ?: navController.currentDestination
    val currentRoute = currentDestination?.route
    val initialPagerPage = tabRoutes.indexOf(
        currentRoute?.takeIf { it in tabRoutes }
            ?: navController.previousBackStackEntry?.destination?.route
            ?: startDestination,
    ).coerceAtLeast(0)
    val pagerState = rememberMainPagerState(
        pageCount = { tabRoutes.size },
        initialPage = initialPagerPage,
    )
    val pageActivationCoordinator = remember {
        // The pager restores its tab before the navigation graph restores its destination.
        PageActivationCoordinator(initialPage = pagerState.pagerState.settledPage)
    }
    // The coordinator is not Compose state. Publish accepted settles to retained pager pages.
    var settledPage by remember { mutableIntStateOf(pageActivationCoordinator.state.settledPage) }
    val routePagerSynchronizer = remember { TopLevelRoutePagerSynchronizer() }
    // Starts unreconciled on purpose. The route visible during the first composition can still
    // be the graph start destination rather than the restored route, and deriving `true` from
    // that guess let EffectD declare convergence before the real route arrived, which then kept
    // EffectE from ever publishing it. EffectD converges the flag on the first real route.
    var routePagerReconciled by remember { mutableStateOf(false) }
    val performanceRecorder = remember { TransitionPerformanceRecorder() }
    val performanceHandle = remember { arrayOfNulls<PagePerformanceHandle>(1) }
    val isTopLevelRoute = currentRoute in tabRoutes
    LaunchedEffect(pagerState.selectedPage, isTopLevelRoute) {
        if (!isTopLevelRoute) {
            performanceHandle[0]?.cancel()
            performanceHandle[0] = null
            return@LaunchedEffect
        }
        val targetPage = pagerState.selectedPage
        val sourcePage = pagerState.currentPage
        navLog.d { "EffectA: selectedPage=$targetPage sourcePage=$sourcePage coordSP=${pageActivationCoordinator.state.selectedPage} isTop=$isTopLevelRoute" }
        if (pageActivationCoordinator.state.selectedPage != targetPage) {
            navLog.d { "EffectA: requestNavigation($targetPage, CLICK)" }
            pageActivationCoordinator.requestNavigation(targetPage, NavigationInputKind.CLICK)
        }
        performanceHandle[0]?.cancel()
        val token = performanceRecorder.begin(
            sourcePage = sourcePage,
            targetPage = targetPage,
            inputKind = TransitionInputKind.CLICK,
            isCold = false,
        )
        performanceHandle[0] = PagePerformanceHandle(token, performanceRecorder).also { handle ->
            handle.firstComposition()
            withFrameNanos(handle::firstMeaningfulFrame)
        }
    }
    LaunchedEffect(pagerState.pagerState.currentPage) {
        pagerState.syncPage()
    }
    // Route restoration may lead the pager briefly (for example Settings route while the pager
    // is still settled on Overview). A route change must not restart this reverse bridge with the
    // old settled page, otherwise route -> pager and pager -> route continuously pull each other
    // between the two pages. Publish only when the pager itself settles or leaves top-level mode.
    LaunchedEffect(pagerState.pagerState.settledPage, isTopLevelRoute, routePagerReconciled) {
        navLog.d { "EffectE: settledPage=${pagerState.pagerState.settledPage} isTop=$isTopLevelRoute reconciled=$routePagerReconciled route=$currentRoute" }
        // Only a pager that is still moving may hold the reverse bridge back. Treating a stale
        // `false` as a hard block let one missed reconciliation strand the route on the previous
        // tab forever while the pager sat on the tab the user had tapped.
        if (!isTopLevelRoute) return@LaunchedEffect
        if (!routePagerReconciled && pagerState.pagerState.isScrollInProgress) return@LaunchedEffect
        val route = tabRoutes.getOrNull(pagerState.pagerState.settledPage) ?: return@LaunchedEffect
        if (currentRoute == route) return@LaunchedEffect
        navLog.d { "EffectE: navigateTopLevel($route)" }
        navController.navigateTopLevel(route)
    }
    // Track the route already dispatched to the activation coordinator. This effect is keyed on
    // isNavigating as well so a route change that lands mid-animation is retried once the pager
    // stops moving, but the dispatch itself must run only on an actual route change: re-running
    // it on an isNavigating flip would re-apply the (still stale) current route over a fresh
    // CLICK selection. The resulting DEEP_ROUTE token then disagrees with the click target, so
    // onPagerSettled's token check rejects the settle, settledPage sticks on the old page, and
    // the route<->pager bridges ping-pong the last two pages (each toggle re-firing the pages'
    // isActive load effects).
    var lastDispatchedRoute by remember { mutableStateOf(currentRoute) }
    LaunchedEffect(currentRoute, pagerState.isNavigating) {
        // A Miuix detail covers its source tab. Diagnostics can open from either Overview or Settings.
        if (miuix && !isTopLevelRoute) return@LaunchedEffect
        navLog.d {
            "EffectD: route=$currentRoute lastDispatched=$lastDispatchedRoute " +
                "isNav=${pagerState.isNavigating} " +
                "currentPage=${pagerState.pagerState.currentPage} " +
                "settledPage=${pagerState.pagerState.settledPage}"
        }
        if (currentRoute != null && currentRoute != lastDispatchedRoute) {
            lastDispatchedRoute = currentRoute
            navLog.d { "EffectD: onRouteChanged($currentRoute)" }
            pageActivationCoordinator.onRouteChanged(currentRoute)
        }
        val targetPage = routePagerSynchronizer.targetPageFor(
            route = currentRoute,
            currentPage = pagerState.pagerState.currentPage,
            isNavigating = pagerState.isNavigating,
        )
        navLog.d { "EffectD: targetPageFor=$targetPage reconciled=$routePagerReconciled" }
        if (targetPage != null) {
            routePagerReconciled = false
            navLog.d { "EffectD: animateToPage($targetPage)" }
            routePagerSynchronizer.notifyTargetPage(targetPage)
            pagerState.animateToPage(targetPage)
            return@LaunchedEffect
        }
        if (!routePagerReconciled) {
            routePagerReconciled = routePagerSynchronizer.isReconciled(
                route = currentRoute,
                currentPage = pagerState.pagerState.currentPage,
                isNavigating = pagerState.isNavigating,
            )
            navLog.d { "EffectD: isReconciled=$routePagerReconciled" }
        }
    }
    // When returning from a detail page to the pager, snap to the correct page immediately
    // instead of animating — otherwise the AnimatedContent transition briefly shows the wrong page.
    // Only snap on the transition from detail → pager (wasDetail=true → isTopLevelRoute=true).
    // popBackStack() briefly exposes the start destination before settling on the real target,
    // so snapping on every isTopLevelRoute=true would scroll to the wrong page.
    var wasDetailRoute by remember { mutableStateOf(false) }
    LaunchedEffect(isTopLevelRoute) {
        if (!isTopLevelRoute) {
            wasDetailRoute = true
            return@LaunchedEffect
        }
        if (!wasDetailRoute) return@LaunchedEffect
        wasDetailRoute = false
        val targetPage = currentRoute?.let { route -> tabRoutes.indexOf(route).takeIf { it >= 0 } }
            ?: return@LaunchedEffect
        if (pagerState.pagerState.currentPage != targetPage) {
            pagerState.pagerState.scrollToPage(targetPage)
        }
    }
    val allowScrollChrome = currentRoute?.let { route ->
        route.startsWith(AppDestinations.AppsList.ROUTE) ||
            route.startsWith(AppDestinations.EventsList.ROUTE)
    } == true
    // A top-level tab route is only the navigation bridge for deep routes. Do not reset the
    // scroll chrome for every Pager settle: doing so restarts the header animation and forces a
    // content inset/layout pass during the same frame as the page transition.
    val chromeResetKey = if (miuix || isTopLevelRoute) "main-tabs" else currentRoute
    val useGlassBar = miuix && isCompact && floatingBottomBar
    val chromeController = rememberMainChromeController(
        isCompact = isCompact,
        compactChromeRouteAvailable = !useGlassBar &&
            (miuix || (shouldShowCompactBottomBar(currentDestination) && isTopLevelRoute)),
        keepVisible = shouldKeepMainChromeVisible(currentRoute),
        allowScrollHide = allowScrollChrome,
        resetKey = chromeResetKey,
        animationMillis = MAIN_CHROME_ANIMATION_MILLIS,
    )
    val pageScrollChromeState = chromeController.pageScrollChromeState
    val graph = rememberAppGraph(navController, startDestination, settingsViewModel)
    val openConnectionStatus: () -> Unit = {
        if (miuix) navController.navigateDetail(AppDestinations.ConnectionStatus.ROUTE)
        else context.startActivity(Intent(context, ConnectionStatusPage::class.java))
    }
    val selectTab: (Int) -> Unit = { index ->
        navLog.d { "onTabSelected: index=$index isTop=$isTopLevelRoute selectedPage=${pagerState.selectedPage} currentPage=${pagerState.currentPage}" }
        // Register the tap before anything moves. Until the route controller catches up,
        // a route -> pager lookup still reads the route the user is leaving, and without
        // this registration that stale lookup bounces the pager straight back to it.
        routePagerSynchronizer.notifyUserIntent(index)
        // Always navigate. On a top-level route launchSingleTop makes this a no-op for the
        // tab already showing, so route and pager advance within the same frame instead of
        // waiting for EffectE to publish the tap after the animation settles. On a deep
        // route (settings section, theme page, ...) the pager layer is hidden, so the same
        // canonical navigateTopLevel policy pops that branch back onto the tapped tab.
        tabRoutes.getOrNull(index)?.let(navController::navigateTopLevel)
        if (isTopLevelRoute) {
            pagerState.animateToPage(index)
        }
    }
    val reselectTab: (Int) -> Unit = { index ->
        if (isTopLevelRoute) {
            tabRoutes.getOrNull(index)?.let(::triggerRefreshForRoute)
        } else {
            tabRoutes.getOrNull(index)?.let(navController::navigateTopLevel)
        }
    }
    val pager: @Composable () -> Unit = {
        val backdrop = rememberBottomBarBackdrop(useGlassBar, bottomBarBlur, bottomBarBackdrop)
        var barHeight by remember(useGlassBar) { mutableStateOf(0.dp) }
        PagerTabScaffold(
            modifier = if (backdrop != null) Modifier.layerBackdrop(backdrop) else Modifier,
            tabs = tabs,
            pagerState = pagerState,
            isCompact = isCompact,
            showSystemBarsScrim = false,
            chromeController = chromeController,
            onTabSelected = selectTab,
            onTabReselected = reselectTab,
            pagerVisible = miuix || isTopLevelRoute,
            onChromeTransition = { transition ->
                routePagerSynchronizer.notifyTargetPage(transition.settledPage)
                val settled = pageActivationCoordinator.onPagerSettled(
                    transition.settledPage,
                    pageActivationCoordinator.token,
                )
                if (settled) settledPage = transition.settledPage
                navLog.d {
                    "onChromeTransition: settledPage=${transition.settledPage} " +
                        "currentPage=${transition.currentPage} " +
                        "token=${pageActivationCoordinator.token?.id} " +
                        "accepted=$settled " +
                        "coordSP=${pageActivationCoordinator.state.selectedPage} " +
                        "coordSettled=${pageActivationCoordinator.state.settledPage}"
                }
                performanceHandle[0]?.let { handle ->
                    if (transition.settledPage == handle.token.targetPage) {
                        handle.pagerSettled(transition.settledPage)
                    }
                }
            },
            // Four top-level pages now match the fully retained pager model: configurations are
            // a secondary Settings route, so they no longer participate in every pager frame.
            beyondViewportPageCount = 3,
            retainPageContentAfterFirstFrame = true,
            onDiagnostic = { message -> navLog.d { message } },
            reserveCompactBottomBarSpace = true,
            floatingBottomBar = floatingBottomBar && !useGlassBar,
            bottomBarBlur = bottomBarBlur,
            bottomBarBackdrop = bottomBarBackdrop,
            animationMillis = MAIN_CHROME_ANIMATION_MILLIS,
            railHeader = {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                ) {
                    AppIcon(
                        imageVector = Icons.Default.Notifications,
                        contentDescription = null,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                    AppText(
                        text = stringResource(R.string.app_name),
                        role = AppTextRole.Footnote,
                        color = appColor(AppColorRole.OnSurfaceVariant),
                    )
                }
            },
        ) { page, padding ->
            val contentPadding = if (useGlassBar) PaddingValues(bottom = barHeight) else padding
            val pageIsSettled = settledPage == page
            if (page == 3) navLog.d { "PageContent: page=$page isActive=$pageIsSettled coordSettled=${pageActivationCoordinator.state.settledPage}" }
            // Only the visible pager page may drive the shared chrome. Adjacent pages are
            // precomposed for fast navigation, but their list observers must not overwrite the
            // active page's bottom-bar/header state.
            val activePageScrollChromeState = if (page == pagerState.pagerState.currentPage) {
                pageScrollChromeState
            } else {
                null
            }
            when (page) {
                0 -> Overview(
                    contentPadding = contentPadding,
                    isActive = pageIsSettled,
                    onNavigateToConnectionStatus = openConnectionStatus,
                )
                1 -> ApplicationList(
                    query = "",
                    contentPadding = contentPadding,
                    refreshSignal = appRefreshTrigger,
                    filterMode = 0,
                    isActive = pageIsSettled,
                    onAppClick = { pkg ->
                        if (miuix) {
                            navController.navigateDetail(AppDestinations.AppDetails.route(pkg))
                        } else context.startActivity(
                            Intent(context, ApplicationInfoPage::class.java)
                                .putExtra(ApplicationInfoPage.EXTRA_PACKAGE_NAME, pkg)
                                .putExtra(ApplicationInfoPage.EXTRA_IGNORE_NOT_REGISTERED, true),
                        )
                    },
                    scrollChromeState = activePageScrollChromeState,
                )
                2 -> EventList(
                    query = "",
                    contentPadding = contentPadding,
                    refreshSignal = eventRefreshTrigger,
                    groupByApp = false,
                    onOpenRecentEvents = if (miuix) { pkg ->
                        navController.navigateDetail(AppDestinations.RecentEvents.route(pkg))
                    } else null,
                    isActive = pageIsSettled,
                    scrollChromeState = activePageScrollChromeState,
                )
                3 -> Settings(
                    contentPadding = contentPadding,
                    viewModel = settingsViewModel,
                    onSectionChanged = {},
                    onNavigateToConnectionStatus = openConnectionStatus,
                    onNavigateToStatusBarIconSettings = {
                        navController.navigateDetail(AppDestinations.StatusBarIconSettings.ROUTE)
                    },
                    onNavigateToThemeSettings = {
                        navController.navigateDetail(AppDestinations.ThemeSettings.ROUTE)
                    },
                    onNavigateToConfigurations = {
                        if (miuix) navController.navigateDetail(AppDestinations.Configurations.ROUTE)
                        else context.startActivity(Intent(context, ConfigurationsPage::class.java))
                    },
                    onNavigateToSettingsDetail = navController::navigateDetail,
                    onNavigateToCloudBackup = {
                        navController.navigateDetail(AppDestinations.CloudBackup.ROUTE)
                    },
                    isActive = pageIsSettled,
                    scrollChromeState = activePageScrollChromeState,
                )
            }
        }
        if (useGlassBar) {
            MiuixBottomBar(
                tabs = tabs,
                pagerState = pagerState,
                backdrop = backdrop,
                visible = pageScrollChromeState?.isChromeVisible != false,
                selectTab = { index ->
                    chromeController.scrollChromeState.animateToTop()
                    selectTab(index)
                },
                reselectTab = reselectTab,
                onHeightChanged = { barHeight = it },
            )
        }
    }
    Box(modifier = Modifier.fillMaxSize().background(appColor(AppColorRole.Background))) {
        if (miuix) {
            MiuixAppNavHost(navController, graph, settingsViewModel, pager)
        } else {
            pager()
        }
        if (!miuix && !isTopLevelRoute) {
            MainTabScaffold(
                tabs = tabs,
                selectedIndex = resolveTabIndex(currentDestination),
                isCompact = isCompact,
                chromeController = chromeController,
                onTabSelected = { index ->
                    tabRoutes.getOrNull(index)?.let(navController::navigateTopLevel)
                },
                onTabReselected = { index -> tabRoutes.getOrNull(index)?.let(::triggerRefreshForRoute) },
                animationMillis = MAIN_CHROME_ANIMATION_MILLIS,
                showSystemBarsScrim = false,
                floatingBottomBar = floatingBottomBar,
                bottomBarBlur = bottomBarBlur,
                bottomBarBackdrop = bottomBarBackdrop,
                railHeader = {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    ) {
                        AppIcon(
                            imageVector = Icons.Default.Notifications,
                            contentDescription = null,
                            modifier = Modifier.padding(bottom = 8.dp),
                        )
                        AppText(
                            text = stringResource(R.string.app_name),
                            role = AppTextRole.Footnote,
                            color = appColor(AppColorRole.OnSurfaceVariant),
                        )
                    }
                },
            ) {
                AppNavHostContent(navController, graph)
            }
        }

        if (aboutDialogContent != null) {
            io.github.magisk317.uikit.surface.AppAlertDialog(
                onDismissRequest = { aboutDialogContent = null },
                confirmButton = {
                    DialogActionRow(
                        actions = listOf(
                            DialogAction(
                                label = stringResource(android.R.string.copy),
                                onClick = {
                                    val clipboard = context.getSystemService(
                                        android.content.Context.CLIPBOARD_SERVICE,
                                    ) as android.content.ClipboardManager
                                    clipboard.setPrimaryClip(
                                        android.content.ClipData.newPlainText(
                                            "mipush",
                                            aboutDialogContent,
                                        ),
                                    )
                                    android.widget.Toast.makeText(
                                        context,
                                        android.R.string.copy,
                                        android.widget.Toast.LENGTH_SHORT,
                                    ).show()
                                    aboutDialogContent = null
                                },
                            ),
                        ),
                    )
                },
                text = { AppText(aboutDialogContent!!) },
            )
        }
    }
}

@Composable
private fun mainTabs(miuix: Boolean) = listOf(
    MainTabSpec(
        label = stringResource(R.string.main_overview),
        icon = if (miuix) Icons.Rounded.Cottage else Icons.Default.Home,
    ),
    MainTabSpec(
        label = stringResource(R.string.main_apps),
        icon = if (miuix) Icons.Rounded.Apps else Icons.Default.Apps,
    ),
    MainTabSpec(
        label = stringResource(R.string.main_event),
        icon = if (miuix) Icons.AutoMirrored.Rounded.Article else Icons.AutoMirrored.Filled.List,
    ),
    MainTabSpec(
        label = stringResource(R.string.main_settings),
        icon = if (miuix) Icons.Rounded.Settings else Icons.Default.Settings,
    ),
)

@Composable
private fun rememberBottomBarBackdrop(floating: Boolean, blur: Boolean, samplePage: Boolean) =
    if (floating && blur && samplePage && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        rememberLayerBackdrop()
    } else null

@Composable
private fun MiuixBottomBar(
    tabs: List<MainTabSpec>,
    pagerState: MainPagerState,
    backdrop: Backdrop?,
    visible: Boolean,
    selectTab: (Int) -> Unit,
    reselectTab: (Int) -> Unit,
    onHeightChanged: (Dp) -> Unit,
) {
    val density = LocalDensity.current
    val selected = if (pagerState.isNavigating) pagerState.selectedPage else pagerState.currentPage
    val lastTap = remember { LongArray(tabs.size) }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        GlassNavigationBar(
            items = tabs.map { GlassNavigationItem(icon = it.icon, label = it.label) },
            selectedIndex = selected,
            onSelect = { index ->
                val now = SystemClock.elapsedRealtime()
                if (index != selected) selectTab(index)
                else if (now - lastTap[index] <= MAIN_TAB_DOUBLE_TAP_REFRESH_WINDOW_MS) reselectTab(index)
                lastTap[index] = now
            },
            backdrop = backdrop,
            visible = visible,
            modifier = Modifier.onSizeChanged { onHeightChanged(with(density) { it.height.toDp() }) }
                .padding(horizontal = 28.dp),
        )
    }
}
