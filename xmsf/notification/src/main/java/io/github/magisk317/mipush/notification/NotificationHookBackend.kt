package io.github.magisk317.mipush.notification

import android.annotation.SuppressLint
import android.app.*
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import android.service.notification.StatusBarNotification
import io.github.magisk317.mipush.common.ANDROID_PACKAGE_NAME
import io.github.magisk317.mipush.common.XMSF_PACKAGE_NAME
import io.github.magisk317.mipush.common.utils.ImgUtils
import io.github.magisk317.mipush.common.notification.ChannelNameEnricher
import io.github.magisk317.xposed.logging.XLog
import com.xiaomi.channel.commonutils.reflect.JavaCalls
import io.github.magisk317.mipush.common.utils.Utils
import io.github.magisk317.mipush.platform.support.NotificationManagerReflection
import io.github.magisk317.mipush.platform.support.NotificationVendorAdapter
import org.lsposed.hiddenapibypass.HiddenApiBypass
import java.lang.reflect.InvocationTargetException

private object BackendLog {
    fun d(tag: String, message: String?) = XLog.tagged(tag).d { message.orEmpty() }
    fun w(tag: String, message: String?) = XLog.tagged(tag).w { message.orEmpty() }
    fun e(tag: String, message: String?, throwable: Throwable?) =
        if (throwable == null) XLog.tagged(tag).e { message.orEmpty() }
        else XLog.tagged(tag).e(throwable) { message.orEmpty() }
}

private val MEMOIZED_READ_SYSTEM_OPS = setOf(
    "getNotificationChannel",
    "getNotificationChannelGroup",
    "areNotificationsEnabled",
    "getActiveNotifications",
)

internal fun shouldMemoizeSecurityFailure(operation: String): Boolean =
    operation in MEMOIZED_READ_SYSTEM_OPS

object NotificationHookBackend {
    private const val TAG = "SystemNotificationManager"
    private val missingPackageWarnings = java.util.Collections.newSetFromMap(java.util.concurrent.ConcurrentHashMap<String, Boolean>())

    enum class PostOwner {
        TARGET,
        NONE,
    }

    data class PostResult(
        val posted: Boolean,
        val owner: PostOwner,
        val reason: String,
    )

    // Only stable read probes are memoized. A write can fail because of notification-specific
    // policy or permission state, so caching that failure would suppress every later package.
    private val blockedSystemOps = java.util.Collections.newSetFromMap(java.util.concurrent.ConcurrentHashMap<String, Boolean>())
    private lateinit var appContext: android.content.Context

    @JvmStatic
    fun init(context: android.content.Context) {
        appContext = context.applicationContext
    }

    private sealed class UidResolution {
        data class Found(val uid: Int) : UidResolution()
        object MissingPackage : UidResolution()
        object Unavailable : UidResolution()
    }

    init {
        HiddenApiBypass.addHiddenApiExemptions("")
    }

    private val notificationManager: Any? by lazy {
        runCatching {
            JavaCalls.callStaticMethodOrThrow("android.app.NotificationManager", "getService")
        }.getOrNull()
    }

    private fun requireNotificationManager(): Any {
        return notificationManager ?: throw IllegalStateException("NotificationManager service not available")
    }

    private fun invokeNotificationManager(
        name: String,
        parameterTypes: Array<Class<*>>,
        vararg args: Any?,
    ): Any? {
        val service = requireNotificationManager()
        return NotificationManagerReflection.findMethod(
            service.javaClass,
            name,
            *parameterTypes,
        ).invoke(service, *args)
    }

    private fun getUid(packageName: String): Int {
        return appContext.packageManager.getPackageUid(packageName, 0)
    }

    private fun resolveUidState(packageName: String, operation: String): UidResolution {
        return try {
            UidResolution.Found(getUid(packageName))
        } catch (e: PackageManager.NameNotFoundException) {
            if (missingPackageWarnings.add("$operation|$packageName")) {
                BackendLog.w(TAG, "$operation: target package not installed, skip target system API for $packageName (${e.message})")
            }
            UidResolution.MissingPackage
        } catch (e: SecurityException) {
            BackendLog.e(TAG, "$operation: package UID lookup blocked for $packageName", e)
            UidResolution.Unavailable
        }
    }

