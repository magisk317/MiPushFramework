package com.xiaomi.push.service

import com.xiaomi.xmpush.thrift.ActionType
import com.xiaomi.xmpush.thrift.ConfigKey
import com.xiaomi.xmpush.thrift.PushMetaInfo
import com.xiaomi.xmpush.thrift.XmPushActionContainer
import android.text.TextUtils
import io.github.magisk317.mipush.manager.application.MockReplayOutcome
import io.github.magisk317.mipush.notification.NotificationController
import io.github.magisk317.mipush.service.runtime.AppPushMessageProcessor
import io.github.magisk317.mipush.push.pipeline.MockMessageRegistry
import io.github.magisk317.mipush.service.runtime.buildStockMiuiIdentityExtras
import io.github.magisk317.mipush.service.runtime.getNotificationId
import io.github.magisk317.mipush.service.runtime.mapPublishResult
import io.github.magisk317.mipush.service.runtime.resolveStockGroup
import io.github.magisk317.mipush.service.runtime.shouldSkipForceGroup
import io.mockk.every
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import java.io.File
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import io.github.magisk317.mipush.notification.policy.MockReplayContract

class MIPushNotificationPublishHelperTest {
    @BeforeEach
    fun resetMockMessageRegistry() {
        MockMessageRegistry.clearAllForTests()
        mockkStatic(TextUtils::class)
        every { TextUtils.isEmpty(any()) } answers { firstArg<CharSequence?>()?.isEmpty() != false }
    }

    @AfterEach
    fun releaseTextUtils() {
        unmockkStatic(TextUtils::class)
    }

    @Test
    fun `message arrived dispatch does not require target process state`() {
        val source = readShellSource(
            "io/github/magisk317/mipush/service/runtime/MIPushNotificationPublishHelper.kt",
        )

        assertFalse(source.contains("isTargetRunningForMessageArrived"))
        assertTrue(source.contains("PushConstants.MIPUSH_ACTION_MESSAGE_ARRIVED"))
        assertTrue(source.contains("queryBroadcastReceivers(intent, 0)"))
    }

    @Test
    fun `inactive target gate sits beside the blocked gate with a skip attribution`() {
        val source = readShellSource(
            "io/github/magisk317/mipush/service/runtime/MIPushNotificationPublishHelper.kt",
        )
        val blockedGate = source.indexOf("skip blocked application")
        val inactiveGate = source.indexOf("skip inactive target application")

        assertTrue(blockedGate >= 0)
        assertTrue(inactiveGate > blockedGate, "inactive-target gate must follow the blocked gate")
        assertTrue(source.contains("shouldSuppressForInactiveApp(container.packageName)"))
        assertTrue(source.contains("\"target_app_inactive\""))
    }

    @Test
    fun `policy-suppressed publish is treated as handled replay`() {
        assertEquals(
            MockReplayOutcome.Dispatched,
            MIPushNotificationPublishHelper.mapPublishResult(
                NotificationController.PublishResult.SuppressedByPolicy,
            ),
        )
    }

    @Test
    fun `shouldPublishNotification allows displayable push payloads`() {
        val sendMessage = XmPushActionContainer().apply { action = ActionType.SendMessage }
        val displayNotification = XmPushActionContainer().apply {
            action = ActionType.Notification
            metaInfo = PushMetaInfo().apply {
                title = "title"
                description = "content"
                passThrough = 0
            }
        }
        val titleOnlyNotification = XmPushActionContainer().apply {
            action = ActionType.Notification
            metaInfo = PushMetaInfo().apply {
                title = "title"
                passThrough = 0
            }
        }
        val descriptionOnlyNotification = XmPushActionContainer().apply {
            action = ActionType.Notification
            metaInfo = PushMetaInfo().apply {
                description = "content"
                passThrough = 0
            }
        }
        val contentlessNotification = XmPushActionContainer().apply {
            action = ActionType.Notification
            metaInfo = PushMetaInfo().apply {
                passThrough = 0
            }
        }
        val ackNotification = XmPushActionContainer().apply {
            action = ActionType.Notification
            metaInfo = PushMetaInfo().apply {
                passThrough = 1
            }
        }
        val command = XmPushActionContainer().apply { action = ActionType.Command }

        assertTrue(MIPushNotificationPublishHelper.shouldPublishNotification(sendMessage))
        assertTrue(MIPushNotificationPublishHelper.shouldPublishNotification(displayNotification))
        assertTrue(MIPushNotificationPublishHelper.shouldPublishNotification(titleOnlyNotification))
        assertTrue(MIPushNotificationPublishHelper.shouldPublishNotification(descriptionOnlyNotification))
        assertFalse(MIPushNotificationPublishHelper.shouldPublishNotification(contentlessNotification))
        assertFalse(MIPushNotificationPublishHelper.shouldPublishNotification(ackNotification))
        assertFalse(MIPushNotificationPublishHelper.shouldPublishNotification(command))
        assertFalse(MIPushNotificationPublishHelper.shouldPublishNotification(XmPushActionContainer()))
    }

