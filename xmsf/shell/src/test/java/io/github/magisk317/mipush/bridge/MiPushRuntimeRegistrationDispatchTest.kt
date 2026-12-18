package io.github.magisk317.mipush.bridge

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import io.github.magisk317.mipush.runtime.android.AndroidPushRuntime
import io.github.magisk317.mipush.service.RegistrationDataStore
import io.github.magisk317.mipush.runtime.store.kmp.RuntimePendingRegistrationRow
import io.github.magisk317.mipush.runtime.store.kmp.RuntimeRegisteredApplicationRow
import io.github.magisk317.mipush.runtime.android.PushRuntimeRegistrationTaskStore
import io.mockk.*
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

class MiPushRuntimeRegistrationDispatchTest {
    private val context = mockk<Context>()
    private val store = object : RegistrationDataStore {
        override fun currentUserId() = 0
        override fun getRegisteredApplication(packageName: String, userId: Int) = null
        override fun registerApplication(packageName: String, userId: Int) = error("unused")
        override fun setRegistrationPolicy(packageName: String, type: Int, userId: Int, clearPending: Boolean) = true
        override fun getPendingRegistration(packageName: String, userId: Int) = null
        override fun savePendingRegistration(request: RuntimePendingRegistrationRow) = Unit
        override fun clearPendingRegistration(packageName: String, userId: Int) = 0
        override fun update(application: RuntimeRegisteredApplicationRow) = 1L
    }
    private val adapter = MiPushRuntimeRegistrationExecutionAdapter(context, mockk(relaxed = true), store)

    @BeforeEach
    fun setUp() {
        AndroidPushRuntime.clearStateForTests()
        PushRuntimeRegistrationTaskStore.clearForTests()
        PushRuntimeRegistrationTaskStore.cache("test.app", Intent("register"), "test", androidUserId = 0)
    }

    @AfterEach
    fun tearDown() {
        PushRuntimeRegistrationTaskStore.clearForTests()
        AndroidPushRuntime.clearStateForTests()

    }

    @Test
    fun `missing service component keeps the queued request for retry`() {
        every { context.startService(any()) } returns null

        adapter.dispatchRegistrationTasks("missing-component", null)

        assertEquals(1, PushRuntimeRegistrationTaskStore.pendingCount(androidUserId = 0))
        every { context.startService(any()) } returns mockk<ComponentName>()
        adapter.dispatchRegistrationTasks("retry", null)
        assertEquals(0, PushRuntimeRegistrationTaskStore.pendingCount(androidUserId = 0))
    }

    @Test
    fun `service launch exception keeps the queued request for retry`() {
        every { context.startService(any()) } throws IllegalStateException("service unavailable")

        adapter.dispatchRegistrationTasks("exception", null)

        assertEquals(1, PushRuntimeRegistrationTaskStore.pendingCount(androidUserId = 0))
    }
}
