package io.github.magisk317.mipush.compat

import android.content.Context
import io.github.magisk317.mipush.push.bridge.PushShellBridgeHolder
import io.github.magisk317.mipush.push.bridge.PushShellBridge
import io.github.magisk317.mipush.push.pipeline.MiPushRuntimeBridge
import io.github.magisk317.mipush.service.RegistrationDataStoreHolder
import io.github.magisk317.mipush.runtime.store.kmp.RegisteredAppRegisteredType
import io.github.magisk317.mipush.runtime.store.kmp.RuntimeRegisteredApplicationRow
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import io.mockk.verify
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test

class RegistrationRevocationBehaviorTest {
    @AfterEach
    fun tearDown() {
        PushShellBridgeHolder.resetForTests()
        RegistrationDataStoreHolder.resetForTests()
        unmockkAll()
    }

    @Test
    fun `late server confirmation cannot replace a manually denied row with stale allowed state`() {
        val store = fakeStore(row(type = 3, blocked = true))
        RegistrationDataStoreHolder.current = store
        val old = row(type = 2, blocked = false)


        assertFalse(RegistrationStateStore.updateIfChanged(old, RegisteredAppRegisteredType.Registered, RegistrationStateStore.Source.SERVER_RESULT))


    }

    @Test
    fun `late local probe cannot mark ASK row registered`() {
        RegistrationDataStoreHolder.current = fakeStore(row(type = 0, blocked = false))
        val current = row(type = 0, blocked = false)

        assertFalse(RegistrationStateStore.updateIfChanged(current, RegisteredAppRegisteredType.Registered, RegistrationStateStore.Source.LOCAL_PROBE))


    }

    @Test
    fun `late registration secrets are not restored for denied or asking packages`() {
        RegistrationDataStoreHolder.current = fakeStore(row(0, false))
        val bridge = mockk<PushShellBridge>(relaxed = true)
        PushShellBridgeHolder.install(bridge)
        val context = mockk<Context>()
        for (policy in listOf(0, 3)) {
            RegistrationDataStoreHolder.current = fakeStore(row(policy, policy == 3))
            MiPushRuntimeBridge.persistConfirmedRegistrationState(
                context,
                "app.pkg",
                MiPushRuntimeBridge.ConfirmedRegistrationTransition(RegisteredAppRegisteredType.Registered, "app-id", "secret"),
            )
        }
        verify(exactly = 0) { bridge.rememberRegisteredPackage(any(), any(), any()) }
        verify(exactly = 0) { bridge.setRegSec(any(), any(), any()) }
    }

    private fun fakeStore(current: RuntimeRegisteredApplicationRow) = object : io.github.magisk317.mipush.service.RegistrationDataStore {
        var row = current
        override fun currentUserId() = 0
        override fun getRegisteredApplication(packageName: String, userId: Int) = row
        override fun registerApplication(packageName: String, userId: Int) = row
        override fun setRegistrationPolicy(packageName: String, type: Int, userId: Int, clearPending: Boolean) = true
        override fun getPendingRegistration(packageName: String, userId: Int) = null
        override fun savePendingRegistration(request: io.github.magisk317.mipush.runtime.store.kmp.RuntimePendingRegistrationRow) = Unit
        override fun clearPendingRegistration(packageName: String, userId: Int) = 0
        override fun update(application: RuntimeRegisteredApplicationRow): Long { row = application; return 1L }
    }

    private fun row(type: Int, blocked: Boolean) = RuntimeRegisteredApplicationRow(
        id = 1L,
        packageName = "app.pkg",
        userId = 0,
        type = type,
        blocked = blocked,
        notificationOnRegister = false,
        registeredType = RegisteredAppRegisteredType.Unregistered,
        appName = "App",
    )
}
