package io.github.huh12312.travelingtrivia.update

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

sealed interface UpdateState {
    /** The newer version this state is about, if one is known. */
    val release: Release?

    data object Idle : UpdateState {
        override val release = null
    }

    data class Checking(override val release: Release? = null) : UpdateState

    data object UpToDate : UpdateState {
        override val release = null
    }

    data class CheckFailed(val problem: UpdateProblem, override val release: Release? = null) : UpdateState

    /** A newer version exists. [problem] is what went wrong with the last try at getting it. */
    data class Available(override val release: Release, val problem: UpdateProblem? = null) : UpdateState

    data class Downloading(override val release: Release, val received: Long = 0) : UpdateState

    /** Looking the file over, then handing it to Android. */
    data class Preparing(override val release: Release) : UpdateState

    /** Downloaded, and waiting for the player to say when. */
    data class Ready(override val release: Release, val problem: UpdateProblem? = null) : UpdateState

    /** Android has it: it is asking the player to confirm, or already replacing the app. */
    data class Installing(override val release: Release, val sessionId: Int) : UpdateState
}

/** Android's package installer, reduced to what an update needs. */
interface ApkInstaller {
    /** Copies [apk] into a new install session and returns its id. Throws [UpdateException]. */
    suspend fun stage(apk: File): Int

    /** Asks Android to install a staged session. The outcome arrives through [AppUpdater.onInstallFailed] and friends. */
    fun commit(sessionId: Int)

    fun abandon(sessionId: Int)
}

/** What the updater remembers between launches. */
interface UpdateMemory {
    suspend fun load(): Saved
    suspend fun saveCheck(at: Long, release: Release?)

    data class Saved(val automatic: Boolean, val lastCheck: Long, val release: Release?)
}

/** The once-a-day rule for automatic checks. */
object CheckGate {
    const val INTERVAL_MS = 24 * 60 * 60 * 1000L

    /** A last check in the future means the clock was changed; checking then puts it right. */
    fun due(lastCheck: Long, now: Long): Boolean = lastCheck > now || now - lastCheck >= INTERVAL_MS
}

/**
 * Finds, downloads and installs new versions, of this app or of its voice pack. Lives as long as the app, so leaving the screen or turning the
 * device interrupts nothing. Nothing is downloaded or installed without a tap.
 *
 * Call everything from the thread [scope] runs on.
 */
