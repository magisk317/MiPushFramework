package io.github.magisk317.mipush.feature.wizard.support

import android.content.Context
import io.github.magisk317.mipush.feature.wizard.getPermissionInfos
import io.github.magisk317.mipush.feature.wizard.isPermissionRequirementSatisfied
import io.github.magisk317.mipush.feature.wizard.permission.AlertWindowPermissionInfo
import io.github.magisk317.mipush.main.viewmodel.evaluatePermissionStatesNow
import io.github.magisk317.mipush.manager.application.ManagerPermissionGateway
import io.github.magisk317.mipush.manager.application.ManagerRootAccessState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Launch-time repair + gate for the onboarding report: silently fill unmet requirements
 * when runtime root is available, then decide whether the report is still needed.
 *
 * The gate reuses the report's own building blocks -- the same permission list, the same state
 * evaluation and [isPermissionRequirementSatisfied] -- so "7 / 7 已就绪" on the page and
 * "skip the report" here can never disagree. Two requirements are either/or groups
 * (usage stats vs accessibility, and the root subjects), and evaluating them item by item
 * used to report an outstanding requirement the page had already counted as satisfied.
 *
 * The root snapshot is queried live (`refresh = true`): the cached runtime state starts as
 * UNAVAILABLE in every cold process, so reading the cache made a fully granted device look
 * unmet and replayed the report on every upgrade. Only a definite
 * [ManagerRootAccessState.NOT_GRANTED] counts as unmet; UNAVAILABLE means the runtime bridge
 * has not answered yet, which is "cannot tell", not "missing".
 */
internal object WizardRequirementProbe {

    /**
     * Cold-start silent grant pass, equivalent to the report's "全部静默授权" button.
     *
     * Runs on every cold process before the launch-report gate, so an upgrade that leaves
     * one requirement behind (typically the Doze whitelist) is repaired instead of
     * parking the user on the wizard. Only a live runtime root grant unlocks it: every
     * silent path here is a root Binder write, so no system settings page is launched.
     * AlertWindow stays tap-only, exactly as RequestPermissionViewModel.grantAll does.
     * A failed write is swallowed -- the report remains the fallback and still shows the
     * unmet row.
     */
    suspend fun silentGrantUnmetWithRoot(
        context: Context,
        permissionGateway: ManagerPermissionGateway,
    ) {
        withContext(Dispatchers.IO) {
            val snapshot = permissionGateway.getRootAccessSnapshot(refresh = true)
            if (!snapshot.runtime.isGranted) return@withContext
            val liveUpdateSupported = try {
                permissionGateway.isLiveUpdatePermissionSupported()
            } catch (_: Exception) {
                false
            }
            val permissionInfos = getPermissionInfos(context, liveUpdateSupported)
            var states = evaluatePermissionStatesNow(permissionInfos, permissionGateway)
            for ((index, info) in permissionInfos.withIndex()) {
                if (info is AlertWindowPermissionInfo) continue
                if (isPermissionRequirementSatisfied(index, permissionInfos, states)) continue
                try {
                    info.permissionOperator.requestPermissionSilently(permissionGateway)
                } catch (_: Exception) {
                    // Never let one failed silent grant block the remaining ones or the launch gate.
                }
                states = evaluatePermissionStatesNow(permissionInfos, permissionGateway)
            }
        }
    }

    suspend fun hasOutstandingRequirement(
        context: Context,
        permissionGateway: ManagerPermissionGateway,
    ): Boolean {
        val snapshot = permissionGateway.getRootAccessSnapshot(refresh = true)
        if (snapshot.runtime.state == ManagerRootAccessState.NOT_GRANTED ||
            snapshot.manager.state == ManagerRootAccessState.NOT_GRANTED
        ) {
            return true
        }
        val liveUpdateSupported = try {
            permissionGateway.isLiveUpdatePermissionSupported()
        } catch (_: Exception) {
            false
        }
        val permissionInfos = getPermissionInfos(context, liveUpdateSupported)
        val permissionStates = evaluatePermissionStatesNow(permissionInfos, permissionGateway)
        for (index in permissionInfos.indices) {
            if (permissionInfos[index].isRequired &&
                !isPermissionRequirementSatisfied(index, permissionInfos, permissionStates)
            ) {
                return true
            }
        }
        return false
    }
}