    @Test
    fun `duplicate forward policy skips display and business messages but preserves app-owned paths`() {
        val display = XmPushActionContainer().apply {
            action = ActionType.Notification
            packageName = "com.example.app"
            metaInfo = PushMetaInfo().apply { title = "title"; passThrough = 0 }
        }
        val passThrough = XmPushActionContainer().apply {
            action = ActionType.Notification
            packageName = "com.example.app"
            metaInfo = PushMetaInfo().apply { passThrough = 1 }
        }
        val callKit = XmPushActionContainer().apply {
            action = ActionType.Notification
            packageName = "com.example.app"
            metaInfo = PushMetaInfo().apply {
                title = "call"
                setPassThrough(0)
                putToExtra("hyper_type", "3")
            }
        }
        val business = XmPushActionContainer().apply {
            action = ActionType.Notification
            packageName = "com.example.app"
            metaInfo = PushMetaInfo().apply {
                setId("s" + "a".repeat(21))
                setIgnoreRegInfo(true)
            }
        }
        val nonDisplay = XmPushActionContainer().apply {
            action = ActionType.Notification
            packageName = "com.example.app"
            metaInfo = PushMetaInfo().apply { setPassThrough(0) }
        }

        assertTrue(AppPushMessageProcessor.shouldSkipDuplicateForwardForTest(display))
        assertFalse(AppPushMessageProcessor.shouldSkipDuplicateForwardForTest(passThrough))
        assertFalse(AppPushMessageProcessor.shouldSkipDuplicateForwardForTest(callKit))
        assertFalse(AppPushMessageProcessor.shouldSkipDuplicateForwardForTest(nonDisplay))
        val processorSource = readShellSource(
            "io/github/magisk317/mipush/service/runtime/AppPushMessageProcessor.kt",
        )
        assertTrue(processorSource.contains("MIPushNotificationHelper.isBusinessMessage(container)"))
    }

    @Test
    fun `shouldDispatchNonDisplayPayload allows only command-style server results`() {
        val registrationResult = XmPushActionContainer().apply {
            action = ActionType.Registration
            isRequest = false
        }
        val registrationRequest = XmPushActionContainer().apply {
            action = ActionType.Registration
            isRequest = true
        }
        val commandResult = XmPushActionContainer().apply {
            action = ActionType.Command
            isRequest = false
        }
        val notification = XmPushActionContainer().apply {
            action = ActionType.Notification
            isRequest = false
        }
        val sendMessage = XmPushActionContainer().apply {
            action = ActionType.SendMessage
            isRequest = false
        }

        assertTrue(MIPushNotificationPublishHelper.shouldDispatchNonDisplayPayload(registrationResult))
        assertTrue(MIPushNotificationPublishHelper.shouldDispatchNonDisplayPayload(commandResult))
        assertFalse(MIPushNotificationPublishHelper.shouldDispatchNonDisplayPayload(registrationRequest))
        assertFalse(MIPushNotificationPublishHelper.shouldDispatchNonDisplayPayload(notification))
        assertFalse(MIPushNotificationPublishHelper.shouldDispatchNonDisplayPayload(sendMessage))
    }

