package io.github.magisk317.mipush.service

import io.github.magisk317.mipush.common.utils.logI
import io.github.magisk317.mipush.common.utils.logW

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import com.xiaomi.push.service.PushServiceConstants
import com.xiaomi.push.service.ReconnectDebugLog
import com.xiaomi.push.service.ServiceClient
import com.xiaomi.push.service.ServiceClientIntentSupport
import com.xiaomi.push.service.timers.Alarm
import io.github.magisk317.mipush.control.PushControllerUtils
import io.github.magisk317.mipush.runtime.core.PushChannelKeeperPolicy
import java.util.concurrent.atomic.AtomicLong

/**
 * Keeper for the push TCP connection — the counterpart XMSFKeeper is for processes.
 *
 * XMSFKeeper resurrects killed processes; it never looks at a live process whose socket died,
 * and that was the shape of the 2027-01 "noon blackout": the long connection timed out at
 * 10:46, the heartbeat alarm had degraded to inexact and was batched away by the ROM, no
 * CONNECTIVITY_CHANGE ever arrived, and 85 external MiPush starts never once evaluated the
 * connection because every one of them stopped at the payload ingress gate. This object supplies
 * the missing touchpoints:
 *
 * - [touchpoint]: every external facade start (even a payload the gate rejects) admits one
 *   throttled reconnection evaluation, decoupling "may this payload be delivered?" from
 *   "is the channel alive?".
 * - [watchdogSweep]: the JobScheduler backstop re-arms a heartbeat alarm whose registered
 *   trigger went overdue (a swallowed alarm still reports itself alive) and re-evaluates.
 *
 * Both funnel through the stock `com.xiaomi.push.timer` intent path so handleTimer stays the
 * single reconnection evaluation door (fall-down windows, backoff and check-alive semantics are
 * all owned there). Alarm-liveness judgement lives in core: PushChannelKeeperPolicy.
 */
object ChannelKeeper {

    /** Touchpoint floor: one evaluation per window no matter how chatty external starters are. */
    private const val TOUCHPOINT_MIN_INTERVAL_MS = 60_000L

    /** A heartbeat trigger registered this long past its deadline counts as lost, not pending. */
    internal const val HEARTBEAT_OVERDUE_GRACE_MS = 5L * 60_000L

    private val lastTouchpointElapsedMs = AtomicLong(0L)

    /**
     * Throttled evaluation poke from an external touchpoint. A clock rollback (elapsed counter
     * before the last admitted stamp) starts a new epoch instead of blocking forever, mirroring
     * the WakeScreenThrottle convention.
     */
    @JvmStatic
    fun touchpoint(context: Context, source: String) {
        // Called from the facade before it clears its started state: the keeper must never
        // become a new crash point on that path, so every step is guarded and only logged.
        runCatching {
            // Same posture as the watchdog: a user-disabled push service must not be dragged
            // back to life by chatty external clients whose payloads the gate already rejects.
            if (!PushControllerUtils.isPrefsEnable(context)) return
            val now = SystemClock.elapsedRealtime()
            while (true) {
                val previous = lastTouchpointElapsedMs.get()
                val withinWindow =
                    previous != 0L && now >= previous && now - previous < TOUCHPOINT_MIN_INTERVAL_MS
                if (withinWindow) return
                if (lastTouchpointElapsedMs.compareAndSet(previous, now)) {
                    if (!pokeChannelEvaluation(context, source)) {
                        // The attempt never started the service: hand the window back so the
                        // next external touch retries instead of idling until the watchdog floor.
                        lastTouchpointElapsedMs.compareAndSet(now, previous)
                    }
                    break
                }
            }
        }.onFailure { error ->
            logW("channel keeper touchpoint failed source=$source: ${error.message}")
        }
    }

    /**
     * Periodic sweep driven by [ChannelWatchdogJobService]: judge the heartbeat by deadline,
     * force a re-arm when it went stale or vanished, and always re-evaluate the connection. The
     * timer intent lands on the stock handleTimer path, which stays the authority for what
     * happens next.
     */
    @JvmStatic
    fun watchdogSweep(context: Context) {
        // The stale judgement runs entirely on SystemClock.elapsedRealtime (monotonic): a
        // backward wall-clock correction must never turn a lost trigger into a "future" one and
        // blind the sweep — the silent-death shape this watchdog exists to catch.
        val nowElapsedMs = SystemClock.elapsedRealtime()
        val snapshot = Alarm.diagnosticSnapshot(
            nowElapsedRealtime = nowElapsedMs,
            nowWallClockMs = System.currentTimeMillis(),
        )
        val plan = PushChannelKeeperPolicy.sweep(
            nextTriggerAtElapsedMs = snapshot.nextTriggerAtElapsedMs,
            nowElapsedRealtimeMs = nowElapsedMs,
            graceMs = HEARTBEAT_OVERDUE_GRACE_MS,
        )
        ReconnectDebugLog.i(
            "channel_keeper_sweep alarmState=${plan.alarmState} timerClass=${snapshot.timerClassName} " +
                "nextTriggerAtElapsedMs=${snapshot.nextTriggerAtElapsedMs} nowElapsedMs=$nowElapsedMs " +
                "rearm=${plan.shouldRearmAlarm}"
        )
        if (plan.shouldRearmAlarm) {
            // registerPing(force) is a logged no-op while the timer object is uninitialized
            // (cold process); the timer intent below starts the service, whose creation path
            // arms the heartbeat itself.
            Alarm.registerPing(true)
        }
        pokeChannelEvaluation(context, source = "channel_watchdog:${plan.alarmState}")
    }

    /**
     * Returns whether the timer intent reached the service; a false return lets the
     * touchpoint throttle hand its window back for a retry from the next external touch.
     */
    private fun pokeChannelEvaluation(context: Context, source: String): Boolean = runCatching {
        val intent = Intent().apply {
            component = ComponentName(context, ServiceClientIntentSupport.localServiceClassName(context))
            action = PushServiceConstants.ACTION_TIMER
            putExtra(PushServiceConstants.EXTRA_TIME_STAMP, System.currentTimeMillis())
        }
        val started = ServiceClient.getInstance(context).startServiceSafely(intent)
        if (started) {
            logI("channel keeper poked timer evaluation source=$source started=true")
        } else {
            logW("channel keeper poke NOT started source=$source; next watchdog sweep retries")
        }
        started
    }.getOrElse { error ->
        logW("channel keeper timer poke failed source=$source: ${error.message}")
        false
    }
}
