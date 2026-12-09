package io.github.magisk317.mipush.bridge

import android.app.Notification
import android.app.Service
import android.content.Context
import android.content.Intent
import com.xiaomi.channel.commonutils.logger.MyLog
import com.xiaomi.push.service.ConnectionStatus
import com.xiaomi.push.service.PushChannelState
import com.xiaomi.push.service.PushRegistrationState
import com.xiaomi.push.service.HostRefreshTargetsPlan
import com.xiaomi.push.service.HostRequestThrottlePlan
import com.xiaomi.push.service.HostRequestUrlsPlan
import com.xiaomi.push.service.IPendingPacketErrorNotifier
import com.xiaomi.push.service.IPendingPacketSender
import com.xiaomi.push.service.IPushNotificationHandler
import com.xiaomi.push.service.IPushRuntimeObserver
import com.xiaomi.push.service.MIPushAccount
import com.xiaomi.push.service.PushBindResultPlan
import com.xiaomi.push.service.PushBucketFetchPlan
import com.xiaomi.push.service.PushBucketReconnectPlan
import com.xiaomi.push.service.PushClientChangePlan
import com.xiaomi.push.service.PushChannelInfoUpdateResult
import com.xiaomi.push.service.PushChannelInfoUpdateTarget
import com.xiaomi.push.service.PushChannelOpenPlan
import com.xiaomi.push.service.PushCheckAlivePlan
import com.xiaomi.push.service.PushConnectionAttemptPlan
import com.xiaomi.push.service.PushConnectionListenerEvent
import com.xiaomi.push.service.PushConnectionStatusPlan
import com.xiaomi.push.service.PushGslbRequest
import com.xiaomi.push.service.PushKickPlan
import com.xiaomi.push.service.PushReconnectAttemptPlan
import com.xiaomi.push.service.PushReconnectState
import com.xiaomi.push.service.PushRedirectPlan
import com.xiaomi.push.service.PushServiceClosePlan
import com.xiaomi.push.service.PushServiceMiPushAppPlan
import com.xiaomi.push.service.PushServiceMiPushPayloadDispatchPlan
import com.xiaomi.push.service.PushServiceRegisterAppPlan
import com.xiaomi.push.service.PushServiceResetConnectionPlan
import com.xiaomi.push.service.PushSettingAppNotificationPermissionResult
import com.xiaomi.push.service.PushRegistrationPayloadRepairResult
import com.xiaomi.push.service.PushShortConnectionPlan
import com.xiaomi.push.service.PushShouldReconnectPlan
import com.xiaomi.push.service.PushSlimHandshakePlan
import com.xiaomi.push.service.PushSlimInboundPlan
import com.xiaomi.push.service.PushSlimPingPlan
import com.xiaomi.push.service.PushSlimPayloadPlan
import com.xiaomi.push.service.PushSlimWritePlan
import com.xiaomi.push.service.PushSocketFailurePlan
import com.xiaomi.push.service.PushSocketHostSelectionPlan
import com.xiaomi.push.service.PushClientsManager
import com.xiaomi.push.service.XMPushServiceCore
import com.xiaomi.slim.Blob
import com.xiaomi.smack.Connection
import com.xiaomi.smack.packet.Packet
import com.xiaomi.xmpush.thrift.XmPushActionContainer
import com.xiaomi.xmpush.thrift.XmPushActionNotification
import io.github.magisk317.mipush.subscribe.SubscribeChannelSyncCoordinator
import io.github.magisk317.mipush.runtime.android.AndroidPushRuntimeObservationAdapter
import io.github.magisk317.mipush.runtime.android.AndroidPushRuntimeRegistrationChannelObservationAdapter
import io.github.magisk317.mipush.runtime.android.AndroidPushRuntimeNotificationObservationAdapter
import io.github.magisk317.mipush.runtime.core.PushRuntimeObservationSink
import io.github.magisk317.mipush.runtime.core.PushRuntimeRegistrationChannelObservationSink
import io.github.magisk317.mipush.runtime.core.PushRuntimeNotificationObservationSink
import io.github.magisk317.xposed.logging.MagiskOtel
import java.lang.ref.WeakReference

