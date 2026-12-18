package io.github.magisk317.mipush.manager.runtime.read

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import io.github.magisk317.xposed.logging.XLog
import io.github.magisk317.mipush.common.compat.PackageManagerCompatBridge
import io.github.magisk317.mipush.common.utils.Utils
import io.github.magisk317.mipush.compat.RegistrationStateCompat
import io.github.magisk317.mipush.manager.runtime.read.LocalRegistrationProbeState
import io.github.magisk317.mipush.platform.support.AppRootAccessFacade
import io.github.magisk317.mipush.platform.support.Global
import io.github.magisk317.mipush.platform.support.MiPushManifestChecker
import io.github.magisk317.mipush.runtime.store.DatabaseUtils
import io.github.magisk317.mipush.runtime.store.db.EventDb
import io.github.magisk317.mipush.runtime.store.kmp.EventRowType
import io.github.magisk317.mipush.utils.RegistrationHelper

/** Android-backed source whose methods are reads only. */
class AndroidManagerApplicationReadSource(context: Context) : ManagerApplicationReadSource {
    private val appContext = context.applicationContext ?: context
    private val packageManager = appContext.packageManager
    private val database by lazy { DatabaseUtils.getDatabase(appContext) }
    private val registeredApplicationDao by lazy { database.registeredApplicationDao() }
    private val eventDao by lazy { database.eventDao() }

    override suspend fun currentUserId(): Int = resolveCurrentUserId()

    override suspend fun readStoredApplications(): List<StoredApplicationSnapshot> {
        val userId = currentUserId()
        val pending = database.pendingRegistrationDao().getAll(userId).map { it.packageName }.toSet()
        return registeredApplicationDao.getAll(userId).map {
            it.toStoredApplicationSnapshot().copy(registrationPending = it.packageName in pending)
        }
    }

    override suspend fun readInstalledApplications(includeSystemApps: Boolean): ApplicationCatalogSnapshot {
        val candidates = loadPackagesOnDevice()
            .filter { isListCandidate(it, includeSystemApps) }
        val checker = createManifestChecker()
        return ApplicationCatalogSnapshot(
            totalCandidatePackages = candidates.size,
            applications = candidates
                .asSequence()
                .filter { hasMiPushServices(checker, it) }
                .map { it.toInstalledSnapshot(hasMiPushServices = true) }
                .toList(),
        )
    }

    override suspend fun readInstalledApplication(packageName: String): InstalledApplicationSnapshot? {
        val packageInfo = runCatching {
            PackageManagerCompatBridge.getPackageInfo(packageManager, packageName, PACKAGE_INFO_FLAGS)
        }.getOrNull() ?: return null
        if (!isListCandidate(packageInfo, includeSystemApps = true)) return null
        return packageInfo.toInstalledSnapshot(
            hasMiPushServices = hasMiPushServices(createManifestChecker(), packageInfo),
        )
    }

    override suspend fun readLastReceiveTime(packageName: String): Long =
        Utils.getLastReceiveTime(packageName, currentUserId()) ?: 0L

    override suspend fun readLastReceiveTimes(packageNames: Collection<String>): Map<String, Long> {
        val userId = currentUserId()
        val databaseTimes = eventDao.getAllLastReceiveTimes(userId)
            .associate { it.pkg to it.date }
        return packageNames.associateWith { packageName ->
            maxOf(
                databaseTimes[packageName] ?: 0L,
                Utils.getLastReceiveTime(packageName, userId) ?: 0L,
            )
        }
    }

    override suspend fun readLocallyRegisteredPackages(packageNames: Collection<String>): Set<String> =
        readLocalRegistrationStates(packageNames)
            .filterValues { it == LocalRegistrationProbeState.REGISTERED }
            .keys

    override suspend fun readLocalRegistrationStates(
        packageNames: Collection<String>,
    ): Map<String, LocalRegistrationProbeState> {
        val outcome = RegistrationStateCompat.findPackagesWithValidLocalRegistrationOutcome(packageNames)
        val registered = outcome.registeredPackages
        val checked = outcome.checkedPackages
        return packageNames.distinct().associateWith { packageName ->
            when {
                packageName in registered -> LocalRegistrationProbeState.REGISTERED
                packageName in checked -> LocalRegistrationProbeState.NOT_REGISTERED
                else -> LocalRegistrationProbeState.UNKNOWN
            }
        }
    }

    override suspend fun hasLocalRegistration(packageName: String): Boolean =
        readLocalRegistrationStates(listOf(packageName))[packageName] ==
            LocalRegistrationProbeState.REGISTERED

    override suspend fun readRegSecCount(packageName: String): Int = Utils.getRegSecs(packageName).size

