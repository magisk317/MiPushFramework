package io.github.magisk317.mipush.notification

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit

class NotificationServiceDumpCacheTest {
    @Test
    fun `reuses one snapshot and expires it from completion time`() {
        var now = 0L
        var reads = 0
        val cache = NotificationServiceDumpCache(clockMillis = { now }) {
            now += 900L
            "dump ${++reads}"
        }

        val first = cache.current()
        now += 2_999L
        assertSame(first, cache.current())
        now++
        assertEquals("dump 2", cache.current()?.output)
    }

    @Test
    fun `failed dump backs off, then retries or resets on invalidation`() {
        var now = 0L
        var reads = 0
        val cache = NotificationServiceDumpCache(clockMillis = { now }) {
            reads++
            if (reads < 3) null else "recovered"
        }

        assertNull(cache.current())
        now += 9_999L
        assertNull(cache.current())
        assertEquals(1, reads)
        now++
        assertNull(cache.current())
        assertEquals(2, reads)
        cache.invalidate()
        assertEquals("recovered", cache.current()?.output)
    }

    @Test
    fun `concurrent readers do not wait and invalidation discards the ongoing dump`() {
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        var reads = 0
        val cache = NotificationServiceDumpCache {
            val number = ++reads
            started.countDown()
            assertTrue(release.await(5, TimeUnit.SECONDS))
            "dump $number"
        }
        val ongoing = FutureTask { cache.current() }
        Thread(ongoing).apply { isDaemon = true }.start()

        try {
            assertTrue(started.await(5, TimeUnit.SECONDS))
            assertNull(cache.current())
            cache.invalidate()
        } finally {
            release.countDown()
        }
        assertNull(ongoing.get(5, TimeUnit.SECONDS))
        assertEquals("dump 2", cache.current()?.output)
        assertEquals(2, reads)
    }
}