class MiPushRuntimeObserverBridge(private val context: Context) : IPushRuntimeObserver {
    override fun onDiagnosticEvent(name: String, attributes: Map<String, String>, statusOk: Boolean) {
        MagiskOtel.event(name = name, attributes = attributes, statusOk = statusOk)
    }

    private val appContext: Context = context.applicationContext ?: context
    private val runtimeObservationSink: PushRuntimeObservationSink = AndroidPushRuntimeObservationAdapter
    private val runtimeRegistrationChannelObservationSink: PushRuntimeRegistrationChannelObservationSink =
        AndroidPushRuntimeRegistrationChannelObservationAdapter
    private val runtimeNotificationObservationSink: PushRuntimeNotificationObservationSink =
        AndroidPushRuntimeNotificationObservationAdapter
    private val observerState = MiPushRuntimeObserverState()
    private val connectionLifecycleAdapter = MiPushRuntimeConnectionLifecycleAdapter(
        context = context,
        appContext = appContext,
        state = observerState,
        runtimeObservationSink = runtimeObservationSink,
        channelObservationSink = runtimeRegistrationChannelObservationSink,
        publishConnectionStatus = { status ->
            io.github.magisk317.mipush.service.XMPushServiceLifecycleBridge.onConnectionStatusChanged(status)
        },
    )
    private val registrationExecutionAdapter = MiPushRuntimeRegistrationExecutionAdapter(
        appContext = appContext,
        observationSink = runtimeRegistrationChannelObservationSink,
    )
    private val messageNotificationExecutionAdapter = MiPushRuntimeMessageNotificationExecutionAdapter(
        appContext = appContext,
        notificationObservationSink = runtimeNotificationObservationSink,
    )

    private val channelClientObservationAdapter = MiPushRuntimeChannelClientObservationAdapter(
        observationSink = runtimeRegistrationChannelObservationSink,
    )

    private val accountExecutionAdapter = MiPushRuntimeAccountExecutionAdapter(
        observer = this,
    )

    private val accountClientCoordinator = MiPushRuntimeAccountClientCoordinator(
        observerState = observerState,
    )
    private val accountRecoveryCoordinator = MiPushRuntimeAccountRecoveryCoordinator(
        appContext = appContext,
        observerState = observerState,
        accountClientCoordinator = accountClientCoordinator,
        observer = this,
    )
    private val reconnectCoordinator = MiPushRuntimeReconnectCoordinator(
        appContext = appContext,
        observerState = observerState,
        accountClientCoordinator = accountClientCoordinator,
    )
    private val compatibilityAdapter = MiPushRuntimeCompatibilityAdapter(appContext)

    init {
        activeBridge = WeakReference(this)
        XMPushServiceCore.observer = this
    }

    companion object {
        @Volatile
        private var activeBridge: WeakReference<MiPushRuntimeObserverBridge>? = null

        fun currentService(): XMPushServiceCore? {
            val bridge = activeBridge?.get() ?: return null
            if (XMPushServiceCore.observer !== bridge) return null
            return bridge.observerState.service()
        }

        fun ensureInstalled(context: Context): Boolean {
            return synchronized(XMPushServiceCore::class.java) {
                if (XMPushServiceCore.observer != null) return@synchronized false
                MiPushRuntimeObserverBridge(context)
                true
            }
        }

        fun getOrInstall(context: Context): IPushRuntimeObserver {
            return synchronized(XMPushServiceCore::class.java) {
                XMPushServiceCore.observer ?: MiPushRuntimeObserverBridge(context)
            }
        }
    }

    override fun onServiceCreated(service: android.app.Service) =
        connectionLifecycleAdapter.onServiceCreated(service)

    override fun onServiceDestroy() = connectionLifecycleAdapter.onServiceDestroy()

    override fun configureClientChangeListener(context: Context, manager: PushClientsManager) =
        connectionLifecycleAdapter.configureClientChangeListener(context, manager)

    override fun onConnectionStateChanged(stateName: String, reason: String, host: String?, message: String) =
        connectionLifecycleAdapter.onConnectionStateChanged(stateName, reason, host, message)

