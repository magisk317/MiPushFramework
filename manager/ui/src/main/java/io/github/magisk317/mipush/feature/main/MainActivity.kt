@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
package io.github.magisk317.mipush.feature.main

import androidx.appcompat.app.AppCompatActivity
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.setContent
import io.github.magisk317.uikit.surface.AppAlertDialog
import io.github.magisk317.uikit.surface.AppTextButton
import androidx.compose.ui.res.stringResource
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalView
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import androidx.compose.ui.window.DialogProperties
import io.github.magisk317.mipush.manager.application.ManagerPermissionGateway
import io.github.magisk317.mipush.manager.R
import io.github.magisk317.mipush.feature.navigation.*
import io.github.magisk317.mipush.feature.main.MainActivityUtils
import io.github.magisk317.mipush.feature.main.subpage.VersionUpdateCoordinator
import io.github.magisk317.mipush.feature.main.subpage.PairedOtaDialog
import io.github.magisk317.mipush.feature.ui.theme.*
import io.github.magisk317.mipush.main.viewmodel.SettingsViewModel
import io.github.magisk317.mipush.data.PreferenceRepository
import io.github.magisk317.mipush.feature.wizard.RequestPermissionPage
import io.github.magisk317.mipush.feature.wizard.support.WizardSPUtils
import io.github.magisk317.mipush.feature.wizard.support.WizardRequirementProbe
import io.github.magisk317.mipush.manager.BuildConfig
import io.github.magisk317.mipush.manager.SettingsManager
import io.github.magisk317.mipush.manager.LegacyModuleDetector
import io.github.magisk317.mipush.manager.application.ManagerConfigGateway
import io.github.magisk317.mipush.manager.di.ManagerUpdateSources
import org.koin.android.ext.android.inject
import org.koin.androidx.viewmodel.ext.android.viewModel
import org.koin.compose.koinInject
import io.github.magisk317.uikit.update.AppUpdateController
import io.github.magisk317.uikit.update.AppUpdateDialog
import io.github.magisk317.uikit.theme.applyEdgeToEdge
import io.github.magisk317.uikit.theme.UiKitStyle
import io.github.magisk317.uikit.theme.ThemeRevealOverlay
import io.github.magisk317.uikit.theme.rememberThemeRevealState
import io.github.magisk317.uikit.text.AppText
import io.github.magisk317.uikit.theme.AppColorRole
import io.github.magisk317.uikit.theme.appColor

private var placeholder by mutableStateOf("Search...")

open class MainActivity : AppCompatActivity() {
    companion object {
        const val EXTRA_START_TAB = "extra_start_tab"
        const val START_TAB_SETTINGS = "settings"
        const val EXTRA_START_ROUTE = "extra_start_route"
    }

    private val configGateway: ManagerConfigGateway by inject()

