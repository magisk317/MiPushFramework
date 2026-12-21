package com.xiaomi.push.service

import android.app.Notification
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.os.Build
import android.os.IBinder
import android.os.Messenger
import com.xiaomi.channel.commonutils.logger.MyLog
import com.xiaomi.channel.commonutils.network.Network
import com.xiaomi.mipush.sdk.stat.db.MessageInfoContract
import com.xiaomi.network.HostManager
import com.xiaomi.push.service.timers.Alarm
import com.xiaomi.push.service.heartbeat.HeartbeatStrategyManager
import com.xiaomi.slim.Blob
import com.xiaomi.slim.SlimConnection
import com.xiaomi.smack.Connection
import com.xiaomi.smack.ConnectionConfiguration
import com.xiaomi.smack.ConnectionListener
import com.xiaomi.smack.PacketListener
import com.xiaomi.smack.XMPPException
import java.util.ArrayList
import java.util.Collections

@Suppress("MemberVisibilityCanBePrivate")
open class XMPushServiceCore : Service(), ConnectionListener, IPushServiceAction {
    open lateinit var connectionConfiguration: ConnectionConfiguration
    lateinit var clientEventDispatcher: ClientEventDispatcher
    open override var currentConnection: Connection? = null
    var extremePowerModeObserver: ContentObserver? = null
    open lateinit var reconnectionManager: ReconnectionManager
    var regionName: String? = null
    var screenStateReceiver: ScreenStateReceiver? = null
    open lateinit var slimConnection: SlimConnection
    var superPowerModeObserver: ContentObserver? = null
    protected var jobClazz: Class<*> = XMJobService::class.java
    override lateinit var packetSync: PacketSync
    open override lateinit var jobController: JobScheduler
    override lateinit var serviceMessenger: Messenger
    var connectionChangeReceiver: ConnectionChangeReceiver? = null
    var lastAliveAt: Long = 0L

    var wifiDigestReceiver: WifiDigestReceiver? = null
    var intelligentHbReceiver: IntelligentHbReceiver? = null

    open override val runtimeObserver: IPushRuntimeObserver
        get() = observer ?: throw IllegalStateException("runtimeObserver not initialized")

    private val lifecycleDelegate = XMPushServiceLifecycleDelegate(this)
    private val connectionDelegate = XMPushServiceConnectionDelegate(this)
    private val packetDelegate = XMPushServicePacketDelegate(this)
    private val intentDelegate = XMPushServiceIntentDelegate(this, packetDelegate)
    private var falldownStart = 0
    private var falldownEnd = 0
    private val packetListener: PacketListener = XMPushServiceInboundPacketListener(this)
    private val networkListeners = Collections.synchronizedCollection(ArrayList<NetworkListener>())
    val pingCallBacks = ArrayList<PingCallBack>()

    abstract class Job(type: Int) : XMPushServiceJob(type)

    open val servicePacketListener: PacketListener
        get() = packetListener

    val networkListenersSnapshot: Array<NetworkListener>
        get() = networkListeners.toTypedArray()

    open override val isConnected: Boolean
        get() = currentConnection?.isConnected == true

    open override val context: android.content.Context
        get() = this

    open override val isConnecting: Boolean
        get() = currentConnection?.isConnecting == true

    open override val pushPackageName: String
        get() = applicationContext.packageName

    open override val notificationHandler: IPushNotificationHandler by lazy(LazyThreadSafetyMode.NONE) {
        object : IPushNotificationHandler {
            override fun handleNotification(packageName: String, payload: ByteArray): Boolean {
                com.xiaomi.channel.commonutils.logger.MyLog.w("notificationHandler: handleNotification called for $packageName")
                return true
            }

            override fun clearNotification(packageName: String, notifyId: Int) {
                com.xiaomi.channel.commonutils.logger.MyLog.w("notificationHandler: clearNotification called for $packageName ($notifyId)")
            }
        }
    }

    open fun broadcastNetworkAvailable(available: Boolean) {
        connectionDelegate.broadcastNetworkAvailable(available)
    }

    fun canOpenForegroundService(): Boolean {
        return XMPushServiceEnvironment.canOpenForegroundService(this)
    }

