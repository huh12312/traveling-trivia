package io.github.huh12312.travelingtrivia.net.nearby

import io.github.huh12312.travelingtrivia.core.net.MessageLink
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * One Nearby connection as a [MessageLink]: each message is one BYTES payload, which Nearby delivers whole and
 * in order. Whoever made the connection passes on its events: [onBytes], [onFailed] and [lost].
 *
 * @param onEnded called once, when the link has ended for whatever reason
 */
class NearbyLink(
    private val endpointId: String,
    private val radio: NearbyRadio,
    private val onEnded: (NearbyLink) -> Unit = {},
) : MessageLink, PayloadEvents {
    private val incoming = Channel<String>(Channel.UNLIMITED)
    private val ended = CompletableDeferred<Unit>()
    private val closing = AtomicBoolean(false)
    private val sending = Mutex()

    /** Payloads handed to Nearby that it has not reported on yet. */
    private val inFlight: MutableSet<CompletableDeferred<Boolean>> = ConcurrentHashMap.newKeySet()

    /** Suspends until the payload has been transferred, so at most one is under way and the caller feels a slow link. */
    override suspend fun send(text: String) {
        val bytes = text.encodeToByteArray()
        if (bytes.size > NearbyRadio.MAX_PAYLOAD_BYTES) {
            cut()
            throw IOException("A message of ${bytes.size} bytes is more than Nearby takes")
        }
        sending.withLock {
            if (closing.get() || ended.isCompleted) throw IOException("The link is closed")
            val transfer = CompletableDeferred<Boolean>()
            inFlight += transfer
            radio.send(endpointId, bytes) { ok ->
                transfer.complete(ok)
                inFlight -= transfer
            }
            if (!settled(transfer)) {
                cut()
                throw IOException("The link broke")
            }
        }
    }

    override suspend fun receive(): String? = incoming.receiveCatching().getOrNull()

    /** Waits for what is still under way, then disconnects. Cancelling it disconnects at once. */
    override suspend fun close(reason: String?) {
        try {
            if (closing.compareAndSet(false, true)) {
                if (inFlight.toList().all { settled(it) } && !ended.isCompleted) delay(FLUSH_GRACE_MS)
            } else {
                ended.await()
            }
        } finally {
            cut()
        }
    }

    /** False if the transfer failed or the link ended first. */
    private suspend fun settled(transfer: CompletableDeferred<Boolean>): Boolean = select {
        transfer.onAwait { it }
        ended.onAwait { false }
    }

    override fun onBytes(bytes: ByteArray) {
        val text = try {
            bytes.decodeToString(throwOnInvalidSequence = true)
        } catch (_: CharacterCodingException) {
            return cut()
        }
        incoming.trySend(text)
    }

    /** A message is missing, and a link that has lost one has to end. */
    override fun onFailed() = cut()

    /** Nearby says that the other side is gone. */
    fun lost() {
        end()
    }

    /** Disconnects now. Harmless once the link has ended: by then its endpoint may be in use by a newer one. */
    fun cut() {
        if (end()) radio.disconnect(endpointId)
    }

    private fun end(): Boolean {
        if (!ended.complete(Unit)) return false
        incoming.close()
        onEnded(this)
        return true
    }

    private companion object {
        /** "Transferred" is our side's view, and disconnecting discards what is unfinished, so allow the last message a moment. */
        const val FLUSH_GRACE_MS = 150L
    }
}
