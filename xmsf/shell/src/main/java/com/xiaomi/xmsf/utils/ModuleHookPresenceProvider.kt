package com.xiaomi.xmsf.utils

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import io.github.magisk317.xposed.logging.CallerGuard
import java.util.concurrent.ConcurrentHashMap

/**
 * Receives module-heartbeats published from inside hooked processes.
 *
 * Installing a module update re-hooks system_server and every process started afterwards, but a
 * long-lived SystemUI keeps the module code it loaded at boot, so "module installed" and
 * "SystemUI status-bar guards active" diverge until SystemUI restarts. The hook side
 * (HookPresencePublisher) publishes a heartbeat from inside the hooked process; HookPresenceStore
 * keeps the newest record and the connection snapshot carries it to the manager UI, which turns a
 * missing or stale record into the "restart SystemUI" affordance.
 *
 * Security model mirrors [ModuleLogProvider]: no permission attribute, because the callers are
 * hooked system processes that cannot hold custom permissions. Every call is checked against
 * [CallerGuard]'s privileged-uid policy (root/system/host uid), which is exactly the uid a hook
 * inside a system process runs under.
 */
class ModuleHookPresenceProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        val host = context ?: return null
        if (method != METHOD_PUBLISH) return null
        if (!CallerGuard.isCallerAllowed(host)) return null
        val process = extras?.getString(EXTRA_PROCESS)?.takeIf { it.isNotBlank() } ?: return null
        HookPresenceStore.record(
            process = process,
            pid = extras.getInt(EXTRA_PID, -1),
            moduleVersion = extras.getString(EXTRA_MODULE_VERSION).orEmpty(),
            gitCommit = extras.getString(EXTRA_GIT_COMMIT).orEmpty(),
        )
        return null
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor? = null

    override fun getType(uri: Uri): String? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int = 0

    companion object {
        const val AUTHORITY = "com.xiaomi.xmsf.module.hook_presence"
        const val METHOD_PUBLISH = "hook_presence.publish"
        const val EXTRA_PROCESS = "process"
        const val EXTRA_PID = "pid"
        const val EXTRA_MODULE_VERSION = "module_version"
        const val EXTRA_GIT_COMMIT = "git_commit"
    }
}

/** One SystemUI-process module heartbeat as last observed by this runtime process. */
data class HookPresenceRecord(
    val process: String,
    val pid: Int,
    val moduleVersion: String,
    val gitCommit: String,
    val seenAtMs: Long,
    val firstSeenAtMs: Long,
)

/**
 * In-memory heartbeat store, read by the runtime connection snapshot and the log-bundle
 * diagnostics. Nothing is persisted: presence is only meaningful against the current boot, and a
 * runtime restart simply waits for the next heartbeat (at most one interval of blip).
 */
object HookPresenceStore {

    const val SYSTEMUI_PROCESS = "com.android.systemui"

    private val records = ConcurrentHashMap<String, HookPresenceRecord>()

    fun record(
        process: String,
        pid: Int,
        moduleVersion: String,
        gitCommit: String,
        nowMs: Long = System.currentTimeMillis(),
    ) {
        records.compute(process) { _, previous ->
            HookPresenceRecord(
                process = process,
                pid = pid,
                moduleVersion = moduleVersion,
                gitCommit = gitCommit,
                seenAtMs = nowMs,
                firstSeenAtMs = previous?.firstSeenAtMs ?: nowMs,
            )
        }
    }

    fun snapshotFor(process: String): HookPresenceRecord? = records[process]

    /** Non-negative age of the newest heartbeat; clock skew cannot produce negatives. */
    fun ageMs(process: String, nowMs: Long = System.currentTimeMillis()): Long? =
        snapshotFor(process)?.let { (nowMs - it.seenAtMs).coerceAtLeast(0L) }

    /** Test seam. */
    internal fun clear() = records.clear()
}
