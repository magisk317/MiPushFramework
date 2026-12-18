package io.github.magisk317.mipush.manager.di

import io.github.magisk317.mipush.manager.logging.ManagerRuntimeFileLog

import android.app.Application
import android.content.Context
import io.github.magisk317.mipush.common.BuildConfig
import io.github.magisk317.mipush.manager.BuildConfig as ManagerBuildConfig
import io.github.magisk317.mipush.common.VERSION_NAME
import io.github.magisk317.mipush.manager.application.ManagerConfigGateway
import io.github.magisk317.mipush.manager.application.ManagerConfigSyncGateway
import io.github.magisk317.mipush.manager.application.ManagerEventGateway
import io.github.magisk317.mipush.manager.application.ManagerLogGateway
import io.github.magisk317.mipush.manager.application.ManagerRuntimeActions
import io.github.magisk317.mipush.data.PreferenceRepository
import io.github.magisk317.mipush.data.TelemetryRemoteGate
import io.github.magisk317.mipush.manager.backup.MiPushCloudBackupPayloadSource
import io.github.magisk317.mipush.manager.application.ManagerPermissionGateway
import io.github.magisk317.mipush.main.viewmodel.ApplicationInfoViewModel
import io.github.magisk317.mipush.main.viewmodel.ApplicationListViewModel
import io.github.magisk317.mipush.main.viewmodel.ConfigEditorViewModel
import io.github.magisk317.mipush.main.viewmodel.ConfigManagerViewModel
import io.github.magisk317.mipush.main.viewmodel.IconLibrarySource
import io.github.magisk317.mipush.main.viewmodel.IconResourcesUpdateRequester
import io.github.magisk317.mipush.main.viewmodel.RemoteIconLibrarySource
import io.github.magisk317.mipush.main.viewmodel.RemoteIconResourcesUpdateRequester
import io.github.magisk317.mipush.main.viewmodel.EventListViewModel
import io.github.magisk317.mipush.feature.main.subpage.VersionUpdateCoordinator
import io.github.magisk317.mipush.feature.main.subpage.AppUpdateCheckerAdapter
import io.github.magisk317.mipush.feature.main.subpage.AppUpdateControllerAdapter
import io.github.magisk317.mipush.feature.main.subpage.ManagerSelfRestart
import io.github.magisk317.mipush.feature.main.subpage.PairedOtaJournal
import io.github.magisk317.mipush.feature.main.subpage.SharedPreferencesPairedOtaJournal
import io.github.magisk317.mipush.main.viewmodel.OverviewViewModel
import io.github.magisk317.mipush.main.viewmodel.CloudBackupViewModel
import io.github.magisk317.mipush.main.viewmodel.ConnectionStatusViewModel
import io.github.magisk317.mipush.main.viewmodel.RequestPermissionViewModel
import io.github.magisk317.mipush.main.viewmodel.SettingsViewModel
import io.github.magisk317.mipush.main.viewmodel.XmppServerViewModel
import io.github.magisk317.mipush.manager.SettingsManager
import io.github.magisk317.mipush.manager.events.EventListCacheStore
import io.github.magisk317.mipush.manager.events.EventListBackgroundSyncCoordinator
import io.github.magisk317.mipush.manager.events.EventListCacheStoreRegistry
import io.github.magisk317.mipush.manager.application.RemoteApplicationDetailSource
import io.github.magisk317.mipush.manager.application.ApplicationListCacheStore
import io.github.magisk317.mipush.manager.application.RemoteApplicationListSource
import io.github.magisk317.mipush.manager.configuration.RemoteConfigurationCatalogSource
import io.github.magisk317.mipush.manager.events.RemoteEventListSource
import io.github.magisk317.mipush.manager.logs.RemoteLogExportSource
import io.github.magisk317.mipush.manager.notification.RemoteNotificationChannelSource
import io.github.magisk317.mipush.manager.notification.RemoteNotificationChannelCommand
import io.github.magisk317.mipush.manager.client.ManagerRuntimeClient
import io.github.magisk317.mipush.manager.client.ManagerRuntimeRecovery
import io.github.magisk317.mipush.manager.client.DefaultManagerRuntimeCallScheduler
import io.github.magisk317.mipush.manager.client.ManagerRuntimeCallScheduler
import io.github.magisk317.mipush.manager.connection.ConnectionSnapshotSource
import io.github.magisk317.mipush.manager.connection.ConnectionReconnectRequester
import io.github.magisk317.mipush.manager.migration.ManagerPreferenceMigration
import io.github.magisk317.mipush.manager.root.ManagerRootAccess
import io.github.magisk317.mipush.manager.remote.PageRemoteCallAdapter
import io.github.magisk317.mipush.manager.preferences.RuntimePreferenceGateway
import io.github.magisk317.xposed.backup.BackupPayloadSource
import io.github.magisk317.xposed.backup.webdav.WebDavCloudBackupAccess
import io.github.magisk317.xposed.logging.MagiskOtel
import io.github.magisk317.uikit.shell.AppInitializer
import io.github.magisk317.uikit.update.AppUpdateChecker
import io.github.magisk317.uikit.update.AppUpdateSources
import io.github.magisk317.uikit.update.AppUpdateController
import io.github.magisk317.uikit.update.AppUpdateDownloader
import io.github.magisk317.uikit.update.startupFacts
import io.github.magisk317.mipush.manager.xmsfdelivery.XmsfDeliveryProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import io.github.magisk317.mipush.manager.connection.RemoteConnectionSnapshotSource
import io.github.magisk317.mipush.manager.connection.RemoteConnectionReconnectRequester
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.koin.android.ext.koin.androidContext
import org.koin.android.ext.koin.androidApplication
import org.koin.core.context.GlobalContext
import org.koin.core.context.loadKoinModules
import org.koin.core.context.startKoin
import org.koin.core.module.Module
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module
import io.github.magisk317.mipush.common.ENABLE_ANALYTICS_KEY
import io.github.magisk317.mipush.common.SUPPRESSED_OTEL_EVENT_NAMES
import io.github.magisk317.mipush.common.SUPPRESSED_OTEL_RESULT_VALUES
import io.github.magisk317.mipush.common.SUPPRESSED_RESULT_COUNTERS_ENABLED
import io.github.magisk317.xposed.logging.publishSwitch
import io.github.magisk317.xposed.logging.configureForInstallation

