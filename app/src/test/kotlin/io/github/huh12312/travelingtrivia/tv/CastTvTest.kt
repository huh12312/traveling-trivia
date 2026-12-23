package io.github.huh12312.travelingtrivia.tv

import io.github.huh12312.travelingtrivia.core.model.GameConfig
import io.github.huh12312.travelingtrivia.core.model.GameQuestion
import io.github.huh12312.travelingtrivia.core.net.LocalAddress
import io.github.huh12312.travelingtrivia.core.session.GameSession
import io.github.huh12312.travelingtrivia.core.session.RoomPhase
import io.github.huh12312.travelingtrivia.core.session.SessionState
import io.github.huh12312.travelingtrivia.core.tv.TvAudio
import io.github.huh12312.travelingtrivia.core.tv.TvClip
import io.github.huh12312.travelingtrivia.core.tv.TvClosed
import io.github.huh12312.travelingtrivia.core.tv.TvFrame
import io.github.huh12312.travelingtrivia.core.tv.TvMessage
import io.github.huh12312.travelingtrivia.game.HostInfo
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class CastTvTest {
    private class FakeRadio : CastRadio {
        override val connection = MutableStateFlow<CastConnection>(CastConnection.Idle())
        override val targets = MutableStateFlow<List<CastTarget>>(emptyList())
        override val heard = MutableSharedFlow<String>(extraBufferCapacity = 8)
        val sent = mutableListOf<TvMessage>()
        var works = true
        var stops = 0

        /** Holds every message up until completed. */
        var gate: CompletableDeferred<Unit>? = null
        private var serial = 0

        fun connected() {
            connection.value = CastConnection.Connected("Den", ++serial)
        }

        override fun search(on: Boolean) = Unit
        override fun connect(target: CastTarget) = connected()
        override fun disconnect() {
            stops++
            connection.value = CastConnection.Idle()
        }

        override suspend fun send(text: String): Boolean {
            gate?.await()
            if (works) sent += checkNotNull(TvMessage.parse(text))
            return works
        }

        /** What the TV has been sent since the last time, frames by their room code. */
        fun news(): List<String> = sent.map {
            when (it) {
                is TvMessage.Frame -> it.frame.roomCode
                is TvMessage.Closed -> "closed"
                is TvMessage.Clip -> it.id + it.index
                TvMessage.StopClip -> "stop"
            }
        }.also { sent.clear() }
    }

    /** A game whose picture is just a room code that changes; null = it is over. */
    private class FakeGame(first: String) : GameSession {
        val picture = MutableStateFlow<String?>(first)
        override val state = MutableStateFlow<SessionState>(SessionState.Connecting)
        override fun tvMessages(): Flow<TvMessage> = picture.transformWhile {
            emit(if (it == null) TvMessage.Closed(TvClosed.ENDED, "Over") else TvMessage.Frame(TvFrame(RoomPhase.LOBBY, it)))
            it != null
        }

        override fun startGame(config: GameConfig, questions: List<GameQuestion>) = Unit
        override fun submitAnswer(answer: String) = Unit
        override fun next() = Unit
        override fun backToLobby() = Unit
        override fun leave() = Unit
    }

    private val radio = FakeRadio()
    private val hosted = MutableStateFlow<GameSession?>(null)
    private fun TestScope.tv() = CastTv(radio, hosted, backgroundScope).also { runCurrent() }
    private fun clip(id: String, pieces: Int = 1) = TvClip(id, "audio/wav", ByteArray(pieces * TvClip.PIECE_BYTES))

    @Test
    fun `the TV gets the whole picture on connecting, then each change, and repeats while nothing happens`() = runTest {
        tv()
        val game = FakeGame("A")
        hosted.value = game
        runCurrent()
        assertEquals(emptyList(), radio.news())
        radio.connected()
        runCurrent()
        assertEquals(listOf("A"), radio.news())
        game.picture.value = "B"
        runCurrent()
        assertEquals(listOf("B"), radio.news())
        advanceTimeBy(5_001)
        assertEquals(listOf("B"), radio.news())
    }

    @Test
    fun `a TV that lags gets the latest picture only`() = runTest {
        tv()
        val game = FakeGame("A")
        hosted.value = game
        radio.gate = CompletableDeferred()
        radio.connected()
        runCurrent()
        for (next in listOf("B", "C", "D")) {
            game.picture.value = next
            runCurrent()
        }
        radio.gate!!.complete(Unit)
        runCurrent()
        assertEquals(listOf("A", "D"), radio.news())
    }

    @Test
    fun `a restored connection starts afresh, and nothing is sent meanwhile`() = runTest {
        tv()
        val game = FakeGame("A")
        hosted.value = game
        radio.connected()
        runCurrent()
        radio.connection.value = CastConnection.Reconnecting("Den")
        runCurrent()
        radio.news()
        game.picture.value = "B"
        advanceTimeBy(60_000)
        assertEquals(emptyList(), radio.news())
        assertEquals(0, radio.stops)
        radio.connected()
        runCurrent()
        assertEquals(listOf("B"), radio.news())
    }

    @Test
    fun `sending is tried again when Cast would not take a message`() = runTest {
        tv()
        hosted.value = FakeGame("A")
        radio.works = false
        radio.connected()
        advanceTimeBy(3_500)
        radio.works = true
        advanceTimeBy(1_000)
        assertEquals(listOf("A"), radio.news())
    }

    @Test
    fun `when the game ends the TV says so and is then let go`() = runTest {
        tv()
        val game = FakeGame("A")
        hosted.value = game
        radio.connected()
        runCurrent()
        radio.news()
        // It ended by itself.
        game.picture.value = null
        runCurrent()
        hosted.value = null
        runCurrent()
        assertEquals(listOf("closed"), radio.news())
        advanceTimeBy(3_900)
        assertEquals(0, radio.stops)
        advanceTimeBy(200)
        assertEquals(1, radio.stops)
        assertFalse(radio.connection.value is CastConnection.Connected)

        // The host left, and it was gone before it could say anything.
        hosted.value = FakeGame("B")
        radio.connected()
        runCurrent()
        hosted.value = null
        advanceTimeBy(4_100)
        assertEquals(listOf("B", "closed"), radio.news())
        assertEquals(2, radio.stops)
    }

    @Test
    fun `a new game soon after keeps the TV`() = runTest {
        tv()
        hosted.value = FakeGame("A")
        radio.connected()
        runCurrent()
        hosted.value = null
        advanceTimeBy(2_000)
        hosted.value = FakeGame("B")
        advanceTimeBy(4_500)
        assertEquals(listOf("A", "closed", "B"), radio.news())
        assertEquals(0, radio.stops)
    }

    @Test
    fun `leaving while still connecting, or cut off, lets the TV go as well`() = runTest {
        tv()
        for (state in listOf(CastConnection.Connecting("Den"), CastConnection.Reconnecting("Den"))) {
            hosted.value = FakeGame("A")
            radio.connection.value = state
            runCurrent()
            hosted.value = null
            advanceTimeBy(4_100)
            assertEquals(CastConnection.Idle(), radio.connection.value)
        }
        assertEquals(2, radio.stops)
        assertEquals(emptyList(), radio.news())
    }

    @Test
    fun `stopping on the TV ends it here too, without disturbing the game`() = runTest {
        val tv = tv()
        val game = FakeGame("A")
        hosted.value = game
        radio.connected()
        runCurrent()
        assertTrue(tv.ready.value)
        radio.connection.value = CastConnection.Idle()
        runCurrent()
        assertFalse(tv.ready.value)
        radio.news()
        game.picture.value = "B"
        advanceTimeBy(20_000)
        assertEquals(emptyList(), radio.news())
        assertEquals(0, radio.stops)
    }

    @Test
    fun `clips go to the TV in pieces, and not to one that says it is mute`() = runTest {
        val tv = tv()
        assertFalse(tv.play(clip("none")))
        hosted.value = FakeGame("A")
        radio.connected()
        runCurrent()
        assertTrue(tv.play(clip("q", pieces = 2)))
        assertEquals(listOf("A", "q0", "q1"), radio.news())
        tv.stop()
        runCurrent()
        assertEquals(listOf("stop"), radio.news())

        radio.heard.emit("""{"type":"sound","on":false}""")
        runCurrent()
        assertFalse(tv.ready.value)
        assertFalse(tv.play(clip("q")))
        radio.connected()
        runCurrent()
        assertTrue(tv.ready.value, "another connection, another chance")
    }

    @Test
    fun `losing the TV halfway through a clip is not having played it`() = runTest {
        val tv = tv()
        hosted.value = FakeGame("A")
        radio.connected()
        runCurrent()
        radio.gate = CompletableDeferred()
        val played = async { tv.play(clip("q", pieces = 3)) }
        runCurrent()
        radio.connection.value = CastConnection.Reconnecting("Den")
        runCurrent()
        assertFalse(played.await())
    }

    @Test
    fun `sound goes to Chromecast and browsers alike, and one of them is enough`() = runTest {
        class Browsers(var takes: Boolean) : TvAudio {
            override val ready = MutableStateFlow(false)
            var stopped = 0
            override suspend fun play(clip: TvClip) = takes
            override fun stop() {
                stopped++
            }
        }
        val browsers = Browsers(takes = false)
        val hosting = MutableStateFlow<Hosting?>(null)
        val show = TvShow(radio, hosting, backgroundScope)
        assertFalse(show.audio.play(clip("q")))
        hosting.value = Hosting(FakeGame("A"), browsers)
        runCurrent()
        assertFalse(show.audio.ready.value)
        browsers.ready.value = true
        browsers.takes = true
        runCurrent()
        assertTrue(show.audio.ready.value)
        assertTrue(show.audio.play(clip("q")))
        browsers.ready.value = false
        browsers.takes = false
        radio.connected()
        runCurrent()
        assertTrue(show.audio.ready.value)
        assertTrue(show.audio.play(clip("q")))
        show.audio.stop()
        runCurrent()
        assertEquals(1, browsers.stopped)
        assertEquals("stop", radio.news().last())
        hosting.value = null
        runCurrent()
        assertFalse(show.audio.ready.value)
    }

    @Test
    fun `addresses to type on a TV`() {
        val lan = LocalAddress("192.168.1.20", LocalAddress.Kind.LAN, "wlan0")
        val own = tvAddresses(HostInfo(47601, "BCDF", listOf(lan, lan.copy(address = "100.100.1.2"))), "BCDF")
        assertEquals(listOf("http://192.168.1.20:47601/tv", "http://100.100.1.2:47601/tv"), own.map { it.typed })
        assertEquals("http://192.168.1.20:47601/tv?code=BCDF", own.first().link)
        // The host info of a game on a room server has no code of its own.
        assertEquals(listOf("https://pc.example.net/tv?code=BCDF"), tvAddresses(HostInfo(443, "", emptyList(), "https://pc.example.net"), "BCDF").map { it.link })
        assertEquals(emptyList(), tvAddresses(null, "BCDF"))
        assertEquals(emptyList(), tvAddresses(HostInfo(47600, "BCDF", emptyList()), "BCDF"))
    }

    @Test
    fun `the page on the TV is the one we registered and listens where we talk`() {
        val web = File("../web/cast")
        assertTrue(CastChannel.APP_ID in web.resolve("index.html").readText())
        assertTrue("'${CastChannel.NAMESPACE}'" in web.resolve("cast.js").readText())
    }
}
