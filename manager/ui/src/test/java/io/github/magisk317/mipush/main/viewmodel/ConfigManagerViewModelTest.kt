package io.github.magisk317.mipush.main.viewmodel

import androidx.compose.ui.graphics.ImageBitmap
import androidx.datastore.preferences.core.emptyPreferences
import io.github.magisk317.mipush.data.PreferenceRepository
import io.github.magisk317.mipush.manager.application.ManagerConfigListSnapshot
import io.github.magisk317.mipush.manager.application.ManagerConfigSyncGateway
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ConfigManagerViewModelTest {
    private val main = UnconfinedTestDispatcher()
    private val sync = mockk<ManagerConfigSyncGateway>()
    private val icons = mockk<IconLibrarySource>()

    @BeforeEach
    fun setup() {
        Dispatchers.setMain(main)
        coEvery { sync.loadLocalSnapshot(null) } returns ManagerConfigListSnapshot()
    }

    @AfterEach
    fun cleanup() = Dispatchers.resetMain()

    @Test
    fun `empty local list waits for remote and pull retries a failed source`() {
        val remote = CompletableDeferred<ManagerConfigListSnapshot>()
        coEvery { sync.loadRemoteSnapshot(null) } coAnswers { remote.await() }
        val manager = viewModel()
        assertTrue(manager.uiState.value.isLoading)
        remote.completeExceptionally(IllegalStateException("HTTP 429"))
        assertFalse(manager.uiState.value.isLoading)
        assertEquals("HTTP 429", manager.uiState.value.remoteError)

        coEvery { sync.loadRemoteSnapshot(null) } returns ManagerConfigListSnapshot()
        manager.reloadConfigurations(showMessage = false)
        assertFalse(manager.uiState.value.isLoading)
        assertNull(manager.uiState.value.remoteError)
        assertNull(manager.uiState.value.message)
    }

    @Test
    fun `pull replaces the completed icon library from the first page and invalidates thumbnails`() {
        coEvery { sync.loadRemoteSnapshot(null) } returns ManagerConfigListSnapshot()
        val old = IconLibraryEntry("old.app")
        val updated = List(4) { IconLibraryEntry("new.app$it") }
        coEvery { icons.loadLibraryPage(0) } returnsMany listOf(
            IconLibraryPage(listOf(old), null),
            IconLibraryPage(listOf(updated.first()), 1),
        )
        for (offset in 1..updated.lastIndex) {
            coEvery { icons.loadLibraryPage(offset) } returns IconLibraryPage(listOf(updated[offset]), offset + 1)
        }
        coEvery { icons.loadLibraryPage(updated.size) } returns IconLibraryPage(emptyList(), null)
        coEvery { icons.loadIconBitmap(old.packageName) } returns null
        val manager = viewModel()
        manager.ensureIconLibraryLoaded()
        manager.requestIconBitmap(old.packageName)
        assertTrue(old.packageName in manager.uiState.value.iconBitmaps)
        manager.ensureIconLibraryLoaded(forceReload = true)
        assertEquals(updated, manager.uiState.value.iconLibraryItems)
        assertNull(manager.uiState.value.iconLibraryNextOffset)
        assertTrue(manager.uiState.value.iconBitmaps.isEmpty())
        assertFalse(manager.uiState.value.isIconLibraryLoading)
    }

    @Test
    fun `an old thumbnail completing after refresh cannot replace the current one`() {
        coEvery { sync.loadRemoteSnapshot(null) } returns ManagerConfigListSnapshot()
        val app = IconLibraryEntry("same.app")
        coEvery { icons.loadLibraryPage(0) } returns IconLibraryPage(listOf(app), null)
        val old = CompletableDeferred<ImageBitmap?>()
        coEvery { icons.loadIconBitmap(app.packageName) } coAnswers { old.await() }
        val manager = viewModel()
        manager.ensureIconLibraryLoaded()
        manager.requestIconBitmap(app.packageName)

        val latest = mockk<ImageBitmap>()
        coEvery { icons.loadIconBitmap(app.packageName) } returns latest
        manager.ensureIconLibraryLoaded(forceReload = true)
        manager.requestIconBitmap(app.packageName)
        old.complete(null)
        assertEquals(latest, manager.uiState.value.iconBitmaps[app.packageName])
    }

    @Test
    fun `a failed refresh keeps old icons and allows retry from page zero`() {
        coEvery { sync.loadRemoteSnapshot(null) } returns ManagerConfigListSnapshot()
        val old = listOf(IconLibraryEntry("old.app"))
        coEvery { icons.loadLibraryPage(0) } returns IconLibraryPage(old, null)
        val manager = viewModel()
        manager.ensureIconLibraryLoaded()

        coEvery { icons.loadLibraryPage(0) } returns IconLibraryPage(emptyList(), 0, "offline", failed = true)
        manager.ensureIconLibraryLoaded(forceReload = true)
        main.scheduler.advanceUntilIdle()
        assertEquals(old, manager.uiState.value.iconLibraryItems)
        assertEquals("offline", manager.uiState.value.iconLibraryError)
        assertFalse(manager.uiState.value.isIconLibraryLoading)

        val updated = listOf(IconLibraryEntry("new.app"))
        coEvery { icons.loadLibraryPage(0) } returns IconLibraryPage(updated, null)
        manager.ensureIconLibraryLoaded()
        assertEquals(updated, manager.uiState.value.iconLibraryItems)
        assertNull(manager.uiState.value.iconLibraryError)
    }

    @Test
    fun `a successful empty icon catalog is treated as loaded`() {
        coEvery { sync.loadRemoteSnapshot(null) } returns ManagerConfigListSnapshot()
        coEvery { icons.loadLibraryPage(0) } returns IconLibraryPage(
            entries = emptyList(),
            nextOffset = null,
            diagnostic = "ok entries=0",
        )
        val manager = viewModel()

        manager.ensureIconLibraryLoaded()

        assertTrue(manager.uiState.value.iconLibraryItems.isEmpty())
        assertNull(manager.uiState.value.iconLibraryNextOffset)
        assertNull(manager.uiState.value.iconLibraryError)
        assertFalse(manager.uiState.value.isIconLibraryLoading)
        coVerify(exactly = 1) { icons.loadLibraryPage(0) }
    }

    @Test
    fun `pull during initial icon loading waits for the same request`() {
        coEvery { sync.loadRemoteSnapshot(null) } returns ManagerConfigListSnapshot()
        val page = CompletableDeferred<IconLibraryPage>()
        coEvery { icons.loadLibraryPage(0) } coAnswers { page.await() }
        val manager = viewModel()
        manager.ensureIconLibraryLoaded()
        val refresh = manager.ensureIconLibraryLoaded(forceReload = true)
        assertTrue(refresh.isActive)
        page.complete(IconLibraryPage(listOf(IconLibraryEntry("test.app")), null))
        assertTrue(refresh.isCompleted)
        assertFalse(manager.uiState.value.isIconLibraryLoading)
        coVerify(exactly = 1) { icons.loadLibraryPage(0) }
    }

    private fun viewModel() = ConfigManagerViewModel(
        preferenceRepository = PreferenceRepository(mockk {
            every { data } returns flowOf(emptyPreferences())
        }),
        syncGateway = sync,
        configGateway = mockk(relaxUnitFun = true),
        context = mockk(),
        configurationCatalogSource = mockk(),
        iconResourcesUpdateRequester = mockk(),
        iconLibrarySource = icons,
    )
}
