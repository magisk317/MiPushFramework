package io.github.magisk317.mipush.service.runtime

import android.content.Context
import io.github.magisk317.mipush.app.di.prepareForceRegistrationAdmission
import io.github.magisk317.mipush.common.utils.Utils
import io.github.magisk317.mipush.common.utils.logI
import io.github.magisk317.mipush.common.utils.logW
import io.github.magisk317.mipush.platform.support.PermissionUtils
import io.github.magisk317.mipush.push.bridge.PushShellBridgeHolder
import io.github.magisk317.mipush.push.pipeline.LogoutFenceStore
import io.github.magisk317.mipush.runtime.android.PackageRegistrationGuard
import io.github.magisk317.mipush.runtime.core.registration.RegistrationPolicyDecision
import io.github.magisk317.mipush.runtime.core.registration.RegistrationPolicyGate
import io.github.magisk317.mipush.runtime.store.db.EventDb
import io.github.magisk317.mipush.runtime.store.event.type.RegistrationType
import io.github.magisk317.mipush.runtime.store.kmp.EventRowResultType
import io.github.magisk317.mipush.utils.RegistrationHelper
import io.github.magisk317.xposed.logging.MagiskOtel
import java.util.concurrent.Executors
import kotlinx.coroutines.runBlocking

/**
 * Repairs a server-side dead registration from the runtime side. The Xiaomi push gateway answers
 * every later push for such an application with a RegIdExpired error notification and the target
 * silently receives nothing (silent push death). The only recoveries that existed before were the
 * target's own SDK re-initializing when it happened to be alive at the moment the error landed,
 * and the manual Manager repair; a background-only application stayed dead forever. Observed on a
 * replaced device: one application was rejected like this on every push for seven straight days.
 *
 * When an expired error arrives, this coordinator re-runs the manual force-register handshake
 * (root pull-up plus the RegIdExpired injection, the same pieces the Manager gateway composes)
 * behind a durable per-package attempt budget, so a failure the device cannot fix (revoked appId,
 * deleted cloud application) can never turn into a retry storm. A confirmed server registration
 * result clears the budget; the manual Manager repair stays available at any time.
 */
object RegistrationExpiredAutoRecovery {

    /** Allowed dispatches per rolling [ATTEMPT_WINDOW_MS] for one package. */
    const val MAX_ATTEMPTS = 5
    const val ATTEMPT_WINDOW_MS = 24 * 60 * 60 * 1000L

    /**
     * Backoff ladder between successive dispatches for one package, indexed by the number of
     * attempts already spent: immediate first try, then 1, 5, 10 and 30 minutes. A failed
     * pull-up re-launches the application into the user's face, so retries widen instead of
     * hammering; sparse event-driven pushes pace themselves and never feel the ladder. Requests
     * inside the current ladder rung only observe, they do not spend budget.
     */
    internal val RETRY_LADDER_MS = longArrayOf(0L, 60_000L, 5 * 60_000L, 10 * 60_000L, 30 * 60_000L)

    /** Required distance from the previous dispatch before the next attempt may run. */
    internal fun dispatchIntervalMs(spentAttempts: Int): Long =
        RETRY_LADDER_MS.getOrElse(spentAttempts) { RETRY_LADDER_MS.last() }

    private const val PREFS = "mipush_auto_re_register"
    private const val ATTEMPTS_PREFIX = "attempts:"
    private const val WINDOW_PREFIX = "window_start:"
    private const val LAST_PREFIX = "last_dispatch:"
    private const val EXHAUSTED_PREFIX = "exhausted_reported:"

