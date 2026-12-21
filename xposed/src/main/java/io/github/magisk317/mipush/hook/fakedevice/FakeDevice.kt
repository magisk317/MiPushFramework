package io.github.magisk317.mipush.hook.fakedevice

import io.github.magisk317.xposed.BaseHook
import io.github.magisk317.xposed.LoadParam
import io.github.magisk317.mipush.hook.compat.legacyhuawei.LegacyHuaweiSignatureCompat
import io.github.magisk317.mipush.hook.fakedevice.compat.HookPipelineId
import io.github.magisk317.mipush.hook.fakedevice.compat.ModuleCompatRegistry
import io.github.magisk317.mipush.hook.fakedevice.compat.ModuleProcessPolicy
import io.github.magisk317.xposed.logging.XLog
import io.github.magisk317.xposed.logging.MagiskOtel

object FakeDevice {
    private const val TAG = "FakeDevice"

    private fun createPipelineHook(pipelineId: HookPipelineId): IFakeDevice {
        return when (pipelineId) {
            HookPipelineId.COMMON -> Common()
            HookPipelineId.ALIPAY -> Alipay()
            HookPipelineId.DOUYIN -> DouYin()
            HookPipelineId.QQ -> QQ()
            HookPipelineId.XGPUSH -> XGPush()
            HookPipelineId.HUAWEI_HMS -> HuaweiHmsPush()
            HookPipelineId.VIVO_PUSH -> VivoPush()
            HookPipelineId.OPPO_HEYTAP -> OppoHeytapPush()
            HookPipelineId.MEIZU_PUSH -> MeizuPush()
            HookPipelineId.JPUSH -> JPush()
            HookPipelineId.ALI_AGOO_ACCS -> AliAgooAccs()
            HookPipelineId.UMENG_PUSH -> UmengPush()
            HookPipelineId.PINDUODUO -> PinDuoDuo()
            HookPipelineId.MIPUSH_COMPONENT_VISIBILITY -> MiPushComponentVisibility()
            HookPipelineId.FAKE_MIUI_ONLY -> FakeMiuiOnly()
            HookPipelineId.COOLAPK -> CoolApk()
        }
    }

