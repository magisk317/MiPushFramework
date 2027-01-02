package io.github.magisk317.mipush.feature.main

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.magisk317.mipush.manager.R
import io.github.magisk317.mipush.manager.application.ManagerApplication
import io.github.magisk317.uikit.preference.SettingsChoiceRow
import io.github.magisk317.uikit.surface.AppCard
import io.github.magisk317.uikit.surface.AppCircularProgressIndicator
import io.github.magisk317.uikit.surface.AppPrimaryButton
import io.github.magisk317.uikit.surface.AppTextButton
import io.github.magisk317.uikit.surface.DetailSectionCard
import io.github.magisk317.uikit.text.AppText
import io.github.magisk317.uikit.text.AppTextRole
import io.github.magisk317.uikit.theme.AppColorRole
import io.github.magisk317.uikit.theme.UiKitStyle
import io.github.magisk317.uikit.theme.appColor
import io.github.magisk317.uikit.theme.currentUiKitStyle
import io.github.magisk317.uikit.theme.spacing

@Composable
internal fun ApplicationRegistrationCard(
    info: ManagerApplication,
    busy: Boolean,
    onSelect: (Int) -> Unit,
    onApprove: () -> Unit,
) {
    val selected = if (info.blocked) ManagerApplication.Type.DENY else info.type
    val miuix = currentUiKitStyle() == UiKitStyle.Miuix
    val title = stringResource(R.string.app_detail_registration_policy)
    val hint = stringResource(
        when (selected) {
            ManagerApplication.Type.ASK -> R.string.app_detail_policy_ask_hint
            ManagerApplication.Type.DENY -> R.string.app_detail_policy_deny_hint
            else -> R.string.app_detail_policy_auto_hint
        },
    )
    val content: @Composable () -> Unit = {
        Column(
            modifier = Modifier.fillMaxWidth().padding(
                top = if (miuix) 0.dp else MaterialTheme.spacing.medium,
                bottom = if (miuix && !busy && !info.registrationPending && selected != ManagerApplication.Type.DENY) 0.dp else MaterialTheme.spacing.medium,
            ),
            verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small),
        ) {
            // DetailSectionCard content is unpadded: choice rows carry their own
            // 16dp internal inset (miuix BasicComponent / material ListItem), so the
            // plain children below pad individually to share that same left edge.
            SettingsChoiceRow(
                title = title,
                summary = if (miuix) hint else stringResource(
                    when (selected) {
                        ManagerApplication.Type.ASK -> R.string.app_detail_registration_ask
                        ManagerApplication.Type.DENY -> R.string.app_detail_registration_deny
                        else -> R.string.app_detail_registration_auto
                    },
                ),
                options = listOf(
                    stringResource(R.string.app_detail_registration_auto),
                    stringResource(R.string.app_detail_registration_ask),
                    stringResource(R.string.app_detail_registration_deny),
                ),
                selectedIndex = when (selected) {
                    ManagerApplication.Type.ALLOW -> 0
                    ManagerApplication.Type.ASK -> 1
                    ManagerApplication.Type.DENY -> 2
                    else -> -1
                },
                onSelect = { index ->
                    onSelect(
                        when (index) {
                            0 -> ManagerApplication.Type.ALLOW
                            1 -> ManagerApplication.Type.ASK
                            else -> ManagerApplication.Type.DENY
                        },
                    )
                },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
            )
            if (!miuix) {
                AppText(
                    text = hint,
                    role = AppTextRole.BodySmall,
                    color = appColor(AppColorRole.OnSurfaceVariant),
                    modifier = Modifier.padding(horizontal = MaterialTheme.spacing.large),
                )
            }
            if (busy) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small),
                    modifier = Modifier.padding(horizontal = MaterialTheme.spacing.large),
                ) {
                    AppCircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    AppText(
                        text = stringResource(R.string.app_detail_registration_busy),
                        role = AppTextRole.BodySmall,
                        color = appColor(AppColorRole.OnSurfaceVariant),
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            if (info.registrationPending && selected == ManagerApplication.Type.ASK) {
                AppText(
                    text = stringResource(R.string.app_detail_registration_pending),
                    role = AppTextRole.BodySmall,
                    color = appColor(AppColorRole.OnSurface),
                    modifier = Modifier.padding(horizontal = MaterialTheme.spacing.large),
                )
                AppPrimaryButton(
                    text = stringResource(R.string.app_detail_registration_approve),
                    enabled = !busy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = MaterialTheme.spacing.large)
                        .heightIn(min = 48.dp),
                    onClick = onApprove,
                )
            }
            if (selected == ManagerApplication.Type.DENY) {
                // A failed cleanup can outlive the local registration marker. Keep the
                // idempotent retry visible without guessing the server or journal state.
                AppTextButton(
                    text = stringResource(R.string.app_detail_retry_revocation),
                    enabled = !busy,
                    modifier = Modifier
                        .padding(horizontal = MaterialTheme.spacing.large)
                        .heightIn(min = 48.dp),
                    color = appColor(AppColorRole.Primary),
                    onClick = { onSelect(ManagerApplication.Type.DENY) },
                )
            }
        }
    }
    if (miuix) {
        AppCard(modifier = Modifier.fillMaxWidth()) { content() }
    } else {
        DetailSectionCard(title = title) { content() }
    }
}
