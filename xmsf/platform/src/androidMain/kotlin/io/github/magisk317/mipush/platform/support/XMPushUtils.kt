package io.github.magisk317.mipush.platform.support

import com.xiaomi.push.service.MIPushEventProcessor
import com.xiaomi.xmpush.thrift.ActionType
import com.xiaomi.xmpush.thrift.PushMetaInfo
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import com.xiaomi.xmpush.thrift.XmPushActionContainer
import com.xiaomi.xmpush.thrift.XmPushActionNotification
import org.apache.thrift.TBase
import io.github.magisk317.mipush.notification.policy.CustomConfiguration
import io.github.magisk317.mipush.common.utils.Utils
import io.github.magisk317.xposed.logging.MagiskOtel

/**
 * XM 推送工具类
 * 
 * 提供推送容器的打包和解析功能
 */
object XMPushUtils {

    /** Installed by NotificationManagerEx so the hook state stays owned there. */
    @Volatile
    var notificationHookedProbe: () -> Boolean = { false }

    @JvmStatic
    fun getConfiguration(container: XmPushActionContainer?): CustomConfiguration {
        return getConfiguration(container?.metaInfo)
    }

    @JvmStatic
    fun getConfiguration(metaInfo: PushMetaInfo?): CustomConfiguration {
        return CustomConfiguration(metaInfo?.extra)
    }

    @JvmStatic
    fun getPackageContext(context: Context, packageName: String, flags: Int = 0): Context {
        if (!notificationHookedProbe()) {
            return context
        }
        return try {
            context.createPackageContext(packageName, flags)
        } catch (_: PackageManager.NameNotFoundException) {
            context
        }
    }

    /** Resolve target resources for icon rendering without waiting for the notification hook. */
    @JvmStatic
    fun getPackageContextDirect(context: Context, packageName: String, flags: Int = 0): Context =
        runCatching { context.createPackageContext(packageName, flags) }.getOrDefault(context)

    @JvmStatic
    fun packToContainer(payload: ByteArray?): XmPushActionContainer? {
        if (payload == null) {
            return null
        }
        val container = MIPushEventProcessor.buildContainer(payload)
        BuildContainerTrace.onBuildContainer(payload.size, container)
        return container
    }

    @JvmStatic
    fun packToContainer(
        action: XmPushActionNotification,
        packageName: String
    ): XmPushActionContainer = packToContainer(action, packageName, ActionType.Notification, action.appId)

    @JvmStatic
    fun <T : TBase<T, *>> packToContainer(
        action: T,
        packageName: String,
        actionType: ActionType,
        appId: String?
    ): XmPushActionContainer {
        val payload = com.xiaomi.xmpush.thrift.XmPushThriftSerializeUtils
            .convertThriftObjectToBytes(action)
            ?: throw IllegalArgumentException("Unable to serialize push action: ${action.javaClass.name}")
        val container = XmPushActionContainer().apply {
            target = com.xiaomi.xmpush.thrift.Target().apply {
                channelId = 5L
                userId = "fakeid"
            }
            setPushAction(payload)
            this.action = actionType
            isRequest = true
            this.packageName = packageName
            setEncryptAction(false)
            appid = appId
        }
        BuildContainerTrace.onBuildContainer(0, container)
        return container
    }

    @JvmStatic
    fun <T : TBase<T, *>> packToBytes(container: T): ByteArray =
        com.xiaomi.xmpush.thrift.XmPushThriftSerializeUtils.convertThriftObjectToBytes(container)
            ?: throw IllegalArgumentException("Unable to serialize: ${container.javaClass.name}")

    /**
     * Observable outcome of a downstream dispatch attempt. Callers must not treat a broadcast
     * fallback as an equivalent success for apps that rely on `PushMessageHandler` (e.g. QQ): a
     * generic broadcast can be delivered by the system yet never reach the SDK message pipeline.
     */
    sealed class DispatchResult {
        /** Explicit `startService` to the target `PushMessageHandler` returned a component. */
        object ServiceStarted : DispatchResult()

        /**
         * `startService` was refused by the platform (null return or an exception such as
         * Samsung/AOSP "Background start not allowed"). No broadcast fallback succeeded either.
         */
        data class ServiceBlocked(val cause: Throwable? = null) : DispatchResult()

        /** Service start did not succeed, but a broadcast fallback was sent. */
        data class BroadcastSent(val explicit: Boolean) : DispatchResult()

        /** Nothing could be delivered. */
        object Failed : DispatchResult()

        val dispatched: Boolean
            get() = this is ServiceStarted || this is BroadcastSent
    }

    @JvmStatic
    fun dispatchToApplication(
        context: Context,
        packageName: String,
        payload: ByteArray,
        fromNotification: Boolean = false,
        notified: Boolean = false,
        includeStoppedPackages: Boolean = false,
    ): Boolean = dispatchToApplicationResult(
        context,
        packageName,
        payload,
        fromNotification,
        notified,
        includeStoppedPackages,
    ).dispatched

