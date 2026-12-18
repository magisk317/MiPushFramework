package io.github.magisk317.mipush.feature.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import io.github.magisk317.mipush.feature.main.ApplicationInfoContent
import io.github.magisk317.mipush.feature.main.RecentEventPage
import io.github.magisk317.mipush.feature.main.subpage.BackupRestorePage
import io.github.magisk317.mipush.feature.main.subpage.ConfigurationEditor
import io.github.magisk317.mipush.feature.main.subpage.Configurations
import io.github.magisk317.mipush.feature.main.subpage.ConnectionStatusContent
import io.github.magisk317.mipush.feature.main.subpage.SettingsDetail
import io.github.magisk317.mipush.feature.main.subpage.SettingsDetailPage
import io.github.magisk317.mipush.feature.main.subpage.StatusBarIconSettingsPage
import io.github.magisk317.mipush.feature.main.subpage.ThemeSettingsPage
import io.github.magisk317.mipush.feature.wizard.PermissionMainActivity
import io.github.magisk317.mipush.main.viewmodel.SettingsViewModel
import io.github.magisk317.uikit.surface.navigation.AppDestination
import org.koin.compose.viewmodel.koinViewModel

internal fun NavHostController.navigateDetail(route: String) {
    navigate(route) { launchSingleTop = true }
}

internal val detailDestinations = listOf(
    AppDestination(AppDestinations.EventDetails.ROUTE_PATTERN, listOf(NavigationArguments.eventIdArgument)),
    AppDestination(AppDestinations.AppDetails.ROUTE_PATTERN, listOf(NavigationArguments.packageNameArgument)),
    AppDestination(AppDestinations.RecentEvents.ROUTE_PATTERN, listOf(NavigationArguments.packageNameArgument)),
    AppDestination(AppDestinations.LaunchReport.ROUTE),
    AppDestination(AppDestinations.ConnectionStatus.ROUTE),
    AppDestination(AppDestinations.ThemeSettings.ROUTE),
    AppDestination(AppDestinations.StatusBarIconSettings.ROUTE),
    AppDestination(AppDestinations.BackupRestore.ROUTE),
    AppDestination(AppDestinations.PermissionCheck.ROUTE),
    AppDestination(AppDestinations.Configurations.ROUTE),
    AppDestination(AppDestinations.ConfigurationEditor.ROUTE_PATTERN, listOf(NavigationArguments.pathArgument)),
) + SettingsDetail.entries.map { AppDestination(it.route) }

@Composable
internal fun DetailPage(
    entry: NavBackStackEntry,
    settings: SettingsViewModel,
    navController: NavHostController,
) {
    val onBack: () -> Unit = {
        // An unavailable app can finish loading while its exit transition is still running.
        if (navController.currentBackStackEntry === entry) navController.popBackStack()
    }
    fun packageName() = requireNotNull(entry.arguments?.getString(AppDestinations.AppDetails.ARGUMENT_PACKAGE_NAME))

    when (val route = entry.destination.route) {
        AppDestinations.AppDetails.ROUTE_PATTERN -> ApplicationInfoContent(
            packageName = packageName(),
            ignoreNotRegistered = true,
            onBack = onBack,
            onOpenRecentEvents = { navController.navigateDetail(AppDestinations.RecentEvents.route(it)) },
        )
        AppDestinations.RecentEvents.ROUTE_PATTERN -> RecentEventPage(packageName(), onBack)
        AppDestinations.LaunchReport.ROUTE -> PermissionMainActivity(onFinishWizard = onBack)
        AppDestinations.ConnectionStatus.ROUTE -> ConnectionStatusContent(viewModel = koinViewModel(), onBack = onBack)
        AppDestinations.ThemeSettings.ROUTE -> ThemeSettingsPage(settings, onBack)
        AppDestinations.StatusBarIconSettings.ROUTE -> StatusBarIconSettingsPage(settings, onBack)
        AppDestinations.BackupRestore.ROUTE -> BackupRestorePage(viewModel = koinViewModel(), onBack = onBack)
        AppDestinations.PermissionCheck.ROUTE -> PermissionMainActivity(recheckOnly = true, onFinishWizard = onBack)
        AppDestinations.Configurations.ROUTE -> Configurations(
            onOpenEditor = { navController.navigateDetail(AppDestinations.ConfigurationEditor.route(it)) },
            onBack = onBack,
        )
        AppDestinations.ConfigurationEditor.ROUTE_PATTERN -> ConfigurationEditor(
            requireNotNull(entry.arguments?.getString(AppDestinations.ConfigurationEditor.ARGUMENT_PATH)),
            onBack,
        )
        else -> SettingsDetail.entries.firstOrNull { it.route == route }?.let { detail ->
            SettingsDetailPage(
                detail = detail,
                viewModel = settings,
                onBack = onBack,
                onNavigateToStatusBarIconSettings = {
                    navController.navigateDetail(AppDestinations.StatusBarIconSettings.ROUTE)
                },
                onNavigateToConnectionStatus = {
                    navController.navigateDetail(AppDestinations.ConnectionStatus.ROUTE)
                },
            )
        }
    }
}
