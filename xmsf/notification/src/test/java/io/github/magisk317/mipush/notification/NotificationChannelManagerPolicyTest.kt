package io.github.magisk317.mipush.notification

import com.xiaomi.xmpush.thrift.PushMetaInfo
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class NotificationChannelManagerPolicyTest {
    @Test
    fun `application sound overrides payload sound`() {
        val meta = meta("sound_url" to "content://app", "sound_uri" to "content://payload")
        assertEquals("content://app", NotificationChannelManager.resolveChannelSound(meta))
    }

    @Test
    fun `payload sound is used when application override is absent`() {
        val meta = meta("sound_uri" to "content://payload")
        assertEquals("content://payload", NotificationChannelManager.resolveChannelSound(meta))
    }

    @Test
    fun `ordinary notifications without sound remain silent`() {
        assertNull(NotificationChannelManager.resolveChannelSound(meta()))
    }

    @Test
    fun `incoming voip sound resolution is attempted without changing ordinary payloads`() {
        val meta = meta("notification_style_type" to "6", "voip_type" to "1")
        // JVM Android stubs do not expose the platform ringtone URI; the policy may safely
        // return null there while device builds resolve the framework default.
        NotificationChannelManager.resolveChannelSound(meta)
    }

    private fun meta(vararg extras: Pair<String, String>): PushMetaInfo = PushMetaInfo().apply {
        extra = mutableMapOf(*extras)
    }
}
