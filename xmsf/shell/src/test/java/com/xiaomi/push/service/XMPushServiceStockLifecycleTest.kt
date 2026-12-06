package com.xiaomi.push.service

import android.app.Application
import android.content.Context
import com.xiaomi.smack.ConnectionConfiguration
import com.xiaomi.slim.SlimConnection
import io.mockk.Runs
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test
class XMPushServiceStockLifecycleTest {
    @Test
    fun `account change requeues the same stock prepare job`() {
        val fixture = fixture(pushEnabled = true)
        fixture.lifecycle.postOnCreate()
        val prepareJob = fixture.jobs.single()

        fixture.dependencies.registeredAccountChangeListener?.onChange()

        assertEquals(2, fixture.jobs.size)
        assertSame(prepareJob, fixture.jobs.last())

        prepareJob.process()

        assertEquals(1, fixture.dependencies.prepareAccountCalls)
        assertEquals(1, (fixture.service).scheduleCount)
    }

    @Test
    fun `stock listener replaces prior listeners then disconnects empty clients with reason 12`() {
        val fixture = fixture()
        val manager = TestPushClientsManager()
        val listener = slot<PushClientsManager.ClientChangeListener>()

        fixture.lifecycle.configureClientChangeListener(manager)
        manager.listener!!.onChange()

        assertEquals(1, manager.removeCalls)
        assertEquals(1, (fixture.service).alarmCount)
        val disconnect = fixture.jobs.single() as DisconnectJob
        assertEquals(12, disconnect.reason)
    }

    @Test
    fun `connected network checks alive and refreshes alarm`() {
        val fixture = fixture(hasNetwork = true, connected = true, shouldCheckAlive = true)

        fixture.lifecycle.networkChanged()

        assertEquals(1, (fixture.service).slimCacheClearCalls)
        assertEquals(1, (fixture.service).checkAliveCount)
        assertEquals(0, (fixture.service).scheduleCount)
        assertEquals(1, (fixture.service).alarmCount)
        assertEquals(emptyList<XMPushServiceJob>(), fixture.jobs)
    }

    @Test
    fun `disconnected network removes stale connect job and schedules connect`() {
        val fixture = fixture(hasNetwork = true, connected = false, connecting = false)

        fixture.lifecycle.networkChanged()

        assertEquals(1, (fixture.service).hasConnectCalls)
        assertEquals(XMPushServiceJob.TYPE_CONNECT, fixture.jobs.single().type)
        assertEquals(1, (fixture.service).alarmCount)
    }

    @Test
    fun `unavailable network disconnects with stock reason 2`() {
        val fixture = fixture(hasNetwork = false)

        fixture.lifecycle.networkChanged()

        val disconnect = fixture.jobs.single() as DisconnectJob
        assertEquals(2, disconnect.reason)
        assertEquals(1, (fixture.service).alarmCount)
    }

    @Test
    fun `wifi switch on api 35 resets a stale non-wifi connection when cfg 149 is on`() {
        val fixture = fixture(
            hasNetwork = true,
            connected = true,
            shouldCheckAlive = true,
            sdkInt = 35,
            wifiConnected = true,
            resetConnectionSwitchEnabled = true,
            connectionPoint = "mobile",
        )

        fixture.lifecycle.networkChanged()

        assertEquals(1, (fixture.service).removeConnectCalls)
        assertEquals(XMPushServiceJob.TYPE_RESET_CONNECT, fixture.jobs.single().type)
        // Reset supersedes the check-alive branch on the same transition.
        assertEquals(0, (fixture.service).checkAliveCount)
        assertEquals(1, (fixture.service).alarmCount)
    }

    @Test
    fun `no reset when cfg 149 off even on wifi with stale non-wifi connection`() {
        val fixture = fixture(
            hasNetwork = true,
            connected = true,
            shouldCheckAlive = true,
            sdkInt = 35,
            wifiConnected = true,
            resetConnectionSwitchEnabled = false,
            connectionPoint = "mobile",
        )

        fixture.lifecycle.networkChanged()

        assertEquals(emptyList<XMPushServiceJob>(), fixture.jobs)
        assertEquals(1, (fixture.service).checkAliveCount)
    }

    @Test
    fun `no reset on api 34 or below`() {
        val fixture = fixture(
            hasNetwork = true,
            connected = true,
            sdkInt = 34,
            wifiConnected = true,
            resetConnectionSwitchEnabled = true,
            connectionPoint = "mobile",
        )

        fixture.lifecycle.networkChanged()

        assertEquals(emptyList<XMPushServiceJob>(), fixture.jobs)
    }

    @Test
    fun `no reset when connection already on wifi`() {
        val fixture = fixture(
            hasNetwork = true,
            connected = true,
            sdkInt = 35,
            wifiConnected = true,
            resetConnectionSwitchEnabled = true,
            connectionPoint = "wifi",
        )

        fixture.lifecycle.networkChanged()

        assertEquals(emptyList<XMPushServiceJob>(), fixture.jobs)
    }

    @Test
    fun `no reset when device is not on wifi`() {
        val fixture = fixture(
            hasNetwork = true,
            connected = true,
            sdkInt = 35,
            wifiConnected = false,
            resetConnectionSwitchEnabled = true,
            connectionPoint = "mobile",
        )

        fixture.lifecycle.networkChanged()

        assertEquals(
            emptyList<XMPushServiceJob>(),
            fixture.jobs.filter { it.type == XMPushServiceJob.TYPE_RESET_CONNECT },
        )
    }

