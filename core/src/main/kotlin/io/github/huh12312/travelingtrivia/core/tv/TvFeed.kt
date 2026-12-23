package io.github.huh12312.travelingtrivia.core.tv

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.selects.onTimeout
import kotlinx.coroutines.selects.select

/**
 * Decides what one connected TV is sent, one message at a time, on any transport. The latest picture always goes first,
 * and the pieces of a clip fill the gaps, so that a long clip never holds up a reveal. A slow TV skips
 * pictures instead of falling behind. Use a new one for every connection.
 *
 * @param picture what the TV should show at this moment; null when there is nothing yet
 * @param heartbeatMs how long to stay silent at most: the TV takes a longer silence to mean that we are gone
 */
class TvFeed(private val heartbeatMs: Long = HEARTBEAT_MS, private val picture: suspend () -> TvMessage?) {
    private enum class Due { PICTURE, SOUND, END }

    private class Outgoing(val clip: TvClip) {
        val taken = CompletableDeferred<Boolean>()
        var next = 0
    }

    // Each holds "there is something to do" at most once.
    private val news = Channel<Unit>(Channel.CONFLATED)
    private val sound = Channel<Unit>(Channel.CONFLATED)

    /** Guards everything below. */
    private val lock = Any()
    private var outgoing: Outgoing? = null
    private var silence = false
    private var over = false

    /** The picture has changed. */
    fun changed() {
        news.trySend(Unit)
    }

    /** Lets [run] return once a picture that is already due has gone out. */
    fun end() {
        news.close()
    }

    /** Sends [clip] in place of any other. True once all of it has been sent, false if it never will be. */
    fun offer(clip: TvClip): Deferred<Boolean> {
        val new = Outgoing(clip)
        synchronized(lock) {
            if (over || !clip.isPlayable) {
                new.taken.complete(false)
            } else {
                outgoing?.taken?.complete(false)
                outgoing = new
                sound.trySend(Unit)
            }
        }
        return new.taken
    }

    /** Drops what is on its way and has the TV stop what it is playing. */
    fun silence() {
        synchronized(lock) {
            outgoing?.taken?.complete(false)
            outgoing = null
            silence = true
            sound.trySend(Unit)
        }
    }

    /**
     * Feeds the TV until [end] is called, the picture is a goodbye, or [send] fails (returns false or throws).
     * @return false if [send] failed
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    suspend fun run(send: suspend (TvMessage) -> Boolean): Boolean {
        try {
            while (true) {
                // In order of preference.
                val due = select {
                    news.onReceiveCatching { if (it.isClosed) Due.END else Due.PICTURE }
                    sound.onReceive { Due.SOUND }
                    onTimeout(heartbeatMs) { Due.PICTURE }
                }
                when (due) {
                    Due.END -> return true
                    Due.PICTURE -> {
                        val message = picture() ?: continue
                        if (!send(message)) return false
                        if (message is TvMessage.Closed) return true
                    }
                    Due.SOUND -> if (!sendSound(send)) return false
                }
            }
        } finally {
            synchronized(lock) {
                over = true
                outgoing?.taken?.complete(false)
                outgoing = null
            }
        }
    }

    private suspend fun sendSound(send: suspend (TvMessage) -> Boolean): Boolean {
        val current: Outgoing?
        val message: TvMessage
        synchronized(lock) {
            if (silence) {
                silence = false
                current = null
                message = TvMessage.StopClip
            } else {
                current = outgoing ?: return true
                message = current.clip.piece(current.next++)
            }
        }
        if (!send(message)) return false
        synchronized(lock) {
            if (current != null && outgoing === current && current.next == current.clip.pieces) {
                outgoing = null
                current.taken.complete(true)
            }
            if (outgoing != null || silence) sound.trySend(Unit)
        }
        return true
    }

    companion object {
        const val HEARTBEAT_MS = 5_000L
    }
}

/** The browsers watching one room. */
internal class TvAudience : TvAudio {
    private val lock = Any()

    /** Every connected one, and whether it can make a sound. */
    private val feeds = LinkedHashMap<TvFeed, Boolean>()
    private val _ready = MutableStateFlow(false)
    override val ready: StateFlow<Boolean> = _ready.asStateFlow()

    fun add(feed: TvFeed) = change { feeds[feed] = false }
    fun remove(feed: TvFeed) = change { feeds -= feed }
    fun sound(feed: TvFeed, on: Boolean) = change { if (feed in feeds) feeds[feed] = on }

    private inline fun change(block: () -> Unit) = synchronized(lock) {
        block()
        _ready.value = feeds.containsValue(true)
    }

    // The silent ones get it too: that is their cue to offer to turn the sound on.
    override suspend fun play(clip: TvClip): Boolean =
        synchronized(lock) { feeds.map { (feed, on) -> feed.offer(clip) to on } }.filter { it.second }.map { it.first }.anyTrue()

    override fun stop() = synchronized(lock) { feeds.keys.forEach(TvFeed::silence) }
}
