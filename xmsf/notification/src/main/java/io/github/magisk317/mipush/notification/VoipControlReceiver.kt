package io.github.magisk317.mipush.notification

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.magisk317.mipush.common.utils.Utils
import io.github.magisk317.mipush.runtime.PushRuntime

/** Cancels the XMSF-owned local VoIP notification without exposing an exported receiver. */
class VoipControlReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != VoipNotificationHelper.ACTION_VOIP_CONTROL) return
        val packageName = intent.getStringExtra(VoipNotificationHelper.EXTRA_TARGET_PACKAGE)
            ?.takeIf { it.isNotBlank() } ?: return
        val notificationId = intent.getIntExtra(VoipNotificationHelper.EXTRA_NOTIFICATION_ID, 0)
        val userId = intent.getIntExtra(VoipNotificationHelper.EXTRA_USER_ID, Utils.myUserId())
        try {
            NotificationController.getNotificationManagerEx().cancel(packageName, null, notificationId, userId)
        } catch (_: RuntimeException) {
            // A notification can disappear between the action and the cancel call.
        }
        PushRuntime.observeNotificationEvent(
            packageName,
            "voip_notification_cancelled_by_user",
            "VoipControlReceiver",
        )
    }
}
