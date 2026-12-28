package io.github.huh12312.travelingtrivia.voicepack

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.github.csukuangfj.piper.phonemize.piperPhonemizeInitialize
import com.github.csukuangfj.piper.phonemize.piperPhonemizeText
import com.k2fsa.sherpa.onnx.GenerationConfig
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsKokoroModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import java.io.File
import java.io.IOException
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/** The voice cannot speak right now, and why, for the log. */
class SpeechException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * The model itself. It takes about 500 MB of memory, so it is loaded when there is something to say and let go of when nothing
 * has been said for a while. One request at a time; others wait their turn. There is one for the whole app.
 */
class Kokoro private constructor(private val app: Context) {
    private val lock = Any()
    private var model: OfflineTts? = null
    private var phonemizerReady = false
    private val idle = Executors.newSingleThreadScheduledExecutor { Thread(it, "kokoro-idle").apply { isDaemon = true } }
    private var unloading: ScheduledFuture<*>? = null

    /**
     * Speaks [text] piece by piece: [onAudio] gets each piece as soon as it is there, 16-bit mono at [SAMPLE_RATE], and says
     * whether to go on. Blocks. A piece that has been started is always finished, which can take a few seconds.
     *
     * @throws SpeechException if there is nothing to hear, or no more
     */
    fun speak(text: String, voice: KokoroVoice, speed: Float, wanted: () -> Boolean, onAudio: (ByteArray) -> Boolean) = synchronized(lock) {
        unloading?.cancel(false)
        try {
            if (!wanted()) return@synchronized
            val pieces = pronounce(text, voice)
            if (pieces.isEmpty()) return@synchronized
            val model = load()
            for (piece in pieces) {
                if (!wanted()) return@synchronized
                val samples = say(model, piece, voice, speed)
                if (!onAudio(Sound.pcm(Sound.trim(samples, SAMPLE_RATE), voice.gain))) return@synchronized
            }
        } finally {
            unloading = idle.schedule(::unload, IDLE_MINUTES, TimeUnit.MINUTES)
        }
    }

    /** Loads the model now, so that the next [speak] starts at once. */
    fun prepare() = synchronized(lock) {
        load()
        Unit
    }

    private fun say(model: OfflineTts, phonemes: String, voice: KokoroVoice, speed: Float): FloatArray {
        val request = GenerationConfig(
            sid = voice.speaker,
            speed = speed,
            silenceScale = 1f,
            phonemeCodepoints = arrayOf(phonemes.codePoints().toArray()),
        )
        // Twice, because the noise that Kokoro starts from is different every time.
        repeat(2) {
            val audio = model.generateWithConfig("", request)
            if (audio.sampleRate == SAMPLE_RATE && Sound.isSpeech(audio.samples)) return audio.samples
            Log.w(TAG, "Unusable sound: ${audio.samples.size} samples at ${audio.sampleRate} Hz")
        }
        throw SpeechException("The model returned no speech")
    }

    /** What to say, as Kokoro's phonemes. Empty when there is nothing in [text] that can be said. */
    private fun pronounce(text: String, voice: KokoroVoice): List<String> {
        if (!phonemizerReady) {
            val data = unpackPhonemes()
            if (piperPhonemizeInitialize(data.path) < 0) throw SpeechException("espeak-ng did not start")
            phonemizerReady = true
        }
        val british = voice.locale.country == "GB"
        val sentences = EspeakInput.parts(Phonemes.readable(text)).flatMap { part ->
            val result = piperPhonemizeText(part, if (british) "en-gb-x-rp" else "en-us")
                ?: throw SpeechException("espeak-ng could not read the text")
            try {
                result.getAllPhonemesAsStrings()
            } finally {
                result.close()
            }
        }
        return Phonemes.pieces(sentences.map { Phonemes.toKokoro(it, british) }).filter { piece -> piece.any(Char::isLetter) }
    }

    private fun load(): OfflineTts {
        model?.let { return it }
        val memory = memory(app)
        if (memory.lowMemory || !isEnough(memory.totalMem)) {
            throw SpeechException("Not enough memory: ${memory.availMem shr 20} of ${memory.totalMem shr 20} MB free")
        }
        val started = SystemClock.elapsedRealtime()
        val threads = Cores.forSpeaking()
        val config = OfflineTtsConfig(
            model = OfflineTtsModelConfig(
                kokoro = OfflineTtsKokoroModelConfig(model = "kokoro/model.onnx", voices = "kokoro/voices.bin", tokens = "kokoro/tokens.txt"),
                numThreads = threads,
            ),
        )
        return try {
            OfflineTts(app.assets, config)
        } catch (e: IllegalArgumentException) {
            throw SpeechException("The model did not load", e)
        }.also {
            model = it
            Log.i(TAG, "Loaded in ${SystemClock.elapsedRealtime() - started} ms, $threads threads")
        }
    }

    /** Lets go of the model. Waits for a request that is being worked on. */
    fun unload() = synchronized(lock) {
        unloading?.cancel(false)
        model?.let {
            it.free()
            Log.i(TAG, "Unloaded")
        }
        model = null
    }

    /** For when Android runs short of memory: without waiting for anything. */
    fun unloadSoon() {
        idle.execute(::unload)
    }

    /** espeak-ng reads its data from real files. They are under 1 MB, and copied afresh after an update of this app. */
    private fun unpackPhonemes(): File {
        val version = app.packageManager.getPackageInfo(app.packageName, 0).lastUpdateTime
        val home = File(app.noBackupFilesDir, "espeak")
        val dir = File(home, "$version/$ESPEAK_DATA")
        val complete = File(home, "$version/complete")
        if (complete.exists()) return dir
        try {
            home.deleteRecursively()
            copyAssets(ESPEAK_DATA, dir)
            complete.createNewFile()
        } catch (e: IOException) {
            throw SpeechException("No room for espeak-ng's data", e)
        }
        return dir
    }

    private fun copyAssets(path: String, to: File) {
        val inside = app.assets.list(path).orEmpty()
        if (inside.isEmpty()) {
            app.assets.open(path).use { input -> to.outputStream().use(input::copyTo) }
        } else {
            to.mkdirs()
            inside.forEach { copyAssets("$path/$it", File(to, it)) }
        }
    }

    companion object {
        const val SAMPLE_RATE = 24_000
        const val TAG = "KokoroVoice"
        private const val ESPEAK_DATA = "espeak-ng-data"
        private const val IDLE_MINUTES = 3L

        /** Phones sold with 3 GB report a little less. Below that, loading the model would push everything else out. */
        private const val LEAST_MEMORY = 2_600L shl 20

        /** Whether a device with [totalMemory] bytes can run this at all. */
        fun isEnough(totalMemory: Long) = totalMemory >= LEAST_MEMORY

        fun runsHere(context: Context) = isEnough(memory(context).totalMem)

        private fun memory(context: Context) =
            ActivityManager.MemoryInfo().also(context.getSystemService(ActivityManager::class.java)::getMemoryInfo)

        @Volatile
        @SuppressLint("StaticFieldLeak") // The application, which is there for as long as the process.
        private var instance: Kokoro? = null

        fun get(context: Context): Kokoro = instance ?: synchronized(this) {
            instance ?: Kokoro(context.applicationContext).also { instance = it }
        }
    }
}
