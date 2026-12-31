package io.github.magisk317.mipush.service

import android.view.accessibility.AccessibilityEvent
import io.github.magisk317.mipush.platform.activity.DetectionService
import io.github.magisk317.xposed.logging.XLog

/**
 * Merged accessibility service that handles both keep-alive and top-activity detection.
 * Android automatically restarts enabled accessibility services when they die,
 * which keeps the app process alive.
 */
class KeepAliveAccessibilityService : DetectionService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        XLog.tagged("KeepAlive").w { "KeepAliveAccessibilityService connected" }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        super.onAccessibilityEvent(event)
    }

    override fun onInterrupt() {
        super.onInterrupt()
    }

    override fun onDestroy() {
        XLog.tagged("KeepAlive").w { "KeepAliveAccessibilityService destroyed" }
        super.onDestroy()
    }
}
