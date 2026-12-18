package io.github.magisk317.mipush.notification.policy

import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class NotificationAppSettingsBlockSelectorTest {
    private val packageName = "com.example.app"
    private val dump = """
        AppSettings: $packageName (110123)
          NotificationChannel{mId='work'}
        AppSettings: $packageName (10123)
          NotificationChannel{mId='personal'}
        AppSettings: com.example.other (10124)
          NotificationChannel{mId='other'}
    """.trimIndent()

    @Test
    fun `unknown UID still scopes app settings to the current user`() {
        val block = NotificationAppSettingsBlockSelector.select(dump, packageName, requiredUserId = 0)

        assertTrue(block?.contains("mId='personal'") == true)
        assertNull(NotificationAppSettingsBlockSelector.select(dump, packageName, requiredUserId = 2))
    }

    @Test
    fun `missing exact UID does not return another app settings block`() {
        assertNull(NotificationAppSettingsBlockSelector.select(dump, packageName, 10125, requiredUserId = 0))
        assertNull(NotificationAppSettingsBlockSelector.select(dump, "com.example.missing", requiredUserId = 0))
    }
}
