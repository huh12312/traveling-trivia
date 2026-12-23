package io.github.huh12312.travelingtrivia.ui.game

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.util.Log
import androidx.annotation.RawRes
import io.github.huh12312.travelingtrivia.R
import java.util.concurrent.Executors

/** The app's own sound effects (made by `tools/make_sounds.py`). */
enum class Sfx(@param:RawRes val res: Int, val volume: Float = 1f) {
    TAP(R.raw.sfx_tap, 0.7f),
    LOCK(R.raw.sfx_lock),
    CORRECT(R.raw.sfx_correct),
    WRONG(R.raw.sfx_wrong),
    TIME_UP(R.raw.sfx_time_up),
    TICK(R.raw.sfx_tick, 0.7f),
    QUESTION(R.raw.sfx_question, 0.8f),
    JOIN(R.raw.sfx_join),
    STREAK(R.raw.sfx_streak),
    WIN(R.raw.sfx_win),
    FINISH(R.raw.sfx_finish),
}

/**
 * Plays [Sfx] through a [SoundPool] at the media volume. Loaded once when a game begins and released when it ends;
 * it lives in the application so rotating the device does not reload anything. Every call returns at once: all
 * work happens on one background thread, and an effect that failed to load (or has not loaded yet) is silent.
 */
class SoundEffects(context: Context) {
    private val app = context.applicationContext
    private val worker = Executors.newSingleThreadExecutor { Thread(it, "sound-effects").apply { isDaemon = true } }

    // Only touched on the worker.
    private var pool: SoundPool? = null
    private val ids = HashMap<Sfx, Int>()
    private val streams = ArrayDeque<Int>()

    /** Whether the player is looking at the app. While it is not in front, games make no sound or vibration. */
    @Volatile
    var inFront = false
        private set

    /** Someone is speaking: play more softly, under the voice. */
    @Volatile
    var underVoice = false

    fun resume() {
        inFront = true
    }

    /** @param cutOff also stop what is playing now; not wanted when the screen is only being rebuilt */
    fun pause(cutOff: Boolean) {
        inFront = false
        if (cutOff) onWorker {
            streams.forEach { pool?.stop(it) }
            streams.clear()
        }
    }

    fun load() = onWorker {
        if (pool != null) return@onWorker
        val created = SoundPool.Builder()
            .setMaxStreams(MAX_STREAMS)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build(),
            )
            .build()
        pool = created
        // Called on the main thread. Playing an id that never got here is a no-op in SoundPool.
        created.setOnLoadCompleteListener { _, id, status ->
            if (status == 0) Log.d(TAG, "Loaded sound $id of ${Sfx.entries.size}") else Log.w(TAG, "Sound $id did not load ($status)")
        }
        for (sfx in Sfx.entries) {
            runCatching { ids[sfx] = created.load(app, sfx.res, 1) }.onFailure { Log.w(TAG, "Could not load $sfx", it) }
        }
    }

    fun play(sfx: Sfx) = onWorker {
        // Checked here, last thing, so a sound asked for just before the app was left stays silent too.
        if (!inFront) return@onWorker
        val id = ids[sfx] ?: return@onWorker
        val volume = if (underVoice) sfx.volume * UNDER_VOICE else sfx.volume
        val stream = pool?.play(id, volume, volume, 1, 0, 1f) ?: return@onWorker
        if (streams.size == MAX_STREAMS) streams.removeFirst()
        streams.addLast(stream)
    }

    fun release() = onWorker {
        pool?.release()
        pool = null
        ids.clear()
        streams.clear()
    }

    private fun onWorker(block: () -> Unit) = worker.execute {
        runCatching(block).onFailure { Log.w(TAG, "Sound effects problem", it) }
    }

    private companion object {
        const val TAG = "SoundEffects"
        const val MAX_STREAMS = 4
        const val UNDER_VOICE = 0.35f
    }
}
