package io.github.huh12312.travelingtrivia.voice

import io.github.huh12312.travelingtrivia.core.tv.TvAudio
import io.github.huh12312.travelingtrivia.core.tv.TvClip
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Speaks through the TVs that show the game: a Chromecast, or a browser where somebody has turned the sound on. Listed
 * ahead of the phone, so the voice comes out of the TV whenever one can play it and out of the phone otherwise.
 *
 * A clip is read from its file and sent only when it is time to play it. The answer's clip is on disk before the
 * reveal, and must not reach a TV early.
 */
class TvClipOutput(private val scope: CoroutineScope, private val io: CoroutineDispatcher = Dispatchers.IO) : ClipOutput {
    private val _ready = MutableStateFlow(false)
    override val ready: StateFlow<Boolean> = _ready.asStateFlow()

    /**
     * Sending the clip to the TV in pieces, and the TV starting to play it. A guess until it has been timed on a real
     * Chromecast; the clock of a question waits this much longer.
     */
    override val startDelayMs = 700L

    private var audio: TvAudio? = null

    /** The TVs are set up after the voice is, so they are handed over here, once. */
    fun attach(audio: TvAudio) {
        check(this.audio == null) { "attached twice" }
        this.audio = audio
        scope.launch { audio.ready.collect { _ready.value = it } }
    }

    override suspend fun play(clip: SpokenClip): Boolean {
        val audio = audio ?: return false
        val bytes = withContext(io) { runCatching { clip.file.readBytes() }.getOrNull() } ?: return false
        val sent = TvClip(clip.file.nameWithoutExtension, clip.format.mimeType, bytes)
        if (!sent.isPlayable) return false
        try {
            // True once a TV has all of it, which is when it starts to play.
            if (!audio.play(sent)) return false
            delay(clip.durationMs + SETTLE_MS)
            return true
        } catch (e: CancellationException) {
            audio.stop()
            throw e
        }
    }

    override fun stop() {
        audio?.stop()
    }

    private companion object {
        /** The TV's own start-up after the last piece arrives. */
        const val SETTLE_MS = 150L
    }
}
