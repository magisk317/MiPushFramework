package io.github.magisk317.mipush.feature.main.subpage

import io.github.magisk317.uikit.platform.deviceModelName
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class OverviewDeviceInfoTest {
    @Test
    fun `device model includes its manufacturer only once`() {
        assertEquals("Google Pixel 7", deviceModelName("Google", "Pixel 7"))
        assertEquals("Xiaomi 15", deviceModelName("XIAOMI", "Xiaomi 15"))
        assertEquals("OnePlus", deviceModelName("OnePlus", "OnePlus"))
    }
}