    override fun onPingSent(atMs: Long) = connectionLifecycleAdapter.onPingSent(atMs)

    override fun onReadAlive(atMs: Long) = connectionLifecycleAdapter.onReadAlive(atMs)

    override fun onPingTimeout(atMs: Long) = connectionLifecycleAdapter.onPingTimeout(atMs)

    override fun onConnectionStatusChanged(status: ConnectionStatus) =
        connectionLifecycleAdapter.onConnectionStatusChanged(status)

    override fun reconnectionFailed(connection: Connection, error: Exception) =
        connectionLifecycleAdapter.reconnectionFailed(connection, error)

    override fun reconnectionSuccessful(connection: Connection) =
        connectionLifecycleAdapter.reconnectionSuccessful(connection)

    override fun connectionClosed(connection: Connection, reason: Int, error: Exception?) =
        connectionLifecycleAdapter.connectionClosed(connection, reason, error)

    override fun connectionStarted(connection: Connection) =
        connectionLifecycleAdapter.connectionStarted(connection)

    override fun notifyConnectionError(reason: Int, exc: Exception?) =
        connectionLifecycleAdapter.notifyConnectionError(reason, exc)

    override fun requestConnection(source: String, reason: String) =
        connectionLifecycleAdapter.requestConnection(source, reason)

    override fun startForegroundService() = connectionLifecycleAdapter.startForegroundService()

    override fun getMIID(): String? = compatibilityAdapter.getMIID()

    override fun sendBroadcast(intent: Intent) = compatibilityAdapter.sendBroadcast(intent)

    override fun applyStoredAccountEnvironment(context: Context): MIPushAccount? {
        return accountExecutionAdapter.applyStoredAccountEnvironment(context)
    }

    override fun envType(context: Context): Int {
        return accountExecutionAdapter.envType(context)
    }

    override fun shouldRunConnectivityTest(activeCount: Int, lastCheckTimeMs: Long, testHostsCount: Int): Boolean =
        connectionLifecycleAdapter.shouldRunConnectivityTest(activeCount, lastCheckTimeMs, testHostsCount)

    override fun createHostManager(context: Context, hostFilter: Any?, httpGet: Any?, userId: String): Any? =
        connectionLifecycleAdapter.createHostManager(context, hostFilter, httpGet, userId)

    override fun loadAccount(context: Context, source: String): MIPushAccount? {
        return accountExecutionAdapter.loadAccount(context, source)
    }

    override fun registerAccount(
        context: Context,
        packageName: String,
        appId: String,
        appToken: String,
        source: String
    ): MIPushAccount? {
        return accountExecutionAdapter.registerAccount(
            context, packageName, appId, appToken, source,
        )
    }

    override fun resolveAccountUrl(region: String?, oneBoxBuild: Boolean, oneBoxHost: String, sandBoxBuild: Boolean): String {
        return accountExecutionAdapter.resolveAccountUrl(
            region, oneBoxBuild, oneBoxHost, sandBoxBuild,
        )
    }

    override fun onRegistrationStateChanged(
        packageName: String,
        state: PushRegistrationState,
        reason: String,
        message: String,
    ) = registrationExecutionAdapter.onRegistrationStateChanged(packageName, state, reason, message)

    override fun onApplicationIntentReceived(intent: Intent) =
        messageNotificationExecutionAdapter.onApplicationIntentReceived(intent)

    override fun onPackageDataCleared(packageName: String) {
        registrationExecutionAdapter.onPackageDataCleared(packageName)
    }

    override fun onRegistrationResult(packageName: String, success: Boolean, source: String, reason: String) =
        registrationExecutionAdapter.onRegistrationResult(packageName, success, source, reason)

    override fun repairRegistrationPayload(context: Context, packageName: String): PushRegistrationPayloadRepairResult? =
        registrationExecutionAdapter.repairRegistrationPayload(context, packageName)

    override fun rememberPendingRegistration(packageName: String, appId: String?) =
        registrationExecutionAdapter.rememberPendingRegistration(packageName, appId)

