package io.github.magisk317.mipush.feature.main.subpage

import android.content.Context
import io.github.magisk317.mipush.manager.xmsfdelivery.HandoffTerminal
import io.github.magisk317.mipush.manager.xmsfdelivery.XmsfDelivery
import io.github.magisk317.mipush.manager.xmsfdelivery.XmsfInstallResult
import io.github.magisk317.mipush.manager.xmsfdelivery.XmsfLatestCheck
import io.github.magisk317.mipush.manager.xmsfdelivery.XmsfRuntimeManifest
import io.github.magisk317.mipush.manager.xmsfdelivery.XmsfStatus
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.github.magisk317.uikit.update.AppUpdateController
import io.github.magisk317.uikit.update.UpdateCheckResult
import io.github.magisk317.uikit.update.UpdateManifest
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class VersionUpdateCoordinatorTest {


    @Test
    fun `both targets available install the runtime first and then open the manager dialog`() =
        runBlocking {
            val order = mutableListOf<String>()
            val delivery = FakeXmsfDelivery(
                latest = XmsfLatestCheck.Available(runtimeManifest("1.0.10")),
                onEnsureInstalled = { target, _ ->
                    order += "runtime:$target"
                    XmsfInstallResult.Installed()
                },
            )
            val controller = mockk<VersionUpdateController>(relaxed = true)
            val coordinator = coordinator(
                manager = UpdateCheckResult.Available(managerManifest("2.0.0"), 1900, "1.0.9", force = false),
                controller = controller,
                delivery = delivery,
            )

            coordinator.checkAndUpdate()

            assertEquals(listOf("runtime:1.0.10"), order)
            assertTrue(coordinator.runtimeHint.value is VersionRowHint.UpToDate)
            assertTrue(coordinator.managerHint.value is VersionRowHint.Available)
            verify { controller.check(userInitiated = true) }
        }

    @Test
    fun `paired check exposes one transaction and start adopts the checked manager`() = runBlocking {
        val controller = mockk<VersionUpdateController>(relaxed = true)
        val journal = InMemoryPairedOtaJournal()
        val coordinator = coordinator(
            manager = UpdateCheckResult.Available(managerManifest("2.0.0"), 1900, "1.0.9", force = true),
            controller = controller,
            delivery = FakeXmsfDelivery(latest = XmsfLatestCheck.Available(runtimeManifest("1.0.10"))),
            journal = journal,
        )

        coordinator.checkAndShowPaired()
        coordinator.startPairedUpdate()

        assertTrue(coordinator.pairedVisible.value)
        assertTrue(coordinator.pairedStarted.value)
        assertEquals("2.0.0", journal.read()?.managerVersionName)
        verify { controller.adoptAvailable(any()) }
        verify { controller.download() }
    }

    @Test
    fun `pending pair resumes runtime after manager restart and allows runtime retry`() = runBlocking {
        val journal = InMemoryPairedOtaJournal().apply {
            begin(2000L, "2.0.0", "1.0.10")
        }
        var installAttempt = 0
        val delivery = FakeXmsfDelivery(
            latest = XmsfLatestCheck.Available(runtimeManifest("1.0.10")),
            onEnsureInstalled = { _, _ ->
                installAttempt++
                if (installAttempt == 1) {
                    XmsfInstallResult.Failed("temporary download failure")
                } else {
                    XmsfInstallResult.Installed()
                }
            },
        )
        val coordinator = coordinator(
            manager = UpdateCheckResult.UpToDate,
            controller = mockk<VersionUpdateController>(relaxed = true),
            delivery = delivery,
            journal = journal,
            installedVersionCode = 2000,
        )

        coordinator.checkOnStartup()

        assertEquals(VersionRowHint.Failed("temporary download failure"), coordinator.runtimeHint.value)
        assertTrue(coordinator.canRetryPairedRuntime)
        assertEquals(listOf("1.0.10"), delivery.installCalls)

        coordinator.retryRuntime()

        assertEquals(null, journal.read())
        assertEquals(listOf("1.0.10", "1.0.10"), delivery.installCalls)
        assertEquals(VersionRowHint.Installed, coordinator.runtimeHint.value)
    }

    @Test
    fun `pending pair is retired when a fresh probe finds the runtime up to date`() = runBlocking {
        val journal = InMemoryPairedOtaJournal().apply {
            begin(2000L, "2.0.0", "1.0.9")
        }
        val delivery = FakeXmsfDelivery(latest = XmsfLatestCheck.UpToDate)
        val coordinator = coordinator(
            manager = UpdateCheckResult.UpToDate,
            controller = mockk<VersionUpdateController>(relaxed = true),
            delivery = delivery,
            journal = journal,
            installedVersionCode = 2000,
        )

        coordinator.checkOnStartup()

        assertEquals(null, journal.read())
        assertEquals(emptyList<String>(), delivery.installCalls)
        assertEquals(VersionRowHint.UpToDate, coordinator.runtimeHint.value)
    }

    @Test
    fun `only the runtime available installs it and leaves the manager dialog alone`() = runBlocking {
        val controller = mockk<VersionUpdateController>(relaxed = true)
        val coordinator = coordinator(
            manager = UpdateCheckResult.UpToDate,
            controller = controller,
            delivery = FakeXmsfDelivery(latest = XmsfLatestCheck.Available(runtimeManifest("1.0.10"))),
        )

        coordinator.checkAndUpdate()

        assertTrue(coordinator.runtimeHint.value is VersionRowHint.UpToDate)
        assertTrue(coordinator.managerHint.value is VersionRowHint.UpToDate)
        verify(exactly = 0) { controller.check(any()) }
    }

    @Test
    fun `only the manager available skips the runtime install and opens the dialog`() = runBlocking {
        val controller = mockk<VersionUpdateController>(relaxed = true)
        val delivery = FakeXmsfDelivery(latest = XmsfLatestCheck.UpToDate)
        val coordinator = coordinator(
            manager = UpdateCheckResult.Available(managerManifest("2.0.0"), 1900, "1.0.9", force = false),
            controller = controller,
            delivery = delivery,
        )

        coordinator.checkAndUpdate()

        assertEquals(emptyList<String>(), delivery.installCalls)
        assertTrue(coordinator.managerHint.value is VersionRowHint.Available)
        verify { controller.check(userInitiated = true) }
    }

    @Test
    fun `nothing available installs nothing and reports both rows up to date`() = runBlocking {
        val controller = mockk<VersionUpdateController>(relaxed = true)
        val coordinator = coordinator(
            manager = UpdateCheckResult.UpToDate,
            controller = controller,
            delivery = FakeXmsfDelivery(latest = XmsfLatestCheck.UpToDate),
        )

        coordinator.checkAndUpdate()

        assertTrue(coordinator.managerHint.value is VersionRowHint.UpToDate)
        assertTrue(coordinator.runtimeHint.value is VersionRowHint.UpToDate)
        verify(exactly = 0) { controller.check(any()) }
    }

    @Test
    fun `runtime install failure blocks the manager update`() = runBlocking {
        val controller = mockk<VersionUpdateController>(relaxed = true)
        val coordinator = coordinator(
            manager = UpdateCheckResult.Available(managerManifest("2.0.0"), 1900, "1.0.9", force = false),
            controller = controller,
            delivery = FakeXmsfDelivery(
                latest = XmsfLatestCheck.Available(runtimeManifest("1.0.10")),
                result = XmsfInstallResult.Failed("runtime checksum mismatch"),
            ),
        )

        coordinator.checkAndUpdate()

        assertEquals(
            VersionRowHint.Failed("runtime checksum mismatch"),
            coordinator.runtimeHint.value,
        )
        verify(exactly = 0) { controller.check(any()) }
    }

    @Test
    fun `manager check failure reports the row and skips the dialog`() = runBlocking {
        val controller = mockk<VersionUpdateController>(relaxed = true)
        val coordinator = coordinator(
            manager = UpdateCheckResult.Failed("no source reachable"),
            controller = controller,
            delivery = FakeXmsfDelivery(latest = XmsfLatestCheck.UpToDate),
        )

        coordinator.checkAndUpdate()

        assertEquals(VersionRowHint.Failed("no source reachable"), coordinator.managerHint.value)
        verify(exactly = 0) { controller.check(any()) }
    }

    @Test
    fun `checkBoth never installs and never opens the dialog`() = runBlocking {
        val controller = mockk<VersionUpdateController>(relaxed = true)
        val delivery = FakeXmsfDelivery(latest = XmsfLatestCheck.Available(runtimeManifest("1.0.10")))
        val coordinator = coordinator(
            manager = UpdateCheckResult.Available(managerManifest("2.0.0"), 1900, "1.0.9", force = false),
            controller = controller,
            delivery = delivery,
        )

        val report = coordinator.checkBoth()

        assertTrue(report.manager is UpdateCheckResult.Available)
        assertTrue(report.runtime is XmsfLatestCheck.Available)
        assertEquals(emptyList<String>(), delivery.installCalls)
        verify(exactly = 0) { controller.check(any()) }
    }

    @Test
    fun `unsupported delivery reports unsupported and never installs the runtime`() = runBlocking {
        val controller = mockk<VersionUpdateController>(relaxed = true)
        val delivery = FakeXmsfDelivery(latest = XmsfLatestCheck.Unsupported, installsDirectly = false)
        val coordinator = coordinator(
            manager = UpdateCheckResult.UpToDate,
            controller = controller,
            delivery = delivery,
        )

        coordinator.checkAndUpdate()

        assertEquals(VersionRowHint.Unsupported, coordinator.runtimeHint.value)
        assertEquals(emptyList<String>(), delivery.installCalls)
        assertTrue(!coordinator.canUpdateRuntimeInApp)
    }

    @Test
    fun `runtime install progress is mirrored into the row hint`() = runBlocking {
        val coordinatorRef = AtomicReference<VersionUpdateCoordinator>()
        val hintsDuringInstall = mutableListOf<VersionRowHint>()
        val delivery = FakeXmsfDelivery(
            latest = XmsfLatestCheck.Available(runtimeManifest("1.0.10")),
            onEnsureInstalled = { _, onProgress ->
                onProgress(42)
                hintsDuringInstall += coordinatorRef.get().runtimeHint.value
                XmsfInstallResult.Installed()
            },
        )
        val coordinator = coordinator(
            manager = UpdateCheckResult.UpToDate,
            controller = mockk<VersionUpdateController>(relaxed = true),
            delivery = delivery,
        )
        coordinatorRef.set(coordinator)

        coordinator.checkAndUpdate()

        assertEquals(listOf(VersionRowHint.Updating(42)), hintsDuringInstall)
        assertTrue(coordinator.runtimeHint.value is VersionRowHint.UpToDate)
    }

    @Test
    fun `runtime-only pair journals the debt and restarts the manager once installed`() = runBlocking {
        val journal = InMemoryPairedOtaJournal()
        val delivery = FakeXmsfDelivery(
            latest = XmsfLatestCheck.Available(runtimeManifest("1.0.10")),
        )
        var restarts = 0
        val coordinator = coordinator(
            manager = UpdateCheckResult.UpToDate,
            controller = mockk(relaxed = true),
            delivery = delivery,
            journal = journal,
            installedVersionCode = 2000,
            restartManager = { restarts++ },
        )

        coordinator.checkAndShowPaired()
        coordinator.startPairedUpdate()

        assertEquals(listOf("1.0.10"), delivery.installCalls)
        assertEquals(VersionRowHint.Installed, coordinator.runtimeHint.value)
        // The landed install retired the journal and replaced the process.
        assertEquals(null, journal.read())
        assertEquals(1, restarts)
    }

    @Test
    fun `runtime handoff is confirmed by polling and restarts the manager`() = runBlocking {
        val journal = InMemoryPairedOtaJournal()
        val delivery = FakeXmsfDelivery(
            latest = XmsfLatestCheck.Available(runtimeManifest("1.0.10")),
            result = XmsfInstallResult.HandedOff("com.rosan.installer.x.revived", "Revived"),
        )
        var restarts = 0
        val coordinator = coordinator(
            manager = UpdateCheckResult.UpToDate,
            controller = mockk(relaxed = true),
            delivery = delivery,
            journal = journal,
            installedVersionCode = 2000,
            restartManager = { restarts++ },
        )

        coordinator.checkAndShowPaired()
        coordinator.startPairedUpdate()

        assertTrue(coordinator.runtimeHint.value is VersionRowHint.HandedOffTo)

        // The installer lands the APK out of process; the poll must notice.
        delivery.installedVersionName = "1.0.10"
        withTimeout(5_000) { while (restarts == 0) delay(20L) }

        assertEquals(VersionRowHint.Installed, coordinator.runtimeHint.value)
        assertEquals(null, journal.read())
    }

    @Test
    fun `runtime handoff timeout reports failure and keeps the journal`() = runBlocking {
        val journal = InMemoryPairedOtaJournal()
        val delivery = FakeXmsfDelivery(
            latest = XmsfLatestCheck.Available(runtimeManifest("1.0.10")),
            result = XmsfInstallResult.HandedOff("com.rosan.installer.x.revived", "Revived"),
        )
        var restarts = 0
        val coordinator = coordinator(
            manager = UpdateCheckResult.UpToDate,
            controller = mockk(relaxed = true),
            delivery = delivery,
            journal = journal,
            installedVersionCode = 2000,
            restartManager = { restarts++ },
            confirmationPollMs = 5L,
            confirmationTimeoutMs = 40L,
        )

        coordinator.checkAndShowPaired()
        coordinator.startPairedUpdate()

        withTimeout(5_000) {
            while (coordinator.runtimeHint.value !is VersionRowHint.Failed) delay(10L)
        }

        // No silent Waiting: the row is red and the journal keeps the pair
        // retry-eligible instead of trapping the dialog.
        assertTrue(coordinator.canRetryPairedRuntime)
        assertTrue(journal.read() != null)
        assertEquals(0, restarts)
    }

    @Test
    fun `installer cancellation ends the handoff wait immediately`() = runBlocking {
        val journal = InMemoryPairedOtaJournal()
        val delivery = FakeXmsfDelivery(
            latest = XmsfLatestCheck.Available(runtimeManifest("1.0.10")),
            result = XmsfInstallResult.HandedOff("com.rosan.installer.x.revived", "Revived"),
        )
        var restarts = 0
        val coordinator = coordinator(
            manager = UpdateCheckResult.UpToDate,
            controller = mockk(relaxed = true),
            delivery = delivery,
            journal = journal,
            installedVersionCode = 2000,
            restartManager = { restarts++ },
            confirmationPollMs = 5L,
            confirmationTimeoutMs = 60_000L,
        )

        coordinator.checkAndShowPaired()
        coordinator.startPairedUpdate()
        delivery.fireHandoff(HandoffTerminal.Cancelled)

        // The row turns red far before the 60 s polling timeout could fire;
        // the journal stays so the retry can re-pair.
        withTimeout(5_000) {
            while (coordinator.runtimeHint.value !is VersionRowHint.Failed) delay(10L)
        }
        assertTrue(journal.read() != null)
        assertEquals(0, restarts)
    }

    @Test
    fun `installer confirmation lands only once the probe sees the version`() = runBlocking {
        val journal = InMemoryPairedOtaJournal()
        val delivery = FakeXmsfDelivery(
            latest = XmsfLatestCheck.Available(runtimeManifest("1.0.10")),
            result = XmsfInstallResult.HandedOff("com.rosan.installer.x.revived", "Revived"),
        )
        var restarts = 0
        val coordinator = coordinator(
            manager = UpdateCheckResult.UpToDate,
            controller = mockk(relaxed = true),
            delivery = delivery,
            journal = journal,
            installedVersionCode = 2000,
            restartManager = { restarts++ },
            confirmationPollMs = 5L,
            confirmationTimeoutMs = 60_000L,
        )

        coordinator.checkAndShowPaired()
        coordinator.startPairedUpdate()

        // The installer's word alone must not retire the journal or kill the
        // process: only a probe that actually sees the version may land it.
        delivery.fireHandoff(HandoffTerminal.Confirmed)
        delay(50L)
        assertEquals(0, restarts)
        assertTrue(journal.read() != null)

        delivery.installedVersionName = "1.0.10"
        withTimeout(5_000) { while (restarts == 0) delay(20L) }
        assertEquals(VersionRowHint.Installed, coordinator.runtimeHint.value)
        assertEquals(null, journal.read())
    }

    @Test
    fun `startup probe badges the rows but never opens the paired dialog`() = runBlocking {
        val controller = mockk<VersionUpdateController>(relaxed = true)
        val delivery = FakeXmsfDelivery(latest = XmsfLatestCheck.Available(runtimeManifest("1.0.10")))
        val coordinator = coordinator(
            manager = UpdateCheckResult.Available(
                managerManifest("2.0.0", force = false, branch = "beta"), 1900, "1.0.9", force = false,
            ),
            controller = controller,
            delivery = delivery,
        )

        coordinator.checkOnStartup()

        // 2027-01-02 owner decision: the voluntary CI offer is a row badge,
        // not a dialog. The hints light both rows; nothing opens, adopts or
        // installs behind the user's back.
        assertFalse(coordinator.pairedVisible.value)
        assertTrue(coordinator.managerHint.value is VersionRowHint.Available)
        assertTrue(coordinator.runtimeHint.value is VersionRowHint.Available)
        assertEquals(emptyList<String>(), delivery.installCalls)
        verify(exactly = 0) { controller.check(any()) }
        verify(exactly = 0) { controller.adoptAvailable(any()) }
    }

    @Test
    fun `a manual row check still opens the paired dialog without any forced flag`() = runBlocking {
        val controller = mockk<VersionUpdateController>(relaxed = true)
        val coordinator = coordinator(
            manager = UpdateCheckResult.Available(
                managerManifest("2.0.0", force = false, branch = "beta"), 1900, "1.0.9", force = false,
            ),
            controller = controller,
            // A consistent pair: matching version names keep the warning away.
            delivery = FakeXmsfDelivery(latest = XmsfLatestCheck.Available(runtimeManifest("2.0.0"))),
        )

        val report = coordinator.checkAndShowPaired()

        assertTrue(report != null)
        assertTrue(coordinator.pairedVisible.value)
        assertEquals(null, coordinator.pairedMismatch.value)
    }

    @Test
    fun `a non-forced CI offer still surfaces the manager runtime mismatch in the dialog`() = runBlocking {
        val controller = mockk<VersionUpdateController>(relaxed = true)
        val coordinator = coordinator(
            manager = UpdateCheckResult.Available(
                managerManifest("2.0.0", force = false, branch = "beta"), 1900, "1.0.9", force = false,
            ),
            controller = controller,
            delivery = FakeXmsfDelivery(latest = XmsfLatestCheck.Available(runtimeManifest("1.0.10"))),
        )

        coordinator.checkAndShowPaired()

        // force is gone from CI manifests (ui-kit v1.2.0); the CI track itself
        // (the branch-named staging) keeps the consistency check alive and the
        // paired dialog carries the warning verbatim before the user starts.
        assertTrue(coordinator.pairedVisible.value)
        assertEquals(
            "runtime version does not match manager version",
            coordinator.pairedMismatch.value,
        )
    }

    @Test
    fun `the legacy guard still blocks a CI-track manager alone without force`() = runBlocking {
        val controller = mockk<VersionUpdateController>(relaxed = true)
        val delivery = FakeXmsfDelivery(latest = XmsfLatestCheck.Available(runtimeManifest("1.0.10")))
        val coordinator = coordinator(
            manager = UpdateCheckResult.Available(
                managerManifest("2.0.0", force = false, branch = "beta"), 1900, "1.0.9", force = false,
            ),
            controller = controller,
            delivery = delivery,
        )

        coordinator.checkAndUpdate()

        // installLocked's correctness guard survives the force retirement:
        // on the CI track the reason turns the runtime row red and the
        // manager refuses to go alone against a mismatched runtime.
        assertEquals(
            VersionRowHint.Failed("runtime version does not match manager version"),
            coordinator.runtimeHint.value,
        )
        assertEquals(emptyList<String>(), delivery.installCalls)
        verify(exactly = 0) { controller.check(any()) }
    }

    @Test
    fun `retired pair on startup does not open the dialog`() = runBlocking {
        val journal = InMemoryPairedOtaJournal().apply {
            begin(2000L, "2.0.0", "1.0.9")
        }
        val coordinator = coordinator(
            manager = UpdateCheckResult.UpToDate,
            controller = mockk(relaxed = true),
            delivery = FakeXmsfDelivery(latest = XmsfLatestCheck.UpToDate),
            journal = journal,
            installedVersionCode = 2000,
        )

        coordinator.checkOnStartup()

        assertEquals(null, journal.read())
        assertFalse(coordinator.pairedVisible.value)
    }

    private fun coordinator(
        manager: UpdateCheckResult,
        controller: VersionUpdateController,
        delivery: FakeXmsfDelivery,
        journal: InMemoryPairedOtaJournal = InMemoryPairedOtaJournal(),
        installedVersionCode: Int = 0,
        restartManager: () -> Unit = {},
        confirmationScope: CoroutineScope = CoroutineScope(Dispatchers.Default),
        confirmationPollMs: Long = 1L,
        confirmationTimeoutMs: Long = 2_000L,
    ): VersionUpdateCoordinator {
        val checker = object : VersionUpdateChecker {
            override suspend fun check(skippedVersionCode: Int): UpdateCheckResult = manager
            override fun currentVersionCode(): Int = installedVersionCode
        }
        return VersionUpdateCoordinator(
            checker = checker,
            controller = controller,
            pairedOtaJournal = journal,
            deliveryProvider = { delivery },
            restartManager = restartManager,
            confirmationScope = confirmationScope,
            confirmationPollMs = confirmationPollMs,
            confirmationTimeoutMs = confirmationTimeoutMs,
        )
    }

    private class InMemoryPairedOtaJournal : PairedOtaJournal {
        private var pending: PairedOtaJournal.Pending? = null
        override fun read(): PairedOtaJournal.Pending? = pending
        override fun begin(
            managerVersionCode: Long,
            managerVersionName: String?,
            runtimeVersionName: String,
        ) {
            pending = PairedOtaJournal.Pending(
                managerVersionCode = managerVersionCode,
                managerVersionName = managerVersionName,
                runtimeVersionName = runtimeVersionName,
            )
        }
        override fun clear() {
            pending = null
        }
    }

    private fun managerManifest(
        versionName: String,
        force: Boolean = false,
        branch: String = "",
    ) = UpdateManifest(
        versionCode = 2000,
        versionName = versionName,
        apkUrl = "https://example.com/mipush.apk",
        force = force,
        branch = branch,
    )

    private fun runtimeManifest(versionName: String) = XmsfRuntimeManifest(
        schema = XmsfRuntimeManifest.SCHEMA,
        variant = XmsfRuntimeManifest.VARIANT,
        versionName = versionName,
        versionCode = 1003003000L,
        minManagerVersionCode = 0L,
        sha256 = "0".repeat(64),
    )

    private class FakeXmsfDelivery(
        private val latest: XmsfLatestCheck,
        private val installsDirectly: Boolean = true,
        private val result: XmsfInstallResult = XmsfInstallResult.Installed(),
        private val onEnsureInstalled: suspend (String?, (Int) -> Unit) -> XmsfInstallResult = { _, _ -> result },
    ) : XmsfDelivery {
        val installCalls = mutableListOf<String>()
        @Volatile
        var installedVersionName: String? = null

        // The relay's stand-in: tests fire the terminal a cooperative
        // installer would have reported after the handoff.
        @Volatile
        private var handoffCallback: ((HandoffTerminal) -> Unit)? = null
        fun fireHandoff(terminal: HandoffTerminal) {
            handoffCallback?.invoke(terminal)
        }

        override val status = MutableStateFlow(XmsfStatus())
        override suspend fun refresh(): XmsfStatus = status.value
        override val canInstallDirectly: Boolean get() = installsDirectly
        override suspend fun checkLatestRuntime(targetManagerVersionCode: Long?): XmsfLatestCheck = latest
        override fun probeInstalledVersionName(): String? = installedVersionName
        override suspend fun ensureInstalled(
            targetVersionName: String?,
            onProgress: (Int) -> Unit,
            onWaitingForSystemConfirmation: () -> Unit,
            targetManagerVersionCode: Long?,
            onHandoffTerminal: (HandoffTerminal) -> Unit,
        ): XmsfInstallResult {
            installCalls += targetVersionName.orEmpty()
            handoffCallback = onHandoffTerminal
            return onEnsureInstalled(targetVersionName, onProgress)
        }
        override fun openGuidance(context: Context) = Unit
    }
}
