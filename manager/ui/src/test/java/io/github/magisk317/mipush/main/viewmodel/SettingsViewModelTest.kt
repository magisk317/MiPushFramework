package io.github.magisk317.mipush.main.viewmodel

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.preferencesOf
import androidx.lifecycle.viewModelScope
import io.github.magisk317.mipush.common.DUAL_APP_ENABLED_KEY
import io.github.magisk317.mipush.common.KEEPALIVE_PREF_OOM_ADJ
import io.github.magisk317.mipush.data.PreferenceRepository
import io.github.magisk317.uikit.theme.UiKitStyle
import io.mockk.every
import io.mockk.mockk
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {
    @Test
    fun `startup appearance flows emit defaults on a read error`() = runTest {
        val repository = PreferenceRepository(mockk {
            every { data } returns flow { throw IOException("Failed to read appearance") }
        })
        assertEquals(PreferenceRepository.DEFAULT_UI_KIT_STYLE, repository.themeSettings.first().uiKitStyle)
        assertEquals(true, repository.navigationFloatingBottomBar.first())
    }

    @Test
    fun `style, bottom bar and integration switches stay unset until preferences supply their first values`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val preferences = preferencesOf(
            intPreferencesKey("theme_mode") to 3,
            booleanPreferencesKey("theme_dynamic_color") to false,
            intPreferencesKey("theme_accent_color") to 0xFF124567.toInt(),
            booleanPreferencesKey("theme_surface_blur") to true,
            intPreferencesKey("ui_kit_style") to UiKitStyle.Miuix.value,
            booleanPreferencesKey("start_foreground") to false,
            booleanPreferencesKey(KEEPALIVE_PREF_OOM_ADJ) to true,
            booleanPreferencesKey(DUAL_APP_ENABLED_KEY) to true,
        )
        val settings = SettingsViewModel(
            preferenceRepository = PreferenceRepository(mockk { every { data } returns flowOf(preferences) }),
            settingsManager = mockk(),
            permissionGateway = mockk(),
            runtimePreferenceGateway = mockk(),
            runtimeClient = mockk(),
            currentUserIdProvider = { 0 },
        )
        try {
            val switches = listOf(
                settings.isStartForeground, settings.keepAliveOomAdj, settings.keepAliveAntiKill,
                settings.keepAliveStandbyBypass, settings.freezeEnabled, settings.dualAppEnabled,
            )
            assertNull(settings.themeState.value)
            assertNull(settings.navigationFloatingBottomBar.value)
            switches.forEach { assertNull(it.value) }
            assertEquals(
                listOf(false, true, false, false, true, true),
                switches.map { it.filterNotNull().first() },
            )
            assertEquals(true, settings.navigationFloatingBottomBar.filterNotNull().first())
            val theme = settings.themeState.filterNotNull().first()
            assertEquals(UiKitStyle.Miuix.value, theme.uiKitStyle)
            assertEquals(3, theme.mode)
            assertEquals(false, theme.dynamicColor)
            assertEquals(0xFF124567.toInt(), theme.accentColorArgb)
            assertEquals(true, theme.surfaceBlur)
        } finally {
            settings.viewModelScope.cancel()
            testScheduler.runCurrent()
            Dispatchers.resetMain()
        }
    }
}