val managerKoinModule = module {
    single {
        SettingsManager(
            get<ManagerRuntimeActions>(),
            get<ManagerLogGateway>(),
        )
    }
    single<PairedOtaJournal> { SharedPreferencesPairedOtaJournal(androidContext()) }
    single {
        val rootAccess = get<ManagerRootAccess>()
        ManagerRuntimeClient(
            context = androidContext(),
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
            runtimeRecovery = ManagerRuntimeRecovery(rootAccess::recoverXmsfForUser),
        ).apply { connect() }
    }
    single { RuntimePreferenceGateway(get<ManagerRuntimeClient>(), get<PreferenceRepository>(), get<ManagerRuntimeCallScheduler>()) }
    single<ManagerRuntimeCallScheduler> {
        DefaultManagerRuntimeCallScheduler(
            availabilityProvider = { get<ManagerRuntimeClient>().availability.value },
        )
    }
    single { PageRemoteCallAdapter(get<ManagerRuntimeCallScheduler>()) }
    // Production manager is remote-only: ViewModels consume Remote* sources directly.
    single { RemoteConnectionSnapshotSource(get<ManagerRuntimeClient>()) }
    single<ConnectionSnapshotSource> { get<RemoteConnectionSnapshotSource>() }
    single { RemoteConnectionReconnectRequester(get<ManagerRuntimeClient>()) }
    single<ConnectionReconnectRequester> { get<RemoteConnectionReconnectRequester>() }
    single { RemoteIconResourcesUpdateRequester(get<ManagerRuntimeClient>()) }
    single<IconResourcesUpdateRequester> { get<RemoteIconResourcesUpdateRequester>() }
    single { RemoteIconLibrarySource(get<ManagerRuntimeClient>()) }
    single<IconLibrarySource> { get<RemoteIconLibrarySource>() }
    single { RemoteApplicationListSource(get<ManagerRuntimeClient>(), get<PageRemoteCallAdapter>()) }
    single { RemoteApplicationDetailSource(get<ManagerRuntimeClient>()) }
    single { RemoteEventListSource(get<ManagerRuntimeClient>(), get<PageRemoteCallAdapter>()) }
    single { RemoteNotificationChannelSource(get<ManagerRuntimeClient>()) }
    single { RemoteNotificationChannelCommand(get<ManagerRuntimeClient>()) }
    single { RemoteConfigurationCatalogSource(get<ManagerRuntimeClient>(), get<PageRemoteCallAdapter>()) }
    single { RemoteLogExportSource(get<ManagerRuntimeClient>()) }

    viewModel {
        SettingsViewModel(
            get<PreferenceRepository>(),
            get<SettingsManager>(),
            get<ManagerPermissionGateway>(),
            get<RuntimePreferenceGateway>(),
            get<ManagerRuntimeClient>(),
        )
    }
    viewModel { XmppServerViewModel(get<ManagerConfigGateway>()) }
    viewModel {
        EventListViewModel(
            get<RemoteEventListSource>(),
            get<ManagerEventGateway>(),
            get<SettingsManager>(),
            get<PreferenceRepository>(),
            androidApplication(),
            get<ManagerRuntimeClient>(),
            get<RuntimePreferenceGateway>(),
            get<EventListCacheStore>(),
        )
    }
    single { EventListCacheStoreRegistry.get(androidContext()) }
    single { ApplicationListCacheStore(androidContext()) }
    single {
        EventListBackgroundSyncCoordinator(
            context = androidContext(),
            source = get<RemoteEventListSource>(),
            cacheStore = get<EventListCacheStore>(),
            parentScope = get<ManagerRuntimeClient>().scopeForBackgroundWork(),
        )
    }
    viewModel { ConfigManagerViewModel(get(), get(), get(), androidApplication(), get(), get(), get()) }
    viewModel { ConfigEditorViewModel(get<PreferenceRepository>(), get<ManagerConfigSyncGateway>(), get<ManagerConfigGateway>(), androidApplication()) }
    viewModel { ApplicationInfoViewModel(get(), get(), get(), get(), androidApplication()) }
    viewModel { OverviewViewModel(get<RemoteApplicationListSource>(), get<ManagerRuntimeClient>(), get<PreferenceRepository>(), get<ApplicationListCacheStore>()) }
    viewModel {
        ConnectionStatusViewModel(
            get<ConnectionSnapshotSource>(),
            get<ConnectionReconnectRequester>(),
            get<ManagerRootAccess>(),
        )
    }
    viewModel {
        CloudBackupViewModel(
            androidApplication(),
            get<WebDavCloudBackupAccess>(),
        )
    }
    viewModel {
        ApplicationListViewModel(
            get<RemoteApplicationListSource>(),
            get<SettingsManager>(),
            get<PreferenceRepository>(),
            androidApplication(),
            get<ManagerRuntimeClient>(),
            get<ApplicationListCacheStore>(),
        )
    }
    viewModel { RequestPermissionViewModel(get<ManagerPermissionGateway>()) }

    single {
        val preferences = get<PreferenceRepository>()
        AppUpdateChecker(
            context = androidContext(),
            // The channel is resolved per check so the settings switch applies
            // without rebuilding the graph; unset follows the build provenance.
            // Routing and chain shape live in ui-kit's AppUpdateSources, which
            // every consumer app now shares.
            sources = AppUpdateSources.routed(ManagerUpdateSources.spec(preferences)),
            allowForceUpdate = !BuildConfig.SKIP_FORCE_UPDATE,
        )
    }
    single {
        val context = androidContext()
        val preferences = get<PreferenceRepository>()
        AppUpdateController(
            context = context,
            checker = get(),
            downloader = AppUpdateDownloader(context),
            fileProviderAuthority = "${context.packageName}.fileprovider",
            // 规则在 kit，值在本仓：未设置即 kit 默认（开/不限 Wi-Fi），商店包整条通道交给商店。
            startupCheckFacts = {
                startupFacts(
                    context = context,
                    trackCi = ManagerUpdateSources.isCiOrDebugBuild,
                    autoUpdateOnStart = preferences.autoUpdateOnStart.first(),
                    wifiOnly = preferences.autoUpdateWifiOnly.first(),
                    playOwnsChannel = ManagerBuildConfig.HAS_BILLING,
                )
            },
        )
    }
    single {
        MiPushCloudBackupPayloadSource(get<PreferenceRepository>())
    }
    single<BackupPayloadSource> { get<MiPushCloudBackupPayloadSource>() }
    single {
        WebDavCloudBackupAccess(
            payloadSource = get<BackupPayloadSource>(),
            defaultRemotePath = MIPUSH_CLOUD_REMOTE_PATH,
        )
    }

    single {
        val preferences = get<PreferenceRepository>()
        VersionUpdateCoordinator(
            checker = AppUpdateCheckerAdapter(get()),
            controller = AppUpdateControllerAdapter(get()),
            pairedOtaJournal = get(),
            // The flavor-specific delivery is resolved reflectively; the lambda
            // defers construction until the first check actually needs it. The
            // runtime probe chain shares the same channel gate as the manager
            // sources so both targets always follow one track.
            deliveryProvider = {
                XmsfDeliveryProvider.get(
                    androidContext(),
                    trackCi = ManagerUpdateSources.trackCiGate(preferences),
                )
            },
            // A landed runtime replaces the manager process, mirroring what a
            // manager self-update gets from its own package replacement: the
            // alarm relaunches the app and the new runtime is re-paired cold.
            restartManager = { ManagerSelfRestart.relaunchAfterSelfKill(androidContext()) },
        )
    }
}

