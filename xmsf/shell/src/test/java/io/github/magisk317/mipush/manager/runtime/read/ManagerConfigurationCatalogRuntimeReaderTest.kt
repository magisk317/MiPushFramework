package io.github.magisk317.mipush.manager.runtime.read

import io.github.magisk317.mipush.configuration.ConfigCatalogService
import io.github.magisk317.mipush.configuration.ConfigSyncStateStore
import io.github.magisk317.mipush.utils.ConfigRemoteSource
import io.mockk.coEvery
import io.mockk.mockk
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class ManagerConfigurationCatalogRuntimeReaderTest {
    @Test
    fun `missing cache and failed fetch remains a failed read`() {
        val source = ConfigRemoteSource(repository = "github:example/configs", branch = "main")
        val catalogService = object : ConfigCatalogService(mockk(relaxed = true)) {
            override suspend fun getRemoteSource() = source
            override suspend fun fetchCatalog(source: ConfigRemoteSource): io.github.magisk317.mipush.core.configuration.RemoteConfigCatalog = throw IOException("offline")
        }
        val syncStateStore = object : ConfigSyncStateStore(mockk(relaxed = true)) {
            override suspend fun getCachedCatalog(remoteSource: ConfigRemoteSource) = null
        }

        assertThrows(IOException::class.java) {
            runBlocking {
                ManagerConfigurationCatalogRuntimeReader(catalogService, syncStateStore).readCatalog()
            }
        }
    }
}
