package io.github.magisk317.mipush.push.pipeline

import android.content.Context
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap

/** Persistent package fence and unregister outbox between explicit SDK logout and next login. */
object LogoutFenceStore {
    private const val PREFS = "mipush_logout_fence"
    private const val KEY_PREFIX = "fence:"
    private const val PENDING_PREFIX = "pending_unregister:"
    private const val LAST_ATTEMPT_PREFIX = "last_unregister_attempt:"
    private const val REGISTER_REQUEST_PREFIX = "register_request:"
    private val processFences = ConcurrentHashMap<String, Long>()
    private val processRegistrationRequests = ConcurrentHashMap<String, Long>()
    const val RETRY_INTERVAL_MS = 30_000L
    private const val MAX_PAYLOAD_BYTES = 512 * 1024

    data class PendingUnregistration(val packageName: String, val payload: ByteArray)

    fun fence(context: Context, packageName: String): Boolean {
        if (packageName.isBlank() || packageName == contextPackageName(context)) return false
        // Fail closed in-process even if durable storage is temporarily unavailable.
        val scope = scopedKey(context, packageName)
        val fencedAt = System.currentTimeMillis()
        processFences[scope] = fencedAt
        processRegistrationRequests.remove(scope)
        try {
            preferences(context).edit()
                .putLong(fenceKey(packageName), fencedAt)
                .remove(registerRequestKey(packageName))
                .commit()
        } catch (_: Throwable) {
            // The in-process fence above remains active; a later reconnect retries persistence.
        }
        return true
    }

    fun noteRegistrationRequest(context: Context, packageName: String) {
        if (packageName.isBlank() || packageName == context.packageName) return
        val scope = scopedKey(context, packageName)
        val prefs = runCatching { preferences(context) }.getOrNull()
        val fenceAt = processFences[scope] ?: runCatching {
            prefs?.getLong(fenceKey(packageName), 0L) ?: 0L
        }.getOrDefault(0L)
        val requestAt = maxOf(System.currentTimeMillis(), fenceAt + 1L)
        processRegistrationRequests[scope] = requestAt
        try {
            prefs?.edit()?.putLong(registerRequestKey(packageName), requestAt)?.commit()
        } catch (_: Throwable) {
            // The in-process request timestamp remains authoritative for this process.
        }
    }

    fun registrationCanOpen(context: Context, packageName: String): Boolean {
        if (!isFenced(context, packageName)) return true
        val scope = scopedKey(context, packageName)
        val processFenceAt = processFences[scope]
        val processRequestAt = processRegistrationRequests[scope]
        if (processFenceAt != null) return processRequestAt != null && processRequestAt > processFenceAt
        return runCatching {
            val prefs = preferences(context)
            val fenceAt = prefs.getLong(fenceKey(packageName), Long.MAX_VALUE)
            val requestAt = prefs.getLong(registerRequestKey(packageName), 0L)
            requestAt > fenceAt
        }.getOrDefault(false)
    }

    fun isFenced(context: Context, packageName: String?): Boolean {
        if (packageName.isNullOrBlank() || packageName == contextPackageName(context)) return false
        return try {
            processFences.containsKey(scopedKey(context, packageName)) || preferences(context).contains(fenceKey(packageName))
        } catch (_: Throwable) {
            processFences.containsKey(scopedKey(context, packageName))
        }
    }

    /** Persist before forwarding to XMPushServiceCore so a process death cannot lose logout. */
    fun queueUnregistration(context: Context, packageName: String, payload: ByteArray?): Boolean {
        if (packageName.isBlank() || packageName == contextPackageName(context) || payload == null || payload.isEmpty() || payload.size > MAX_PAYLOAD_BYTES) {
            return false
        }
        val prefs = preferences(context)
        return prefs.edit()
            .putString(pendingKey(packageName), Base64.getEncoder().encodeToString(payload))
            .putLong(lastAttemptKey(packageName), 0L)
            .commit()
    }

    fun pendingPackageNames(context: Context): List<String> = preferences(context).all.keys
        .asSequence()
        .filter { it.startsWith(PENDING_PREFIX) }
        .map { it.removePrefix(PENDING_PREFIX) }
        .filter(String::isNotBlank)
        .toList()

    /** Atomically claims a retry slot; duplicate connection callbacks cannot flood the server. */
    @Synchronized
    fun claimPendingUnregistration(
        context: Context,
        packageName: String,
        nowMs: Long = System.currentTimeMillis(),
    ): PendingUnregistration? {
        val prefs = preferences(context)
        val encoded = prefs.getString(pendingKey(packageName), null) ?: return null
        val lastAttempt = prefs.getLong(lastAttemptKey(packageName), 0L)
        if (lastAttempt > 0L && nowMs - lastAttempt < RETRY_INTERVAL_MS) return null
        val payload = runCatching { Base64.getDecoder().decode(encoded) }.getOrNull()
            ?.takeIf { it.isNotEmpty() && it.size <= MAX_PAYLOAD_BYTES } ?: return null
        if (!prefs.edit().putLong(lastAttemptKey(packageName), nowMs).commit()) return null
        return PendingUnregistration(packageName, payload)
    }

    fun clearPendingUnregistration(context: Context, packageName: String) {
        preferences(context).edit()
            .remove(pendingKey(packageName))
            .remove(lastAttemptKey(packageName))
            .remove(registerRequestKey(packageName))
            .apply()
    }

    fun clear(context: Context, packageName: String) {
        if (packageName.isBlank()) return
        val scope = scopedKey(context, packageName)
        processFences.remove(scope)
        processRegistrationRequests.remove(scope)
        preferences(context).edit()
            .remove(fenceKey(packageName))
            .remove(pendingKey(packageName))
            .remove(lastAttemptKey(packageName))
            .apply()
    }

    private fun preferences(context: Context) =
        safeApplicationContext(context).getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun safeApplicationContext(context: Context): Context =
        runCatching { context.applicationContext }.getOrNull() ?: context

    private fun contextPackageName(context: Context): String? =
        runCatching { safeApplicationContext(context).packageName }.getOrNull()

    private fun scopedKey(context: Context, packageName: String) =
        "${contextPackageName(context) ?: "unknown"}:$packageName"

    private fun fenceKey(packageName: String) = KEY_PREFIX + packageName
    private fun pendingKey(packageName: String) = PENDING_PREFIX + packageName
    private fun lastAttemptKey(packageName: String) = LAST_ATTEMPT_PREFIX + packageName
    private fun registerRequestKey(packageName: String) = REGISTER_REQUEST_PREFIX + packageName
}
