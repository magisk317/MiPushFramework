@file:OptIn(org.koin.core.annotation.KoinExperimentalAPI::class)

package io.github.magisk317.mipush.manager.di

import android.app.Application
import android.content.Context
import io.github.magisk317.mipush.data.PreferenceRepository
import io.github.magisk317.mipush.manager.application.ManagerApplicationGateway
import io.github.magisk317.mipush.manager.application.ManagerConfigGateway
import io.github.magisk317.mipush.manager.application.ManagerConfigSyncGateway
import io.github.magisk317.mipush.manager.application.ManagerEventGateway
import io.github.magisk317.mipush.manager.application.ManagerLogGateway
import io.github.magisk317.mipush.manager.application.ManagerPermissionGateway
import io.github.magisk317.mipush.manager.application.ManagerRuntimeActions
import io.github.magisk317.mipush.manager.root.ManagerRootAccess
import io.github.magisk317.uikit.update.AppUpdateChecker
import io.github.magisk317.uikit.update.AppUpdateDownloader
import io.github.magisk317.uikit.update.UpdateSource
import io.github.magisk317.mipush.feature.main.subpage.VersionUpdateChecker
import io.github.magisk317.mipush.feature.main.subpage.VersionUpdateController
import kotlinx.coroutines.CoroutineScope
import kotlin.Function0
import org.junit.jupiter.api.Test
import org.koin.test.verify.ParameterTypeInjection
import org.koin.test.verify.verify

class ManagerKoinModuleCheckTest {
    @Test
    fun `manager module declares every definition dependency`() {
        managerKoinModule.verify(
            extraTypes = listOf(
                ManagerRuntimeActions::class,
                ManagerLogGateway::class,
                ManagerEventGateway::class,
                ManagerPermissionGateway::class,
                ManagerConfigGateway::class,
                ManagerConfigSyncGateway::class,
                ManagerApplicationGateway::class,
                Context::class,
                Application::class,
                CoroutineScope::class,
                PreferenceRepository::class,
                ManagerRootAccess::class,
                AppUpdateDownloader::class,
                UpdateSource::class,
                VersionUpdateChecker::class, VersionUpdateController::class, Function0::class,
            ),
            injections = listOf(
                ParameterTypeInjection(AppUpdateChecker::class, listOf(List::class)),
            ),
        )
    }
}
