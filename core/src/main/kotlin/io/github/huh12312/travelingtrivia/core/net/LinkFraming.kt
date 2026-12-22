package io.github.huh12312.travelingtrivia.core.net

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer

/**
 * Carries text messages over a transport that limits the size of one payload. The sending side cuts each
 * message into chunks with a [Splitter]; the receiving side puts them together again with a [Reassembler].
 * Use one of each per direction of a connection, and new ones for a new connection.
 *
 * The transport has to deliver chunks reliably and in order, and the chunks of one message have to be sent
 * without another message's in between. Neither class is thread-safe.
 *
 * A chunk is a [HEADER_BYTES] header (a marker byte, then message id, chunk index and chunk count as
 * big-endian ints) followed by its share of the message's UTF-8 bytes. Characters may be cut in two; the
 * text is only decoded once it is whole.
 */
object LinkFraming {
    const val HEADER_BYTES = 13
    private const val MARKER: Byte = 0x54

    /** @param maxChunkBytes the most the transport takes in one payload, header included */
    class Splitter(private val maxChunkBytes: Int, private val maxMessageBytes: Int = MessageLinks.MAX_MESSAGE_BYTES) {
        private var nextId = 0

        init {
            require(maxChunkBytes > HEADER_BYTES) { "Chunks of $maxChunkBytes bytes leave no room for content" }
        }

        /** The chunks to send, in order; at least one, even for an empty text. @throws IllegalArgumentException if [text] is over the limit */
        fun split(text: String): List<ByteArray> {
            val bytes = text.encodeToByteArray()
            require(bytes.size <= maxMessageBytes) { "A message of ${bytes.size} bytes is over the limit of $maxMessageBytes" }
            val room = maxChunkBytes - HEADER_BYTES
            val count = if (bytes.isEmpty()) 1 else (bytes.size - 1) / room + 1
            val id = nextId++
            return List(count) { index ->
                val from = index * room
                val length = minOf(room, bytes.size - from)
                ByteBuffer.allocate(HEADER_BYTES + length).put(MARKER).putInt(id).putInt(index).putInt(count).put(bytes, from, length).array()
            }
        }
    }

    sealed interface Result {
        /** The chunk completed this message. */
        data class Message(val text: String) : Result

        /** The chunk was fine; more are needed. */
        data object Incomplete : Result

        /**
         * The chunk was not what had to come next, and has been discarded along with any unfinished message.
         * A message is therefore missing, so the link has broken its promise and should be closed.
         */
        data class Rejected(val reason: String) : Result
    }

    /** Never throws, whatever it is fed, and never holds more than [maxMessageBytes] of content. */
    class Reassembler(private val maxMessageBytes: Int = MessageLinks.MAX_MESSAGE_BYTES) {
        private var partial = ByteArrayOutputStream()
        private var id = 0
        private var count = 0

        /** Index of the chunk that has to come next; 0 between messages. */
        private var expected = 0
        private var lastCompleted: Int? = null

        fun accept(chunk: ByteArray): Result {
            if (chunk.size < HEADER_BYTES || chunk[0] != MARKER) return reject("not a chunk")
            val header = ByteBuffer.wrap(chunk, 1, HEADER_BYTES - 1)
            val chunkId = header.getInt()
            val index = header.getInt()
            val chunkCount = header.getInt()
            val length = chunk.size - HEADER_BYTES

            if (index !in 0 until chunkCount) return reject("chunk $index of $chunkCount")
            if (length == 0 && chunkCount > 1) return reject("empty chunk")
            if (index != expected) return reject("chunk $index instead of $expected")
            if (index == 0) {
                if (chunkId == lastCompleted) return reject("message $chunkId again")
                id = chunkId
                count = chunkCount
            } else if (chunkId != id || chunkCount != count) {
                return reject("a chunk of another message")
            }
            // Every chunk still to come holds at least a byte, so a hopeless message is turned down at its first.
            if (partial.size().toLong() + length + (count - index - 1) > maxMessageBytes) return reject("message over $maxMessageBytes bytes")

            partial.write(chunk, HEADER_BYTES, length)
            expected = index + 1
            if (expected < count) return Result.Incomplete

            val bytes = partial.toByteArray()
            reset()
            lastCompleted = id
            return try {
                Result.Message(bytes.decodeToString(throwOnInvalidSequence = true))
            } catch (_: CharacterCodingException) {
                Result.Rejected("not UTF-8 text")
            }
        }

        private fun reject(reason: String): Result {
            reset()
            return Result.Rejected(reason)
        }

        private fun reset() {
            partial = ByteArrayOutputStream()
            expected = 0
        }
    }
}
