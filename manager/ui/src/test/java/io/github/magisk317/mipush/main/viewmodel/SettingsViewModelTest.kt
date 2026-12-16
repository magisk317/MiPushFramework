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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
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
    fun `style, bottom bar and integration switches stay unset until preferences supply their first values`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val preferences = preferencesOf(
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
            assertNull(settings.themeState.value.uiKitStyle)
            assertNull(settings.navigationFloatingBottomBar.value)
            switches.forEach { assertNull(it.value) }
            assertEquals(
                listOf(false, true, false, false, true, true),
                switches.map { it.filterNotNull().first() },
            )
            assertEquals(true, settings.navigationFloatingBottomBar.filterNotNull().first())
            assertEquals(UiKitStyle.Miuix.value, settings.themeState.value.uiKitStyle)
        } finally {
            settings.viewModelScope.cancel()
            testScheduler.runCurrent()
            Dispatchers.resetMain()
        }
    }
}