    @Test
    fun `non-display notification is handed off to the target app via message arrived`() {
        val contentlessNotification = XmPushActionContainer().apply {
            action = ActionType.Notification
            isRequest = true
        }
        val displayNotification = XmPushActionContainer().apply {
            action = ActionType.Notification
            metaInfo = PushMetaInfo().apply {
                title = "title"
                passThrough = 0
            }
        }
        val registrationResult = XmPushActionContainer().apply { action = ActionType.Registration }
        val command = XmPushActionContainer().apply { action = ActionType.Command }
        val sendMessage = XmPushActionContainer().apply { action = ActionType.SendMessage }

        assertTrue(MIPushNotificationPublishHelper.shouldHandoffNonDisplayNotification(contentlessNotification))
        assertTrue(MIPushNotificationPublishHelper.shouldHandoffNonDisplayNotification(displayNotification))
        assertFalse(MIPushNotificationPublishHelper.shouldHandoffNonDisplayNotification(registrationResult))
        assertFalse(MIPushNotificationPublishHelper.shouldHandoffNonDisplayNotification(command))
        assertFalse(MIPushNotificationPublishHelper.shouldHandoffNonDisplayNotification(sendMessage))

        val mockReplay = notificationContainer("job-handoff").apply { action = ActionType.Notification }
        MockMessageRegistry.mark(mockReplay)
        assertFalse(MIPushNotificationPublishHelper.shouldHandoffNonDisplayNotification(mockReplay))
    }

    @Test
    fun `message arrived gate covers notification actions and gates sendmessage by profile shape`() {
        val contentlessNotification = XmPushActionContainer().apply { action = ActionType.Notification }
        val command = XmPushActionContainer().apply { action = ActionType.Command }

        assertTrue(
            MIPushNotificationPublishHelper.shouldDispatchMessageArrived(contentlessNotification, dispatchRequested = true),
        )
        assertFalse(
            MIPushNotificationPublishHelper.shouldDispatchMessageArrived(command, dispatchRequested = true),
        )
        assertTrue(
            MIPushNotificationPublishHelper.shouldDispatchMessageArrived(
                command,
                dispatchRequested = true,
                allowNonDisplayNotification = true,
            ),
        )
        assertTrue(
            MIPushNotificationPublishHelper.shouldDispatchMessageArrived(
                notificationContainer("job-profile"),
                dispatchRequested = true,
            ),
        )
        assertFalse(
            MIPushNotificationPublishHelper.shouldDispatchMessageArrived(
                contentlessNotification,
                dispatchRequested = false,
                allowNonDisplayNotification = true,
            ),
        )
    }


    @Test
    fun `message arrived fires for Notification payloads regardless of profile shape (stock parity)`() {
        val contentlessNotification = XmPushActionContainer().apply { action = ActionType.Notification }

        assertTrue(
            MIPushNotificationPublishHelper.shouldDispatchMessageArrived(contentlessNotification, dispatchRequested = true),
        )
        assertTrue(
            MIPushNotificationPublishHelper.shouldDispatchMessageArrived(
                contentlessNotification,
                dispatchRequested = true,
                allowNonDisplayNotification = true,
            ),
        )
        assertTrue(
            MIPushNotificationPublishHelper.shouldDispatchMessageArrived(
                notificationContainer("job-profile"),
                dispatchRequested = true,
            ),
        )
        assertFalse(
            MIPushNotificationPublishHelper.shouldDispatchMessageArrived(
                contentlessNotification,
                dispatchRequested = false,
                allowNonDisplayNotification = true,
            ),
        )
    }

