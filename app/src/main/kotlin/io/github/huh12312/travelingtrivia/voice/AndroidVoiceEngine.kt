package io.github.huh12312.travelingtrivia.voice

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.util.Log
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * An Android text-to-speech engine. By default the phone's own voice: whichever engine is set in Android's settings. Free, and
 * works offline: voices that need a network are left out. The engine is an app of its own, connected to when first needed. It
 * writes WAV files, at a sample rate of its choosing (Google's uses 24 kHz, mono, 16 bit).
 *
 * @param enginePackage this engine and no other, such as the [VoiceApp]
 * @param isThere whether that engine is on this device
 * @param nameOf what that engine's voices are called, by id; null for one that is not its own
 */
class AndroidVoiceEngine(
    context: Context,
    override val id: String = "android",
    private val enginePackage: String? = null,
    private val isThere: () -> Boolean = { true },
    private val nameOf: (String) -> String? = { null },
) : VoiceEngine {
    private val app = context.applicationContext

    /** The voice app has a large model to load, and finishes the sentence it is on. */
    override val clipTimeoutMs: Long = if (enginePackage == null) VoiceEngine.CLIP_TIMEOUT_MS else 30_000L
    private val lock = Mutex()
    private var connection: TextToSpeech? = null
    private val waiting = ConcurrentHashMap<String, CompletableDeferred<Boolean>>()
    private var count = 0

    override suspend fun voices(): List<VoiceInfo> = use { tts ->
        tts.english().map(::info).also { if (it.isEmpty() && !tts.hasEnglish()) giveUp() }
    }

    override suspend fun synthesize(text: String, voice: VoiceInfo?, speed: Float, into: File): SpokenClip = use { tts ->
        val installed = tts.english()
        val chosen = voice?.id ?: VoiceChoice.best(installed.map(::info), Locale.getDefault())?.id
        val set = installed.firstOrNull { it.name == chosen }?.let(tts::setVoice)
        if (set != TextToSpeech.SUCCESS && tts.setLanguage(Locale.US) < TextToSpeech.LANG_AVAILABLE) giveUp()
        tts.setSpeechRate(speed)
        val utterance = "clip-${count++}"
        val done = CompletableDeferred<Boolean>()
        waiting[utterance] = done
        var finished = false
        try {
            val said = text.take(TextToSpeech.getMaxSpeechInputLength())
            if (tts.synthesizeToFile(said, Bundle(), into, utterance) != TextToSpeech.SUCCESS) {
                disconnect()
                throw VoiceException(VoiceProblem.FAILED, "The engine did not take the text")
            }
            val worked = done.await()
            finished = true
            if (!worked) {
                // It may have crashed or been updated: start afresh next time.
                disconnect()
                throw VoiceException(VoiceProblem.FAILED, "The engine gave up")
            }
        } finally {
            waiting -= utterance
            if (!finished) connection?.stop()
        }
        try {
            WavFile.read(into)
        } catch (e: IOException) {
            throw VoiceException(VoiceProblem.FAILED, "Not a usable file", e)
        }
    }

    override fun release() {
        RELEASES.launch { lock.withLock { disconnect() } }
    }

    private suspend fun <T> use(block: suspend (TextToSpeech) -> T): T = withContext(Dispatchers.IO) { lock.withLock { block(connect()) } }

    private suspend fun connect(): TextToSpeech {
        connection?.let { return it }
        if (enginePackage == null) return start()
        if (!isThere()) throw VoiceException(VoiceProblem.NO_ENGINE, "$enginePackage is not installed")
        // Android can take a moment to find an engine that has only just been installed or updated.
        repeat(ATTEMPTS - 1) {
            try {
                return start()
            } catch (e: VoiceException) {
                Log.d(TAG, "Trying again: ${e.message}")
                delay(RETRY_MS)
            }
        }
        return start()
    }

    private suspend fun start(): TextToSpeech {
        val started = CompletableDeferred<Int>()
        val tts = withContext(Dispatchers.Main) { TextToSpeech(app, { started.complete(it) }, enginePackage) }
        var ready = false
        try {
            ready = withTimeoutOrNull(START_TIMEOUT_MS) { started.await() } == TextToSpeech.SUCCESS
            if (!ready) throw VoiceException(VoiceProblem.NO_ENGINE, "Text-to-speech did not start; engines: ${runCatching { tts.engines.size }.getOrNull()}")
            // When Android cannot reach the engine asked for, it quietly connects to the default one instead.
            if (enginePackage != null && tts.english().none { nameOf(it.name) != null }) {
                ready = false
                throw VoiceException(VoiceProblem.NO_ENGINE, "Some other engine answered for $enginePackage")
            }
        } finally {
            if (!ready) tts.shutdown()
        }
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) = Unit
            override fun onDone(id: String?) = finish(id, true)

            @Deprecated("Still abstract", ReplaceWith("onError(id, TextToSpeech.ERROR)"))
            override fun onError(id: String?) = finish(id, false)
            override fun onError(id: String?, errorCode: Int) {
                Log.w(TAG, "Text-to-speech error $errorCode")
                finish(id, false)
            }

            override fun onStop(id: String?, interrupted: Boolean) = finish(id, false)
        })
        Log.d(TAG, "Connected to ${enginePackage ?: tts.defaultEngine}")
        connection = tts
        return tts
    }

    private fun finish(id: String?, worked: Boolean) {
        id?.let(waiting::get)?.complete(worked)
    }

    /** With [lock] held. */
    private fun disconnect() {
        connection?.shutdown()
        connection = null
    }

    /** Not even a default English voice. It looks just like this when the engine has been removed or switched off, so start afresh next time. */
    private fun giveUp(): Nothing {
        disconnect()
        throw VoiceException(VoiceProblem.NO_VOICE, "No English voice")
    }

    private fun TextToSpeech.hasEnglish() = isLanguageAvailable(Locale.US) >= TextToSpeech.LANG_AVAILABLE

    /** Installed English voices that need no network. An engine from before voices could be listed has none. */
    private fun TextToSpeech.english(): List<Voice> = runCatching { voices }.getOrNull().orEmpty().filterNotNull().filter {
        it.locale.language == Locale.ENGLISH.language && !it.isNetworkConnectionRequired &&
            TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features.orEmpty()
    }

    private fun info(voice: Voice) = VoiceInfo(voice.name, voice.locale.toLanguageTag(), voice.quality, nameOf(voice.name))

    private companion object {
        const val TAG = "Voice"
        const val START_TIMEOUT_MS = 8_000L
        const val ATTEMPTS = 3
        const val RETRY_MS = 500L

        /** Disconnecting has to wait its turn, and there may be no other scope left to do it in. */
        val RELEASES = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}
