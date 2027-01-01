package com.xiaomi.xmsf

import io.github.magisk317.mipush.manager.api.ManagerProtocol
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class ManifestContractTest {

    @Test
    fun `http service preserves unpermissioned stock bind contract`() {
        val document = parseManifest()
        val service = findApplicationNodeByAndroidName(document = document, tagName = "service", androidName = ".push.service.HttpService")

        assertNotNull(service)
        assertEquals("", service!!.getAttributeNS(ANDROID_NS, "permission"))
        assertEquals("true", service.getAttributeNS(ANDROID_NS, "exported"))
        assertNull(findNodeByAndroidName(document, "permission", "com.xiaomi.xmsf.permission.BIND_HTTP_SERVICE"))
    }

    @Test
    fun `manager runtime binder is signature protected and explicitly discoverable`() {
        val document = parseManifest()
        val permission = findNodeByAndroidName(
            document = document,
            tagName = "permission",
            androidName = ManagerProtocol.SERVICE_PERMISSION,
        )
        val service = findApplicationNodeByAndroidName(
            document = document,
            tagName = "service",
            androidName = ManagerProtocol.RUNTIME_SERVICE_CLASS,
        )

        assertNotNull(permission)
        assertEquals("signature", permission!!.getAttributeNS(ANDROID_NS, "protectionLevel"))
        assertNotNull(service)
        assertEquals("true", service!!.getAttributeNS(ANDROID_NS, "exported"))
        assertEquals(ManagerProtocol.SERVICE_PERMISSION, service.getAttributeNS(ANDROID_NS, "permission"))
        assertEquals("", service.getAttributeNS(ANDROID_NS, "process"))
        val actions = service.getElementsByTagName("action")
        assertTrue(
            (0 until actions.length).any { index ->
                (actions.item(index) as? Element)?.getAttributeNS(ANDROID_NS, "name") ==
                    ManagerProtocol.SERVICE_ACTION
            },
            "Manager runtime service must expose the versioned explicit bind action",
        )
    }

    @Test
    fun `stock compatibility permissions preserve system image callers`() {
        val document = parseManifest()
        listOf(
            "com.xiaomi.xmsf.permission.MIPUSH_RECEIVE",
            "com.xiaomi.xmsf.permission.NOTIFICATION_ACTIVE",
            "com.xiaomi.xmsf.permission.USE_XMSF_UPLOAD",
            "com.xiaomi.xmsf.permission.USE_XMSF_TRAFFIC",
            "com.xiaomi.xmsf.permission.READ_XMSF_LOG",
            "com.xiaomi.xmsf.permission.CHANNEL",
            "com.xiaomi.push.permission.PUSH_SUPPORT",
            "com.xiaomi.xmsf.permission.UPDATE_KA_CONFIG",
        ).forEach { permissionName ->
            val permission = findNodeByAndroidName(document, "permission", permissionName)
            assertNotNull(permission, "Missing $permissionName")
            assertEquals(
                "signatureOrSystem",
                permission!!.getAttributeNS(ANDROID_NS, "protectionLevel"),
                "$permissionName must preserve the stock privileged/system-image caller boundary",
            )
        }
    }

    @Test
    fun `keep alive process observer requests the stock activity watcher permission`() {
        val document = parseManifest()

        assertNotNull(
            findNodeByAndroidName(
                document,
                "uses-permission",
                "android.permission.SET_ACTIVITY_WATCHER",
            ),
            "Stock XMSF 7.4.67-C requests SET_ACTIVITY_WATCHER for ProcessMonitor callbacks",
        )
    }

    @Test
    fun `island and keep alive preference providers preserve guarded authorities`() {
        val document = parseManifest()

        assertApplicationNodeAttribute(
            document,
            "provider",
            "com.xiaomi.xmsf.provider.IslandPreferenceProvider",
            "authorities",
            "com.xiaomi.xmsf.island.prefs",
        )
        assertApplicationNodeAttribute(
            document,
            "provider",
            "com.xiaomi.xmsf.provider.IslandPreferenceProvider",
            "exported",
            "true",
        )
        assertApplicationNodeAttribute(
            document,
            "provider",
            "com.xiaomi.xmsf.provider.IslandPreferenceProvider",
            "permission",
            "",
        )
        assertApplicationNodeAttribute(
            document,
            "provider",
            "com.xiaomi.xmsf.provider.KeepAlivePreferenceProvider",
            "authorities",
            "com.xiaomi.xmsf.keepalive.prefs",
        )
        assertApplicationNodeAttribute(
            document,
            "provider",
            "com.xiaomi.xmsf.provider.KeepAlivePreferenceProvider",
            "readPermission",
            "com.xiaomi.xmsf.permission.READ_KEEPALIVE_PREFS",
        )
        assertApplicationNodeAttribute(
            document,
            "provider",
            "com.xiaomi.xmsf.provider.KeepAlivePreferenceProvider",
            "exported",
            "true",
        )
    }

    @Test
    fun `package lifecycle receiver subscribes to stock data clear`() {
        val document = parseManifest()
        val receiver = findApplicationNodeByAndroidName(
            document,
            "receiver",
            "io.github.magisk317.mipush.receiver.PkgUninstallReceiver",
        )

        assertNotNull(receiver)
        val actions = receiver!!.getElementsByTagName("action")
        assertTrue(
            (0 until actions.length).any { index ->
                (actions.item(index) as? Element)?.getAttributeNS(ANDROID_NS, "name") ==
                    "android.intent.action.PACKAGE_DATA_CLEARED"
            },
            "Stock 7.4.67-C package data-clear cleanup must be reachable from the system broadcast",
        )
    }

    @Test
    fun `self update revival keeps system lifecycle entry private`() {
        val document = parseManifest()

        val selfUpdateReceiver = findApplicationNodeByAndroidName(
            document,
            "receiver",
            "com.xiaomi.push.service.SelfUpdateReceiver",
        )
        assertNotNull(selfUpdateReceiver)
        assertEquals("true", selfUpdateReceiver!!.getAttributeNS(ANDROID_NS, "exported"))
        assertTrue(
            selfUpdateReceiver.getElementsByTagName("action").let { actions ->
                (0 until actions.length).any { index ->
                    (actions.item(index) as? Element)?.getAttributeNS(ANDROID_NS, "name") ==
                        "android.intent.action.MY_PACKAGE_REPLACED"
                }
            },
        )

        assertApplicationNodeAttribute(
            document,
            "receiver",
            "com.xiaomi.push.revival.NotificationsRevivalForSelfUpdated",
            "exported",
            "false",
        )
    }

    @Test
    fun `only gated mipush compatibility ingress services are exported`() {
        val document = parseManifest()

        assertApplicationNodeAttribute(
            document,
            "service",
            ".push.service.XMPushService",
            "exported",
            "true",
        )
        assertApplicationNodeAttribute(
            document,
            "service",
            "com.xiaomi.push.service.XMPushService",
            "exported",
            "true",
        )
        assertApplicationNodeAttribute(
            document,
            "service",
            "com.xiaomi.push.service.XMPushServiceCore",
            "exported",
            "false",
        )
        assertNull(
            findApplicationNodeByAndroidName(document, "service", ".push.service.MiPushFacadeService"),
        )
        assertNull(
            findApplicationNodeByAndroidName(
                document,
                "service",
                "com.xiaomi.xmsf.push.service.CompatXMPushService",
            ),
        )
    }

    @Test
    fun `stock push providers are restored with stock authorities`() {
        val document = parseManifest()

        assertApplicationNodeAttribute(document, "provider", "com.xiaomi.xmsf.provider.ChannelProvider", "authorities", "com.xiaomi.xmsf.provider.CHANNEL")
        assertApplicationNodeAttribute(document, "provider", "com.xiaomi.push.provider.PushSupportProvider", "authorities", "com.xiaomi.push.provider.PUSH_SUPPORT")
        assertApplicationNodeAttribute(document, "provider", "com.xiaomi.push.provider.PushCommonProvider", "authorities", "com.xiaomi.push.provider.PUSH_COMMON")
        assertApplicationNodeAttribute(document, "provider", "com.xiaomi.xmsf.provider.PushProfileIdProvider", "authorities", "com.xiaomi.push.provider.profile")
        assertApplicationNodeAttribute(document, "provider", "com.xiaomi.xmsf.pushcontrol.PushControlProvider", "authorities", "com.xiaomi.xmsf.pushcontrol.PushControlProvider")
        assertApplicationNodeAttribute(document, "provider", "com.xiaomi.xmsf.provider.MiCloudSettingsProvider", "authorities", "com.xiaomi.xmsf.provider.MiCloudSettingsProvider")
    }

    @Test
    fun `exported stock provider ingress keeps the declared permission gates`() {
        val document = parseManifest()

        assertApplicationNodeAttribute(
            document,
            "provider",
            "com.xiaomi.xmsf.provider.ChannelProvider",
            "permission",
            "com.xiaomi.xmsf.permission.CHANNEL",
        )
        assertApplicationNodeAttribute(
            document,
            "provider",
            "com.xiaomi.push.provider.PushSupportProvider",
            "permission",
            "com.xiaomi.push.permission.PUSH_SUPPORT",
        )
        listOf(
            "com.xiaomi.xmsf.provider.ChannelProvider",
            "com.xiaomi.push.provider.PushSupportProvider",
            "com.xiaomi.xmsf.provider.PushProfileIdProvider",
        ).forEach { providerName ->
            assertApplicationNodeAttribute(document, "provider", providerName, "exported", "true")
        }
    }

    @Test
    fun `stock service and listener surfaces are restored without the removed main bridge`() {
        val document = parseManifest()

        assertApplicationNodeExists(document, "service", "com.xiaomi.xmsf.push.service.StatService")
        assertApplicationNodeExists(document, "service", "com.xiaomi.xmsf.push.service.notificationcollection.NotificationListener")
        assertNull(
            findApplicationNodeByAndroidName(document, "service", "com.xiaomi.xmsf.services.MainProcBridgeService"),
            "Stock XMSF 7.5.29-C removed MainProcBridgeService.",
        )
        assertApplicationNodeExists(document, "service", "com.xiaomi.xmsf.services.ServiceBoxService")
        assertApplicationNodeExists(document, "service", "com.xiaomi.xmsf.services.keepalive.strategy.KeepAliveConfigService")
        assertApplicationNodeExists(document, "service", "com.xiaomi.xmsf.sync.BindMiCloudPushService")
    }

    @Test
    fun `inert compatibility services expose only stock safe routes`() {
        val document = parseManifest()

        assertApplicationNodeAttribute(
            document,
            "service",
            "com.xiaomi.xmsf.push.service.StatService",
            "exported",
            "true",
        )
        assertApplicationNodeAttribute(
            document,
            "service",
            ".push.service.MiuiPushActivateService",
            "exported",
            "true",
        )
    }

    @Test
    fun `private diagnostics and push receivers are not externally injectable`() {
        val document = parseManifest()

        listOf(".ShareLogActivity", ".RemoveDozeActivity").forEach { activityName ->
            assertApplicationNodeAttribute(document, "activity", activityName, "exported", "false")
        }
        assertApplicationNodeAttribute(
            document,
            "receiver",
            "com.xiaomi.xmsf.push.service.receivers.MiuiPushMessageReceiver",
            "exported",
            "false",
        )
        assertNull(
            findApplicationNodeByAndroidName(
                document,
                "receiver",
                "com.xiaomi.mipush.sdk.PushServiceReceiver",
            ),
            "Stock XMSF does not declare the client PushServiceReceiver alongside its own receiver.",
        )
    }

    @Test
    fun `push message handler restores stock receive permission`() {
        val document = parseManifest()

        assertApplicationNodeAttribute(
            document,
            "service",
            "com.xiaomi.mipush.sdk.PushMessageHandler",
            "permission",
            "com.xiaomi.xmsf.permission.MIPUSH_RECEIVE",
        )
        assertNotNull(
            findNodeByAndroidName(
                document,
                "uses-permission",
                "com.xiaomi.xmsf.permission.MIPUSH_RECEIVE",
            ),
            "The host package must request its own signature permission for self PendingIntents.",
        )
    }

    @Test
    fun `subprocess bridge is internal only`() {
        val document = parseManifest()

        assertApplicationNodeAttribute(
            document,
            "service",
            "com.xiaomi.xmsf.services.ServiceBoxService",
            "exported",
            "false",
        )
    }

    @Test
    fun `keep alive config service preserves its exported subprocess binder route`() {
        val document = parseManifest()
        val service = findApplicationNodeByAndroidName(
            document,
            "service",
            "com.xiaomi.xmsf.services.keepalive.strategy.KeepAliveConfigService",
        )

        assertNotNull(service)
        assertEquals("true", service!!.getAttributeNS(ANDROID_NS, "exported"))
        assertEquals(
            "com.xiaomi.xmsf.permission.UPDATE_KA_CONFIG",
            service.getAttributeNS(ANDROID_NS, "permission"),
        )
        val actions = service.getElementsByTagName("action")
        assertTrue(
            (0 until actions.length).any { index ->
                (actions.item(index) as? Element)?.getAttributeNS(ANDROID_NS, "name") ==
                    "com.xiaomi.xmsf.service.UPDATE_KA_CONFIG"
            },
            "KeepAliveConfigService must retain the stock update action",
        )
    }

    @Test
    fun `mi cloud push bridge preserves its gated bind action`() {
        val document = parseManifest()
        val service = findApplicationNodeByAndroidName(
            document,
            "service",
            "com.xiaomi.xmsf.sync.BindMiCloudPushService",
        )

        assertNotNull(service)
        assertEquals("true", service!!.getAttributeNS(ANDROID_NS, "exported"))
        assertEquals(
            "com.xiaomi.permission.CLOUD_MANAGER",
            service.getAttributeNS(ANDROID_NS, "permission"),
        )
        val actions = service.getElementsByTagName("action")
        assertTrue(
            (0 until actions.length).any { index ->
                (actions.item(index) as? Element)?.getAttributeNS(ANDROID_NS, "name") ==
                    "com.xiaomi.xmsf.sync.BIND_PUSH_SERVICE"
            },
            "MiCloud push bridge must retain the stock bind action",
        )
    }

    @Test
    fun `stock upload and inner receivers are restored`() {
        val document = parseManifest()

        assertApplicationNodeExists(document, "receiver", "com.xiaomi.xmsf.push.service.receivers.XMSFUploadReceiver")
        assertApplicationNodeExists(document, "receiver", "com.xiaomi.xmsf.pushprocess.PushInnerReceiver")
    }

    @Test
    fun `stock file provider authority replaces legacy top authority`() {
        val document = parseManifest()
        val provider = findApplicationNodeByAndroidName(document, "provider", "androidx.core.content.FileProvider")

        assertNotNull(provider)
        assertEquals("com.xiaomi.xmsf.fileprovider", provider!!.getAttributeNS(ANDROID_NS, "authorities"))
    }

    @Test
    fun `7_12_4 client contract metadata and subscribe remind boundary are explicit`() {
        val document = parseManifest()
        val application = document.getElementsByTagName("application").item(0) as Element
        val metadata = application.getElementsByTagName("meta-data")

        fun metadataValue(name: String): String? = (0 until metadata.length)
            .mapNotNull { metadata.item(it) as? Element }
            .firstOrNull { it.getAttributeNS(ANDROID_NS, "name") == name }
            ?.getAttributeNS(ANDROID_NS, "value")

        assertEquals("70124", metadataValue("MIPUSH_SDK_VERSION_CODE"))
        assertEquals("7_12_4-C", metadataValue("MIPUSH_SDK_VERSION_NAME"))
        assertEquals("false", metadataValue("supportScenePush"))
        assertEquals("false", metadataValue("supportSubscribeRemind"))
        assertEquals("false", metadataValue("supportSubscribeChannel"))

        val subscribeService = findApplicationNodeByAndroidName(
            document,
            "service",
            "com.xiaomi.xms.subscribe_remind.SubscribeRemindService",
        )
        assertNotNull(subscribeService)
        assertEquals("true", subscribeService!!.getAttributeNS(ANDROID_NS, "exported"))
        assertTrue(
            (0 until subscribeService.getElementsByTagName("action").length).any { index ->
                (subscribeService.getElementsByTagName("action").item(index) as? Element)
                    ?.getAttributeNS(ANDROID_NS, "name") == "com.xiaomi.xms.subscribeRemindService"
            },
        )
        assertNull(
            findApplicationNodeByAndroidName(document, "activity", "com.xiaomi.mipush.sdk.NotificationClickedActivity"),
            "NotificationClickedActivity belongs to the client AAR, not the XMSF host manifest.",
        )
    }
    @Test
    fun xmsf_does_not_request_obsolete_account_permissions() {
        val document = parseManifest()

        assertFalse(
            hasUsesPermission(document, "android.permission.GET_ACCOUNTS"),
            "XMSF no longer queries AccountManager and must not request GET_ACCOUNTS",
        )
    }

    @Test
    fun xmsf_declares_use_exact_alarm_for_reliable_heartbeat() {
        val document = parseManifest()

        // Feature-first decision (2027-01): distribution is GitLab/GitHub releases, not Play, so
        // XMSF holds the install-granted USE_EXACT_ALARM and keeps the push heartbeat on exact
        // alarms (the inexact fallback was batched away by MIUI for 58 minutes in the noon
        // incident; see ChannelKeeper). AlarmManagerTimer still downgrades to inexact when the
        // appop is revoked, so an external revocation cannot break scheduling.
        assertTrue(
            hasUsesPermission(document, "android.permission.USE_EXACT_ALARM"),
            "XMSF heartbeat requires exact alarms; a swallowed inexact heartbeat deadens the reconnect chain",
        )
    }

    private fun hasUsesPermission(document: org.w3c.dom.Document, name: String): Boolean =
        (0 until document.getElementsByTagName("uses-permission").length).any { index ->
            (document.getElementsByTagName("uses-permission").item(index) as? Element)
                ?.getAttributeNS(ANDROID_NS, "name") == name
        }

    private fun parseManifest() = DocumentBuilderFactory.newInstance()
        .apply { isNamespaceAware = true }
        .newDocumentBuilder()
        .parse(resolveManifestFile())

    private fun resolveManifestFile(): File {
        val direct = File("src/main/AndroidManifest.xml")
        if (direct.isFile) return direct
        val nested = File("../shell/src/main/AndroidManifest.xml")
        require(nested.isFile) { "Cannot resolve AndroidManifest.xml for host-side tests." }
        return nested
    }

    private fun findApplicationNodeByAndroidName(document: org.w3c.dom.Document, tagName: String, androidName: String): Element? {
        val application = document.getElementsByTagName("application").item(0) as? Element ?: return null
        val children = application.getElementsByTagName(tagName)
        for (index in 0 until children.length) {
            val node = children.item(index) as? Element ?: continue
            if (node.getAttributeNS(ANDROID_NS, "name") == androidName) {
                return node
            }
        }
        return null
    }

    private fun assertApplicationNodeExists(document: org.w3c.dom.Document, tagName: String, androidName: String) {
        assertNotNull(
            findApplicationNodeByAndroidName(document, tagName, androidName),
            "Missing <$tagName android:name=\"$androidName\"> in manifest",
        )
    }

    private fun assertApplicationNodeAttribute(
        document: org.w3c.dom.Document,
        tagName: String,
        androidName: String,
        attribute: String,
        expectedValue: String,
    ) {
        val node = findApplicationNodeByAndroidName(document, tagName, androidName)
        assertNotNull(node, "Missing <$tagName android:name=\"$androidName\"> in manifest")
        assertEquals(expectedValue, node!!.getAttributeNS(ANDROID_NS, attribute))
    }

    private fun findNodeByAndroidName(document: org.w3c.dom.Document, tagName: String, androidName: String): Element? {
        val nodes = document.getElementsByTagName(tagName)
        for (index in 0 until nodes.length) {
            val node = nodes.item(index) as? Element ?: continue
            if (node.getAttributeNS(ANDROID_NS, "name") == androidName) {
                return node
            }
        }
        return null
    }

    private companion object {
        const val ANDROID_NS = "http://schemas.android.com/apk/res/android"
    }
}
