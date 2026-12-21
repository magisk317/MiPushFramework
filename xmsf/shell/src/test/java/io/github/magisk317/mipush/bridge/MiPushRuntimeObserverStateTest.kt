package io.github.magisk317.mipush.bridge

import com.xiaomi.push.service.TestXMPushServiceCore
import com.xiaomi.smack.Connection
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test

class MiPushRuntimeObserverStateTest {
    @Test
    fun `replacing service drops active connection from previous binding`() {
        val state = MiPushRuntimeObserverState()
        val firstService = TestXMPushServiceCore(mockk(relaxed = true))
        val secondService = TestXMPushServiceCore(mockk(relaxed = true))
        val connection = mockk<Connection>(relaxed = true)

        state.replaceService(firstService)
        state.setActiveConnection(connection)
        state.replaceService(secondService)

        assertSame(secondService, state.service())
        assertNull(state.currentServiceLifecycleRuntime(firstService))
        assertNull(state.activeServiceFor(connection))
    }

    @Test
    fun `clearing service drops binding and active connection`() {
        val state = MiPushRuntimeObserverState()
        val service = TestXMPushServiceCore(mockk(relaxed = true))
        val connection = mockk<Connection>(relaxed = true)

        state.replaceService(service)
        state.setActiveConnection(connection)
        state.clearService()

        assertNull(state.service())
        assertNull(state.activeServiceFor(connection))
    }

    @Test
    fun `releasing stale connection does not clear current connection`() {
        val state = MiPushRuntimeObserverState()
        val service = TestXMPushServiceCore(mockk(relaxed = true))
        val activeConnection = mockk<Connection>(relaxed = true)
        val staleConnection = mockk<Connection>(relaxed = true)
        service.currentConnection = activeConnection

        state.replaceService(service)
        state.setActiveConnection(activeConnection)
        state.releaseConnection(staleConnection)

        assertSame(service, state.activeServiceFor(activeConnection))
        assertSame(activeConnection, service.currentConnection)

        state.releaseConnection(activeConnection)

        assertNull(state.activeServiceFor(activeConnection))
        assertNull(service.currentConnection)
    }
}
