package io.github.magisk317.mipush.feature.main.subpage

import android.os.Build
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.magisk317.mipush.feature.ui.theme.ThemeAccent
import io.github.magisk317.mipush.feature.ui.theme.ThemeMode
import io.github.magisk317.mipush.main.viewmodel.SettingsViewModel
import io.github.magisk317.mipush.manager.R
import io.github.magisk317.uikit.preference.SectionCard
import io.github.magisk317.uikit.preference.SettingsChoiceRow
import io.github.magisk317.uikit.surface.SectionColumn
import io.github.magisk317.uikit.theme.UiKitColorSpec
import io.github.magisk317.uikit.theme.UiKitLayoutScale
import io.github.magisk317.uikit.theme.UiKitPaletteStyle
import io.github.magisk317.uikit.theme.UiKitStyle
import io.github.magisk317.uikit.theme.currentUiKitStyle
import io.github.magisk317.uikit.theme.effectiveFor
import io.github.magisk317.uikit.theme.spacing
import io.github.magisk317.uikit.theme.supportsSpec2025
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Background
import top.yukonga.miuix.kmp.icon.symbol.ControlCenter
import top.yukonga.miuix.kmp.icon.symbol.GridView
import top.yukonga.miuix.kmp.icon.symbol.Layers
import top.yukonga.miuix.kmp.icon.symbol.NotificationReminders
import top.yukonga.miuix.kmp.icon.symbol.ScreenSize
import top.yukonga.miuix.kmp.icon.symbol.SmallWindow
import top.yukonga.miuix.kmp.icon.symbol.SystemPersonalization
import top.yukonga.miuix.kmp.icon.symbol.Theme
import top.yukonga.miuix.kmp.icon.symbol.ThemeCategories
import top.yukonga.miuix.kmp.icon.symbol.Translate
import io.github.magisk317.uikit.R as UiKitR
import io.github.magisk317.uikit.preference.StateSwitchItem as SettingsSwitchItem