    open fun clearSlimConnectionCache() {
        slimConnection.clearCachedStatus()
    }

    open fun addSlimPacketListener() {
        slimConnection.addPacketListener(servicePacketListener, com.xiaomi.smack.filter.PacketFilter { true })
    }

    open fun activeClientCount(manager: PushClientsManager): Int = manager.getActiveClientCount()

    open fun checkAlive(force: Boolean) {
        connectionDelegate.checkAlive(force)
    }

    fun clearPingCallbacks() {
        synchronized(pingCallBacks) {
            pingCallBacks.clear()
        }
    }

    fun closeAllChannelByChid(chid: String, reason: Int) {
        XMPushServiceChannelSupport.closeAllChannelByChid(this, chid, reason)
    }

    override fun connect() {
        connectionDelegate.connect()
    }

    fun doAWLogic(intent: Intent) {
        var cmd = 0
        try {
            com.xiaomi.push.service.awake.module.AwakeManager.getInstance(applicationContext).setSendDataIml(PushLayerProcessIml())
            val packageName = intent.getStringExtra(PushConstants.MIPUSH_EXTRA_APP_PACKAGE)
            val payload = intent.getByteArrayExtra(PushConstants.MIPUSH_EXTRA_PAYLOAD) ?: return
            val notification = com.xiaomi.xmpush.thrift.XmPushActionNotification()
            com.xiaomi.xmpush.thrift.XmPushThriftSerializeUtils.convertByteArrayToThriftObject(notification, payload)
            val appId = notification.appId
            val extra = notification.extra
            if (extra != null) {
                val awakeInfo = extra[PushConstants.EXTRA_AWAKE_APP_AWAKE_INFO]
                val onlineCmd = extra[PushConstants.EXTRA_AWAKE_APP_ONLINE_CMD]
                if (!onlineCmd.isNullOrEmpty()) {
                    cmd = onlineCmd.toIntOrNull() ?: 0
                    if (!packageName.isNullOrEmpty() && !appId.isNullOrEmpty() && !awakeInfo.isNullOrEmpty()) {
                        com.xiaomi.push.service.awake.module.AwakeManager.getInstance(applicationContext)
                            .wakeup(this, awakeInfo, cmd, packageName, appId)
                    }
                }
            }
        } catch (e: org.apache.thrift.TException) {
            MyLog.e("aw_logic: translate fail. ${e.message}")
        }
    }

    fun doAWPingCMD(intent: Intent, intervalSeconds: Int) {
        val payload = intent.getByteArrayExtra(PushConstants.MIPUSH_EXTRA_PAYLOAD)
        val cacheMessage = intent.getBooleanExtra(PushConstants.MIPUSH_EXTRA_MESSAGE_CACHE, true)
        val notification = com.xiaomi.xmpush.thrift.XmPushActionNotification()
        try {
            com.xiaomi.xmpush.thrift.XmPushThriftSerializeUtils.convertByteArrayToThriftObject(notification, payload)
            com.xiaomi.channel.commonutils.misc.ScheduledJobManager.getInstance(applicationContext)
                .addRepeatJob(AwakeAppPingJob(notification, java.lang.ref.WeakReference(this), cacheMessage), intervalSeconds)
        } catch (_: org.apache.thrift.TException) {
            MyLog.e("aw_ping : send help app ping  error")
        }
    }

    fun enableForegroundService() = Unit

    fun ensureRegionAvaible(): String? {
        return XMPushServiceEnvironment.ensureRegionAvailable(this)
    }

    fun executeJobNow(job: Job) {
        jobController.executeJobNow(job)
    }

    fun getFalldownTimeRange(): IntArray {
        return XMPushServiceEnvironment.getFalldownTimeRange(this) ?: intArrayOf()
    }

    override fun handleIntent(intent: Intent) {
        intentDelegate.handleIntent(intent)
    }

    fun isExtremePowerSaveMode(): Boolean {
        return XMPushServiceEnvironment.isExtremePowerSaveMode(this)
    }

    private fun isInFalldownTimeRange(): Boolean {
        return XMPushServiceEnvironment.isInFalldownTimeRange(falldownStart, falldownEnd)
    }

