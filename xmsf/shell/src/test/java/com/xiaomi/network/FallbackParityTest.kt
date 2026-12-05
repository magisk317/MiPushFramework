package com.xiaomi.network

import com.xiaomi.test.TestNetworkContext
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test
import java.io.IOException

class FallbackParityTest {
    @Test
    fun `failed access history changes weighted host ordering`() {
        val fallback = Fallback("primary.example")
        fallback.addHost(WeightedHost("backup.example", 0))
        assertEquals("backup.example", fallback.getHosts(true).first())

        fallback.failedHost("backup.example", 10L, 0L, IOException("first"))
        fallback.failedHost("backup.example", 10L, 0L, IOException("second"))

        assertEquals("primary.example", fallback.getHosts(true).first())
    }

    @Test
    fun `missing local bucket returns ineffective refresh proxy`() {
        val context = TestNetworkContext(networkAvailable = false)
        val fallback = HostManager(context).getFallbacksByHost("missing.example", false)

        requireNotNull(fallback)
        assertFalse(fallback.isEffective())
        assertEquals("missing.example", fallback.getHosts(true).last())
    }
}
