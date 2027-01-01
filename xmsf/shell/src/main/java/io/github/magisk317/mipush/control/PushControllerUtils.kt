package io.github.magisk317.mipush.control

import io.github.magisk317.mipush.common.utils.logD
import io.github.magisk317.mipush.common.utils.logE
import io.github.magisk317.mipush.common.utils.logI
import io.github.magisk317.mipush.common.utils.logV
import io.github.magisk317.mipush.common.utils.logW

import android.annotation.SuppressLint
import android.app.Application
import android.app.job.JobScheduler
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import com.xiaomi.channel.commonutils.misc.ScheduledJobManager
import com.xiaomi.mipush.sdk.MiPushClient
import com.xiaomi.push.service.PushServiceConstants
import io.github.magisk317.mipush.app.FirstRegister
import io.github.magisk317.mipush.service.ChannelWatchdogJobService
import io.github.magisk317.mipush.app.RetryRegister
import io.github.magisk317.mipush.service.PushServiceStarter
import io.github.magisk317.mipush.receiver.BootReceiver
import io.github.magisk317.mipush.receiver.KeepAliveReceiver
import java.util.Objects
import io.github.magisk317.mipush.common.Constants
import io.github.magisk317.mipush.common.utils.Utils
import io.github.magisk317.mipush.common.logging.StableLogTag

@SuppressLint("WrongConstant")
@StableLogTag
object PushControllerUtils {
    private val liveReceiver: BroadcastReceiver = KeepAliveReceiver()
    private val retryInterval = intArrayOf(3600000, 7200000, 14400000, 28800000, 86400000)

    @JvmStatic
    fun registerPush(context: Context, i: Int) {
        Objects.requireNonNull(context)
        val length = retryInterval.size
        val intervalMs = if (i < length) retryInterval[i] else retryInterval[length - 1]
        logI("for make sure xmsf register push succ, schedule register after ${intervalMs / 1000} sec")
        Handler(Looper.getMainLooper()).postDelayed(RetryRegister(context, i), intervalMs.toLong())
    }

    @JvmStatic
    fun pushRegistered(context: Context): Boolean = !MiPushClient.getRegId(context).isNullOrEmpty()

    private fun getPrefs(context: Context): SharedPreferences {
        val appContext = context.applicationContext ?: context
        val prefName = appContext.packageName + "_preferences"
        return appContext.getSharedPreferences(prefName, Context.MODE_PRIVATE)
    }

    @JvmStatic
    fun isPrefsEnable(context: Context): Boolean = getPrefs(context).getBoolean(Constants.KEY_ENABLE_PUSH, true)

    @JvmStatic
    fun isFrameworkSelfRegistrationEnabled(context: Context): Boolean {
        Utils.requireValidUserId(Utils.myUserId())
        return shouldStartFrameworkSelfRegistration(
            // Framework registration is part of the normal XMSF runtime contract. Keep the
            // preference as an explicit opt-out for installations that do not want an XMSF app
            // identity on the MiPush service.
            getPrefs(context).getBoolean(Constants.KEY_ENABLE_FRAMEWORK_SELF_REGISTRATION, true),
        )
    }

    @JvmStatic
    fun setFrameworkSelfRegistrationEnabled(value: Boolean, context: Context) {
        Utils.requireValidUserId(Utils.myUserId())
        getPrefs(context).edit().putBoolean(Constants.KEY_ENABLE_FRAMEWORK_SELF_REGISTRATION, value).apply()
    }

    @JvmStatic
    fun setPrefsEnable(value: Boolean, context: Context) {
        getPrefs(context).edit().putBoolean(Constants.KEY_ENABLE_PUSH, value).apply()
        if (value) {
            // The watchdog cancels its persisted job while push is disabled (see
            // ChannelWatchdogJobService.onStartJob); re-arm from this choke point so that
            // re-enabling restores the keeper immediately instead of waiting for the next
            // boot or app start.
            runCatching { ChannelWatchdogJobService.scheduleIfEnabled(context) }
                .onFailure { error -> logW("channel watchdog re-arm on enable failed: ${error.message}") }
        } else {
            // Symmetric to the re-arm: disabling push stops the persisted job immediately
            // instead of letting it wake once more before its own disabled branch cancels it.
            ChannelWatchdogJobService.cancelScheduled(context)
        }
    }

