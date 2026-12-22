package com.xiaomi.xmsf.utils

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class HookPresenceStoreTest {

    @AfterEach
    fun tearDown() {
        HookPresenceStore.clear()
    }

    @Test
    fun `record keeps the newest heartbeat per process`() {
        HookPresenceStore.record("com.android.systemui", pid = 123, moduleVersion = "1.0", gitCommit = "aaa", nowMs = 1_000L)
        HookPresenceStore.record("com.android.systemui", pid = 124, moduleVersion = "1.1", gitCommit = "bbb", nowMs = 2_000L)

        val record = HookPresenceStore.snapshotFor("com.android.systemui")
        assertNotNull(record)
        record!!
        assertEquals(2_000L, record.seenAtMs)
        assertEquals(1_000L, record.firstSeenAtMs)
        assertEquals(124, record.pid)
        assertEquals("1.1", record.moduleVersion)
        assertEquals("bbb", record.gitCommit)
    }

    @Test
    fun `unknown process has no presence`() {
        assertNull(HookPresenceStore.snapshotFor("com.example.nope"))
        assertNull(HookPresenceStore.ageMs("com.example.nope", nowMs = 5_000L))
    }

    @Test
    fun `age never goes negative under clock skew`() {
        HookPresenceStore.record("com.android.systemui", pid = 1, moduleVersion = "", gitCommit = "", nowMs = 5_000L)
        assertEquals(0L, HookPresenceStore.ageMs("com.android.systemui", nowMs = 1_000L))
        assertEquals(3_000L, HookPresenceStore.ageMs("com.android.systemui", nowMs = 8_000L))
    }
}
