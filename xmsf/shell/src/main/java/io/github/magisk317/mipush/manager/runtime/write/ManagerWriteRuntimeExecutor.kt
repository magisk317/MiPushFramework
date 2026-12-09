package io.github.magisk317.mipush.manager.runtime.write

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.Process
import com.highcapable.anip.sdk.Anip
import io.github.magisk317.mipush.app.di.AppDependencies
import io.github.magisk317.mipush.common.ACTION_PREF_CHANGED
import io.github.magisk317.mipush.common.ACTION_PREF_CHANGED_KEY
import io.github.magisk317.mipush.common.ACTION_PREF_CHANGED_PACKAGE
import io.github.magisk317.mipush.common.ACTION_PREF_CHANGED_USER_ID
import io.github.magisk317.mipush.common.NATIVE_LIVE_UPDATE_ENABLED_KEY
import io.github.magisk317.mipush.common.SYSTEM_APP_ICON_PACK_KEY
import io.github.magisk317.mipush.common.THIRD_PARTY_ICON_PACK_KEY
import io.github.magisk317.mipush.common.COLOR_STATUS_BAR_ICON_KEY
import io.github.magisk317.mipush.common.ENABLE_ANALYTICS_KEY
import io.github.magisk317.mipush.common.KEEPALIVE_PREF_STANDBY_BYPASS
import io.github.magisk317.mipush.common.KEEPALIVE_PREF_OOM_ADJ
import io.github.magisk317.mipush.common.KEEPALIVE_PREF_ANTI_KILL
import io.github.magisk317.mipush.common.ISLAND_PREF_TIMEOUT
import io.github.magisk317.mipush.common.ISLAND_PREF_SHOW_ORIGINAL_NOTIFICATION
import io.github.magisk317.mipush.common.ISLAND_PREF_SHOW_NOTIFICATION
import io.github.magisk317.mipush.common.ISLAND_PREF_FOCUS_NOTIF
import io.github.magisk317.mipush.common.ISLAND_PREF_FIRST_FLOAT
import io.github.magisk317.mipush.common.ISLAND_PREF_ENABLED
import io.github.magisk317.mipush.common.ISLAND_PREF_ENABLE_FLOAT
import io.github.magisk317.mipush.data.PreferenceRepository
import io.github.magisk317.mipush.manager.application.ManagerApplicationGateway
import io.github.magisk317.mipush.manager.application.ManagerForceRegisterResult
import io.github.magisk317.mipush.manager.application.ManagerEvent
import io.github.magisk317.mipush.manager.application.MockReplayOutcome
import io.github.magisk317.mipush.manager.application.ManagerEventGateway
import io.github.magisk317.mipush.manager.application.ManagerPermissionGateway
import io.github.magisk317.mipush.manager.application.ManagerDualAppInstallationResult
import io.github.magisk317.mipush.manager.application.ManagerXSpaceRepairStage
import io.github.magisk317.mipush.manager.application.ManagerRuntimeActions
import io.github.magisk317.mipush.manager.runtime.read.toManagerApplication
import io.github.magisk317.mipush.manager.runtime.read.toStoredApplicationSnapshot
import io.github.magisk317.mipush.runtime.store.db.RegisteredApplicationDb
import io.github.magisk317.mipush.runtime.android.PackageRegistrationGuard
import io.github.magisk317.mipush.manager.application.ManagerLogGateway
import io.github.magisk317.mipush.manager.application.ManagerNotificationChannelCommandGateway
import io.github.magisk317.mipush.manager.api.ManagerProtocol
import io.github.magisk317.mipush.manager.api.ManagerWriteRequestDto
import io.github.magisk317.mipush.manager.api.ManagerWriteResultDto
import io.github.magisk317.mipush.service.ForegroundHelper
import io.github.magisk317.mipush.platform.support.Global
import io.github.magisk317.mipush.common.utils.logI
import io.github.magisk317.mipush.common.utils.Utils
import io.github.magisk317.mipush.utils.LogUtils
import kotlinx.coroutines.runBlocking
import io.github.magisk317.xposed.logging.MagiskOtel
import java.security.MessageDigest

import io.github.magisk317.mipush.common.logging.StableLogTag

