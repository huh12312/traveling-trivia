package io.github.huh12312.travelingtrivia.update

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class AppUpdaterTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val dir get() = File(tmp.root, "updates")
    private val server = FakeServer()
    private val installer = FakeInstaller()
    private val memory = FakeMemory()
    private val reader = FakeReader()
    private var busy = false
    private var time = 1_800_000_000_000

    private class FakeServer : UpdateServer {
        var answer: () -> Release = { release() }
        var checks = 0
        var downloads = 0
        var checkGate: CompletableDeferred<Unit>? = null
        var gate: CompletableDeferred<Unit>? = null
        var bytes = APK

        override suspend fun latest(): Release {
            checks++
            checkGate?.await()
            return answer()
        }

        override suspend fun download(release: Release, target: File, onProgress: (Long) -> Unit) {
            downloads++
            target.writeBytes(bytes.copyOf(1_000))
            onProgress(1_000)
            gate?.await()
            target.writeBytes(bytes)
        }
    }

    private class FakeInstaller : ApkInstaller {
        val committed = mutableListOf<Int>()
        val abandoned = mutableListOf<Int>()
        var stageProblem: UpdateProblem? = null
        var commitError: RuntimeException? = null
        private var next = 1

        override suspend fun stage(apk: File): Int {
            stageProblem?.let { throw UpdateException(it) }
            return next++
        }

        override fun commit(sessionId: Int) {
            commitError?.let { throw it }
            committed += sessionId
        }

        override fun abandon(sessionId: Int) {
            abandoned += sessionId
        }
    }

    private class FakeMemory : UpdateMemory {
        var saved = UpdateMemory.Saved(automatic = true, lastCheck = 0, release = null)
        override suspend fun load() = saved
        override suspend fun saveCheck(at: Long, release: Release?) {
            saved = saved.copy(lastCheck = at, release = release)
        }
    }

    private class FakeReader : ApkReader {
        var candidate: ApkFacts? = ApkFacts("app", 11, setOf("key"))
        override fun installed() = ApkFacts("app", 10, setOf("key"))
        override fun read(file: File) = candidate
    }

    private fun TestScope.updater(installed: String = "0.3.0"): AppUpdater = AppUpdater(
        backgroundScope, { installed }, server, UpdateFiles(dir), reader, installer, memory, { busy }, { time }, StandardTestDispatcher(testScheduler),
    ).also { runCurrent() }

    private fun TestScope.found() = updater().also {
        it.check()
        runCurrent()
        assertEquals(UpdateState.Available(release()), it.state.value)
    }

    private fun TestScope.installing() = found().also {
        it.onForeground()
        it.update()
        runCurrent()
        assertEquals(UpdateState.Installing(release(), 1), it.state.value)
    }

    private fun downloads() = dir.list().orEmpty().toList()

    @Test
    fun `check, download, install`() = runTest {
        val gate = CompletableDeferred<Unit>()
        server.gate = gate
        val u = found()
        u.onForeground()
        u.update()
        runCurrent()
        assertEquals(UpdateState.Downloading(release(), 1_000), u.state.value)
        gate.complete(Unit)
        runCurrent()
        assertEquals(UpdateState.Installing(release(), 1), u.state.value)
        assertEquals(listOf(1), installer.committed)
        var asked = false
        u.onConfirmationNeeded(1) { asked = true; true }
        assertTrue(asked)
        assertIs<UpdateState.Installing>(u.state.value)
    }

    @Test
    fun `nothing newer, and a failed check`() = runTest {
        val u = updater(installed = "0.4.0")
        u.check()
        assertEquals(UpdateState.Checking(), u.state.value)
        runCurrent()
        assertEquals(UpdateState.UpToDate, u.state.value)
        server.answer = { throw UpdateException(UpdateProblem.RATE_LIMITED) }
        u.check()
        runCurrent()
        assertEquals(UpdateState.CheckFailed(UpdateProblem.RATE_LIMITED), u.state.value)
        server.answer = { release("0.5.0") }
        u.check()
        runCurrent()
        assertEquals(UpdateState.Available(release("0.5.0")), u.state.value)
    }

    @Test
    fun `a failed check does not forget a known update`() = runTest {
        val u = found()
        server.answer = { throw UpdateException(UpdateProblem.OFFLINE) }
        u.check()
        runCurrent()
        assertEquals(UpdateState.CheckFailed(UpdateProblem.OFFLINE, release()), u.state.value)
        assertEquals(release(), memory.saved.release)
    }

    @Test
    fun `cancelling a download cleans up, and it can be started again`() = runTest {
        server.gate = CompletableDeferred()
        val u = found()
        u.onForeground()
        u.update()
        runCurrent()
        u.cancel()
        assertEquals(UpdateState.Available(release()), u.state.value)
        server.gate = null
        u.update()
        runCurrent()
        assertIs<UpdateState.Installing>(u.state.value)
        assertEquals(listOf("update-0.4.0.apk"), downloads())
        assertEquals(2, server.downloads)
    }

    @Test
    fun `a damaged download is deleted and can be retried`() = runTest {
        server.bytes = ByteArray(APK.size)
        val u = found()
        u.onForeground()
        u.update()
        runCurrent()
        assertEquals(UpdateState.Available(release(), UpdateProblem.DAMAGED), u.state.value)
        assertEquals(emptyList(), downloads())
    }

    @Test
    fun `a development build is told it cannot update itself`() = runTest {
        reader.candidate = ApkFacts("app", 11, setOf("another key"))
        val u = found()
        u.onForeground()
        u.update()
        runCurrent()
        assertEquals(UpdateState.Available(release(), UpdateProblem.OTHER_SIGNER), u.state.value)
        assertEquals(emptyList(), installer.committed)
        assertEquals(emptyList(), downloads())
    }

    @Test
    fun `a download that finishes during a game or out of sight waits for a tap`() = runTest {
        busy = true
        val u = found()
        u.onForeground()
        u.update()
        runCurrent()
        assertEquals(UpdateState.Ready(release()), u.state.value)
        assertEquals(emptyList(), installer.committed)
        busy = false
        u.update()
        runCurrent()
        assertIs<UpdateState.Installing>(u.state.value)
        assertEquals(1, server.downloads)
    }

    @Test
    fun `declining keeps the download for next time`() = runTest {
        val u = installing()
        u.onInstallFailed(1, UpdateProblem.INSTALL_CANCELLED)
        runCurrent()
        assertEquals(UpdateState.Ready(release(), UpdateProblem.INSTALL_CANCELLED), u.state.value)
        u.update()
        runCurrent()
        assertEquals(UpdateState.Installing(release(), 2), u.state.value)
        assertEquals(1, server.downloads)
    }

    @Test
    fun `an unreadable update is deleted`() = runTest {
        val u = installing()
        u.onInstallFailed(1, UpdateProblem.INSTALL_INVALID)
        runCurrent()
        assertEquals(UpdateState.Available(release(), UpdateProblem.INSTALL_INVALID), u.state.value)
        assertEquals(emptyList(), downloads())
    }

    @Test
    fun `giving up waiting ignores what that session says later`() = runTest {
        val u = installing()
        u.cancel()
        assertEquals(listOf(1), installer.abandoned)
        u.onInstallFailed(1, UpdateProblem.INSTALL_CANCELLED)
        runCurrent()
        assertEquals(UpdateState.Ready(release()), u.state.value)
    }

    @Test
    fun `Android's question is not asked out of sight`() = runTest {
        val u = installing()
        u.onBackground()
        u.onConfirmationNeeded(1) { error("must not open") }
        assertEquals(UpdateState.Ready(release()), u.state.value)
        assertEquals(listOf(1), installer.abandoned)
    }

    @Test
    fun `installer trouble is shown, not thrown`() = runTest {
        val u = found()
        u.onForeground()
        installer.stageProblem = UpdateProblem.STORAGE
        u.update()
        runCurrent()
        assertEquals(UpdateState.Ready(release(), UpdateProblem.STORAGE), u.state.value)
        installer.stageProblem = null
        installer.commitError = IllegalStateException("too many sessions")
        u.update()
        runCurrent()
        assertEquals(UpdateState.Ready(release(), UpdateProblem.INSTALL_FAILED), u.state.value)
        assertEquals(listOf(1), installer.abandoned)
    }

    @Test
    fun `after Android restarts the app the download is still there`() = runTest {
        installing()
        val again = updater()
        assertEquals(UpdateState.Ready(release()), again.state.value)
        again.onForeground()
        again.update()
        runCurrent()
        assertIs<UpdateState.Installing>(again.state.value)
        assertEquals(1, server.downloads)
    }

    @Test
    fun `the new version starts clean`() = runTest {
        installing()
        val updated = updater(installed = "0.4.0")
        assertEquals(UpdateState.Idle, updated.state.value)
        assertEquals(emptyList(), downloads())
    }

    @Test
    fun `the quiet check runs once a day and only finds, never downloads`() = runTest {
        val u = updater()
        repeat(3) {
            u.onForeground()
            runCurrent()
        }
        assertEquals(UpdateState.Available(release()), u.state.value)
        assertEquals(1, server.checks)
        time += CheckGate.INTERVAL_MS
        u.onForeground()
        runCurrent()
        assertEquals(2, server.checks)
        assertEquals(0, server.downloads)
    }

    @Test
    fun `the quiet check stays silent when it fails, and offline does not use up the day`() = runTest {
        val u = updater()
        server.answer = { throw UpdateException(UpdateProblem.OFFLINE) }
        u.onForeground()
        runCurrent()
        server.answer = { throw UpdateException(UpdateProblem.SERVER) }
        u.onForeground()
        runCurrent()
        u.onForeground()
        runCurrent()
        assertEquals(UpdateState.Idle, u.state.value)
        assertEquals(2, server.checks)
    }

    @Test
    fun `no quiet check when turned off or during a game`() = runTest {
        val u = updater()
        busy = true
        u.onForeground()
        runCurrent()
        busy = false
        memory.saved = memory.saved.copy(automatic = false)
        u.onForeground()
        runCurrent()
        assertEquals(0, server.checks)
    }

    @Test
    fun `pressing the button takes over from a quiet check`() = runTest {
        server.checkGate = CompletableDeferred()
        val u = updater()
        u.onForeground()
        runCurrent()
        u.check()
        runCurrent()
        assertEquals(UpdateState.Checking(), u.state.value)
        server.checkGate!!.complete(Unit)
        runCurrent()
        assertEquals(UpdateState.Available(release()), u.state.value)
    }

    @Test
    fun `another app, such as the voice pack, is installed while this one runs on`() = runTest {
        var installed = ""
        var done = 0
        val u = AppUpdater(
            backgroundScope, { installed }, server, UpdateFiles(dir), reader, installer, memory, { busy }, { time },
            StandardTestDispatcher(testScheduler), onDone = { done++ },
        )
        u.onForeground()
        u.check()
        runCurrent()
        assertEquals(UpdateState.Available(release()), u.state.value, "not installed yet, so any version is newer")
        u.update()
        runCurrent()
        assertEquals(false, u.isInstalling(2))
        assertTrue(u.isInstalling(1))
        assertEquals(1, downloads().size)
        installed = "0.4.0"
        u.onInstalled(1)
        runCurrent()
        assertEquals(UpdateState.Idle, u.state.value)
        assertEquals(1, done)
        assertEquals(emptyList(), downloads(), "it is large, and no longer needed")
        assertEquals(null, memory.saved.release)
        u.check()
        runCurrent()
        assertEquals(UpdateState.UpToDate, u.state.value)
    }
}