class AppUpdater(
    private val scope: CoroutineScope,
    /** Empty when it is not installed. */
    private val installedVersion: () -> String,
    private val server: UpdateServer,
    private val files: UpdateFiles,
    private val reader: ApkReader,
    private val installer: ApkInstaller,
    private val memory: UpdateMemory,
    /** True while something is going on that closing the app would spoil, such as a game. */
    private val busy: () -> Boolean,
    private val now: () -> Long = System::currentTimeMillis,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    /** Called when an install has gone through and this app is still running: then it was another app. */
    private val onDone: () -> Unit = {},
) {
    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    private var foreground = false
    private var job: Job? = null
    private var quietCheck: Job? = null

    /** Picks up an update found on an earlier launch, and clears out downloads that are no longer needed. */
    private val restored: Job = scope.launch {
        val known = memory.load().release?.takeIf(::isNewer)
        val downloaded = withContext(io) {
            files.prune(keep = known)
            known != null && files.has(known)
        }
        if (known != null && _state.value == UpdateState.Idle) {
            _state.value = if (downloaded) UpdateState.Ready(known) else UpdateState.Available(known)
        }
    }

    fun onForeground() {
        foreground = true
        if (quietCheck?.isActive == true || busy()) return
        quietCheck = scope.launch {
            restored.join()
            val saved = memory.load()
            if (!saved.automatic || !CheckGate.due(saved.lastCheck, now()) || !acceptsQuietResult()) return@launch
            val found = try {
                server.latest()
            } catch (e: UpdateException) {
                // Offline means GitHub was never asked, so the day's check is still to come.
                if (e.problem != UpdateProblem.OFFLINE) remember(now(), saved.release)
                return@launch
            }
            val newer = found.takeIf(::isNewer)
            remember(now(), newer)
            if (!acceptsQuietResult()) return@launch
            if (newer != null) offer(newer) else if (_state.value.release != null) _state.value = UpdateState.Idle
        }
    }

    fun onBackground() {
        foreground = false
    }

    /** The "Check for updates" button. */
    fun check() {
        if (working()) return
        val known = _state.value.release
        quietCheck?.cancel()
        _state.value = UpdateState.Checking(known)
        job = scope.launch {
            restored.join()
            try {
                val newer = server.latest().takeIf(::isNewer)
                remember(now(), newer)
                if (newer != null) offer(newer) else _state.value = UpdateState.UpToDate
            } catch (e: UpdateException) {
                _state.value = UpdateState.CheckFailed(e.problem, known)
            }
        }
    }

    /** The "Update" and "Install" buttons: downloads if needed, checks the file, and hands it to Android. */
    fun update() {
        val release = when (val s = _state.value) {
            is UpdateState.Available -> s.release
            is UpdateState.Ready -> s.release
            else -> return
        }
        val downloaded = _state.value is UpdateState.Ready
        val previous = listOfNotNull(job, quietCheck)
        _state.value = if (downloaded) UpdateState.Preparing(release) else UpdateState.Downloading(release)
        job = scope.launch {
            previous.forEach { it.cancelAndJoin() }
            var staged: Int? = null
            try {
                // Android closes the app when it is first allowed to install others, so the file may be here already.
                val intact = withContext(io) { files.verify(release) }
                if (!intact) {
                    _state.value = UpdateState.Downloading(release)
                    withContext(io) {
                        files.fetch(release) { target ->
                            server.download(release, target) { received ->
                                _state.update { if (it is UpdateState.Downloading) it.copy(received = received) else it }
                            }
                        }
                    }
                }
                _state.value = UpdateState.Preparing(release)
                val apk = files.complete(release)
                withContext(io) { ApkCheck.problem(reader.installed(), reader.read(apk)) }?.let { throw UpdateException(it) }
                // The player has moved on while it downloaded: do not close the app under them.
                if (!intact && (!foreground || busy())) {
                    _state.value = UpdateState.Ready(release)
                    return@launch
                }
                val id = installer.stage(apk)
                staged = id
                _state.value = UpdateState.Installing(release, id)
                installer.commit(id)
            } catch (e: CancellationException) {
                staged?.let(installer::abandon)
                throw e
            } catch (e: UpdateException) {
                staged?.let(installer::abandon)
                failed(release, e.problem)
            } catch (e: RuntimeException) {
                // Android's installer reports some refusals this way; an update must never crash the app.
                staged?.let(installer::abandon)
                failed(release, UpdateProblem.INSTALL_FAILED)
            }
        }
    }

    /** Stops a download, or gives up waiting for Android. */
    fun cancel() {
        when (val s = _state.value) {
            is UpdateState.Downloading, is UpdateState.Preparing -> {
                job?.cancel()
                _state.value = UpdateState.Available(s.release!!)
            }
            is UpdateState.Installing -> {
                _state.value = UpdateState.Ready(s.release)
                installer.abandon(s.sessionId)
            }
            else -> Unit
        }
    }

    /** Android wants the player to confirm. [ask] opens its dialog and returns false if that did not work. */
    fun onConfirmationNeeded(sessionId: Int, ask: () -> Boolean) {
        val s = installing(sessionId) ?: return
        when {
            // A dialog from an app that is not on screen would be blocked, and unwelcome.
            !foreground -> {
                _state.value = UpdateState.Ready(s.release)
                installer.abandon(sessionId)
            }
            !ask() -> {
                _state.value = UpdateState.Ready(s.release, UpdateProblem.INSTALL_FAILED)
                installer.abandon(sessionId)
            }
        }
    }

    fun onInstallFailed(sessionId: Int, problem: UpdateProblem) {
        val s = installing(sessionId) ?: return
        job = scope.launch { failed(s.release, problem) }
    }

    /** If this app was installed, Android has normally closed it by now, and the new version starts afresh. */
    fun onInstalled(sessionId: Int) {
        installing(sessionId) ?: return
        _state.value = UpdateState.Idle
        job = scope.launch {
            withContext(io) { files.prune(keep = null) }
            remember(now(), null)
        }
        onDone()
    }

    fun isInstalling(sessionId: Int) = installing(sessionId) != null

    private suspend fun failed(release: Release, problem: UpdateProblem) {
        val keep = when (problem) {
            UpdateProblem.INSTALL_CANCELLED, UpdateProblem.INSTALL_BLOCKED, UpdateProblem.INSTALL_CONFLICT,
            UpdateProblem.INSTALL_INCOMPATIBLE, UpdateProblem.INSTALL_UNVERIFIED, UpdateProblem.INSTALL_FAILED,
            -> true
            // Out of space while handing it over: the download itself is fine.
            UpdateProblem.STORAGE -> withContext(io) { files.has(release) }
            else -> false
        }
        if (!keep) withContext(io) { files.prune(keep = null) }
        _state.value = if (keep) UpdateState.Ready(release, problem) else UpdateState.Available(release, problem)
    }

    /** Shows [release], leaving things alone if it is already downloaded. */
    private suspend fun offer(release: Release) {
        val downloaded = withContext(io) {
            files.prune(keep = release)
            files.has(release)
        }
        _state.value = if (downloaded) UpdateState.Ready(release) else UpdateState.Available(release)
    }

    /** Failing to write this down (a full disk, say) only means checking again sooner. */
    private suspend fun remember(at: Long, release: Release?) {
        try {
            memory.saveCheck(at, release)
        } catch (_: IOException) {
        }
    }

    private fun installing(sessionId: Int) = (_state.value as? UpdateState.Installing)?.takeIf { it.sessionId == sessionId }

    private fun isNewer(release: Release) = AppVersion.isNewer(release.version, installedVersion())

    private fun working() = when (_state.value) {
        is UpdateState.Checking, is UpdateState.Downloading, is UpdateState.Preparing, is UpdateState.Installing -> true
        else -> false
    }

    /** A quiet check never replaces something the player is looking at or waiting for. */
    private fun acceptsQuietResult() = when (val s = _state.value) {
        UpdateState.Idle, UpdateState.UpToDate -> true
        is UpdateState.Available -> s.problem == null
        is UpdateState.Ready -> s.problem == null
        else -> false
    }
}
