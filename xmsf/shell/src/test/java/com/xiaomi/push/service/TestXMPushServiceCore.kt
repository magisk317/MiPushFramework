package com.xiaomi.push.service

import com.xiaomi.slim.SlimConnection
import com.xiaomi.smack.Connection
import com.xiaomi.smack.ConnectionConfiguration
import com.xiaomi.smack.PacketListener
import android.content.Context
import io.mockk.mockk

internal open class TestXMPushServiceCore(
    override val runtimeObserver: IPushRuntimeObserver,
    override var connectionConfiguration: ConnectionConfiguration = ConnectionConfiguration(emptyMap(), 5222, null),
    override var slimConnection: SlimConnection = io.mockk.mockk(relaxed = true),
    override var jobController: JobScheduler = mockk(relaxed = true),
) : XMPushServiceCore() {
    override var currentConnection: Connection? = null
    override val servicePacketListener: PacketListener = mockk(relaxed = true)
    var pushEnabled = false
    var connected = false
    var connecting = false
    var shouldCheckAliveValue = false
    val jobs = mutableListOf<XMPushServiceJob>()
    var checkAliveCount = 0
    var alarmCount = 0
    var scheduleCount = 0
    var shouldFalldownValue = false
    var broadcastValues = mutableListOf<Boolean>()
    var slimCacheClearCalls = 0
    var slimPacketListenerCalls = 0
    var hasConnectCalls = 0
    var removeConnectCalls = 0
    val systemServices = mutableMapOf<String, Any?>()
    override val isConnected get() = connected
    override val isConnecting get() = connecting
    override fun isPushEnabled() = pushEnabled
    override fun shouldCheckAlive() = shouldCheckAliveValue
    override fun shouldFalldown() = shouldFalldownValue
    override fun checkAlive(force: Boolean) { checkAliveCount++ }
    override fun updateAlarmTimer() { alarmCount++ }
    override fun executeJob(job: XMPushServiceJob) { jobs += job }
    override fun executeJobDelayed(job: XMPushServiceJob, delayMs: Long) { jobs += job }
    override fun scheduleConnect(forceReconnect: Boolean) { scheduleCount++ }
    override fun broadcastNetworkAvailable(available: Boolean) { broadcastValues += available }
    override fun clearCurrentConnection() { currentConnection = null }
    override fun clearSlimConnectionCache() { slimCacheClearCalls++ }
    override fun hasConnectJob(): Boolean { hasConnectCalls++; return false }
    override fun removeConnectJobs() { removeConnectCalls++ }
    override fun addSlimPacketListener() { slimPacketListenerCalls++ }
    override fun activeClientCount(manager: PushClientsManager): Int = 0
    override fun getSystemService(name: String): Any? = systemServices[name]
}

