package io.github.magisk317.mipush.feature.main.subpage

import java.io.File
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ManagerSelfRestartContractTest {
    @Test
    fun `the post-runtime relaunch prefers the runtime broadcast and keeps the legacy fallback`() {
        val source = File("src/main/java/io/github/magisk317/mipush/feature/main/subpage/ManagerSelfRestart.kt")
            .readText()
        // Preferred channel: probe the installed runtime, then alarm a broadcast to its receiver.
        assertTrue(source.contains("PendingIntent.getBroadcast"))
        assertTrue(source.contains("getReceiverInfo"))
        assertTrue(source.contains("com.xiaomi.xmsf-vc105"))
        // Degradation path for runtimes without the receiver must not be deleted.
        assertTrue(source.contains("PendingIntent.getActivity"))
        assertTrue(source.contains("legacyActivityRelaunchPendingIntent"))
        // Only the alarm may end the process; no direct activity starts from here.
        assertTrue(source.contains("Process.killProcess(Process.myPid())"))
    }
}