object ManagerDependencies {
    private enum class BootstrapMode {
        APP_SHELL,
        REMOTE_HOST,
    }

    @Volatile
    private var bootstrapMode: BootstrapMode? = null

    @Volatile
    private var hostModulesLoaded = false

    @Volatile
    private var appInitializersStarted = false

    @Volatile
    private var runtimePreferenceSyncStarted = false

    @Volatile
    private var analyticsSyncStarted = false

    @Volatile
    private var maintenanceSyncStarted = false

    @Volatile
    private var standaloneEventSyncStarted = false

    /** Load manager definitions into the Koin host already created by MiPushFrameworkApp. */
    @Synchronized
    fun startFromAppShell(context: Context) {
        ManagerRuntimeFileLog.init(context)
        when (bootstrapMode) {
            BootstrapMode.APP_SHELL -> return
            BootstrapMode.REMOTE_HOST -> error("Manager dependencies already use the remote host")
            null -> Unit
        }

        requireAppShellKoin(context)
        loadKoinModules(managerKoinModule)
        bootstrapMode = BootstrapMode.APP_SHELL
    }

    fun onMaintenanceTick(sequence: Long, action: String) {
        if (!maintenanceSyncStarted) {
            synchronized(this) {
                if (!maintenanceSyncStarted) {
                    maintenanceSyncStarted = true
                }
            }
        }
        if (bootstrapMode != BootstrapMode.APP_SHELL) return
        GlobalContext.getOrNull()?.get<EventListBackgroundSyncCoordinator>()
            ?.onMaintenanceTick(sequence, action)
    }

