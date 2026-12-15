@file:android.annotation.SuppressLint("LocalContextGetResourceValueCall")

package io.github.magisk317.mipush.feature.wizard

import android.app.Activity
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.magisk317.mipush.data.PreferenceRepository
import io.github.magisk317.mipush.feature.ui.theme.Theme
import io.github.magisk317.mipush.feature.wizard.permission.AccessibilityPermissionInfo
import io.github.magisk317.mipush.feature.wizard.permission.AlertWindowPermissionInfo
import io.github.magisk317.mipush.feature.wizard.permission.LiveUpdatePermissionInfo
import io.github.magisk317.mipush.feature.wizard.permission.NotificationPermissionInfo
import io.github.magisk317.mipush.feature.wizard.permission.PermissionInfo
import io.github.magisk317.mipush.feature.wizard.permission.RequestIgnoreBatteryOptimizationsPermissionInfo
import io.github.magisk317.mipush.feature.wizard.permission.UsageStatsPermissionInfo
import io.github.magisk317.mipush.feature.wizard.permission.requirementGroupKey
import io.github.magisk317.mipush.feature.wizard.support.WizardSPUtils
import io.github.magisk317.mipush.main.viewmodel.GrantLogEntry
import io.github.magisk317.mipush.main.viewmodel.GrantOutcome
import io.github.magisk317.mipush.main.viewmodel.RequestPermissionViewModel
import io.github.magisk317.mipush.manager.R
import io.github.magisk317.mipush.manager.application.ManagerPermissionGateway
import io.github.magisk317.mipush.manager.application.ManagerRootAccessSnapshot
import io.github.magisk317.mipush.manager.application.ManagerRootAccessState
import io.github.magisk317.mipush.manager.application.ManagerRootTarget
import io.github.magisk317.uikit.onboarding.OnboardingActionRowCard
import io.github.magisk317.uikit.onboarding.OnboardingInfoCard
import io.github.magisk317.uikit.onboarding.OnboardingItemState
import io.github.magisk317.uikit.onboarding.OnboardingLogCard
import io.github.magisk317.uikit.surface.AppIcon
import io.github.magisk317.uikit.surface.AppIconButton
import io.github.magisk317.uikit.surface.AppPrimaryButton
import io.github.magisk317.uikit.surface.AppSecondaryButton
import io.github.magisk317.uikit.surface.DetailSectionCard
import io.github.magisk317.uikit.surface.SectionHeading
import io.github.magisk317.uikit.text.AppText
import io.github.magisk317.uikit.text.AppTextRole
import io.github.magisk317.uikit.theme.AppColorRole
import io.github.magisk317.uikit.theme.UiKitStyle
import io.github.magisk317.uikit.theme.appColor
import io.github.magisk317.uikit.theme.currentUiKitStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.koin.android.ext.android.inject
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val TAG = "WizardPermission"

open class RequestPermissionPage : AppCompatActivity() {
    companion object {
        const val EXTRA_RECHECK_ONLY = "extra_recheck_only"
    }

    private val preferenceRepository: PreferenceRepository by inject()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(Activity.OVERRIDE_TRANSITION_OPEN, 0, 0)
            overrideActivityTransition(Activity.OVERRIDE_TRANSITION_CLOSE, 0, 0)
        }
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val recheckOnly = intent?.getBooleanExtra(EXTRA_RECHECK_ONLY, false) ?: false
        setContent {
            // Theme() resolves every field from the stored preferences itself.
            Theme {
                PermissionMainActivity(
                    recheckOnly = recheckOnly,
                    onFinishWizard = {
                        WizardSPUtils.finishWizard(this, preferenceRepository)
                    },
                )
            }
        }
    }
}