    open fun isPushEnabled(): Boolean {
        return PushConstants.PUSH_SERVICE_PACKAGE_NAME == packageName || !MIPushAppInfo.getInstance(this).isPushDisabled(packageName)
    }

    fun isSuperPowerModeEnable(): Boolean {
        return XMPushServiceEnvironment.isSuperPowerModeEnable(this)
    }

    fun networkChanged() {
        lifecycleDelegate.networkChanged()
    }

    override fun postOnCreate() {
        lifecycleDelegate.postOnCreate()
    }

    fun preparePacket(packet: com.xiaomi.smack.packet.Packet, packageName: String, session: String?): com.xiaomi.smack.packet.Packet? {
        return runtimeObserver.preparePacket(packet, packageName, session, isConnected)
    }

    open fun shouldCheckAlive(): Boolean {
        if (System.currentTimeMillis() - lastAliveAt < MessageInfoContract.TIMEOUT) {
            return false
        }
        return Network.isConnected(this)
    }

    open fun shouldFalldown(): Boolean {
        return XMPushServiceEnvironment.shouldFalldown(this, falldownStart, falldownEnd)
    }

    fun unregisterReceiverSafely(receiver: BroadcastReceiver?) {
        if (receiver != null) {
            try {
                unregisterReceiver(receiver)
            } catch (e: IllegalArgumentException) {
                MyLog.e(e)
            }
        }
    }

    open fun updateAlarmTimer() {
        val shouldReconnect = shouldReconnect()
        ReconnectDebugLog.i(
            "update_alarm_timer shouldReconnect=$shouldReconnect alarmAlive=${Alarm.isAlive()} " +
                "connected=$isConnected connecting=$isConnecting"
        )
        if (!shouldReconnect) {
            Alarm.stop()
        } else if (!Alarm.isAlive()) {
            Alarm.registerPing(true)
        }
    }

    fun addPingCallBack(pingCallBack: PingCallBack) {
        synchronized(pingCallBacks) {
            pingCallBacks.add(pingCallBack)
        }
    }

    @Throws(XMPPException::class)
    fun batchSendPacket(blobs: Array<Blob>) {
        connectionDelegate.batchSendPacket(blobs)
    }

    @Throws(XMPPException::class)
    fun batchSendPacket(packets: Array<com.xiaomi.smack.packet.Packet>) {
        connectionDelegate.batchSendPacket(packets)
    }

    override fun closeChannel(chid: String?, userId: String?, reason: Int, reasonMessage: String?, errorType: String?) {
        if (chid == null || userId == null) return
        connectionDelegate.closeChannel(chid, userId, reason, reasonMessage.orEmpty(), errorType.orEmpty())
    }

    override fun connectionClosed(connection: Connection, reason: Int, error: Exception?) {
        lifecycleDelegate.connectionClosed(connection, reason, error)
    }

    override fun connectionStarted(connection: Connection) {
        lifecycleDelegate.connectionStarted(connection)
    }

    open fun createClientEventDispatcher(): ClientEventDispatcher {
        return ClientEventDispatcher()
    }

    override fun disconnect(reason: Int, error: Exception?) {
        connectionDelegate.disconnect(reason, error)
    }

    open override fun executeJob(job: XMPushServiceJob) {
        executeJobDelayed(job, 0L)
    }

    fun executeJobNow(job: XMPushServiceJob) {
        jobController.executeJobNow(job)
    }

    open override fun executeJobDelayed(job: XMPushServiceJob, delayMs: Long) {
        try {
            jobController.executeJobDelayed(job, delayMs)
        } catch (e: IllegalStateException) {
            MyLog.w("can't execute job err = ${e.message}")
        }
    }

    open fun clearCurrentConnection() {
        currentConnection = null
    }

    fun clearConnectionChangeReceiver() {
        connectionChangeReceiver = null
    }

    fun clearScreenStateReceiver() {
        screenStateReceiver = null
    }

    fun setFalldownWindow(start: Int, end: Int) {
        falldownStart = start
        falldownEnd = end
    }

    fun addNetworkListener(networkListener: NetworkListener) {
        networkListeners.add(networkListener)
    }

    fun clearNetworkListeners() {
        networkListeners.clear()
    }

    open override fun hasJob(type: Int): Boolean = jobController.hasJob(type)