    fun fake(lpparam: LoadParam) {
        val packageName = lpparam.packageName.orEmpty()
        val processName = lpparam.processName.orEmpty()
        fun emit(result: String, reason: String, statusOk: Boolean = true, pipelineCount: Int? = null) {
            val attrs = mutableMapOf(
                "result" to result,
                "duration_ms" to "0",
                "process" to "hook",
                "stage" to "fake_device",
                "reason" to reason,
            )
            if (packageName.isNotBlank()) attrs["target_package"] = packageName
            if (pipelineCount != null) attrs["found_count"] = pipelineCount.toString()
            MagiskOtel.event(name = "hook.load", attributes = attrs, statusOk = statusOk)
        }
        XLog.d(TAG, "fake() called with: packageName = $packageName, processName = $processName")
        if (packageName == "com.google.android.webview") {
            XLog.d(TAG, "fake() called, ignore $packageName")
            emit(result = "skip", reason = "webview")
            return
        }
        if (processName.isBlank()) {
            XLog.w(TAG, "skip fake() for package without processName: $packageName")
            emit(result = "skip", reason = "blank_process")
            return
        }
        // A third-party package context loaded inside a system process reports that package as
        // its packageName (issue #159: system_server hosting com.taobao.taobao), so the process
        // name is the only reliable gate keeping the whole fake-device pipeline -- property
        // spoofing, component visibility, provider gates -- out of system_server.
        if (ModuleProcessPolicy.isSystemProcessName(processName)) {
            XLog.d(TAG, "skip fake() inside system process: $packageName in process=$processName")
            emit(result = "skip", reason = "system_process")
            return
        }

        // Generic provider compatibility follows the loaded MiPush capability, independently of
        // the optional package profile.
        if (ModuleCompatRegistry.shouldInstallGenericProviderGate(lpparam.classLoader)) {
            DouyinMiuiGateHook.install(lpparam)
        }

        val profile = ModuleCompatRegistry.resolveProfile(packageName, processName, lpparam.classLoader)
        if (profile == null) {
            XLog.d(TAG, "skip fake() without profile for $packageName in process=$processName")
            emit(result = "skip", reason = "no_profile")
            return
        }
        // The pipeline install used to bypass ModuleProcessPolicy entirely: only
        // ForceMiPushRegister consulted it, so denied and unrelated processes still received the
        // full identity pipeline. Gate the install on the same policy as registration.
        if (!ModuleProcessPolicy.shouldHandleProcess(profile, packageName, processName)) {
            XLog.d(TAG, "skip fake() for disallowed process: $packageName in process=$processName")
            emit(result = "skip", reason = "process_policy")
            return
        }
        if (profile.isAutoDetected) {
            XLog.i(
                TAG,
                "auto-detected MiPush compat profile for $packageName in process=$processName " +
                    "pipelines=${profile.hookPipelines.joinToString()}"
            )
        }

        // Registration-only profiles still need the runtime registration hook.
        ForceMiPushRegister.hook(lpparam, profile)

        val pipelines = profile.hookPipelines
        if (pipelines.isEmpty()) {
            XLog.d(TAG, "registration-only profile active for $packageName in process=$processName")
            emit(result = "ok", reason = "registration_only", pipelineCount = 0)
            return
        }

        val skipPropertySpoofing =
            android.os.Build.BRAND.equals("Xiaomi", ignoreCase = true) ||
                android.os.Build.MANUFACTURER.equals("Xiaomi", ignoreCase = true)
        if (skipPropertySpoofing) {
            XLog.i(
                TAG,
                "Zygisk spoofing detected (or native Xiaomi device) for $packageName; " +
                    "skipping identity properties while retaining class and vendor gates",
            )
        }

        LegacyHuaweiSignatureCompat.hook(lpparam)
        val distinctPipelines = pipelines.distinct()
        distinctPipelines.forEach { pipelineId ->
            runCatching {
                val pipeline = createPipelineHook(pipelineId)
                when {
                    skipPropertySpoofing && pipelineId == HookPipelineId.FAKE_MIUI_ONLY -> {
                        XLog.d(TAG, "skip property-only pipeline for Xiaomi identity: $pipelineId")
                    }
                    skipPropertySpoofing && pipeline is Common -> {
                        pipeline.fakeWithoutPropertySpoofing(lpparam)
                    }
                    else -> pipeline.fake(lpparam)
                }
            }.onFailure { throwable ->
                XLog.w(
                    TAG,
                    "pipeline failed pkg=$packageName process=$processName " +
                        "pipeline=$pipelineId error=${throwable.javaClass.simpleName}: ${throwable.message}",
                )
            }
        }
        emit(
            result = "ok",
            reason = if (skipPropertySpoofing) "xiaomi_identity_skip" else "pipelines_installed",
            pipelineCount = distinctPipelines.size,
        )
    }
}

/** [BaseHook] adapter for [FakeDevice] to participate in the hook dispatch list. */
class FakeDeviceHook : BaseHook() {
    // FakeDevice.fake() loads target classes and installs process-wide probes; doing that inside
    // LoadedApk.createAppFactory deadlocks on class init while the framework holds its lock.
    override fun deferUntilPackageReady(): Boolean = true

    override fun onLoadPackage(param: LoadParam) {
        if (param.processName.isBlank()) return
        if (param.packageName == "android" || param.packageName == "system") return
        if (ModuleProcessPolicy.isSystemProcessName(param.processName)) {
            XLog.d(TAG, "skip fake device hooks inside system process: ${param.processName}")
            return
        }
        runCatching {
            FakeDevice.fake(param)
        }.onFailure { throwable ->
            XLog.w(
                TAG,
                "FakeDevice skipped pkg=${param.packageName} process=${param.processName} " +
                    "error=${throwable.javaClass.simpleName}: ${throwable.message}",
                )
            }
    }

    private companion object {
        private const val TAG = "FakeDevice"
    }
}
