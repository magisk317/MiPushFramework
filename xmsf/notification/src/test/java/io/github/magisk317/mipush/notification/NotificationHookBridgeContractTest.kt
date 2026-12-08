package io.github.magisk317.mipush.notification

import io.github.magisk317.mipush.common.notification.ChannelNameEnricher
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class NotificationHookBridgeContractTest {
    @Test
    fun exposesVersionedRuntimeContract() {
        assertEquals(2, NotificationHookBridge.HOOK_API_VERSION)
        val methods = NotificationHookBridge::class.java.declaredMethods.map { it.name }.toSet()

        assertTrue("notify" in methods)
        assertTrue("cancel" in methods)
        assertTrue("createNotificationChannels" in methods)
        assertTrue("getNotificationChannels" in methods)
        assertTrue("createNotificationChannelGroups" in methods)
        assertTrue("getNotificationChannelGroups" in methods)
        assertTrue("areNotificationsEnabled" in methods)
        assertTrue("getActiveNotifications" in methods)
        assertTrue("notifyAsTargetPackage" in methods)
        assertTrue("cancelAsTargetPackage" in methods)
    }

    @Test
    fun `post result keeps target ownership as a structured contract`() {
        val result = NotificationHookBackend.PostResult(
            posted = true,
            owner = NotificationHookBackend.PostOwner.TARGET,
            reason = "target_enqueue",
        )

        assertTrue(result.posted)
        assertEquals(NotificationHookBackend.PostOwner.TARGET, result.owner)
        assertEquals("target_enqueue", result.reason)
    }

    @Test
    fun `permission failures cannot disable channel lists for other packages`() {
        assertFalse(shouldMemoizeSecurityFailure("notify"))
        assertFalse(shouldMemoizeSecurityFailure("cancel"))
        assertFalse(shouldMemoizeSecurityFailure("getNotificationChannels"))
        assertFalse(shouldMemoizeSecurityFailure("getNotificationChannelGroups"))
        assertTrue(shouldMemoizeSecurityFailure("getActiveNotifications"))
    }

    @Test
    fun `root name enrichment is required for missing or truncated channel names`() {
        assertFalse(ChannelNameEnricher.needsEnrichment("Messages"))
        assertTrue(ChannelNameEnricher.needsEnrichment(null))
        assertTrue(ChannelNameEnricher.needsEnrichment(""))
        assertTrue(ChannelNameEnricher.needsEnrichment("  "))
        assertTrue(ChannelNameEnricher.needsEnrichment("Updates\u2026"))
        assertTrue(ChannelNameEnricher.needsEnrichment("Updates... "))
    }

    @Test
    fun `notification optional probes preserve missing method for fallback`() {
        val source = resolveSource(
            "src/main/java/io/github/magisk317/mipush/notification/NotificationHookBackend.kt",
        ).readText()

        assertTrue("JavaCalls.callStaticMethodOrThrow" in source)
        assertTrue("JavaCalls.callMethodOrThrow" in source)
        assertTrue("NotificationManagerReflection.findMethod" in source)
        assertTrue("createNotificationChannelsForPackage" in source)
        assertTrue("JavaCalls.callStaticMethod(" !in source)
        assertTrue("JavaCalls.callMethod(" !in source)
    }

    @Test
    fun `miui notification field and setter absence is a compatibility boundary`() {
        val source = resolveSource(
            "src/main/java/io/github/magisk317/mipush/notification/NotificationHookBackend.kt",
        ).readText()

        assertTrue("NoSuchFieldException" in source)
        assertTrue("NoSuchMethodException" in source)
        assertFalse("BackendLog.w(TAG, \"extraNotification is null!\")" in source)
    }

    private fun resolveSource(relativePath: String): java.io.File =
        listOf(java.io.File(relativePath), java.io.File("xmsf/shell/$relativePath"))
            .firstOrNull(java.io.File::isFile)
            ?: error("Source not found: $relativePath")
}