    /** Root pull-up commands block for seconds; never run them on the transport thread. */
    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "MipushAutoReRegister").apply { isDaemon = true }
    }

    internal enum class RecoveryDecision { Dispatch, PolicySkipped, Fenced, Throttled, BudgetExhausted }

    internal data class Budget(val attempts: Int, val windowStartMs: Long, val lastDispatchMs: Long)

    /** Pure decision core; persisted state and side effects stay at the call site. */
    internal fun decide(
        budget: Budget?,
        policyAllowsRegistration: Boolean,
        logoutFenced: Boolean,
        nowMs: Long,
    ): RecoveryDecision = when {
        !policyAllowsRegistration -> RecoveryDecision.PolicySkipped
        logoutFenced -> RecoveryDecision.Fenced
        budget == null -> RecoveryDecision.Dispatch
        nowMs - budget.windowStartMs >= ATTEMPT_WINDOW_MS -> RecoveryDecision.Dispatch
        budget.attempts >= MAX_ATTEMPTS -> RecoveryDecision.BudgetExhausted
        nowMs - budget.lastDispatchMs < dispatchIntervalMs(budget.attempts) -> RecoveryDecision.Throttled
        else -> RecoveryDecision.Dispatch
    }

    /** Rolls the window when it elapsed, otherwise counts the new attempt inside it. */
    internal fun nextBudget(budget: Budget?, nowMs: Long): Budget {
        val insideWindow = budget?.takeIf { nowMs - it.windowStartMs < ATTEMPT_WINDOW_MS }
        return Budget(
            attempts = (insideWindow?.attempts ?: 0) + 1,
            windowStartMs = insideWindow?.windowStartMs ?: nowMs,
            lastDispatchMs = nowMs,
        )
    }

    @JvmStatic
    fun onRegIdExpired(context: Context, packageName: String?) {
        val pkg = packageName?.takeIf { it.isNotBlank() && it != context.packageName } ?: return
        val userId = runCatching { Utils.requireValidUserId(Utils.myUserId()) }.getOrNull() ?: return
        val row = runCatching {
            PushShellBridgeHolder.registration().registeredApplication(pkg, userId)
        }.getOrNull()
        val policyAllows = row != null &&
            RegistrationPolicyGate.decide(row.type, row.blocked) == RegistrationPolicyDecision.Allow
        val fenced = runCatching { LogoutFenceStore.isFenced(context, pkg) }.getOrDefault(false)
        val prefs = runCatching {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        }.getOrNull()
        val now = System.currentTimeMillis()
        val pending = synchronized(this) {
            val budget = readBudget(prefs, pkg)
            val decision = decide(budget, policyAllows, fenced, now)
            when (decision) {
                RecoveryDecision.Dispatch -> {
                    val next = nextBudget(budget, now)
                    persistBudget(prefs, pkg, next)
                    next
                }
                else -> {
                    reportDecision(decision, prefs, pkg, budget)
                    null
                }
            }
        } ?: return
        executor.execute { attemptForceRegister(context, pkg, pending.attempts) }
    }

    /** A live server-side registration makes the whole budget history moot. */
    @JvmStatic
    fun onRegistrationSuccess(context: Context, packageName: String?) {
        val pkg = packageName?.takeIf { it.isNotBlank() } ?: return
        val cleared = runCatching {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .remove(ATTEMPTS_PREFIX + pkg)
                .remove(WINDOW_PREFIX + pkg)
                .remove(LAST_PREFIX + pkg)
                .remove(EXHAUSTED_PREFIX + pkg)
                .commit()
        }.getOrDefault(false)
        if (cleared) {
            logI("auto re-register budget cleared for $pkg after a successful server registration")
        }
        MagiskOtel.event(
            name = "push.register",
            attributes = mapOf(
                "result" to "ok",
                "duration_ms" to "0",
                "process" to "xmsf",
                "stage" to "auto_expired_recovery",
                "reason" to "budget_reset_on_success",
                "target_package" to pkg,
            ),
            statusOk = true,
        )
    }

    private fun reportDecision(
        decision: RecoveryDecision,
        prefs: android.content.SharedPreferences?,
        pkg: String,
        budget: Budget?,
    ) {
        when (decision) {
            RecoveryDecision.PolicySkipped -> logI(
                "auto re-register skipped for $pkg: registration policy does not allow it",
            )

            RecoveryDecision.Fenced -> logI("auto re-register skipped for $pkg: logout fence is up")

            RecoveryDecision.Throttled -> logI(
                "auto re-register throttled for $pkg (inside the backoff ladder rung; " +
                    "attempts=${budget?.attempts ?: 0}/$MAX_ATTEMPTS)",
            )

            RecoveryDecision.BudgetExhausted -> reportExhaustedOnce(
                prefs,
                pkg,
                budget?.windowStartMs ?: System.currentTimeMillis(),
            )

            RecoveryDecision.Dispatch -> Unit
        }
    }

    private fun attemptForceRegister(context: Context, packageName: String, attempt: Int) {
        val userId = runCatching { Utils.requireValidUserId(Utils.myUserId()) }.getOrNull() ?: return
        val dispatched = PackageRegistrationGuard.withPackage(packageName, userId) {
            if (!flushAppAbsent(context, packageName)) {
                recordStage(
                    packageName,
                    "auto_re_register_app_absent_pending",
                    EventRowResultType.DENY_DISABLED,
                    attempt,
                )
                false
            } else {
                // Same admission the manual repair takes (policy Allow only ever reaches this
                // point, so the paired restore would be a no-op here).
                prepareForceRegistrationAdmission(packageName, userId)
                recordStage(packageName, "auto_re_register_relaunch", attempt = attempt)
                pullUpForRegister(context, packageName, attempt)
                var delivered = runCatching { RegistrationHelper.tryForceRegister(packageName) }
                    .getOrDefault(false)
                if (!delivered) {
                    delivered = runCatching { RegistrationHelper.tryForceRegisterFallback(packageName) }
                        .getOrDefault(false)
                }
                delivered
            }
        }
        recordStage(
            packageName,
            if (dispatched) "auto_re_register_dispatched" else "auto_re_register_dispatch_failed",
            if (dispatched) EventRowResultType.OK else EventRowResultType.DENY_DISABLED,
            attempt,
        )
    }

    private fun flushAppAbsent(context: Context, packageName: String): Boolean = runCatching {
        PushShellBridgeHolder.registration().flushAppAbsentBeforeRegister(context, packageName)
    }.getOrDefault(false)

    private fun pullUpForRegister(context: Context, packageName: String, attempt: Int) {
        if (!runCatching { PermissionUtils.hasRootAccess() }.getOrDefault(false)) {
            // Without root the process pull-up is subject to background-launch policy and is
            // likely to be dropped silently; a live target process can still recover from the
            // injected RegIdExpired message alone.
            recordStage(
                packageName,
                "auto_re_register_root_unavailable",
                EventRowResultType.DENY_DISABLED,
                attempt,
            )
            return
        }
        val launched = runCatching {
            RegistrationHelper.rootLaunchForForceRegister(context, packageName)
        }.getOrDefault(false)
        recordStage(
            packageName,
            if (launched) "auto_re_register_root_launch_succeeded" else "auto_re_register_root_launch_failed",
            if (launched) EventRowResultType.OK else EventRowResultType.DENY_DISABLED,
            attempt,
        )
        if (!launched) {
            runCatching { RegistrationHelper.launchAppForForceRegister(context, packageName) }
                .onFailure { logW("auto re-register pull-up failed for $packageName: ${it.localizedMessage}") }
        }
    }

    private fun reportExhaustedOnce(
        prefs: android.content.SharedPreferences?,
        pkg: String,
        windowStartMs: Long,
    ) {
        val alreadyReported = runCatching {
            prefs?.getLong(EXHAUSTED_PREFIX + pkg, -1L) == windowStartMs
        }.getOrDefault(false)
        if (alreadyReported) return
        runCatching { prefs?.edit()?.putLong(EXHAUSTED_PREFIX + pkg, windowStartMs)?.commit() }
            .onFailure { logW("persist exhausted marker failed for $pkg: ${it.localizedMessage}") }
        logW(
            "auto re-register budget exhausted for $pkg after $MAX_ATTEMPTS attempts in this " +
                "window; push stays dropped upstream until a manual repair or a fresh " +
                "registration succeeds",
        )
        recordStage(pkg, "auto_re_register_budget_exhausted", EventRowResultType.DENY_DISABLED)
    }

    private fun recordStage(
        packageName: String,
        info: String,
        result: Int = EventRowResultType.OK,
        attempt: Int = 0,
    ) {
        runCatching {
            runBlocking {
                EventDb.insertEventAsync(result, RegistrationType(info, packageName, null))
            }
        }.onFailure { logW("record stage event failed for $packageName: ${it.localizedMessage}") }
        val attributes = buildMap {
            put("result", if (result == EventRowResultType.OK) "ok" else "skip")
            put("duration_ms", "0")
            put("process", "xmsf")
            put("stage", "auto_expired_recovery")
            put("reason", info)
            put("target_package", packageName)
            if (attempt > 0) put("attempt", attempt.toString())
        }
        MagiskOtel.event(
            name = "push.register",
            attributes = attributes,
            statusOk = result == EventRowResultType.OK,
        )
    }

    private fun readBudget(prefs: android.content.SharedPreferences?, pkg: String): Budget? {
        if (prefs == null) return null
        val attempts = runCatching { prefs.getInt(ATTEMPTS_PREFIX + pkg, -1) }.getOrDefault(-1)
        if (attempts < 0) return null
        val windowStart = runCatching { prefs.getLong(WINDOW_PREFIX + pkg, 0L) }.getOrDefault(0L)
        val lastDispatch = runCatching { prefs.getLong(LAST_PREFIX + pkg, 0L) }.getOrDefault(0L)
        return Budget(attempts = attempts, windowStartMs = windowStart, lastDispatchMs = lastDispatch)
    }

    private fun persistBudget(
        prefs: android.content.SharedPreferences?,
        pkg: String,
        budget: Budget,
    ) {
        runCatching {
            prefs?.edit()
                ?.putInt(ATTEMPTS_PREFIX + pkg, budget.attempts)
                ?.putLong(WINDOW_PREFIX + pkg, budget.windowStartMs)
                ?.putLong(LAST_PREFIX + pkg, budget.lastDispatchMs)
                ?.commit()
        }.onFailure { logW("persist budget failed for $pkg: ${it.localizedMessage}") }
    }
}
