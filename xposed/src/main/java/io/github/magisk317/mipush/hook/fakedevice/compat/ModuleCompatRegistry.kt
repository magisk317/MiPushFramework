package io.github.magisk317.mipush.hook.fakedevice.compat

import io.github.magisk317.mipush.common.XMSF_PACKAGE_NAME
import io.github.magisk317.mipush.core.zygisk.ZygiskPackagePolicy

object ModuleCompatRegistry {
    private val autoAggressivePipelines = listOf(
        HookPipelineId.COMMON,
        HookPipelineId.HUAWEI_HMS,
        HookPipelineId.VIVO_PUSH,
        HookPipelineId.OPPO_HEYTAP,
        HookPipelineId.MEIZU_PUSH,
        HookPipelineId.JPUSH,
        HookPipelineId.ALI_AGOO_ACCS,
        HookPipelineId.UMENG_PUSH,
        HookPipelineId.MIPUSH_COMPONENT_VISIBILITY,
    )

    /**
     * Packages that *are* the MiPush runtime instead of apps integrating the MiPush SDK.
     *
     * They ship `com.xiaomi.push.service.XMPushService` themselves, so the auto-detection below
     * flags them as "integrates MiPush" and arms every third-party vendor pipeline. Faking
     * Huawei/vivo/oppo/meizu/jpush/agoo/umeng availability inside the push runtime is pointless
     * and actively harmful: each vendor pipeline used to install its own global
     * `ClassLoader.loadClass` probe, and the second install landed inside the start-up
     * class-loading burst, wedging the process until AMS killed it with
     * "timeout publishing content providers" (reported as "检测不到 xmsf 运行时").
     */
    private val pushRuntimeHosts = setOf(XMSF_PACKAGE_NAME)

    private val pushRuntimePipelines = listOf(HookPipelineId.COMMON)

    private val genericProviderGateCandidates = setOf(
        "com.xiaomi.mipush.sdk.MiPushClient",
        "com.xiaomi.mipush.sdk.MessageHandleService",
        "com.xiaomi.mipush.sdk.PushMessageHandler",
        "com.xiaomi.mipush.sdk.PushServiceReceiver",
        "com.xiaomi.push.service.XMPushService",
        "com.xiaomi.push.service.XMJobService",
        "com.xiaomi.push.service.receivers.MIPushMessageHandler",
        "com.xiaomi.push.service.receivers.SmpMIPushMessageHandler",
        "com.xiaomi.push.service.receivers.WidgetProviderMIPushMessageHandler",
    )

    private val autoForceRegisterCandidates = genericProviderGateCandidates + setOf(
        "org.android.agoo.xiaomi.MiPushBroadcastReceiver",
        "org.android.agoo.xiaomi.MiPushRegistar",
        "com.umeng.message.XiaomiIntentService",
        "cn.jpush.android.thirdpush.xiaomi.XMPushManager",
        "com.tencent.android.mipush.XMPushMessageReceiver",
    )

    private val profilesByPackage: Map<String, ModuleCompatProfile> =
        GeneratedCompatProfiles.profiles
            .filter { ZygiskPackagePolicy.isManagedPackage(it.packageName) }
            .associateBy(ModuleCompatProfile::packageName)

    fun allProfiles(): List<ModuleCompatProfile> = profilesByPackage.values.toList()

    fun getProfile(packageName: String): ModuleCompatProfile? = profilesByPackage[packageName]

    fun resolveProfile(
        packageName: String,
        processName: String,
        classLoader: ClassLoader?,
    ): ModuleCompatProfile? {
        return getProfile(packageName)
            ?: buildAutoForceRegisterProfile(packageName, processName, classLoader)
    }

    fun resolveHookPipelines(packageName: String): List<HookPipelineId> {
        return getProfile(packageName)?.hookPipelines.orEmpty()
    }

    fun credentialOverride(packageName: String): ModuleCredential? {
        return getProfile(packageName)?.credentialOverride
    }

    /**
     * Generic provider gates are capability-driven. A package profile may add credentials or
     * vendor-specific pipelines, but it must not be required before a loaded MiPush SDK can use
     * the shared provider compatibility hook.
     */
    internal fun shouldInstallGenericProviderGate(classLoader: ClassLoader?): Boolean =
        classLoader != null && hasGenericMiPushSdk(classLoader)

    private fun hasGenericMiPushSdk(classLoader: ClassLoader): Boolean =
        genericProviderGateCandidates.any { className ->
            runCatching { classLoader.loadClass(className) }.isSuccess
        }

    private fun hasAnyMiPushCandidate(classLoader: ClassLoader): Boolean =
        autoForceRegisterCandidates.any { className ->
            runCatching { classLoader.loadClass(className) }.isSuccess
        }

    internal fun buildAutoForceRegisterProfile(
        packageName: String,
        processName: String,
        classLoader: ClassLoader?,
    ): ModuleCompatProfile? {
        if (classLoader == null) return null
        if (processName.isBlank()) return null
        if (!ZygiskPackagePolicy.isManagedPackage(packageName)) return null
        if (!hasAnyMiPushCandidate(classLoader)) return null
        if (packageName in pushRuntimeHosts) {
            return ModuleCompatProfile(
                packageName = packageName,
                hookPipelines = pushRuntimePipelines,
                isAutoDetected = true,
            )
        }
        return ModuleCompatProfile(
            packageName = packageName,
            hookPipelines = autoAggressivePipelines,
            isAutoDetected = true,
        )
    }

}