    @JvmStatic
    fun isAppMainProc(context: Context): Boolean {
        val processName = currentProcessName()
        return processName == context.packageName
    }

    @JvmStatic
    fun setServiceEnable(enable: Boolean, context: Context) {
        val startedAt = System.nanoTime()
        if (enable) {
            logD("Starting...")
            if (isAppMainProc(context) && isFrameworkSelfRegistrationEnabled(context)) {
                runCatching {
                    val wrappedContext = wrapContext(context)
                    ScheduledJobManager.getInstance(wrappedContext)
                        .addOneShootJob(FirstRegister(wrappedContext))
                }.onFailure {
                    logE("ScheduledJobManager unavailable, skip FirstRegister scheduling", it)
                }
            } else if (isAppMainProc(context)) {
                logI("framework self-registration disabled; skip FirstRegister scheduling")
            }
            try {
                resolveClass("com.xiaomi.push.service.XMPushServiceCore")?.let { serviceClass ->
                    val serviceIntent = Intent(context, serviceClass)
                    serviceIntent.putExtra(PushServiceConstants.EXTRA_TIME_STAMP, System.currentTimeMillis())
                    serviceIntent.action = PushServiceConstants.ACTION_TIMER
                    PushServiceStarter.start(context, serviceIntent)
                } ?: logW("XMPushServiceCore class is unavailable, skip startForegroundService")
            } catch (e: Throwable) {
                logE("Unexpected error", e)
            }
            try {
                val filter = IntentFilter()
                filter.addAction(Intent.ACTION_SCREEN_ON)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    context.registerReceiver(liveReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
                } else {
                    @Suppress("UnspecifiedRegisterReceiverFlag")
                    context.registerReceiver(liveReceiver, filter)
                }
            } catch (e: Throwable) {
                logE("Unexpected error", e)
            }
        } else {
            logD("Stopping...")
            try {
                context.unregisterReceiver(liveReceiver)
            } catch (e: Throwable) {
                logE("Unexpected error", e)
            }
            MiPushClient.unregisterPush(wrapContext(context))
            run {
                val scheduler = context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler
                scheduler?.cancelAll()
            }
            resolveClass("com.xiaomi.push.service.XMPushServiceCore")?.let { serviceClass ->
                context.stopService(Intent(context, serviceClass))
            }
        }
        val durationMs = ((System.nanoTime() - startedAt) / 1_000_000L).coerceAtLeast(0L)
    }

    @JvmStatic
    fun setAllEnable(enable: Boolean, context: Context) {
        setPrefsEnable(enable, context)
        setServiceEnable(enable, context)
        setBootReceiverEnable(enable, context)
    }

    @JvmStatic
    fun startServiceFromPrefs(context: Context) {
        if (!shouldStartServiceFromPersistedPreference(isPrefsEnable(context))) {
            logI("Push service remains disabled by persisted preference")
            return
        }
        setServiceEnable(true, context)
    }

    internal fun shouldStartServiceFromPersistedPreference(pushEnabled: Boolean): Boolean = pushEnabled

    internal fun shouldStartFrameworkSelfRegistration(enabled: Boolean): Boolean = enabled

    @SuppressLint("WrongConstant")
    private fun setBootReceiverEnable(enable: Boolean, context: Context) {
        try {
            context.packageManager.setComponentEnabledSetting(
                ComponentName(context, BootReceiver::class.java),
                if (enable) PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP
            )
        } catch (e: IllegalArgumentException) {
            // Component may not exist in the host package (e.g. when injected via LSPosed
            // into com.xiaomi.xmsf which has a different manifest).
            logW("setBootReceiverEnable failed: ${e.message}")
        }
    }

    @JvmStatic
    fun wrapContext(context: Context): Context = context

    private fun resolveClass(className: String): Class<*>? =
        runCatching { Class.forName(className) }.getOrNull()

    private fun currentProcessName(): String? {
        runCatching { Application.getProcessName() }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?.let { return it }

        return runCatching {
            val activityThreadClass = Class.forName("android.app.ActivityThread")
            val method = activityThreadClass.getDeclaredMethod("currentProcessName")
            method.isAccessible = true
            method.invoke(null) as? String
        }.getOrNull()?.takeIf { it.isNotBlank() }
    }

}
