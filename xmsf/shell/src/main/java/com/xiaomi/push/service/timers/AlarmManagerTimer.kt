package com.xiaomi.push.service.timers

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.os.Build
import com.xiaomi.channel.commonutils.logger.MyLog

/**
 * Product exact-alarm adaptation layered over stock 7.4.67-C heartbeat behavior.
 *
 * Stock `ia.a` assumes package `com.xiaomi.xmsf` is privileged and may always request an exact
 * alarm on Android 12+. MiPushFramework carries the same package name without that privilege, so
 * the manifest declares USE_EXACT_ALARM (install-granted; the fork ships through GitLab/GitHub
 * releases, not Google Play, and a reliable heartbeat outranks Play-compatibility posture) while
 * this class still runs the public capability check and preserves the heartbeat with an inexact
 * elapsed alarm when the appop is revoked between the check and the scheduling call.
 *
 * The 2027-01 noon incident is what this guards: on the inexact fallback alone, one heartbeat
 * trigger was batched away by the ROM for 58 minutes and the self-sustaining reconnect chain
 * never resumed (see ChannelKeeper).
 */
open class AlarmManagerTimer(context: Context) : StockAlarmManagerTimer(context) {
    override fun scheduleAlarm(
        alarmManager: AlarmManager,
        triggerAtMillis: Long,
        operation: PendingIntent,
    ) {
        val exactAlarmAvailable = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            alarmManager.canScheduleExactAlarms()
        if (exactAlarmAvailable) {
            try {
                scheduleExactAlarm(alarmManager, triggerAtMillis, operation)
                recordAlarmMode("exact")
                MyLog.v("health alarm mode=exact")
                return
            } catch (_: SecurityException) {
                // Capability can change between the check and the scheduling call.
                recordAlarmMode("inexact", "exact_alarm_security_exception")
            }
        }
        scheduleInexactAlarm(alarmManager, triggerAtMillis, operation)
        if (!exactAlarmAvailable) recordAlarmMode("inexact", "exact_alarm_unavailable")
        MyLog.w("health alarm mode=inexact exactAvailable=$exactAlarmAvailable")
    }
}
