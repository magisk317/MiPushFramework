package io.github.magisk317.mipush.runtime.core

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Clock-jump immunity is structural, not behavioural: the policy accepts only
 * SystemClock.elapsedRealtime inputs, so no wall-clock scenario can influence a decision and a
 * "clock rolled back" test would be indistinguishable from a plain overdue case. The quadrant
 * test below pins the deadline boundaries that the sweep depends on.
 */
class PushChannelKeeperPolicyTest {

    @Test
    fun zero_trigger_deadline_reads_as_unarmed() {
        val plan = PushChannelKeeperPolicy.sweep(
            nextTriggerAtElapsedMs = 0L,
            nowElapsedRealtimeMs = 10_000L,
            graceMs = 1_000L,
        )
        assertEquals(PushHeartbeatAlarmState.Unarmed, plan.alarmState)
        assertTrue(plan.shouldRearmAlarm)
    }

    @Test
    fun negative_trigger_deadline_reads_as_unarmed() {
        val plan = PushChannelKeeperPolicy.sweep(
            nextTriggerAtElapsedMs = -5L,
            nowElapsedRealtimeMs = 10_000L,
            graceMs = 1_000L,
        )
        assertEquals(PushHeartbeatAlarmState.Unarmed, plan.alarmState)
        assertTrue(plan.shouldRearmAlarm)
    }

    @Test
    fun future_trigger_deadline_is_armed() {
        val plan = PushChannelKeeperPolicy.sweep(
            nextTriggerAtElapsedMs = 11_000L,
            nowElapsedRealtimeMs = 10_000L,
            graceMs = 1_000L,
        )
        assertEquals(PushHeartbeatAlarmState.Armed, plan.alarmState)
        assertFalse(plan.shouldRearmAlarm)
    }

    @Test
    fun overdue_within_grace_stays_armed() {
        val plan = PushChannelKeeperPolicy.sweep(
            nextTriggerAtElapsedMs = 9_500L,
            nowElapsedRealtimeMs = 10_000L,
            graceMs = 1_000L,
        )
        assertEquals(PushHeartbeatAlarmState.Armed, plan.alarmState)
        assertFalse(plan.shouldRearmAlarm)
    }

    @Test
    fun deadline_exactly_at_grace_boundary_stays_armed() {
        val plan = PushChannelKeeperPolicy.sweep(
            nextTriggerAtElapsedMs = 9_000L,
            nowElapsedRealtimeMs = 10_000L,
            graceMs = 1_000L,
        )
        assertEquals(PushHeartbeatAlarmState.Armed, plan.alarmState)
        assertFalse(plan.shouldRearmAlarm)
    }

    @Test
    fun overdue_past_grace_is_stale_and_rearms() {
        val plan = PushChannelKeeperPolicy.sweep(
            nextTriggerAtElapsedMs = 8_000L,
            nowElapsedRealtimeMs = 10_000L,
            graceMs = 1_000L,
        )
        assertEquals(PushHeartbeatAlarmState.Stale, plan.alarmState)
        assertTrue(plan.shouldRearmAlarm)
    }

    @Test
    fun sweep_and_alarm_state_agree_on_every_quadrant() {
        val quadrants = listOf(
            Triple(0L, 10_000L, PushHeartbeatAlarmState.Unarmed),
            Triple(10_001L, 10_000L, PushHeartbeatAlarmState.Armed),
            Triple(9_000L, 10_000L, PushHeartbeatAlarmState.Armed),
            Triple(8_999L, 10_000L, PushHeartbeatAlarmState.Stale),
        )
        for ((trigger, now, expected) in quadrants) {
            val state = PushChannelKeeperPolicy.alarmState(
                nextTriggerAtElapsedMs = trigger,
                nowElapsedRealtimeMs = now,
                graceMs = 1_000L,
            )
            assertEquals(expected, state, "trigger=$trigger now=$now")
            val plan = PushChannelKeeperPolicy.sweep(
                nextTriggerAtElapsedMs = trigger,
                nowElapsedRealtimeMs = now,
                graceMs = 1_000L,
            )
            assertEquals(state, plan.alarmState)
            assertEquals(expected != PushHeartbeatAlarmState.Armed, plan.shouldRearmAlarm)
        }
    }
}