    private fun resolveUid(packageName: String, operation: String): Int? {
        return (resolveUidState(packageName, operation) as? UidResolution.Found)?.uid
    }

    private fun getUserId(): Int = Utils.myUserId().takeIf { it >= 0 }
        ?: throw IllegalStateException("Invalid current user id")

    // Android 17 QPR3+ replaced the package-scoped (pkg, id) binder signatures of the
    // channel/group deletion APIs with user-scoped (pkg, id, userId) variants (upstream
    // HMSPush fei-ke/HMSPush@c4dde29 hit the same drift). A removed signature surfaces here
    // as a NoSuchMethodException from NotificationManagerReflection, so retry the
    // user-scoped form inside the call; every other failure — a SecurityException or a
    // service fault — is rethrown unchanged so runSystemCall's fallback chain and its
    // SecurityException memoisation keep their exact semantics.
    private fun invokeChannelDeleteWithUserScopeRetry(
        name: String,
        packageName: String,
        channelIdOrGroupId: String,
    ) {
        try {
            invokeNotificationManager(
                name,
                arrayOf(String::class.java, String::class.java),
                packageName,
                channelIdOrGroupId,
            )
        } catch (@Suppress("TooGenericExceptionCaught") error: Exception) {
            if (error.unwrapSystemCallFailure() !is NoSuchMethodException) {
                throw error
            }
            // getUserId() is the calling process' user, which is exactly the scope the
            // legacy two-argument service-side call resolved (from the calling identity),
            // so the retry keeps the delete in the same user as the pre-A17 behavior.
            // Resolving it must never mask the original signature error: an unresolvable
            // user id rethrows the untouched failure so runSystemCall's fallback chain
            // keeps seeing the documented exception type.
            val userId = runCatching { getUserId() }.getOrNull() ?: throw error
            invokeNotificationManager(
                name,
                arrayOf(String::class.java, String::class.java, Int::class.javaPrimitiveType!!),
                packageName,
                channelIdOrGroupId,
                userId,
            )
        }
    }

    private fun Throwable.unwrapSystemCallFailure(): Throwable {
        return when (this) {
            is InvocationTargetException -> targetException ?: cause ?: this
            else -> this
        }
    }

    private inline fun <T> runSystemCall(
        operation: String,
        packageName: String,
        fallback: (Throwable) -> T,
        block: () -> T
    ): T {
        val memoizeSecurityFailure = shouldMemoizeSecurityFailure(operation)
        if (memoizeSecurityFailure && blockedSystemOps.contains(operation)) {
            return fallback(SecurityException("$operation previously blocked, using fallback"))
        }
        return runCatching { block() }.fold(
            onSuccess = { it },
            onFailure = { throwable ->
                val cause = throwable.unwrapSystemCallFailure()
                if (cause is SecurityException && memoizeSecurityFailure) {
                    if (blockedSystemOps.add(operation)) {
                        BackendLog.w(TAG, "$operation: system API blocked for $packageName (memoized, will skip retries): ${cause.message}")
                    } else {
                        BackendLog.w(TAG, "$operation: system API blocked for $packageName: ${cause.message}")
                    }
                } else if (cause is SecurityException) {
                    BackendLog.w(TAG, "$operation: system API blocked for $packageName (not memoized): ${cause.message}")
                } else {
                    BackendLog.e(TAG, "$operation: system API failed for $packageName", cause)
                }
                fallback(cause)
            },
        )
    }

    private fun localNotificationManager(): NotificationManager? {
        return runCatching {
            appContext.getSystemService(NotificationManager::class.java)
        }.getOrNull()
    }

    private fun isCurrentPackage(packageName: String): Boolean {
        return runCatching {
            appContext.packageName == packageName
        }.getOrDefault(false)
    }

