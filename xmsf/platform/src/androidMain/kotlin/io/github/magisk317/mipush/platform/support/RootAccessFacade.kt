package io.github.magisk317.mipush.platform.support

import android.os.Process
import com.topjohnwu.superuser.Shell
import io.github.magisk317.mipush.common.utils.logI
import io.github.magisk317.mipush.common.utils.logW
import io.github.magisk317.mipush.utils.PrivilegeElevator
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import io.github.magisk317.mipush.common.logging.StableLogTag

@StableLogTag
class RootAccessFacade(
    private val runner: BoundedShellRunner,
    private val rootGrantState: () -> Boolean?,
    private val requestRootGrant: () -> Unit,
    private val clockMillis: () -> Long = { TimeUnit.NANOSECONDS.toMillis(System.nanoTime()) },
) {
    private data class RootProbe(val available: Boolean, val grantState: Boolean?, val checkedAt: Long)

    private val rootAccessCache = AtomicReference<RootProbe?>(null)

    fun hasCachedRootAccess(): Boolean = rootAccessCache.get()?.available == true

    fun refreshRootAccessIfGranted(force: Boolean = false): Boolean {
        val granted = rootGrantState()
        // TTL 内直接复用上次探测结果，跳过 `id -u` 往返。
        val cached = rootAccessCache.get()
        // libsu 的授权查询在部分 KSU 设备上可能返回 false/null，即使 su 实际可用。
        // 明确 false 时也要重新探测，避免旧缓存掩盖撤权。
        // force 用于 su 命令执行失败后的重试：绕过 TTL 立刻做一次真实往返，
        // 让 libsu 重建可能已不可用的 shell 连接。
        if (!force && granted != false && cached != null && clockMillis() - cached.checkedAt < PROBE_TTL_MS) {
            return cached.available
        }
        return probeRootAccess(source = if (force) "retry" else "refresh")
    }

    fun requestRootAccess(): Boolean {
        runCatching { requestRootGrant() }
            .onFailure {
                // NoClassDefFoundError alone never names the missing class; that name lives
                // in Throwable.message, which the log sanitizer masks as payload. The
                // descriptor re-exposes the root-cause class name only (class names are not
                // sensitive payload), which is what makes a stripped static init diagnosable.
                this.logW(
                    "root_request role=xmsf error=${it.javaClass.simpleName} " +
                        "${rootCauseDescriptor(it)} " +
                        "message=${it.message ?: "-"}",
                )
            }
        return probeRootAccess(source = "request")
    }

    fun runRootCommand(
        command: String,
        timeoutMs: Long = BoundedShellRunner.DEFAULT_TIMEOUT_MS,
        requestAuthorization: Boolean = false,
    ): BoundedShellResult {
        val hasRoot = if (requestAuthorization) {
            requestRootAccess()
        } else {
            refreshRootAccessIfGranted()
        }
        if (!hasRoot) {
            return BoundedShellResult.skipped("root not granted")
        }
        val result = runner.run(command, ShellCommandMode.ROOT, timeoutMs)
        if (!result.isSuccess && rootGrantState() == false) {
            rootAccessCache.updateAndGet { it?.copy(available = false, grantState = false) }
        }
        return result
    }

    /** 为同步读取共用一次 root 探测与剩余时间，复用短时间内稳定的授权结果。 */
    fun <T> withRootCommandBudget(
        timeoutMs: Long,
        read: ((String) -> BoundedShellResult) -> T,
    ): T? {
        val startedAt = clockMillis()
        val runCommand: (String) -> BoundedShellResult = { command ->
            val remainingMs = timeoutMs - (clockMillis() - startedAt)
            if (remainingMs > 0L) runner.run(command, ShellCommandMode.ROOT, remainingMs)
            else BoundedShellResult.timedOut()
        }
        val granted = rootGrantState()
        val cached = rootAccessCache.get()
        val available = if (cached != null && cached.grantState == granted && startedAt - cached.checkedAt < PROBE_TTL_MS) {
            cached.available
        } else {
            probeRootAccess("bounded_read") { runCommand("id -u") }
        }
        return if (available) read(runCommand) else null
    }

    fun runShellCommand(
        command: String,
        timeoutMs: Long = BoundedShellRunner.DEFAULT_TIMEOUT_MS,
    ): BoundedShellResult = runner.run(command, ShellCommandMode.USER, timeoutMs)

    private fun probeRootAccess(
        source: String,
        runProbe: () -> BoundedShellResult = { runner.run("id -u", ShellCommandMode.ROOT, timeoutMs = 3_000L) },
    ): Boolean {
        val result = runProbe()
        val available = result.isSuccess && result.stdout.firstOrNull()?.trim() == "0"
        val grantState = rootGrantState()
        if (!result.timedOut) rootAccessCache.set(RootProbe(available, grantState, clockMillis()))
        val uid = runCatching { Process.myUid() }.getOrDefault(UNKNOWN_UID)
        val userId = if (uid >= 0) uid / PER_USER_RANGE else UNKNOWN_USER_ID
        val stderr = result.stderrText
            .replace('\n', ' ')
            .take(MAX_LOGGED_STDERR_LENGTH)
            .ifBlank { "none" }
        this.logI(
            "root_probe role=xmsf source=$source userId=$userId uid=$uid " +
                "grantState=$grantState available=$available exitCode=${result.exitCode} " +
                "timeout=${result.timedOut} skipped=${result.skipped} stderr=$stderr",
        )
        return available
    }

    companion object {
        private const val PROBE_TTL_MS = 10_000L
        private const val PER_USER_RANGE = 100_000
        private const val MAX_LOGGED_STDERR_LENGTH = 160
        private const val UNKNOWN_UID = -1
        private const val UNKNOWN_USER_ID = -1
    }
}

object AppRootAccessFacade {
    private val delegate = RootAccessFacade(
        runner = DefaultBoundedShellRunner,
        rootGrantState = { Shell.isAppGrantedRoot() },
        requestRootGrant = { PrivilegeElevator.tryToElevate() },
    )

    fun hasCachedRootAccess(): Boolean = delegate.hasCachedRootAccess()

    fun refreshRootAccessIfGranted(force: Boolean = false): Boolean =
        delegate.refreshRootAccessIfGranted(force)

    fun requestRootAccess(): Boolean = delegate.requestRootAccess()

    fun runRootCommand(
        command: String,
        timeoutMs: Long = BoundedShellRunner.DEFAULT_TIMEOUT_MS,
        requestAuthorization: Boolean = false,
    ): BoundedShellResult = delegate.runRootCommand(command, timeoutMs, requestAuthorization)

    fun <T> withRootCommandBudget(
        timeoutMs: Long,
        read: ((String) -> BoundedShellResult) -> T,
    ): T? = delegate.withRootCommandBudget(timeoutMs, read)

    fun runShellCommand(
        command: String,
        timeoutMs: Long = BoundedShellRunner.DEFAULT_TIMEOUT_MS,
    ): BoundedShellResult = delegate.runShellCommand(command, timeoutMs)
}
