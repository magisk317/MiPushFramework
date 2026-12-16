package io.github.magisk317.mipush.feature.main.subpage

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.magisk317.mipush.manager.R
import io.github.magisk317.uikit.surface.DoubleTapToTopOverlay
import io.github.magisk317.uikit.surface.LocalPullToRefreshTopBar
import io.github.magisk317.uikit.surface.MiuixBackButton
import io.github.magisk317.uikit.surface.SearchOverlayState
import io.github.magisk317.uikit.surface.WorkspaceSearchField
import io.github.magisk317.uikit.theme.LocalUiKitSurfaceBlur
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassSearchOverlayDefaults
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.glass.GlassTransformPopup
import top.yukonga.miuix.kmp.glass.glassPopupAnchor
import top.yukonga.miuix.kmp.glass.glassPopupAnchorContent
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.icon.symbol.MoreCircle
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.symbol.Symbol
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal val MiuixListTitleWeight = FontWeight(550)

@Composable
internal fun MiuixListScaffold(
    title: String,
    searchState: SearchOverlayState,
    onCloseSearch: () -> Unit,
    menu: (@Composable ColumnScope.(dismiss: () -> Unit) -> Unit)?,
    onDoubleTap: () -> Unit,
    onBack: (() -> Unit)? = null,
    searchHint: String = stringResource(R.string.action_search),
    extraAction: @Composable () -> Unit = {},
    bottomContent: @Composable () -> Unit = {},
    body: @Composable (topPadding: Dp) -> Unit,
) {
    val scrollBehavior = MiuixScrollBehavior()
    val backdrop = if (LocalUiKitSurfaceBlur.current.usesBackdrop) rememberLayerBackdrop() else null
    val colors = MiuixTheme.colorScheme
    val anchor = rememberGlassPopupAnchor()
    var menuOpen by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize()) {
        Scaffold(
            contentWindowInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Horizontal),
            topBar = {
                if (searchState.expanded) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(colors.surface)
                            .windowInsetsPadding(WindowInsets.statusBars)
                            .padding(
                                horizontal = GlassSearchOverlayDefaults.HorizontalPadding,
                                vertical = GlassSearchOverlayDefaults.VerticalPadding,
                            ),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        WorkspaceSearchField(
                            query = searchState.query,
                            placeholder = searchHint,
                            modifier = Modifier.weight(1f),
                            autoFocus = true,
                            onValueChange = searchState::updateQuery,
                        )
                        GlassIconButton(onClick = onCloseSearch) {
                            Symbol(MiuixIcons.Symbol.Close1, stringResource(R.string.action_back), Modifier.size(28.dp), tint = colors.onSurface)
                        }
                    }
                } else {
                    Box {
                        GlassTopAppBar(
                            title = title,
                            scrollBehavior = scrollBehavior,
                            backdrop = backdrop,
                            modifier = Modifier.background(colors.surface),
                            bandOverhang = 0.dp,
                            bottomContent = bottomContent,
                            navigationIcon = {
                                if (onBack != null) MiuixBackButton(onBack, colors.onSurface)
                            },
                            actions = {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    GlassIconButton(onClick = searchState::toggle) {
                                        Symbol(MiuixIcons.Symbol.Search, stringResource(R.string.action_search), Modifier.size(28.dp), tint = colors.onSurface)
                                    }
                                    extraAction()
                                    if (menu != null) {
                                        GlassIconButton(
                                            onClick = { menuOpen = true },
                                            modifier = Modifier.glassPopupAnchor(anchor, GlassTopAppBarDefaults.ButtonSize / 2, floating = true),
                                        ) {
                                            Symbol(
                                                symbol = MiuixIcons.Symbol.MoreCircle,
                                                contentDescription = stringResource(R.string.action_list_settings),
                                                modifier = Modifier.size(28.dp).glassPopupAnchorContent(anchor),
                                                tint = colors.onSurface,
                                            )
                                        }
                                    }
                                }
                            },
                        )
                        DoubleTapToTopOverlay(
                            onDoubleTap = onDoubleTap,
                            modifier = Modifier
                                .padding(start = 72.dp, top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding(), end = 112.dp)
                                .fillMaxWidth()
                                .height(64.dp),
                        )
                    }
                }
            },
        ) { padding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(backdrop?.let { Modifier.layerBackdrop(it) } ?: Modifier)
                    // The layer only records this subtree, so everything the body leaves unpainted --
                    // the band behind the top bar and above the first card -- is empty in it, and
                    // miuix-blur renders an empty sample as nothing rather than as surface. That is
                    // the menu's clear leading band over the title, with the frosted list showing
                    // through only where the body does reach. Filling the recording with the page
                    // surface gives every band of the popup and the glass top bar something to frost;
                    // it has to come after layerBackdrop to land inside the recording.
                    .then(if (backdrop != null) Modifier.background(colors.background) else Modifier),
            ) {
                CompositionLocalProvider(LocalPullToRefreshTopBar provides scrollBehavior.takeUnless { searchState.expanded }) {
                    body(padding.calculateTopPadding())
                }
            }
        }
        if (menu != null) {
            val dismiss = { menuOpen = false }
            GlassTransformPopup(
                show = menuOpen,
                onDismissRequest = dismiss,
                anchor = anchor,
                backdrop = backdrop,
                anchorContent = {
                    Symbol(MiuixIcons.Symbol.MoreCircle, null, Modifier.size(28.dp), tint = colors.onSurface)
                },
            ) { menu(dismiss) }
        }
    }
}

@Composable
internal fun MiuixListMessage(
    title: String,
    summary: String,
    modifier: Modifier = Modifier,
    action: @Composable () -> Unit = {},
) {
    val color = MiuixTheme.colorScheme.onSurfaceVariantSummary
    Column(
        modifier = modifier.fillMaxWidth().heightIn(min = 300.dp).padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
    ) {
        Text(title, color = color, fontSize = 17.sp, fontWeight = MiuixListTitleWeight, textAlign = TextAlign.Center)
        Text(summary, color = color, fontSize = 14.sp, textAlign = TextAlign.Center)
        action()
    }
}