    override fun cacheRegistrationRequest(packageName: String, payload: ByteArray) =
        registrationExecutionAdapter.cacheRegistrationRequest(packageName, payload)

    override fun clearAccount(context: Context, packageName: String) {
        accountExecutionAdapter.clearAccount(context, packageName)
    }

    override fun observeUnregistration(packageName: String, state: PushRegistrationState) =
        registrationExecutionAdapter.observeUnregistration(packageName, state)

    override fun cacheRegistrationTask(
        packageName: String,
        intent: Intent,
        source: String,
        reason: String,
        timestampMs: Long,
    ) = registrationExecutionAdapter.cacheRegistrationTask(packageName, intent, source, reason, timestampMs)

    override fun dispatchRegistrationTasks(source: String, dispatcher: Any?) =
        registrationExecutionAdapter.dispatchRegistrationTasks(source, dispatcher)

    override fun clearRegistrationTasks(packageName: String) =
        registrationExecutionAdapter.clearRegistrationTasks(packageName)

    override fun onAccountEvent(packageName: String, event: String) {
        accountExecutionAdapter.onAccountEvent(packageName, event)
    }

    override fun attachAccountClient(client: Any) {
        accountClientCoordinator.attachAccountClient(client)
    }

    override fun onChannelEvent(packageName: String?, event: String, reason: String) {
        channelClientObservationAdapter.onChannelEvent(packageName, event, reason)
    }

    override fun onChannelStateChanged(
        packageName: String?,
        chid: String,
        userId: String?,
        session: String?,
        state: PushChannelState,
        reason: String,
        reasonCode: Int?,
        reasonMsg: String?
    ) {
        channelClientObservationAdapter.onChannelStateChanged(
            packageName, chid, userId, session, state, reason, reasonCode, reasonMsg,
        )
    }

    override fun syncChannelTracker(reason: String) {
        channelClientObservationAdapter.syncChannelTracker(reason)
    }

    override fun notifyRegisterError(
        errorCode: Int,
        errorMessage: String,
        notifier: IPendingPacketErrorNotifier,
    ) = registrationExecutionAdapter.notifyRegisterError(errorCode, errorMessage, notifier)

    override fun cachePendingMessage(packageName: String, payload: ByteArray) =
        messageNotificationExecutionAdapter.cachePendingMessage(packageName, payload)

    override fun addPendingMessage(packageName: String, payload: ByteArray) =
        messageNotificationExecutionAdapter.addPendingMessage(packageName, payload)

    override fun shouldNotifyClient(
        client: PushClientsManager.ClientLoginInfo,
        type: Int,
        reasonCode: Int,
        reasonMessage: String?,
        errorType: String?
    ): Boolean {
        return channelClientObservationAdapter.shouldNotifyClient(
            client, type, reasonCode, reasonMessage, errorType,
        )
    }

    override fun computeNotifyDelay(
        client: PushClientsManager.ClientLoginInfo,
        type: Int,
        reasonCode: Int,
        reasonMessage: String?,
        errorType: String?
    ): Long {
        return channelClientObservationAdapter.computeNotifyDelay(
            client, type, reasonCode, reasonMessage, errorType,
        )
    }

    override fun onClientStatusChanged(client: Any, type: Int, reasonCode: Int, reasonMessage: String?, errorType: String?) {
        channelClientObservationAdapter.onClientStatusChanged(
            client, type, reasonCode, reasonMessage, errorType,
        )
    }

    override fun onPayloadReceived(context: Context, payload: ByteArray?, size: Long, source: String) =
        messageNotificationExecutionAdapter.onPayloadReceived(context, payload, size, source)

    override fun shouldAcceptProfile(container: Any): Boolean =
        messageNotificationExecutionAdapter.shouldAcceptProfile(container)

    override fun processMIPushMessage(payload: ByteArray, trafficBytes: Long) =
        messageNotificationExecutionAdapter.processMIPushMessage(payload, trafficBytes)

    override fun handleClearPushMessage(notification: XmPushActionNotification): Boolean =
        messageNotificationExecutionAdapter.handleClearPushMessage(notification)

