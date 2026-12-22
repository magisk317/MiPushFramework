package io.github.magisk317.mipush.hook.presence

import android.content.Context
import android.content.pm.ApplicationInfo
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import io.github.magisk317.mipush.common.BuildConfig
import io.github.magisk317.mipush.common.XMSF_PACKAGE_NAME
import io.github.magisk317.xposed.currentApplication
import io.github.magisk317.xposed.logging.XLog
import java.util.Collections

/**
 * Publishes a module-loaded heartbeat from inside a hooked process to the module app.
 *
 * Installing a module update re-hooks system_server and every process started afterwards, but a
 * long-lived SystemUI keeps running with the module code it loaded at boot, so "module updated"
 * and "SystemUI status-bar guards active" diverge until SystemUI restarts. The heartbeat is the
 * liveness proof the manager needs to tell those states apart; the connection snapshot carries
 * the newest record (see ModuleHookPresenceProvider and HookPresenceStore on the module side).
 *
 * The provider call is a synchronous Binder transaction, so it must never run on a hook callback
 * thread: this publisher owns a main-looper timer inside the hooked process and never publishes
 * inline from a hook. A force-stopped module app is skipped so heartbeats cannot start it.
 */
object HookPresencePublisher {

    /** Cadence of the heartbeat; the manager treats three missed beats as stale. */
    const val HEARTBEAT_INTERVAL_MS = 60_000L

    private const val TAG = "HookPresencePublisher"
    private const val AUTHORITY = "com.xiaomi.xmsf.module.hook_presence"
    private const val METHOD_PUBLISH = "hook_presence.publish"
    private const val EXTRA_PROCESS = "process"
    private const val EXTRA_PID = "pid"
    private const val EXTRA_MODULE_VERSION = "module_version"
    private const val EXTRA_GIT_COMMIT = "git_commit"

    private val handler by lazy { Handler(Looper.getMainLooper()) }
    private val startedProcesses = Collections.synchronizedSet(HashSet<String>())

    /** Starts the heartbeat for [processName]; repeated calls for one process are no-ops. */
    fun start(processName: String) {
        if (!startedProcesses.add(processName)) return
        schedule(processName, delayMs = 0L)
    }

    /**
     * Drops the heartbeat timers (hot reload / process teardown). Hot reload re-runs onLoadPackage
     * afterwards, which starts the timer again from the new module code. A host process only ever
     * publishes for itself, so removing callbacks wholesale is safe here.
     */
    fun stop(processName: String) {
        startedProcesses.remove(processName)
        handler.removeCallbacksAndMessages(null)
    }

    private fun schedule(processName: String, delayMs: Long) {
        handler.postDelayed(
            {
                publishOnce(processName)
                if (startedProcesses.contains(processName)) schedule(processName, HEARTBEAT_INTERVAL_MS)
            },
            delayMs,
        )
    }

    private fun publishOnce(processName: String) {
        // The Application may not exist yet right after package load; the next tick retries.
        val context = currentApplication() ?: return
        if (isModuleStopped(context)) return
        runCatching {
            val extras = Bundle().apply {
                putString(EXTRA_PROCESS, processName)
                putInt(EXTRA_PID, Process.myPid())
                putString(EXTRA_MODULE_VERSION, BuildConfig.VERSION_NAME)
                putString(EXTRA_GIT_COMMIT, BuildConfig.GIT_COMMIT)
            }
            context.contentResolver.call(
                Uri.parse("content://$AUTHORITY"),
                METHOD_PUBLISH,
                null,
                extras,
            )
        }.onFailure {
            // A stopped or restarting module app refuses the call; the next tick retries and the
            // heartbeat itself is the liveness proof, so a failed publish is never fatal.
            XLog.d(TAG, "hook presence publish failed: ${it.javaClass.simpleName}")
        }
    }

    /** Never start a force-stopped module process just to record a heartbeat. */
    private fun isModuleStopped(context: Context): Boolean = runCatching {
        val info = context.packageManager.getApplicationInfo(XMSF_PACKAGE_NAME, 0)
        (info.flags and ApplicationInfo.FLAG_STOPPED) != 0
    }.getOrDefault(true)
}
