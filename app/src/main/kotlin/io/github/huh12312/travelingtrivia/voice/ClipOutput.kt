package io.github.huh12312.travelingtrivia.voice

import kotlinx.coroutines.flow.StateFlow

/** Somewhere to play clips: this phone, or later a TV. The [Narrator] uses the first in its list that is [ready]. */
interface ClipOutput {
    /**
     * Whether a clip given to [play] now would be heard. When it turns false the narrator moves on to the next output that is
     * ready, and starts the sentence again there; with none ready the game goes on in silence, at its usual pace.
     */
    val ready: StateFlow<Boolean>

    /** Roughly how long after [play] is called the first sound is heard. The clock of a question waits for this too. */
    val startDelayMs: Long get() = 0

    /**
     * Plays [clip], in place of anything still playing, and returns when it is over. Cancelling it stops the sound.
     * The file is there until a dozen newer clips have been made or the game ends.
     * @return false if it was not heard to the end: refused, failed or stopped
     */
    suspend fun play(clip: SpokenClip): Boolean

    /** Silence at once. Harmless when nothing is playing. */
    fun stop()
}