    open fun hasConnectJob(): Boolean = jobController.hasJob(XMPushServiceJob.TYPE_CONNECT)

    open fun removeConnectJobs() = jobController.removeJobs(XMPushServiceJob.TYPE_CONNECT)


    fun hasJob(job: Job): Boolean {
        return jobController.hasJob(job.type, job)
    }

    fun isConnectAllowed(): Boolean {
        return shouldReconnect()
    }

    fun isPushDisabled(): Boolean {
        return XMPushServiceStateSupport.isPushDisabled(this)
    }

    override fun onBind(intent: Intent): IBinder {
        return serviceMessenger.binder
    }

    fun ensureConnectionChangeReceiver() {
        if (connectionChangeReceiver == null) {
            connectionChangeReceiver = ConnectionChangeReceiver(this)
            val filter = IntentFilter(CONNECTIVITY_ACTION)
            if (Build.VERSION.SDK_INT >= 33) {
                registerReceiver(connectionChangeReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                registerReceiver(connectionChangeReceiver, filter)
            }
        }
    }

    /**
     * Stock XMSF 7.4.67-C registers DIGEST_INFORMATION_CHANGED and USE_INTELLIGENT_HB only for
     * package com.xiaomi.xmsf. Older code never listened, so WiFi digest never reached the HB
     * strategy and short-interval keep windows from system callers were ignored.
     *
     * Both broadcasts come from outside this process, so stock passes export flag 2
     * (`Context.RECEIVER_EXPORTED`). Registering them as not-exported would silently drop every
     * digest/keep-window update on API 34+.
     */
    fun ensureStockHeartbeatReceivers() {
        if (packageName != PushConstants.PUSH_SERVICE_PACKAGE_NAME) {
            return
        }
        if (wifiDigestReceiver == null) {
            val receiver = WifiDigestReceiver(this)
            runCatching {
                registerExportedReceiver(
                    receiver,
                    PushServiceConstants.ACTION_WIFI_DIGEST_INFORMATION_CHANGED,
                    PushServiceConstants.PERMISSION_ACCESS_WIFI_DIGEST_INFO,
                )
            }.onSuccess {
                // Only own the field after a successful register so onDestroy never unregisters an
                // unregistered receiver and a later onCreate can retry.
                wifiDigestReceiver = receiver
            }.onFailure { error ->
                MyLog.w("register wifi digest receiver failed: ${error.message}")
            }
        }
        if (intelligentHbReceiver == null) {
            val receiver = IntelligentHbReceiver(this)
            runCatching {
                registerExportedReceiver(
                    receiver,
                    PushServiceConstants.ACTION_USE_INTELLIGENT_HB,
                    PushServiceConstants.PERMISSION_INTELLIGENT_HB,
                )
            }.onSuccess {
                intelligentHbReceiver = receiver
            }.onFailure { error ->
                MyLog.w("register intelligent HB receiver failed: ${error.message}")
            }
        }
    }

    private fun registerExportedReceiver(
        receiver: BroadcastReceiver,
        action: String,
        permission: String,
    ) {
        val filter = IntentFilter(action)
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(receiver, filter, permission, null, Context.RECEIVER_EXPORTED)
        } else {
            registerReceiver(receiver, filter, permission, null)
        }
    }

    fun clearStockHeartbeatReceivers() {
        wifiDigestReceiver = null
        intelligentHbReceiver = null
    }

    override fun onCreate() {
        super.onCreate()
        XMPushServiceProxy.set(this)
        lifecycleDelegate.onCreate()
    }

    override fun onDestroy() {
        lifecycleDelegate.onDestroy()
        super.onDestroy()
        MyLog.w("Service destroyed")
    }

    override fun onPong() {
        // Stock connection path eventually hits v.l() / u.d after healthy traffic. Keep only the
        // local consecutive-timeout reset; telemetry upload stays inert.
        runCatching { HeartbeatStrategyManager.getInstance(this).onPingSuccessOrReport() }.onFailure {
            // ignored here: no logger is reachable from this file and the failure has no remedy at this point
        }
        XMPushServicePingSupport.onPong(pingCallBacks)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return lifecycleDelegate.onStartCommand(intent, flags, startId)
    }

