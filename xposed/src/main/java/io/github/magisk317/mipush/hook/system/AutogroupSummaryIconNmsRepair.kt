package io.github.magisk317.mipush.hook.system

import android.app.Notification
import android.content.Context
import android.graphics.drawable.Icon
import android.util.LruCache
import io.github.magisk317.mipush.common.logging.LogRoute
import io.github.magisk317.mipush.common.notification.NotificationOwnerResolver
import io.github.magisk317.mipush.common.notification.StatusBarMonochromeIconPolicy
import io.github.magisk317.mipush.hook.systemui.SystemUiNotificationPolicy
import io.github.magisk317.mipush.hook.systemui.readIconResourceFields
import io.github.magisk317.xposed.currentApplication
import io.github.magisk317.xposed.logging.FixedWindowLogLimiter
import io.github.magisk317.xposed.logging.XLog
import io.github.magisk317.xposed.setHookObjectField

/**
 * system_server-side repair of the white-square status glyph of a synthetic auto-group summary.
 *
 * HyperOS posts the synthetic auto-group summary inside NotificationManagerService with a
 * RESOURCE smallIcon whose resId is 0 (SystemUiNotificationPolicy.isZeroResourceSmallIcon).
 * SystemUI's native inflater turns that icon into a solid white block, and the SystemUI-layer
 * guards (AutogroupSummaryIconResolver and friends) can only repair it while the module is
 * actually hooked inside SystemUI. A module update re-hooks system_server but never the already
 * running SystemUI, so a status bar that survived the update keeps producing white blocks.
 * Repairing at the enqueue choke point in system_server makes the glyph correct for any SystemUI,
 * hooked or not.
 *
 * The replacement mirrors the SystemUI-layer fallback ladder (posting app's own icon, then the
 * framework Android logo) so a repaired summary looks the same no matter which layer fixed it.
 */
internal object AutogroupSummaryIconNmsRepair {

    private const val TAG = "NmsAutogroupIconRepair"

    private val repairLog = FixedWindowLogLimiter(
        maxEvents = 8,
        windowMs = 60_000L,
        maxTrackedKeys = 32,
    )

    /** Summaries re-post on every group change; the package glyph is stable, so cache it. */
    private val iconCache = LruCache<String, Icon>(16)

    /**
     * Repairs [notification] in place when it is a synthetic auto-group summary carrying a
     * zero-resource smallIcon. Everything else is left untouched.
     */
    fun repair(notification: Notification?, postingPackage: String?) {
        if (notification == null || postingPackage.isNullOrBlank()) return
        val (iconType, resId, _) = readIconResourceFields(notification.smallIcon)
        if (!SystemUiNotificationPolicy.shouldRepairSyntheticAutogroupSummaryIcon(
                iconType = iconType,
                resId = resId,
                notificationFlags = notification.flags,
            )
        ) {
            return
        }
        val context = currentApplication() ?: return
        val owner = NotificationOwnerResolver.resolve(postingPackage, notification.extras)
        val replacement = resolveOwnerIcon(context, owner)
            ?: StatusBarMonochromeIconPolicy.frameworkAndroidLogoIconOrNull()
            ?: return
        // AOSP carries the status glyph in the public smallIcon field; HyperOS additionally
        // mirrors it in the hidden mSmallIcon that the SystemUI-layer repair writes. The Kotlin
        // SDK view marks these fields final, so both are written reflectively (they are plain
        // non-final instance fields at runtime), and the repair only sticks when at least the
        // public field was updated.
        val publicFieldWritten = runCatching {
            setHookObjectField(notification, "smallIcon", replacement)
        }.isSuccess
        runCatching { setHookObjectField(notification, "mSmallIcon", replacement) }
            .onFailure {
                XLog.d(TAG, "no mSmallIcon mirror on this platform: ${it.javaClass.simpleName}")
            }
        if (!publicFieldWritten) {
            XLog.w(
                tag = TAG,
                route = LogRoute.NMS_HOOK.id,
                message = "autogroup summary icon repair could not write smallIcon pkg=$owner",
            )
            return
        }
        if (repairLog.tryAcquire("repair:$owner", System.currentTimeMillis()).allowed) {
            XLog.i(
                tag = TAG,
                route = LogRoute.NMS_HOOK.id,
                message = "repaired zero-resource autogroup summary smallIcon pkg=$owner",
            )
        }
    }

    private fun resolveOwnerIcon(context: Context, packageName: String): Icon? {
        iconCache.get(packageName)?.let { return it }
        return StatusBarMonochromeIconPolicy.applicationIconForPackageOrNull(context, packageName)
            ?.also { iconCache.put(packageName, it) }
    }
}