    @Test
    fun `foreground display suppression is limited to MIUI payloads that opt out`() {
        assertTrue(
            MIPushNotificationPublishHelper.shouldSuppressForegroundNotification(
                extra = mapOf("notify_foreground" to "0"),
                isMiui = true,
                isTargetForeground = true,
            ),
        )
        assertFalse(
            MIPushNotificationPublishHelper.shouldSuppressForegroundNotification(
                extra = mapOf("notify_foreground" to "1"),
                isMiui = true,
                isTargetForeground = true,
            ),
        )
        assertFalse(
            MIPushNotificationPublishHelper.shouldSuppressForegroundNotification(
                extra = emptyMap(),
                isMiui = true,
                isTargetForeground = true,
            ),
        )
        assertFalse(
            MIPushNotificationPublishHelper.shouldSuppressForegroundNotification(
                extra = mapOf("notify_foreground" to "0"),
                isMiui = false,
                isTargetForeground = true,
            ),
        )
        assertFalse(
            MIPushNotificationPublishHelper.shouldSuppressForegroundNotification(
                extra = mapOf("notify_foreground" to "0"),
                isMiui = true,
                isTargetForeground = false,
            ),
        )
    }

    @Test
    fun `shouldDropReplayNotification drops messages older than replay window`() {
        val sixHoursMs = 6 * 60 * 60 * 1000L
        val container = XmPushActionContainer().apply {
            action = ActionType.SendMessage
            metaInfo = PushMetaInfo().apply {
                id = "msg-1"
                setMessageTs(1_000L)
            }
        }

        // messageTs is 7 hours before session -> should drop
        assertTrue(
            MIPushNotificationPublishHelper.shouldDropReplayNotification(
                container = container,
                sessionStartedAtMs = 1_000L + sixHoursMs + 3_600_000L,
            )
        )
        // messageTs is 5 hours before session -> within window, should keep
        assertFalse(
            MIPushNotificationPublishHelper.shouldDropReplayNotification(
                container = container,
                sessionStartedAtMs = 1_000L + sixHoursMs - 3_600_000L,
            )
        )
        // messageTs equals session -> should keep
        assertFalse(
            MIPushNotificationPublishHelper.shouldDropReplayNotification(
                container = container,
                sessionStartedAtMs = 1_000L,
            )
        )
    }

    @Test
    fun `shouldDropReplayNotification keeps payloads without message timestamp`() {
        val container = XmPushActionContainer().apply {
            action = ActionType.SendMessage
            metaInfo = PushMetaInfo().apply { id = "msg-1" }
        }

        assertFalse(MIPushNotificationPublishHelper.shouldDropReplayNotification(container, sessionStartedAtMs = 1_000_000L))
    }

    @Test
    fun `getNotificationId preserves stock replacement semantics when notifyId repeats`() {
        val first = notificationContainer("job-123")
        val second = notificationContainer("job-456")
        val expected = ("com.ruanmei.ithome".hashCode() / 10) * 10 + 42

        assertEquals(expected, MIPushNotificationPublishHelper.getNotificationId(first))
        assertEquals(expected, MIPushNotificationPublishHelper.getNotificationId(second))
    }

    @Test
    fun `getNotificationId uses stable source identity for mock replay notifications`() {
        val container = notificationContainer("job-replay")
        val regularId = MIPushNotificationPublishHelper.getNotificationId(container)

        MockMessageRegistry.mark(container)
        container.metaInfo.putToExtra(MockReplayContract.EXTRA_MOCK_REPLAY_SOURCE_ID, "job-replay")

        val firstReplayId = MIPushNotificationPublishHelper.getNotificationId(container)
        val secondReplayId = MIPushNotificationPublishHelper.getNotificationId(container)

        assertNotEquals(regularId, firstReplayId)
        assertEquals(firstReplayId, secondReplayId)
        assertEquals("com.ruanmei.ithome_mock_replay:job-replay".hashCode(), firstReplayId)
    }

    @Test
    fun `getNotificationId uses stock zero notifyId when notifyId absent`() {
        val container = XmPushActionContainer().apply {
            packageName = "com.example.app"
            metaInfo = PushMetaInfo().apply {
                id = "meta-id"
                putToExtra(PushConstants.EXTRA_JOB_KEY, "job-123")
            }
        }

        val expected = ("com.example.app".hashCode() / 10) * 10
        assertEquals(expected, MIPushNotificationPublishHelper.getNotificationId(container))
    }