    override fun postProcessMIPushMessage(targetPackage: String, payload: ByteArray, intent: Intent) =
        messageNotificationExecutionAdapter.postProcessMIPushMessage(targetPackage, payload, intent)

    override fun notifyPacketArrival(chid: String, blob: Blob) =
        messageNotificationExecutionAdapter.notifyPacketArrival(chid, blob)

    override fun notifyPacketArrival(chid: String, packet: Packet) =
        messageNotificationExecutionAdapter.notifyPacketArrival(chid, packet)

    override fun constructBindBlob(client: Any): Blob? = compatibilityAdapter.constructBindBlob(client)

    override fun constructUnbindBlob(chid: String, userId: String): Blob? =
        compatibilityAdapter.constructUnbindBlob(chid, userId)

    override fun processPendingMessages(source: String, sender: IPendingPacketSender) =
        messageNotificationExecutionAdapter.processPendingMessages(source, sender)

    override fun processPendingRegistrationRequests(source: String, sender: IPendingPacketSender) =
        registrationExecutionAdapter.processPendingRegistrationRequests(source, sender)

    override fun removeCachedMsgId(msgId: String) = compatibilityAdapter.removeCachedMsgId(msgId)

    override fun packToContainer(payload: ByteArray): Any? =
        messageNotificationExecutionAdapter.packToContainer(payload)

    override fun shouldSendBroadcast(context: Context, packageName: String, container: Any, metaInfo: Any?): Boolean =
        messageNotificationExecutionAdapter.shouldSendBroadcast(context, packageName, container, metaInfo)

    override fun isDuplicate(packageName: String, msgId: String): Boolean =
        messageNotificationExecutionAdapter.isDuplicate(packageName, msgId)

    override fun processMIPushIntent(intent: Intent): Any? =
        messageNotificationExecutionAdapter.processMIPushIntent(intent)

    override val notificationHandler: IPushNotificationHandler
        get() = messageNotificationExecutionAdapter.notificationHandler

    override fun onNotificationEvent(packageName: String?, event: String, source: String) =
        messageNotificationExecutionAdapter.onNotificationEvent(packageName, event, source)

    override fun onSubscribeChannelSyncResult(sourcePackage: String?, sourceAppId: String?, notification: Any) {
        val parsed = notification as? XmPushActionNotification ?: return
        SubscribeChannelSyncCoordinator.handleResult(context, parsed)
    }

    override fun onSyncAppSceneMiChannelResult(sourcePackage: String?, sceneChannelData: String?) {
        SubscribeChannelSyncCoordinator.handleSceneResult(context, sceneChannelData)
    }

    override fun onSubGroupResultReport(packageName: String, requestId: String) {
        SubscribeChannelSyncCoordinator.handleSubGroupResultReport(context, packageName, requestId)
    }

    override fun handleCallKitMessage(packageName: String, container: XmPushActionContainer): String =
        messageNotificationExecutionAdapter.handleCallKitMessage(packageName, container)

    override fun handleSettingAppNotificationPermission(
        notification: XmPushActionNotification,
    ): PushSettingAppNotificationPermissionResult? =
        messageNotificationExecutionAdapter.handleSettingAppNotificationPermission(notification)

    override fun onClearHeadsupNotificationRequested(packageName: String) =
        messageNotificationExecutionAdapter.onClearHeadsupNotificationRequested(packageName)

    override fun onLbsPushCommand(packageName: String?, appId: String?, cmdName: String) =
        messageNotificationExecutionAdapter.onLbsPushCommand(packageName, appId, cmdName)

    /**
     * Stock 7.5.29 u0.D (PACKAGE_ADD): provider.g cache refresh + subscribenotification
     * AppSubManager.m(pkg) + scenepush e(pkg). The runnable subset here is the per-package
     * channel-config pull (SubscribeChannelSyncCoordinator.syncPackages, the AppSubManager.m
     * equivalent already used by the SUB_GROUP_RESULT_REPORT path). Gap: this tree has no
     * provider.g cache to refresh (providers read live state) and the scenepush rules module
     * is not ported, so those two stock refreshes are intentionally absent.
     */
    override fun onPackageAdded(packageName: String) {
        MyLog.i("package added $packageName; refreshing its subscribe-channel config")
        runCatching { SubscribeChannelSyncCoordinator.syncPackages(context, listOf(packageName)) }
            .onFailure { MyLog.w("package add channel-config pull failed for $packageName: ${it.javaClass.simpleName}") }
        emitPackageLifecycleOtel("package_add", packageName)
    }