    override suspend fun readLatestRegistrationEvent(packageName: String): RegistrationEventSnapshot? =
        EventDb.queryAsync(
            skip = 0,
            limit = 1,
            types = REGISTRATION_EVENT_TYPES,
            pkg = packageName,
            text = null,
        ).firstOrNull()
            ?.let { RegistrationEventSnapshot(type = it.type, result = it.result) }

    private fun resolveCurrentUserId(): Int = runCatching { Utils.myUserId() }
        .getOrNull()
        ?.takeIf { it >= 0 }
        ?: error("Unable to resolve current Android user id")

    private fun loadPackagesOnDevice(): List<PackageInfo> = runCatching {
        val visiblePackages = PackageManagerCompatBridge.getInstalledPackages(packageManager, 0)
        // HyperOS 4 can return only the caller package after its PKMS visibility check, even
        // when QUERY_ALL_PACKAGES is granted. Rebuild the package-name set through root `pm`.
        val packageInfos = if (visiblePackages.size <= MIN_EXPECTED_VISIBLE_PACKAGES) {
            loadPackageNamesThroughRoot()?.let { packageNames ->
                packageNames.mapNotNull { packageName ->
                    runCatching {
                        PackageManagerCompatBridge.getPackageInfo(packageManager, packageName, PACKAGE_INFO_FLAGS)
                    }.getOrNull()
                }.takeIf { it.isNotEmpty() }
            } ?: visiblePackages
        } else {
            visiblePackages
        }
        packageInfos.map { info ->
            runCatching {
                PackageManagerCompatBridge.getPackageInfo(packageManager, info.packageName, PACKAGE_INFO_FLAGS)
            }.getOrElse { info }
        }
    }.getOrElse { error ->
        if (error !is Exception) throw error
        XLog.tagged(TAG).e(error) { "Failed to load installed packages for manager runtime" }
        emptyList()
    }

    private fun loadPackageNamesThroughRoot(): List<String>? {
        if (!AppRootAccessFacade.refreshRootAccessIfGranted()) return null
        val userId = resolveCurrentUserId()
        val result = AppRootAccessFacade.runRootCommand(
            "pm list packages --user $userId",
            timeoutMs = ROOT_PACKAGE_SCAN_TIMEOUT_MS,
        )
        if (!result.isSuccess) {
            XLog.tagged(TAG).w { "Root package scan failed: ${result.stderrText}" }
            return null
        }
        val packages = result.stdout.mapNotNull { line ->
            line.trim().removePrefix("package:").takeIf { it.isNotBlank() }
        }.distinct()
        XLog.tagged(TAG).i { "Root package scan returned ${packages.size} packages" }
        return packages
    }

    private fun isListCandidate(info: PackageInfo, includeSystemApps: Boolean): Boolean {
        val applicationInfo = info.applicationInfo ?: return false
        if (!Utils.isAppInstalled(applicationInfo)) {
            return false
        }
        return includeSystemApps || Utils.isUserApplication(applicationInfo)
    }

    private fun hasMiPushServices(checker: MiPushManifestChecker?, info: PackageInfo): Boolean {
        val serviceNames = info.services?.mapNotNull(ServiceInfo::name)?.toSet().orEmpty()
        val receiverNames = info.receivers?.mapNotNull { it.name }?.toSet().orEmpty()
        val plan = RegistrationHelper.classifyForceRegisterPlan(
            packageName = info.packageName,
            serviceNames = serviceNames,
            receiverNames = receiverNames,
        )
        if (plan.serviceCandidates.isEmpty() && plan.receiverCandidates.isEmpty() && plan.bridgeCandidates.isEmpty()) {
            return false
        }
        if (plan.serviceCandidates.isNotEmpty()) {
            checker?.checkServices(info)
        }
        return true
    }

    private fun createManifestChecker(): MiPushManifestChecker? =
        runCatching { MiPushManifestChecker.create(appContext) }.getOrNull()

    private fun PackageInfo.toInstalledSnapshot(hasMiPushServices: Boolean): InstalledApplicationSnapshot {
        val label = Global.applicationNameCache().getAppName(appContext, packageName).toString()
        return InstalledApplicationSnapshot(
            packageName = packageName,
            appName = label,
            hasMiPushServices = hasMiPushServices,
        )
    }

    companion object {
        private const val TAG = "ManagerApplicationReadSource"
        private const val MIN_EXPECTED_VISIBLE_PACKAGES = 1
        private const val ROOT_PACKAGE_SCAN_TIMEOUT_MS = 15_000L
        private const val PACKAGE_INFO_FLAGS =
            PackageManager.MATCH_DISABLED_COMPONENTS or
                PackageManager.GET_SERVICES or
                PackageManager.GET_RECEIVERS
        private val REGISTRATION_EVENT_TYPES = setOf(
            EventRowType.Registration,
            EventRowType.RegistrationResult,
            EventRowType.UnRegistration,
        )
    }
}
