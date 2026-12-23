package io.github.huh12312.travelingtrivia.core.tv

import kotlinx.coroutines.Deferred
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.selects.select
import java.util.Base64

/**
 * A short piece of sound for TVs to play, such as a question being read out.
 *
 * @param id names the clip in logs and messages; at most [MAX_NAME] characters of it are used
 * @param mime what [bytes] are: `audio/wav`, `audio/mp4` (AAC) and `audio/ogg` (Opus) are fine on a Chromecast. Browsers vary; WAV plays everywhere
 * @param questionIndex the question it belongs to (`RoundState.index`). A TV then plays it only while that question is
 * on screen: one that arrives early waits for it, one that arrives late is dropped. Null: play it at once.
 */
class TvClip(val id: String, val mime: String, val bytes: ByteArray, val questionIndex: Int? = null) {
    /** False: too large or empty, and no TV will be sent it. */
    val isPlayable: Boolean get() = bytes.size in 1..MAX_BYTES

    internal val pieces: Int get() = (bytes.size + PIECE_BYTES - 1) / PIECE_BYTES

    internal fun piece(index: Int): TvMessage.Clip {
        val from = index * PIECE_BYTES
        val part = bytes.copyOfRange(from, minOf(from + PIECE_BYTES, bytes.size))
        return TvMessage.Clip(
            id = id.take(MAX_NAME),
            mime = mime.take(MAX_NAME),
            index = index,
            count = pieces,
            data = Base64.getEncoder().encodeToString(part),
            question = questionIndex?.let { it + 1 },
        )
    }

    companion object {
        /** 20 seconds of 16-bit mono WAV at 48 kHz, with a little to spare. */
        const val MAX_BYTES = 2 * 1024 * 1024

        /** 48,000 characters once encoded, which with everything around them stays well below [TvMessage.MAX_BYTES]. */
        const val PIECE_BYTES = 36_000

        const val MAX_NAME = 64
    }
}

/** The way to make sound come out of the TVs that show a game, whatever they are connected by. */
interface TvAudio {
    /** Whether there is a TV that would play a clip now. A browser counts once somebody there has turned the sound on. */
    val ready: StateFlow<Boolean>

    /**
     * Sends [clip] to every TV, in place of whatever they were playing. It plays once and stops when the question
     * changes, or is revealed.
     *
     * Suspends until the first TV has all of it, or none will: not until it has been played. Cancelling only stops the
     * waiting; use [stop] to take the clip back.
     * @return whether at least one TV that can play it has it
     */
    suspend fun play(clip: TvClip): Boolean

    /** Silence, now. */
    fun stop()
}

/** Waits for the first true among these, or for all to be false. */
suspend fun Collection<Deferred<Boolean>>.anyTrue(): Boolean {
    val waiting = toMutableList()
    while (waiting.isNotEmpty()) {
        val (answered, yes) = select { waiting.forEach { d -> d.onAwait { d to it } } }
        if (yes) return true
        waiting -= answered
    }
    return false
}