    /**
     * Stock 7.5.29 u0.F (PACKAGE_REPLACED): provider.g cache refresh only — no
     * subscribenotification/scenepush call. This tree has no provider.g cache, so the product
     * side records the event; the vendor keeps the stock wire contract (stock action string +
     * pkg_name extra) reachable for future implementations.
     */
    override fun onPackageReplaced(packageName: String) {
        MyLog.i("package replaced $packageName; provider.g cache refresh has no equivalent in this tree")
        emitPackageLifecycleOtel("package_replaced", packageName)
    }

    private fun emitPackageLifecycleOtel(stage: String, packageName: String) {
        MagiskOtel.event(
            name = "push.package",
            attributes = mapOf(
                "result" to "ok",
                "duration_ms" to "0",
                "process" to "xmsf",
                "stage" to stage,
                "reason" to "observer_refresh",
                "target_package" to packageName,
            ),
            statusOk = true,
        )
    }


    override fun rebuildRestoredNotification(context: Context, notification: Notification): Notification? =
        messageNotificationExecutionAdapter.rebuildRestoredNotification(context, notification)

    override fun resolveKick(kickType: String?, kickReason: String?): PushKickPlan {
        return MiPushRuntimePolicyExecutionAdapter.resolveKick(kickType, kickReason)
    }

    override fun resolveBindResult(success: Boolean, errorType: String?, errorReason: String?): PushBindResultPlan {
        val plan = MiPushRuntimePolicyExecutionAdapter.resolveBindResult(success, errorType, errorReason)
        if (plan.shouldReportInvalidSig) {
            accountRecoveryCoordinator.scheduleInvalidSignatureRefresh()
        }
        return plan
    }

    override fun resolveRedirect(hostsText: String?): PushRedirectPlan {
        return MiPushRuntimePolicyExecutionAdapter.resolveRedirect(hostsText)
    }

    override fun resolveCloseChannelPlan(
        request: com.xiaomi.push.service.PushServiceCloseRequest,
        packageChannelIds: List<String>
    ): PushServiceClosePlan {
        return MiPushRuntimePolicyExecutionAdapter.resolveCloseChannelPlan(request, packageChannelIds)
    }

    override fun resolveResetConnectionPlan(
        channelId: String?,
        requestedSecurity: String?,
        client: PushClientsManager.ClientLoginInfo?,
        connectionReadable: Boolean
    ): PushServiceResetConnectionPlan {
        return MiPushRuntimePolicyExecutionAdapter.resolveResetConnectionPlan(
            channelId, requestedSecurity, client, connectionReadable,
        )
    }

    override fun resolveRegisterAppPlan(
        packageName: String?,
        payload: ByteArray?,
        envChanged: Boolean,
        envType: Int,
        servicePackageName: String,
    ): PushServiceRegisterAppPlan = registrationExecutionAdapter.resolveRegisterAppPlan(
        packageName,
        payload,
        envChanged,
        envType,
        servicePackageName,
    )

    override fun resolveMiPushAppPlan(
        action: String?,
        packageName: String?,
        payload: ByteArray?,
        cacheMessage: Boolean
    ): PushServiceMiPushAppPlan {
        return MiPushRuntimePolicyExecutionAdapter.resolveMiPushAppPlan(
            action, packageName, payload, cacheMessage,
        )
    }

    override fun resolveMiPushPayloadDispatch(
        hasActiveChannel: Boolean,
        clientStatus: PushClientsManager.ClientStatus?,
        cacheIfUnavailable: Boolean
    ): PushServiceMiPushPayloadDispatchPlan {
        return MiPushRuntimePolicyExecutionAdapter.resolveMiPushPayloadDispatch(
            hasActiveChannel, clientStatus, cacheIfUnavailable,
        )
    }