    private val settingsViewModel: SettingsViewModel by viewModel()
    private val preferenceRepository: PreferenceRepository by inject()
    private val permissionGateway: ManagerPermissionGateway by inject()
    private val settingsManager: SettingsManager by inject()
    private val mainActivityUtils by lazy { MainActivityUtils(settingsManager) }
    private var incompatibleModules by mutableStateOf<List<String>>(emptyList())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        incompatibleModules = LegacyModuleDetector.findInstalledPackages(packageManager)
        applyEdgeToEdge(this)
        WelcomeIslandNotifier.notifyAfterInstallOrUpdate(this)
        mainActivityUtils.initOnCreate(
            context = applicationContext,
            loadConfigurations = configGateway::loadConfigurations,
            connectionStatusChanged = { placeholder = it.toString() },
            scope = lifecycleScope,
        )
        val explicitRoute = intent?.getStringExtra(EXTRA_START_ROUTE)
            ?.takeIf { it.isNotBlank() }
        val startTab = intent?.getStringExtra(EXTRA_START_TAB)
        val startDestination = when {
            explicitRoute?.let(TopLevelPage::fromRoute) == TopLevelPage.SETTINGS ||
                startTab == START_TAB_SETTINGS -> AppDestinations.Settings.ROUTE

            else -> AppDestinations.Overview.ROUTE
        }
        setContent {
            val themeState by settingsViewModel.themeState.collectAsStateWithLifecycle()
            val floatingBottomBar = settingsViewModel.navigationFloatingBottomBar.collectAsStateWithLifecycle().value
                ?: return@setContent
            val uiKitStyle = themeState.uiKitStyle ?: return@setContent

            var currentThemeMode by remember { mutableIntStateOf(themeState.mode) }
            var currentUiKitStyle by remember { mutableIntStateOf(uiKitStyle) }
            var currentDynamicColor by remember { mutableStateOf(themeState.dynamicColor) }
            var currentAccentColor by remember { mutableIntStateOf(themeState.accentColorArgb) }
            var currentMonetEnabled by remember { mutableStateOf(themeState.monetEnabled) }
            var currentPaletteStyle by remember { mutableIntStateOf(themeState.paletteStyle) }
            var currentColorSpec by remember { mutableIntStateOf(themeState.colorSpec) }
            var currentSurfaceBlur by remember { mutableStateOf(themeState.surfaceBlur) }
            var currentLayoutScale by remember { mutableIntStateOf(themeState.layoutScale) }

            val themeRevealState = rememberThemeRevealState()

            val view = LocalView.current

            val applyThemeState: () -> Unit = {
                currentThemeMode = themeState.mode
                currentUiKitStyle = uiKitStyle
                currentDynamicColor = themeState.dynamicColor
                currentAccentColor = themeState.accentColorArgb
                currentMonetEnabled = themeState.monetEnabled
                currentPaletteStyle = themeState.paletteStyle
                currentColorSpec = themeState.colorSpec
                currentSurfaceBlur = themeState.surfaceBlur
                currentLayoutScale = themeState.layoutScale
            }

            LaunchedEffect(themeState) {
                if (themeState.mode != currentThemeMode) {
                    val requestedCenter = if (themeState.centerX >= 0f && themeState.centerY >= 0f) {
                        Offset(themeState.centerX, themeState.centerY)
                    } else {
                        Offset.Unspecified
                    }
                    val animated = themeRevealState.animateThemeChange(
                        view = view,
                        requestedCenter = requestedCenter,
                        onContentUpdate = applyThemeState,
                    )
                    if (!animated) {
                        applyThemeState()
                    }
                } else {
                    applyThemeState()
                }
            }

            // A style change replaces the themed content, but it is still the same launch.
            val navController = rememberNavController()
            var launchRouteHandled by rememberSaveable { mutableStateOf(false) }
            val updateController = koinInject<AppUpdateController>()
            val updateCoordinator = koinInject<VersionUpdateCoordinator>()
            // 冷启动静默检测更新：后台不打扰用户，强制更新照常弹窗。
            // 走 kit 的统一规则：CI 轨道必检，release 听开关，商店包根本不走这里。
            val pairedUpdates = !BuildConfig.HAS_BILLING && ManagerUpdateSources.isCiOrDebugBuild
            LaunchedEffect(Unit) {
                if (pairedUpdates) {
                    updateCoordinator.checkOnStartup()
                } else {
                    updateController.checkOnStartup()
                }
            }

            Theme(
                themeMode = ThemeMode.fromValue(currentThemeMode),
                uiKitStyle = currentUiKitStyle,
                dynamicColor = currentDynamicColor,
                accentColorArgb = currentAccentColor,
                monetEnabled = currentMonetEnabled,
                paletteStyle = currentPaletteStyle,
                colorSpec = currentColorSpec,
                surfaceBlur = currentSurfaceBlur,
                layoutScale = currentLayoutScale,
            ) {
                MainWindow {
                    val managerWarning = incompatibleModules.isNotEmpty()

                    // 每次冷启动都会重新提醒（rememberSaveable 跟随 Activity 实例），
                    // app 内切 tab / 重组不会反复弹。
                    var managerWarningDismissed by rememberSaveable { mutableStateOf(false) }

                    when {
                        managerWarning && !managerWarningDismissed -> {
                            LegacyModuleWarningDialog(
                                packageNames = incompatibleModules,
                                onDismiss = { managerWarningDismissed = true },
                            )
                        }

                        else -> {
                            MainScreen(
                                navController = navController,
                                startDestination = startDestination,
                                floatingBottomBar = floatingBottomBar,
                            )
                            if (!launchRouteHandled) {
                                LaunchedEffect(navController) {
                                    if (explicitRoute != null && explicitRoute != startDestination) {
                                        navController.navigateDetail(explicitRoute)
                                    }
                                    if (savedInstanceState == null) {
                                        showLaunchReportIfNeeded(navController, currentUiKitStyle)
                                    }
                                    launchRouteHandled = true
                                }
                            }
                        }
                    }

                    if (pairedUpdates) {
                        PairedOtaDialog(
                            coordinator = updateCoordinator,
                            controller = updateController,
                            context = this@MainActivity,
                        )
                    } else {
                        AppUpdateDialog(
                            controller = updateController,
                            onInstall = { updateController.install(this@MainActivity) },
                        )
                    }

                    ThemeRevealOverlay(themeRevealState)
                }
            }
        }
    }

    private suspend fun showLaunchReportIfNeeded(navController: NavHostController, uiKitStyle: Int) {
        val hasOutstanding = WizardRequirementProbe.hasOutstandingRequirement(this, permissionGateway)
        if (!WizardSPUtils.consumeLaunchReport(this, preferenceRepository, hasOutstanding)) return
        if (uiKitStyle == UiKitStyle.Miuix.value) {
            navController.navigateDetail(AppDestinations.LaunchReport.ROUTE)
        } else {
            startActivity(Intent(this, RequestPermissionPage::class.java).addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION))
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                @Suppress("DEPRECATION")
                overridePendingTransition(0, 0)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        incompatibleModules = LegacyModuleDetector.findInstalledPackages(packageManager)
    }

    override fun onDestroy() {
        mainActivityUtils.close()
        super.onDestroy()
    }
}

@Composable
private fun LegacyModuleWarningDialog(
    packageNames: List<String>,
    onDismiss: () -> Unit,
) {
    AppAlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
        ),
        title = {
            AppText(text = stringResource(R.string.legacy_module_dialog_title), color = appColor(AppColorRole.OnSurface))
        },
        text = {
            AppText(
                text = stringResource(
                    R.string.legacy_module_dialog_message,
                    packageNames.joinToString(", "),
                ),
                color = appColor(AppColorRole.OnSurface),
            )
        },
        confirmButton = {
            AppTextButton(
                text = stringResource(R.string.dialog_acknowledge),
                onClick = onDismiss,
            )
        },
    )
}
