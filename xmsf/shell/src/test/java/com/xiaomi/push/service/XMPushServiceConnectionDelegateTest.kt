package com.xiaomi.push.service

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import com.xiaomi.slim.SlimConnection
import com.xiaomi.smack.Connection
import com.xiaomi.smack.ConnectionConfiguration
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
class XMPushServiceConnectionDelegateTest {
    @Test
    fun `connect reuses the service owned stock slim connection`() {
        val observer = mockk<IPushRuntimeObserver>(relaxed = true)
        val configuration = ConnectionConfiguration(emptyMap(), 5222, null)
        val slimConnection = mockk<SlimConnection>(relaxed = true)
        val connectivityManager = mockk<ConnectivityManager>(relaxed = true)
        val service = TestXMPushServiceCore(observer, configuration, slimConnection)
        service.systemServices[Context.CONNECTIVITY_SERVICE] = mockk<ConnectivityManager>(relaxed = true)
        every { observer.resolveConnectionAttemptPlan(false, false) } returns PushConnectionAttemptPlan(
            action = PushConnectionAttemptAction.Connect,
            eventAction = "connect_start",
        )

        XMPushServiceConnectionDelegate(service).connect()

        assertSame(slimConnection, service.currentConnection)
        assertEquals(1, service.slimPacketListenerCalls)
    }
}
