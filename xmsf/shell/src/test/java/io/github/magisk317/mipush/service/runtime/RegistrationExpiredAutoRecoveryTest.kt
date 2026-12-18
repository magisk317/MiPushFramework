package io.github.magisk317.mipush.service.runtime

import io.github.magisk317.mipush.service.runtime.RegistrationExpiredAutoRecovery.ATTEMPT_WINDOW_MS
import io.github.magisk317.mipush.service.runtime.RegistrationExpiredAutoRecovery.Budget
import io.github.magisk317.mipush.service.runtime.RegistrationExpiredAutoRecovery.RecoveryDecision
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class RegistrationExpiredAutoRecoveryTest {

    private val t0 = 1_700_000_000_000L

    private fun decide(
        budget: Budget?,
        policyAllows: Boolean = true,
        fenced: Boolean = false,
        now: Long = t0,
    ) = RegistrationExpiredAutoRecovery.decide(
        budget = budget,
        policyAllowsRegistration = policyAllows,
        logoutFenced = fenced,
        nowMs = now,
    )

    @Test
    fun `a fresh expired error dispatches when the policy allows registration`() {
        assertEquals(RecoveryDecision.Dispatch, decide(null))
    }

    @Test
    fun `policy-skipped and fenced never dispatch and never consume budget`() {
        assertEquals(RecoveryDecision.PolicySkipped, decide(null, policyAllows = false))
        assertEquals(RecoveryDecision.PolicySkipped, decide(Budget(2, t0, t0), policyAllows = false, now = t0 + 30_000))
        assertEquals(RecoveryDecision.Fenced, decide(null, fenced = true))
        assertEquals(RecoveryDecision.Fenced, decide(Budget(1, t0, t0), fenced = true, now = t0 + 10 * 60_000))
    }

    @Test
    fun `the second attempt waits the first ladder rung`() {
        val budget = Budget(attempts = 1, windowStartMs = t0, lastDispatchMs = t0)
        assertEquals(RecoveryDecision.Throttled, decide(budget, now = t0 + 59_000))
        assertEquals(RecoveryDecision.Dispatch, decide(budget, now = t0 + 60_000))
    }

    @Test
    fun `later attempts walk the widening ladder`() {
        val afterTwo = Budget(attempts = 2, windowStartMs = t0, lastDispatchMs = t0)
        assertEquals(RecoveryDecision.Throttled, decide(afterTwo, now = t0 + 5 * 60_000L - 1))
        assertEquals(RecoveryDecision.Dispatch, decide(afterTwo, now = t0 + 5 * 60_000L))
        val afterThree = Budget(attempts = 3, windowStartMs = t0, lastDispatchMs = t0)
        assertEquals(RecoveryDecision.Throttled, decide(afterThree, now = t0 + 10 * 60_000L - 1))
        assertEquals(RecoveryDecision.Dispatch, decide(afterThree, now = t0 + 10 * 60_000L))
        val afterFour = Budget(attempts = 4, windowStartMs = t0, lastDispatchMs = t0)
        assertEquals(RecoveryDecision.Throttled, decide(afterFour, now = t0 + 30 * 60_000L - 1))
        assertEquals(RecoveryDecision.Dispatch, decide(afterFour, now = t0 + 30 * 60_000L))
    }

    @Test
    fun `the budget caps dispatches inside the rolling window`() {
        val spent = Budget(attempts = 5, windowStartMs = t0, lastDispatchMs = t0 + 6 * 60 * 60_000L)
        assertEquals(RecoveryDecision.BudgetExhausted, decide(spent, now = t0 + 7 * 60 * 60_000L))
    }

    @Test
    fun `an elapsed window restarts dispatching even past the cap`() {
        val spent = Budget(attempts = 9, windowStartMs = t0, lastDispatchMs = t0 + 23 * 60 * 60_000L)
        assertEquals(RecoveryDecision.Dispatch, decide(spent, now = t0 + ATTEMPT_WINDOW_MS))
    }

    @Test
    fun `a fresh budget starts a window with one attempt`() {
        val next = RegistrationExpiredAutoRecovery.nextBudget(null, t0)
        assertEquals(Budget(attempts = 1, windowStartMs = t0, lastDispatchMs = t0), next)
    }

    @Test
    fun `attempts inside the window accumulate on the original window start`() {
        val first = Budget(attempts = 2, windowStartMs = t0, lastDispatchMs = t0 + 3_600_000L)
        val next = RegistrationExpiredAutoRecovery.nextBudget(first, t0 + 7_200_000L)
        assertEquals(Budget(attempts = 3, windowStartMs = t0, lastDispatchMs = t0 + 7_200_000L), next)
    }

    @Test
    fun `an elapsed window rolls over with a fresh single attempt`() {
        val stale = Budget(attempts = 5, windowStartMs = t0, lastDispatchMs = t0 + 23 * 60 * 60_000L)
        val next = RegistrationExpiredAutoRecovery.nextBudget(stale, t0 + ATTEMPT_WINDOW_MS)
        assertEquals(
            Budget(attempts = 1, windowStartMs = t0 + ATTEMPT_WINDOW_MS, lastDispatchMs = t0 + ATTEMPT_WINDOW_MS),
            next,
        )
    }
}
