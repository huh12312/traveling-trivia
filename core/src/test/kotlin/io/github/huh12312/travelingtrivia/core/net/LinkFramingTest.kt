package io.github.huh12312.travelingtrivia.core.net

import io.github.huh12312.travelingtrivia.core.model.AnswerMode
import io.github.huh12312.travelingtrivia.core.model.Difficulty
import io.github.huh12312.travelingtrivia.core.model.GameConfig
import io.github.huh12312.travelingtrivia.core.model.GameQuestion
import io.github.huh12312.travelingtrivia.core.model.Question
import io.github.huh12312.travelingtrivia.core.model.QuestionKind
import io.github.huh12312.travelingtrivia.core.net.LinkFraming.HEADER_BYTES
import io.github.huh12312.travelingtrivia.core.net.LinkFraming.Reassembler
import io.github.huh12312.travelingtrivia.core.net.LinkFraming.Result
import io.github.huh12312.travelingtrivia.core.net.LinkFraming.Splitter
import io.github.huh12312.travelingtrivia.core.pack.PackValidator
import io.github.huh12312.travelingtrivia.core.session.GameSummary
import io.github.huh12312.travelingtrivia.core.session.PlayerState
import io.github.huh12312.travelingtrivia.core.session.RevealState
import io.github.huh12312.travelingtrivia.core.session.RoomPhase
import io.github.huh12312.travelingtrivia.core.session.RoomSnapshot
import io.github.huh12312.travelingtrivia.core.session.RoundResult
import io.github.huh12312.travelingtrivia.core.session.RoundState
import java.nio.ByteBuffer
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue

class LinkFramingTest {
    private fun feed(reassembler: Reassembler, chunks: List<ByteArray>): String {
        for (chunk in chunks.dropLast(1)) assertEquals(Result.Incomplete, reassembler.accept(chunk))
        return assertIs<Result.Message>(reassembler.accept(chunks.last())).text
    }

    private fun chunk(id: Int, index: Int, count: Int, content: ByteArray = byteArrayOf(65), marker: Byte = 0x54): ByteArray =
        ByteBuffer.allocate(HEADER_BYTES + content.size).put(marker).putInt(id).putInt(index).putInt(count).put(content).array()

    @Test
    fun `messages of every shape survive every chunk size`() {
        val texts = listOf("", "a", "plain ASCII text", "ピカチュウとは何ですか？", "🦉⚡🧙‍♂️ owl 👩‍👩‍👧‍👦", "é".repeat(50), "x".repeat(5_000))
        for (room in listOf(1, 2, 3, 4, 5, 7, 16, 1_000, 10_000)) {
            val splitter = Splitter(HEADER_BYTES + room)
            val reassembler = Reassembler()
            for (text in texts) {
                val chunks = splitter.split(text)
                assertTrue(chunks.all { it.size <= HEADER_BYTES + room })
                assertEquals(text, feed(reassembler, chunks), "with $room bytes per chunk")
            }
        }
    }

    @Test
    fun `a message is cut only when it has to be`() {
        val splitter = Splitter(HEADER_BYTES + 10)
        assertEquals(listOf(1, 1, 1, 2, 2, 3), listOf(0, 9, 10, 11, 20, 21).map { splitter.split("x".repeat(it)).size })
        assertEquals(HEADER_BYTES, splitter.split("").single().size)
        assertFailsWith<IllegalArgumentException> { Splitter(HEADER_BYTES) }
    }

    @Test
    fun `garbage is rejected and the next message still gets through`() {
        val good = Splitter(HEADER_BYTES + 4)
        val reassembler = Reassembler()
        val garbage = listOf(
            byteArrayOf(), byteArrayOf(0x54), ByteArray(HEADER_BYTES - 1) { 0x54 }, "hello, is this the game?".toByteArray(),
            chunk(9, 0, 1, marker = 0), chunk(9, 0, 0), chunk(9, 0, -1), chunk(9, -1, 2), chunk(9, 2, 2), chunk(9, 1, 2),
            chunk(9, 0, 2, byteArrayOf()), chunk(9, 0, Int.MAX_VALUE), chunk(9, 0, 1, byteArrayOf(0xC3.toByte())),
        )
        for ((i, junk) in garbage.withIndex()) {
            assertIs<Result.Rejected>(reassembler.accept(junk), "garbage $i")
            assertEquals("message $i", feed(reassembler, good.split("message $i")))
        }
        val random = Random(1)
        repeat(20_000) { reassembler.accept(random.nextBytes(random.nextInt(40)).also { if (it.isNotEmpty()) it[0] = 0x54 }) }
    }

