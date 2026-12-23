package io.github.huh12312.travelingtrivia.core.share

import io.github.huh12312.travelingtrivia.core.model.GameConfig
import io.github.huh12312.travelingtrivia.core.multipleChoice
import io.github.huh12312.travelingtrivia.core.net.ClientMessage
import io.github.huh12312.travelingtrivia.core.net.MessageLink
import io.github.huh12312.travelingtrivia.core.net.MessageLinks
import io.github.huh12312.travelingtrivia.core.net.Net
import io.github.huh12312.travelingtrivia.core.net.Protocol
import io.github.huh12312.travelingtrivia.core.net.RemoteGameSession
import io.github.huh12312.travelingtrivia.core.net.RoomServer
import io.github.huh12312.travelingtrivia.core.net.ServerMessage
import io.github.huh12312.travelingtrivia.core.pack
import io.github.huh12312.travelingtrivia.core.session.GameSession
import io.github.huh12312.travelingtrivia.core.session.PlayerState
import io.github.huh12312.travelingtrivia.core.session.RoomPhase
import io.github.huh12312.travelingtrivia.core.session.RoomSnapshot
import io.github.huh12312.travelingtrivia.core.session.SessionState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Keeping the host's themes from device to device: WebSockets, [MessageLink]s, and builds that do not know about it. */
class ShareThemesTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val servers = mutableListOf<RoomServer>()
    private val timings = RemoteGameSession.Timings(reconnectWindowMs = 10_000, firstBackoffMs = 50)
    private val ghibli = pack("studio-ghibli", 5)
    private val offer = ThemeSharing.outgoing(ghibli, added = false)
    private val config = GameConfig(packIds = listOf(ghibli.id), questionCount = 1, secondsPerQuestion = 30)

    @AfterTest
    fun tearDown() {
        scope.cancel()
        servers.forEach { it.stop() }
    }

    private fun server() = RoomServer(requestedPort = 0, maxRooms = 10, bindHost = "127.0.0.1").also { servers += it }.also { it.start() }

    /** Everything the client sent, and a way to pull the plug. */
    private class Tap(private val attach: (MessageLink) -> Unit) {
        val sent = CopyOnWriteArrayList<String>()

        @Volatile
        private var current: MessageLink? = null

        suspend fun connect(): MessageLink {
            val (mine, theirs) = MessageLinks.pair()
            attach(theirs)
            current = mine
            return object : MessageLink by mine {
                override suspend fun send(text: String) {
                    sent += text
                    mine.send(text)
                }
            }
        }

        fun drop() = runBlocking { current?.close() }
        fun uploads() = sent.count { "\"type\":\"share\"" in it }
    }

    private fun Tap.play(code: String?, name: String): GameSession = RemoteGameSession(scope, ::connect, code, name, "$name-id", timings)

    private fun RoomServer.byLink(code: String?, name: String) = Tap(::attach).play(code, name)

    private fun RoomServer.byWebSocket(code: String?, name: String): GameSession =
        RemoteGameSession(scope, Net.parseAddress("127.0.0.1:$port"), code, name, "$name-id", timings)

    private fun await(session: GameSession, what: String, predicate: (RoomSnapshot) -> Boolean): RoomSnapshot = runBlocking {
        val state = withTimeoutOrNull(10_000) {
            session.state.first { it is SessionState.Closed || (it is SessionState.Active && predicate(it.room)) }
        }
        assertIs<SessionState.Active>(state, "waiting for $what; state is ${session.state.value}").room
    }

    private fun roundTrip(host: GameSession, join: (String) -> GameSession) = runBlocking {
        host.shareThemes(listOf(offer)) // before it is even connected
        val code = await(host, "own offer") { it.sharedThemes == listOf(offer.summary) }.roomCode
        val guest = join(code)
        await(guest, "offer") { it.sharedThemes == listOf(offer.summary) }
        assertEquals(ThemeReply.Content(ghibli), guest.requestTheme(ghibli.id))
        assertEquals(ThemeReply.Refused(ThemeRefusal.NOT_SHARED), guest.requestTheme("nothing"))

        guest.shareThemes(listOf(ThemeSharing.outgoing(pack("intruder", 1), added = false)))
        host.startGame(config, listOf(multipleChoice(ghibli.questions[0], ghibli.id)))
        await(guest, "question") { it.phase == RoomPhase.QUESTION }
        assertEquals(ThemeReply.Refused(ThemeRefusal.IN_GAME), guest.requestTheme(ghibli.id))
        assertEquals(listOf(ghibli.id), await(guest, "offer during the game") { true }.sharedThemes?.map { it.id })

        host.shareThemes(emptyList())
        await(guest, "no more offer") { it.sharedThemes == emptyList<SharedTheme>() }
        host.shareThemes(listOf(offer))
        await(guest, "the offer again") { it.sharedThemes == listOf(offer.summary) }
    }

    @Test
    fun `over WebSockets`() = with(server()) { roundTrip(byWebSocket(null, "Host")) { byWebSocket(it, "Ann") } }

    @Test
    fun `over message links`() = with(server()) { roundTrip(byLink(null, "Host")) { byLink(it, "Ann") } }

    @Test
    fun `the largest theme gets through whole`() = runBlocking {
        val server = server()
        val big = bulky("big", ThemeSharing.MAX_THEME_BYTES - 4_000)
        val out = ThemeSharing.outgoing(big, added = false)
        assertTrue(out.summary.bytes > ThemeSharing.MAX_THEME_BYTES - 6_000)
        assertNotNull(out.pack)
        val host = server.byWebSocket(null, "Host")
        host.shareThemes(listOf(out))
        val guest = server.byLink(await(host, "offer") { it.sharedThemes?.size == 1 }.roomCode, "Ann")
        await(guest, "lobby") { true }
        assertEquals(ThemeReply.Content(big), guest.requestTheme("big"))
    }

    @Test
    fun `a host that comes back uploads only what the room lost`() {
        val server = server()
        val tap = Tap(server::attach)
        val host = tap.play(null, "Host")
        host.shareThemes(listOf(offer))
        await(host, "offer") { it.sharedThemes?.size == 1 }
        assertEquals(1, tap.uploads())
        tap.drop()
        await(host, "being away") { it.you?.connected == false }
        val second = ThemeSharing.outgoing(pack("second", 1), added = false)
        host.shareThemes(listOf(offer, second))
        await(host, "both offers") { it.sharedThemes == listOf(offer.summary, second.summary) }
        assertEquals(2, tap.uploads())
    }

    @Test
    fun `asking with nobody there does not wait for long`() = runBlocking {
        val server = server()
        val host = server.byLink(null, "Host")
        val tap = Tap(server::attach)
        val guest = tap.play(await(host, "lobby") { true }.roomCode, "Ann")
        await(guest, "lobby") { true }
        tap.drop()
        await(guest, "being away") { it.you?.connected == false }
        // It may be back already, in which case the room says no.
        assertIs<ThemeReply.Refused>(withTimeout(5_000) { guest.requestTheme("x") })
        Unit
    }

    // ---- builds from before sharing ----

    /** The protocol as released before sharing (c240db3), as far as these messages go. The JSON settings are the same. */
    @Serializable
    private sealed interface OldServerMessage {
        @Serializable
        @SerialName("snapshot")
        data class Snapshot(val room: OldSnapshot) : OldServerMessage

        @Serializable
        @SerialName("closed")
        data class Closed(val message: String? = null, val unknownRoom: Boolean = false) : OldServerMessage
    }

    @Serializable
    private data class OldSnapshot(val roomCode: String, val phase: RoomPhase, val youId: String, val hostId: String, val players: List<PlayerState>)

    @Serializable
    private sealed interface OldClientMessage {
        @Serializable
        @SerialName("next")
        data object Next : OldClientMessage
    }

    private val oldJson = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        classDiscriminator = "type"
    }

    @Test
    fun `an old guest in a new room sees an ordinary lobby`() = runBlocking {
        val server = server()
        val host = server.byWebSocket(null, "Host")
        host.shareThemes(listOf(offer))
        val code = await(host, "offer") { it.sharedThemes?.size == 1 }.roomCode
        val (old, theirs) = MessageLinks.pair()
        server.attach(theirs)
        old.send("""{"type":"join","protocol":2,"roomCode":"$code","playerId":"old-id","name":"Old"}""")
        val text = withTimeout(5_000) { assertNotNull(old.receive()) }
        assertTrue("sharedThemes" in text)
        val seen = assertIs<OldServerMessage.Snapshot>(oldJson.decodeFromString(OldServerMessage.serializer(), text)).room
        assertEquals(listOf("Host", "Old"), seen.players.map { it.name })
        // It never asks, so it is never sent one; if it were, its decoder would drop it like any unknown message.
        val theme = Protocol.encode(ServerMessage.Theme(ghibli.id, ghibli))
        assertNull(runCatching { oldJson.decodeFromString(OldServerMessage.serializer(), theme) }.getOrNull())
    }

    @Test
    fun `an old server ignores the new messages, and nothing is offered`() = runBlocking {
        val unknown = listOf(ClientMessage.ShareTheme("x", "X", 1), ClientMessage.KeepShared(emptyList()), ClientMessage.RequestTheme("x"))
        for (message in unknown) assertTrue(runCatching { oldJson.decodeFromString(OldClientMessage.serializer(), Protocol.encode(message)) }.isFailure)

        // A server from before sharing: its snapshots do not have the field.
        val (mine, theirs) = MessageLinks.pair()
        val sent = Tap { }.sent
        val host = RemoteGameSession(
            scope,
            {
                object : MessageLink by mine {
                    override suspend fun send(text: String) {
                        sent += text
                        mine.send(text)
                    }
                }
            },
            null, "Host", "id", timings,
        )
        host.shareThemes(listOf(offer))
        theirs.receive()
        theirs.send("""{"type":"snapshot","room":{"roomCode":"BCDF","phase":"LOBBY","youId":"h","hostId":"h","players":[{"id":"h","name":"Host"}]}}""")
        assertNull(await(host, "lobby") { true }.sharedThemes)
        host.shareThemes(emptyList())
        host.next()
        assertEquals("""{"type":"next"}""", withTimeout(5_000) { theirs.receive() })
        delay(50)
        assertFalse(sent.any { "hare" in it }, "nothing is uploaded to a server that would not know what to do with it")
    }
}
