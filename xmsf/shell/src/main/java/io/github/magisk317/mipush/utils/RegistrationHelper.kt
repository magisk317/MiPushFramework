package io.github.magisk317.mipush.utils

import io.github.magisk317.mipush.common.utils.logD
import io.github.magisk317.mipush.common.utils.logE
import io.github.magisk317.mipush.common.utils.logI
import io.github.magisk317.mipush.common.utils.logV
import io.github.magisk317.mipush.common.utils.logW

import android.content.Context
import android.content.Intent
import io.github.magisk317.mipush.platform.support.XMPushUtils
import io.github.magisk317.mipush.common.compat.PackageManagerCompatBridge
import com.xiaomi.push.sdk.MyPushMessageHandler
import com.xiaomi.push.service.PushConstants
import com.xiaomi.xmpush.thrift.NotificationType
import com.xiaomi.xmpush.thrift.PushMetaInfo
import com.xiaomi.xmpush.thrift.XmPushActionContainer
import io.github.magisk317.mipush.common.Constants
import android.content.pm.PackageManager
import com.xiaomi.xmpush.thrift.XmPushActionNotification
import io.github.magisk317.mipush.platform.support.AppRootAccessFacade
import io.github.magisk317.mipush.common.utils.Utils
import io.github.magisk317.xposed.logging.MagiskOtel
import io.github.magisk317.mipush.runtime.android.AndroidPushRuntime
import io.github.magisk317.mipush.runtime.core.registration.ForceRegisterPlan
import io.github.magisk317.mipush.runtime.core.registration.RegistrationComponentInfo
import io.github.magisk317.mipush.runtime.core.registration.RegistrationComponentPolicy
import io.github.magisk317.mipush.runtime.store.db.EventDb
import io.github.magisk317.mipush.runtime.store.kmp.EventRowResultType
import io.github.magisk317.mipush.runtime.store.event.type.RegistrationType
import io.github.magisk317.mipush.runtime.service.RegistrationRecordDeduper
import kotlinx.coroutines.runBlocking
import io.github.magisk317.mipush.runtime.android.observeRegistrationRequest
import io.github.magisk317.mipush.common.logging.StableLogTag
import io.github.magisk317.mipush.common.logging.CompanionLogSupport

