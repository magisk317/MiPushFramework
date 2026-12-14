package io.github.magisk317.mipush.push.pipeline

import io.github.magisk317.mipush.testing.mockContext
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class LogoutFenceStoreTest {
    @Test
    fun `fence survives reads and clear removes it`() {
        val context = mockContext()
        assertFalse(LogoutFenceStore.isFenced(context, "com.example.app"))
        assertTrue(LogoutFenceStore.fence(context, "com.example.app"))
        assertTrue(LogoutFenceStore.isFenced(context, "com.example.app"))
        LogoutFenceStore.clear(context, "com.example.app")
        assertFalse(LogoutFenceStore.isFenced(context, "com.example.app"))
    }

    @Test
    fun `queued unregister is claimed once per retry interval`() {
        val context = mockContext()
        val payload = byteArrayOf(1, 2, 3)
        assertTrue(LogoutFenceStore.queueUnregistration(context, "com.example.app", payload))
        val first = LogoutFenceStore.claimPendingUnregistration(context, "com.example.app", nowMs = 1000L)
        assertNotNull(first)
        assertArrayEquals(payload, first!!.payload)
        assertTrue(LogoutFenceStore.claimPendingUnregistration(context, "com.example.app", nowMs = 1001L) == null)
        assertNotNull(LogoutFenceStore.claimPendingUnregistration(context, "com.example.app", nowMs = 31_001L))
    }

}
