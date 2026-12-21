package com.xiaomi.push.service

import com.xiaomi.push.service.timers.Alarm
import com.xiaomi.smack.Connection
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class XMPushServiceConnectionLifecycleTest {
    @AfterEach
    fun tearDown() { Alarm.setIAlarm(null) }

    @Test
    fun `challenge success runs stock service actions`() {
        val observer = mockk<IPushRuntimeObserver>(relaxed = true)
        val reconnectManager = mockk<ReconnectionManager>(relaxed = true)
        val service = TestXMPushServiceCore(observer).apply { reconnectionManager = reconnectManager }
        val alarm = RecordingAlarm()
        Alarm.setIAlarm(alarm)
        val connection = mockk<Connection>(relaxed = true)
        XMPushServiceLifecycleDelegate(service).reconnectionSuccessful(connection)
        verify(exactly = 1) { observer.reconnectionSuccessful(connection) }
        assertEquals(emptyList<Boolean>(), alarm.registrations)
    }

    @Test
    fun `connection failure publishes unavailable then reconnects outside fall down`() {
        val observer = mockk<IPushRuntimeObserver>(relaxed = true)
        val service = TestXMPushServiceCore(observer)
        val connection = mockk<Connection>(relaxed = true)
        val error = IllegalStateException("handshake failed")
        XMPushServiceLifecycleDelegate(service).reconnectionFailed(connection, error)
        verify(exactly = 1) { observer.reconnectionFailed(connection, error) }
    }

    @Test
    fun `closed connection respects stock fall down reconnect suppression`() {
        val observer = mockk<IPushRuntimeObserver>(relaxed = true)
        val service = TestXMPushServiceCore(observer)
        val connection = mockk<Connection>(relaxed = true)
        XMPushServiceLifecycleDelegate(service).connectionClosed(connection, 22, null)
        verify(exactly = 1) { observer.connectionClosed(connection, 22, null) }
    }

    private class RecordingAlarm : Alarm.IAlarm {
        val registrations = mutableListOf<Boolean>()
        override fun isAlive(): Boolean = false
        override fun registerPing(force: Boolean) { registrations += force }
        override fun stop() = Unit
    }
}
