package io.github.magisk317.mipush.feature.main.subpage

import android.content.Context
import io.github.magisk317.mipush.manager.xmsfdelivery.HandoffTerminal
import io.github.magisk317.mipush.manager.xmsfdelivery.XmsfDelivery
import io.github.magisk317.mipush.manager.xmsfdelivery.XmsfInstallResult
import io.github.magisk317.mipush.manager.xmsfdelivery.XmsfLatestCheck
import io.github.magisk317.uikit.update.AppUpdateChecker
import io.github.magisk317.uikit.update.AppUpdateController
import io.github.magisk317.uikit.update.UpdateCheckResult
import io.github.magisk317.uikit.update.UpdateManifest
import io.github.magisk317.uikit.update.UpdateUiState
import io.github.magisk317.mipush.manager.xmsfdelivery.XmsfVersionComparator
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Which update target a [VersionRowHint] belongs to. */
internal enum class UpdateTarget { Manager, Runtime }

/**
 * Transient state of one update target. Rendered inline in the owning version
 * row's value slot on the overview page — no separate hint line. The row keeps
 * showing the installed version whenever this is [Hidden]; any other state
 * answers "is there something newer, and what happened when you tapped".
 */
sealed interface VersionRowHint {
    /** Nothing probed yet: the row shows the plain version. */
    data object Hidden : VersionRowHint

    data object Checking : VersionRowHint

    data object UpToDate : VersionRowHint

    data class Available(val latestVersionName: String) : VersionRowHint

    /** Runtime in-process install progress (0..100); manager updates report through the dialog. */
    data class Updating(val percent: Int) : VersionRowHint

    data object WaitingForSystemConfirmation : VersionRowHint

    data object Installed : VersionRowHint

    /**
     * The APK went to a third-party installer; a confirmation poll of the
     * installed package (see [VersionUpdateCoordinator]) settles it, so the
     * hint persists until the poll or a failure replaces it.
     */
    data class HandedOffTo(val installerLabel: String) : VersionRowHint

    data class Failed(val message: String) : VersionRowHint

    /** This build cannot probe or install the runtime in-process. */
    data object Unsupported : VersionRowHint
}

/** Outcome of a silent both-targets check, consumed by the settings report. */
data class VersionCheckReport(
    val manager: UpdateCheckResult,
    val runtime: XmsfLatestCheck,
)

internal interface PairedOtaJournal {
    data class Pending(
        val managerVersionCode: Long,
        /** Null for a runtime-only pair: the manager leg is not owed. */
        val managerVersionName: String?,
        val runtimeVersionName: String,
    )

    fun read(): Pending?

    /**
     * Record an outstanding transaction. A manager-first pair passes the
     * manifest values it must reach; a runtime-only pair passes the *current*
     * manager version so a cold start reads the manager leg as already landed.
     */
    fun begin(managerVersionCode: Long, managerVersionName: String?, runtimeVersionName: String)
    fun clear()
}

internal class SharedPreferencesPairedOtaJournal(context: Context) : PairedOtaJournal {
    private val preferences = (context.applicationContext ?: context)
        .getSharedPreferences("paired_ota", Context.MODE_PRIVATE)

    override fun read(): PairedOtaJournal.Pending? {
        val managerVersionCode = preferences.getLong(KEY_MANAGER_VERSION_CODE, 0L)
        val managerVersionName = preferences
            .getString(KEY_MANAGER_VERSION_NAME, null)
            ?.takeIf(String::isNotBlank)
        val runtimeVersionName = preferences.getString(KEY_RUNTIME_VERSION_NAME, null)
        return if (managerVersionCode > 0L && !runtimeVersionName.isNullOrBlank()) {
            PairedOtaJournal.Pending(managerVersionCode, managerVersionName, runtimeVersionName)
        } else {
            null
        }
    }

    override fun begin(
        managerVersionCode: Long,
        managerVersionName: String?,
        runtimeVersionName: String,
    ) {
        preferences.edit()
            .putLong(KEY_MANAGER_VERSION_CODE, managerVersionCode)
            .putString(KEY_MANAGER_VERSION_NAME, managerVersionName)
            .putString(KEY_RUNTIME_VERSION_NAME, runtimeVersionName)
            .commit()
    }

