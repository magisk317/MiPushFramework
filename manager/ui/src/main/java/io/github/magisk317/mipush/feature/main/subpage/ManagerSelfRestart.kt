package io.github.magisk317.mipush.feature.main.subpage

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Process
import io.github.magisk317.mipush.common.utils.logW

/**
 * Kill this process, scheduled to come back, once a runtime install landed.
 *
 * The twin of the manager's own self-update: the kit's AppUpdateController
 * schedules this same alarm before handing the manager APK to an installer,
 * package replacement kills the process and the alarm brings it back. The
 * runtime step replaces no package of ours, so nothing else kills the stale
 * manager -- this does. Coming back cold re-pairs with the freshly installed
 * runtime through the normal bind-and-handshake startup and leaves no dialog
 * or coordinator state behind.
 *
 * Two channels, newest first. An installed runtime that carries the relaunch
 * receiver takes the alarm as a broadcast: broadcasts sit outside the Android
 * 14 background-activity-launch policy, and the runtime-side receiver revives
 * the manager over the root am-start path -- the same path force-register
 * proved. Older runtimes have no receiver, so the probe falls back to the
 * original activity-PendingIntent alarm: honest degradation, since on modern
 * Android that alarm usually dies against the policy while the update itself
 * has already landed.
 */
internal object ManagerSelfRestart {

    /** Distinct from the kit controller's own relaunch request code. */
    private const val RELAUNCH_REQUEST_CODE = 10087
    private const val RELAUNCH_DELAY_MS = 1_500L
    private const val RUNTIME_RELAUNCH_ACTION = "com.xiaomi.xmsf.action.RELAUNCH_MANAGER"
    private const val RUNTIME_RELAUNCH_RECEIVER = "io.github.magisk317.mipush.receiver.ManagerRelaunchReceiver"

    /** Normal tier first, then the vc105 tier; only one runtime installs at a time. */
    private val RUNTIME_PACKAGES = listOf("com.xiaomi.xmsf", "com.xiaomi.xmsf-vc105")

    fun relaunchAfterSelfKill(context: Context) {
        val ctx = context.applicationContext ?: context
        val scheduled = runCatching {
            val alarmManager = ctx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
                ?: return@runCatching false
            val pendingIntent = runtimeRelaunchPendingIntent(ctx)
                ?: legacyActivityRelaunchPendingIntent(ctx)
                ?: return@runCatching false
            alarmManager.setExactAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                System.currentTimeMillis() + RELAUNCH_DELAY_MS,
                pendingIntent,
            )
            true
        }.getOrElse { error ->
            logW("scheduling the post-runtime relaunch failed: ${error.message}")
            false
        }
        if (scheduled) {
            Process.killProcess(Process.myPid())
        }
    }

    /**
     * Preferred channel: a runtime-side broadcast receiver the installed runtime
     * exposes when it is new enough. [android.content.pm.PackageManager.getReceiverInfo]
     * answers the version question directly -- no guessing the runtime tier by hand.
     */
    private fun runtimeRelaunchPendingIntent(ctx: Context): PendingIntent? {
        val runtimePackage = RUNTIME_PACKAGES.firstOrNull { pkg ->
            runCatching {
                ctx.packageManager.getReceiverInfo(ComponentName(pkg, RUNTIME_RELAUNCH_RECEIVER), 0)
                true
            }.getOrDefault(false)
        } ?: return null
        val intent = Intent(RUNTIME_RELAUNCH_ACTION).apply {
            component = ComponentName(runtimePackage, RUNTIME_RELAUNCH_RECEIVER)
        }
        return PendingIntent.getBroadcast(
            ctx,
            RELAUNCH_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    /** Legacy channel for runtimes without the receiver; see the class comment. */
    private fun legacyActivityRelaunchPendingIntent(ctx: Context): PendingIntent? {
        val launch = ctx.packageManager.getLaunchIntentForPackage(ctx.packageName)
            ?.apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            ?: return null
        return PendingIntent.getActivity(
            ctx,
            RELAUNCH_REQUEST_CODE,
            launch,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
