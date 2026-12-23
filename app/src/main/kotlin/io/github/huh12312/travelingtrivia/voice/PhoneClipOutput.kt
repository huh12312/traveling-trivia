package io.github.huh12312.travelingtrivia.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.util.Log
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/**
 * This phone's loudspeaker, or whatever its media sound goes to. Other apps' music is turned down while it speaks. Ready
 * whenever the app is in front; leaving the app, a call or another app taking over the sound cuts it off.
 */
class PhoneClipOutput(context: Context) : ClipOutput {
    private val audio = context.applicationContext.getSystemService(AudioManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private val _ready = MutableStateFlow(false)
    override val ready: StateFlow<Boolean> = _ready.asStateFlow()

    /** Opening the file and waking the audio hardware. */
    override val startDelayMs = 250L

    // Only touched on the main thread.
    private var player: MediaPlayer? = null
    private var ended: CompletableDeferred<Boolean>? = null
    private var hasFocus = false

    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
        .setAudioAttributes(attributes)
        .setOnAudioFocusChangeListener({ change ->
            when (change) {
                AudioManager.AUDIOFOCUS_GAIN -> player?.setVolume(1f, 1f)
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> player?.setVolume(DUCKED, DUCKED)
                else -> {
                    Log.d(TAG, "Sound taken over ($change)")
                    hasFocus = false
                    stop()
                }
            }
        }, main)
        .build()

    /** Let go of the focus only after a pause, or music would swell up between an answer and its explanation. */
    private val letGo = Runnable {
        if (hasFocus) audio.abandonAudioFocusRequest(focus)
        hasFocus = false
    }

    /** Whether the app is in front; see `SoundEffects.inFront`. */
    fun setInFront(inFront: Boolean) {
        _ready.value = inFront
        if (!inFront) {
            stop()
            main.removeCallbacks(letGo)
            letGo.run()
        }
    }

    override suspend fun play(clip: SpokenClip): Boolean = withContext(Dispatchers.Main.immediate) {
        stop()
        main.removeCallbacks(letGo)
        if (!_ready.value) return@withContext false
        if (!hasFocus) hasFocus = audio.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        if (!hasFocus) {
            Log.d(TAG, "Not now: the sound is taken, by a call perhaps")
            return@withContext false
        }
        val end = CompletableDeferred<Boolean>()
        val created = MediaPlayer()
        ended = end
        player = created
        try {
            created.setAudioAttributes(attributes)
            created.setOnPreparedListener { if (player === it) it.start() }
            created.setOnCompletionListener { end.complete(true) }
            created.setOnErrorListener { _, what, extra ->
                Log.w(TAG, "Could not play the clip ($what, $extra)")
                end.complete(false)
                true
            }
            created.setDataSource(clip.file.path)
            created.prepareAsync()
            end.await()
        } catch (e: java.io.IOException) {
            Log.w(TAG, "Could not open the clip", e)
            false
        } finally {
            created.release()
            if (player === created) player = null
            if (ended === end) ended = null
            main.removeCallbacks(letGo)
            main.postDelayed(letGo, LINGER_MS)
        }
    }

    override fun stop() {
        player?.let { runCatching { it.stop() } }
        ended?.complete(false)
    }

    private companion object {
        const val TAG = "Voice"
        const val LINGER_MS = 1_500L
        const val DUCKED = 0.3f
    }
}
