package io.github.magisk317.mipush.push.bridge

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.xiaomi.push.service.XMPushServiceCore
import io.github.magisk317.mipush.push.pipeline.LogoutFenceStore
import io.github.magisk317.mipush.service.XMPushServiceLifecycleBridge
import java.util.concurrent.ConcurrentHashMap

/** Retries durable logout packets while XMSF is alive and whenever its channel reconnects. */
internal object LogoutUnregistrationRetryCoordinator {
    private val handler = Handler(Looper.getMainLooper())
    private val scheduled = ConcurrentHashMap<String, Runnable>()

    fun schedule(context: Context) {
        val appContext = context.applicationContext ?: context
        LogoutFenceStore.pendingPackageNames(appContext).forEach { packageName ->
            scheduled.computeIfAbsent(packageName) {
                Runnable {
                    scheduled.remove(packageName)
                    flushPackage(appContext, packageName)
                    if (LogoutFenceStore.pendingPackageNames(appContext).contains(packageName)) schedulePackage(appContext, packageName)
                }.also { handler.postDelayed(it, LogoutFenceStore.RETRY_INTERVAL_MS) }
            }
        }
    }

    fun flush(context: Context?) {
        val appContext = context?.applicationContext ?: context ?: return
        LogoutFenceStore.pendingPackageNames(appContext).forEach { packageName -> flushPackage(appContext, packageName) }
        schedule(appContext)
    }

    private fun schedulePackage(context: Context, packageName: String) {
        scheduled.computeIfAbsent(packageName) {
            Runnable {
                scheduled.remove(packageName)
                flushPackage(context, packageName)
                if (LogoutFenceStore.pendingPackageNames(context).contains(packageName)) schedulePackage(context, packageName)
            }.also { handler.postDelayed(it, LogoutFenceStore.RETRY_INTERVAL_MS) }
        }
    }

    private fun flushPackage(context: Context, packageName: String) {
        val service = XMPushServiceLifecycleBridge.peekService() ?: return
        val request = LogoutFenceStore.claimPendingUnregistration(context, packageName) ?: return
        try {
            service.sendMessage(request.packageName, request.payload, false)
        } catch (_: Throwable) {
            schedulePackage(context, packageName)
        }
    }
}