@StableLogTag
class RegistrationHelper(
    private val context: Context,
    private val packageName: String
) {
    fun removeMiPushData(userId: Int = 0): Boolean {
        val paths = listOf(
            "/data/user/$userId/$packageName/shared_prefs/mipush*.xml",
            "/data_mirror/data_ce/null/$userId/$packageName/shared_prefs/mipush*.xml",
            "/data/user/$userId/$packageName/files/keva/repo/mipush",
            "/data/user/$userId/$packageName/files/keva/repo/mipush*",
            "/data_mirror/data_ce/null/$userId/$packageName/files/keva/repo/mipush",
            "/data_mirror/data_ce/null/$userId/$packageName/files/keva/repo/mipush*",
        ).joinToString(" ")
        val result = AppRootAccessFacade.runRootCommand(
            "rm -rf $(ls -1 $paths 2> /dev/null)"
        )
        logI("remove mipush data for $packageName user=$userId success=${result.isSuccess}")
        return result.isSuccess
    }

    fun deleteRegistrationInfoAndRetryForceRegister() {
        removeMiPushData()
        MyPushMessageHandler.launchApp(context, createForceRegisterMessage(packageName))
        tryForceRegister(packageName)
    }

    companion object : CompanionLogSupport {
        override val logTag = "RegistrationHelper"

        private const val ROOT_FORCE_REGISTER_LAUNCH_TIMEOUT_MS = 5_000L
        @JvmStatic
        fun classifyForceRegisterPlan(
            packageName: String,
            serviceNames: Set<String>,
            receiverNames: Set<String>
        ): ForceRegisterPlan = RegistrationComponentPolicy.classifyForceRegisterPlan(
            packageName = packageName,
            serviceNames = serviceNames,
            receiverNames = receiverNames
        )

        @JvmStatic
        fun classifyDisplayTypeReason(
            serviceNames: Set<String>,
            receiverNames: Set<String>
        ): String = RegistrationComponentPolicy.classifyDisplayTypeReason(
            serviceNames = serviceNames,
            receiverNames = receiverNames
        )

        internal fun resolveForceRegisterPlan(
            packageName: String,
            serviceInfos: Set<RegistrationComponentInfo>,
            receiverInfos: Set<RegistrationComponentInfo>,
            sourcePackageName: String
        ): ForceRegisterPlan = RegistrationComponentPolicy.resolveForceRegisterPlan(
            packageName = packageName,
            serviceInfos = serviceInfos,
            receiverInfos = receiverInfos,
            sourcePackageName = sourcePackageName
        )

        @JvmStatic
        fun inspectForceRegisterPlan(packageName: String): ForceRegisterPlan {
            val app = Utils.getApplication()
                ?: return ForceRegisterPlan(packageName, false, "application_unavailable", emptySet(), emptySet(), emptySet())
            val packageInfo = try {
                PackageManagerCompatBridge.getPackageInfo(
                    app.packageManager,
                    packageName,
                    PackageManager.GET_SERVICES or PackageManager.GET_RECEIVERS
                )
            } catch (_: PackageManager.NameNotFoundException) {
                null
            } ?: return ForceRegisterPlan(packageName, false, "package_not_found", emptySet(), emptySet(), emptySet())
            val serviceInfos = packageInfo.services
                ?.mapNotNull { info ->
                    info.name?.let {
                        RegistrationComponentInfo(
                            name = it,
                            enabled = info.enabled,
                            exported = info.exported
                        )
                    }
                }
                ?.toSet()
                ?: emptySet()
            val receiverInfos = packageInfo.receivers
                ?.mapNotNull { info ->
                    info.name?.let {
                        RegistrationComponentInfo(
                            name = it,
                            enabled = info.enabled,
                            exported = info.exported
                        )
                    }
                }
                ?.toSet()
                ?: emptySet()
            return resolveForceRegisterPlan(
                packageName = packageName,
                serviceInfos = serviceInfos,
                receiverInfos = receiverInfos,
                sourcePackageName = app.packageName
            )
        }

        @JvmStatic
        fun tryForceRegisterFallback(packageName: String): Boolean {
            val plan = inspectForceRegisterPlan(packageName)
            if (!plan.supportsReceiverFallback && !plan.supportsServiceDispatch && plan.bridgeCandidates.isEmpty()) {
                logW("skip force register fallback for $packageName: ${plan.summary()}")
                runBlocking {
                    EventDb.insertEventAsync(
                        EventRowResultType.DENY_DISABLED,
                        RegistrationType("force_register_fallback_unsupported", packageName, null),
                    )
                }
                emitHelperRegister(
                    result = "skip",
                    reason = "unsupported_fallback",
                    packageName = packageName,
                    stage = "force_helper_fallback",
                )
                return false
            }
            val msgBytes = runCatching {
                XMPushUtils.packToBytes(createForceRegisterMessage(packageName))
            }.getOrNull() ?: run {
                emitHelperRegister(
                    result = "error",
                    reason = "pack_failed",
                    packageName = packageName,
                    stage = "force_helper_fallback",
                    statusOk = false,
                )
                return false
            }
            
            val dispatched = XMPushUtils.dispatchForceRegister(Utils.getApplication() ?: return false, packageName, msgBytes)
            if (dispatched) {
                AndroidPushRuntime.observeRegistrationRequest(
                    packageName,
                    "RegistrationHelper.tryForceRegisterFallback",
                    "force_trigger_fallback",
                    androidUserId = Utils.requireValidUserId(Utils.myUserId()),
                )
                RegistrationRecordDeduper.markRecorded(packageName)
                runBlocking {
                    EventDb.insertEventAsync(EventRowResultType.OK, RegistrationType("force_trigger_fallback", packageName, null))
                }
                logI("force register fallback for $packageName dispatched")
                emitHelperRegister(
                    result = "ok",
                    reason = "force_trigger_fallback",
                    packageName = packageName,
                    stage = "force_helper_fallback",
                )
            } else {
                logW("force register fallback for $packageName failed")
                runBlocking {
                    EventDb.insertEventAsync(
                        EventRowResultType.DENY_DISABLED,
                        RegistrationType("force_register_fallback_dispatch_failed", packageName, null),
                    )
                }
                emitHelperRegister(
                    result = "error",
                    reason = "dispatch_failed_fallback",
                    packageName = packageName,
                    stage = "force_helper_fallback",
                    statusOk = false,
                )
            }
            return dispatched
        }

        @JvmStatic
        fun tryForceRegister(packageName: String): Boolean {
            val app = Utils.getApplication() ?: return false
            val plan = inspectForceRegisterPlan(packageName)
            // Broadcast-first delivery (aligned with upstream tryForceRegister) also lands in a
            // manifest-declared receiver, so a receiver-only app is a valid force-register target.
            // Only apps with neither service nor receiver nor bridge candidates are hopeless.
            if (!plan.supportsServiceDispatch && !plan.supportsReceiverFallback && plan.bridgeCandidates.isEmpty()) {
                runBlocking {
                    EventDb.insertEventAsync(
                        EventRowResultType.DENY_DISABLED,
                        RegistrationType("force_register_service_unsupported", packageName, null),
                    )
                }
                emitHelperRegister(
                    result = "skip",
                    reason = "unsupported_service",
                    packageName = packageName,
                    stage = "force_helper",
                )
                throw UnsupportedOperationException("force register unsupported for $packageName: ${plan.summary()}")
            }

            val container = createForceRegisterMessage(packageName)
            val msgBytes = XMPushUtils.packToBytes(container)

            val dispatched = XMPushUtils.dispatchForceRegister(app, packageName, msgBytes)
            if (dispatched) {
                AndroidPushRuntime.observeRegistrationRequest(
                    packageName,
                    "RegistrationHelper.tryForceRegister",
                    "force_trigger",
                    androidUserId = Utils.requireValidUserId(Utils.myUserId()),
                )
                RegistrationRecordDeduper.markRecorded(packageName)
                runBlocking {
                    EventDb.insertEventAsync(EventRowResultType.OK, RegistrationType("force_trigger", packageName, null))
                }
                logI("force register for $packageName dispatched")
                emitHelperRegister(
                    result = "ok",
                    reason = "force_trigger",
                    packageName = packageName,
                    stage = "force_helper",
                )
            } else {
                logW("force register for $packageName failed to dispatch")
                runBlocking {
                    EventDb.insertEventAsync(
                        EventRowResultType.DENY_DISABLED,
                        RegistrationType("force_register_dispatch_failed", packageName, null),
                    )
                }
                emitHelperRegister(
                    result = "error",
                    reason = "dispatch_failed",
                    packageName = packageName,
                    stage = "force_helper",
                    statusOk = false,
                )
            }
            return dispatched
        }


        private fun emitHelperRegister(
            result: String,
            reason: String,
            packageName: String,
            stage: String,
            statusOk: Boolean = true,
        ) {
            MagiskOtel.event(
                name = "push.register",
                attributes = mapOf(
                    "result" to result,
                    "duration_ms" to "0",
                    "process" to "xmsf",
                    "stage" to stage,
                    "reason" to reason,
                    "target_package" to packageName,
                ),
                statusOk = statusOk,
            )
        }

        @JvmStatic
        fun createForceRegisterMessage(packageName: String): XmPushActionContainer {
            val id = "fake_expired_${packageName}_${System.currentTimeMillis()}"
            val regIdExpiredNotification = XmPushActionNotification().apply {
                type = NotificationType.RegIdExpired.value
                setId(id)
            }
            val metaInfo = PushMetaInfo().apply { setId(id) }
            val regIdExpiredContainer = XMPushUtils.packToContainer(regIdExpiredNotification, packageName)
            regIdExpiredContainer.metaInfo = metaInfo
            return regIdExpiredContainer
        }

        /**
         * Root ActivityManager pull-up for force-register. The xmsf process launching activities
         * itself is subject to Android's background-launch policy, while root's `am start -W` is
         * not, and it reports whether the launch actually happened. Shared with the Manager
         * gateway so manual repair and expired-registration auto recovery run one command pair.
         */
        @JvmStatic
        fun rootLaunchForForceRegister(context: Context, packageName: String): Boolean {
            val launchIntent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return false
            val component = launchIntent.component?.flattenToShortString() ?: return false
            val userId = Utils.requireValidUserId(Utils.myUserId())
            val enable = AppRootAccessFacade.runRootCommand(
                "pm enable --user $userId ${shellQuoteRootArgument(packageName)}",
                timeoutMs = ROOT_FORCE_REGISTER_LAUNCH_TIMEOUT_MS,
            )
            if (!enable.isSuccess) {
                logW("force register root launch: pm enable failed pkg=$packageName exitCode=${enable.exitCode}")
            }
            val result = AppRootAccessFacade.runRootCommand(
                "am start --user $userId -W -n ${shellQuoteRootArgument(component)}",
                timeoutMs = ROOT_FORCE_REGISTER_LAUNCH_TIMEOUT_MS,
            )
            val output = (result.stdoutText + "\n" + result.stderrText).trim()
            val failed = output.contains("Error", ignoreCase = true) ||
                output.contains("Exception", ignoreCase = true)
            logI(
                "force register root launch pkg=$packageName component=$component " +
                    "success=${result.isSuccess && !failed} exitCode=${result.exitCode} " +
                    "timedOut=${result.timedOut}",
            )
            return result.isSuccess && !failed
        }

        private fun shellQuoteRootArgument(value: String): String =
            "'" + value.replace("'", "'\"'\"'") + "'"

        /**
         * Thaw/pull a target package to the foreground for force-register, aligned with upstream
         * MyPushMessageHandler.launchApp(). Kept here (utils shim) so the xmsf/shell app layer no
         * longer imports the Xiaomi SDK directly. See scripts/module_boundary_baseline.txt.
         */
        @JvmStatic
        fun launchAppForForceRegister(context: Context, packageName: String) {
            MyPushMessageHandler.launchApp(context, createForceRegisterMessage(packageName))
        }
    }
}
