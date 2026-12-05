package io.github.magisk317.mipush.compat

import android.content.Context
import android.content.SharedPreferences
import io.github.magisk317.mipush.push.bridge.DefaultPushShellBridge
import io.github.magisk317.mipush.service.RegistrationDataStore
import io.github.magisk317.mipush.service.RegistrationDataStoreHolder
import io.mockk.every
import io.mockk.mockk
import io.mockk.unmockkAll
import io.mockk.verify
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test

class AppAbsentSubmissionBehaviorTest {
    @AfterEach
    fun tearDown() {
        RegistrationDataStoreHolder.resetForTests()
        unmockkAll()
    }

    @Test
    fun `failed durable submission is not reported as accepted or sent`() {
        val context = mockk<Context>()
        val prefs = mockk<SharedPreferences>()
        val editor = mockk<SharedPreferences.Editor>()
        every { context.getSharedPreferences("pref_pending_app_absent", 0) } returns prefs
        every { prefs.edit() } returns editor
        every { editor.putString("app.pkg", "app-id") } returns editor
        every { editor.commit() } returns false
        assertFalse(DefaultPushShellBridge.reportAppAbsent(context, "app.pkg", "app-id", "test"))

        verify(exactly = 1) { editor.commit() }
    }

    @Test
    fun `pending offline revocation prevents force register from passing the fence`() {
        val context = mockk<Context>()
        val prefs = mockk<SharedPreferences>()
        every { context.getSharedPreferences("pref_pending_app_absent", 0) } returns prefs
        every { context.getSharedPreferences("pref_pending_registration_revocation", 0) } returns mockk(relaxed = true)
        RegistrationDataStoreHolder.current = object : RegistrationDataStore {
            override fun currentUserId() = 0
            override fun getRegisteredApplication(packageName: String, userId: Int) = null
            override fun registerApplication(packageName: String, userId: Int) = error("unused")
            override fun setRegistrationPolicy(packageName: String, type: Int, userId: Int, clearPending: Boolean) = true
            override fun getPendingRegistration(packageName: String, userId: Int) = null
            override fun savePendingRegistration(request: io.github.magisk317.mipush.runtime.store.kmp.RuntimePendingRegistrationRow) = Unit
            override fun clearPendingRegistration(packageName: String, userId: Int) = 0
            override fun update(application: io.github.magisk317.mipush.runtime.store.kmp.RuntimeRegisteredApplicationRow) = 1L
        }
        every { prefs.contains("app.pkg") } returns true

        assertFalse(DefaultPushShellBridge.flushAppAbsentBeforeRegister(context, "app.pkg"))

        verify(exactly = 0) { prefs.edit() }
    }
}
