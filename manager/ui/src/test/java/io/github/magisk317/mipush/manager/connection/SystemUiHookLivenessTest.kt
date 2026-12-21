package io.github.magisk317.mipush.manager.connection

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SystemUiHookLivenessTest {

    @Test
    fun `never when no heartbeat was ever seen`() {
        assertEquals(SystemUiHookLiveness.NEVER, classifySystemUiHook(seenAtMs = 0L, nowMs = 10_000_000L))
        assertEquals(SystemUiHookLiveness.NEVER, classifySystemUiHook(seenAtMs = -1L, nowMs = 10_000_000L))
    }

    @Test
    fun `live within three heartbeat intervals and stale beyond them`() {
        val now = 10_000_000L
        assertEquals(SystemUiHookLiveness.LIVE, classifySystemUiHook(seenAtMs = now - 60_000L, nowMs = now))
        assertEquals(SystemUiHookLiveness.LIVE, classifySystemUiHook(seenAtMs = now - SYSTEM_UI_HOOK_STALE_MS, nowMs = now))
        assertEquals(SystemUiHookLiveness.STALE, classifySystemUiHook(seenAtMs = now - SYSTEM_UI_HOOK_STALE_MS - 1L, nowMs = now))
        // A future-dated heartbeat (clock adjustment) must read as live, not stale.
        assertEquals(SystemUiHookLiveness.LIVE, classifySystemUiHook(seenAtMs = now + 5_000L, nowMs = now))
    }

    @Test
    fun `commit drift is the stale-hook proof after a module update`() {
        assertTrue(systemUiHookCommitIsStale("aaa", "bbb"))
        assertFalse(systemUiHookCommitIsStale("aaa", "aaa"))
        // An old runtime that never carried a commit must not fabricate drift.
        assertFalse(systemUiHookCommitIsStale("", "bbb"))
        assertFalse(systemUiHookCommitIsStale("aaa", ""))
    }
}