    override fun clear() {
        preferences.edit()
            .remove(KEY_MANAGER_VERSION_CODE)
            .remove(KEY_MANAGER_VERSION_NAME)
            .remove(KEY_RUNTIME_VERSION_NAME)
            .commit()
    }

    private companion object {
        const val KEY_MANAGER_VERSION_CODE = "manager_version_code"
        const val KEY_MANAGER_VERSION_NAME = "manager_version_name"
        const val KEY_RUNTIME_VERSION_NAME = "runtime_version_name"
    }
}

internal interface VersionUpdateChecker {
    suspend fun check(skippedVersionCode: Int = 0): UpdateCheckResult
    fun currentVersionCode(): Int
}

internal interface VersionUpdateController {
    val state: kotlinx.coroutines.flow.StateFlow<io.github.magisk317.uikit.update.UpdateUiState>
    fun adoptAvailable(result: UpdateCheckResult.Available)
    fun check(userInitiated: Boolean = false)
    fun download()
    fun install(context: Context)
    fun retry()
}

internal class AppUpdateControllerAdapter(
    private val delegate: AppUpdateController,
) : VersionUpdateController {
    override val state = delegate.state
    override fun adoptAvailable(result: UpdateCheckResult.Available) = delegate.adoptAvailable(result)
    override fun check(userInitiated: Boolean) = delegate.check(userInitiated)
    override fun download() = delegate.download()
    override fun install(context: Context) = delegate.install(context)
    override fun retry() = delegate.retry()
}

internal class AppUpdateCheckerAdapter(
    private val delegate: AppUpdateChecker,
) : VersionUpdateChecker {
    override suspend fun check(skippedVersionCode: Int): UpdateCheckResult =
        delegate.check(skippedVersionCode)

    override fun currentVersionCode(): Int = delegate.currentVersionCode()
}

/**
 * Single coordinator for the two update targets this app has: itself (through
 * the dialog-driven [AppUpdateController]) and the XMSF runtime (in-process
 * through [XmsfDelivery]).
 *
 * Checks are silent — [AppUpdateChecker] is queried directly instead of going
 * through the controller, so probing never opens a dialog or mutates the
 * controller's state machine. Both targets are probed in parallel and each
 * reports through its own [VersionRowHint] flow, which is what makes the
 * inline row states and the settings two-line snackbar possible.
 *
 * Hint writes go through [setHint], which auto-clears the terminal no-op
 * states (up to date, failed, unsupported) after a short dwell so the version
 * rows keep showing the installed version again; progress and actionable
 * states (checking, updating, update available) persist until replaced.
 *
 * CI installation is sequential and manager-first: the manager APK owns the
 * process and must be replaced before a runtime whose manifest requires the
 * target manager can be installed. The journal resumes the runtime step after
 * the manager process restarts.
 *
 * Every CI transaction is journaled before anything is launched -- including
 * a runtime-only pair -- and the runtime leg mirrors the manager leg's
 * lifecycle: a handoff to a third-party installer is followed by a
 * confirmation poll of the installed package, and a landed runtime ends with
 * [restartManager] killing this process (wiring schedules the relaunch), so
 * the pairing with the new runtime is always re-established from a cold
 * start. That restart is the runtime-leg twin of what replacing the manager
 * APK already does to this process on its own.
 *
 * One [Mutex] serializes checks and updates, so tapping both version rows —
 * or tapping again mid-flight — queues behind the running flow instead of
 * racing it.
 */
