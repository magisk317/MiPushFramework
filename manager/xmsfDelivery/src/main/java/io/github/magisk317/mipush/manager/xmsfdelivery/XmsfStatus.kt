package io.github.magisk317.mipush.manager.xmsfdelivery

/** Coarse installation state of the XMSF push runtime package. */
enum class XmsfRuntimeState {
    /** com.xiaomi.xmsf is not installed. */
    NOT_INSTALLED,

    /** Installed, but the version predates the pinned runtime version. */
    UPDATE_AVAILABLE,

    /** Installed, but signed by a certificate other than the host's. */
    SIGNATURE_MISMATCH,

    /** Installed at the pinned version and signed by the host certificate. */
    READY,
}

/** Result of probing the manager to runtime Binder link. */
enum class XmsfConnectivity {
    UNKNOWN,
    CONNECTED,
    RUNTIME_MISSING,
    PERMISSION_DENIED,
    TIMED_OUT,
    INCOMPATIBLE,
    FAILED,
}

/** Outcome of an [XmsfDelivery.ensureInstalled] attempt. */
sealed interface XmsfInstallResult {
    /**
     * The runtime is installed at the pinned version and verified.
     *
     * [note] carries a diagnostic the caller should surface -- today a runtime
     * built from a different commit than the manager, which the version gate
     * cannot see and which only matters when someone reports a problem later.
     */
    data class Installed(val note: String? = null) : XmsfInstallResult

    /** Play flavor: the user was sent to the release page; verification pends. */
    data object GuidanceOpened : XmsfInstallResult

    /**
     * The APK was handed to a third-party installer that holds root/Shizuku.
     *
     * This is the preferred outcome, not a failure: the installer commits the
     * install under its own identity, so the vendor install guard never sees
     * this app as the source, and `testOnly` builds are accepted. Its result
     * cannot be observed from here, so verification has to wait for the next
     * status probe.
     */
    data class HandedOff(
        val installerPackage: String,
        val installerLabel: String,
    ) : XmsfInstallResult

    data class Failed(val message: String) : XmsfInstallResult
}

/**
 * Outcome of an [XmsfDelivery.checkLatestRuntime] probe: a pure check that
 * never installs anything and never mutates the status flow.
 */
sealed interface XmsfLatestCheck {
    /**
     * A compatible runtime newer than the installed one exists in the
     * registry. [latest] is the manifest the caller should target when it
     * decides to update.
     */
    data class Available(val latest: XmsfRuntimeManifest) : XmsfLatestCheck

    /** The installed runtime is already the newest compatible one. */
    data object UpToDate : XmsfLatestCheck

    /** This flavor cannot probe the registry (play: guidance only). */
    data object Unsupported : XmsfLatestCheck

    data class Failed(val message: String) : XmsfLatestCheck
}

/** Snapshot consumed by the settings UI. */
data class XmsfStatus(
    val state: XmsfRuntimeState = XmsfRuntimeState.NOT_INSTALLED,
    val installedVersionName: String? = null,
    val installedVersionCode: Long? = null,
    /** Variant of the installed runtime; null when nothing is installed. */
    val runtimeFlavor: XmsfRuntimeFlavor? = null,
    val expectedVersionName: String? = null,
    val connectivity: XmsfConnectivity = XmsfConnectivity.UNKNOWN,
    val detail: String? = null,
) {
    val isReady: Boolean get() = state == XmsfRuntimeState.READY
}
