package io.github.magisk317.mipush.feature.navigation

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.rememberViewModelStoreOwner
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraph
import androidx.navigation.NavHostController
import androidx.navigation.compose.ComposeNavigator
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.createGraph
import androidx.navigation.get
import io.github.magisk317.mipush.feature.main.ApplicationInfoContent
import io.github.magisk317.mipush.feature.main.MainWindow
import io.github.magisk317.mipush.feature.main.RecentEventPage
import io.github.magisk317.mipush.feature.main.subpage.CloudBackupPage
import io.github.magisk317.mipush.feature.main.subpage.ConfigurationEditor
import io.github.magisk317.mipush.feature.main.subpage.Configurations
import io.github.magisk317.mipush.feature.main.subpage.ConnectionStatusContent
import io.github.magisk317.mipush.feature.main.subpage.SettingsDetail
import io.github.magisk317.mipush.feature.main.subpage.SettingsDetailMiuix
import io.github.magisk317.mipush.feature.main.subpage.StatusBarIconSettingsPage
import io.github.magisk317.mipush.feature.main.subpage.ThemeSettingsPage
import io.github.magisk317.mipush.feature.ui.theme.Theme
import io.github.magisk317.mipush.feature.wizard.PermissionMainActivity
import io.github.magisk317.mipush.main.viewmodel.SettingsViewModel
import io.github.magisk317.uikit.surface.tabEnterTransition
import io.github.magisk317.uikit.surface.tabExitTransition
import io.github.magisk317.uikit.surface.tabForwardDirection
import io.github.magisk317.uikit.surface.tabPopEnterTransition
import io.github.magisk317.uikit.surface.tabPopExitTransition
import io.github.magisk317.uikit.surface.tabPredictivePopEnterTransition
import io.github.magisk317.uikit.surface.tabPredictivePopExitTransition
import io.github.magisk317.uikit.surface.tabTransitionDirection
import io.github.magisk317.uikit.theme.UiKitStyle
import io.github.magisk317.uikit.theme.currentUiKitStyle
import org.koin.compose.viewmodel.koinViewModel
import top.yukonga.miuix.kmp.nav.core.NavDisplay
import top.yukonga.miuix.kmp.nav.core.NavDisplayEffects
import top.yukonga.miuix.kmp.nav.core.NavEntryBuilder
import top.yukonga.miuix.kmp.nav.core.NavKey

internal fun NavHostController.navigateDetail(route: String) {
    navigate(route) { launchSingleTop = true }
}

@Composable
internal fun rememberAppGraph(
    navController: NavHostController,
    startDestination: String,
    settings: SettingsViewModel,
): NavGraph = remember(navController, startDestination, settings) {
    navController.createGraph(startDestination) {
        // The retained pager owns the four tab bodies.
        TopLevelPage.entries.forEach { composable(it.route) {} }
        composable(AppDestinations.EventDetails.ROUTE_PATTERN, listOf(NavigationArguments.eventIdArgument)) {}

        val details = listOf(
            AppDestinations.AppDetails.ROUTE_PATTERN,
            AppDestinations.RecentEvents.ROUTE_PATTERN,
            AppDestinations.LaunchReport.ROUTE,
            AppDestinations.ConnectionStatus.ROUTE,
            AppDestinations.ThemeSettings.ROUTE,
            AppDestinations.StatusBarIconSettings.ROUTE,
            AppDestinations.CloudBackup.ROUTE,
            AppDestinations.PermissionCheck.ROUTE,
            AppDestinations.Configurations.ROUTE,
            AppDestinations.ConfigurationEditor.ROUTE_PATTERN,
        ) + SettingsDetail.entries.map { it.route }
        details.forEach { route ->
            val arguments = when (route) {
                AppDestinations.AppDetails.ROUTE_PATTERN, AppDestinations.RecentEvents.ROUTE_PATTERN ->
                    listOf(NavigationArguments.packageNameArgument)
                else -> emptyList()
            }
            composable(route, arguments) { entry ->
                DetailPage(entry.toDetail(), settings, navController)
            }
        }
    }
}

@Composable
private fun DetailPage(
    page: Detail,
    settings: SettingsViewModel,
    navController: NavHostController,
) {
    val onBack: () -> Unit = {
        // An unavailable app can finish loading while its exit transition is still running.
        if (navController.currentBackStackEntry?.toDetail() == page) navController.popBackStack()
    }
    when (page.route) {
        AppDestinations.AppDetails.ROUTE_PATTERN -> ApplicationInfoContent(
            packageName = requireNotNull(page.argument),
            ignoreNotRegistered = true,
            onBack = onBack,
            onOpenRecentEvents = { navController.navigateDetail(AppDestinations.RecentEvents.route(it)) },
        )
        AppDestinations.RecentEvents.ROUTE_PATTERN -> RecentEventPage(requireNotNull(page.argument), onBack)
        AppDestinations.LaunchReport.ROUTE -> PermissionMainActivity(onFinishWizard = onBack)
        AppDestinations.ConnectionStatus.ROUTE -> ConnectionStatusContent(viewModel = koinViewModel(), onBack = onBack)
        AppDestinations.ThemeSettings.ROUTE -> ThemeSettingsPage(settings, onBack)
        AppDestinations.StatusBarIconSettings.ROUTE -> StatusBarIconSettingsPage(settings, onBack)
        AppDestinations.CloudBackup.ROUTE -> CloudBackupPage(viewModel = koinViewModel(), onBack = onBack)
        AppDestinations.PermissionCheck.ROUTE -> PermissionMainActivity(recheckOnly = true, onFinishWizard = onBack)
        AppDestinations.Configurations.ROUTE -> Configurations(
            onOpenEditor = { navController.navigateDetail(AppDestinations.ConfigurationEditor.route(it)) },
            onBack = onBack,
        )
        AppDestinations.ConfigurationEditor.ROUTE_PATTERN -> ConfigurationEditor(requireNotNull(page.argument), onBack)
        else -> SettingsDetail.entries.firstOrNull { it.route == page.route }?.let { detail ->
            SettingsDetailMiuix(
                detail = detail,
                viewModel = settings,
                onBack = onBack,
                onNavigateToStatusBarIconSettings = {
                    navController.navigateDetail(AppDestinations.StatusBarIconSettings.ROUTE)
                },
            )
        }
    }
}