@StableLogTag
class ManagerWriteRuntimeExecutor(
    private val context: Context,
    private val preferenceRepository: PreferenceRepository,
    private val applicationGateway: ManagerApplicationGateway,
    private val eventGateway: ManagerEventGateway,
    private val runtimeActions: ManagerRuntimeActions,
    private val permissionGateway: ManagerPermissionGateway,
    private val logGateway: ManagerLogGateway,
    private val notificationGateway: ManagerNotificationChannelCommandGateway,
    private val idempotencyStore: ManagerWriteIdempotencyStore = ManagerWriteIdempotencyStore(),
) {

    private companion object {
        const val ICON_LIBRARY_PAGE_SIZE = 200
    }
    constructor(context: Context) : this(
        context = context,
        preferenceRepository = AppDependencies.get(context),
        applicationGateway = AppDependencies.get(context),
        eventGateway = AppDependencies.get(context),
        runtimeActions = AppDependencies.get(context),
        permissionGateway = AppDependencies.get(context),
        logGateway = AppDependencies.get(context),
        notificationGateway = AppDependencies.get(context),
    )

    fun execute(request: ManagerWriteRequestDto): ManagerWriteResultDto {
        val requestFingerprint = requestFingerprint(request)
        when (val begin = idempotencyStore.begin(request.requestId, requestFingerprint)) {
            is ManagerWriteIdempotencyStore.BeginResult.Duplicate -> {
                emitWrite(request, begin.result, duplicate = true)
                return begin.result
            }
            is ManagerWriteIdempotencyStore.BeginResult.Rejected -> {
                emitWrite(request, begin.result, duplicate = false)
                return begin.result
            }
            ManagerWriteIdempotencyStore.BeginResult.Execute -> Unit
        }
        return try {
            val startedAt = System.nanoTime()
            val result = runCatching { runBlocking { dispatch(request) } }.getOrElse {
                failed(request.requestId, "runtime_operation_failed")
            }
            idempotencyStore.complete(result, requestFingerprint)
            emitWrite(request, result, duplicate = false, startedAt = startedAt)
            result
        } catch (@Suppress("TooGenericExceptionCaught") error: Throwable) {
            idempotencyStore.abort(request.requestId)
            MagiskOtel.event(
                name = "push.manager",
                attributes = mapOf(
                    "result" to "error",
                    "duration_ms" to "0",
                    "process" to "main",
                    "stage" to "write",
                    "reason" to "aborted",
                    "operation" to request.operation.ifBlank { "unknown" },
                    "error_class" to error.javaClass.simpleName,
                ),
                statusOk = false,
            )
            throw error
        }
    }

    private fun requestFingerprint(request: ManagerWriteRequestDto): String {
        val canonical = buildString {
            append(request.schemaVersion).append('|')
            append(request.operation).append('|')
            append(request.packageName).append('|')
            append(request.userId).append('|')
            append(request.eventId).append('|')
            append(request.intArgument).append('|')
            append(request.longArgument).append('|')
            append(request.booleanArgument).append('|')
            append(request.argument)
        }
        return MessageDigest.getInstance("SHA-256")
            .digest(canonical.toByteArray(Charsets.UTF_8))
            .joinToString("") { byte -> "%02x".format(byte) }
    }

    private fun emitWrite(
        request: ManagerWriteRequestDto,
        result: ManagerWriteResultDto,
        duplicate: Boolean,
        startedAt: Long = System.nanoTime(),
    ) {
        val durationMs = ((System.nanoTime() - startedAt) / 1_000_000L).coerceAtLeast(0L)
        val statusOk = result.status == ManagerProtocol.WRITE_STATUS_SUCCESS ||
            result.status == ManagerProtocol.WRITE_STATUS_DUPLICATE
        val resultToken = managerWriteResultToken(result.status, result.details)
        MagiskOtel.event(
            name = "push.manager",
            attributes = mapOf(
                "result" to resultToken,
                "duration_ms" to durationMs.toString(),
                "process" to "main",
                "component" to "manager",
                "stage" to if (duplicate) "duplicate" else "write",
                "reason" to result.details.ifBlank { result.status }.take(64),
                "operation" to request.operation.ifBlank { "unknown" },
            ),
            statusOk = statusOk,
        )
    }

    private suspend fun dispatch(request: ManagerWriteRequestDto): ManagerWriteResultDto =
        when (request.operation) {
            ManagerProtocol.WRITE_OP_UPDATE_APPLICATION -> updateApplication(request)
            ManagerProtocol.WRITE_OP_SET_NATIVE_LIVE_UPDATE -> setNativeLiveUpdate(request)
            ManagerProtocol.WRITE_OP_LAUNCH_TARGET_FORCE_REGISTER -> launchTargetAppAndForceRegister(request)
            ManagerProtocol.WRITE_OP_UNREGISTER_APPLICATION -> unregisterApplication(request)
            ManagerProtocol.WRITE_OP_SET_REGISTRATION_POLICY -> setRegistrationPolicy(request)
            ManagerProtocol.WRITE_OP_APPROVE_REGISTRATION -> approveRegistration(request)
            ManagerProtocol.WRITE_OP_DELETE_EVENT -> deleteEvent(request)
            ManagerProtocol.WRITE_OP_RESTORE_EVENT -> restoreEvent(request)
            ManagerProtocol.WRITE_OP_MOCK_MESSAGE -> mockMessage(request)
            ManagerProtocol.WRITE_OP_SET_DUAL_APP -> setDualApp(request)
            ManagerProtocol.WRITE_OP_QUERY_DUAL_APP -> queryDualApp(request)
            ManagerProtocol.WRITE_OP_GRANT_SILENT_PERMISSIONS -> grantSilentPermissions(request)
            ManagerProtocol.WRITE_OP_QUERY_USAGE_STATS -> queryUsageStats(request)
            ManagerProtocol.WRITE_OP_QUERY_LIVE_UPDATE_PERMISSION -> queryLiveUpdatePermission(request)
            ManagerProtocol.WRITE_OP_GRANT_LIVE_UPDATE_PERMISSION -> grantLiveUpdatePermission(request)
            ManagerProtocol.WRITE_OP_QUERY_ROOT -> queryRoot(request)
            ManagerProtocol.WRITE_OP_QUERY_ZYGISK_PACKAGES -> queryZygiskPackages(request)
            ManagerProtocol.WRITE_OP_SET_RUNTIME_BOOLEAN -> setRuntimeBoolean(request)
            ManagerProtocol.WRITE_OP_SET_RUNTIME_INT -> setRuntimeInt(request)
            ManagerProtocol.WRITE_OP_RESTART_RUNTIME -> restartRuntime(request)
            ManagerProtocol.WRITE_OP_REBOOT_DEVICE -> rebootDevice(request)
            ManagerProtocol.WRITE_OP_SET_XMPP_SERVER -> setXmppServer(request)
            ManagerProtocol.WRITE_OP_CLEAR_HISTORY -> clearHistory(request)
            ManagerProtocol.WRITE_OP_SET_RUNTIME_LOG_RETENTION -> {
                val days = request.intArgument.coerceAtLeast(1)
                preferenceRepository.setRuntimeLogRetentionDays(days)
                runtimeActions.setRuntimeLogRetentionDays(days)
                LogUtils.setRetentionDays(days)
                success(request.requestId, "runtime_log_retention:$days")
            }
            ManagerProtocol.WRITE_OP_START_FOREGROUND -> {
                runtimeActions.startMiPushServiceAsForegroundService(context)
                success(request.requestId, "foreground_started")
            }
            ManagerProtocol.WRITE_OP_XMPP_RECONNECT -> {
                if (runtimeActions.sendXmppReconnectRequest(context)) {
                    success(request.requestId, "xmpp_reconnect_requested")
                } else {
                    failed(request.requestId, "xmpp_reconnect_unavailable")
                }
            }
            ManagerProtocol.WRITE_OP_APPLY_EVENT_RETENTION -> {
                val days = request.intArgument.coerceAtLeast(1)
                preferenceRepository.setEventRetentionDays(days)
                runtimeActions.applyEventRetentionDays(days)
                success(request.requestId, "event_retention:$days")
            }
            ManagerProtocol.WRITE_OP_COUNT_EVENTS_BY_DAY -> countEventsByDay(request)
            ManagerProtocol.WRITE_OP_CLEAR_LOG_FOLDERS -> clearLogFolders(request)
            ManagerProtocol.WRITE_OP_DELETE_NOTIFICATION_CHANNEL -> deleteNotificationChannel(request)
            ManagerProtocol.WRITE_OP_REPAIR_XSPACE -> repairXSpace(request)
            ManagerProtocol.WRITE_OP_RESET_TOP_ACTIVITY_CACHE -> resetTopActivityCache(request)
            ManagerProtocol.WRITE_OP_GET_EVENT_CONTENT -> getEventContent(request)
            ManagerProtocol.WRITE_OP_GET_EVENT_JSON -> getEventJson(request)
            ManagerProtocol.WRITE_OP_FETCH_ICON_RESOURCES -> fetchIconResources(request)
            ManagerProtocol.WRITE_OP_GET_ICON_LIBRARY_PAGE -> getIconLibraryPage(request)
            ManagerProtocol.WRITE_OP_LOAD_ICON_BITMAP -> loadIconBitmap(request)
            else -> ManagerWriteResultDto(
                requestId = request.requestId,
                status = ManagerProtocol.WRITE_STATUS_UNSUPPORTED,
                details = "unsupported_operation",
            )
        }

    /**
     * Pulls the latest ANIP release bundle inside the runtime process so the icon cache used by
     * notification rendering is refreshed in place (bundled assets act only as the initial fallback).
     */
    private suspend fun fetchIconResources(request: ManagerWriteRequestDto): ManagerWriteResultDto =
        runCatching { Global.iconConfigurations().fetchLatest(context) }.fold(
            onSuccess = { fetchResult ->
                when (fetchResult.status) {
                    Anip.FetchResult.Status.UP_TO_DATE -> success(
                        request.requestId,
                        ManagerProtocol.WRITE_DETAIL_ICON_FETCH_UP_TO_DATE,
                    )
                    Anip.FetchResult.Status.SUCCESS -> success(
                        request.requestId,
                        "${ManagerProtocol.WRITE_DETAIL_ICON_FETCH_UPDATED}|${fetchResult.message.take(96)}",
                    )
                    else -> failed(
                        request.requestId,
                        "${ManagerProtocol.WRITE_DETAIL_ICON_FETCH_FAILED}|${fetchResult.message.take(96)}",
                    )
                }
            },
            onFailure = {
                failed(request.requestId, ManagerProtocol.WRITE_DETAIL_ICON_FETCH_FAILED)
            },
        )

    /**
     * Serves one page of the ANIP icon library metadata (package name, label, color, overlay)
     * from the runtime process. [ManagerWriteRequestDto.intArgument] carries the page offset.
     */
    private suspend fun getIconLibraryPage(request: ManagerWriteRequestDto): ManagerWriteResultDto =
        runCatching {
            val offset = request.intArgument.coerceAtLeast(0)
            val configurations = Global.iconConfigurations()
            val entries = configurations.libraryPage(context, offset, ICON_LIBRARY_PAGE_SIZE)
            val encoded = configurations.encodeLibraryPage(entries)
            logI("IconConfigurations: libraryPage reply offset=$offset page=${entries.size} payloadLen=${encoded.length} head=${encoded.take(120)}")
            "${ManagerProtocol.WRITE_DETAIL_ICON_LIBRARY_PAGE_OK}|$encoded"
        }.fold(
            onSuccess = { success(request.requestId, it) },
            onFailure = {
                logI("IconConfigurations: libraryPage failed: ${it.javaClass.simpleName}: ${it.message?.take(160)}")
                failed(request.requestId, "icon_library_page_failed|${it.javaClass.simpleName}: ${it.message?.take(96)}")
            },
        )

    /**
     * Serves the base64-encoded PNG of one ANIP icon. [ManagerWriteRequestDto.packageName]
     * selects the icon; details carry "icon_bitmap_ok|<base64>" on success.
     */
    private suspend fun loadIconBitmap(request: ManagerWriteRequestDto): ManagerWriteResultDto =
        runCatching { Global.iconConfigurations().iconBitmapBase64(context, request.packageName) }.fold(
            onSuccess = { encoded ->
                if (encoded == null) {
                    failed(request.requestId, ManagerProtocol.WRITE_DETAIL_ICON_BITMAP_MISSING)
                } else {
                    success(request.requestId, "${ManagerProtocol.WRITE_DETAIL_ICON_BITMAP_OK}|$encoded")
                }
            },
            onFailure = { failed(request.requestId, ManagerProtocol.WRITE_DETAIL_ICON_BITMAP_MISSING) },
        )

    private suspend fun updateApplication(request: ManagerWriteRequestDto): ManagerWriteResultDto {
        val packageName = request.packageName
        if (packageName.isBlank()) return failed(request.requestId, "missing_package_name")
        val runtimeUserId = Utils.requireValidUserId(Utils.myUserId())
        if (request.userId != runtimeUserId) {
            return failed(request.requestId, "application_user_mismatch")
        }
        val current = runCatching {
            RegisteredApplicationDb.getRegisteredApplication(packageName, runtimeUserId)
        }.getOrNull()
            ?: return failed(request.requestId, "application_not_found")
        val parts = request.argument.split(',')
        val updated = current.toStoredApplicationSnapshot().toManagerApplication(
            installed = null,
            lastReceiveTimeMs = 0L,
            locallyRegistered = false,
            fallbackToInstalledName = false,
            deriveAppNamePinYin = false,
        ).copy(
            type = parts.getOrNull(0)?.toIntOrNull() ?: current.type,
            blocked = parts.getOrNull(1)?.toBooleanStrictOrNull() ?: current.blocked,
            islandEnabled = parts.getOrNull(2)?.toBooleanStrictOrNull() ?: current.islandEnabled,
            islandFocusNotification = parts.getOrNull(3)?.toBooleanStrictOrNull()
                ?: current.islandFocusNotification,
            notificationOnRegister = parts.getOrNull(4)?.toBooleanStrictOrNull()
                ?: current.notificationOnRegister,
            clickFallbackEnabled = parts.getOrNull(5)?.toBooleanStrictOrNull()
                ?: current.clickFallbackEnabled,
            suppressWhenDisabled = parts.getOrNull(6)?.toBooleanStrictOrNull()
                ?: current.suppressWhenDisabled,
            countLimitExempt = parts.getOrNull(7)?.toBooleanStrictOrNull()
                ?: current.countLimitExempt,
        )
        applicationGateway.updateApplication(updated)
        return success(request.requestId, "application_updated")
    }

    private suspend fun setNativeLiveUpdate(request: ManagerWriteRequestDto): ManagerWriteResultDto {
        val packageName = request.packageName
        if (packageName.isBlank()) return failed(request.requestId, "missing_package_name")
        val runtimeUserId = Utils.requireValidUserId(Utils.myUserId())
        if (request.userId != runtimeUserId) {
            return failed(request.requestId, "application_user_mismatch")
        }
        val changed = PackageRegistrationGuard.withPackage(packageName, runtimeUserId) {
            RegisteredApplicationDb.setNativeLiveUpdateEnabled(
                pkg = packageName,
                enabled = request.booleanArgument,
                requestedUserId = runtimeUserId,
            )
        }
        if (!changed) return failed(request.requestId, "application_no_change")
        context.sendBroadcast(
            Intent(ACTION_PREF_CHANGED)
                .putExtra(ACTION_PREF_CHANGED_PACKAGE, packageName)
                .putExtra(ACTION_PREF_CHANGED_USER_ID, runtimeUserId)
                .putExtra(ACTION_PREF_CHANGED_KEY, NATIVE_LIVE_UPDATE_ENABLED_KEY),
        )
        return success(request.requestId, "native_live_update_updated")
    }

    private suspend fun launchTargetAppAndForceRegister(
        request: ManagerWriteRequestDto,
    ): ManagerWriteResultDto {
        val packageName = request.packageName.trim()
        if (packageName.isBlank()) return failed(request.requestId, "missing_package_name")
        val result = applicationGateway.launchTargetAppAndForceRegister(
            context = context,
            packageName = packageName,
            registeredType = request.intArgument,
        )
        val details = result.message.ifBlank { "force_register_completed" }
            .take(ManagerProtocol.MAX_LOG_EXPORT_DETAILS_LENGTH)
        return if (result.succeeded) {
            success(request.requestId, details)
        } else {
            failed(request.requestId, details)
        }
    }

    private suspend fun setRegistrationPolicy(request: ManagerWriteRequestDto): ManagerWriteResultDto {
        val packageName = request.packageName.trim()
        if (packageName.isBlank()) return failed(request.requestId, "missing_package_name")
        val result = applicationGateway.setRegistrationPolicy(context, packageName, request.intArgument)
        return if (result.succeeded) success(request.requestId, result.message) else failed(request.requestId, result.message)
    }

    private suspend fun approveRegistration(request: ManagerWriteRequestDto): ManagerWriteResultDto {
        val packageName = request.packageName.trim()
        if (packageName.isBlank()) return failed(request.requestId, "missing_package_name")
        val result = applicationGateway.approvePendingRegistration(context, packageName)
        return if (result.succeeded) success(request.requestId, result.message) else failed(request.requestId, result.message)
    }

    private suspend fun unregisterApplication(
        request: ManagerWriteRequestDto,
    ): ManagerWriteResultDto {
        val packageName = request.packageName.trim()
        if (packageName.isBlank()) return failed(request.requestId, "missing_package_name")
        val result = applicationGateway.unregisterApplication(
            context = context,
            packageName = packageName,
        )
        val details = result.message.ifBlank { "unregister_completed" }
            .take(ManagerProtocol.MAX_LOG_EXPORT_DETAILS_LENGTH)
        return if (result.succeeded) {
            success(request.requestId, details)
        } else {
            failed(request.requestId, details)
        }
    }

    private suspend fun deleteEvent(request: ManagerWriteRequestDto): ManagerWriteResultDto {
        val eventId = request.eventId ?: return failed(request.requestId, "missing_event_id")
        val deleted = eventGateway.deleteEvent(
            ManagerEvent(
                id = eventId,
                userId = request.userId,
                packageName = request.packageName,
                configOptions = emptySet(),
                channel = "",
                receiveDateMs = 0L,
                title = "",
                content = "",
            ),
        )
        return if (deleted) {
            success(request.requestId, "event_deleted", resultLong = eventId)
        } else {
            // Already absent is treated as success so retries stay idempotent.
            success(request.requestId, "event_already_absent", resultLong = eventId)
        }
    }



    private suspend fun setDualApp(request: ManagerWriteRequestDto): ManagerWriteResultDto {
        val result = permissionGateway.setDualAppEnabled(request.booleanArgument)
        val details = when (result.stage) {
            ManagerXSpaceRepairStage.COMPLETED -> ManagerProtocol.WRITE_DETAIL_DUAL_APP_COMPLETED
            ManagerXSpaceRepairStage.ROOT_MISSING -> ManagerProtocol.WRITE_DETAIL_DUAL_APP_ROOT_MISSING
            ManagerXSpaceRepairStage.PRIMARY_USER_REQUIRED ->
                ManagerProtocol.WRITE_DETAIL_DUAL_APP_PRIMARY_USER_REQUIRED
            ManagerXSpaceRepairStage.XSPACE_USER_NOT_FOUND -> ManagerProtocol.WRITE_DETAIL_DUAL_APP_XSPACE_MISSING
            ManagerXSpaceRepairStage.PARTIAL_FAILED -> ManagerProtocol.WRITE_DETAIL_DUAL_APP_PARTIAL_FAILED
        }
        logI(
            "set_dual_app enabled=${request.booleanArgument} stage=${result.stage} " +
                "details=${result.details} mapped=$details",
        )
        return if (result.stage == ManagerXSpaceRepairStage.COMPLETED) {
            success(request.requestId, details)
        } else {
            failed(request.requestId, details)
        }
    }

    private suspend fun queryDualApp(request: ManagerWriteRequestDto): ManagerWriteResultDto {
        return when (val result = permissionGateway.getDualAppInstallation()) {
            ManagerDualAppInstallationResult.Installed -> success(
                requestId = request.requestId,
                details = ManagerProtocol.WRITE_DETAIL_DUAL_APP_INSTALLED,
                resultLong = 1L,
            )
            ManagerDualAppInstallationResult.NotInstalled -> success(
                requestId = request.requestId,
                details = ManagerProtocol.WRITE_DETAIL_DUAL_APP_NOT_INSTALLED,
                resultLong = 0L,
            )
            is ManagerDualAppInstallationResult.Unavailable -> failed(
                request.requestId,
                result.reason,
            )
        }
    }

    private suspend fun grantSilentPermissions(request: ManagerWriteRequestDto): ManagerWriteResultDto {
        // intArgument: userId (0 primary, 999 dual, -1 auto).
        // packageName empty => both framework packages.
        // argument empty/"all" => full silent suite; otherwise a single appop string.
        val userArg = request.intArgument
        val packages = if (request.packageName.isBlank()) {
            listOf(
                io.github.magisk317.mipush.common.Constants.SERVICE_APP_NAME,
                io.github.magisk317.mipush.common.Constants.MANAGER_APP_NAME,
            )
        } else {
            listOf(request.packageName)
        }
        if (!permissionGateway.refreshRootAccessIfGranted()) {
            return failed(request.requestId, ManagerProtocol.WRITE_DETAIL_GRANT_SILENT_ROOT_MISSING)
        }
        val op = request.argument.trim()
        val ok = if (op.equals("deviceidle", ignoreCase = true)) {
            io.github.magisk317.mipush.platform.support.PermissionUtils.grantDeviceIdleWhitelistForFramework(
                userId = userArg,
                packages = packages,
            )
        } else if (op.isEmpty() || op.equals("all", ignoreCase = true)) {
            io.github.magisk317.mipush.platform.support.PermissionUtils.grantSilentPermissionsForFramework(
                userId = userArg,
                packages = packages,
            )
        } else {
            val users = if (userArg == io.github.magisk317.mipush.platform.support.PermissionUtils.USER_AUTO) {
                listOf(
                    io.github.magisk317.mipush.platform.support.PermissionUtils.USER_PRIMARY,
                    io.github.magisk317.mipush.platform.support.PermissionUtils.USER_XSPACE,
                )
            } else {
                listOf(userArg)
            }
            var any = false
            for (user in users) {
                for (pkg in packages) {
                    if (io.github.magisk317.mipush.platform.support.PermissionUtils.allowPermission(op, pkg, user)) {
                        any = true
                    }
                }
            }
            any
        }
        logI("grant_silent_permissions user=$userArg pkgs=$packages op=${op.ifBlank { "all" }} ok=$ok")
        return if (ok) {
            success(request.requestId, ManagerProtocol.WRITE_DETAIL_GRANT_SILENT_OK)
        } else {
            failed(request.requestId, ManagerProtocol.WRITE_DETAIL_GRANT_SILENT_FAILED)
        }
    }

    private fun queryLiveUpdatePermission(request: ManagerWriteRequestDto): ManagerWriteResultDto {
        val granted = io.github.magisk317.mipush.platform.support.PermissionUtils
            .hasLiveUpdatePublisherPermission(context)
        return success(
            requestId = request.requestId,
            details = if (granted) {
                ManagerProtocol.WRITE_DETAIL_LIVE_UPDATE_PERMISSION_GRANTED
            } else {
                ManagerProtocol.WRITE_DETAIL_LIVE_UPDATE_PERMISSION_MISSING
            },
            resultLong = if (granted) 1L else 0L,
        )
    }

    private suspend fun grantLiveUpdatePermission(request: ManagerWriteRequestDto): ManagerWriteResultDto {
        if (!permissionGateway.refreshRootAccessIfGranted()) {
            return failed(
                request.requestId,
                ManagerProtocol.WRITE_DETAIL_LIVE_UPDATE_PERMISSION_ROOT_MISSING,
            )
        }
        val granted = io.github.magisk317.mipush.platform.support.PermissionUtils
            .grantLiveUpdatePublisherPermission(
                context = context,
                userId = request.userId,
            )
        return if (granted) {
            success(
                request.requestId,
                ManagerProtocol.WRITE_DETAIL_LIVE_UPDATE_PERMISSION_GRANTED,
                resultLong = 1L,
            )
        } else {
            failed(
                request.requestId,
                ManagerProtocol.WRITE_DETAIL_LIVE_UPDATE_PERMISSION_MISSING,
            )
        }
    }

    private suspend fun queryRoot(request: ManagerWriteRequestDto): ManagerWriteResultDto {
        val available = resolveRootAccess(
            requestAuthorization = request.booleanArgument,
            refreshAccess = {
                io.github.magisk317.mipush.platform.support.PermissionUtils.refreshRootAccessIfGranted()
            },
            requestAccess = {
                io.github.magisk317.mipush.platform.support.PermissionUtils.requestRootAccess()
            },
        )
        return success(
            requestId = request.requestId,
            details = if (available) {
                ManagerProtocol.WRITE_DETAIL_ROOT_AVAILABLE
            } else {
                ManagerProtocol.WRITE_DETAIL_ROOT_MISSING
            },
            resultLong = if (available) 1L else 0L,
        )
    }

    private suspend fun queryUsageStats(request: ManagerWriteRequestDto): ManagerWriteResultDto {
        val packageName = request.packageName.trim()
        if (packageName.isBlank()) {
            return failed(request.requestId, "missing_package_name")
        }
        val allowed = permissionGateway.isUsageStatsAllowedByRoot(packageName)
        return success(
            requestId = request.requestId,
            details = if (allowed) "usage_stats_allowed" else "usage_stats_denied",
            resultLong = if (allowed) 1L else 0L,
        )
    }

    private suspend fun mockMessage(request: ManagerWriteRequestDto): ManagerWriteResultDto {
        val eventId = request.eventId ?: return failed(request.requestId, "missing_event_id")
        val outcome = eventGateway.mockMessage(
            ManagerEvent(
                id = eventId,
                userId = request.userId,
                packageName = request.packageName,
                configOptions = emptySet(),
                channel = "",
                receiveDateMs = request.longArgument,
                title = "",
                content = "",
                type = request.intArgument,
                // payload/regSec intentionally empty: runtime loads authoritative row by id.
            ),
        )
        return when (outcome) {
            MockReplayOutcome.PostedTarget -> success(
                request.requestId,
                ManagerProtocol.WRITE_DETAIL_MOCK_REPLAY_POSTED_TARGET,
                resultLong = eventId,
            )
            MockReplayOutcome.PostedLocalFallback -> success(
                request.requestId,
                ManagerProtocol.WRITE_DETAIL_MOCK_REPLAY_POSTED_LOCAL_FALLBACK,
                resultLong = eventId,
            )
            MockReplayOutcome.Dispatched -> success(
                request.requestId,
                ManagerProtocol.WRITE_DETAIL_MOCK_REPLAY_DISPATCHED,
                resultLong = eventId,
            )
            MockReplayOutcome.BlockedByPermission -> failed(
                request.requestId,
                ManagerProtocol.WRITE_DETAIL_MOCK_REPLAY_BLOCKED,
            )
            MockReplayOutcome.FailedChannelDisabled -> failed(
                request.requestId,
                ManagerProtocol.WRITE_DETAIL_MOCK_REPLAY_FAILED_CHANNEL_DISABLED,
            )
            MockReplayOutcome.FailedEventNotFound -> failed(
                request.requestId,
                ManagerProtocol.WRITE_DETAIL_MOCK_REPLAY_FAILED_EVENT_NOT_FOUND,
            )
            MockReplayOutcome.FailedPayloadMissing -> failed(
                request.requestId,
                ManagerProtocol.WRITE_DETAIL_MOCK_REPLAY_FAILED_PAYLOAD_MISSING,
            )
            MockReplayOutcome.FailedServiceNotReady -> failed(
                request.requestId,
                ManagerProtocol.WRITE_DETAIL_MOCK_REPLAY_FAILED_SERVICE_NOT_READY,
            )
            MockReplayOutcome.FailedAppNotInstalled -> failed(
                request.requestId,
                ManagerProtocol.WRITE_DETAIL_MOCK_REPLAY_FAILED_APP_NOT_INSTALLED,
            )
            MockReplayOutcome.FailedMissingRegSec -> failed(
                request.requestId,
                ManagerProtocol.WRITE_DETAIL_MOCK_REPLAY_FAILED_MISSING_REGSEC,
            )
            MockReplayOutcome.FailedNoReceiver -> failed(
                request.requestId,
                ManagerProtocol.WRITE_DETAIL_MOCK_REPLAY_FAILED_NO_RECEIVER,
            )
            MockReplayOutcome.Failed -> failed(
                request.requestId,
                ManagerProtocol.WRITE_DETAIL_MOCK_REPLAY_FAILED,
            )
        }
    }

    private suspend fun restoreEvent(request: ManagerWriteRequestDto): ManagerWriteResultDto {
        val eventId = request.eventId ?: return failed(request.requestId, "missing_event_id")
        val restored = eventGateway.restoreEvent(
            ManagerEvent(
                id = eventId,
                userId = request.userId,
                packageName = request.packageName,
                configOptions = emptySet(),
                channel = "",
                receiveDateMs = request.longArgument,
                title = "",
                content = request.argument,
                type = request.intArgument,
            ),
        )
        return if (restored != null) {
            success(request.requestId, "event_restored", resultLong = restored.id)
        } else {
            failed(request.requestId, "event_restore_failed")
        }
    }

    private suspend fun clearHistory(request: ManagerWriteRequestDto): ManagerWriteResultDto {
        val endExclusive = request.argument.toLongOrNull()
        val deleted = when {
            request.longArgument > 0L && endExclusive != null && endExclusive > request.longArgument ->
                eventGateway.clearHistoryInRange(request.longArgument, endExclusive)
            request.longArgument > 0L && request.argument.isBlank() ->
                eventGateway.clearHistoryBefore(request.longArgument)
            else -> {
                runtimeActions.clearHistory()
                0
            }
        }
        return success(
            requestId = request.requestId,
            details = "history_cleared",
            resultLong = deleted.toLong(),
        )
    }

    private suspend fun setXmppServer(request: ManagerWriteRequestDto): ManagerWriteResultDto {
        val host = request.argument.trim()
        runtimeActions.setXmppServer(context, host)
        return success(
            requestId = request.requestId,
            details = if (host.isEmpty()) "xmpp_server_reset" else "xmpp_server_set",
        )
    }


    private suspend fun setRuntimeBoolean(request: ManagerWriteRequestDto): ManagerWriteResultDto =
        ManagerRuntimePreferenceCommandSupport.setRuntimeBoolean(
            request = request,
            context = context,
            preferenceRepository = preferenceRepository,
            runtimeActions = runtimeActions,
            logInfo = ::logI,
        )

    private suspend fun setRuntimeInt(request: ManagerWriteRequestDto): ManagerWriteResultDto =
        ManagerRuntimePreferenceCommandSupport.setRuntimeInt(
            request = request,
            context = context,
            preferenceRepository = preferenceRepository,
            logInfo = ::logI,
        )

    private fun rebootDevice(request: ManagerWriteRequestDto): ManagerWriteResultDto =
        ManagerSystemActionCommandSupport.rebootDevice(request, ::logI)

    private fun restartRuntime(request: ManagerWriteRequestDto): ManagerWriteResultDto =
        ManagerSystemActionCommandSupport.restartRuntime(request, ::logI)


    private suspend fun countEventsByDay(request: ManagerWriteRequestDto): ManagerWriteResultDto {
        val counts = eventGateway.countEventsByDay()
        val encoded = counts.joinToString("\n") { "${it.day}:${it.count}" }
        val details = encoded.take(ManagerProtocol.MAX_LOG_EXPORT_DETAILS_LENGTH)
        return success(
            requestId = request.requestId,
            details = details.ifBlank { ManagerProtocol.WRITE_DETAIL_COUNT_EVENTS_BY_DAY_OK },
            resultLong = counts.size.toLong(),
        )
    }

    private suspend fun clearLogFolders(request: ManagerWriteRequestDto): ManagerWriteResultDto {
        val result = logGateway.clearLogFolders(context)
        return if (result.success) {
            success(
                requestId = request.requestId,
                details = result.details.ifBlank { ManagerProtocol.WRITE_DETAIL_CLEAR_LOG_FOLDERS_OK }
                    .take(ManagerProtocol.MAX_LOG_EXPORT_DETAILS_LENGTH),
            )
        } else {
            failed(
                request.requestId,
                result.details.ifBlank { ManagerProtocol.WRITE_DETAIL_CLEAR_LOG_FOLDERS_FAILED }
                    .take(ManagerProtocol.MAX_LOG_EXPORT_DETAILS_LENGTH),
            )
        }
    }

    private fun deleteNotificationChannel(request: ManagerWriteRequestDto): ManagerWriteResultDto {
        val packageName = request.packageName.trim()
        val channelId = request.argument.trim()
        if (packageName.isEmpty() || channelId.isEmpty()) {
            return failed(request.requestId, "missing_package_or_channel")
        }
        return if (notificationGateway.deleteNotificationChannel(packageName, channelId)) {
            success(request.requestId, ManagerProtocol.WRITE_DETAIL_DELETE_NOTIFICATION_CHANNEL_OK)
        } else {
            failed(request.requestId, ManagerProtocol.WRITE_DETAIL_DELETE_NOTIFICATION_CHANNEL_FAILED)
        }
    }

    private suspend fun repairXSpace(request: ManagerWriteRequestDto): ManagerWriteResultDto {
        val result = permissionGateway.repairXSpaceUserSupport()
        val details = when (result.stage) {
            ManagerXSpaceRepairStage.ROOT_MISSING -> ManagerProtocol.WRITE_DETAIL_DUAL_APP_ROOT_MISSING
            ManagerXSpaceRepairStage.PRIMARY_USER_REQUIRED ->
                ManagerProtocol.WRITE_DETAIL_DUAL_APP_PRIMARY_USER_REQUIRED
            ManagerXSpaceRepairStage.XSPACE_USER_NOT_FOUND -> ManagerProtocol.WRITE_DETAIL_DUAL_APP_XSPACE_MISSING
            ManagerXSpaceRepairStage.COMPLETED -> ManagerProtocol.WRITE_DETAIL_DUAL_APP_COMPLETED
            ManagerXSpaceRepairStage.PARTIAL_FAILED -> ManagerProtocol.WRITE_DETAIL_DUAL_APP_PARTIAL_FAILED
        }
        val status = if (result.stage == ManagerXSpaceRepairStage.COMPLETED) {
            ManagerProtocol.WRITE_STATUS_SUCCESS
        } else {
            ManagerProtocol.WRITE_STATUS_FAILED
        }
        return ManagerWriteResultDto(
            requestId = request.requestId,
            status = status,
            details = result.details.ifBlank { details }.take(ManagerProtocol.MAX_LOG_EXPORT_DETAILS_LENGTH),
            resultLong = if (result.xmsfInstalled) 1L else 0L,
        )
    }

    private suspend fun queryZygiskPackages(request: ManagerWriteRequestDto): ManagerWriteResultDto {
        val packages = runtimeActions.getZygiskSpoofPackages()
            ?: return failed(request.requestId, "zygisk_packages_unavailable")
        return success(request.requestId, packages.joinToString("\n"))
    }

    private suspend fun resetTopActivityCache(request: ManagerWriteRequestDto): ManagerWriteResultDto {
        runtimeActions.resetTopActivityCache()
        return success(request.requestId, ManagerProtocol.WRITE_DETAIL_RESET_TOP_ACTIVITY_CACHE_OK)
    }

    private suspend fun getEventContent(request: ManagerWriteRequestDto): ManagerWriteResultDto {
        val eventId = request.eventId ?: return failed(request.requestId, "missing_event_id")
        val content = eventGateway.getContent(
            ManagerEvent(
                id = eventId,
                userId = request.userId,
                packageName = request.packageName,
                configOptions = emptySet(),
                channel = "",
                receiveDateMs = request.longArgument,
                title = "",
                content = request.argument,
                type = request.intArgument,
            ),
        ) ?: return failed(request.requestId, "event_content_unavailable")
        return success(
            requestId = request.requestId,
            details = content.take(ManagerProtocol.MAX_LOG_EXPORT_DETAILS_LENGTH),
            resultLong = content.length.toLong(),
        )
    }

    private suspend fun getEventJson(request: ManagerWriteRequestDto): ManagerWriteResultDto {
        val eventId = request.eventId ?: return failed(request.requestId, "missing_event_id")
        val json = eventGateway.getJson(
            ManagerEvent(
                id = eventId,
                userId = request.userId,
                packageName = request.packageName,
                configOptions = emptySet(),
                channel = "",
                receiveDateMs = request.longArgument,
                title = "",
                content = request.argument,
                type = request.intArgument,
            ),
        ) ?: return failed(request.requestId, "event_json_unavailable")
        return success(
            requestId = request.requestId,
            details = json.take(ManagerProtocol.MAX_WRITE_DETAILS_LENGTH),
            resultLong = json.length.toLong(),
        )
    }

    private fun success(
        requestId: String,
        details: String,
        resultLong: Long = 0L,
    ) = ManagerWriteResultDto(
        requestId = requestId,
        status = ManagerProtocol.WRITE_STATUS_SUCCESS,
        details = details,
        resultLong = resultLong,
    )

    private fun failed(requestId: String, details: String) = ManagerWriteResultDto(
        requestId = requestId,
        status = ManagerProtocol.WRITE_STATUS_FAILED,
        details = details,
    )
}

// Manager probes and idempotent no-ops are control-plane outcomes, not message-delivery
// failures. Counting them as error inflated the service error rate and pinned daily reports
// to "attention" without any actionable regression.
internal fun managerWriteResultToken(status: String, details: String): String = when {
    details == "zygisk_packages_unavailable" -> "skip"
    details == "application_no_change" -> "skip"
    status == ManagerProtocol.WRITE_STATUS_SUCCESS -> "ok"
    status == ManagerProtocol.WRITE_STATUS_DUPLICATE -> "skip"
    status == ManagerProtocol.WRITE_STATUS_UNSUPPORTED -> "skip"
    else -> "error"
}

internal suspend fun resolveRootAccess(
    requestAuthorization: Boolean,
    refreshAccess: suspend () -> Boolean,
    requestAccess: suspend () -> Boolean,
): Boolean = refreshAccess() || (requestAuthorization && requestAccess())
