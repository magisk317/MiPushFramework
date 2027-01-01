package io.github.magisk317.mipush.network

import io.github.magisk317.mipush.common.utils.logI
import io.github.magisk317.mipush.common.utils.logW

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.os.Handler
import android.os.Looper
import com.xiaomi.push.service.ConnectionChangeReceiver
import io.github.magisk317.mipush.control.PushControllerUtils
import io.github.magisk317.mipush.runtime.PushRuntime
import io.github.magisk317.mipush.service.XMPushServiceLifecycleBridge

/**
 * Process-lifetime default-network callback — the reliable replacement for betting reconnection
 * on CONNECTIVITY_CHANGE broadcasts.
 *
 * The vendor ConnectionChangeReceiver only lives while XMPushService exists, and the broadcast
 * only arrives when the system actually observes a connectivity *change*; the 2027-01 noon case
 * had neither (service alive, network never formally flipped, channel dead). A registered
 * NetworkCallback is driven by ConnectivityService itself on every default-network lifecycle
 * event and never routes through the broadcast pipeline the ROM can suppress.
 *
 * The kick reuses the proven vendor path instead of reimplementing reconnection: exactly what
 * ConnectionChangeReceiver does when the service exists (heartbeat network-identity refresh +
 * the networkChanged plan). No service start is issued from here: a background process must not
 * start services outside platform exemptions, and when the service does not exist there is no
 * channel to keep. The runtime-level leg (registration replay + connection request) is
 * availability-only: its semantics ("a network became usable") are wrong on onLost, where the
 * vendor dispatch alone re-evaluates and the plan decides whether to reconnect or re-arm.
 *
 * Weak-coverage devices flap the default network in bursts (WiFi ↔ cellular). Events are
 * coalesced trailing-edge: each event re-arms one pending kick [KICK_COALESCE_MS] after the
 * last event, so a burst produces exactly one evaluation, executed against the live network
 * state at run time. The runtime-availability flag is OR-merged across the burst on purpose:
 * during a default-network switch ConnectivityService delivers onAvailable(new) before
 * onLost(old), so a last-event-wins flag would systematically suppress the availability leg
 * after every switch. A leading-edge throttle was rejected: dropping the *last* event of a
 * burst could delay real recovery until the watchdog floor, which is the opposite of what
 * this monitor is for.
 *
 * Threading: the platform's only public NetworkCallback constructors are the bare one and the
 * flag one — there is no public Handler/Executor constructor — and the bare one documents
 * dispatch on the calling thread's Looper. [register] therefore runs on the main thread (its
 * only caller is Application.onCreate) and every callback, including ConnectivityService's
 * replay at registration time, lands on main: exactly the thread where a CONNECTIVITY_CHANGE
 * receiver would have executed, so vendor connection state is only ever touched from main and
 * the coalescing state needs no synchronization. The whole callback body is guarded: the
 * keeper must never become a crash point.
 */
object PushNetworkConnectivityMonitor {

    /** Trailing-edge coalescing window for connectivity bursts. */
    private const val KICK_COALESCE_MS = 5_000L

    private val mainHandler = Handler(Looper.getMainLooper())

    private var callback: ConnectivityManager.NetworkCallback? = null

    // Main-looper confined; touched without synchronization by design.
    private var pendingKick: Runnable? = null
    private var pendingAnnounceRuntime = false

    @Synchronized
    fun register(context: Context) {
        if (callback != null) return
        val appContext = context.applicationContext
        val manager = appContext.getSystemService(ConnectivityManager::class.java) ?: run {
            logW("network monitor not registered: ConnectivityManager unavailable")
            return
        }
        // Dispatch confinement depends on registering from the main thread (see class KDoc);
        // fail loudly (into the caller's keeper guard, logged) if that is ever violated.
        check(Looper.myLooper() == Looper.getMainLooper()) {
            "network monitor must be registered from the main thread"
        }
        val networkCallback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) = kick(appContext, "onAvailable", announceRuntime = true)

            override fun onLost(network: Network) = kick(appContext, "onLost", announceRuntime = false)
        }
        runCatching { manager.registerDefaultNetworkCallback(networkCallback) }
            .onSuccess {
                callback = networkCallback
                logI("network monitor registered via default network callback")
            }
            .onFailure { error ->
                logW("network monitor registration failed: ${error.message}")
            }
    }

    private fun kick(appContext: Context, source: String, announceRuntime: Boolean) {
        // Already main-confined per the registration contract; post anyway so the coalescing
        // state stays main-confined even if that contract is ever relaxed.
        mainHandler.post {
            pendingAnnounceRuntime = pendingAnnounceRuntime || announceRuntime
            pendingKick?.let { mainHandler.removeCallbacks(it) }
            val runnable = Runnable {
                pendingKick = null
                val announce = pendingAnnounceRuntime
                pendingAnnounceRuntime = false
                kickOnMain(appContext, source, announce)
            }
            pendingKick = runnable
            mainHandler.postDelayed(runnable, KICK_COALESCE_MS)
        }
    }

    private fun kickOnMain(appContext: Context, source: String, announceRuntime: Boolean) {
        runCatching {
            // Same posture as the other keeper paths: a user-disabled push service is not
            // resurrected by connectivity churn.
            if (!PushControllerUtils.isPrefsEnable(appContext)) return
            XMPushServiceLifecycleBridge.withService { service ->
                runCatching {
                    // Same dispatch the dynamic vendor receiver performs on CONNECTIVITY_CHANGE
                    // (bidirectional by design): heartbeat strategy refresh plus the
                    // service-side networkChanged plan.
                    ConnectionChangeReceiver(service).onReceive(
                        appContext,
                        Intent("android.net.conn.CONNECTIVITY_CHANGE"),
                    )
                }.onFailure { error ->
                    logW("network monitor vendor kick failed source=$source: ${error.message}")
                }
            }
            if (announceRuntime) {
                runCatching {
                    PushRuntime.handleNetworkAvailable("PushNetworkConnectivityMonitor.$source")
                }.onFailure { error ->
                    logW("network monitor runtime kick failed source=$source: ${error.message}")
                }
            }
        }.onFailure { error ->
            logW("network monitor kick failed source=$source: ${error.message}")
        }
    }
}