    /**
     * Standalone `:mipush` host path: start a manager-owned Koin container that reaches XMSF only
     * through the authenticated Binder client.
     */
    @Synchronized
    fun startAsRemoteHost(context: Context, vararg hostModules: Module) {
        ManagerRuntimeFileLog.init(context)

        val appContext = context.applicationContext ?: context
        when (bootstrapMode) {
            BootstrapMode.APP_SHELL -> error("Manager dependencies already use the app-shell host")
            BootstrapMode.REMOTE_HOST -> Unit
            null -> {
                val initialModules = listOf(managerRemoteHostModule, managerKoinModule) + hostModules
                if (GlobalContext.getOrNull() == null) {
                    startKoin {
                        androidContext(appContext)
                        modules(initialModules)
                    }
                } else {
                    loadKoinModules(initialModules)
                }
                hostModulesLoaded = hostModules.isNotEmpty()
                bootstrapMode = BootstrapMode.REMOTE_HOST
            }
        }
        if (!hostModulesLoaded && hostModules.isNotEmpty()) {
            loadKoinModules(hostModules.toList())
            hostModulesLoaded = true
        }
        val koin = GlobalContext.get()
        if (!appInitializersStarted && hostModulesLoaded) {
            val application = appContext as? Application
            if (application != null) {
                appInitializersStarted = true
                koin.getAll<AppInitializer>().forEach { initializer ->
                    initializer.init(application)
                }
            }
        }
        val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        // Redaction and verbosity are both owned by the build channel via MagiskLogPolicy.install().
        // There is no user switch to mirror here, and nothing to collect: re-applying a derived
        // value would only create the second authority this design removed.
        if (!runtimePreferenceSyncStarted) {
            runtimePreferenceSyncStarted = true
            koin.get<RuntimePreferenceGateway>().startReconnectSync(appScope)
        }
        if (!analyticsSyncStarted) {
            analyticsSyncStarted = true
            appScope.launch {
                withContext(Dispatchers.IO) { TelemetryRemoteGate.refresh(appContext) }
                koin.get<PreferenceRepository>().isAnalyticsEnabled.collect { enabled ->
                    configureAnalytics(appContext, enabled)
                }
            }
        }
        ManagerPreferenceMigration.schedule(
            scope = appScope,
            client = koin.get(),
            preferenceRepository = koin.get(),
        )
        if (!standaloneEventSyncStarted) {
            standaloneEventSyncStarted = true
            koin.get<EventListBackgroundSyncCoordinator>().startStandalonePeriodicRefresh()
        }
    }