    @JvmStatic
    fun dispatchToApplicationResult(
        context: Context,
        packageName: String,
        payload: ByteArray,
        fromNotification: Boolean = false,
        notified: Boolean = false,
        includeStoppedPackages: Boolean = false,
    ): DispatchResult {
        val startedAt = System.nanoTime()
        fun finish(result: DispatchResult): DispatchResult {
            val reason = when (result) {
                is DispatchResult.ServiceStarted -> "service_started"
                is DispatchResult.BroadcastSent -> if (result.explicit) "broadcast_explicit" else "broadcast_generic"
                is DispatchResult.ServiceBlocked -> "service_blocked"
                DispatchResult.Failed -> "failed"
            }
            MagiskOtel.event(
                name = "push.dispatch",
                attributes = mapOf(
                    "result" to if (result.dispatched) "ok" else "error",
                    "duration_ms" to (((System.nanoTime() - startedAt) / 1_000_000L).coerceAtLeast(0L)).toString(),
                    "process" to "xmsf",
                    "stage" to "app_dispatch",
                    "reason" to reason,
                    "target_package" to packageName.ifBlank { "unknown" },
                    "payload_size" to payload.size.toString(),
                    "source" to if (fromNotification) "notification" else "payload",
                    "notified" to notified.toString(),
                ),
                statusOk = result.dispatched,
            )
            return result
        }

        if (packageName.isBlank()) return finish(DispatchResult.Failed)

        val intent = Intent("com.xiaomi.mipush.RECEIVE_MESSAGE").apply {
            `package` = packageName
            putExtra("mipush_payload", payload)
            putExtra("mipush_receive_time", System.currentTimeMillis())
            if (fromNotification) {
                putExtra("from_notification", true)
            }
            // The stock SDK marks a delivery as a notification click with "mipush_notified".
            // Without it the app-side processor runs the arrival branch (re-posting its own
            // notification and never firing onNotificationMessageClicked); with it the app
            // runs its native click branch, which starts the payload-declared notify target
            // (e.g. Baidu XmNotifyActivity) inside its own process and opens the content.
            if (notified) {
                putExtra("mipush_notified", true)
            }
            if (includeStoppedPackages) {
                addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES)
            }
            // Try to add category if it's a notification
            val notifyId = packToContainer(payload)?.metaInfo?.notifyId
            if (notifyId != null) {
                addCategory(notifyId.toString())
            }
        }

        // 1. Try explicit service dispatch (PushMessageHandler)
        val serviceIntent = Intent(intent).apply {
            component = android.content.ComponentName(packageName, io.github.magisk317.mipush.common.Constants.PUSH_MESSAGE_HANDLER_CLASS)
        }
        val serviceStart = runCatching { context.startService(serviceIntent) }
        val startedComponent = serviceStart.getOrNull()
        if (startedComponent != null) {
            return finish(DispatchResult.ServiceStarted)
        }
        val serviceStartError = serviceStart.exceptionOrNull()

        // 2. Fallback to broadcast dispatch
        // Query explicit receivers first to bypass some restrictions or for logging
        val explicitReceivers = runCatching {
            context.packageManager.queryBroadcastReceivers(
                intent,
                PackageManager.MATCH_DISABLED_COMPONENTS
            )
        }.getOrDefault(emptyList())
            .mapNotNull { resolveInfo ->
                val activityInfo = resolveInfo.activityInfo ?: return@mapNotNull null
                if (activityInfo.packageName != packageName) return@mapNotNull null
                val canDispatch = activityInfo.enabled &&
                    (activityInfo.exported || activityInfo.packageName == context.packageName)
                if (!canDispatch) return@mapNotNull null
                android.content.ComponentName(activityInfo.packageName, activityInfo.name)
            }
            .distinct()

        if (explicitReceivers.isNotEmpty()) {
            var dispatched = false
            for (component in explicitReceivers) {
                val explicitIntent = Intent(intent).apply {
                    this.component = component
                    `package` = null
                }
                val delivered = runCatching {
                    context.sendBroadcast(explicitIntent)
                    true
                }.getOrDefault(false)
                dispatched = dispatched || delivered
            }
            if (dispatched) {
                return finish(DispatchResult.BroadcastSent(explicit = true))
            }
        }

        // 3. Final generic broadcast
        val genericSent = runCatching {
            context.sendBroadcast(intent)
            true
        }.getOrDefault(false)
        return finish(genericBroadcastResult(
            hasPotentialReceiver = explicitReceivers.isNotEmpty(),
            sendAccepted = genericSent,
            serviceStartError = serviceStartError,
        ))
    }

    /**
     * Force-register delivery uses the same service-first + explicit-broadcast fallback as ordinary
     * message delivery, plus `FLAG_INCLUDE_STOPPED_PACKAGES` so a stopped app can still be woken.
     *
     * `sendBroadcast()` only means the system accepted an intent. It is not evidence that the SDK
     * processed the fake RegIdExpired notification, so a broadcast is no longer reported as the
     * final answer: the caller must observe the follow-up REGISTER_APP / SERVER_RESULT.
     */
    @JvmStatic
    fun dispatchForceRegister(
        context: Context,
        packageName: String,
        payload: ByteArray,
    ): Boolean = dispatchToApplicationResult(
        context = context,
        packageName = packageName,
        payload = payload,
        fromNotification = false,
        notified = false,
        includeStoppedPackages = true,
    ).also { result ->
        MagiskOtel.event(
            name = "push.dispatch",
            attributes = mapOf(
                "result" to if (result.dispatched) "ok" else "error",
                "duration_ms" to "0",
                "process" to "xmsf",
                "stage" to "force_register_dispatch",
                "reason" to when (result) {
                    is DispatchResult.ServiceStarted -> "service_started"
                    is DispatchResult.BroadcastSent ->
                        if (result.explicit) "broadcast_explicit" else "broadcast_generic"
                    is DispatchResult.ServiceBlocked -> "service_blocked"
                    DispatchResult.Failed -> "failed"
                },
                "target_package" to packageName.ifBlank { "unknown" },
                "payload_size" to payload.size.toString(),
            ),
            statusOk = result.dispatched,
        )
    }.dispatched

    fun genericBroadcastResult(
        hasPotentialReceiver: Boolean,
        sendAccepted: Boolean,
        serviceStartError: Throwable?,
    ): DispatchResult = if (hasPotentialReceiver && sendAccepted) {
        DispatchResult.BroadcastSent(explicit = false)
    } else {
        DispatchResult.ServiceBlocked(serviceStartError)
    }
}