@Composable
fun ThemeSettingsPage(
    viewModel: SettingsViewModel,
    onBack: () -> Unit,
) {
    val themeState = viewModel.themeState.collectAsStateWithLifecycle().value ?: return

    val themeOptions = listOf(
        stringResource(R.string.theme_follow_system),
        stringResource(R.string.theme_light),
        stringResource(R.string.theme_dark),
        stringResource(R.string.theme_black),
    )
    val layoutScaleOptions = listOf(
        stringResource(R.string.layout_scale_compact),
        stringResource(R.string.layout_scale_standard),
        stringResource(R.string.layout_scale_comfortable),
    )
    val paletteStyleOptions = listOf(
        stringResource(R.string.palette_style_tonal_spot),
        stringResource(R.string.palette_style_neutral),
        stringResource(R.string.palette_style_vibrant),
        stringResource(R.string.palette_style_expressive),
        stringResource(R.string.palette_style_rainbow),
        stringResource(R.string.palette_style_fruit_salad),
        stringResource(R.string.palette_style_monochrome),
        stringResource(R.string.palette_style_fidelity),
        stringResource(R.string.palette_style_content),
    )
    val colorSpecOptions = listOf(
        stringResource(R.string.color_spec_2021),
        stringResource(R.string.color_spec_2025),
    )
    val accentOptions = listOf(
        stringResource(R.string.accent_system),
        stringResource(R.string.accent_blue),
        stringResource(R.string.accent_purple),
        stringResource(R.string.accent_green),
        stringResource(R.string.accent_orange),
        stringResource(R.string.accent_rose),
    )
    val selectedTheme = ThemeMode.fromValue(themeState.mode)
    val selectedLayoutScale = UiKitLayoutScale.fromValue(themeState.layoutScale).value
    val paletteStyle = UiKitPaletteStyle.fromValue(themeState.paletteStyle)
    val colorSpec = UiKitColorSpec.fromValue(themeState.colorSpec)
    val selectedAccent = ThemeAccent.fromArgb(themeState.accentColorArgb)
    val floatingBottomBar = viewModel.navigationFloatingBottomBar.collectAsStateWithLifecycle().value ?: return
    val bottomBarBlur by viewModel.navigationBottomBarBlur.collectAsStateWithLifecycle()
    val bottomBarBackdrop by viewModel.navigationBottomBarBackdrop.collectAsStateWithLifecycle()
    val navigationBadges by viewModel.navigationBadges.collectAsStateWithLifecycle()

    val isMiuixStyle = currentUiKitStyle() == UiKitStyle.Miuix
    val surfaceBlurRow: @Composable () -> Unit = {
        SettingsSwitchItem(
            miuixIcon = MiuixIcons.Symbol.Layers,
            title = stringResource(if (isMiuixStyle) R.string.pref_surface_blur_title_miuix else R.string.pref_surface_blur_title),
            summary = stringResource(if (isMiuixStyle) R.string.pref_surface_blur_summary_miuix else R.string.pref_surface_blur_summary),
            checked = themeState.surfaceBlur,
            onCheckedChange = viewModel::setSurfaceBlur,
        )
    }
    val body: @Composable (PaddingValues, Modifier) -> Unit = { listPadding, scrollModifier ->
        val scrollState = rememberScrollState()
        val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        SectionColumn(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .then(scrollModifier),
            contentPadding = PaddingValues(
                start = MaterialTheme.spacing.medium,
                top = listPadding.calculateTopPadding() + if (isMiuixStyle) MaterialTheme.spacing.medium else MaterialTheme.spacing.small,
                end = MaterialTheme.spacing.medium,
                bottom = MaterialTheme.spacing.large + if (isMiuixStyle) bottomInset else 0.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.medium),
        ) {
            ThemeGroup(title = stringResource(R.string.settings_home_appearance_title)) {
                if (isMiuixStyle) {
                    MiuixThemePreviews(
                        mode = selectedTheme,
                        labels = themeOptions,
                        onSelect = { viewModel.setThemeMode(it.value) },
                    )
                } else {
                    SettingsChoiceRow(
                        title = stringResource(R.string.pref_choose_theme_title),
                        summary = themeOptions[selectedTheme.value],
                        options = themeOptions,
                        selectedIndex = selectedTheme.value,
                        onSelect = { index -> viewModel.setThemeMode(index) },
                    )
                }
                UiKitStylePreference(viewModel)
                LanguagePreference()
                SettingsChoiceRow(
                    miuixIcon = MiuixIcons.Symbol.ScreenSize,
                    title = stringResource(R.string.pref_layout_scale_title),
                    summary = layoutScaleOptions[selectedLayoutScale],
                    options = layoutScaleOptions,
                    selectedIndex = selectedLayoutScale,
                    onSelect = { index -> viewModel.setLayoutScale(index) },
                )
            }

            ThemeGroup(title = stringResource(R.string.pref_theme_group_color)) {
                SettingsSwitchItem(
                    miuixIcon = MiuixIcons.Symbol.Theme,
                    title = stringResource(R.string.pref_monet_title),
                    summary = stringResource(if (isMiuixStyle) R.string.pref_monet_summary_miuix else R.string.pref_monet_summary),
                    checked = themeState.monetEnabled,
                ) { enabled ->
                    viewModel.setMonetEnabled(enabled)
                }
                AnimatedVisibility(visible = !isMiuixStyle || themeState.monetEnabled) {
                    Column {
                        SettingsChoiceRow(
                            miuixIcon = MiuixIcons.Symbol.ThemeCategories,
                            title = stringResource(R.string.pref_palette_style_title),
                            summary = paletteStyleOptions[paletteStyle.value],
                            options = paletteStyleOptions,
                            selectedIndex = paletteStyle.value,
                            onSelect = viewModel::setPaletteStyle,
                        )
                        val spec = if (isMiuixStyle) colorSpec.effectiveFor(paletteStyle) else colorSpec
                        SettingsChoiceRow(
                            miuixIcon = MiuixIcons.Symbol.GridView,
                            title = stringResource(R.string.pref_color_spec_title),
                            summary = colorSpecOptions[spec.value],
                            options = colorSpecOptions,
                            selectedIndex = spec.value,
                            enabled = !isMiuixStyle || paletteStyle.supportsSpec2025(),
                            onSelect = viewModel::setColorSpec,
                        )
                        if (isMiuixStyle) {
                            MiuixAccentPicker(selectedAccent, accentOptions) {
                                viewModel.setAccentColor(it.colorArgb ?: 0)
                            }
                        } else {
                            surfaceBlurRow()
                        }
                        SettingsSwitchItem(
                            miuixIcon = MiuixIcons.Symbol.SystemPersonalization,
                            title = stringResource(R.string.pref_dynamic_color_title),
                            summary = stringResource(if (isMiuixStyle) R.string.pref_dynamic_color_summary_miuix else R.string.pref_dynamic_color_summary),
                            checked = themeState.dynamicColor,
                            enabled = selectedAccent == ThemeAccent.System,
                            onCheckedChange = viewModel::setDynamicColor,
                        )
                        if (!isMiuixStyle) {
                            SettingsChoiceRow(
                                title = stringResource(R.string.pref_accent_color_title),
                                summary = accentOptions[selectedAccent.value],
                                options = accentOptions,
                                selectedIndex = selectedAccent.value,
                                onSelect = { viewModel.setAccentColor(ThemeAccent.fromValue(it).colorArgb ?: 0) },
                            )
                        }
                    }
                }
                if (isMiuixStyle) surfaceBlurRow()
            }

            ThemeGroup(title = stringResource(R.string.pref_theme_group_navigation)) {
                SettingsSwitchItem(
                    miuixIcon = MiuixIcons.Symbol.SmallWindow,
                    title = stringResource(R.string.pref_floating_bottom_bar_title),
                    summary = if (isMiuixStyle) {
                        stringResource(R.string.pref_floating_bottom_bar_summary_miuix)
                    } else {
                        stringResource(R.string.pref_floating_bottom_bar_summary)
                    },
                    checked = floatingBottomBar,
                ) { enabled ->
                    viewModel.setNavigationFloatingBottomBar(enabled)
                }
                SettingsSwitchItem(
                    miuixIcon = MiuixIcons.Symbol.ControlCenter,
                    title = stringResource(R.string.pref_bottom_bar_blur_title),
                    summary = stringResource(if (isMiuixStyle) R.string.pref_bottom_bar_blur_summary_miuix else R.string.pref_bottom_bar_blur_summary),
                    checked = bottomBarBlur,
                    enabled = floatingBottomBar && isMiuixStyle,
                ) { enabled ->
                    viewModel.setNavigationBottomBarBlur(enabled)
                }
                SettingsSwitchItem(
                    miuixIcon = MiuixIcons.Symbol.Background,
                    title = stringResource(if (isMiuixStyle) R.string.pref_bottom_bar_backdrop_title_miuix else R.string.pref_bottom_bar_backdrop_title),
                    summary = stringResource(if (isMiuixStyle) R.string.pref_bottom_bar_backdrop_summary_miuix else R.string.pref_bottom_bar_backdrop_summary),
                    checked = bottomBarBackdrop,
                    enabled = floatingBottomBar && bottomBarBlur &&
                        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        isMiuixStyle,
                ) { enabled ->
                    viewModel.setNavigationBottomBarBackdrop(enabled)
                }
                SettingsSwitchItem(
                    miuixIcon = MiuixIcons.Symbol.NotificationReminders,
                    title = stringResource(R.string.pref_navigation_badges_title),
                    summary = stringResource(if (isMiuixStyle) R.string.pref_navigation_badges_summary_miuix else R.string.pref_navigation_badges_summary),
                    checked = navigationBadges,
                ) { enabled ->
                    viewModel.setNavigationBadges(enabled)
                }
            }
        }
    }

    if (isMiuixStyle) ThemeSettingsMiuix(onBack = onBack, body = body)
    else ThemeSettingsMaterial(onBack = onBack, body = body)
}

