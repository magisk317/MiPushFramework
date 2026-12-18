package io.github.magisk317.mipush.manager.xmsfdelivery

import android.app.Activity
import android.content.Intent
import android.os.Build
import android.os.Bundle
import java.util.concurrent.ConcurrentHashMap

/**
 * Transparent relay that starts a third-party installer for result so a
 * handoff gets a push channel on top of the PackageManager polling.
 *
 * The installer comes back through [onActivityResult]: InstallerX Revived
 * answers `Intent.EXTRA_RETURN_RESULT` with RESULT_OK plus
 * `android.content.pm.extra.INSTALL_RESULT`, or RESULT_FIRST_USER with the
 * legacy failure code. An installer that ignores the extra still finishes its
 * activity eventually, so even a plain cancel is information. Whatever is not
 * answered resolves as [HandoffTerminal.Unknown] and changes nothing: the
 * caller keeps polling.
 *
 * The relay re-grants the APK uri to the target itself: the original
 * `FLAG_GRANT_READ_URI_PERMISSION` rides the first startActivity, and the
 * forward here is the call that actually reaches the installer.
 */
internal class XmsfHandoffActivity : Activity() {

    private var requestId = NO_REQUEST

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val requestId = intent.getLongExtra(EXTRA_REQUEST_ID, NO_REQUEST)
        val handoff = handoffExtra()
        this.requestId = requestId
        if (requestId == NO_REQUEST || handoff?.`package` == null) {
            if (requestId != NO_REQUEST) {
                InstallHandoffResults.resolve(requestId, HandoffTerminal.Unknown)
            }
            finish()
            return
        }
        if (savedInstanceState != null) {
            // Recreation after process or config death cannot restore the
            // startActivityForResult token, and relaunching it would open a
            // second installer. Unknown keeps the polling fallback honest.
            InstallHandoffResults.resolve(requestId, HandoffTerminal.Unknown)
            finish()
            return
        }
        handoff.data?.let { uri ->
            runCatching {
                grantUriPermission(handoff.`package`, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }.onFailure {
                // A refused grant surfaces moments later as the installer
                // failing to read the APK; its own result path reports that.
                InstallHandoffResults.resolve(requestId, HandoffTerminal.Unknown)
                finish()
                return
            }
        }
        runCatching { startActivityForResult(handoff, REQUEST_CODE) }
            .onFailure {
                InstallHandoffResults.resolve(requestId, HandoffTerminal.Unknown)
                finish()
            }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_CODE && requestId != NO_REQUEST) {
            InstallHandoffResults.resolve(requestId, terminalOf(resultCode, data))
        }
        finish()
    }

    override fun onDestroy() {
        // Task swiped while the installer was up: resolve Unknown so a waiting
        // caller does not sit on a deferred that can never complete.
        if (requestId != NO_REQUEST) {
            InstallHandoffResults.resolve(requestId, HandoffTerminal.Unknown)
        }
        super.onDestroy()
    }

    @Suppress("DEPRECATION")
    private fun handoffExtra(): Intent? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(EXTRA_HANDOFF_INTENT, Intent::class.java)
        } else {
            intent.getParcelableExtra(EXTRA_HANDOFF_INTENT)
        }

    private fun terminalOf(resultCode: Int, data: Intent?): HandoffTerminal = when (resultCode) {
        RESULT_OK -> {
            val installResult = data?.getIntExtra(EXTRA_INSTALL_RESULT, 0) ?: 0
            if (installResult == 0) {
                HandoffTerminal.Confirmed
            } else {
                HandoffTerminal.InstallerFailed(installResult)
            }
        }
        RESULT_CANCELED -> HandoffTerminal.Cancelled
        else -> HandoffTerminal.InstallerFailed(
            data?.getIntExtra(EXTRA_INSTALL_RESULT, resultCode) ?: resultCode,
        )
    }

    companion object {
        const val EXTRA_REQUEST_ID = "io.github.magisk317.mipush.extra.HANDOFF_REQUEST_ID"
        const val EXTRA_HANDOFF_INTENT = "io.github.magisk317.mipush.extra.HANDOFF_INTENT"

        private const val NO_REQUEST = -1L
        private const val REQUEST_CODE = 0x4D50
        private const val EXTRA_INSTALL_RESULT = "android.content.pm.extra.INSTALL_RESULT"
    }
}

/**
 * One-shot relay of activity results from [XmsfHandoffActivity] back to the
 * delivery that started it. Keyed by request id because the activity may be
 * recreated while the original handoff is still being waited on elsewhere.
 */
internal object InstallHandoffResults {

    private const val MAX_PENDING = 8

    private val pending = ConcurrentHashMap<Long, (HandoffTerminal) -> Unit>()

    fun register(requestId: Long, callback: (HandoffTerminal) -> Unit) {
        // Handoffs are rare, but a relay that dies without resolving would
        // leak its callback; the cap retires the oldest silently.
        if (pending.size >= MAX_PENDING) {
            val oldest = pending.keys.minOrNull()
            if (oldest != null) {
                pending.remove(oldest)
            }
        }
        pending[requestId] = callback
    }

    fun resolve(requestId: Long, terminal: HandoffTerminal) {
        pending.remove(requestId)?.invoke(terminal)
    }
}
