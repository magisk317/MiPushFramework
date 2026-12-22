package io.github.magisk317.mipush.manager.connection

/** Liveness classification of the SystemUI-process module heartbeat. */
enum class SystemUiHookLiveness {
    /** The SystemUI process published a heartbeat within the freshness window. */
    LIVE,

    /** A heartbeat exists but is older than the window (unhooked or dead process). */
    STALE,

    /** This boot never saw a SystemUI module heartbeat. */
    NEVER,
}

/** Three missed heartbeat intervals (HookPresencePublisher.HEARTBEAT_INTERVAL_MS). */
const val SYSTEM_UI_HOOK_STALE_MS = 180_000L

/**
 * Classifies the SystemUI module heartbeat last seen by the runtime.
 *
 * [seenAtMs] is wall-clock time from the runtime process; 0 means never. A heartbeat missing
 * since boot is the signature of a module update that never reached the running SystemUI.
 */
fun classifySystemUiHook(
    seenAtMs: Long,
    nowMs: Long,
    staleAfterMs: Long = SYSTEM_UI_HOOK_STALE_MS,
): SystemUiHookLiveness = when {
    seenAtMs <= 0L -> SystemUiHookLiveness.NEVER
    nowMs - seenAtMs > staleAfterMs -> SystemUiHookLiveness.STALE
    else -> SystemUiHookLiveness.LIVE
}

/**
 * True when the heartbeat proves SystemUI runs module code from a different build than
 * [currentGitCommit]: after a module update this is the exact "SystemUI was not restarted" proof.
 */
fun systemUiHookCommitIsStale(heartbeatCommit: String, currentGitCommit: String): Boolean =
    heartbeatCommit.isNotBlank() && currentGitCommit.isNotBlank() && heartbeatCommit != currentGitCommit
