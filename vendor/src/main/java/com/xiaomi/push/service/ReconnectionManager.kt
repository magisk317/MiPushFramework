package com.xiaomi.push.service

import com.xiaomi.channel.commonutils.logger.MyLog
import com.xiaomi.push.service.timers.Alarm
import com.xiaomi.stats.StatsHandler

class ReconnectionManager(
    private val pushAction: IPushServiceAction,
) {
    private var state = PushReconnectState(0, 0, 500, 0L)

    fun onConnectSucceeded() {
        val previousState = state
        state = PushReconnectState(0, 0, 500, System.currentTimeMillis())
        pushAction.removeJobs(1)
        pushAction.runtimeObserver.onChannelEvent(null, "reconnect_succeeded", "ReconnectionManager.onConnectSucceeded")
        ReconnectDebugLog.i(
            "reconnect_state_reset previousAttempts=${previousState.attempts} " +
                "previousShortLive=${previousState.shortLiveConnCount} " +
                "previousCurDelay=${previousState.curDelay}"
        )
    }

    fun tryReconnect(forceReconnect: Boolean) {
        val previousState = state
        val reconnectPlan = pushAction.runtimeObserver.resolveReconnectAttemptPlan(
            state,
            forceReconnect,
            pushAction.isConnected,
            pushAction.hasJob(1),
        )
        state = reconnectPlan.nextState
        pushAction.runtimeObserver.onChannelEvent(null, reconnectPlan.eventAction, "ReconnectionManager.tryReconnect")
        ReconnectDebugLog.i(
            "reconnect_plan action=${reconnectPlan.action} event=${reconnectPlan.eventAction} " +
                "delayMs=${reconnectPlan.delayMs} force=$forceReconnect " +
                "connected=${pushAction.isConnected} pendingJob=${pushAction.hasJob(1)} " +
                "attempts=${previousState.attempts}->${reconnectPlan.nextState.attempts} " +
                "shortLive=${reconnectPlan.nextState.shortLiveConnCount} " +
                "curDelay=${reconnectPlan.nextState.curDelay}"
        )

        when (reconnectPlan.action) {
            PushReconnectAction.SkipNoReconnect -> {
                MyLog.v("should not reconnect as no client or network.")
                // Channel keeper: a policy-blocked evaluation must not be terminal. When the
                // heartbeat alarm is unarmed (falldown stop, init race) re-arm it here so a later
                // tick re-evaluates; the "armed but swallowed" shape is caught by the shell-side
                // ChannelWatchdogJobService deadline sweep.
                if (reconnectPlan.eventAction == "reconnect_blocked_by_policy" && !Alarm.isAlive()) {
                    MyLog.w("blocked reconnect with unarmed heartbeat alarm; re-arming ping")
                    Alarm.registerPing(true)
                }
                return
            }

            PushReconnectAction.SkipExistingJob -> return

            PushReconnectAction.Immediate -> {
                pushAction.replaceJobs(XMPushServiceJob.TYPE_CONNECT, ConnectJob(pushAction))
                return
            }

            PushReconnectAction.Schedule,
            PushReconnectAction.Delayed -> {
                // Continue to schedule logic below
            }

            else -> return
        }

        MyLog.w("schedule reconnect in ${reconnectPlan.delayMs}ms")
        pushAction.executeJobDelayed(ConnectJob(pushAction), reconnectPlan.delayMs)
        if (reconnectPlan.shouldDumpNativeNetInfo && StatsHandler.getInstance().isAllowStats()) {
            NetworkCheckup.dumpNativeNetInfo()
        }
        if (reconnectPlan.shouldRunConnectivityTest) {
            NetworkCheckup.connectivityTest(pushAction.runtimeObserver)
        }
    }
}