    override fun resolveChannelOpenPlan(
        hasNetwork: Boolean,
        isConnected: Boolean,
        clientStatus: PushClientsManager.ClientStatus?,
        shouldRebind: Boolean,
        request: com.xiaomi.push.service.PushChannelOpenRequest
    ): PushChannelOpenPlan {
        return MiPushRuntimePolicyExecutionAdapter.resolveChannelOpenPlan(
            hasNetwork, isConnected, clientStatus, shouldRebind, request,
        )
    }

    override fun resolveConnectionAttemptPlan(isConnected: Boolean, isConnecting: Boolean): PushConnectionAttemptPlan {
        return MiPushRuntimePolicyExecutionAdapter.resolveConnectionAttemptPlan(
            isConnected, isConnecting,
        )
    }

    override fun resolveCheckAlivePlan(isConnected: Boolean, hasNetwork: Boolean): PushCheckAlivePlan {
        return MiPushRuntimePolicyExecutionAdapter.resolveCheckAlivePlan(isConnected, hasNetwork)
    }

    override fun resolveShouldReconnectPlan(
        hasNetwork: Boolean,
        activeClientCount: Int,
        pushDisabled: Boolean,
        pushEnabled: Boolean,
        superPowerMode: Boolean,
        extremePowerMode: Boolean,
    ): PushShouldReconnectPlan = reconnectCoordinator.resolveShouldReconnectPlan(
        hasNetwork = hasNetwork,
        activeClientCount = activeClientCount,
        pushDisabled = pushDisabled,
        pushEnabled = pushEnabled,
        superPowerMode = superPowerMode,
        extremePowerMode = extremePowerMode,
    )

    override fun resolveReconnectAttemptPlan(
        state: com.xiaomi.push.service.PushReconnectState,
        force: Boolean,
        isConnected: Boolean,
        hasReconnectionJob: Boolean
    ): PushReconnectAttemptPlan = reconnectCoordinator.resolveReconnectAttemptPlan(
        state = state,
        force = force,
        isConnected = isConnected,
        hasReconnectionJob = hasReconnectionJob,
    )

    override fun resolveCandidateHosts(targetHost: String, fallbackHosts: List<String>): PushSocketHostSelectionPlan {
        return MiPushRuntimePolicyExecutionAdapter.resolveCandidateHosts(targetHost, fallbackHosts)
    }

    override fun planFailureRetry(oldConnPoint: String?, newConnPoint: String?): PushSocketFailurePlan {
        return MiPushRuntimePolicyExecutionAdapter.planFailureRetry(oldConnPoint, newConnPoint)
    }

    override fun evaluateShortConnection(
        nowElapsed: Long,
        lastConnectedTime: Long,
        hasNetwork: Boolean,
        curShortConnCount: Int,
        networkInterval: Long,
        maxShortConnCount: Int
    ): PushShortConnectionPlan {
        return MiPushRuntimePolicyExecutionAdapter.evaluateShortConnection(
            nowElapsed, lastConnectedTime, hasNetwork, curShortConnCount, networkInterval, maxShortConnCount,
        )
    }

    override fun planSlimHandshake(hasChallenge: Boolean, hasConfigMessage: Boolean): PushSlimHandshakePlan {
        return MiPushRuntimePolicyExecutionAdapter.planSlimHandshake(hasChallenge, hasConfigMessage)
    }

    override fun planSlimPayloadDispatch(
        payloadType: Int,
        cmd: String?,
        channelId: Int,
        subcmd: String?,
    ): PushSlimPayloadPlan {
        return MiPushRuntimePolicyExecutionAdapter.planSlimPayloadDispatch(payloadType, cmd, channelId, subcmd)
    }

    override fun resolveSlimInboundPlan(channelId: Int, cmd: String?): PushSlimInboundPlan {
        return MiPushRuntimePolicyExecutionAdapter.resolveSlimInboundPlan(channelId, cmd)
    }

    override fun resolveSlimSendPingPlan(): PushSlimPingPlan {
        return MiPushRuntimePolicyExecutionAdapter.resolveSlimSendPingPlan()
    }