    @Test
    fun `chunks out of order, repeated, missing or from another message are rejected`() {
        val splitter = Splitter(HEADER_BYTES + 2)
        val a = splitter.split("abcdef")
        val b = splitter.split("uvwxyz")
        val wrong = mapOf(
            "out of order" to listOf(a[0], a[2]),
            "repeated" to listOf(a[0], a[1], a[1]),
            "restarted" to listOf(a[0], a[0]),
            "foreign" to listOf(a[0], b[1]),
            "interleaved" to listOf(a[0], b[0]),
            "different count" to listOf(chunk(5, 0, 3), chunk(5, 1, 2)),
        )
        for ((what, chunks) in wrong) {
            val reassembler = Reassembler()
            for (chunk in chunks.dropLast(1)) assertEquals(Result.Incomplete, reassembler.accept(chunk), what)
            assertIs<Result.Rejected>(reassembler.accept(chunks.last()), what)
            assertIs<Result.Rejected>(reassembler.accept(a[1]), "$what: the unfinished message is gone")
            assertEquals("uvwxyz", feed(reassembler, b), what)
        }
        val whole = splitter.split("a").single()
        val reassembler = Reassembler()
        assertEquals(Result.Message("a"), reassembler.accept(whole))
        assertIs<Result.Rejected>(reassembler.accept(whole), "a message must not be delivered twice")
    }

    @Test
    fun `messages over the limit are refused on both sides`() {
        val limit = "é".repeat(50) // 100 bytes
        assertEquals(limit, feed(Reassembler(100), Splitter(HEADER_BYTES + 7, 100).split(limit)))
        assertFailsWith<IllegalArgumentException> { Splitter(HEADER_BYTES + 7, 100).split(limit + "x") }
        assertIs<Result.Rejected>(Reassembler(100).accept(Splitter(1_000).split(limit + "x").single()))
        assertIs<Result.Rejected>(Reassembler(100).accept(chunk(0, 0, 101)), "refused at the first chunk")

        // A modest count does not excuse large chunks.
        val reassembler = Reassembler(100)
        assertEquals(Result.Incomplete, reassembler.accept(chunk(0, 0, 3, ByteArray(60))))
        assertIs<Result.Rejected>(reassembler.accept(chunk(0, 1, 3, ByteArray(60))))

        val largest = "x".repeat(MessageLinks.MAX_MESSAGE_BYTES)
        assertEquals(largest, feed(Reassembler(), Splitter(32 * 1024).split(largest)))
        assertFailsWith<IllegalArgumentException> { Splitter(32 * 1024).split(largest + "x") }
    }

    @Test
    fun `the header layout is fixed`() {
        val chunks = Splitter(HEADER_BYTES + 1).split("hi")
        assertContentEquals(byteArrayOf(0x54, 0, 0, 0, 0, 0, 0, 0, 1, 0, 0, 0, 2, 'i'.code.toByte()), chunks[1])
    }

    /** What an adapter has to carry at most. ASCII is the realistic case; text in other scripts takes up to 3 bytes per character. */
    @Test
    fun `the largest real messages fit in one Nearby Connections payload`() {
        for ((name, letter) in listOf("ASCII" to 'w', "3-byte text" to '漢')) {
            fun text(length: Int) = letter.toString().repeat(length)
            val answer = text(PackValidator.MAX_ANSWER)
            // The schema does not limit aliases, tags and pack names; these are more than any bundled pack uses.
            val config = GameConfig(List(20) { "generated-theme-with-a-long-id-$it" }, GameConfig.MAX_QUESTIONS, Difficulty.entries.toSet(), AnswerMode.MIXED)
            val question = GameQuestion(
                Question(
                    "generated-theme-x-001", Difficulty.MEDIUM, text(PackValidator.MAX_PROMPT), answer, List(8) { answer }, List(3) { answer },
                    explanation = text(PackValidator.MAX_EXPLANATION), tags = List(2) { text(20) },
                ),
                config.packIds[0], text(40), QuestionKind.MULTIPLE_CHOICE, List(4) { answer },
            )
            val start = ClientMessage.StartGame(config, List(GameConfig.MAX_QUESTIONS + GameConfig.MAX_TIE_BREAKS) { question })

            val ids = List(GameConfig.MAX_PLAYERS) { "0123456789abcdef0123456$it" }
            val typed = text(120)
            val snapshot = ServerMessage.Snapshot(
                RoomSnapshot(
                    "BCDF", RoomPhase.REVEAL, ids[7], ids[0],
                    ids.map { PlayerState(it, text(16), true, 99_999, 30, 30, true, RoundResult(false, typed, 9_999, 999, 999, 450_000)) },
                    GameSummary(config, List(20) { text(40) }, 33),
                    RoundState(
                        32, text(PackValidator.MAX_PROMPT), QuestionKind.MULTIPLE_CHOICE, List(4) { answer }, config.packIds[0], text(40),
                        Difficulty.MEDIUM, 450_000, 450_000, typed, RevealState(answer, text(PackValidator.MAX_EXPLANATION), 60_000, true),
                        "generated-theme-x-001", 0, true, 3, ids,
                    ),
                ),
            )
            val startBytes = Protocol.encode(start).encodeToByteArray().size
            val snapshotBytes = Protocol.encode(snapshot).encodeToByteArray().size
            println("Largest messages, $name: StartGame $startBytes bytes, RoomSnapshot $snapshotBytes bytes")
            assertTrue(startBytes in 30_000..150_000, "StartGame is $startBytes bytes")
            assertTrue(snapshotBytes in 3_000..16_000, "RoomSnapshot is $snapshotBytes bytes")
            assertEquals(1, Splitter(NEARBY_MAX_BYTES).split(Protocol.encode(start)).size)
        }
    }

    private companion object {
        /** ConnectionsClient.MAX_BYTES_DATA_SIZE */
        const val NEARBY_MAX_BYTES = 1_047_552
    }
}