    @Test
    fun `no reset when no live connection`() {
        val fixture = fixture(
            hasNetwork = true,
            connected = false,
            connecting = false,
            sdkInt = 35,
            wifiConnected = true,
            resetConnectionSwitchEnabled = true,
            connectionPoint = "mobile",
        )

        fixture.lifecycle.networkChanged()

        assertEquals(0, fixture.jobs.count { it.type == XMPushServiceJob.TYPE_RESET_CONNECT })
    }

    @Test
    fun `suspended or unknown network state defers all transport work`() {
        val fixture = fixture(hasNetwork = true, networkStateDeferred = true)

        fixture.lifecycle.networkChanged()

        assertEquals(0, (fixture.service).slimCacheClearCalls)
        assertEquals(0, (fixture.service).checkAliveCount)
        assertEquals(0, (fixture.service).removeConnectCalls)
        assertEquals(0, (fixture.service).alarmCount)
        assertEquals(emptyList<XMPushServiceJob>(), fixture.jobs)
    }

    private fun fixture(
        pushEnabled: Boolean = false,
        hasNetwork: Boolean = true,
        networkStateDeferred: Boolean = false,
        connected: Boolean = false,
        connecting: Boolean = false,
        shouldCheckAlive: Boolean = false,
        sdkInt: Int = 28,
        wifiConnected: Boolean = false,
        resetConnectionSwitchEnabled: Boolean = false,
        connectionPoint: String? = null,
    ): Fixture {
        val observer = mockk<IPushRuntimeObserver>(relaxed = true)
        val slimConnection = mockk<SlimConnection>(relaxed = true)
        val jobScheduler = mockk<JobScheduler>(relaxed = true)
        val configuration = ConnectionConfiguration(emptyMap(), 5222, null).apply {
            setConnectionPoint(connectionPoint ?: "")
        }
        val service = TestXMPushServiceCore(observer, configuration, slimConnection, jobScheduler).apply {
            this.pushEnabled = pushEnabled
            this.connected = connected
            this.connecting = connecting
            this.shouldCheckAliveValue = shouldCheckAlive
        }
        val dependencies = RecordingDependencies(
            hasNetwork = hasNetwork,
            networkStateDeferred = networkStateDeferred,
            sdkInt = sdkInt,
            wifiConnected = wifiConnected,
            resetConnectionSwitchEnabled = resetConnectionSwitchEnabled,
        )
        every { observer.resolveNetworkChangedPlan(any(), any(), any(), any(), any(), any()) } answers {
            PushConnectionPlanFactory.planNetworkChanged(args[0] as Boolean, args[1] as Boolean, args[2] as Boolean, args[3] as Boolean, args[4] as Boolean, args[5] as Boolean)
        }
        every { observer.resolveClientChangePlan(any(), any()) } answers { PushConnectionPlanFactory.planClientChange(firstArg(), secondArg()) }
        return Fixture(service, slimConnection, jobScheduler, dependencies, service.jobs, XMPushServiceStockLifecycle(service, dependencies))
    }

    private class TestPushClientsManager : PushClientsManager() {
        var removeCalls = 0
        var listener: PushClientsManager.ClientChangeListener? = null
        override fun removeAllClientChangeListeners() { removeCalls++ }
        override fun addClientChangeListener(clientChangeListener: PushClientsManager.ClientChangeListener) { listener = clientChangeListener }
        override fun getActiveClientCount(): Int = 0
    }

    private data class Fixture(
        val service: TestXMPushServiceCore,
        val slimConnection: SlimConnection,
        val jobScheduler: JobScheduler,
        val dependencies: RecordingDependencies,
        val jobs: MutableList<XMPushServiceJob>,
        val lifecycle: XMPushServiceStockLifecycle,
    )

    private class RecordingDependencies(
        var hasNetwork: Boolean,
        var networkStateDeferred: Boolean,
        var sdkInt: Int = 28,
        var wifiConnected: Boolean = false,
        var resetConnectionSwitchEnabled: Boolean = false,
    ) : XMPushServiceStockLifecycle.Dependencies {
        var prepareAccountCalls = 0
        var registeredAccountChangeListener: MIPushAccountUtils.PushAccountChangeListener? = null

        override fun activeNetworkName(context: Context): String = "mobile"

        override fun hasNetwork(context: Context): Boolean = hasNetwork

        override fun isNetworkStateDeferred(context: Context): Boolean = networkStateDeferred

        override fun initializeRegion(service: XMPushServiceCore) = Unit

        override fun isBootCompleted(): Boolean = false

        override fun notifyServiceStarted(service: XMPushServiceCore) = Unit

        override fun prepareAccount(service: XMPushServiceCore) {
            prepareAccountCalls++
        }

        override fun setAccountChangeListener(
            listener: MIPushAccountUtils.PushAccountChangeListener,
        ) {
            registeredAccountChangeListener = listener
        }

        override fun sdkInt(): Int = sdkInt

        override fun isWifiConnected(context: Context): Boolean = wifiConnected

        override fun isResetConnectionSwitchEnabled(context: Context): Boolean =
            resetConnectionSwitchEnabled
    }
}
