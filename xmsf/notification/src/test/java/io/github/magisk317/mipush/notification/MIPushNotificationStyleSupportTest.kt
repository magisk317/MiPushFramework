package io.github.magisk317.mipush.notification

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import androidx.core.graphics.drawable.IconCompat

class MIPushNotificationStyleSupportTest {
    @Test
    fun `explicit conversation icon wins over notification icon`() {
        assertEquals(
            "content://sender",
            MIPushNotificationStyleSupport.selectConversationIconUri(
                primary = "content://sender",
                fallback = "content://notification",
            ),
        )
    }

    @Test
    fun `notification icon is used when conversation icon is missing`() {
        assertEquals(
            "content://notification",
            MIPushNotificationStyleSupport.selectConversationIconUri(
                primary = "  ",
                fallback = "content://notification",
            ),
        )
    }

    @Test
    fun `application fallback is allowed only without an effective uri`() {
        assertTrue(MIPushNotificationStyleSupport.shouldUseApplicationIconFallback(null))
        assertTrue(MIPushNotificationStyleSupport.shouldUseApplicationIconFallback("  "))
        assertFalse(MIPushNotificationStyleSupport.shouldUseApplicationIconFallback("content://broken"))
    }

    @Test
    fun `messaging user prefers current user and falls back safely`() {
        assertEquals(
            "John",
            MIPushNotificationStyleSupport.resolveMessagingUserName("John", "Target", "com.example"),
        )
        assertEquals(
            "Target",
            MIPushNotificationStyleSupport.resolveMessagingUserName("  ", "Target", "com.example"),
        )
        assertEquals(
            "com.example",
            MIPushNotificationStyleSupport.resolveMessagingUserName(null, "", "com.example"),
        )
    }

    @Test
    fun `conversation shortcut is cleared only when avatar is absent`() {
        assertTrue(MIPushNotificationStyleSupport.shouldClearConversationShortcut(null))
        assertFalse(
            MIPushNotificationStyleSupport.shouldClearConversationShortcut(
                IconCompat.createWithContentUri("content://avatar"),
            ),
        )
    }

}
