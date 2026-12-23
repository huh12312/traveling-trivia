package io.github.huh12312.travelingtrivia.core.tv

import io.github.huh12312.travelingtrivia.core.session.RoomPhase
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import java.util.Base64
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Clips in pieces, and the order in which a TV hears about everything. */
@OptIn(ExperimentalCoroutinesApi::class)
class TvFeedTest {
    private fun clip(id: String, size: Int, question: Int? = null) = TvClip(id, "audio/wav", Random(1).nextBytes(size), question)

    /** A TV that takes a message only when told to. */
    private inner class Tv(scope: TestScope) {
        var works = true
        val got = mutableListOf<TvMessage>()
        val permits = Channel<Unit>(Channel.UNLIMITED)
        val feed = TvFeed(heartbeatMs = 5_000) { TvMessage.Frame(frame(++pictures)) }
        var pictures = 0
        val run = scope.async {
            feed.run {
                permits.receive()
                got += it
                works
            }
        }

        fun take(n: Int) = repeat(n) { permits.trySend(Unit) }
        val said get() = got.map { m -> if (m is TvMessage.Clip) "${m.id}${m.index}/${m.count}" else if (m is TvMessage.Frame) "frame" else "stop" }
    }

    private fun frame(n: Int) = TvFrame(RoomPhase.LOBBY, "BCDF", listOf("$n"))

    @Test
    fun `a clip comes apart into messages that Cast takes, and goes back together`() {
        for (size in listOf(1, TvClip.PIECE_BYTES, TvClip.PIECE_BYTES + 1, 1_000_000, TvClip.MAX_BYTES)) {
            val clip = clip("é".repeat(500), size, question = 4)
            val messages = List(clip.pieces) { clip.piece(it).toJson() }
            assertTrue(messages.all { it.encodeToByteArray().size < TvMessage.MAX_BYTES * 3 / 4 })
            val pieces = messages.map { TvMessage.parse(it) as TvMessage.Clip }
            assertEquals(pieces.indices.toList(), pieces.map { it.index })
            assertTrue(pieces.all { it.count == pieces.size && it.question == 5 && it.mime == "audio/wav" })
            assertContentEquals(clip.bytes, pieces.map { Base64.getDecoder().decode(it.data) }.reduce(ByteArray::plus))
        }
        assertFalse(clip("empty", 0).isPlayable)
        assertFalse(clip("huge", TvClip.MAX_BYTES + 1).isPlayable)
        assertEquals("""{"type":"stopClip"}""", TvMessage.StopClip.toJson())
    }

    @Test
    fun `pictures overtake a clip, and a slow TV gets only the latest`() = runTest {
        val tv = Tv(this)
        tv.feed.changed()
        val taken = tv.feed.offer(clip("a", 3 * TvClip.PIECE_BYTES))
        tv.take(2)
        runCurrent()
        assertEquals(listOf("frame", "a0/3"), tv.said)
        repeat(5) { tv.feed.changed() }
        tv.take(2)
        runCurrent()
        assertEquals(listOf("frame", "a0/3", "a1/3", "frame"), tv.said)
        assertFalse(taken.isCompleted)
        tv.take(1)
        runCurrent()
        assertEquals("a2/3", tv.said.last())
        assertTrue(taken.await())
        assertEquals(2, tv.pictures)
        tv.feed.end()
        assertTrue(tv.run.await())
        assertFalse(tv.feed.offer(clip("late", 1)).await())
    }

    @Test
    fun `a new clip replaces the last one, and silence takes back what is on its way`() = runTest {
        val tv = Tv(this)
        val a = tv.feed.offer(clip("a", 3 * TvClip.PIECE_BYTES))
        tv.take(1)
        runCurrent()
        val b = tv.feed.offer(clip("b", 2 * TvClip.PIECE_BYTES))
        assertFalse(a.await())
        tv.take(10)
        runCurrent()
        // The piece that was already on its way still arrives; the first piece of the next clip makes the TV forget it.
        assertEquals(listOf("a0/3", "a1/3", "b0/2", "b1/2"), tv.said)
        assertTrue(b.await())
        val c = tv.feed.offer(clip("c", 100))
        tv.feed.silence()
        assertFalse(c.await())
        val d = tv.feed.offer(clip("d", 100))
        runCurrent()
        assertEquals(listOf("stop", "d0/1"), tv.said.drop(4))
        assertTrue(d.await())
        tv.feed.end()
    }

    @Test
    fun `it is never silent for long, and a TV that is gone takes nothing`() = runTest {
        val tv = Tv(this)
        tv.take(2)
        advanceTimeBy(10_001)
        assertEquals(listOf("frame", "frame"), tv.said)
        val waiting = tv.feed.offer(clip("a", 100))
        tv.works = false
        tv.take(1)
        assertFalse(tv.run.await())
        assertFalse(waiting.await())
    }

    @Test
    fun `the room's TVs count only with their sound on`() = runTest {
        val audience = TvAudience()
        val tvs = List(2) { Tv(this) }
        tvs.forEach { audience.add(it.feed) }
        assertFalse(audience.play(clip("a", 1)))
        audience.sound(tvs[1].feed, true)
        assertTrue(audience.ready.value)
        val played = async { audience.play(clip("b", 1)) }
        // The silent one never even answers.
        tvs[1].take(5)
        assertTrue(played.await())
        audience.remove(tvs[1].feed)
        assertFalse(audience.ready.value)
        audience.sound(tvs[1].feed, true)
        assertFalse(audience.ready.value, "gone is gone")
        tvs.forEach { it.run.cancel() }
    }

    @Test
    fun `a TV can say whether it makes a sound and nothing else`() {
        assertEquals(true, TvMessage.soundReport("""{"type":"sound","on":true}"""))
        assertEquals(false, TvMessage.soundReport("""{"on":false,"type":"sound","volume":3}"""))
        for (text in listOf("", "[]", "sound", """{"type":"sound"}""", """{"type":"leave","on":true}""", """{"type":{"a":1},"on":true}""", """{"type":"sound","on":true}""".padEnd(300))) {
            assertNull(TvMessage.soundReport(text), text)
        }
    }
}
