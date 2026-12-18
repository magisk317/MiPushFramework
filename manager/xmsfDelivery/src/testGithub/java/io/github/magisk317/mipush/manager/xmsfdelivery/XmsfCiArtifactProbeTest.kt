package io.github.magisk317.mipush.manager.xmsfdelivery

import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

class XmsfCiArtifactProbeTest {

    private lateinit var server: MockWebServer

    @BeforeEach
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @AfterEach
    fun tearDown() {
        server.close()
    }

    @Test
    fun `commit-pinned payload base uses the commit as artifact ref`() {
        val branchBase = XmsfCiArtifactProbe.payloadBaseUrlFor(XmsfRuntimeFlavor.Normal)
        val pinnedBase = XmsfCiArtifactProbe.payloadBaseUrlFor(XmsfRuntimeFlavor.Normal, "e1c6301c")

        assertTrue(branchBase.contains("/artifacts/beta/raw/ci-dist/"), branchBase)
        assertTrue(pinnedBase.contains("/artifacts/e1c6301c/raw/ci-dist/"), pinnedBase)
        // Only the ref changes; the ci-dist path under it stays identical.
        assertEquals(branchBase.substringAfter("/raw/"), pinnedBase.substringAfter("/raw/"))
    }

    @Test
    fun `sidecar version with a compatible manifest resolves`() = runBlocking {
        enqueueSidecar("1.1.1-20261022_025631")
        enqueueManifest("1.1.1-20261022_025631")
        enqueueAnnouncement("1.1.1-20261022_025631")

        val manifest = probe().fetchLatestCompatible(HOST_VERSION_CODE)

        assertEquals("1.1.1-20261022_025631", manifest.versionName)
        assertTrue(manifest.validate(HOST_VERSION_CODE) == null)
    }

    @Test
    fun `manifest version that disagrees with the sidecar fails loudly`() = runBlocking {
        enqueueSidecar("1.1.1-20261022_025631")
        enqueueManifest("1.1.1-20261022_025999")

        val error = assertThrows(IllegalStateException::class.java) {
            runBlocking { probe().fetchLatestCompatible(HOST_VERSION_CODE) }
        }

        assertTrue(error.message!!.contains("does not match sidecar"), error.message!!)
    }

    @Test
    fun `incompatible manifest is rejected, not offered`() = runBlocking {
        enqueueSidecar("1.1.1-20261022_025631")
        enqueueManifest("1.1.1-20261022_025631", minManagerVersionCode = HOST_VERSION_CODE + 1)
        enqueueAnnouncement("1.1.1-20261022_025631")

        val error = assertThrows(IllegalStateException::class.java) {
            runBlocking { probe().fetchLatestCompatible(HOST_VERSION_CODE) }
        }

        assertTrue(error.message!!.contains("rejected"), error.message!!)
    }

    @Test
    fun `expired artifacts fail loudly on the sidecar`() = runBlocking {
        server.enqueue(MockResponse.Builder().code(404).build())

        val error = assertThrows(IllegalStateException::class.java) {
            runBlocking { probe().fetchLatestCompatible(HOST_VERSION_CODE) }
        }

        assertTrue(error.message!!.contains("ci artifacts probe failed"), error.message!!)
    }

    @Test
    fun `missing manifest behind a live sidecar fails loudly`() = runBlocking {
        enqueueSidecar("1.1.1-20261022_025631")
        server.enqueue(MockResponse.Builder().code(404).build())

        val error = assertThrows(IllegalStateException::class.java) {
            runBlocking { probe().fetchLatestCompatible(HOST_VERSION_CODE) }
        }

        assertTrue(error.message!!.contains("ci artifacts probe failed"), error.message!!)
    }

    @Test
    fun `blank sidecar fails loudly`() = runBlocking {
        server.enqueue(MockResponse.Builder().code(200).body("  \n").build())

        val error = assertThrows(IllegalStateException::class.java) {
            runBlocking { probe().fetchLatestCompatible(HOST_VERSION_CODE) }
        }

        assertTrue(error.message!!.contains("sidecar is blank"), error.message!!)
    }

