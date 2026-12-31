package io.github.magisk317.mipush.runtime.service

import com.xiaomi.push.service.*

object PushConnectionStatusRuntime {

    @JvmStatic
    fun planStatusChange(
        currentStatus: Int,
        newStatus: Int
    ): PushConnectionStatusPlan {
        val corePlan = io.github.magisk317.mipush.runtime.core.PushConnectionStatusPlanFactory.planStatusChange(
            currentStatus = currentStatus,
            newStatus = newStatus,
        )
        val plan = PushConnectionStatusPlan(
            eventAction = corePlan.eventAction,
            connectionState = corePlan.connectionState,
            shouldRemoveConnectingTimeout = corePlan.shouldRemoveConnectingTimeout,
            listenerEvent = PushConnectionListenerEvent.valueOf(corePlan.listenerEvent.name),
            warningMessage = corePlan.warningMessage,
        )
        return plan
    }
}
