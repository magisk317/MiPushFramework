package io.github.magisk317.mipush.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import java.nio.file.Path
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class ThemePreferenceRepositoryTest {
    @TempDir
    lateinit var tempDirectory: Path

    @Test
    fun `theme appearance defaults preserve existing dynamic color behavior`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val repository = PreferenceRepository(
                PreferenceDataStoreFactory.create(scope = scope) {
                    tempDirectory.resolve("theme-defaults.preferences_pb").toFile()
                },
            )
            val theme = repository.themeSettings.first()
            assertTrue(theme.dynamicColor)
            assertEquals(0, theme.accentColorArgb)
            assertFalse(theme.monetEnabled)
            assertEquals(0, theme.paletteStyle)
            assertEquals(1, theme.colorSpec)
            assertFalse(theme.surfaceBlur)
            assertEquals(1, theme.layoutScale)
            assertTrue(repository.navigationFloatingBottomBar.first())
            assertFalse(repository.navigationBottomBarBlur.first())
            assertFalse(repository.navigationBottomBarBackdrop.first())
            assertTrue(repository.navigationBadges.first())
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `theme appearance setters persist dynamic color and accent`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val repository = PreferenceRepository(
                PreferenceDataStoreFactory.create(scope = scope) {
                    tempDirectory.resolve("theme-persisted.preferences_pb").toFile()
                },
            )
            repository.setThemeDynamicColor(false)
            repository.setThemeAccentColor(0xFF6750A4.toInt())
            repository.setThemeMonetEnabled(true)
            repository.setThemePaletteStyle(8)
            repository.setThemeColorSpec(0)
            repository.setThemeSurfaceBlur(true)
            repository.setUiLayoutScale(2)
            repository.setNavigationFloatingBottomBar(true)
            repository.setNavigationBottomBarBlur(true)
            repository.setNavigationBottomBarBackdrop(true)
            repository.setNavigationBadges(false)
            val theme = repository.themeSettings.first()
            assertEquals(false, theme.dynamicColor)
            assertEquals(0xFF6750A4.toInt(), theme.accentColorArgb)
            assertTrue(theme.monetEnabled)
            assertEquals(8, theme.paletteStyle)
            assertEquals(0, theme.colorSpec)
            assertTrue(theme.surfaceBlur)
            assertEquals(2, theme.layoutScale)
            repository.setThemePaletteStyle(99)
            repository.setThemeColorSpec(99)
            repository.setUiLayoutScale(99)
            val reset = repository.themeSettings.first()
            assertEquals(0, reset.paletteStyle)
            assertEquals(1, reset.colorSpec)
            assertEquals(1, reset.layoutScale)
            assertTrue(repository.navigationFloatingBottomBar.first())
            assertTrue(repository.navigationBottomBarBlur.first())
            assertTrue(repository.navigationBottomBarBackdrop.first())
            assertFalse(repository.navigationBadges.first())
        } finally {
            scope.cancel()
        }
    }
}
