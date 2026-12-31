package io.github.magisk317.mipush.runtime.service

import io.github.magisk317.mipush.common.utils.Utils
import java.util.concurrent.ConcurrentHashMap

/**
 * Product-only coalescing for local registration history. Stock 7.4.67-C does not transport-dedupe
 * registration; this helper must never decide whether a registration intent reaches the core.
 */
object RegistrationRecordDeduper {
    const val DEDUP_WINDOW_MS = 30_000L

    private data class RegistrationKey(
        val userId: Int,
        val packageName: String,
    )

    private val lastRecordedAtMs = ConcurrentHashMap<RegistrationKey, Long>()

    @JvmStatic
    fun shouldSkip(
        packageName: String?,
        nowMs: Long = System.currentTimeMillis(),
        userId: Int = currentUserId(),
    ): Boolean {
        val scopedUserId = requireValidUserId(userId)
        if (packageName.isNullOrBlank()) return false
        val previous = lastRecordedAtMs.put(RegistrationKey(scopedUserId, packageName), nowMs)
        val skip = previous != null && nowMs - previous < DEDUP_WINDOW_MS
        return skip
    }

    @JvmStatic
    fun markRecorded(
        packageName: String?,
        nowMs: Long = System.currentTimeMillis(),
        userId: Int = currentUserId(),
    ) {
        val scopedUserId = requireValidUserId(userId)
        if (packageName.isNullOrBlank()) return
        lastRecordedAtMs[RegistrationKey(scopedUserId, packageName)] = nowMs
    }

    @JvmStatic
    fun reset() {
        lastRecordedAtMs.clear()
    }

    @JvmStatic
    fun reset(packageName: String, userId: Int = currentUserId()) {
        val scopedUserId = requireValidUserId(userId)
        lastRecordedAtMs.remove(RegistrationKey(scopedUserId, packageName))
    }

    private fun currentUserId(): Int = runCatching { Utils.myUserId() }
        .getOrNull()
        ?.takeIf { it >= 0 }
        ?: error("Unable to resolve current Android user id")

    private fun requireValidUserId(userId: Int): Int {
        require(userId >= 0) { "Invalid Android user id: $userId" }
        return userId
    }
}
