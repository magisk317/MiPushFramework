package io.github.magisk317.mipush.manager.xmsfdelivery

import android.content.Context
import kotlinx.coroutines.flow.StateFlow

/**
 * Flavor-agnostic entry point for XMSF runtime delivery.
 *
 * github flavor: the full chain — download, sha256 check, same-signature
 * check, PackageInstaller with system confirmation UI, then post-install
 * verification (signature against the installed package, version contract,
 * Binder connectivity).
 *
 * play flavor: guidance only — a deep link to the GitHub release page; the app
 * never handles the APK. Once the user returns, [refresh] re-runs the shared
 * verification chain.
 */
interface XmsfDelivery {

    val status: StateFlow<XmsfStatus>

    /** Re-probe the installation state; also probes connectivity when READY. */
    suspend fun refresh(): XmsfStatus

    /** Whether this flavor can download and install the runtime in-process. */
    val canInstallDirectly: Boolean

    /**
     * Probe the registry for the newest runtime compatible with this host
     * and compare it against the installed one. Pure check: never installs,
     * never mutates the status flow.
     *
     * github: anonymous GitLab package listing plus manifest gating.
     * play: [XmsfLatestCheck.Unsupported] — the play distribution never
     * touches the registry.
     */
    suspend fun checkLatestRuntime(targetManagerVersionCode: Long? = null): XmsfLatestCheck

    /**
     * Install or update the runtime. github: download, verify and install,
     * reporting progress 0..100 through [onProgress]. play: open the release
     * guidance page.
     *
     * @param targetVersionName registry version to install; null installs the
     *   version this build was pinned against. Ignored by the play flavor,
     *   which routes every install through the guidance page.
     *
     * Threading: [onProgress] may be invoked from a background dispatcher
     * (the downloader verifies on [kotlinx.coroutines.Dispatchers.IO]); hop to
     * the main dispatcher before touching UI state.
     *
     * @param onHandoffTerminal invoked at most once, on an arbitrary thread,
     *   when a handed-off install is later reported by a cooperative third-
     *   party installer (see [HandoffTerminal]). Non-cooperative installers
     *   never call it, so callers that also poll [probeInstalledVersionName]
     *   stay correct either way.
     */
    suspend fun ensureInstalled(
        targetVersionName: String? = null,
        onProgress: (Int) -> Unit = {},
        onWaitingForSystemConfirmation: () -> Unit = {},
        targetManagerVersionCode: Long? = null,
        onHandoffTerminal: (HandoffTerminal) -> Unit = {},
    ): XmsfInstallResult

    /**
     * Fresh PackageManager read of the installed runtime's versionName, or
     * null when none is installed. Unlike [status] this never answers from a
     * cached snapshot, which is what makes it safe to poll while a
     * third-party installer applies a handoff. Call off the main thread.
     */
    fun probeInstalledVersionName(): String?

    /** Open the manual guidance page (release listing) in the browser. */
    fun openGuidance(context: Context)
}