@Composable
private fun ThemeGroup(title: String, content: @Composable ColumnScope.() -> Unit) {
    if (currentUiKitStyle() == UiKitStyle.Miuix) {
        Card(modifier = Modifier.fillMaxWidth(), content = content)
    } else {
        SectionCard(title = title, content = content)
    }
}

@Composable
private fun LanguagePreference() {
    val options = listOf(
        "" to stringResource(UiKitR.string.uikit_language_follow_system),
        "en" to stringResource(UiKitR.string.uikit_language_en),
        "zh-CN" to stringResource(UiKitR.string.uikit_language_zh_cn),
    )
    var selected by remember {
        val current = AppCompatDelegate.getApplicationLocales()[0]?.language.orEmpty()
        mutableIntStateOf(options.indexOfFirst { it.first.substringBefore('-') == current }.coerceAtLeast(0))
    }
    SettingsChoiceRow(
        miuixIcon = MiuixIcons.Symbol.Translate,
        title = stringResource(UiKitR.string.uikit_language_title),
        summary = options[selected].second,
        options = options.map { it.second },
        selectedIndex = selected,
        onSelect = { index ->
            if (index != selected) {
                // Picking the system language explicitly may leave the effective locale unchanged.
                selected = index
                AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(options[index].first))
            }
        },
    )
}