    @Test
    fun `manifest request carries the mandatory ci job query`() = runBlocking {
        enqueueSidecar("1.1.1-20261022_025631")
        enqueueManifest("1.1.1-20261022_025631")
        enqueueAnnouncement("1.1.1-20261022_025631")

        probe().fetchLatestCompatible(HOST_VERSION_CODE)

        // The branch-form artifacts raw endpoint 404s without ?job=<job>: the
        // sidecar URL carries the query inline, so the manifest URL built from
        // the bare base must append it too.
        server.takeRequest()
        val manifestRequest = server.takeRequest()
        assertEquals("android:build", manifestRequest.url.queryParameter("job"))
    }

    @Test
    fun `runtime CI artifact is rejected when no announcement marker exists`() = runBlocking {
        enqueueSidecar(VERSION)
        enqueueManifest(VERSION)
        server.enqueue(MockResponse.Builder().code(404).build())

        val error = assertThrows(IllegalStateException::class.java) {
            runBlocking { probe().fetchLatestCompatible(HOST_VERSION_CODE) }
        }

        assertTrue(error.message!!.contains("ci artifacts probe failed"), error.message!!)
    }

    @Test
    fun `runtime CI artifact must match both announced variants`() = runBlocking {
        enqueueSidecar(VERSION)
        enqueueManifest(VERSION)
        enqueueAnnouncement(VERSION, runtimeVersion = "1.1.2-20261022_025631")

        val error = assertThrows(IllegalStateException::class.java) {
            runBlocking { probe().fetchLatestCompatible(HOST_VERSION_CODE) }
        }

        assertTrue(error.message!!.contains("not Telegram-announced"), error.message!!)
    }

    private fun probe(flavor: XmsfRuntimeFlavor = XmsfRuntimeFlavor.Normal) = XmsfCiArtifactProbe(
        flavor = flavor,
        versionSidecarUrl = server.url("/ci-dist/${flavor.ciDistRoot}/version.txt").toString(),
        manifestBaseUrl = server.url("/ci-dist/${flavor.ciDistRoot}").toString(),
        announcementUrl = server.url("/ci-dist/telegram-announcement.txt").toString(),
        httpClient = OkHttpClient(),
    )

    private fun enqueueSidecar(version: String) {
        server.enqueue(MockResponse.Builder().code(200).body(version).build())
    }

    private fun enqueueAnnouncement(version: String, runtimeVersion: String = version) {
        server.enqueue(
            MockResponse.Builder().code(200).body(
                "pipeline_id=1\ncommit=7865a560\nmanager_version=$version\nruntime_version=$runtimeVersion\n",
            ).build(),
        )
    }

    @Test
    fun `staged payload of another variant is refused`() = runBlocking {
        // The staging script writes one channel root per variant; a normal APK
        // landing in the vc105 root is caught by the variant's own version code.
        enqueueSidecar("1.1.1-20261022_025631")
        enqueueManifest("1.1.1-20261022_025631", versionCode = XmsfRuntimeFlavor.Normal.versionCode)
        enqueueAnnouncement("1.1.1-20261022_025631")

        val error = assertThrows(IllegalStateException::class.java) {
            runBlocking { probe(XmsfRuntimeFlavor.Vc105).fetchLatestCompatible(HOST_VERSION_CODE) }
        }

        assertTrue(error.message!!.contains("rejected"), error.message!!)
        assertTrue(error.message!!.contains("not the vc105 variant"), error.message!!)
    }

    private fun enqueueManifest(
        version: String,
        minManagerVersionCode: Long = 0L,
        versionCode: Long = 1003003000,
    ) {
        server.enqueue(
            MockResponse.Builder().code(200).body(
                """
                {
                  "schema": ${XmsfRuntimeManifest.SCHEMA},
                  "variant": "${XmsfRuntimeManifest.VARIANT}",
                  "versionName": "$version",
                  "versionCode": $versionCode,
                  "minManagerVersionCode": $minManagerVersionCode,
                  "sha256": "${"0".repeat(64)}"
                }
                """.trimIndent(),
            ).build(),
        )
    }

    private companion object {
        const val VERSION = "1.1.1-20261022_025631"
        const val HOST_VERSION_CODE = 1003003000L
    }
}
