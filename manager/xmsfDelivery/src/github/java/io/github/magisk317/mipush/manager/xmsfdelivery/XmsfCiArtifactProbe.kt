package io.github.magisk317.mipush.manager.xmsfdelivery

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Probes the GitLab CI artifacts staging area (ci-dist) for the runtime of one
 * XMSF variant published by the latest successful android:build pipeline.
 *
 * The artifacts raw endpoint exposes no per-file listing, so the version is
 * resolved from a plain-text sidecar (ci-dist/com.xiaomi.xmsf/version.txt)
 * staged in the
 * same job — the same pattern the manager's own OTA uses for
 * ci-dist/io.github.magisk317.mipush/version.txt. The manifest then goes through the exact same
 * [XmsfRuntimeManifest.validate] gate as the registry probe, so an
 * incompatible CI build is never offered.
 *
 * Artifacts expire (14 days), which is the intended lifecycle of a CI
 * artifact: an expired window simply fails here and the caller falls back to
 * the registry release track, so the UI never points at a vanished version.
 *
 * The base URLs are injectable so tests can point them at a MockWebServer,
 * mirroring [XmsfRuntimeLatestProbe].
 */
class XmsfCiArtifactProbe(
    private val flavor: XmsfRuntimeFlavor = XmsfRuntimeFlavor.Normal,
    private val versionSidecarUrl: String = sidecarUrlFor(flavor),
    private val manifestBaseUrl: String = payloadBaseUrlFor(flavor),
    private val announcementUrl: String = announcementUrlFor(),
    private val httpClient: OkHttpClient = XmsfDownloader.defaultHttpClient(),
) {

    /**
     * Newest CI-track runtime manifest for this host.
     *
     * @throws IllegalStateException when the sidecar or manifest is missing
     *   (expired artifacts, cold window), the version does not match, or the
     *   manifest is rejected by [XmsfRuntimeManifest.validate].
     */
    suspend fun fetchLatestCompatible(
        hostVersionCode: Long,
        targetManagerVersionCode: Long? = null,
    ): XmsfRuntimeManifest =
        withContext(Dispatchers.IO) {
            val versionName = downloadText(versionSidecarUrl).trim()
            check(versionName.isNotBlank()) { "ci artifacts version sidecar is blank" }
            val manifest = XmsfRuntimeManifest.parse(
                downloadText(
                    "$manifestBaseUrl/$versionName/${XmsfDownloader.MANIFEST_NAME}$CI_JOB_QUERY",
                ),
            )
            check(manifest.versionName == versionName) {
                "ci manifest version ${manifest.versionName} does not match sidecar $versionName"
            }
            val announcement = downloadText(announcementUrl).lineSequence()
                .mapNotNull { line -> line.substringBefore('=', "")
                    .takeIf { it.isNotBlank() }
                    ?.let { it to line.substringAfter('=', "") } }
                .toMap()
            check(announcement["runtime_version"] == versionName) {
                "ci runtime build was not Telegram-announced for $versionName"
            }
            check(announcement["manager_version"] == versionName) {
                "ci manager and runtime announcement versions do not match"
            }
            val announcedCommit = announcement["commit"].orEmpty()
            check(manifest.commit.isBlank() || announcedCommit.startsWith(manifest.commit.take(8))) {
                "ci runtime announcement commit does not match manifest"
            }
            manifest.validate(hostVersionCode, flavor, targetManagerVersionCode)?.let { reason ->
                error("ci runtime manifest rejected: $reason")
            }
            manifest
        }

    private fun downloadText(url: String): String {
        val request = Request.Builder().url(url).build()
        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                error("ci artifacts probe failed: HTTP ${response.code} for $url")
            }
            return response.body.string()
        }
    }

    companion object {
        /**
         * The branch-form artifacts raw endpoint resolves the ref to a
         * pipeline, so it refuses to answer without the job name: every URL
         * built under [payloadBaseUrlFor] must carry this query or GitLab
         * 404s. The generic registry needs none, which is why the downloader
         * takes the suffix as a parameter instead of baking it into the base
         * URL.
         */
        const val CI_JOB_QUERY = "?job=android:build"

        private const val CI_DIST_ROOT =
            "https://gitlab.com/magisk3171/MiPushFramework/-/jobs/artifacts"

        private const val CI_DIST_PREFIX = "$CI_DIST_ROOT/beta/raw/ci-dist"

        /**
         * Branch-form base URL for one variant's staged runtime payload. The
         * ref is the branch, so GitLab re-resolves it to the newest pipeline —
         * correct while probing the live sidecar, but wrong for downloading a
         * version staged by an older pipeline (it 404s). See [payloadBaseUrlFor].
         */
        fun sidecarUrlFor(flavor: XmsfRuntimeFlavor): String =
            "$CI_DIST_PREFIX/${flavor.ciDistRoot}/version.txt$CI_JOB_QUERY"

        /**
         * Base URL of one variant's staged runtime payload, keyed by the runtime
         * package name plus the variant
         * (com.xiaomi.xmsf[-<variant>]/<versionName>/...), the same two-level
         * shape the generic package registry uses, so the downloader only swaps
         * this URL and keeps its whole verification chain: manifest gate ->
         * sha256 sidecar -> same-signature check. Every request built from it
         * must append [CI_JOB_QUERY].
         */
        fun payloadBaseUrlFor(flavor: XmsfRuntimeFlavor): String =
            "$CI_DIST_PREFIX/${flavor.ciDistRoot}"

        /**
         * Commit-pinned base URL for downloading a specific staged version.
         *
         * The branch form in [payloadBaseUrlFor] always re-resolves to the newest
         * pipeline, so a target staged by an older pipeline 404s once a newer
         * build lands — the same failure mode ui-kit's GitLabCiArtifactSource
         * fixed by pinning fetches to a named job. GitLab also accepts a commit
         * sha as the artifacts ref; pinning to the commit that produced this
         * version serves the exact bytes regardless of later pipelines, using
         * the same path shape and verification chain as the branch form.
         *
         * [commit] is the short sha the staging job wrote into the runtime
         * manifest, which the probe already validates against the announcement.
         */
        fun payloadBaseUrlFor(flavor: XmsfRuntimeFlavor, commit: String): String =
            "$CI_DIST_ROOT/$commit/raw/ci-dist/${flavor.ciDistRoot}"

        fun announcementUrlFor(): String =
            "$CI_DIST_PREFIX/telegram-announcement.txt?job=telegram:ci"
    }
}
