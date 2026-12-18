package io.github.magisk317.mipush.receiver

import java.io.File
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ManagerRelaunchReceiverContractTest {
    @Test
    fun `relaunch relay is signature-guarded and single-target`() {
        val manifest = File("src/main/AndroidManifest.xml").readText()
        assertTrue(
            manifest.contains("android:name=\"com.xiaomi.xmsf.permission.MANAGER_RELAUNCH\""),
            "the MANAGER_RELAUNCH permission must stay declared",
        )
        assertTrue(
            manifest.contains("android:permission=\"com.xiaomi.xmsf.permission.MANAGER_RELAUNCH\""),
            "the receiver must stay guarded by the signature permission",
        )

        val source = File("src/main/java/io/github/magisk317/mipush/receiver/ManagerRelaunchReceiver.kt")
            .readText()
        // The point of the relay: root am-start, never an in-process startActivity (BAL).
        assertTrue(source.contains("am start --user"))
        assertTrue(source.contains("AppRootAccessFacade.runRootCommand"))
        assertFalse(source.contains("startActivity"))
        // A dedicated relay, not a general launcher: the target package is a constant.
        assertTrue(source.contains("\"io.github.magisk317.mipush\""))
    }
}
