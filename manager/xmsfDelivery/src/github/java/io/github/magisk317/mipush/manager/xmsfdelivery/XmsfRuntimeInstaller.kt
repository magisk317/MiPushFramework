package io.github.magisk317.mipush.manager.xmsfdelivery

import android.content.Context
import android.content.Intent
import android.os.SystemClock
import io.github.magisk317.mipush.common.utils.logW
import io.github.magisk317.xposed.install.ApkInstallCoordinator
import io.github.magisk317.xposed.install.ApkInstallOutcome
import io.github.magisk317.xposed.install.InstallPolicy
import java.io.File
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Installs the runtime APK with the strategy order this project settled on:
 * a third-party installer that holds root/Shizuku, then `pm install` as root,
 * then the platform session.
 *
 * The order is not cosmetic. The first two commit the install under another
 * identity and pass `-t`, so a CI debug runtime (`android:testOnly="true"`)
 * installs, and the vendor install guard — which counts installs per requesting
 * package and pops a risk check on that basis — is never consulted. The session
 * strategy exists only so the feature degrades instead of failing, and it is the
 * path that produces both the confirmation dialog and the "install failed, ask
 * the source app" screen.
 *
 * [XmsfInstallEvent.HandedOff] is a real outcome of the preferred strategy, not
 * an error: the third-party installer owns the commit. Cooperative installers
 * (InstallerX Revived and friends, per `Intent.EXTRA_RETURN_RESULT`) answer the
 * handoff through [XmsfHandoffActivity], and their outcome reaches the caller
 * via [onHandoffTerminal]; every other installer leaves that callback silent
 * and the caller's PackageManager polling stays the only witness.
 */
internal class XmsfRuntimeInstaller(context: Context) {

    private val appContext: Context = context.applicationContext ?: context
    private val sessionInstaller = XmsfApkInstaller(appContext)
    private val coordinator = ApkInstallCoordinator(
        appContext,
        // requestInstallerResult only adds an extra the handoff intent carries
        // to the relay; whether the installer honours it is another matter, and
        // the polling fallback does not care either way.
        InstallPolicy(allowSessionFallback = false, requestInstallerResult = true),
    )

    /**
     * Timestamp of the last handoff, so an automatic resume does not relaunch
     * the installer every time the user comes back from it. A handoff that
     * succeeded clears the journal on its own; one the user cancelled must not
     * turn into a loop.
     */
    @Volatile
    private var lastHandoffAt: Long = 0L

    /** True when the install can proceed without the user granting anything. */
    val canInstall: Boolean
        get() = coordinator.canInstallWithoutSettings() || sessionInstaller.canInstall

    /** Installer that will receive the APK, for the progress text; null when none. */
    val thirdPartyLabel: String?
        get() = coordinator.thirdPartyTarget()?.label

    fun cancel() {
        sessionInstaller.cancel()
    }

    suspend fun install(
        apk: File,
        onWaitingForSystemConfirmation: () -> Unit,
        onHandoffTerminal: (HandoffTerminal) -> Unit = {},
    ): XmsfInstallEvent {
        val now = SystemClock.elapsedRealtime()
        if (now - lastHandoffAt > HANDOFF_COOLDOWN_MS) {
            val target = coordinator.thirdPartyTarget()
            val intent = if (target != null) coordinator.handOffIntent(apk) else null
            if (target != null && intent != null) {
                val requestId = requestIds.incrementAndGet()
                InstallHandoffResults.register(requestId) { terminal -> onHandoffTerminal(terminal) }
                val launched = withContext(Dispatchers.Main) {
                    runCatching { appContext.startActivity(relayIntent(requestId, intent)) }
                }
                if (launched.isSuccess) {
                    lastHandoffAt = now
                    return XmsfInstallEvent.HandedOff(target.packageName, target.label)
                }
                InstallHandoffResults.resolve(requestId, HandoffTerminal.Unknown)
                logW(
                    "handing the runtime to ${target.packageName} failed: " +
                        "${launched.exceptionOrNull()?.message}",
                )
            }
        }

        when (val rooted = coordinator.installAsRoot(apk)) {
            is ApkInstallOutcome.Installed -> return XmsfInstallEvent.Success
            is ApkInstallOutcome.Failed -> logW("root install failed: ${rooted.message}")
            else -> Unit
        }

        return sessionInstaller.install(apk) { confirmation ->
            onWaitingForSystemConfirmation()
            val intent = Intent(confirmation).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                appContext.startActivity(intent)
            } catch (error: RuntimeException) {
                logW("failed to show install confirmation: ${error.message}")
            }
        }
    }

    /**
     * The handoff must be started for result to be answered, and a service-ish
     * app context cannot do that; the transparent relay activity can, and it
     * reports through [InstallHandoffResults] instead of an activity result.
     */
    private fun relayIntent(requestId: Long, handoff: Intent): Intent =
        Intent(appContext, XmsfHandoffActivity::class.java)
            .putExtra(XmsfHandoffActivity.EXTRA_REQUEST_ID, requestId)
            .putExtra(XmsfHandoffActivity.EXTRA_HANDOFF_INTENT, handoff)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS)

    private companion object {
        const val HANDOFF_COOLDOWN_MS = 60_000L
        val requestIds = AtomicLong(0L)
    }
}
