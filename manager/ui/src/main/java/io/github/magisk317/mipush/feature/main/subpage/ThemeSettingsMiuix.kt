package io.github.magisk317.mipush.feature.main.subpage

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.magisk317.mipush.feature.ui.theme.ThemeAccent
import io.github.magisk317.mipush.feature.ui.theme.ThemeMode
import io.github.magisk317.mipush.manager.R
import io.github.magisk317.uikit.surface.PageScaffoldMiuix
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Ok
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.symbol.Symbol
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun ThemeSettingsMiuix(
    onBack: () -> Unit,
    body: @Composable (PaddingValues, Modifier) -> Unit,
) {
    PageScaffoldMiuix(
        title = stringResource(R.string.pref_theme_details_title),
        onBack = onBack,
        content = body,
    )
}

@Composable
internal fun MiuixThemePreviews(mode: ThemeMode, labels: List<String>, onSelect: (ThemeMode) -> Unit) {
    val followsSystem = mode == ThemeMode.System
    val active = when {
        !followsSystem -> mode
        isSystemInDarkTheme() -> ThemeMode.Dark
        else -> ThemeMode.Light
    }
    val colors = MiuixTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, top = 12.dp).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        for (option in listOf(ThemeMode.Light, ThemeMode.Dark, ThemeMode.PureBlack)) {
            val selected = active == option
            Column(
                modifier = Modifier
                    .weight(1f)
                    .squircleClip(20.dp)
                    .selectable(selected = selected, role = Role.RadioButton, onClick = { onSelect(option) }),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                ThemeIllustration(
                    mode = option,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(116.dp)
                        .squircleBorder(3.dp, if (selected) colors.primary else Color.Transparent, 20.dp)
                        .padding(5.dp)
                        .squircleClip(15.dp),
                )
                Text(
                    text = labels[option.value],
                    modifier = Modifier.padding(vertical = 6.dp),
                    color = if (selected) colors.primary else colors.onSurfaceSecondary,
                    style = MiuixTheme.textStyles.body2,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
    SwitchPreference(
        title = stringResource(R.string.theme_follow_system_miuix),
        checked = followsSystem,
        onCheckedChange = { onSelect(if (it) ThemeMode.System else active) },
    )
}

/** A miniature of the overview, with its status card, grouped rows and floating navigation. */
@Suppress("MagicNumber") // Coordinates are fractions of the illustration canvas.
@Composable
private fun ThemeIllustration(mode: ThemeMode, modifier: Modifier) {
    val light = mode == ThemeMode.Light
    val accent = MiuixTheme.colorScheme.primary
    val ink = if (light) Color.Black else Color.White
    val page = when (mode) {
        ThemeMode.Light -> Color(0xFFEFF1F5)
        ThemeMode.PureBlack -> Color.Black
        else -> Color(0xFF17191E)
    }
    val card = if (light) Color.White else Color.White.copy(alpha = 0.1f).compositeOver(page)
    Canvas(modifier) {
        drawRect(page)
        val w = size.width
        val h = size.height
        fun block(x: Float, y: Float, width: Float, height: Float, color: Color) {
            drawRoundRect(color, Offset(w * x, h * y), Size(w * width, h * height), CornerRadius(h * 0.075f))
        }
        block(.10f, .11f, .43f, .045f, ink.copy(alpha = .8f))
        block(.08f, .22f, .84f, .22f, accent.copy(alpha = .24f).compositeOver(card))
        block(.15f, .31f, .32f, .04f, ink.copy(alpha = .65f))
        drawCircle(accent, h * .067f, Offset(w * .78f, h * .33f))
        block(.08f, .49f, .84f, .26f, card)
        repeat(2) { row ->
            val y = .57f + row * .1f
            drawCircle(ink.copy(alpha = .6f), h * .025f, Offset(w * .18f, h * y))
            block(.26f, y - .016f, if (row == 0) .50f else .36f, .032f, ink.copy(alpha = .35f))
        }
        block(.17f, .81f, .66f, .12f, card)
        repeat(4) { i ->
            drawCircle(
                color = if (i == 0) accent else ink.copy(alpha = .45f),
                radius = h * if (i == 0) .035f else .023f,
                center = Offset(w * (.27f + .153f * i), h * .87f),
            )
        }
    }
}

@Composable
internal fun MiuixAccentPicker(selected: ThemeAccent, labels: List<String>, onSelect: (ThemeAccent) -> Unit) {
    val colors = MiuixTheme.colorScheme
    BasicComponent(
        title = stringResource(R.string.pref_accent_color_title),
        endActions = {
            Text(labels[selected.value], color = colors.onSurfaceVariantSummary, style = MiuixTheme.textStyles.body2)
        },
        insideMargin = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
    )
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp).selectableGroup(),
    ) {
        for (option in ThemeAccent.entries) {
            val checked = selected == option
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .semantics { contentDescription = labels[option.value] }
                    .selectable(selected = checked, role = Role.RadioButton, onClick = { onSelect(option) }),
                contentAlignment = Alignment.Center,
            ) {
                val fill = option.colorArgb?.let { Modifier.background(Color(it), CircleShape) }
                    ?: Modifier.background(systemAccentBrush, CircleShape)
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .border(2.dp, if (checked) colors.primary else Color.Transparent, CircleShape)
                        .padding(5.dp)
                        .then(fill),
                    contentAlignment = Alignment.Center,
                ) {
                    if (checked) {
                        Symbol(MiuixIcons.Symbol.Ok, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
    }
}

private val systemAccentBrush = Brush.sweepGradient(
    ThemeAccent.entries.mapNotNull { it.colorArgb?.let(::Color) }.let { it + it.first() },
)
