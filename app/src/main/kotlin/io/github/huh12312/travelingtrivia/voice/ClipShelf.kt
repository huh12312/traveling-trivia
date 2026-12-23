package io.github.huh12312.travelingtrivia.voice

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File

/** How something is to be spoken. [voice] as in [VoiceRef]; empty for the best there is. */
data class SpeakingStyle(val voice: String = "", val speed: Float = 1f)

/**
 * Makes clips ahead of time, one after the other in the order asked for, and keeps the last [capacity] of them. Never
 * fails: what cannot be spoken is null. Main-thread only (or whichever single thread [scope] uses).
 *
 * @param dir for this alone; emptied when the app starts and when the game ends
 */
class ClipShelf(
    private val scope: CoroutineScope,
    private val engines: List<VoiceEngine>,
    private val dir: File,
    private val files: CoroutineDispatcher = Dispatchers.IO,
    private val capacity: Int = 12,
    private val log: (String) -> Unit = {},
) {
    private data class Wanted(val text: String, val style: SpeakingStyle)
    private class Entry(val file: File, val clip: Deferred<SpokenClip?>) {
        /** Not worth keeping: the next time may work. */
        @OptIn(ExperimentalCoroutinesApi::class)
        val failed: Boolean get() = clip.isCancelled || clip.isCompleted && clip.getCompleted() == null
    }

    private val entries = LinkedHashMap<Wanted, Entry>()
    private val oneAtATime = Mutex()
    private var count = 0L
    private val _problem = MutableStateFlow<VoiceProblem?>(null)

    /** What went wrong the last time something was to be spoken; null when that worked. */
    val problem: StateFlow<VoiceProblem?> = _problem.asStateFlow()

    init {
        // Files from a game that was never finished. Ones made from now on have other names.
        val old = dir.listFiles().orEmpty().toList()
        if (old.isNotEmpty()) scope.launch(files) { old.forEach(File::delete) }
    }

    /** The clip for [text], which may already be there or on its way. Null in the end if there is none. */
    fun get(text: String, style: SpeakingStyle): Deferred<SpokenClip?> {
        if (text.isEmpty()) return CompletableDeferred(value = null)
        val wanted = Wanted(text, style)
        entries.remove(wanted)?.takeUnless { it.failed }?.let { entry ->
            entries[wanted] = entry // the most recently used is the last to go
            return entry.clip
        }
        val file = File(dir, "clip-$STAMP-${count++}.wav")
        val clip = scope.async { oneAtATime.withLock { make(text, style, file) } }
        entries[wanted] = Entry(file, clip)
        while (entries.size > capacity) entries.remove(entries.keys.first())?.let(::discard)
        return clip
    }

    /** Throws everything away and stops making more. */
    fun clear() {
        val all = entries.values.toList()
        entries.clear()
        all.forEach(::discard)
        _problem.value = null
    }

    /** Finds out whether [style] can be spoken at all, and gets the engine going. */
    suspend fun check(style: SpeakingStyle): VoiceProblem? {
        _problem.value = attempt("check") { voiceFor(style) }.second
        return _problem.value
    }

    fun releaseEngines() = engines.forEach(VoiceEngine::release)

    private fun discard(entry: Entry) {
        entry.clip.cancel()
        scope.launch(files) { entry.file.delete() }
    }

    private suspend fun make(text: String, style: SpeakingStyle, file: File): SpokenClip? {
        val (clip, problem) = attempt("${text.length} characters") {
            withContext(files) { dir.mkdirs() }
            val (engine, voice) = voiceFor(style)
            engine.synthesize(text, voice, style.speed, file).also {
                if (it.durationMs <= 0) throw VoiceException(VoiceProblem.FAILED, "An empty clip")
            }
        }
        _problem.value = problem
        if (clip != null) log("made ${file.name}: ${text.length} characters, ${clip.durationMs} ms")
        return clip
    }

    /** A voice that has gone, or whose engine has, gives way to the best one left. */
    private suspend fun voiceFor(style: SpeakingStyle): Pair<VoiceEngine, VoiceInfo?> {
        val ref = VoiceRef.parse(style.voice)
        val engine = engines.firstOrNull { it.id == ref?.engineId } ?: engines.first()
        // Also finds out whether the engine works at all.
        return engine to engine.voices().firstOrNull { engine.id == ref?.engineId && it.id == ref.voiceId }
    }

    private suspend fun <T : Any> attempt(what: String, block: suspend () -> T): Pair<T?, VoiceProblem?> {
        val failure = try {
            withTimeoutOrNull(TIMEOUT_MS) { block() }?.let { return it to null } ?: VoiceException(VoiceProblem.FAILED, "Took too long")
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            e
        }
        log("no speech ($what): $failure")
        return null to ((failure as? VoiceException)?.problem ?: VoiceProblem.FAILED)
    }

    private companion object {
        /** Tells this run's files from those of the last. */
        val STAMP = System.currentTimeMillis().toString(36)

        /** The first clip after a phone has started can take a few seconds. */
        const val TIMEOUT_MS = 10_000L
    }
}
