package io.github.magisk317.mipush.feature.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import io.github.magisk317.mipush.data.PreferenceRepository
import io.github.magisk317.mipush.data.ThemeSettingsSnapshot
import io.github.magisk317.uikit.theme.MagiskUiKitTheme
import io.github.magisk317.uikit.theme.UiKitColorSpec
import io.github.magisk317.uikit.theme.UiKitLayoutScale
import io.github.magisk317.uikit.theme.UiKitPaletteStyle
import io.github.magisk317.uikit.theme.UiKitStyle
import org.koin.compose.koinInject

enum class ThemeMode(val value: Int) {
    System(0),
    Light(1),
    Dark(2),
    PureBlack(3),
    ;

    companion object {
        fun fromValue(value: Int): ThemeMode {
            return entries.firstOrNull { it.value == value } ?: System
        }
    }
}

enum class ThemeAccent(val value: Int, val colorArgb: Int?) {
    System(0, null),
    Blue(1, 0xFF3F51B5.toInt()),
    Purple(2, 0xFF6750A4.toInt()),
    Green(3, 0xFF2E7D32.toInt()),
    Orange(4, 0xFFE65100.toInt()),
    Rose(5, 0xFFB3261E.toInt()),
    ;

    companion object {
        fun fromValue(value: Int): ThemeAccent =
            entries.firstOrNull { it.value == value } ?: System

        fun fromArgb(colorArgb: Int): ThemeAccent =
            entries.firstOrNull { it.colorArgb == colorArgb } ?: System
    }
}

/** MainActivity supplies the theme during a reveal. Standalone pages observe the same snapshot. */
@Composable
fun Theme(
    theme: ThemeSettingsSnapshot? = null,
    content: @Composable () -> Unit,
) {
    val settings = theme ?: koinInject<PreferenceRepository>().themeSettings.collectAsState(initial = null).value
        ?: return
    MagiskUiKitTheme(
        themeMode = ThemeMode.fromValue(settings.mode).value,
        uiKitStyle = UiKitStyle.fromValue(settings.uiKitStyle),
        dynamicColor = settings.dynamicColor,
        accentColor = settings.accentColorArgb,
        monetEnabled = settings.monetEnabled,
        paletteStyle = UiKitPaletteStyle.fromValue(settings.paletteStyle),
        colorSpec = UiKitColorSpec.fromValue(settings.colorSpec),
        surfaceBlur = settings.surfaceBlur,
        layoutScale = UiKitLayoutScale.fromValue(settings.layoutScale),
        content = content,
    )
}
