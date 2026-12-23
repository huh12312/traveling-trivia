package io.github.huh12312.travelingtrivia.core.net

import io.github.huh12312.travelingtrivia.core.model.GameConfig
import io.github.huh12312.travelingtrivia.core.multipleChoice
import io.github.huh12312.travelingtrivia.core.question
import io.github.huh12312.travelingtrivia.core.session.RoomSnapshot
import io.github.huh12312.travelingtrivia.core.session.SessionState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** Asking for a longer lead-in over a connection, and with devices that have never heard of it. */
class SpokenLeadInWireTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val server = RoomServer(requestedPort = 0, bindHost = "127.0.0.1").also { it.start() }
    private val config = GameConfig(packIds = listOf("p"), questionCount = 1, secondsPerQuestion = 30)
    private val questions = listOf(multipleChoice(question("q1")))

    @AfterTest
    fun tearDown() {
        scope.cancel()
        server.stop()
    }

    private suspend fun RemoteGameSession.room(what: String, predicate: (RoomSnapshot) -> Boolean): RoomSnapshot = withTimeout(10_000) {
        assertIs<SessionState.Active>(state.first { it is SessionState.Closed || (it is SessionState.Active && predicate(it.room)) }, what).room
    }

    @Test
    fun `an older guest sees an ordinary lead-in, only longer, and no new kind of message`(): Unit = runBlocking {
        val host = RemoteGameSession(scope, Net.parseAddress("127.0.0.1:${server.port}"), null, "Host", "host-key")
        val code = host.room("the lobby") { true }.roomCode
        val (guest, end) = MessageLinks.pair()
        server.attach(end)
        guest.send("""{"type":"join","protocol":2,"roomCode":"$code","playerId":"old-app","name":"Old"}""")
        host.room("the guest") { it.players.size == 2 }
        host.setLeadIn(0, 6_000)
        host.startGame(config, questions)
        assertTrue(host.room("the question") { it.round != null }.round!!.leadInMs in 5_000..6_000)
        host.setLeadIn(0, 4_000)
        withTimeout(10_000) {
            val leadIns = mutableListOf<Long>()
            while (leadIns.lastOrNull() != 0L) {
                val text = guest.receive()!!
                assertTrue(text.startsWith("""{"type":"snapshot","""), text)
                Regex(""""leadInMs":(\d+)""").find(text)?.let { leadIns += it.groupValues[1].toLong() }
            }
            assertEquals(3, leadIns.size, leadIns.toString())
            assertTrue(leadIns[0] in 5_000..6_000 && leadIns[1] in 3_000..4_000, leadIns.toString())
        }
    }

    @Test
    fun `an older room server is asked in a way it can ignore`(): Unit = runBlocking {
        val text = Protocol.encode(ClientMessage.SetLeadIn(3, 7_000))
        assertEquals("""{"type":"leadIn","questionIndex":3,"ms":7000}""", text)
        assertEquals(ClientMessage.SetLeadIn(3, 7_000), Protocol.decodeClient(text))
        // What every version 2 server does with a message it does not know.
        assertEquals(null, Protocol.decodeClient(text.replace("leadIn", "fromTheFuture")))
        assertEquals(2, Protocol.VERSION)
    }
}