    private fun ensureExtras(notification: Notification): Bundle? {
        notification.extras?.let { return it }
        return runCatching {
            val extras = Bundle()
            val field = Notification::class.java.getDeclaredField("extras")
            field.isAccessible = true
            field.set(notification, extras)
            extras
        }.onFailure {
            BackendLog.e(TAG, "Failed to create extras bundle", it)
        }.getOrNull()
    }

    private fun injectAppIcons(packageName: String, notification: Notification) {
        val colorMode = MiPushIslandPreferences.read(appContext).colorStatusBarIcon
        NotificationIconRenderingSupport.injectTargetAppIcons(
            appContext, packageName, notification, colorMode,
        )
    }

    private fun cancelLocally(tag: String?, id: Int) {
        runCatching {
            localNotificationManager()?.cancel(tag, id)
        }.onFailure {
            BackendLog.e(TAG, "cancel: local fallback failed", it)
        }
    }

    private fun createChannelsLocally(channels: List<NotificationChannel>) {
        runCatching {
            localNotificationManager()?.createNotificationChannels(channels)
        }.onFailure {
            BackendLog.e(TAG, "createNotificationChannels: local fallback failed", it)
        }
    }

    private fun createGroupsLocally(groups: List<NotificationChannelGroup>) {
        runCatching {
            localNotificationManager()?.createNotificationChannelGroups(groups)
        }.onFailure {
            BackendLog.e(TAG, "createNotificationChannelGroups: local fallback failed", it)
        }
    }

    fun notify(
        packageName: String,
        tag: String?, id: Int, notification: Notification
    ): PostResult {
        BackendLog.d(TAG, "notify() pkg=$packageName tag=$tag id=$id channel=${notification.channelId} group=${notification.group}")

        try {
            ensureExtras(notification)

            val field = notification.javaClass.getDeclaredField("extraNotification")
            field.isAccessible = true
            val extraNotification = field.get(notification)
            if (extraNotification != null) {
                try {
                    val methodSetCustomizedIcon = extraNotification.javaClass.getDeclaredMethod(
                        "setCustomizedIcon",
                        Boolean::class.javaPrimitiveType,
                    )
                    methodSetCustomizedIcon.isAccessible = true
                    val colorStatusBarIcon = MiPushIslandPreferences.read(appContext).colorStatusBarIcon
                    methodSetCustomizedIcon.invoke(extraNotification, colorStatusBarIcon)
                    BackendLog.d(TAG, "Successfully set miui customized icon=$colorStatusBarIcon")
                } catch (_: NoSuchMethodException) {
                    BackendLog.d(TAG, "MIUI customized icon setter unavailable")
                } catch (error: ReflectiveOperationException) {
                    BackendLog.e(TAG, "Failed to set miui customized icon", error)
                } catch (error: SecurityException) {
                    BackendLog.e(TAG, "MIUI customized icon setter blocked", error)
                } catch (error: IllegalArgumentException) {
                    BackendLog.e(TAG, "MIUI customized icon setter rejected arguments", error)
                }

                try {
                    val methodSetTargetPkg = extraNotification.javaClass.getDeclaredMethod(
                        "setTargetPkg",
                        CharSequence::class.java,
                    )
                    methodSetTargetPkg.isAccessible = true
                    methodSetTargetPkg.invoke(extraNotification, packageName as CharSequence)
                    BackendLog.d(TAG, "Successfully set miui targetPkg to $packageName")
                } catch (_: NoSuchMethodException) {
                    BackendLog.d(TAG, "MIUI targetPkg setter unavailable")
                } catch (error: ReflectiveOperationException) {
                    BackendLog.e(TAG, "Failed to set targetPkg", error)
                } catch (error: SecurityException) {
                    BackendLog.e(TAG, "MIUI targetPkg setter blocked", error)
                } catch (error: IllegalArgumentException) {
                    BackendLog.e(TAG, "MIUI targetPkg setter rejected arguments", error)
                }
            } else {
                BackendLog.d(TAG, "MIUI extraNotification unavailable")
            }
        } catch (_: NoSuchFieldException) {
            BackendLog.d(TAG, "MIUI extraNotification field unavailable")
        } catch (error: ReflectiveOperationException) {
            BackendLog.e(TAG, "Failed to access MIUI notification extras", error)
        } catch (error: SecurityException) {
            BackendLog.e(TAG, "MIUI notification extras access blocked", error)
        } catch (error: IllegalArgumentException) {
            BackendLog.e(TAG, "MIUI notification extras rejected access", error)
        }

        injectAppIcons(packageName, notification)

        if (!isCurrentPackage(packageName)) {
            when (resolveUidState(packageName, "notify")) {
                is UidResolution.Found -> Unit
                UidResolution.MissingPackage -> {
                    BackendLog.d(TAG, "notify() package not installed, drop: $packageName")
                    return PostResult(false, PostOwner.NONE, "target_absent")
                }
                UidResolution.Unavailable -> Unit
            }
        }
        return runSystemCall("notify", packageName, fallback = { error ->
            BackendLog.w(TAG, "notify() target system call failed: $packageName id=$id error=${error.message}")
            PostResult(
                posted = false,
                owner = PostOwner.NONE,
                reason = if (error is SecurityException) "security_exception" else "system_call_failed",
            )
        }) {
            val methodEnqueueNotificationWithTag = NotificationManagerReflection.findMethod(
                requireNotificationManager().javaClass,
                "enqueueNotificationWithTag",
                String::class.java,
                String::class.java,
                String::class.java,
                Int::class.java,
                Notification::class.java,
                Int::class.java,
            )
            // Stock XMSF posts as a delegate: pkg is the target app while opPkg remains XMSF.
            // The system-server hook authorizes this pair without rewriting it to "android".
            val opPkg = XMSF_PACKAGE_NAME
            methodEnqueueNotificationWithTag.invoke(requireNotificationManager(), packageName, opPkg, tag, id, notification, getUserId())
            BackendLog.d(TAG, "notify() enqueue OK pkg=$packageName id=$id")
            PostResult(true, PostOwner.TARGET, "target_enqueue")
        }
    }

