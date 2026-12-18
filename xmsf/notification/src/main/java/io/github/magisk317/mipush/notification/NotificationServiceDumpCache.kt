package io.github.magisk317.mipush.notification

import android.app.NotificationChannel
import android.app.NotificationChannelGroup
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

internal class NotificationServiceDumpCache(
    private val clockMillis: () -> Long = { TimeUnit.NANOSECONDS.toMillis(System.nanoTime()) },
    private val load: () -> String?,
) {
    data class PackageIdentity(val packageName: String, val uid: Int?, val userId: Int)

    class Snapshot(val output: String) {
        val channels = ConcurrentHashMap<PackageIdentity, List<NotificationChannel?>>()
        val groups = ConcurrentHashMap<PackageIdentity, List<NotificationChannelGroup?>>()
    }

    private data class Entry(val expiresAt: Long, val snapshot: Snapshot?)

    private val lock = Any()
    private var cached: Entry? = null
    private var refreshing = false
    private var generation = 0L

    fun current(): Snapshot? {
        val requestGeneration = synchronized(lock) {
            cached?.takeIf { clockMillis() < it.expiresAt }?.let { return it.snapshot }
            // 其他查询可以直接使用系统结果，无需等当前 root 转储结束。
            if (refreshing) return null
            refreshing = true
            generation
        }
        var fresh: Snapshot? = null
        try {
            fresh = load()?.let(::Snapshot)
        } finally {
            synchronized(lock) {
                refreshing = false
                if (requestGeneration == generation) {
                    val ttl = if (fresh == null) FAILURE_COOLDOWN_MS else DUMP_TTL_MS
                    cached = Entry(clockMillis() + ttl, fresh)
                } else {
                    fresh = null
                }
            }
        }
        return fresh
    }

    fun invalidate() {
        synchronized(lock) {
            generation++
            cached = null
        }
    }

    private companion object {
        const val DUMP_TTL_MS = 3_000L
        const val FAILURE_COOLDOWN_MS = 10_000L
    }
}
