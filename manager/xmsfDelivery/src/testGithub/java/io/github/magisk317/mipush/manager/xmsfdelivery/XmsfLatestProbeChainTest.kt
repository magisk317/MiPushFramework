package io.github.magisk317.mipush.manager.xmsfdelivery

import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class XmsfLatestProbeChainTest {

    @Test
    fun `ci artifacts answer wins and is flagged`() = runBlocking {
        val expected = manifest("1.1.1-20261022_025631")
        val result = XmsfLatestProbeChain(
            ciArtifacts = { _, _ -> expected },
            registry = { _, _ -> error("registry must not be queried when CI answers") },
        ).fetchLatestCompatible(HOST_VERSION_CODE)

        assertEquals(expected.versionName, result.manifest.versionName)
        assertTrue(result.fromCiArtifacts)
    }

    @Test
    fun `ci failure falls back to the registry`() = runBlocking {
        val result = XmsfLatestProbeChain(
            ciArtifacts = { _, _ -> error("ci artifacts probe failed: HTTP 404") },
            registry = { _, _ -> manifest("1.1.0") },
        ).fetchLatestCompatible(HOST_VERSION_CODE)

        assertEquals("1.1.0", result.manifest.versionName)
        assertFalse(result.fromCiArtifacts)
    }

    @Test
    fun `both tracks failing propagates the registry error`() = runBlocking {
        val error = assertThrows(IllegalStateException::class.java) {
            runBlocking {
                XmsfLatestProbeChain(
                    ciArtifacts = { _, _ -> error("ci artifacts probe failed: HTTP 404") },
                    registry = { _, _ -> error("registry lists no xmsf-runtime packages") },
                ).fetchLatestCompatible(HOST_VERSION_CODE)
            }
        }

        assertTrue(error.message!!.contains("registry lists no"), error.message!!)
    }

    @Test
    fun `absent ci probe goes straight to the registry`() = runBlocking {
        val result = XmsfLatestProbeChain(
            ciArtifacts = null,
            registry = { _, _ -> manifest("1.1.0") },
        ).fetchLatestCompatible(HOST_VERSION_CODE)

        assertEquals("1.1.0", result.manifest.versionName)
        assertFalse(result.fromCiArtifacts)
    }

    private fun manifest(versionName: String) = XmsfRuntimeManifest(
        schema = XmsfRuntimeManifest.SCHEMA,
        variant = XmsfRuntimeManifest.VARIANT,
        versionName = versionName,
        versionCode = 1003003000L,
        minManagerVersionCode = 0L,
        sha256 = "0".repeat(64),
    )

    private companion object {
        const val HOST_VERSION_CODE = 1003003000L
    }
}
