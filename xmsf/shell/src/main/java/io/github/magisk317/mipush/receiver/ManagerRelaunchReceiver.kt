package io.github.magisk317.mipush.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.magisk317.mipush.common.utils.Utils
import io.github.magisk317.mipush.common.utils.logI
import io.github.magisk317.mipush.common.utils.logW
import io.github.magisk317.mipush.platform.support.AppRootAccessFacade
import kotlin.concurrent.thread

/**
 * Bring the Manager back after a runtime install finished, on the root ActivityManager path.
 *
 * The Manager cannot revive itself after the runtime step: its alarm carried an activity
 * PendingIntent, which fires while its uid is already dead -- the Android 14 background-
 * activity-launch policy rejects that, and no exemption surface covers a dead creator's
 * alarm. A broadcast carries no such burden: the alarm reaches this exported, signature-
 * guarded receiver (starting the runtime package if needed), and the force-register
 * root am-start path is outside BAL's reach. The runtime stays reachable because its own
 * client fleet structurally guarantees it.
 *
 * The target is fixed to the Manager: this is a dedicated relay, not a general launcher.
 * Root grant is consulted silently ([AppRootAccessFacade.runRootCommand] with no
 * authorization request); without a grant the relaunch is dropped with a warning, the
 * same degraded shape as the blocked activity alarm had -- the update itself landed.
 */
class ManagerRelaunchReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_RELAUNCH_MANAGER) {
            return
        }
        val appContext = context.applicationContext
        val pending = goAsync()
        thread {
            runCatching { relaunchViaRoot(appContext) }
                .onFailure { error ->
                    logW("manager relaunch receiver failed: ${error.localizedMessage}")
                }
            pending.finish()
        }
    }

    private fun relaunchViaRoot(context: Context) {
        val launch = context.packageManager.getLaunchIntentForPackage(MANAGER_PACKAGE)
        val component = launch?.component?.flattenToShortString()
        if (component == null) {
            logW("manager relaunch: no launcher component for $MANAGER_PACKAGE")
            return
        }
        val userId = Utils.requireValidUserId(Utils.myUserId())
        val result = AppRootAccessFacade.runRootCommand(
            "am start --user $userId -W -n ${shellQuote(component)}",
            timeoutMs = RELAUNCH_ROOT_TIMEOUT_MS,
        )
        val output = (result.stdoutText + "\n" + result.stderrText).trim()
        val failed = output.contains("Error", ignoreCase = true) ||
            output.contains("Exception", ignoreCase = true)
        logI(
            "manager relaunch via root component=$component success=${result.isSuccess && !failed} " +
                "exitCode=${result.exitCode} timedOut=${result.timedOut}",
        )
    }

    private fun shellQuote(value: String): String = "'" + value.replace("'", "'\"'\"'") + "'"

    companion object {
        const val ACTION_RELAUNCH_MANAGER = "com.xiaomi.xmsf.action.RELAUNCH_MANAGER"
        private const val MANAGER_PACKAGE = "io.github.magisk317.mipush"
        private const val RELAUNCH_ROOT_TIMEOUT_MS = 6_000L
    }
}