    @Test
    fun `getNotificationId keeps notifyId for update style notifications`() {
        val voip = notificationContainer("job-voip").apply {
            metaInfo.putToExtra("msg_busi_type", "voip")
            metaInfo.putToExtra("voip_type", "1")
        }
        // Focus param without an order id is not a live session: stock per-message identity.
        val focus = notificationContainer("job-focus").apply {
            metaInfo.putToExtra("miui.focus.param", """{"updatable":true,"reopen":"close"}""")
        }
        val liveUpdate = notificationContainer("job-live").apply {
            metaInfo.title = "外卖配送"
            metaInfo.description = "骑手正在配送中，预计5分钟送达"
        }

        val expected = ("com.ruanmei.ithome".hashCode() / 10) * 10 + 42
        assertEquals(expected, MIPushNotificationPublishHelper.getNotificationId(voip))
        assertEquals(expected, MIPushNotificationPublishHelper.getNotificationId(focus))
        assertEquals(expected, MIPushNotificationPublishHelper.getNotificationId(liveUpdate))
    }

    @Test
    fun `getNotificationId keys live-session focus payloads on the order id`() {
        val focusParam =
            """{"progressCount":2,"orderId":"208870222575168520261011122933190002876515",""" +
                """"scene":"foodDelivery","sequence":9,"progress":25,"updatable":true}"""
        // Observed on pudding: the server assigns notifyId per message (title hash), so status
        // updates of one order arrive with different notifyIds and must land on one identity.
        val delivering = notificationContainer("job-order-delivering").apply {
            metaInfo.setNotifyId(-1325363137)
            metaInfo.putToExtra("miui.focus.param", focusParam)
        }
        val pickingUp = notificationContainer("job-order-pickup").apply {
            metaInfo.setNotifyId(630311518)
            metaInfo.putToExtra("miui.focus.param", focusParam)
        }

        val expected =
            ("com.ruanmei.ithome".hashCode() / 10) * 10 +
                "foodDelivery|208870222575168520261011122933190002876515".hashCode()
        assertEquals(expected, MIPushNotificationPublishHelper.getNotificationId(delivering))
        assertEquals(expected, MIPushNotificationPublishHelper.getNotificationId(pickingUp))
    }

    @Test
    fun `getNotificationId separates distinct focus orders and keeps mock replay precedence`() {
        fun orderContainer(jobKey: String, orderId: String, scene: String = "foodDelivery") =
            notificationContainer(jobKey).apply {
                metaInfo.putToExtra(
                    "miui.focus.param",
                    """{"orderId":"$orderId","scene":"$scene","updatable":true}""",
                )
            }

        val orderA = MIPushNotificationPublishHelper.getNotificationId(orderContainer("job-a", "order-a"))
        val orderB = MIPushNotificationPublishHelper.getNotificationId(orderContainer("job-b", "order-b"))
        val taxiA = MIPushNotificationPublishHelper.getNotificationId(
            orderContainer("job-taxi", "order-a", scene = "taxi"),
        )
        assertNotEquals(orderA, orderB)
        assertNotEquals(orderA, taxiA)

        val replaySource = orderContainer("job-replay", "order-a")
        MockMessageRegistry.mark(replaySource)
        replaySource.metaInfo.putToExtra(MockReplayContract.EXTRA_MOCK_REPLAY_SOURCE_ID, "job-replay")
        assertEquals(
            "com.ruanmei.ithome_mock_replay:job-replay".hashCode(),
            MIPushNotificationPublishHelper.getNotificationId(replaySource),
        )
    }

    @Test
    fun `stock group remains absent when payload does not request grouping`() {
        assertEquals(
            null,
            MIPushNotificationPublishHelper.resolveStockGroup(
                targetPackage = "com.example.target",
                sourceGroup = null,
                disableDefault = false,
                isMiui = true,
            ),
        )
    }

