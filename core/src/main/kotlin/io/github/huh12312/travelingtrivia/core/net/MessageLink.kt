package io.github.huh12312.travelingtrivia.core.net

import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import io.ktor.websocket.WebSocketSession
import io.ktor.websocket.close
import io.ktor.websocket.readText
import kotlinx.coroutines.channels.Channel
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean

/**
 * One connection between a player's device and a [RoomServer], carrying whole text messages (what
 * [Protocol.encode] produces) both ways. This is all the server and [RemoteGameSession] know about a
 * transport: a WebSocket is one, and so is anything else that can keep the promises below, such as Bluetooth.
 *
 * An implementation must provide:
 * - **Order and reliability.** The peer receives each message whole, once, and in the order the [send] calls
 *   were made. A link that has lost or damaged a message must end rather than carry on without it.
 * - **An end.** When the peer closes, or the transport decides it is gone, [receive] returns null (after
 *   anything that had already arrived) and [send] fails. There is no heartbeat above this interface: if the
 *   transport cannot notice a vanished peer by itself, the implementation has to.
 * - **Thread safety.** All three functions may be called from any thread. [send] and [close] may run while
 *   [receive] is waiting. The callers in this package use one sender and one receiver at a time.
 * - **Cancellation.** All three must be cancellable suspension points and must not block the calling thread.
 *
 * A link is used for one connection only; reconnecting means a new link.
 */
interface MessageLink {
    /**
     * Hands over one message. Should suspend while the transport is congested, which is the only backpressure
     * there is: the caller queues meanwhile. Returning does not mean that the peer has it yet.
     *
     * @throws IOException if the link has ended, whichever side ended it
     */
    suspend fun send(text: String)

    /**
     * The next message, waiting for one if need be; null once the link has ended, and on every call after that.
     * Messages that arrive while nobody is receiving must be kept, not dropped.
     */
    suspend fun receive(): String?

    /**
     * Ends the link for both sides. Messages already accepted by [send] must still be delivered if the peer is
     * there, since the last one often explains why: flush first, then disconnect. The callers allow this a
     * moment and then cancel it, at which point the link should be cut without further ado.
     *
     * Safe to call more than once and after the link has ended.
     *
     * @param reason for diagnostics; the peer need not get to see it
     */
    suspend fun close(reason: String? = null)
}

object MessageLinks {
    /** The largest message, in UTF-8 bytes, that a [RoomServer] accepts. A peer that sends more is hung up on. */
    const val MAX_MESSAGE_BYTES = 512 * 1024

    /**
     * Two ends of a link within this process: what one sends, the other receives. Closing either end ends both,
     * once the messages already sent have been received. Meant for tests and for trying things out without a radio.
     */
    fun pair(): Pair<MessageLink, MessageLink> {
        val there = Channel<String>(Channel.UNLIMITED)
        val back = Channel<String>(Channel.UNLIMITED)
        return InMemoryLink(there, back) to InMemoryLink(back, there)
    }

    internal fun isOversized(text: String): Boolean = when {
        text.length > MAX_MESSAGE_BYTES -> true
        text.length <= MAX_MESSAGE_BYTES / 3 -> false // a char is never more than 3 bytes
        else -> text.encodeToByteArray().size > MAX_MESSAGE_BYTES
    }
}

private class InMemoryLink(private val outgoing: Channel<String>, private val incoming: Channel<String>) : MessageLink {
    override suspend fun send(text: String) {
        if (outgoing.trySend(text).isFailure) throw IOException("The link is closed")
    }

    override suspend fun receive(): String? = incoming.receiveCatching().getOrNull()

    override suspend fun close(reason: String?) {
        // In this order, so that a peer whose receive() has said it is over can no longer send either.
        incoming.close()
        outgoing.close()
    }
}

/** A WebSocket, client or server side, as a link: one message per text frame. Ktor's pings notice a vanished peer. */
internal class WebSocketLink(private val session: WebSocketSession) : MessageLink {
    private val closed = AtomicBoolean(false)

    override suspend fun send(text: String) = session.send(Frame.Text(text))

    override suspend fun receive(): String? {
        while (true) {
            val frame = session.incoming.receiveCatching().getOrNull() ?: return null
            if (frame is Frame.Text) return frame.readText()
        }
    }

    override suspend fun close(reason: String?) {
        // A close frame has room for 123 bytes of reason.
        if (closed.compareAndSet(false, true)) session.close(CloseReason(CloseReason.Codes.NORMAL, reason.orEmpty().take(40)))
    }
}