    inline fun <reified T : Any> get(): T = GlobalContext.get().get()

    private fun requireAppShellKoin(context: Context) {
        if (GlobalContext.getOrNull() != null) {
            return
        }
        val process = runCatching { Application.getProcessName() }.getOrNull() ?: "unknown"
        error(
            "Koin host is not ready for app-shell manager startup " +
                "(process=$process, package=${context.packageName}). " +
                "MiPushFrameworkApp must start AppDependencies before invoking the host hook.",
        )
    }

    private fun configureAnalytics(context: Context, enabled: Boolean) {
        val systemOtelEnabled =
            System.getProperty("magisk.otel.enabled")?.equals("true", ignoreCase = true) == true
        // Debug builds always report so development-time spans are never silently dropped.
        val effectiveEnabled =
            BuildConfig.DEBUG || BuildConfig.IS_CI_BUILD ||
                ((enabled || systemOtelEnabled) && !TelemetryRemoteGate.isForceDisabled(context))
        MagiskOtel.publishSwitch(context, ENABLE_ANALYTICS_KEY, effectiveEnabled)
        MagiskOtel.configureForInstallation(
            context,
            MagiskOtel.Config(
                enabled = effectiveEnabled,
                serviceName = "mipushframework",
                serviceVersion = VERSION_NAME,
                serviceCommit = BuildConfig.GIT_COMMIT,
                projectId = "83955143",
                projectName = "MiPushFramework",
                environment = if (BuildConfig.DEBUG) "debug" else if (BuildConfig.IS_CI_BUILD) "ci" else "release",
                suppressedEventNames = SUPPRESSED_OTEL_EVENT_NAMES,
                suppressedResultValues = SUPPRESSED_OTEL_RESULT_VALUES,
                suppressedResultCounters = SUPPRESSED_RESULT_COUNTERS_ENABLED,
            ),
        )
    }
}

/** Default remote folder for MiPush cloud backups on the WebDAV server. */
private const val MIPUSH_CLOUD_REMOTE_PATH = "/mipush-framework/backups/"
