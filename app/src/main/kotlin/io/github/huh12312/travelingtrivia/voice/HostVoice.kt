package io.github.huh12312.travelingtrivia.voice

import android.content.Context
import android.os.SystemClock
import android.util.Log
import io.github.huh12312.travelingtrivia.R
import io.github.huh12312.travelingtrivia.data.AppSettings
import io.github.huh12312.travelingtrivia.data.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale

/** A voice for the picker in Settings. [better]: from the [VoicePack], not the phone's own. */
data class VoiceOption(val ref: VoiceRef, val name: String, val better: Boolean = false)

/** What Settings knows about the voices here. */
sealed interface VoiceList {
    data object Loading : VoiceList

    /** [options] may be empty: then the engine has just the one voice. */
    data class Loaded(val options: List<VoiceOption>) : VoiceList
    data class Unusable(val problem: VoiceProblem) : VoiceList
}

enum class VoiceTest { IDLE, PREPARING, SPEAKING, FAILED }

/**
 * Everything about reading questions aloud, put together. A new kind of voice goes into [engines], a new place to speak
 * into `outputs`, ahead of the phone; see docs/VOICE.md. Main-thread only.
 */
class HostVoice(private val app: Context, private val scope: CoroutineScope, settings: SettingsStore) {
    private val engines: List<VoiceEngine> = listOf(
        // Named too, for when the player has made the voice pack the engine of the whole phone.
        AndroidVoiceEngine(app, nameOf = VoicePack::nameOf),
        AndroidVoiceEngine(app, VoicePack.ENGINE_ID, VoicePack.PACKAGE, VoicePack::nameOf),
    )
    val phone = PhoneClipOutput(app)

    /** The TVs showing the game. Ahead of the phone: when a TV can play the voice, that is where it comes from. */
    val tv = TvClipOutput(scope)
    private val outputs: List<ClipOutput> = listOf(tv, phone)
    private val log: (String) -> Unit = { Log.d(TAG, it) }
    private val shelf = ClipShelf(scope, engines, File(app.cacheDir, "voice"), log = log)

    val narrator = Narrator(
        scope = scope,
        shelf = shelf,
        script = Script(
            SpokenLines(
                option = { letter, text -> app.getString(R.string.voice_says_option, letter, text) },
                answer = { app.getString(R.string.voice_says_answer, it) },
                winner = { app.getString(R.string.results_winner, it) },
                namelessWinner = app.getString(R.string.voice_says_nameless_winner),
                tie = app.getString(R.string.results_tie),
            ),
        ),
        outputs = outputs,
        options = settings.settings.filterNotNull().map(::options),
        clock = SystemClock::elapsedRealtime,
        log = log,
    )

    /** Why the voice was not to be heard the last time; null when all is well. */
    val problem: StateFlow<VoiceProblem?> = shelf.problem

    private val _voices = MutableStateFlow<VoiceList>(VoiceList.Loading)
    val voices: StateFlow<VoiceList> = _voices.asStateFlow()

    private val _test = MutableStateFlow(VoiceTest.IDLE)
    val test: StateFlow<VoiceTest> = _test.asStateFlow()
    private var testing: Job? = null

    private val _tooSlow = MutableStateFlow<String?>(null)

    /** The voice, as Settings remembers it, that took longer to speak than to listen to when it was last tested. */
    val tooSlow: StateFlow<String?> = _tooSlow.asStateFlow()

    /** An engine was installed, updated or removed: connect afresh. */
    fun enginesChanged() = shelf.releaseEngines()

    /** Looks again at which voices there are, for instance after the player has been to install one. */
    fun refresh() {
        scope.launch {
            var problem: VoiceProblem? = null
            val home = app.resources.configuration.locales[0]
            val found = engines.flatMap { engine ->
                try {
                    VoiceChoice.names(engine.voices(), home).map { (voice, name) ->
                        val place = Locale.forLanguageTag(voice.language).getDisplayCountry(home)
                        val full = if (voice.name != null && place.isNotEmpty()) app.getString(R.string.voice_named, voice.name, place) else name
                        VoiceOption(VoiceRef(engine.id, voice.id), full, better = engine.id == VoicePack.ENGINE_ID)
                    }
                } catch (e: VoiceException) {
                    if (problem == null) problem = e.problem
                    emptyList()
                }
            }
            _voices.value = problem.let { if (it != null && found.isEmpty()) VoiceList.Unusable(it) else VoiceList.Loaded(found) }
        }
    }

    /** Speaks a sample as it would sound in a game, on this phone. */
    fun test(style: SpeakingStyle) {
        testing?.cancel()
        testing = scope.launch {
            _test.value = VoiceTest.PREPARING
            val (clip, slow) = timed(R.string.voice_sample, style)
            _test.value = if (clip == null) VoiceTest.FAILED else VoiceTest.SPEAKING
            if (clip == null) return@launch
            launch {
                // The first time includes starting the engine, so a slow one gets another chance.
                val tooSlow = slow && timed(R.string.voice_speed_sample, style).second
                if (tooSlow) _tooSlow.value = style.voice else if (_tooSlow.value == style.voice) _tooSlow.value = null
            }
            _test.value = if (phone.play(clip)) VoiceTest.IDLE else VoiceTest.FAILED
        }
    }

    /** A clip, and whether making it took longer than it plays: then a game would often have to go on without it. */
    private suspend fun timed(text: Int, style: SpeakingStyle): Pair<SpokenClip?, Boolean> {
        val started = SystemClock.elapsedRealtime()
        val clip = shelf.get(app.getString(text), style).await()
        val took = SystemClock.elapsedRealtime() - started
        if (clip != null) Log.d(TAG, "test: ${clip.durationMs} ms of speech in $took ms")
        return clip to (clip != null && took > clip.durationMs)
    }

    fun stopTest() {
        testing?.cancel()
        testing = null
        _test.value = VoiceTest.IDLE
    }

    /** No game and no settings on screen: nothing will be spoken for a while. */
    fun rest() {
        stopTest()
        shelf.clear()
        shelf.releaseEngines()
    }

    private fun options(settings: AppSettings) = NarratorOptions(
        on = settings.readAloud,
        style = SpeakingStyle(settings.voice, settings.voiceSpeed),
        explanations = settings.readExplanations,
        clockWaits = settings.clockWaitsForVoice,
    )

    private companion object {
        const val TAG = "Voice"
    }
}
