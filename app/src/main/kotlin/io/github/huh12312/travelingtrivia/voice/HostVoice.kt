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

/** A voice for the picker in Settings. */
data class VoiceOption(val ref: VoiceRef, val name: String)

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
    private val engines: List<VoiceEngine> = listOf(AndroidVoiceEngine(app))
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

    /** Looks again at which voices there are, for instance after the player has been to install one. */
    fun refresh() {
        scope.launch {
            var problem: VoiceProblem? = null
            val home = app.resources.configuration.locales[0]
            val found = engines.flatMap { engine ->
                try {
                    VoiceChoice.names(engine.voices(), home).map { (voice, name) -> VoiceOption(VoiceRef(engine.id, voice.id), name) }
                } catch (e: VoiceException) {
                    problem = e.problem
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
            val clip = shelf.get(app.getString(R.string.voice_sample), style).await()
            _test.value = if (clip == null) VoiceTest.FAILED else VoiceTest.SPEAKING
            if (clip != null) _test.value = if (phone.play(clip)) VoiceTest.IDLE else VoiceTest.FAILED
        }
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