private data object Root : NavKey
private data class Detail(val route: String, val argument: String?) : NavKey

private fun NavBackStackEntry.toDetail() = Detail(
    route = requireNotNull(destination.route),
    argument = arguments?.getString(AppDestinations.AppDetails.ARGUMENT_PACKAGE_NAME)
        ?: arguments?.getString(AppDestinations.ConfigurationEditor.ARGUMENT_PATH),
)

private data class Child(val argument: String) : NavKey

@Composable
private fun MiuixPageDisplay(
    pages: List<NavKey>,
    onBack: () -> Unit,
    content: NavEntryBuilder.() -> Unit,
) {
    // NavDisplay keeps the original stack for the lifetime of its exit animations.
    val stack = remember { pages.toMutableStateList() }
    SideEffect {
        if (stack.toList() != pages) {
            Snapshot.withMutableSnapshot {
                stack.clear()
                stack.addAll(pages)
            }
        }
    }
    // Drop the display's entry stores when switching away from Miuix.
    CompositionLocalProvider(LocalViewModelStoreOwner provides rememberViewModelStoreOwner()) {
        NavDisplay(
            backStack = stack,
            modifier = Modifier.fillMaxSize(),
            onBack = onBack,
            effects = NavDisplayEffects(blockInputDuringTransition = true),
            content = content,
        )
    }
}

/** Keep explicit activity entry points usable by Runtime and notifications. */
@Composable
internal fun StandalonePage(
    initialChild: String? = null,
    child: (@Composable (String, () -> Unit) -> Unit)? = null,
    content: @Composable (((String) -> Unit)?) -> Unit,
) {
    Theme {
        MainWindow {
            if (currentUiKitStyle() == UiKitStyle.Miuix) {
                var argument by rememberSaveable { mutableStateOf(initialChild) }
                val back = { argument = null }
                MiuixPageDisplay(listOfNotNull(Root, argument?.let(::Child)), back) {
                    entry<Root> { content { argument = it } }
                    entry<Child> { child?.invoke(it.argument, back) }
                }
            } else {
                content(null)
            }
        }
    }
}

/** AndroidX owns history and restoration. Miuix owns the page lifecycles, gestures and motion. */
@Composable
internal fun MiuixAppNavHost(
    navController: NavHostController,
    graph: NavGraph,
    settings: SettingsViewModel,
    pager: @Composable () -> Unit,
) {
    val owner = checkNotNull(LocalViewModelStoreOwner.current)
    navController.setViewModelStore(owner.viewModelStore)
    navController.setLifecycleOwner(LocalLifecycleOwner.current)
    navController.graph = graph
    val navigator = navController.navigatorProvider[ComposeNavigator::class]
    val entries by navigator.backStack.collectAsState()
    // Complete the controller's bookkeeping without mounting a second animated host.
    LaunchedEffect(navController) {
        navController.visibleEntries.collect { visible -> visible.forEach(navigator::onTransitionComplete) }
    }

    val pages = remember(entries) {
        buildList {
            add(Root)
            for (entry in entries) {
                if (TopLevelPage.entries.none { it.route == entry.destination.route }) {
                    add(entry.toDetail())
                }
            }
        }
    }
    MiuixPageDisplay(pages, onBack = { navController.popBackStack() }) {
        entry<Root> {
            // Both styles share the same Activity-scoped tab ViewModels.
            CompositionLocalProvider(LocalViewModelStoreOwner provides owner, content = pager)
        }
        entry<Detail> { DetailPage(it, settings, navController) }
    }
}

@Composable
internal fun AppNavHostContent(navController: NavHostController, graph: NavGraph) {
    fun routeRank(route: String?): Int = route?.let(TopLevelPage::fromRoute)?.index ?: 0

    fun rankDirection(initialRoute: String?, targetRoute: String?, isPop: Boolean = false): Int {
        return if (isPop) {
            tabTransitionDirection(
                initialIndex = routeRank(initialRoute),
                targetIndex = routeRank(targetRoute),
                isPop = true,
            )
        } else {
            tabForwardDirection(
                initialIndex = routeRank(initialRoute),
                targetIndex = routeRank(targetRoute),
            )
        }
    }

    NavHost(
        navController = navController,
        graph = graph,
        enterTransition = {
            tabEnterTransition(
                rankDirection(initialState.destination.route, targetState.destination.route),
            )
        },
        exitTransition = {
            tabExitTransition(
                rankDirection(initialState.destination.route, targetState.destination.route),
            )
        },
        popEnterTransition = {
            tabPopEnterTransition(
                rankDirection(initialState.destination.route, targetState.destination.route),
            )
        },
        popExitTransition = {
            tabPopExitTransition(
                rankDirection(initialState.destination.route, targetState.destination.route),
            )
        },
        predictivePopEnterTransition = { _ ->
            tabPredictivePopEnterTransition()
        },
        predictivePopExitTransition = { swipeEdge ->
            tabPredictivePopExitTransition(swipeEdge)
        },
    )
}