    @Test
    fun `stock group uses target package by default and preserves source only when disabled off MIUI`() {
        assertEquals(
            "com.example.target",
            MIPushNotificationPublishHelper.resolveStockGroup(
                targetPackage = "com.example.target",
                sourceGroup = "orders",
                disableDefault = false,
                isMiui = true,
            ),
        )
        assertEquals(
            "com.example.target",
            MIPushNotificationPublishHelper.resolveStockGroup(
                targetPackage = "com.example.target",
                sourceGroup = "orders",
                disableDefault = false,
                isMiui = false,
            ),
        )
        assertEquals(
            "orders",
            MIPushNotificationPublishHelper.resolveStockGroup(
                targetPackage = "com.example.target",
                sourceGroup = "orders",
                disableDefault = true,
                isMiui = false,
            ),
        )
    }

    @Test
    fun `Android W group strategy follows stock dex control flow`() {
        assertTrue(MIPushNotificationPublishHelper.shouldSkipForceGroup("orders", strategy = 1))
        assertFalse(MIPushNotificationPublishHelper.shouldSkipForceGroup(null, strategy = 1))
        assertTrue(MIPushNotificationPublishHelper.shouldSkipForceGroup(null, strategy = 2))
        assertFalse(MIPushNotificationPublishHelper.shouldSkipForceGroup("orders", strategy = 3))
        assertTrue(MIPushNotificationPublishHelper.shouldSkipForceGroup("orders", strategy = 99))
    }

    @Test
    fun `stock 7x notification config ids are pinned`() {
        assertEquals(141, ConfigKey.NotificationGroupUpdateTimeSwitch.value)
        assertEquals(142, ConfigKey.KASwitch.value)
        assertEquals(208, ConfigKey.AndroidWGroupStrategy.value)
        assertEquals(ConfigKey.NotificationGroupUpdateTimeSwitch, ConfigKey.findByValue(141))
        assertEquals(ConfigKey.KASwitch, ConfigKey.findByValue(142))
        assertEquals(ConfigKey.AndroidWGroupStrategy, ConfigKey.findByValue(208))
    }

    @Test
    fun `stock MIUI identity extras include target message id and event type`() {
        val extras = MIPushNotificationPublishHelper.buildStockMiuiIdentityExtras(
            targetPackage = "com.ruanmei.ithome",
            messageId = "s123456789012345678901",
            eventMessageType = 1000,
        )

        assertEquals("com.ruanmei.ithome", extras["target_package"])
        assertEquals("s123456789012345678901", extras["message_id"])
        assertEquals("1000", extras["eventMessageType"])
    }

    @Test
    fun `duplicate dispatch telemetry carries action and bridge deny reason`() {
        val withState = MIPushNotificationPublishHelper.buildDuplicateDispatchAttributes(
            denyReason = "missing",
            actionName = "SendMessage",
        )
        assertEquals("SendMessage", withState["action"])
        assertEquals("missing", withState["deny_reason"])

        val unknownAction = MIPushNotificationPublishHelper.buildDuplicateDispatchAttributes(
            denyReason = "exhausted",
            actionName = null,
        )
        assertEquals("unknown", unknownAction["action"])
        assertEquals("exhausted", unknownAction["deny_reason"])

        // Older bridge builds that cannot report a state degrade to action-only attribution.
        val withoutState = MIPushNotificationPublishHelper.buildDuplicateDispatchAttributes(
            denyReason = null,
            actionName = "Notification",
        )
        assertEquals("Notification", withoutState["action"])
        assertFalse(withoutState.containsKey("deny_reason"))
    }

    private fun readShellSource(relativePath: String): String {
        val candidates = listOf(
            File("src/main/java/$relativePath"),
            File("../shell/src/main/java/$relativePath"),
        )
        return candidates.firstOrNull(File::isFile)?.readText()
            ?: error("Source not found: $relativePath from ${File(".").absolutePath}")
    }

    private fun notificationContainer(jobKey: String): XmPushActionContainer {
        return XmPushActionContainer().apply {
            packageName = "com.ruanmei.ithome"
            action = ActionType.SendMessage
            metaInfo = PushMetaInfo().apply {
                id = "meta-$jobKey"
                title = "新闻标题"
                description = "新闻内容"
                setNotifyId(42)
                putToExtra(PushConstants.EXTRA_JOB_KEY, jobKey)
            }
        }
    }
}