@Preview(
    showBackground = true,
)
@Composable
fun PermissionMainActivity(
    modifier: Modifier = Modifier,
    recheckOnly: Boolean = false,
    onFinishWizard: () -> Unit = {},
) {
    val context = LocalContext.current
    val permissionGateway: ManagerPermissionGateway = koinInject()
    val permissionViewModel: RequestPermissionViewModel = koinViewModel()
    var permissionInfos by remember { mutableStateOf(getPermissionInfos(context)) }
    LaunchedEffect(permissionGateway) {
        val liveUpdateSupported = withContext(Dispatchers.IO) {
            try {
                permissionGateway.isLiveUpdatePermissionSupported()
            } catch (_: Exception) {
                false
            }
        }
        permissionInfos = getPermissionInfos(context, liveUpdateSupported)
    }
    val permissionStates by permissionViewModel.permissionStates.collectAsState()
    val rootAccessSnapshot by permissionViewModel.rootAccessSnapshot.collectAsState()
    val grantLog by permissionViewModel.grantLog.collectAsState()
    val grantingAll by permissionViewModel.grantingAll.collectAsState()
    val processingKeys by permissionViewModel.processingKeys.collectAsState()
    val canGrantSilently by permissionViewModel.canGrantSilently.collectAsState()

    var checkTrigger by remember { mutableIntStateOf(0) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                checkTrigger++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // First composition and every ON_RESUME only refresh state: no system page pops up.
    LaunchedEffect(checkTrigger, permissionInfos) {
        permissionViewModel.evaluatePermissions(permissionInfos)
    }

    val navigationIcon: @Composable () -> Unit = {
        if (recheckOnly) {
            AppIconButton(onClick = { (context as? ComponentActivity)?.finish() }) {
                AppIcon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.action_back),
                )
            }
        }
    }

    val grantAll: () -> Unit = { permissionViewModel.grantAll(permissionInfos) }
    val grantEnabled = canGrantSilently && !grantingAll
    val done: () -> Unit = {
        if (recheckOnly) (context as? ComponentActivity)?.finish() else onFinishWizard()
    }
    val bottomBar: @Composable () -> Unit = {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AppSecondaryButton(
                text = stringResource(R.string.wizard_action_grant_all),
                onClick = grantAll,
                enabled = grantEnabled,
                modifier = Modifier.weight(1f),
            )
            // Entering is never gated: this report is the only screen that explains an
            // unmet requirement, and the diagnostics live behind it.
            AppPrimaryButton(
                text = stringResource(
                    if (recheckOnly) R.string.status_ok else R.string.wizard_action_enter_app,
                ),
                onClick = done,
                modifier = Modifier.weight(1f),
            )
        }
    }

    val body: @Composable (PaddingValues, Modifier) -> Unit = { innerPadding, scrollModifier ->
        PermissionSinglePage(
            permissionInfos = permissionInfos,
            permissionStates = permissionStates,
            rootAccessSnapshot = rootAccessSnapshot,
            grantLog = grantLog,
            grantingAll = grantingAll,
            processingKeys = processingKeys,
            onRequestPermission = { info ->
                permissionViewModel.requestPermission(info, permissionInfos) { granted ->
                    showToast(
                        context,
                        context.getString(
                            if (granted) R.string.wizard_log_granted else R.string.wizard_log_denied,
                            info.permissionTitle,
                        ),
                    )
                }
            },
            onRequestRootAccess = { target ->
                permissionViewModel.requestRootAccess(target, permissionInfos) { state ->
                    val title = context.getString(
                        if (target == ManagerRootTarget.MANAGER) {
                            R.string.wizard_root_manager_title
                        } else {
                            R.string.wizard_root_runtime_title
                        },
                    )
                    permissionViewModel.appendGrantLog(
                        GrantLogEntry(
                            title = title,
                            outcome = state.toGrantOutcome(),
                            isRoot = true,
                        ),
                    )
                    showToast(context, context.getString(rootToastResId(state), title))
                }
            },
            modifier = Modifier
                .padding(innerPadding)
                .then(scrollModifier),
        )
    }

    when (currentUiKitStyle()) {
        UiKitStyle.Miuix -> RequestPermissionMiuix(
            onBack = done.takeIf { recheckOnly },
            onGrantAll = grantAll,
            grantEnabled = grantEnabled,
            onDone = done,
            body = body,
        )

        UiKitStyle.Expressive -> RequestPermissionMaterial(
            title = stringResource(R.string.settings_permission_check),
            navigationIcon = navigationIcon,
            bottomBar = bottomBar,
            body = body,
        )
    }
}

/**
 * Intro body carrying the repository URL as a real hyperlink. `wizard_descr`
 * keeps the wording and owns the `%1$s` placement, so each locale decides its
 * own punctuation; the link target stays a single non-translatable resource.
 */
@Composable
private fun wizardIntroSummary(): AnnotatedString {
    val url = stringResource(R.string.wizard_repo_url)
    val linkColor = appColor(AppColorRole.Primary)
    val body = stringResource(R.string.wizard_descr, url)
    return buildAnnotatedString {
        append(body)
        val start = body.indexOf(url)
        if (start >= 0) {
            val end = start + url.length
            addStyle(SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline), start, end)
            addLink(LinkAnnotation.Url(url), start, end)
        }
    }
}

/**
 * Single-page grant surface in the DataBackup spirit: intro card, required
 * root rows, live grant log and tap-to-grant optional rows. No step wizard,
 * no stacked system pages.
 */
