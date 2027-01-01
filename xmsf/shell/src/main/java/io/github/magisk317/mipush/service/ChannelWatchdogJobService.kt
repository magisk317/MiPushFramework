package io.github.magisk317.mipush.service

import io.github.magisk317.mipush.common.utils.logI
import io.github.magisk317.mipush.common.utils.logW

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import io.github.magisk317.mipush.control.PushControllerUtils

/**
 * System-owned periodic backstop for the push channel (the "channel keeper" floor layer).
 *
 * Both stock reconnection triggers are suppressible: the heartbeat alarm can be batched away by
 * the ROM (MIUI does), and CONNECTIVITY_CHANGE only fires when connectivity actually changes —
 * while a long connection typically dies to silent middlebox expiry with the network looking
 * fine (2027-01 noon blackout: 58 minutes with zero evaluations while the device was in active
 * use). Scheduling this through JobScheduler moves the periodicity guarantee from the app to the
 * platform: neither a swallowed alarm nor a suppressed broadcast can stop the question
 * "is the channel up?" from being asked every [PERIOD_MS].
 */
class ChannelWatchdogJobService : JobService() {

    override fun onStartJob(params: JobParameters): Boolean {
        // The watchdog is the backstop layer; it must not become a crash site and must always
        // reach jobFinished, or the platform holds the job until timeout and may stop
        // rescheduling. Every decision — including the preference read — runs guarded.
        runCatching {
            if (!PushControllerUtils.isPrefsEnable(applicationContext)) {
                // A user-disabled service must not keep a persisted job waking it every
                // period. The job is re-scheduled from app start and boot once enabled again.
                logI("channel watchdog disabled by preference; cancelling persisted job")
                cancelScheduled(applicationContext)
            } else {
                runCatching { ChannelKeeper.watchdogSweep(applicationContext) }
                    .onFailure { error -> logW("channel watchdog sweep failed: ${error.message}") }
            }
        }.onFailure { error ->
            logW("channel watchdog job failed: ${error.message}")
        }
        jobFinished(params, false)
        return false
    }

    override fun onStopJob(params: JobParameters): Boolean = true

    companion object {
        // Stable identity: the schedule is persisted across reboots, so retiring or renaming
        // this job requires also cancelling the previously scheduled id.
        private const val JOB_ID = 9731
        private const val PERIOD_MS = 15L * 60_000L

        /** Idempotent entry point for app start and boot; an existing pending job is left alone. */
        @JvmStatic
        fun scheduleIfEnabled(context: Context) {
            if (!PushControllerUtils.isPrefsEnable(context)) {
                logI("channel watchdog not scheduled: push service disabled by preference")
                return
            }
            val scheduler = context.getSystemService(JobScheduler::class.java) ?: run {
                logW("channel watchdog skipped: JobScheduler unavailable")
                return
            }
            if (scheduler.allPendingJobs.any { it.id == JOB_ID }) return
            val jobInfo = JobInfo.Builder(
                JOB_ID,
                ComponentName(context, ChannelWatchdogJobService::class.java),
            )
                .setPeriodic(PERIOD_MS)
                .setPersisted(true)
                .build()
            val result = scheduler.schedule(jobInfo)
            if (result == JobScheduler.RESULT_SUCCESS) {
                logI("channel watchdog scheduled periodMs=$PERIOD_MS")
            } else {
                logW("channel watchdog schedule rejected result=$result")
            }
        }

        /**
         * Removes the persisted watchdog job. Called when the user disables push so the
         * job stops immediately instead of waking once more before its own disabled branch
         * cancels it. Self-guarded like every other keeper entry point.
         */
        @JvmStatic
        fun cancelScheduled(context: Context) {
            runCatching {
                context.getSystemService(JobScheduler::class.java)?.cancel(JOB_ID)
            }.onFailure { error ->
                logW("channel watchdog cancel failed: ${error.message}")
            }
        }
    }
}
