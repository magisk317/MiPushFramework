package io.github.magisk317.mipush.feature.main.subpage

import android.app.AlarmManager
import android.app.PendingIntent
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
 * Degrades honestly: if the exact alarm cannot be scheduled the process stays
 * alive (the update itself already landed; only the automatic re-pair is lost).
 */
internal object ManagerSelfRestart {

    /** Distinct from the kit controller's own relaunch request code. */
    private const val RELAUNCH_REQUEST_CODE = 10087
    private const val RELAUNCH_DELAY_MS = 1_500L

    fun relaunchAfterSelfKill(context: Context) {
        val ctx = context.applicationContext ?: context
        val scheduled = runCatching {
            val launch = ctx.packageManager.getLaunchIntentForPackage(ctx.packageName)
                ?.apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                }
            val alarmManager = ctx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
            if (launch == null || alarmManager == null) {
                false
            } else {
                val pendingIntent = PendingIntent.getActivity(
                    ctx,
                    RELAUNCH_REQUEST_CODE,
                    launch,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    System.currentTimeMillis() + RELAUNCH_DELAY_MS,
                    pendingIntent,
                )
                true
            }
        }.getOrElse { error ->
            logW("scheduling the post-runtime relaunch failed: ${error.message}")
            false
        }
        if (scheduled) {
            Process.killProcess(Process.myPid())
        }
    }
}
