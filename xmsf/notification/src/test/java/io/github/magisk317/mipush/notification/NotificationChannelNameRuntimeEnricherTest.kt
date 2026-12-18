package io.github.magisk317.mipush.notification

import android.app.NotificationChannel
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test

class NotificationChannelNameRuntimeEnricherTest {
    private val packageName = "com.example.app"
    private val uid = 10123

    @Test
    fun `complete names skip root and unavailable dump preserves original channels`() {
        val complete = channel("a", "Messages")
        val blank = channel("b", null)
        var rootReads = 0
        val enricher = NotificationChannelNameRuntimeEnricher.create(
            dumpProvider = { rootReads++; null },
            invalidateDump = {},
        )

        val completeList = listOf(complete)
        assertSame(completeList, enricher.enrich(packageName, completeList, uid, 0))
        assertEquals(0, rootReads)

        val incompleteList = listOf(complete, blank)
        assertSame(incompleteList, enricher.enrich(packageName, incompleteList, uid, 0))
        assertEquals(1, rootReads)
        verify(exactly = 0) { blank.setName(any()) }
    }

    @Test
    fun `updates blank and truncated names on the same channel objects`() {
        val complete = channel("a", "Messages")
        val blank = channel("b", "  ")
        val truncated = channel("c", "Updat\u2026")
        val wrongUser = channel("d", null)
        val enricher = NotificationChannelNameRuntimeEnricher.create(
            dumpProvider = {
                """
                AppSettings: $packageName ($uid)
                  NotificationChannel{mId='a', mName='Other message label'}
                  NotificationChannel{mId='b', mName='Alerts'}
                  NotificationChannel{mId='c', mName='Updates'}
                AppSettings: $packageName (110123)
                  NotificationChannel{mId='d', mName='Work profile'}
                """.trimIndent()
            },
            invalidateDump = {},
        )

        val result = enricher.enrich(packageName, listOf(complete, blank, truncated, wrongUser), uid, 0)

        assertSame(complete, result[0])
        assertSame(blank, result[1])
        assertSame(truncated, result[2])
        assertSame(wrongUser, result[3])
        verify(exactly = 0) { complete.setName(any()) }
        verify(exactly = 1) { blank.setName("Alerts") }
        verify(exactly = 1) { truncated.setName("Updates") }
        verify(exactly = 0) { wrongUser.setName(any()) }
    }

    private fun channel(channelId: String, displayName: String?): NotificationChannel =
        mockk<NotificationChannel>(relaxUnitFun = true).also { channel ->
            every { channel.id } returns channelId
            every { channel.name } returns displayName
        }
}
