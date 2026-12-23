package io.github.huh12312.travelingtrivia.voicepack

import android.content.ComponentCallbacks2
import android.media.AudioFormat
import android.speech.tts.SynthesisCallback
import android.speech.tts.SynthesisRequest
import android.speech.tts.TextToSpeech
import android.speech.tts.TextToSpeechService
import android.speech.tts.Voice
import android.util.Log
import java.util.Locale

/** Kokoro as an Android text-to-speech engine, for any app that asks for one. Android calls [onSynthesizeText] for one request at a time. */
class VoiceService : TextToSpeechService() {
    private val kokoro by lazy { Kokoro.get(this) }

    @Volatile
    private var stopped = false

    override fun onDestroy() {
        // Nobody is connected any more.
        kokoro.unloadSoon()
        super.onDestroy()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        @Suppress("DEPRECATION") // Still sent before Android 14.
        val pressing = level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL || level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND
        if (pressing) kokoro.unloadSoon()
    }

    // ---- voices and languages; Android asks with three-letter codes ----

    override fun onIsLanguageAvailable(lang: String?, country: String?, variant: String?): Int = when {
        !KokoroVoices.isEnglish(lang) -> TextToSpeech.LANG_NOT_SUPPORTED
        KokoroVoices.isBritish(country) || KokoroVoices.isAmerican(country) -> TextToSpeech.LANG_COUNTRY_AVAILABLE
        else -> TextToSpeech.LANG_AVAILABLE
    }

    override fun onLoadLanguage(lang: String?, country: String?, variant: String?): Int = onIsLanguageAvailable(lang, country, variant)

    override fun onGetLanguage(): Array<String> = arrayOf(Locale.US.isO3Language, Locale.US.isO3Country, "")

    override fun onGetVoices(): List<Voice> = KokoroVoices.all.map {
        Voice(it.id, it.locale, it.quality, Voice.LATENCY_VERY_HIGH, false, emptySet())
    }

    override fun onGetDefaultVoiceNameFor(lang: String?, country: String?, variant: String?): String? = KokoroVoices.forLanguage(lang, country)?.id

    override fun onIsValidVoiceName(voiceName: String?): Int = if (KokoroVoices.byId(voiceName) != null) TextToSpeech.SUCCESS else TextToSpeech.ERROR

    override fun onLoadVoice(voiceName: String?): Int = onIsValidVoiceName(voiceName)

    // ---- speaking ----

    override fun onStop() {
        stopped = true
    }

    override fun onSynthesizeText(request: SynthesisRequest, callback: SynthesisCallback) {
        stopped = false
        val voice = KokoroVoices.byId(request.voiceName) ?: KokoroVoices.forLanguage(request.language, request.country)
        if (voice == null) {
            callback.error(TextToSpeech.ERROR_NOT_INSTALLED_YET)
            return
        }
        val speed = (request.speechRate / 100f).coerceIn(0.5f, 2f)
        try {
            if (callback.start(Kokoro.SAMPLE_RATE, AudioFormat.ENCODING_PCM_16BIT, 1) != TextToSpeech.SUCCESS) return
            kokoro.speak(request.charSequenceText.toString(), voice, speed, wanted = { !stopped }) { audio -> !stopped && callback.write(audio) }
            if (!stopped) callback.done()
        } catch (e: SpeechException) {
            Log.w(Kokoro.TAG, "Not spoken: ${e.message}", e.cause)
            callback.error(TextToSpeech.ERROR_SYNTHESIS)
        }
    }

    /** False when it is no longer wanted. */
    private fun SynthesisCallback.write(audio: ByteArray): Boolean {
        var at = 0
        while (at < audio.size) {
            val n = minOf(maxBufferSize, audio.size - at)
            if (audioAvailable(audio, at, n) != TextToSpeech.SUCCESS) return false
            at += n
        }
        return true
    }
}
