package io.github.magisk317.mipush.feature.main.subpage

import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.magisk317.mipush.main.viewmodel.SettingsViewModel
import io.github.magisk317.uikit.R as UiKitR
import io.github.magisk317.uikit.preference.ThemeDetailAppearance
import io.github.magisk317.uikit.preference.ThemeDetailColor
import io.github.magisk317.uikit.preference.ThemeDetailLanguage
import io.github.magisk317.uikit.preference.ThemeDetailNavigation
import io.github.magisk317.uikit.preference.ThemeDetailPage
import io.github.magisk317.uikit.theme.MagiskThemeMode
import io.github.magisk317.uikit.theme.UiKitColorSpec
import io.github.magisk317.uikit.theme.UiKitLayoutScale
import io.github.magisk317.uikit.theme.UiKitPaletteStyle
import io.github.magisk317.uikit.theme.currentUiKitStyle

/**
 * Theme-details screen: the shared [ThemeDetailPage] composition (group order,
 * copy and chrome all live in magisk-ui-kit, kept in lockstep with XSC and
 * xinyi-relay) with this manager's persisted settings adapted into the specs.
 * The badges row stays live here: this is the only product with nav badges.
 */
@Composable
fun ThemeSettingsPage(
    viewModel: SettingsViewModel,
    onBack: () -> Unit,
) {
    val themeState = viewModel.themeState.collectAsStateWithLifecycle().value ?: return
    val floatingBottomBar = viewModel.navigationFloatingBottomBar.collectAsStateWithLifecycle().value ?: return
    val bottomBarBlur by viewModel.navigationBottomBarBlur.collectAsStateWithLifecycle()
    val bottomBarBackdrop by viewModel.navigationBottomBarBackdrop.collectAsStateWithLifecycle()
    val navigationBadges by viewModel.navigationBadges.collectAsStateWithLifecycle()

    val languageTags = remember { listOf("", "en", "zh-CN") }
    val selectedLanguage = remember {
        val current = AppCompatDelegate.getApplicationLocales()[0]?.language.orEmpty()
        languageTags.indexOfFirst { it.substringBefore('-') == current }.coerceAtLeast(0)
    }

    ThemeDetailPage(
        onBack = onBack,
        appearance = ThemeDetailAppearance(
            themeMode = MagiskThemeMode.fromValue(themeState.mode),
            onThemeModeChange = viewModel::setThemeMode,
            uiKitStyle = currentUiKitStyle(),
            onUiKitStyleChange = viewModel::setUiKitStyle,
            layoutScale = UiKitLayoutScale.fromValue(themeState.layoutScale),
            onLayoutScaleChange = viewModel::setLayoutScale,
        ),
        language = ThemeDetailLanguage(
            options = listOf(
                stringResource(UiKitR.string.uikit_language_follow_system),
                stringResource(UiKitR.string.uikit_language_en),
                stringResource(UiKitR.string.uikit_language_zh_cn),
            ),
            selectedIndex = selectedLanguage,
            onSelect = { index ->
                // Picking the system language explicitly may leave the effective locale unchanged.
                AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(languageTags[index]))
            },
        ),
        color = ThemeDetailColor(
            monetEnabled = themeState.monetEnabled,
            onMonetEnabledChange = viewModel::setMonetEnabled,
            paletteStyle = UiKitPaletteStyle.fromValue(themeState.paletteStyle),
            onPaletteStyleChange = viewModel::setPaletteStyle,
            colorSpec = UiKitColorSpec.fromValue(themeState.colorSpec),
            onColorSpecChange = viewModel::setColorSpec,
            surfaceBlur = themeState.surfaceBlur,
            onSurfaceBlurChange = viewModel::setSurfaceBlur,
            dynamicColor = themeState.dynamicColor,
            onDynamicColorChange = viewModel::setDynamicColor,
            accentColorArgb = themeState.accentColorArgb,
            onAccentColorChange = viewModel::setAccentColor,
        ),
        navigation = ThemeDetailNavigation(
            floatingBottomBar = floatingBottomBar,
            onFloatingBottomBarChange = viewModel::setNavigationFloatingBottomBar,
            bottomBarBlur = bottomBarBlur,
            onBottomBarBlurChange = viewModel::setNavigationBottomBarBlur,
            bottomBarBackdrop = bottomBarBackdrop,
            onBottomBarBackdropChange = viewModel::setNavigationBottomBarBackdrop,
            navigationBadges = navigationBadges,
            onNavigationBadgesChange = viewModel::setNavigationBadges,
        ),
    )
}