    fun cancel(
        packageName: String,
        tag: String?, id: Int
    ) {
        BackendLog.d(TAG, "cancel() pkg=$packageName tag=$tag id=$id")
        runSystemCall("cancel", packageName, fallback = {
            BackendLog.d(TAG, "cancel() system call failed, falling back to local: $packageName id=$id")
            cancelLocally(tag, id)
        }) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val methodCancelNotificationWithTag = NotificationManagerReflection.findMethod(
                    requireNotificationManager().javaClass,
                    "cancelNotificationWithTag",
                    String::class.java,
                    String::class.java,
                    String::class.java,
                    Int::class.java,
                    Int::class.java,
                )
                methodCancelNotificationWithTag.invoke(requireNotificationManager(), packageName, ANDROID_PACKAGE_NAME, tag, id, getUserId())
            } else {
                val methodCancelNotificationWithTag = NotificationManagerReflection.findMethod(
                    requireNotificationManager().javaClass,
                    "cancelNotificationWithTag",
                    String::class.java,
                    String::class.java,
                    Int::class.java,
                    Int::class.java,
                )
                methodCancelNotificationWithTag.invoke(requireNotificationManager(), packageName, tag, id, getUserId())
            }
        }
    }

    fun createNotificationChannels(
        packageName: String,
        channels: List<NotificationChannel>
    ): Boolean {
        BackendLog.d(TAG, "createNotificationChannels() called with: packageName = $packageName, channels = $channels")
        val uid = when (val resolution = resolveUidState(packageName, "createNotificationChannels")) {
            is UidResolution.Found -> resolution.uid
            UidResolution.MissingPackage -> {
                BackendLog.d(TAG, "createNotificationChannels() package not installed, drop: $packageName")
                return false
            }
            UidResolution.Unavailable -> {
                createChannelsLocally(channels)
                return false
            }
        }
        return runSystemCall("createNotificationChannels", packageName, fallback = {
            createChannelsLocally(channels)
            false
        }) {
            val channelsList = NotificationManagerReflection.newParceledListSlice(channels)
            invokeNotificationManager(
                "createNotificationChannelsForPackage",
                arrayOf(String::class.java, Int::class.java, channelsList.javaClass),
                packageName,
                uid,
                channelsList,
            )
            val missing = channels.filter { getNotificationChannel(packageName, it.id) == null }
            if (missing.isNotEmpty()) {
                BackendLog.w(
                    TAG,
                    "createNotificationChannels() target verification failed pkg=$packageName " +
                        "missing=${missing.joinToString { it.id }}",
                )
                false
            } else {
                true
            }
        }
    }

    fun getNotificationChannel(
        packageName: String,
        channelId: String?
    ): NotificationChannel? {
        val uid = resolveUid(packageName, "getNotificationChannel")
        if (uid == null) {
            return NotificationRootFallback.getNotificationChannel(packageName, channelId)
                ?: if (isCurrentPackage(packageName) && !channelId.isNullOrEmpty()) {
                    localNotificationManager()?.getNotificationChannel(channelId)
                } else {
                    null
                }
        }
        return runSystemCall("getNotificationChannel", packageName, fallback = {
            NotificationRootFallback.getNotificationChannel(packageName, channelId, uid)
                ?: if (isCurrentPackage(packageName) && !channelId.isNullOrEmpty()) {
                    localNotificationManager()?.getNotificationChannel(channelId)
                } else {
                    null
                }
        }) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                NotificationManagerReflection.findMethod(
                    requireNotificationManager().javaClass,
                    "getNotificationChannelForPackage",
                    String::class.java,
                    Int::class.java,
                    String::class.java,
                    String::class.java,
                    Boolean::class.java,
                ).invoke(requireNotificationManager(), packageName, uid, channelId, null, false) as NotificationChannel?
            } else {
                NotificationManagerReflection.findMethod(
                    requireNotificationManager().javaClass,
                    "getNotificationChannelForPackage",
                    String::class.java,
                    Int::class.java,
                    String::class.java,
                    Boolean::class.java,
                ).invoke(requireNotificationManager(), packageName, uid, channelId, false) as NotificationChannel?
            }
        }
    }

    fun getNotificationChannels(packageName: String): List<NotificationChannel?>? {
        val operation = "getNotificationChannels"
        val uid = resolveUid(packageName, operation)
        val channels = readChannelList<NotificationChannel>(
            operation = operation,
            packageName = packageName,
            packageUid = uid,
            local = { localNotificationManager()?.notificationChannels },
            root = { NotificationRootFallback.getNotificationChannels(packageName, uid) },
        )
        return enrichChannelNames(packageName, uid, channels)
    }

    private fun enrichChannelNames(
        packageName: String,
        packageUid: Int?,
        channels: List<NotificationChannel?>?,
    ): List<NotificationChannel?>? {
        if (channels.orEmpty().none { it != null && ChannelNameEnricher.needsEnrichment(it.name) }) return channels
        val userId = Utils.myUserId().takeIf { it >= 0 } ?: return channels
        runCatching {
            val dump = NotificationRootFallback.channelNameDump() ?: return channels
            ChannelNameEnricher.enrich(packageName, channels.orEmpty().filterNotNull(), dump, packageUid, userId)
        }.onFailure { error ->
            BackendLog.w(TAG, "getNotificationChannels name enrichment failed pkg=$packageName: ${error.javaClass.simpleName}")
        }
        return channels
    }

    private fun <T> readChannelList(
        operation: String,
        packageName: String,
        packageUid: Int?,
        local: () -> List<T?>?,
        root: () -> List<T?>?,
    ): List<T?>? {
        if (isCurrentPackage(packageName)) {
            val ownChannels = runSystemCall(operation, packageName, fallback = { null }, block = local)
            if (ownChannels != null) return ownChannels
        }
        val systemResult = packageUid?.let { uid ->
            runSystemCall(operation, packageName, fallback = { null }) {
                readParceledList<T>(
                    invokeNotificationManager(
                        "${operation}ForPackage",
                        arrayOf(String::class.java, Int::class.java, Boolean::class.java),
                        packageName, uid, false,
                    ),
                )
            }
        }
        if (systemResult != null) return systemResult
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val delegated = runSystemCall(operation, packageName, fallback = { null }) {
                readDelegatedChannelList<T>(operation, packageName, getUserId())
            }
            if (delegated != null) return delegated
        }
        return root()
    }

    private fun <T> readDelegatedChannelList(operation: String, packageName: String, userId: Int): List<T?>? {
        val callerPackage = appContext.packageName
        // NMS validates the calling package and its delegation for the target user.
        val slice = try {
            invokeNotificationManager(
                operation,
                arrayOf(String::class.java, String::class.java, Int::class.java, Boolean::class.java),
                callerPackage, packageName, userId, false,
            )
        } catch (_: NoSuchMethodException) {
            invokeNotificationManager(
                operation,
                arrayOf(String::class.java, String::class.java, Int::class.java),
                callerPackage, packageName, userId,
            )
        }
        return readParceledList(slice)
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T> readParceledList(slice: Any?): List<T?>? =
        slice?.let { JavaCalls.callMethodOrThrow(it, "getList") as List<T?>? }

    fun findPreferredTargetChannel(
        packageName: String,
        preferredChannelId: String?
    ): NotificationChannel? {
        if (preferredChannelId.isNullOrBlank()) {
            return null
        }
        val channels = getNotificationChannels(packageName)
            .orEmpty()
            .filterNotNull()
            .filter { it.importance != NotificationManager.IMPORTANCE_NONE }
        if (channels.isEmpty()) {
            return null
        }
        return channels.firstOrNull { it.id == preferredChannelId }
    }

    fun deleteNotificationChannel(
        packageName: String,
        channelId: String
    ) {
        BackendLog.d(TAG, "deleteNotificationChannel() called with: packageName = $packageName, channelId = $channelId")
        runSystemCall("deleteNotificationChannel", packageName, fallback = {
            runCatching {
                if (isCurrentPackage(packageName)) {
                    localNotificationManager()?.deleteNotificationChannel(channelId)
                }
            }.onFailure {
                BackendLog.e(TAG, "deleteNotificationChannel: local fallback failed", it)
            }
        }) {
            invokeChannelDeleteWithUserScopeRetry(
                "deleteNotificationChannel",
                packageName,
                channelId,
            )
        }
    }


    fun createNotificationChannelGroups(
        packageName: String,
        groups: List<NotificationChannelGroup>
    ) {
        BackendLog.d(TAG, "createNotificationChannelGroups() called with: packageName = $packageName, groups = $groups")
        val uid = when (val resolution = resolveUidState(packageName, "createNotificationChannelGroups")) {
            is UidResolution.Found -> resolution.uid
            UidResolution.MissingPackage -> {
                BackendLog.d(TAG, "createNotificationChannelGroups() package not installed, drop: $packageName")
                return
            }
            UidResolution.Unavailable -> {
                createGroupsLocally(groups)
                return
            }
        }

        // 无法指定 uid，调用成功也不会生效
        // void createNotificationChannelGroups(String pkg, in ParceledListSlice channelGroupList);
        // val list = findHookConstructorExact("android.content.pm.ParceledListSlice", null, List::class.java)
        //     .newInstance(groups)
        // JavaCalls.callMethodOrThrow(requireNotificationManager(), "createNotificationChannelGroups", packageName, list)

        runSystemCall("createNotificationChannelGroups", packageName, fallback = {
            createGroupsLocally(groups)
        }) {
            groups.forEach {
                JavaCalls.setField(it, "mName", "Mi Push")

                runCatching {
                    // void updateNotificationChannelGroupForPackage(String pkg, int uid, in NotificationChannelGroup group);
                    // 因 createNotificationChannelGroup 的 fromApp 为 false，首次创建会产生 NullPointerException
                    invokeNotificationManager(
                        "updateNotificationChannelGroupForPackage",
                        arrayOf(String::class.java, Int::class.java, NotificationChannelGroup::class.java),
                        packageName,
                        uid,
                        it,
                    )
                }.onFailure { throwable ->
                    val cause = throwable.unwrapSystemCallFailure()
                    if (cause is SecurityException) {
                        throw throwable
                    }
                    BackendLog.d(TAG, "Ignoring ROM-side channel group update failure: ${cause.message}")
                }

                // update 语义不保证"缺失的组会被创建"：issue #149 的设备（system_server 混淆的
                // Android 16）上 update 对不存在的组不落地、也不抛非致命错误，导致
                // createNotificationChannelsForPackage 随后在 NMS 里抛
                // "NotificationChannelGroup doesn't exist"（LSPosed 日志 19 次 IAE，每次发布一条）。
                // 所以调用后回查一次，组仍缺失就走 createNotificationChannelGroup 创建兜底；
                // fromApp=true 规避上面注释里 fromApp=false 的 NPE，fromListener=false 表示非监听路径。
                val groupExists = runCatching {
                    invokeNotificationManager(
                        "getNotificationChannelGroupForPackage",
                        arrayOf(String::class.java, String::class.java, Int::class.java),
                        it.id,
                        packageName,
                        uid,
                    )
                }.getOrNull() != null
                if (!groupExists) {
                    runCatching {
                        // void createNotificationChannelGroup(String pkg, int uid, NotificationChannelGroup group, boolean fromApp, boolean fromListener)
                        invokeNotificationManager(
                            "createNotificationChannelGroup",
                            arrayOf(
                                String::class.java,
                                Int::class.java,
                                NotificationChannelGroup::class.java,
                                Boolean::class.java,
                                Boolean::class.java,
                            ),
                            packageName,
                            uid,
                            it,
                            true,
                            false,
                        )
                    }.onFailure { fallbackCause ->
                        val fallbackError = fallbackCause.unwrapSystemCallFailure()
                        BackendLog.w(
                            TAG,
                            "createNotificationChannelGroup fallback failed pkg=$packageName " +
                                "group=${it.id}: ${fallbackError.javaClass.simpleName}: ${fallbackError.message}",
                        )
                    }
                }
            }
        }
    }

    fun getNotificationChannelGroup(
        packageName: String,
        groupId: String
    ): NotificationChannelGroup? {
        BackendLog.d(TAG, "getNotificationChannelGroup() called with: packageName = $packageName, groupId = $groupId")
        val uid = resolveUid(packageName, "getNotificationChannelGroup")
        if (uid == null) {
            return NotificationRootFallback.getNotificationChannelGroup(packageName, groupId)
                ?: if (isCurrentPackage(packageName)) {
                    localNotificationManager()?.getNotificationChannelGroup(groupId)
                } else {
                    null
                }
        }
        return runSystemCall("getNotificationChannelGroup", packageName, fallback = {
            NotificationRootFallback.getNotificationChannelGroup(packageName, groupId, uid)
                ?: if (isCurrentPackage(packageName)) {
                    localNotificationManager()?.getNotificationChannelGroup(groupId)
                } else {
                    null
                }
        }) {
            invokeNotificationManager(
                "getNotificationChannelGroupForPackage",
                arrayOf(String::class.java, String::class.java, Int::class.java),
                groupId,
                packageName,
                uid,
            ) as NotificationChannelGroup?
        }
    }

    fun getNotificationChannelGroups(packageName: String): List<NotificationChannelGroup?>? {
        val operation = "getNotificationChannelGroups"
        val uid = resolveUid(packageName, operation)
        return readChannelList<NotificationChannelGroup>(
            operation = operation,
            packageName = packageName,
            packageUid = uid,
            local = { localNotificationManager()?.notificationChannelGroups },
            root = { NotificationRootFallback.getNotificationChannelGroups(packageName, uid) },
        )
    }

    fun deleteNotificationChannelGroup(
        packageName: String,
        groupId: String
    ) {
        BackendLog.d(TAG, "deleteNotificationChannelGroup() called with: packageName = $packageName, groupId = $groupId")
        runSystemCall("deleteNotificationChannelGroup", packageName, fallback = {
            runCatching {
                if (isCurrentPackage(packageName)) {
                    localNotificationManager()?.deleteNotificationChannelGroup(groupId)
                }
            }.onFailure {
                BackendLog.e(TAG, "deleteNotificationChannelGroup: local fallback failed", it)
            }
        }) {
            invokeChannelDeleteWithUserScopeRetry(
                "deleteNotificationChannelGroup",
                packageName,
                groupId,
            )
        }
    }

    fun areNotificationsEnabled(
        packageName: String
    ): Boolean {
        BackendLog.d(TAG, "areNotificationsEnabled() called with: packageName = $packageName")
        val uid = resolveUid(packageName, "areNotificationsEnabled")
        if (uid == null) {
            return NotificationRootFallback.areNotificationsEnabled(packageName)
                ?: if (isCurrentPackage(packageName)) {
                    localNotificationManager()?.areNotificationsEnabled() ?: true
                } else {
                    true
                }
        }
        return runSystemCall("areNotificationsEnabled", packageName, fallback = {
            NotificationRootFallback.areNotificationsEnabled(packageName)
                ?: if (isCurrentPackage(packageName)) {
                    localNotificationManager()?.areNotificationsEnabled() ?: true
                } else {
                    true
                }
        }) {
            invokeNotificationManager(
                "areNotificationsEnabledForPackage",
                arrayOf(String::class.java, Int::class.java),
                packageName,
                uid,
            ) as Boolean
        }
    }

    @Suppress("SwallowedException")
    fun getActiveNotifications(
        packageName: String
    ): Array<StatusBarNotification?>? {
        return runSystemCall("getActiveNotifications", packageName, fallback = {
            BackendLog.d(TAG, "getActiveNotifications() system call failed for $packageName, returning null")
            null
        }) {
            val userId = getUserId()
            val parceledListSlice = try {
                invokeNotificationManager(
                    "getAppActiveNotifications",
                    arrayOf(String::class.java, Int::class.java),
                    packageName,
                    userId,
                )
            } catch (error: NoSuchMethodException) {
                // Android 17/ROM variants may remove the hidden package-scoped method. Use the
                // host API only for this capability absence; keep both target marker and user
                // scope fences to prevent records from another delegated app or user leaking.
                val localNotifications = localNotificationManager()?.activeNotifications
                val filtered = if (localNotifications == null) {
                    emptyList()
                } else {
                    NotificationVendorAdapter.filterLocalActiveNotifications(
                        packageName,
                        localNotifications,
                        userId,
                    )
                }
                BackendLog.d(
                    TAG,
                    "getActiveNotifications() pkg=$packageName hidden API unavailable, " +
                        "using local fallback count=${filtered.size}",
                )
                return@runSystemCall filtered.map { it as StatusBarNotification? }.toTypedArray()
            }
            if (parceledListSlice == null) {
                BackendLog.d(TAG, "getActiveNotifications() pkg=$packageName returned null slice")
                return@runSystemCall null
            }
            val list = JavaCalls.callMethodOrThrow(parceledListSlice, "getList") as? List<*>
                ?: return@runSystemCall null
            val notifications = list.filterIsInstance<StatusBarNotification>()
            val ids = notifications.map { "${it.id}" }.joinToString(",")
            BackendLog.d(TAG, "getActiveNotifications() pkg=$packageName count=${notifications.size} ids=[$ids]")
            notifications.map { it as StatusBarNotification? }.toTypedArray()
        }
    }

}