    override fun planSlimPayload(packageName: String?, chid: String?, chidStatus: String?, binderStatus: String?): PushSlimPayloadPlan {
        return MiPushRuntimePolicyExecutionAdapter.planSlimPayload(
            packageName, chid, chidStatus, binderStatus,
        )
    }

    override fun planSlimWrite(serializedSize: Int, cmd: String?, currentCapacity: Int): PushSlimWritePlan {
        return MiPushRuntimePolicyExecutionAdapter.planSlimWrite(
            serializedSize, cmd, currentCapacity,
        )
    }

    override fun planConnectionEvent(event: PushConnectionListenerEvent): PushConnectionStatusPlan {
        return MiPushRuntimePolicyExecutionAdapter.planConnectionEvent(event)
    }

    override fun buildGslbRequest(baseUrl: String, sdkVersion: Int, droidVersion: Int, model: String, incremental: String, miuiType: Int): PushGslbRequest {
        return MiPushRuntimePolicyExecutionAdapter.buildGslbRequest(
            baseUrl, sdkVersion, droidVersion, model, incremental, miuiType,
        )
    }

    override fun decideBucketFetch(fetchBucketRequested: Boolean, lastFetchTimeMs: Long, nowMs: Long, minBucketFetchDurationMs: Long): PushBucketFetchPlan {
        return MiPushRuntimePolicyExecutionAdapter.decideBucketFetch(
            fetchBucketRequested, lastFetchTimeMs, nowMs, minBucketFetchDurationMs,
        )
    }

    override fun decideBucketReconnect(hasConnection: Boolean, currentHost: String?, candidateHosts: List<String>): PushBucketReconnectPlan {
        return MiPushRuntimePolicyExecutionAdapter.decideBucketReconnect(
            hasConnection, currentHost, candidateHosts,
        )
    }

    override fun resolveChannelInfoUpdateTarget(
        packageChannelIds: List<String>,
        requestedChannelId: String?,
        requestedUserId: String?,
        pushClientsManager: PushClientsManager
    ): PushChannelInfoUpdateTarget {
        return MiPushRuntimePolicyExecutionAdapter.resolveChannelInfoUpdateTarget(
            packageChannelIds, requestedChannelId, requestedUserId, pushClientsManager,
        )
    }

    override fun applyChannelInfoUpdate(
        target: PushChannelInfoUpdateTarget,
        hasClientAttr: Boolean,
        clientAttr: String?,
        hasCloudAttr: Boolean,
        cloudAttr: String?
    ): PushChannelInfoUpdateResult {
        return MiPushRuntimePolicyExecutionAdapter.applyChannelInfoUpdate(
            target, hasClientAttr, clientAttr, hasCloudAttr, cloudAttr,
        )
    }

    override fun planRequestUrls(baseUrl: String, localUrls: List<String>?, reservedHosts: List<String>): HostRequestUrlsPlan {
        return MiPushRuntimePolicyExecutionAdapter.planRequestUrls(baseUrl, localUrls, reservedHosts)
    }

    override fun planRefreshTargets(allHosts: List<String>, hostsWithFallback: Set<String>): HostRefreshTargetsPlan {
        return MiPushRuntimePolicyExecutionAdapter.planRefreshTargets(allHosts, hostsWithFallback)
    }

    override fun planRemoteFallbackRequest(nowMs: Long, lastRequestTimeMs: Long, failureCount: Long): HostRequestThrottlePlan {
        return MiPushRuntimePolicyExecutionAdapter.planRemoteFallbackRequest(
            nowMs, lastRequestTimeMs, failureCount,
        )
    }

    override fun notifyConnectionFailed(activeClients: Any) =
        connectionLifecycleAdapter.notifyConnectionFailed(activeClients)

    override fun resolveClientChangePlan(activeClientCount: Int, shouldUpdateAlarm: Boolean): PushClientChangePlan {
        return MiPushRuntimePolicyExecutionAdapter.resolveClientChangePlan(
            activeClientCount, shouldUpdateAlarm,
        )
    }

    override fun resetAllClients(clients: Any, reason: Int) =
        connectionLifecycleAdapter.resetAllClients(clients, reason)
}