@Composable
private fun PermissionSinglePage(
    permissionInfos: List<PermissionInfo>,
    permissionStates: Map<Int, Boolean>,
    rootAccessSnapshot: ManagerRootAccessSnapshot,
    grantLog: List<GrantLogEntry>,
    grantingAll: Boolean,
    processingKeys: Set<String>,
    onRequestPermission: (PermissionInfo) -> Unit,
    onRequestRootAccess: (ManagerRootTarget) -> Unit,
    modifier: Modifier = Modifier,
) {
    val rootRows = listOf(rootAccessSnapshot.runtime, rootAccessSnapshot.manager)
    val miuix = currentUiKitStyle() == UiKitStyle.Miuix
    val satisfied = permissionInfos.indices.map { isPermissionRequirementSatisfied(it, permissionInfos, permissionStates) }
    val required = permissionInfos.indices.filter { permissionInfos[it].isRequired }
    val grantedCount = rootRows.count { it.isGranted } + required.count { satisfied[it] }
    val totalCount = rootRows.size + required.size
    val outstandingCount = totalCount - grantedCount

    @Composable
    fun PermissionRow(
        label: String,
        desc: String,
        actionText: String,
        state: OnboardingItemState,
        info: PermissionInfo? = null,
        onClick: () -> Unit,
    ) {
        if (miuix) {
            MiuixPermissionRow(label, desc, actionText, state, info, onClick)
        } else {
            OnboardingActionRowCard(label = label, desc = desc, actionText = actionText, state = state, onClick = onClick)
        }
    }

    @Composable
    fun RootRow(target: ManagerRootTarget) {
        val status = rootAccessSnapshot.status(target)
        val processing = isRootProcessing(processingKeys, target)
        val runtime = target == ManagerRootTarget.RUNTIME
        PermissionRow(
            label = stringResource(if (runtime) R.string.wizard_root_runtime_title else R.string.wizard_root_manager_title),
            desc = stringResource(
                when {
                    miuix && runtime -> R.string.wizard_root_runtime_summary_miuix
                    miuix -> R.string.wizard_root_manager_summary_miuix
                    runtime -> R.string.wizard_root_runtime_summary
                    else -> R.string.wizard_root_manager_summary
                },
            ),
            actionText = rootStatusText(status.state, processing),
            state = onboardingItemState(processing, status.isGranted),
        ) { if (!status.isGranted) onRequestRootAccess(target) }
    }

    @Composable
    fun SystemPermission(index: Int, info: PermissionInfo) {
        val granted = satisfied[index]
        val processing = grantingAll && !granted || info.permissionTitle in processingKeys
        val desc = if (miuix) {
            info.miuixSummary()
        } else if (granted && (info is UsageStatsPermissionInfo || info is AccessibilityPermissionInfo)) {
            info.permissionDescription + " " + stringResource(R.string.wizard_descr_foreground_covered)
        } else {
            info.permissionDescription
        }
        PermissionRow(
            label = info.permissionTitle,
            desc = desc,
            actionText = when {
                processing -> stringResource(R.string.wizard_status_processing)
                miuix && granted && permissionStates[index] != true -> stringResource(R.string.wizard_status_covered)
                granted -> stringResource(R.string.status_granted)
                else -> stringResource(R.string.status_pending)
            },
            state = onboardingItemState(processing, granted),
            info = info,
        ) { if (!granted) onRequestPermission(info) }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(if (miuix) 12.dp else 16.dp),
        verticalArrangement = Arrangement.spacedBy(if (miuix) 6.dp else 12.dp),
    ) {
        if (miuix) {
            item {
                Text(
                    text = stringResource(R.string.wizard_report_granted, grantedCount, totalCount),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
            item {
                DetailSectionCard(title = stringResource(R.string.wizard_title_root_permission)) {
                    rootRows.forEach { RootRow(it.target) }
                }
            }
        } else {
            item {
                OnboardingInfoCard(
                    title = stringResource(R.string.app_name),
                    summary = wizardIntroSummary(),
                )
            }
            item {
                // 计数与标题同行右侧，颜色跟随"已授权"同款主色；字号保持 Body 不变。
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        AppText(
                            text = stringResource(R.string.wizard_report_title),
                            role = AppTextRole.Title,
                        )
                        AppText(
                            text = stringResource(R.string.wizard_report_granted, grantedCount, totalCount),
                            role = AppTextRole.Body,
                            color = appColor(AppColorRole.Primary),
                        )
                    }
                    if (outstandingCount > 0) {
                        AppText(
                            text = stringResource(R.string.wizard_report_missing, outstandingCount),
                            role = AppTextRole.BodySmall,
                        )
                    }
                }
            }
            item {
                SectionHeading(title = stringResource(R.string.wizard_section_required))
            }
            rootRows.forEach { row -> item { RootRow(row.target) } }
        }
        if (grantLog.isNotEmpty()) {
            item {
                val lines = grantLog.map { entry ->
                    val resId = when {
                        entry.isRoot && entry.outcome == GrantOutcome.GRANTED -> R.string.wizard_root_permission_target_granted_toast
                        entry.isRoot && entry.outcome == GrantOutcome.UNAVAILABLE -> R.string.wizard_root_permission_target_unavailable_toast
                        entry.isRoot -> R.string.wizard_root_permission_target_denied_toast
                        entry.outcome == GrantOutcome.GRANTED -> R.string.wizard_log_granted
                        else -> R.string.wizard_log_denied
                    }
                    stringResource(resId, entry.title)
                }
                if (miuix) {
                    Card(Modifier.fillMaxWidth(), insideMargin = PaddingValues(16.dp)) {
                        Text(lines.joinToString("\n"), style = MiuixTheme.textStyles.body2)
                    }
                } else {
                    OnboardingLogCard(lines = lines)
                }
            }
        }
        if (miuix) {
            item {
                DetailSectionCard(title = stringResource(R.string.wizard_system_permissions)) {
                    permissionInfos.forEachIndexed { index, info -> SystemPermission(index, info) }
                }
            }
            item {
                Text(
                    text = wizardIntroSummary(),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
        } else {
            item { SectionHeading(title = stringResource(R.string.wizard_section_optional)) }
            itemsIndexed(permissionInfos) { index, info -> SystemPermission(index, info) }
        }
    }
}

@Composable
private fun rootStatusText(state: ManagerRootAccessState, processing: Boolean): String = when {
    processing -> stringResource(R.string.wizard_status_processing)
    state == ManagerRootAccessState.GRANTED -> stringResource(R.string.wizard_root_status_granted)
    state == ManagerRootAccessState.UNAVAILABLE -> stringResource(R.string.wizard_root_status_unavailable)
    else -> stringResource(R.string.wizard_root_status_not_granted)
}

private fun isRootProcessing(processingKeys: Set<String>, target: ManagerRootTarget): Boolean =
    "root_${target.name.lowercase()}" in processingKeys

private fun onboardingItemState(processing: Boolean, granted: Boolean): OnboardingItemState = when {
    processing -> OnboardingItemState.Pending
    granted -> OnboardingItemState.Granted
    else -> OnboardingItemState.Outstanding
}

private fun ManagerRootAccessState.toGrantOutcome(): GrantOutcome = when (this) {
    ManagerRootAccessState.GRANTED -> GrantOutcome.GRANTED
    ManagerRootAccessState.NOT_GRANTED -> GrantOutcome.DENIED
    ManagerRootAccessState.UNAVAILABLE -> GrantOutcome.UNAVAILABLE
}

private fun rootToastResId(state: ManagerRootAccessState): Int = when (state) {
    ManagerRootAccessState.GRANTED -> R.string.wizard_root_permission_target_granted_toast
    ManagerRootAccessState.NOT_GRANTED -> R.string.wizard_root_permission_target_denied_toast
    ManagerRootAccessState.UNAVAILABLE -> R.string.wizard_root_permission_target_unavailable_toast
}

private fun showToast(context: Context, message: String) {
    Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
}

internal fun getPermissionInfos(
    context: Context,
    liveUpdateSupported: Boolean = true,
): List<PermissionInfo> {
    val pages = mutableListOf<PermissionInfo>().apply {
        add(UsageStatsPermissionInfo(context))
        add(AccessibilityPermissionInfo(context))
        add(RequestIgnoreBatteryOptimizationsPermissionInfo(context))
        add(AlertWindowPermissionInfo(context))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            add(NotificationPermissionInfo(context))
        }
        if (liveUpdateSupported && supportsLiveUpdatePermission(Build.VERSION.SDK_INT_FULL)) {
            add(LiveUpdatePermissionInfo(context))
        }
    }
    return pages
}

internal fun supportsLiveUpdatePermission(sdkIntFull: Int): Boolean =
    sdkIntFull >= Build.VERSION_CODES_FULL.BAKLAVA_1

internal fun isPermissionRequirementSatisfied(
    index: Int,
    permissionInfos: List<PermissionInfo>,
    permissionStates: Map<Int, Boolean>
): Boolean {
    val info = permissionInfos[index]
    val groupKey = info.requirementGroupKey()
    return if (groupKey == null) {
        permissionStates[index] == true
    } else {
        permissionInfos.withIndex().any {
            it.value.requirementGroupKey() == groupKey &&
                permissionStates[it.index] == true
        }
    }
}