internal class VersionUpdateCoordinator(
    private val checker: VersionUpdateChecker,
    private val controller: VersionUpdateController,
    private val pairedOtaJournal: PairedOtaJournal,
    private val deliveryProvider: () -> XmsfDelivery,
    /**
     * Kills this process after scheduling a relaunch, called once a runtime
     * install lands; the ritual itself belongs to the wiring (ManagerSelfRestart),
     * so tests observe the intent without dying.
     */
    private val restartManager: () -> Unit = {},
    private val confirmationScope: CoroutineScope =
        CoroutineScope(SupervisorJob() + Dispatchers.Default),
    private val confirmationPollMs: Long = CONFIRMATION_POLL_MS,
    private val confirmationTimeoutMs: Long = CONFIRMATION_TIMEOUT_MS,
) {

    private val mutex = Mutex()

    private val _managerHint = MutableStateFlow<VersionRowHint>(VersionRowHint.Hidden)
    val managerHint: StateFlow<VersionRowHint> = _managerHint.asStateFlow()

    private val _runtimeHint = MutableStateFlow<VersionRowHint>(VersionRowHint.Hidden)
    val runtimeHint: StateFlow<VersionRowHint> = _runtimeHint.asStateFlow()

    private val _pairedVisible = MutableStateFlow(false)
    val pairedVisible: StateFlow<Boolean> = _pairedVisible.asStateFlow()

    private val _pairedStarted = MutableStateFlow(false)
    val pairedStarted: StateFlow<Boolean> = _pairedStarted.asStateFlow()

    private val _managerCompleted = MutableStateFlow(false)
    val managerCompleted: StateFlow<Boolean> = _managerCompleted.asStateFlow()

    private val _managerInstallStarted = MutableStateFlow(false)
    val managerInstallStarted: StateFlow<Boolean> = _managerInstallStarted.asStateFlow()

    /**
     * Pair-consistency warning for the dialog currently open (see
     * [pairedRuntimeReason]): non-null right before the user starts a
     * voluntary CI-track transaction whose manager and runtime legs disagree.
     * Advisory only — starting is never blocked by it.
     */
    private val _pairedMismatch = MutableStateFlow<String?>(null)
    val pairedMismatch: StateFlow<String?> = _pairedMismatch.asStateFlow()

    private var latestReport: VersionCheckReport? = null

    // Auto-clear timers for the terminal no-op states; writes come from both the
    // mutex-guarded check flow and the downloader's Dispatchers.IO callbacks.
    private val autoClearScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val autoClearJobs = HashMap<UpdateTarget, Job>()

    // One confirmation poll at a time; it runs on [confirmationScope] so the
    // install mutex is never held across the wait for a third-party installer.
    @Volatile
    private var runtimeConfirmationJob: Job? = null

    private fun setHint(target: UpdateTarget, hint: VersionRowHint) {
        synchronized(autoClearJobs) { autoClearJobs.remove(target)?.cancel() }
        val flow = when (target) {
            UpdateTarget.Manager -> _managerHint
            UpdateTarget.Runtime -> _runtimeHint
        }
        flow.value = hint
        val dwellMillis = when (hint) {
            is VersionRowHint.UpToDate, is VersionRowHint.Unsupported -> 3_000L
            is VersionRowHint.Failed -> 6_000L
            // Handed-off and system-confirmation states persist: the pending
            // outcome (poll, retry or restart) replaces them. Auto-clearing
            // them would drop the paired row back to "Waiting" with nothing
            // left to act on.
            else -> 0L
        }
        if (dwellMillis > 0L) {
            val job = autoClearScope.launch {
                delay(dwellMillis)
                synchronized(autoClearJobs) { autoClearJobs.remove(target) }
                flow.value = VersionRowHint.Hidden
            }
            synchronized(autoClearJobs) { autoClearJobs[target] = job }
        }
    }

    /** Whether this flavor can install the runtime in-process (github only). */
    val canUpdateRuntimeInApp: Boolean get() = deliveryProvider().canInstallDirectly

    /** Check both CI targets and expose one confirmation surface without installing yet. */
    suspend fun checkAndShowPaired(): VersionCheckReport? = mutex.withLock {
        val report = checkBothLocked()
        preparePaired(report)
        report.takeIf { hasPairedUpdate(it) }
    }

    /** Start the already checked pair from the single CI OTA dialog. */
    suspend fun startPairedUpdate() = mutex.withLock {
        val pending = pairedOtaJournal.read()
        if (pending != null && checker.currentVersionCode().toLong() < pending.managerVersionCode) {
            if (controller.state.value is UpdateUiState.Available) {
                _pairedVisible.value = true
                _pairedStarted.value = true
                controller.download()
            }
            return@withLock
        }
        val report = latestReport ?: checkBothLocked().also(::preparePaired)
        if (!hasPairedUpdate(report)) return@withLock
        _pairedVisible.value = true
        _pairedStarted.value = true
        val manager = report.manager as? UpdateCheckResult.Available
        val runtime = report.runtime as? XmsfLatestCheck.Available
        if (manager != null) {
            // Manager-first transaction: the journal carries both legs and the
            // cold-start resume picks up the runtime after the new manager lands.
            if (runtime != null) {
                pairedOtaJournal.begin(
                    manager.manifest.versionCode.toLong(),
                    manager.manifest.versionName,
                    runtime.latest.versionName,
                )
            }
            controller.download()
        } else {
            // Runtime-only transaction: journal the debt up front too, so the
            // confirmation poll, the dialog retry and the cold-start resume
            // all see the same outstanding target. The current manager version
            // marks the manager leg as already landed.
            if (runtime != null) {
                pairedOtaJournal.begin(
                    checker.currentVersionCode().toLong(),
                    null,
                    runtime.latest.versionName,
                )
            }
            _managerCompleted.value = true
            updateRuntime(report.runtime)
        }
    }

    /** Called by the paired dialog once the manager APK is downloaded and ready. */
    fun installManager(context: Context) {
        if (_managerInstallStarted.value) return
        _managerInstallStarted.value = true
        setHint(UpdateTarget.Manager, VersionRowHint.Updating(100))
        controller.install(context)
    }

    fun retryManager() {
        _managerInstallStarted.value = false
        controller.retry()
    }

    /** Retry the runtime leg after the system installer or download reports failure. */
    suspend fun retryRuntime() = mutex.withLock {
        val pending = pairedOtaJournal.read() ?: return@withLock
        _pairedVisible.value = true
        _pairedStarted.value = true
        _managerCompleted.value = checker.currentVersionCode().toLong() >= pending.managerVersionCode
        if (!_managerCompleted.value) return@withLock
        resumePendingRuntime()
    }

    /** A return from the system installer with the old manager still present means retry is valid. */
    fun onHostResumed() {
        val pending = pairedOtaJournal.read()
        val targetCode = (latestReport?.manager as? UpdateCheckResult.Available)?.manifest?.versionCode
            ?: pending?.managerVersionCode?.toInt()
            ?: return
        if (checker.currentVersionCode() < targetCode && controller.state.value is UpdateUiState.ReadyToInstall) {
            _managerInstallStarted.value = false
            val targetName = (latestReport?.manager as? UpdateCheckResult.Available)?.manifest?.versionName
                ?: pending?.managerVersionName.orEmpty()
            setHint(UpdateTarget.Manager, VersionRowHint.Available(targetName))
        }
    }

    val canRetryPairedRuntime: Boolean
        get() = _managerCompleted.value && pairedOtaJournal.read() != null

    fun dismissPaired() {
        if (_pairedStarted.value && !managerCompleted.value && pairedOtaJournal.read() != null) return
        _pairedVisible.value = false
        _pairedMismatch.value = null
        if (_managerHint.value is VersionRowHint.Installed) _managerHint.value = VersionRowHint.Hidden
        if (_runtimeHint.value is VersionRowHint.Installed) _runtimeHint.value = VersionRowHint.Hidden
    }

    private fun preparePaired(report: VersionCheckReport) {
        latestReport = report
        if (!hasPairedUpdate(report)) {
            _pairedVisible.value = false
            _pairedMismatch.value = null
            return
        }
        // The dialog re-reads consistency on every open, keyed off the CI
        // track rather than force (2027-01-02): a voluntary offer that
        // disagrees with its runtime leg says so inside the dialog instead of
        // hiding the fact or blocking the choice. The advisory is computed
        // only alongside a dialog this call can show, so it never lingers
        // from a probe that found nothing to offer.
        _pairedMismatch.value = (report.manager as? UpdateCheckResult.Available)
            ?.let { pairedRuntimeReason(it.manifest, report.runtime) }
        _managerInstallStarted.value = false
        _managerCompleted.value = report.manager !is UpdateCheckResult.Available
        _pairedStarted.value = false
        _pairedVisible.value = true
        (report.manager as? UpdateCheckResult.Available)?.let { controller.adoptAvailable(it) }
    }

    private fun hasPairedUpdate(report: VersionCheckReport): Boolean =
        report.manager is UpdateCheckResult.Available || report.runtime is XmsfLatestCheck.Available

    /**
     * Silent check of both targets. Never installs and never opens a dialog;
     * the per-row hints are refreshed as a side effect.
     */
    suspend fun checkBoth(): VersionCheckReport = mutex.withLock {
        checkBothLocked()
    }

    /**
     * Version-row tap handlers are per-target: the manager row checks and
     * updates only the manager, the runtime row only the runtime. The
     * both-targets flow below stays for the settings entry, which reports and
     * installs in the fixed runtime-first order.
     */
    suspend fun checkAndUpdateManager() = mutex.withLock {
        val report = checkBothLocked()
        installLocked(report)
    }

    suspend fun checkAndUpdateRuntime() = mutex.withLock {
        setHint(UpdateTarget.Runtime, VersionRowHint.Checking)
        val runtime = deliveryProvider().checkLatestRuntime()
        setHint(UpdateTarget.Runtime, runtime.toHint())
        updateRuntime(runtime)
    }

    /**
     * Cold-start entry point. CI builds always reach this method through the
     * shared startup policy; non-CI builds retain their existing
     * channel policy. A pending manager-first transaction is resumed before
     * probing a new update — that resume dialog is recovery UX for a started
     * transaction and stays. A transaction whose manager leg already landed
     * only opens the dialog when the runtime step still owes something, so a
     * transaction that merely missed its journal clear never shows a dead
     * dialog.
     *
     * A fresh background probe never opens the dialog by itself (2027-01-02
     * owner decision, paired offers went voluntary): the version-row badges
     * fed by these very hints are the reminder surface, and the dialog opens
     * from a manual [checkAndShowPaired] row tap instead.
     */
    suspend fun checkOnStartup() = mutex.withLock {
        val pending = pairedOtaJournal.read()
        if (pending != null) {
            _managerCompleted.value = checker.currentVersionCode().toLong() >= pending.managerVersionCode
            if (!_managerCompleted.value) {
                // The manager leg is still owed: the dialog is where that
                // debt gets settled, so it opens before the fresh probe.
                _pairedVisible.value = true
                _pairedStarted.value = false
                _managerInstallStarted.value = false
                val manager = checker.check()
                setHint(UpdateTarget.Manager, manager.toHint())
                if (manager is UpdateCheckResult.Available) {
                    setHint(UpdateTarget.Runtime, VersionRowHint.Available(pending.runtimeVersionName))
                    preparePaired(VersionCheckReport(manager, XmsfLatestCheck.UpToDate))
                }
                if (manager !is UpdateCheckResult.Available) {
                    _managerHint.value = when (manager) {
                        is UpdateCheckResult.Failed -> VersionRowHint.Failed(manager.reason)
                        is UpdateCheckResult.UpToDate -> VersionRowHint.Failed(
                            "paired manager target ${pending.managerVersionName} is not installed",
                        )
                        is UpdateCheckResult.Available -> error("unreachable")
                    }
                }
                return@withLock
            }
            _pairedStarted.value = true
            _managerInstallStarted.value = false
            _managerHint.value = VersionRowHint.Installed
            _pairedVisible.value = resumePendingRuntime()
            return@withLock
        }
        // Silent: refresh the row hints (an Available hint is what lights the
        // row badge) without opening anything and without adopting the offer
        // into the controller — a later manual check re-probes and adopts.
        checkBothLocked()
        _pairedMismatch.value = null
    }

    /**
     * Settings entry for the legacy release path. CI/debug uses the paired
     * dialog and its manager-first transaction instead.
     */
    suspend fun checkAndUpdate() {
        mutex.withLock {
            val report = checkBothLocked()
            installLocked(report)
        }
    }

    /**
     * Install what a previous silent check ([checkBoth]) found, in the same
     * existing release controller and runtime delivery behavior.
     */
    suspend fun installAvailable(report: VersionCheckReport) = mutex.withLock {
        installLocked(report)
    }

    private suspend fun installLocked(report: VersionCheckReport) {
        val manager = report.manager as? UpdateCheckResult.Available
        val currentManagerVersionCode = manager?.currentVersionCode?.toLong()
        val runtime = report.runtime
        if (manager != null) {
            pairedRuntimeReason(manager.manifest, runtime)?.let { reason ->
                setHint(UpdateTarget.Runtime, VersionRowHint.Failed(reason))
                return
            }
        }
        if (manager != null &&
            runtime !is XmsfLatestCheck.Available &&
            runtime !is XmsfLatestCheck.UpToDate
        ) {
            return
        }
        if (manager != null && runtime is XmsfLatestCheck.Available &&
            currentManagerVersionCode != null &&
            runtime.latest.minManagerVersionCode > currentManagerVersionCode
        ) {
            pairedOtaJournal.begin(
                manager.manifest.versionCode.toLong(),
                manager.manifest.versionName,
                runtime.latest.versionName,
            )
            updateManager(report.manager)
            return
        }
        val runtimeResult = updateRuntime(
            runtime = runtime,
            targetManagerVersionCode = currentManagerVersionCode,
        )
        if (runtime is XmsfLatestCheck.Available &&
            runtimeResult !is XmsfInstallResult.Installed
        ) {
            return
        }
        updateManager(report.manager)
    }

    private suspend fun checkBothLocked(): VersionCheckReport {
        setHint(UpdateTarget.Manager, VersionRowHint.Checking)
        setHint(UpdateTarget.Runtime, VersionRowHint.Checking)
        return coroutineScope {
            val manager = checker.check()
            val targetManagerVersionCode =
                (manager as? UpdateCheckResult.Available)?.manifest?.versionCode?.toLong()
            val runtime = async {
                deliveryProvider().checkLatestRuntime(targetManagerVersionCode)
            }.await()
            setHint(UpdateTarget.Manager, manager.toHint())
            setHint(UpdateTarget.Runtime, runtime.toHint())
            VersionCheckReport(manager = manager, runtime = runtime).also { latestReport = it }
        }
    }

    private suspend fun updateRuntime(
        runtime: XmsfLatestCheck,
        targetManagerVersionCode: Long? = null,
    ): XmsfInstallResult? {
        val available = runtime as? XmsfLatestCheck.Available ?: return null
        // One terminal per attempt: a cooperative installer completes it from
        // the relay activity; a silent one leaves it pending and only the
        // polling below ever decides.
        val handoffTerminal = CompletableDeferred<HandoffTerminal>()
        val result = deliveryProvider().ensureInstalled(
            targetVersionName = available.latest.versionName,
            targetManagerVersionCode = targetManagerVersionCode,
            onProgress = { percent ->
            // The downloader reports from Dispatchers.IO; setHint is thread-safe
            // and the UI collects on the main dispatcher.
            setHint(UpdateTarget.Runtime, VersionRowHint.Updating(percent))
            },
            onWaitingForSystemConfirmation = {
                setHint(UpdateTarget.Runtime, VersionRowHint.WaitingForSystemConfirmation)
            },
            onHandoffTerminal = { terminal -> handoffTerminal.complete(terminal) },
        )
        setHint(
            UpdateTarget.Runtime,
            when (result) {
                is XmsfInstallResult.Installed -> if (_pairedStarted.value) {
                    VersionRowHint.Installed
                } else {
                    VersionRowHint.UpToDate
                }
                is XmsfInstallResult.GuidanceOpened -> VersionRowHint.Unsupported
                is XmsfInstallResult.HandedOff ->
                    VersionRowHint.HandedOffTo(result.installerLabel)
                is XmsfInstallResult.Failed -> VersionRowHint.Failed(result.message)
            },
        )
        when (result) {
            is XmsfInstallResult.Installed -> runtimeInstallLanded()
            is XmsfInstallResult.HandedOff -> watchRuntimeConfirmation(
                available.latest.versionName,
                result.installerLabel,
                handoffTerminal,
            )
            else -> Unit
        }
        return result
    }

    /**
     * Finish a journaled transaction whose manager leg has already landed.
     * Returns whether the runtime step still owes the paired dialog: false
     * means the transaction retired and nothing is left to show.
     */
    private suspend fun resumePendingRuntime(): Boolean {
        val pending = pairedOtaJournal.read() ?: return false
        if (checker.currentVersionCode().toLong() < pending.managerVersionCode) {
            return true
        }
        // The journal names the version that was current when the manager leg
        // started. On resume that CI artifact may already be superseded -- the
        // branch-form raw URL 404s once a newer pipeline lands -- or the runtime
        // may even be ahead of it. Re-probe instead of trusting the stale name:
        // a fresh manifest carries the commit that pins the artifact ref, and
        // an UpToDate answer retires the transaction.
        val latest = deliveryProvider().checkLatestRuntime()
        setHint(UpdateTarget.Runtime, latest.toHint())
        if (latest !is XmsfLatestCheck.Available) {
            if (latest is XmsfLatestCheck.UpToDate) {
                pairedOtaJournal.clear()
                return false
            }
            return true
        }
        val handoffTerminal = CompletableDeferred<HandoffTerminal>()
        val result = deliveryProvider().ensureInstalled(
            targetVersionName = latest.latest.versionName,
            onProgress = { percent ->
                setHint(UpdateTarget.Runtime, VersionRowHint.Updating(percent))
            },
            onWaitingForSystemConfirmation = {
                setHint(UpdateTarget.Runtime, VersionRowHint.WaitingForSystemConfirmation)
            },
            onHandoffTerminal = { terminal -> handoffTerminal.complete(terminal) },
        )
        when (result) {
            is XmsfInstallResult.Installed -> {
                pairedOtaJournal.clear()
                setHint(UpdateTarget.Runtime, VersionRowHint.Installed)
                restartManager()
                return false
            }
            is XmsfInstallResult.HandedOff -> {
                setHint(UpdateTarget.Runtime, VersionRowHint.HandedOffTo(result.installerLabel))
                watchRuntimeConfirmation(
                    latest.latest.versionName,
                    result.installerLabel,
                    handoffTerminal,
                )
                return true
            }
            is XmsfInstallResult.GuidanceOpened -> {
                setHint(UpdateTarget.Runtime, VersionRowHint.Unsupported)
                return true
            }
            is XmsfInstallResult.Failed -> {
                setHint(UpdateTarget.Runtime, VersionRowHint.Failed(result.message))
                return true
            }
        }
    }

    /**
     * A paired runtime install landed in-process (root/session path): retire
     * the journal and restart the manager for a cold-start re-pair with the
     * new runtime. Only the paired flow journals anything, so the legacy
     * settings path keeps its in-place behavior.
     */
    private fun runtimeInstallLanded() {
        if (!_pairedStarted.value) return
        pairedOtaJournal.clear()
        restartManager()
    }

    /**
     * A third-party installer owns the commit and its result is only visible
     * to this process if the installer answered the relay (see
     * [HandoffTerminal]), so poll the installed package until it reports
     * [targetVersionName] or the wait times out. Landing retires the journal
     * and restarts the manager; timing out turns the row red so the dialog's
     * retry becomes available.
     *
     * The terminal accelerates both endings but decides neither alone:
     * a Confirmed still waits for the probe to actually see the version (an
     * installer cannot retire the journal or kill this process on its own
     * word), and a Cancelled only ends the wait early after one last probe --
     * installers that misreport cancellation must not hide a landed install.
     * Runs on [confirmationScope]; the install mutex is never held across the
     * wait.
     */
    private fun watchRuntimeConfirmation(
        targetVersionName: String,
        installerLabel: String,
        terminal: CompletableDeferred<HandoffTerminal>,
    ) {
        runtimeConfirmationJob?.cancel()
        runtimeConfirmationJob = confirmationScope.launch {
            confirmRuntimeLanding(targetVersionName, installerLabel, terminal)
        }
    }

    private suspend fun confirmRuntimeLanding(
        targetVersionName: String,
        installerLabel: String,
        terminal: CompletableDeferred<HandoffTerminal>,
    ) {
        suspend fun landed(): Boolean = withContext(Dispatchers.IO) {
            val installed = runCatching {
                deliveryProvider().probeInstalledVersionName()
            }.getOrNull()
            installed != null && !XmsfVersionComparator.isNewer(targetVersionName, installed)
        }
        val deadline = System.currentTimeMillis() + confirmationTimeoutMs
        var isLanded = false
        var failureNote: String? = null
        while (!isLanded && failureNote == null && System.currentTimeMillis() < deadline) {
            delay(confirmationPollMs)
            isLanded = landed()
            if (!isLanded && terminal.isCompleted) {
                when (val value = terminal.await()) {
                    HandoffTerminal.Confirmed -> isLanded = landed()
                    HandoffTerminal.Cancelled -> failureNote =
                        "$installerLabel reported the runtime install was cancelled"
                    is HandoffTerminal.InstallerFailed -> failureNote =
                        "$installerLabel reported runtime install failure (code ${value.code})"
                    HandoffTerminal.Unknown -> Unit
                }
            }
        }
        if (!isLanded && failureNote != null) {
            // Belt over suspenders for a lying cancel: one last read of the
            // package before turning the row red.
            isLanded = landed()
        }
        when {
            isLanded -> {
                setHint(UpdateTarget.Runtime, VersionRowHint.Installed)
                pairedOtaJournal.clear()
                restartManager()
            }
            failureNote != null ->
                setHint(UpdateTarget.Runtime, VersionRowHint.Failed(failureNote))
            else -> setHint(
                UpdateTarget.Runtime,
                VersionRowHint.Failed(
                    "$installerLabel did not confirm runtime $targetVersionName " +
                        "within ${confirmationTimeoutMs / 1000}s",
                ),
            )
        }
    }

    /**
     * Pair-consistency check for the manager leg of a transaction: a build
     * staged on the CI track travels manager+runtime version- and commit-
     * locked, and installing across that lock would pair a new manager with a
     * stale runtime. The gate is the CI track itself rather than
     * [UpdateManifest.force] (2027-01-02, force retired from CI manifests):
     * a staged CI manifest names its branch ([UpdateManifest.branch] is
     * non-empty exactly for CI/testing stagings), while a release-track offer
     * carries an empty branch and is never paired here. The reason surfaces
     * as the dialog's warning (see [pairedMismatch]) and, on the legacy path,
     * is what stops [installLocked] from sending the manager alone against an
     * unusable runtime.
     */
    private fun pairedRuntimeReason(
        manager: UpdateManifest,
        runtime: XmsfLatestCheck,
    ): String? {
        if (manager.branch.isBlank()) return null
        return when (runtime) {
            is XmsfLatestCheck.Available -> {
                val latest = runtime.latest
                when {
                    latest.versionName != manager.versionName ->
                        "runtime version does not match manager version"
                    manager.commit.isNotBlank() &&
                        latest.commit.isNotBlank() &&
                        manager.commit != latest.commit ->
                        "runtime commit does not match manager commit"
                    else -> null
                }
            }
            XmsfLatestCheck.UpToDate -> {
                val installed = deliveryProvider().status.value.installedVersionName
                if (installed != null &&
                    XmsfVersionComparator.isNewer(manager.versionName, installed)
                ) {
                    "installed runtime predates manager version"
                } else {
                    null
                }
            }
            XmsfLatestCheck.Unsupported -> "runtime update is not supported by this build"
            is XmsfLatestCheck.Failed -> runtime.message
        }
    }

    private fun updateManager(manager: UpdateCheckResult) {
        if (manager !is UpdateCheckResult.Available) return
        // The controller owns the dialog/download/install/relaunch chain; a
        // user-initiated re-check here only fires when the silent probe found
        // something the controller did not already know about.
        controller.check(userInitiated = true)
    }

    private fun UpdateCheckResult.toHint(): VersionRowHint = when (this) {
        is UpdateCheckResult.Available -> VersionRowHint.Available(manifest.versionName)
        is UpdateCheckResult.UpToDate -> VersionRowHint.UpToDate
        is UpdateCheckResult.Failed -> VersionRowHint.Failed(reason)
    }

    private fun XmsfLatestCheck.toHint(): VersionRowHint = when (this) {
        is XmsfLatestCheck.Available -> VersionRowHint.Available(latest.versionName)
        is XmsfLatestCheck.UpToDate -> VersionRowHint.UpToDate
        is XmsfLatestCheck.Unsupported -> VersionRowHint.Unsupported
        is XmsfLatestCheck.Failed -> VersionRowHint.Failed(message)
    }

    private companion object {
        const val CONFIRMATION_POLL_MS = 1_000L
        const val CONFIRMATION_TIMEOUT_MS = 120_000L
    }
}
