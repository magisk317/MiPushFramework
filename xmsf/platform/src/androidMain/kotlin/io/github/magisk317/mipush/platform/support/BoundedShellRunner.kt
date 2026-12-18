package io.github.magisk317.mipush.platform.support

import com.topjohnwu.superuser.Shell
import io.github.magisk317.mipush.common.process.BoundedProcessRunner
import java.io.File
import java.util.concurrent.Callable
import java.util.concurrent.FutureTask
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.RejectedExecutionHandler
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

object DefaultBoundedShellRunner : BoundedShellRunner {
    private val executor = ThreadPoolExecutor(
        0, 2, 60L, TimeUnit.SECONDS,
        java.util.concurrent.LinkedBlockingQueue(16),
        { runnable ->
            Thread(runnable, "mipush-shell-runner").apply { isDaemon = true }
        },
        BlockingRejectedExecutionHandler,
    )

    /** root 日志导出可等待队列空位，排队与执行共用命令的超时预算。 */
    private object BlockingRejectedExecutionHandler : RejectedExecutionHandler {
        override fun rejectedExecution(
            runnable: Runnable,
            executor: ThreadPoolExecutor,
        ) {
            if (executor.isShutdown) {
                throw RejectedExecutionException("MiPush shell runner is shut down")
            }
            val task = runnable as RootCommandTask
            if (!executor.queue.offer(task, task.remainingNanos(), TimeUnit.NANOSECONDS)) {
                throw TimeoutException("Timed out while queuing MiPush shell command")
            }
        }
    }

    override fun run(command: String, mode: ShellCommandMode, timeoutMs: Long): BoundedShellResult {
        return when (mode) {
            ShellCommandMode.USER -> runProcess(listOf("sh", "-c", command), timeoutMs)
            ShellCommandMode.ROOT -> runLibsu(command, timeoutMs)
        }
    }

    private class RootCommandTask(command: String, timeoutMs: Long) : FutureTask<BoundedShellResult>(
        Callable {
            val result = Shell.cmd(command).exec()
            BoundedShellResult(
                exitCode = result.code,
                stdout = result.out.toList(),
                stderr = result.err.toList(),
            )
        },
    ) {
        private val startedAt = System.nanoTime()
        private val timeoutNanos = TimeUnit.MILLISECONDS.toNanos(timeoutMs)

        fun remainingNanos(): Long = (timeoutNanos - (System.nanoTime() - startedAt)).coerceAtLeast(0L)

        override fun run() {
            if (remainingNanos() == 0L) {
                set(BoundedShellResult.timedOut())
            } else {
                super.run()
            }
        }
    }

    private fun runLibsu(command: String, timeoutMs: Long): BoundedShellResult {
        val task = RootCommandTask(command, timeoutMs)
        return try {
            executor.execute(task)
            task.get(task.remainingNanos(), TimeUnit.NANOSECONDS)
        } catch (_: TimeoutException) {
            BoundedShellResult.timedOut()
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            BoundedShellResult.failed(e)
        } catch (e: Exception) {
            BoundedShellResult.failed(e)
        } finally {
            if (task.cancel(true)) executor.remove(task)
        }
    }

    private fun runProcess(command: List<String>, timeoutMs: Long): BoundedShellResult {
        val result = BoundedProcessRunner.run(
            command = command,
            timeoutMillis = timeoutMs,
            workingDirectory = File("/"),
        )
        return BoundedShellResult(
            exitCode = result.exitCode,
            stdout = result.stdout.nonEmptyLines(),
            stderr = result.stderr.nonEmptyLines(),
            timedOut = result.timedOut,
        )
    }

    private fun String.nonEmptyLines(): List<String> {
        return if (isEmpty()) emptyList() else lineSequence().toList()
    }
}
