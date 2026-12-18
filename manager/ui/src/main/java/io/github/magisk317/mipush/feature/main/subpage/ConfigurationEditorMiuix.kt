package io.github.magisk317.mipush.feature.main.subpage

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.magisk317.mipush.core.configuration.ConfigContentSource
import io.github.magisk317.mipush.main.viewmodel.ConfigEditorViewModel
import io.github.magisk317.mipush.manager.R
import io.github.magisk317.uikit.surface.PageScaffoldMiuix
import io.github.magisk317.uikit.surface.PageTitleMode
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card

@Composable
internal fun ConfigurationEditorMiuix(
    path: String,
    onBack: () -> Unit,
    body: @Composable (PaddingValues, Modifier) -> Unit,
) {
    PageScaffoldMiuix(title = path, onBack = onBack, titleMode = PageTitleMode.Static, content = body)
}

@Composable
internal fun EditorSourcesMiuix(
    state: ConfigEditorViewModel.UiState,
    onSelect: (ConfigContentSource) -> Unit,
) {
    if (!state.hasLocal && !state.hasRemote) return
    val local = stringResource(R.string.config_source_local)
    val remote = stringResource(R.string.config_source_remote)
    val both = state.hasLocal && state.hasRemote
    Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (both) {
            ConfigTabs(
                labels = listOf(local, remote),
                selected = if (state.selectedSource == ConfigContentSource.LOCAL) 0 else 1,
                onSelect = { onSelect(if (it == 0) ConfigContentSource.LOCAL else ConfigContentSource.REMOTE) },
            )
        }
        Card(Modifier.fillMaxWidth()) {
            val updatedLocally = state.localMeta?.lastModified?.asReadableTime()
            val updatedRemotely = state.remoteMeta?.updatedAt.asReadableRemoteTime()
            BasicComponent(
                title = statusLabel(currentEditorStatus(state)),
                summary = buildList {
                    updatedLocally?.let { add(stringResource(R.string.config_item_local, it)) }
                    updatedRemotely?.let { add(stringResource(R.string.config_item_remote, it)) }
                }.joinToString("\n").ifBlank { null },
            )
        }
    }
}
