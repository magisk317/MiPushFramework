package io.github.magisk317.mipush.runtime.core

/**
 * Decision shape for the channel keeper sweep — the "keeper" counterpart that XMSFKeeper is for
 * the process, applied to the push TCP connection itself.
 *
 * The heartbeat alarm chain is the runtime's only self-sustaining reconnect trigger: every fire
 * re-registers the next one, so a single swallowed delivery (an inexact alarm batched away by
 * the ROM, or a policy-blocked evaluation that left the alarm unarmed) silently ends the whole
 * chain — the timer object still reports itself as armed while nothing will ever fire again.
 * The 2027-01 noon incident died exactly like that: 58 minutes with zero reconnect evaluations
 * while the device was in active use.
 *
 * The sweep therefore judges the alarm by its deadline, not by liveness: a registered trigger
 * overdue beyond the grace window counts as lost. Both deadlines are on the
 * SystemClock.elapsedRealtime axis — the same axis the timer records its registered trigger on,
 * and a monotonic clock that keeps advancing through deep sleep. Wall clock is deliberately not
 * used: a backward clock correction (manual change, NTP step, unsynced RTC after boot) would
 * turn a lost trigger into a "future" one and blind the sweep forever, which is precisely the
 * silent-death shape this policy exists to catch. Pure decision logic; the Android adapter owns
 * AlarmManager introspection and scheduling.
 */
enum class PushHeartbeatAlarmState {
    /** A trigger is registered and its deadline has not passed the grace window. */
    Armed,

    /** A trigger is registered but overdue beyond the grace window — treat the delivery as lost. */
    Stale,

    /** No trigger is registered at all. */
    Unarmed,
}

data class PushChannelKeeperSweepPlan(
    val alarmState: PushHeartbeatAlarmState,
    val shouldRearmAlarm: Boolean,
)

object PushChannelKeeperPolicy {

    fun alarmState(
        nextTriggerAtElapsedMs: Long,
        nowElapsedRealtimeMs: Long,
        graceMs: Long,
    ): PushHeartbeatAlarmState = when {
        nextTriggerAtElapsedMs <= 0L -> PushHeartbeatAlarmState.Unarmed
        nowElapsedRealtimeMs - nextTriggerAtElapsedMs > graceMs -> PushHeartbeatAlarmState.Stale
        else -> PushHeartbeatAlarmState.Armed
    }

    fun sweep(
        nextTriggerAtElapsedMs: Long,
        nowElapsedRealtimeMs: Long,
        graceMs: Long,
    ): PushChannelKeeperSweepPlan {
        val state = alarmState(
            nextTriggerAtElapsedMs = nextTriggerAtElapsedMs,
            nowElapsedRealtimeMs = nowElapsedRealtimeMs,
            graceMs = graceMs,
        )
        return PushChannelKeeperSweepPlan(
            alarmState = state,
            shouldRearmAlarm = state != PushHeartbeatAlarmState.Armed,
        )
    }
}
