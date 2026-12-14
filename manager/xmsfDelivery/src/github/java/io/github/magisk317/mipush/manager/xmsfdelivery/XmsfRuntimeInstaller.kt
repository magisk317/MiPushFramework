package io.github.magisk317.mipush.manager.xmsfdelivery

import android.content.Context
import android.content.Intent
import android.os.SystemClock
import io.github.magisk317.mipush.common.utils.logW
import io.github.magisk317.xposed.install.ApkInstallCoordinator
import io.github.magisk317.xposed.install.ApkInstallOutcome
import io.github.magisk317.xposed.install.InstallPolicy
import java.io.File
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
 * an error: the third-party installer owns the rest and its result is invisible
 * to this process, so the caller has to re-probe on resume.
 */
internal class XmsfRuntimeInstaller(context: Context) {

    private val appContext: Context = context.applicationContext ?: context
    private val sessionInstaller = XmsfApkInstaller(appContext)
    private val coordinator = ApkInstallCoordinator(
        appContext,
        InstallPolicy(allowSessionFallback = false),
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
    ): XmsfInstallEvent {
        val now = SystemClock.elapsedRealtime()
        if (now - lastHandoffAt > HANDOFF_COOLDOWN_MS) {
            val target = coordinator.thirdPartyTarget()
            val intent = if (target != null) coordinator.handOffIntent(apk) else null
            if (target != null && intent != null) {
                val launched = withContext(Dispatchers.Main) {
                    runCatching { appContext.startActivity(intent) }
                }
                if (launched.isSuccess) {
                    lastHandoffAt = now
                    return XmsfInstallEvent.HandedOff(target.packageName, target.label)
                }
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

    private companion object {
        const val HANDOFF_COOLDOWN_MS = 60_000L
    }
}