    override fun reconnectionFailed(connection: Connection, error: Exception) {
        lifecycleDelegate.reconnectionFailed(connection, error)
    }

    override fun reconnectionSuccessful(connection: Connection) {
        lifecycleDelegate.reconnectionSuccessful(connection)
    }

    override fun registerForMiPushApp(payload: ByteArray?, packageName: String?) {
        packetDelegate.registerForMiPushApp(payload, packageName)
    }

    override fun replaceJobs(type: Int, job: XMPushServiceJob) {
        // Keep removal and replacement on the scheduler thread as one operation. If these are
        // posted as two independent zero-delay jobs, the removal job can run first and delete the
        // replacement ConnectJob before it gets a chance to execute.
        jobController.executeJobDelayed(object : JobScheduler.Job(type) {
            override fun run() {
                jobController.removeJobs(type)
                jobController.executeJobDelayed(job, 0L)
            }
        }, 0L)
    }

    override fun removeJobs(type: Int) {
        // Defer to JobSchedulerThread to avoid deadlock: BlobReader thread calls
        // onChallengeReceived → setConnectionStatus → removeJobs while the
        // Connection Controller Thread holds the JobSchedulerThread lock during
        // job execution. Posting as a deferred job avoids cross-thread lock contention.
        jobController.executeJobDelayed(object : JobScheduler.Job(type) {
            override fun run() {
                jobController.removeJobs(type)
            }
        }, 0L)
    }

    override fun removeJobs(job: XMPushServiceJob) {
        jobController.executeJobDelayed(object : JobScheduler.Job(job.type) {
            override fun run() {
                jobController.removeJobs(job.type, job)
            }
        }, 0L)
    }

    fun removePingCallBack(pingCallBack: PingCallBack) {
        synchronized(pingCallBacks) {
            pingCallBacks.remove(pingCallBack)
        }
    }

    open override fun scheduleConnect(forceReconnect: Boolean) {
        reconnectionManager.tryReconnect(forceReconnect)
    }

    override fun scheduleRebindChannel(clientLoginInfo: PushClientsManager.ClientLoginInfo?) {
        connectionDelegate.scheduleRebindChannel(clientLoginInfo)
    }

    override fun sendMessage(packageName: String?, payload: ByteArray?, cacheIfUnavailable: Boolean) {
        packetDelegate.sendMessage(packageName, payload, cacheIfUnavailable)
    }

    @Throws(XMPPException::class)
    fun sendPacket(blob: Blob) {
        connectionDelegate.sendPacket(blob)
    }

    @Throws(XMPPException::class)
    fun sendPacket(packet: com.xiaomi.smack.packet.Packet) {
        connectionDelegate.sendPacket(packet)
    }

    override fun sendPongIfNeed() {
        connectionDelegate.sendPongIfNeed()
    }

    fun setConnectingTimeout() {
        connectionDelegate.setConnectingTimeout()
    }

    fun shouldReconnect(): Boolean {
        return XMPushServiceStateSupport.shouldReconnect(this)
    }

    companion object {
        const val ACTION_CONNECTIVITY_INFO = "com.xiaomi.channel.CONNECTIVITY_INFO"
        const val ACTION_MILIAO_PUSH_STARTED = "com.xiaomi.channel.PUSH_STARTED"
        const val CHECK_ALIVE_INTERVAL = 30000
        const val CONNECTING_TIMEOUT = 15000
        private const val CONNECTIVITY_ACTION = "android.net.conn.CONNECTIVITY_CHANGE"
        const val LOGIN_TIMEOUT = 30000
        const val MSG_DATA_KEY_HOST = "msg_data_hots"
        const val TIMER_RESET_CONNECTION = 30000

        @JvmStatic
        var observer: IPushRuntimeObserver? = null

        init {
            HostManager.addReservedHost(ConnectionConfiguration.XMPP_SERVER_CHINA_HOST_P, ConnectionConfiguration.XMPP_SERVER_CHINA_HOST_P)
        }

        @JvmStatic
        fun getPushServiceNotification(context: android.content.Context): Notification {
            return XMPushServiceEnvironment.getPushServiceNotification(context)
        }
    }
}
